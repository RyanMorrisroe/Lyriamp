package com.ryanmorrisroe.lyriamp.data.lms

import com.ryanmorrisroe.lyriamp.data.persistence.JourneyRepository
import com.ryanmorrisroe.lyriamp.data.persistence.PlayerGroupRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class JourneyCoordinatorTest {
    @Test
    fun activationAnchorsToFirstExactGroupStopAndExternalTransferPreservesProgress() = runTest {
        val connection = LmsServerConnection("lms.local")
        val endpointKey = connection.endpointKey()
        val group = SavedLmsPlayerGroup(
            id = "saved-group",
            endpointKey = endpointKey,
            name = "Downstairs",
            playerIds = listOf("kitchen", "living-room")
        )
        val repository = MemoryJourneyRepository()
        val preset = repository.savePreset(
            endpointKey,
            "Evening",
            listOf(
                JourneyStop("stop-1", JourneyDestination.Player("bedroom")),
                JourneyStop("stop-2", JourneyDestination.SavedGroup(group.id)),
                JourneyStop("stop-3", JourneyDestination.Player("office")),
                JourneyStop("stop-4", JourneyDestination.SavedGroup(group.id))
            )
        )
        val groupRepository = MemoryGroupRepository(listOf(group))
        val activePlayerStore = LmsActivePlayerStore()
        val coordinator = JourneyCoordinator(
            journeyRepository = repository,
            playerGroupRepository = groupRepository,
            playerDirectory = LmsPlayerDirectory {
                listOf(LmsPlayer("living-room", "Living Room", "model", true, true))
            },
            playbackTransferCoordinator = LmsPlaybackTransferCoordinator(UnusedRemoteGateway()),
            activePlayerStore = activePlayerStore,
            scope = backgroundScope
        )
        activePlayerStore.select(
            LmsActivePlayer(
                connection = connection,
                playerId = "living-room",
                playerName = "Living Room",
                selectedPlayerIds = listOf("kitchen", "living-room"),
                selectedGroupId = group.id,
                selectionOrigin = ActivePlayerSelectionOrigin.RESTORE
            )
        )
        runCurrent()

        assertEquals(JourneyDestination.SavedGroup(group.id), coordinator.state.value.currentDestination)
        coordinator.activate(preset.id)
        runCurrent()
        assertEquals(1, coordinator.state.value.activeRun?.currentStopIndex)

        activePlayerStore.select(
            LmsActivePlayer(
                connection = connection,
                playerId = "office",
                playerName = "Office",
                selectionOrigin = ActivePlayerSelectionOrigin.USER
            )
        )
        runCurrent()

        assertFalse(coordinator.state.value.activeRun?.isEnabled ?: true)
        assertEquals(1, coordinator.state.value.activeRun?.currentStopIndex)
        coordinator.setEnabled(true)
        runCurrent()
        assertTrue(coordinator.state.value.activeRun?.isEnabled == true)
        assertEquals(2, coordinator.state.value.activeRun?.currentStopIndex)
    }

    @Test
    fun nextAdvancesOnlyAfterVerifiedTransferAndKeepsSavedGroupIdentity() = runTest {
        val connection = LmsServerConnection("lms.local")
        val endpointKey = connection.endpointKey()
        val group = SavedLmsPlayerGroup(
            id = "kitchen-group",
            endpointKey = endpointKey,
            name = "Kitchen speakers",
            playerIds = listOf("kitchen", "dining-room")
        )
        val repository = MemoryJourneyRepository()
        val preset = repository.savePreset(
            endpointKey,
            "Dinner",
            listOf(
                JourneyStop("living", JourneyDestination.Player("living-room")),
                JourneyStop("kitchen", JourneyDestination.SavedGroup(group.id))
            )
        )
        val groupRepository = MemoryGroupRepository(listOf(group))
        val activePlayerStore = LmsActivePlayerStore()
        val transferGateway = JourneyTransferGateway(destinationMatches = true)
        val coordinator = JourneyCoordinator(
            journeyRepository = repository,
            playerGroupRepository = groupRepository,
            playerDirectory = LmsPlayerDirectory {
                listOf(
                    LmsPlayer("living-room", "Living Room", "model", true, true),
                    LmsPlayer("kitchen", "Kitchen", "model", true, true),
                    LmsPlayer("dining-room", "Dining Room", "model", false, false)
                )
            },
            playbackTransferCoordinator = LmsPlaybackTransferCoordinator(transferGateway),
            activePlayerStore = activePlayerStore,
            scope = backgroundScope
        )
        activePlayerStore.select(
            LmsActivePlayer(connection, "living-room", "Living Room", selectionOrigin = ActivePlayerSelectionOrigin.RESTORE)
        )
        runCurrent()
        coordinator.activate(preset.id)
        runCurrent()

        coordinator.next()
        runCurrent()

        assertEquals(1, coordinator.state.value.activeRun?.currentStopIndex)
        assertEquals(group.id, activePlayerStore.activePlayer.value?.selectedGroupId)
        assertEquals(listOf("kitchen"), activePlayerStore.activePlayer.value?.selectedPlayerIds)
        assertEquals(ActivePlayerSelectionOrigin.JOURNEY, activePlayerStore.activePlayer.value?.selectionOrigin)
        assertNull(coordinator.state.value.errorMessage)
    }

    @Test
    fun failedTransferDoesNotAdvanceJourneyCursor() = runTest {
        val connection = LmsServerConnection("lms.local")
        val endpointKey = connection.endpointKey()
        val group = SavedLmsPlayerGroup(
            id = "kitchen-group",
            endpointKey = endpointKey,
            name = "Kitchen speakers",
            playerIds = listOf("kitchen", "dining-room")
        )
        val repository = MemoryJourneyRepository()
        val preset = repository.savePreset(
            endpointKey,
            "Dinner",
            listOf(
                JourneyStop("living", JourneyDestination.Player("living-room")),
                JourneyStop("kitchen", JourneyDestination.SavedGroup(group.id))
            )
        )
        val activePlayerStore = LmsActivePlayerStore()
        val coordinator = JourneyCoordinator(
            journeyRepository = repository,
            playerGroupRepository = MemoryGroupRepository(listOf(group)),
            playerDirectory = LmsPlayerDirectory {
                listOf(
                    LmsPlayer("living-room", "Living Room", "model", true, true),
                    LmsPlayer("kitchen", "Kitchen", "model", true, true)
                )
            },
            playbackTransferCoordinator = LmsPlaybackTransferCoordinator(
                JourneyTransferGateway(destinationMatches = false)
            ),
            activePlayerStore = activePlayerStore,
            scope = backgroundScope
        )
        activePlayerStore.select(
            LmsActivePlayer(connection, "living-room", "Living Room", selectionOrigin = ActivePlayerSelectionOrigin.RESTORE)
        )
        runCurrent()
        coordinator.activate(preset.id)
        runCurrent()

        coordinator.next()
        runCurrent()
        advanceTimeBy(2_000)
        runCurrent()

        assertEquals(0, coordinator.state.value.activeRun?.currentStopIndex)
        assertNotNull(coordinator.state.value.errorMessage)
        assertEquals("living-room", activePlayerStore.activePlayer.value?.playerId)
    }

    @Test
    fun savesEditsAndRemovesPresetsWithoutChangingTheActiveRouteSnapshot() = runTest {
        val connection = LmsServerConnection("lms.local")
        val endpointKey = connection.endpointKey()
        val repository = MemoryJourneyRepository()
        val activePlayerStore = LmsActivePlayerStore()
        val coordinator = JourneyCoordinator(
            journeyRepository = repository,
            playerGroupRepository = MemoryGroupRepository(emptyList()),
            playerDirectory = LmsPlayerDirectory {
                listOf(LmsPlayer("living-room", "Living Room", "model", true, true))
            },
            playbackTransferCoordinator = LmsPlaybackTransferCoordinator(UnusedRemoteGateway()),
            activePlayerStore = activePlayerStore,
            scope = backgroundScope
        )
        activePlayerStore.select(
            LmsActivePlayer(connection, "living-room", "Living Room", selectionOrigin = ActivePlayerSelectionOrigin.RESTORE)
        )
        runCurrent()
        val stops = listOf(
            JourneyStop("living", JourneyDestination.Player("living-room")),
            JourneyStop("office", JourneyDestination.Player("office"))
        )

        coordinator.savePreset("Evening", stops)
        runCurrent()

        val preset = coordinator.state.value.presets.single()
        assertEquals("Journey saved.", coordinator.state.value.statusMessage)
        assertEquals(listOf(preset), coordinator.state.value.matchingPresets)

        coordinator.activate(preset.id)
        runCurrent()
        coordinator.setEnabled(false)
        runCurrent()
        assertEquals("Journey mode off.", coordinator.state.value.statusMessage)

        coordinator.savePreset("Revised evening", stops, preset.id)
        runCurrent()
        assertEquals("Revised evening", coordinator.state.value.presets.single().name)
        assertEquals("Evening", coordinator.state.value.activeRun?.presetName)

        coordinator.removePreset(preset.id)
        runCurrent()
        assertTrue(coordinator.state.value.presets.isEmpty())
        assertEquals(preset.id, coordinator.state.value.activeRun?.presetId)
        assertEquals("Journey removed.", coordinator.state.value.statusMessage)

        coordinator.removePreset(preset.id)
        runCurrent()
        assertEquals("This saved journey is no longer available.", coordinator.state.value.errorMessage)
        coordinator.clearMessages()
        assertNull(coordinator.state.value.errorMessage)
        assertNull(coordinator.state.value.statusMessage)
    }

    @Test
    fun canSkipToFutureStopsAndPreviousDoesNotWrapAtTheStart() = runTest {
        val connection = LmsServerConnection("lms.local")
        val endpointKey = connection.endpointKey()
        val repository = MemoryJourneyRepository()
        val preset = repository.savePreset(
            endpointKey,
            "Rooms",
            listOf(
                JourneyStop("living", JourneyDestination.Player("living-room")),
                JourneyStop("kitchen", JourneyDestination.Player("kitchen")),
                JourneyStop("office", JourneyDestination.Player("office"))
            )
        )
        val activePlayerStore = LmsActivePlayerStore()
        val coordinator = JourneyCoordinator(
            journeyRepository = repository,
            playerGroupRepository = MemoryGroupRepository(emptyList()),
            playerDirectory = LmsPlayerDirectory {
                listOf(
                    LmsPlayer("living-room", "Living Room", "model", true, true),
                    LmsPlayer("kitchen", "Kitchen", "model", true, true),
                    LmsPlayer("office", "Office", "model", true, true)
                )
            },
            playbackTransferCoordinator = LmsPlaybackTransferCoordinator(
                JourneyTransferGateway(destinationMatches = true)
            ),
            activePlayerStore = activePlayerStore,
            scope = backgroundScope
        )
        activePlayerStore.select(
            LmsActivePlayer(connection, "living-room", "Living Room", selectionOrigin = ActivePlayerSelectionOrigin.RESTORE)
        )
        runCurrent()
        coordinator.activate(preset.id)
        runCurrent()

        coordinator.selectStop(2)
        runCurrent()
        assertEquals(2, coordinator.state.value.activeRun?.currentStopIndex)

        coordinator.previous()
        runCurrent()
        assertEquals(1, coordinator.state.value.activeRun?.currentStopIndex)
        coordinator.previous()
        runCurrent()
        assertEquals(0, coordinator.state.value.activeRun?.currentStopIndex)
        coordinator.previous()
        runCurrent()
        assertEquals(0, coordinator.state.value.activeRun?.currentStopIndex)

        coordinator.selectStop(-1)
        runCurrent()
        assertEquals("Journey stop is outside the route.", coordinator.state.value.errorMessage)
        coordinator.clearMessages()
        coordinator.setEnabled(false)
        runCurrent()
        coordinator.selectStop(1)
        runCurrent()
        assertEquals("Turn on journey mode to move between stops.", coordinator.state.value.errorMessage)
    }

    @Test
    fun reportsMissingRoutesAndUnreachablePlayerOrGroupStops() = runTest {
        val connection = LmsServerConnection("lms.local")
        val endpointKey = connection.endpointKey()
        val group = SavedLmsPlayerGroup(
            id = "kitchen-group",
            endpointKey = endpointKey,
            name = "Kitchen speakers",
            playerIds = listOf("kitchen", "dining-room")
        )
        val repository = MemoryJourneyRepository()
        val preset = repository.savePreset(
            endpointKey,
            "Rooms",
            listOf(
                JourneyStop("living", JourneyDestination.Player("living-room")),
                JourneyStop("kitchen", JourneyDestination.Player("kitchen")),
                JourneyStop("group", JourneyDestination.SavedGroup(group.id))
            )
        )
        val activePlayerStore = LmsActivePlayerStore()
        val coordinator = JourneyCoordinator(
            journeyRepository = repository,
            playerGroupRepository = MemoryGroupRepository(listOf(group)),
            playerDirectory = LmsPlayerDirectory {
                listOf(
                    LmsPlayer("living-room", "Living Room", "model", true, true),
                    LmsPlayer("kitchen", "Kitchen", "model", false, false)
                )
            },
            playbackTransferCoordinator = LmsPlaybackTransferCoordinator(UnusedRemoteGateway()),
            activePlayerStore = activePlayerStore,
            scope = backgroundScope
        )
        activePlayerStore.select(
            LmsActivePlayer(connection, "living-room", "Living Room", selectionOrigin = ActivePlayerSelectionOrigin.RESTORE)
        )
        runCurrent()

        coordinator.next()
        runCurrent()
        assertEquals("Choose a journey before moving between stops.", coordinator.state.value.errorMessage)
        coordinator.clearMessages()
        coordinator.activate("missing")
        runCurrent()
        assertEquals("This saved journey is no longer available.", coordinator.state.value.errorMessage)
        coordinator.clearMessages()
        coordinator.activate(preset.id)
        runCurrent()

        coordinator.next()
        runCurrent()
        assertEquals("This player is not connected.", coordinator.state.value.errorMessage)
        assertEquals(0, coordinator.state.value.activeRun?.currentStopIndex)
        coordinator.clearMessages()
        coordinator.selectStop(2)
        runCurrent()
        assertEquals("No players in this saved group are connected.", coordinator.state.value.errorMessage)
        assertEquals(0, coordinator.state.value.activeRun?.currentStopIndex)
    }

    @Test
    fun restoringTheCurrentJourneyStopPreservesModeAndDisconnectClearsState() = runTest {
        val connection = LmsServerConnection("lms.local")
        val endpointKey = connection.endpointKey()
        val stops = listOf(
            JourneyStop("living", JourneyDestination.Player("living-room")),
            JourneyStop("office", JourneyDestination.Player("office"))
        )
        val repository = MemoryJourneyRepository()
        val savedRun = ActiveJourneyRun(
            endpointKey = endpointKey,
            presetId = "evening",
            presetName = "Evening",
            stops = stops,
            currentStopIndex = 0,
            isEnabled = true
        )
        repository.saveActiveRun(endpointKey, savedRun)
        assertEquals(savedRun, JourneyEndpointState(activeRun = savedRun).enabledJourney)
        assertNull(JourneyEndpointState(activeRun = savedRun.copy(isEnabled = false)).enabledJourney)
        val activePlayerStore = LmsActivePlayerStore()
        val coordinator = JourneyCoordinator(
            journeyRepository = repository,
            playerGroupRepository = MemoryGroupRepository(emptyList()),
            playerDirectory = LmsPlayerDirectory { emptyList() },
            playbackTransferCoordinator = LmsPlaybackTransferCoordinator(UnusedRemoteGateway()),
            activePlayerStore = activePlayerStore,
            scope = backgroundScope
        )
        activePlayerStore.select(
            LmsActivePlayer(connection, "living-room", "Living Room", selectionOrigin = ActivePlayerSelectionOrigin.RESTORE)
        )
        runCurrent()

        assertTrue(coordinator.state.value.activeRun?.isEnabled == true)
        assertTrue(coordinator.state.value.matchingPresets.isEmpty())

        activePlayerStore.clear()
        runCurrent()

        assertNull(coordinator.state.value.endpointKey)
        assertTrue(coordinator.state.value.presets.isEmpty())
        assertNull(coordinator.state.value.activeRun)
        assertNull(coordinator.state.value.currentDestination)
        assertTrue(coordinator.state.value.playerGroups.isEmpty())
    }

    @Test
    fun activationAndReenablingRequireTheCurrentRoomToBelongToTheRoute() = runTest {
        val connection = LmsServerConnection("lms.local")
        val endpointKey = connection.endpointKey()
        val repository = MemoryJourneyRepository()
        val preset = repository.savePreset(
            endpointKey,
            "Rooms",
            listOf(
                JourneyStop("living", JourneyDestination.Player("living-room")),
                JourneyStop("kitchen", JourneyDestination.Player("kitchen"))
            )
        )
        val activePlayerStore = LmsActivePlayerStore()
        val coordinator = JourneyCoordinator(
            journeyRepository = repository,
            playerGroupRepository = MemoryGroupRepository(emptyList()),
            playerDirectory = LmsPlayerDirectory {
                listOf(
                    LmsPlayer("living-room", "Living Room", "model", true, true),
                    LmsPlayer("kitchen", "Kitchen", "model", true, true),
                    LmsPlayer("office", "Office", "model", true, true)
                )
            },
            playbackTransferCoordinator = LmsPlaybackTransferCoordinator(UnusedRemoteGateway()),
            activePlayerStore = activePlayerStore,
            scope = backgroundScope
        )

        coordinator.activate(preset.id)
        runCurrent()
        assertEquals(
            "Connect to a server and choose a player first.",
            coordinator.state.value.errorMessage
        )

        activePlayerStore.select(
            LmsActivePlayer(connection, "office", "Office", selectionOrigin = ActivePlayerSelectionOrigin.RESTORE)
        )
        runCurrent()
        coordinator.activate(preset.id)
        runCurrent()
        assertEquals("The current room is not part of this journey.", coordinator.state.value.errorMessage)
        coordinator.setEnabled(true)
        runCurrent()
        assertEquals("Choose a journey before enabling journey mode.", coordinator.state.value.errorMessage)

        activePlayerStore.select(
            LmsActivePlayer(connection, "living-room", "Living Room", selectionOrigin = ActivePlayerSelectionOrigin.RESTORE)
        )
        runCurrent()
        coordinator.activate(preset.id)
        runCurrent()
        activePlayerStore.select(
            LmsActivePlayer(connection, "office", "Office", selectionOrigin = ActivePlayerSelectionOrigin.USER)
        )
        runCurrent()
        coordinator.setEnabled(true)
        runCurrent()
        assertEquals("The current room is not part of this journey.", coordinator.state.value.errorMessage)
    }

    @Test
    fun reportsPlayerRefreshAndJourneyStorageFailures() = runTest {
        val connection = LmsServerConnection("lms.local")
        val refreshStore = LmsActivePlayerStore()
        val refreshCoordinator = JourneyCoordinator(
            journeyRepository = MemoryJourneyRepository(),
            playerGroupRepository = MemoryGroupRepository(emptyList()),
            playerDirectory = LmsPlayerDirectory { error("player service unavailable") },
            playbackTransferCoordinator = LmsPlaybackTransferCoordinator(UnusedRemoteGateway()),
            activePlayerStore = refreshStore,
            scope = backgroundScope
        )
        refreshStore.select(LmsActivePlayer(connection, "living-room", "Living Room"))
        runCurrent()
        assertEquals(
            "Could not refresh player names: player service unavailable",
            refreshCoordinator.state.value.errorMessage
        )

        val storageStore = LmsActivePlayerStore()
        val storageCoordinator = JourneyCoordinator(
            journeyRepository = FailingJourneyRepository(),
            playerGroupRepository = MemoryGroupRepository(emptyList()),
            playerDirectory = LmsPlayerDirectory { emptyList() },
            playbackTransferCoordinator = LmsPlaybackTransferCoordinator(UnusedRemoteGateway()),
            activePlayerStore = storageStore,
            scope = backgroundScope
        )
        storageStore.select(LmsActivePlayer(connection, "living-room", "Living Room"))
        runCurrent()
        assertEquals(
            "Could not load journeys: saved journeys unavailable",
            storageCoordinator.state.value.errorMessage
        )
    }

    private class FailingJourneyRepository : JourneyRepository {
        override fun observeEndpoint(endpointKey: String): Flow<JourneyEndpointState> =
            flow { throw IllegalStateException("saved journeys unavailable") }

        override suspend fun savePreset(
            endpointKey: String,
            name: String,
            stops: List<JourneyStop>,
            presetId: String?
        ): JourneyPreset = error("Not used by this test.")

        override suspend fun removePreset(endpointKey: String, presetId: String): Boolean =
            error("Not used by this test.")

        override suspend fun saveActiveRun(endpointKey: String, activeRun: ActiveJourneyRun?) =
            error("Not used by this test.")
    }

    private class MemoryJourneyRepository : JourneyRepository {
        private val states = mutableMapOf<String, MutableStateFlow<JourneyEndpointState>>()

        override fun observeEndpoint(endpointKey: String): Flow<JourneyEndpointState> =
            stateFor(endpointKey)

        override suspend fun savePreset(
            endpointKey: String,
            name: String,
            stops: List<JourneyStop>,
            presetId: String?
        ): JourneyPreset {
            val id = presetId ?: "preset-${stateFor(endpointKey).value.presets.size}"
            val preset = JourneyPreset(id, endpointKey, name.trim(), stops.toList())
            val state = stateFor(endpointKey)
            state.value = state.value.copy(
                presets = (state.value.presets.filterNot { it.id == id } + preset)
            )
            return preset
        }

        override suspend fun removePreset(endpointKey: String, presetId: String): Boolean {
            val state = stateFor(endpointKey)
            val presets = state.value.presets.filterNot { it.id == presetId }
            if (presets.size == state.value.presets.size) return false
            state.value = state.value.copy(presets = presets)
            return true
        }

        override suspend fun saveActiveRun(endpointKey: String, activeRun: ActiveJourneyRun?) {
            val state = stateFor(endpointKey)
            state.value = state.value.copy(activeRun = activeRun)
        }

        private fun stateFor(endpointKey: String): MutableStateFlow<JourneyEndpointState> =
            states.getOrPut(endpointKey) { MutableStateFlow(JourneyEndpointState()) }
    }

    private class MemoryGroupRepository(
        initialGroups: List<SavedLmsPlayerGroup>
    ) : PlayerGroupRepository {
        private val groups = MutableStateFlow(initialGroups)

        override fun observeGroups(endpointKey: String): Flow<List<SavedLmsPlayerGroup>> =
            groups.map { values -> values.filter { it.endpointKey == endpointKey } }

        override suspend fun saveGroup(
            endpointKey: String,
            name: String,
            playerIds: List<String>
        ): SavedLmsPlayerGroup = error("Not used by this test.")

        override suspend fun updateGroup(
            endpointKey: String,
            groupId: String,
            name: String,
            playerIds: List<String>
        ): Boolean = error("Not used by this test.")

        override suspend fun removeGroup(endpointKey: String, groupId: String): Boolean =
            error("Not used by this test.")
    }

    private class UnusedRemoteGateway : LmsPlayerRemoteGateway {
        override suspend fun getPlayerStatus(
            connection: LmsServerConnection,
            playerId: String
        ): LmsPlayerStatus = error("Not used by this test.")

        override suspend fun getSyncGroupMembers(
            connection: LmsServerConnection,
            playerId: String
        ): List<String> = error("Not used by this test.")

        override suspend fun getSyncGroups(connection: LmsServerConnection): List<LmsSyncGroup> =
            error("Not used by this test.")

        override suspend fun syncPlayers(
            connection: LmsServerConnection,
            leaderPlayerId: String,
            memberPlayerId: String
        ) = error("Not used by this test.")

        override suspend fun unsyncPlayer(connection: LmsServerConnection, playerId: String) =
            error("Not used by this test.")

        override suspend fun getPlayerQueue(
            connection: LmsServerConnection,
            playerId: String,
            offset: Int,
            limit: Int
        ): LmsPlayerQueuePage = error("Not used by this test.")

        override suspend fun addQueueItem(
            connection: LmsServerConnection,
            playerId: String,
            item: LmsLibraryItem,
            position: LmsQueueAddPosition
        ) = error("Not used by this test.")

        override suspend fun removeQueueItem(
            connection: LmsServerConnection,
            playerId: String,
            index: Int
        ) = error("Not used by this test.")

        override suspend fun moveQueueItem(
            connection: LmsServerConnection,
            playerId: String,
            fromIndex: Int,
            toIndex: Int
        ) = error("Not used by this test.")

        override suspend fun getPlayerMixerState(
            connection: LmsServerConnection,
            playerId: String
        ): LmsPlayerMixerState = error("Not used by this test.")

        override suspend fun getPlayerPlaybackOptions(
            connection: LmsServerConnection,
            playerId: String
        ): LmsPlayerPlaybackOptions = error("Not used by this test.")

        override suspend fun sendCommand(
            connection: LmsServerConnection,
            playerId: String,
            command: LmsPlayerCommand
        ) = error("Not used by this test.")
    }

    private class JourneyTransferGateway(
        private val destinationMatches: Boolean
    ) : LmsPlayerRemoteGateway {
        private val sourceStatus = LmsPlayerStatus(
            mode = LmsPlaybackMode.PLAYING,
            title = "Song",
            artist = "Artist",
            album = "Album",
            positionSeconds = 12.0,
            durationSeconds = 240.0,
            canSeek = true,
            trackId = "track-1"
        )
        private var syncGroup: LmsSyncGroup? = null

        override suspend fun getPlayerStatus(
            connection: LmsServerConnection,
            playerId: String
        ): LmsPlayerStatus = if (playerId == "kitchen" && !destinationMatches) {
            sourceStatus.copy(title = "Different", trackId = "different")
        } else {
            sourceStatus
        }

        override suspend fun getSyncGroupMembers(
            connection: LmsServerConnection,
            playerId: String
        ): List<String> = syncGroup?.playerIds?.takeIf { playerId in it }.orEmpty()

        override suspend fun getSyncGroups(connection: LmsServerConnection): List<LmsSyncGroup> =
            listOfNotNull(syncGroup)

        override suspend fun syncPlayers(
            connection: LmsServerConnection,
            leaderPlayerId: String,
            memberPlayerId: String
        ) {
            syncGroup = LmsSyncGroup(listOf(leaderPlayerId, memberPlayerId))
        }

        override suspend fun unsyncPlayer(connection: LmsServerConnection, playerId: String) {
            val remaining = syncGroup?.playerIds?.filterNot { it == playerId }.orEmpty()
            syncGroup = remaining.takeIf { it.size >= 2 }?.let(::LmsSyncGroup)
        }

        override suspend fun getPlayerQueue(
            connection: LmsServerConnection,
            playerId: String,
            offset: Int,
            limit: Int
        ): LmsPlayerQueuePage = error("Not used by this test.")

        override suspend fun addQueueItem(
            connection: LmsServerConnection,
            playerId: String,
            item: LmsLibraryItem,
            position: LmsQueueAddPosition
        ) = error("Not used by this test.")

        override suspend fun removeQueueItem(
            connection: LmsServerConnection,
            playerId: String,
            index: Int
        ) = error("Not used by this test.")

        override suspend fun moveQueueItem(
            connection: LmsServerConnection,
            playerId: String,
            fromIndex: Int,
            toIndex: Int
        ) = error("Not used by this test.")

        override suspend fun getPlayerMixerState(
            connection: LmsServerConnection,
            playerId: String
        ): LmsPlayerMixerState = error("Not used by this test.")

        override suspend fun getPlayerPlaybackOptions(
            connection: LmsServerConnection,
            playerId: String
        ): LmsPlayerPlaybackOptions = error("Not used by this test.")

        override suspend fun sendCommand(
            connection: LmsServerConnection,
            playerId: String,
            command: LmsPlayerCommand
        ) = Unit
    }
}
