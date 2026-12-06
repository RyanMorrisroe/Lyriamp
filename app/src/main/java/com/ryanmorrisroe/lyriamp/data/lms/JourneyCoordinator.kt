package com.ryanmorrisroe.lyriamp.data.lms

import com.ryanmorrisroe.lyriamp.data.persistence.JourneyRepository
import com.ryanmorrisroe.lyriamp.data.persistence.PlayerGroupRepository
import com.ryanmorrisroe.lyriamp.logging.AppLog
import com.ryanmorrisroe.lyriamp.logging.AppLogTags
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class JourneyCoordinatorState(
    val endpointKey: String? = null,
    val presets: List<JourneyPreset> = emptyList(),
    val activeRun: ActiveJourneyRun? = null,
    val currentDestination: JourneyDestination? = null,
    val players: List<LmsPlayer> = emptyList(),
    val playerGroups: List<SavedLmsPlayerGroup> = emptyList(),
    val isBusy: Boolean = false,
    val errorMessage: String? = null,
    val statusMessage: String? = null
) {
    val matchingPresets: List<JourneyPreset>
        get() = currentDestination?.let { destination ->
            presets.filter { preset -> preset.stops.any { it.destination == destination } }
        }.orEmpty()
}

class JourneyCoordinator(
    private val journeyRepository: JourneyRepository,
    private val playerGroupRepository: PlayerGroupRepository,
    private val playerDirectory: LmsPlayerDirectory,
    private val playbackTransferCoordinator: LmsPlaybackTransferCoordinator,
    private val activePlayerStore: LmsActivePlayerStore,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {
    private val operationMutex = Mutex()
    private val mutableState = MutableStateFlow(JourneyCoordinatorState())
    val state = mutableState.asStateFlow()

    init {
        scope.launch {
            activePlayerStore.activePlayer.collectLatest { player ->
                if (player == null) {
                    mutableState.update {
                        it.copy(
                            endpointKey = null,
                            presets = emptyList(),
                            activeRun = null,
                            currentDestination = null,
                            playerGroups = emptyList()
                        )
                    }
                    return@collectLatest
                }
                val endpointKey = try {
                    player.connection.endpointKey()
                } catch (exception: Exception) {
                    mutableState.update {
                        it.copy(
                            endpointKey = null,
                            currentDestination = player.journeyDestination(),
                            errorMessage = "Could not identify the current server: ${exception.message}"
                        )
                    }
                    return@collectLatest
                }
                try {
                    val players = try {
                        playerDirectory.getPlayers(player.connection)
                    } catch (exception: CancellationException) {
                        throw exception
                    } catch (exception: Exception) {
                        AppLog.warning(
                            AppLogTags.JOURNEY,
                            "journey.player_names_refresh_failed",
                            exception
                        )
                        mutableState.update {
                            it.copy(errorMessage = "Could not refresh player names: ${exception.message}")
                        }
                        emptyList()
                    }
                    combine(
                        journeyRepository.observeEndpoint(endpointKey),
                        playerGroupRepository.observeGroups(endpointKey)
                    ) { endpointState, groups ->
                        val destination = player.journeyDestination()?.takeIf { target ->
                            target !is JourneyDestination.SavedGroup ||
                                groups.any { it.id == target.groupId }
                        }
                        JourneyCoordinatorState(
                            endpointKey = endpointKey,
                            presets = endpointState.presets,
                            activeRun = endpointState.activeRun,
                            currentDestination = destination,
                            players = players,
                            playerGroups = groups
                        )
                    }.collect { observedState ->
                        mutableState.update { current ->
                            observedState.copy(
                                isBusy = current.isBusy,
                                errorMessage = current.errorMessage,
                                statusMessage = current.statusMessage
                            )
                        }
                    }
                } catch (exception: CancellationException) {
                    throw exception
                } catch (exception: Exception) {
                    mutableState.update {
                        it.copy(
                            endpointKey = endpointKey,
                            currentDestination = player.journeyDestination(),
                            errorMessage = "Could not load journeys: ${exception.message}"
                        )
                    }
                }
            }
        }
        scope.launch {
            activePlayerStore.activePlayer.collectLatest { player ->
                if (player != null &&
                    (player.selectionOrigin == ActivePlayerSelectionOrigin.USER ||
                        player.selectionOrigin == ActivePlayerSelectionOrigin.RESTORE)
                ) {
                    try {
                        reconcileRunForSelection(player)
                    } catch (exception: CancellationException) {
                        throw exception
                    } catch (exception: Exception) {
                        mutableState.update {
                            it.copy(errorMessage = "Could not save journey mode: ${exception.message}")
                        }
                    }
                }
            }
        }
    }

    fun savePreset(name: String, stops: List<JourneyStop>, presetId: String? = null) =
        performAction("Journey saved.") {
            val endpointKey = requireEndpointKey()
            journeyRepository.savePreset(endpointKey, name, stops, presetId)
        }

    fun removePreset(presetId: String) = performAction("Journey removed.") {
        val endpointKey = requireEndpointKey()
        if (!journeyRepository.removePreset(endpointKey, presetId)) {
            throw IllegalStateException("This saved journey is no longer available.")
        }
    }

    fun activate(presetId: String) = performAction(null) {
        val player = requireActivePlayer()
        val endpointKey = player.connection.endpointKey()
        val destination = requireCurrentDestination(player)
        val preset = journeyRepository.observeEndpoint(endpointKey).first()
            .presets.firstOrNull { it.id == presetId }
            ?: throw IllegalStateException("This saved journey is no longer available.")
        val startIndex = preset.stops.indexOfFirst { it.destination == destination }
        if (startIndex < 0) {
            throw IllegalStateException("The current room is not part of this journey.")
        }
        val run = ActiveJourneyRun(
            endpointKey = endpointKey,
            presetId = preset.id,
            presetName = preset.name,
            stops = preset.stops.toList(),
            currentStopIndex = startIndex,
            isEnabled = true
        )
        journeyRepository.saveActiveRun(endpointKey, run)
        mutableState.update { it.copy(activeRun = run, statusMessage = null) }
    }

    fun setEnabled(enabled: Boolean) = performAction(
        if (enabled) "Journey mode on." else "Journey mode off."
    ) {
        val player = requireActivePlayer()
        val run = mutableState.value.activeRun
            ?: throw IllegalStateException("Choose a journey before enabling journey mode.")
        if (run.endpointKey != player.connection.endpointKey()) {
            throw IllegalStateException("This journey belongs to a different server.")
        }
        val nextRun = if (enabled) {
            val destination = requireCurrentDestination(player)
            val matchingIndex = run.stops.indexOfFirst { it.destination == destination }
            if (matchingIndex < 0) {
                throw IllegalStateException("The current room is not part of this journey.")
            }
            run.copy(currentStopIndex = matchingIndex, isEnabled = true)
        } else {
            run.copy(isEnabled = false)
        }
        journeyRepository.saveActiveRun(run.endpointKey, nextRun)
        mutableState.update { it.copy(activeRun = nextRun) }
    }

    fun cancel() = performAction(null) {
        val endpointKey = requireEndpointKey()
        val run = mutableState.value.activeRun ?: return@performAction
        if (run.endpointKey != endpointKey) {
            throw IllegalStateException("This journey belongs to a different server.")
        }
        journeyRepository.saveActiveRun(endpointKey, null)
        mutableState.update { it.copy(activeRun = null) }
    }

    fun previous() = moveBy(-1)

    fun next() = moveBy(1)

    fun selectStop(stopIndex: Int) = launchOperation {
        val run = mutableState.value.activeRun
            ?: throw IllegalStateException("Choose a journey before moving between stops.")
        if (!run.isEnabled) {
            throw IllegalStateException("Turn on journey mode to move between stops.")
        }
        if (stopIndex !in run.stops.indices) {
            throw IllegalArgumentException("Journey stop is outside the route.")
        }
        moveToStop(stopIndex)
    }

    fun clearMessages() {
        mutableState.update { it.copy(errorMessage = null, statusMessage = null) }
    }

    private fun moveBy(offset: Int) = launchOperation {
        val run = mutableState.value.activeRun
            ?: throw IllegalStateException("Choose a journey before moving between stops.")
        if (!run.isEnabled) {
            throw IllegalStateException("Turn on journey mode to move between stops.")
        }
        val destinationIndex = run.currentStopIndex + offset
        if (destinationIndex !in run.stops.indices) return@launchOperation
        moveToStop(destinationIndex)
    }

    private suspend fun moveToStop(stopIndex: Int) {
        operationMutex.withLock {
            val run = mutableState.value.activeRun
                ?: throw IllegalStateException("Choose a journey before moving between stops.")
            if (stopIndex == run.currentStopIndex) return
            val player = requireActivePlayer()
            val endpointKey = player.connection.endpointKey()
            if (endpointKey != run.endpointKey) {
                throw IllegalStateException("This journey belongs to a different server.")
            }
            val destination = run.stops[stopIndex].destination
            val players = playerDirectory.getPlayers(player.connection)
            val connectedIds = players.filter(LmsPlayer::connected).map(LmsPlayer::id).toSet()
            val destinationIds = when (destination) {
                is JourneyDestination.Player -> {
                    if (destination.playerId !in connectedIds) {
                        throw IllegalStateException("This player is not connected.")
                    }
                    listOf(destination.playerId)
                }
                is JourneyDestination.SavedGroup -> {
                    val group = playerGroupRepository.observeGroups(endpointKey).first()
                        .firstOrNull { it.id == destination.groupId }
                        ?: throw IllegalStateException("This saved player group is no longer available.")
                    group.playerIds.filter(connectedIds::contains).ifEmpty {
                        throw IllegalStateException("No players in this saved group are connected.")
                    }
                }
            }
            val result = playbackTransferCoordinator.move(
                connection = player.connection,
                sourcePlayerId = player.playerId,
                destinationPlayerIds = destinationIds
            )
            val leader = players.firstOrNull { it.id == result.leaderPlayerId }
                ?: throw LmsProtocolException("The playback destination is no longer available.")
            activePlayerStore.select(
                LmsActivePlayer(
                    connection = player.connection,
                    playerId = leader.id,
                    playerName = leader.name,
                    selectedPlayerIds = result.playerIds,
                    selectedGroupId = (destination as? JourneyDestination.SavedGroup)?.groupId,
                    selectionOrigin = ActivePlayerSelectionOrigin.JOURNEY
                )
            )
            activePlayerStore.requestPlaybackRefresh()
            val nextRun = run.copy(currentStopIndex = stopIndex)
            mutableState.update {
                it.copy(activeRun = nextRun, currentDestination = destination)
            }
            journeyRepository.saveActiveRun(endpointKey, nextRun)
        }
    }

    private suspend fun reconcileRunForSelection(player: LmsActivePlayer) {
        val endpointKey = player.connection.endpointKey()
        val run = journeyRepository.observeEndpoint(endpointKey).first().activeRun
            ?.takeIf(ActiveJourneyRun::isEnabled)
            ?: return
        if (player.selectionOrigin == ActivePlayerSelectionOrigin.RESTORE &&
            run.stops[run.currentStopIndex].destination == player.journeyDestination()
        ) {
            return
        }
        val disabledRun = run.copy(isEnabled = false)
        journeyRepository.saveActiveRun(endpointKey, disabledRun)
        mutableState.update {
            if (it.endpointKey == endpointKey && it.activeRun?.presetId == run.presetId) {
                it.copy(activeRun = disabledRun)
            } else {
                it
            }
        }
    }

    private suspend fun requireCurrentDestination(player: LmsActivePlayer): JourneyDestination =
        player.journeyDestination()?.takeIf { destination ->
            destination !is JourneyDestination.SavedGroup ||
                playerGroupRepository.observeGroups(player.connection.endpointKey())
                    .first().any { it.id == destination.groupId }
        } ?: throw IllegalStateException("Choose a saved player or group to use journeys.")

    private fun requireActivePlayer(): LmsActivePlayer =
        activePlayerStore.activePlayer.value
            ?: throw IllegalStateException("Connect to a server and choose a player first.")

    private fun requireEndpointKey(): String =
        requireActivePlayer().connection.endpointKey()

    private fun performAction(
        successMessage: String?,
        action: suspend () -> Unit
    ) = launchOperation {
        operationMutex.withLock {
            action()
            mutableState.update {
                it.copy(errorMessage = null, statusMessage = successMessage)
            }
        }
    }

    private fun launchOperation(action: suspend () -> Unit): Job = scope.launch {
        if (mutableState.value.isBusy) return@launch
        mutableState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
        try {
            action()
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            mutableState.update {
                it.copy(errorMessage = exception.message ?: "Could not update the journey.")
            }
        } finally {
            mutableState.update { it.copy(isBusy = false) }
        }
    }
}
