package com.ryanmorrisroe.lyriamp.data.lms

import com.ryanmorrisroe.lyriamp.logging.AppLog
import com.ryanmorrisroe.lyriamp.logging.AppLogTags
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

data class LmsPlaybackTransferResult(
    val leaderPlayerId: String,
    val playerIds: List<String>
)

class LmsPlaybackTransferFailure(
    val transferFailure: Exception,
    val rollbackFailure: Exception?
) : Exception(
    if (rollbackFailure == null) {
        "Playback transfer failed; the original player groups were restored."
    } else {
        "Playback transfer failed and the original player groups could not be restored."
    },
    transferFailure
) {
    init {
        rollbackFailure?.let(::addSuppressed)
    }
}

class LmsPlaybackTransferCoordinator(
    private val playerRemoteGateway: LmsPlayerRemoteGateway
) {
    suspend fun move(
        connection: LmsServerConnection,
        sourcePlayerId: String,
        destinationPlayerIds: List<String>,
        onCommandStarted: () -> Unit = {}
    ): LmsPlaybackTransferResult {
        require(sourcePlayerId.isNotBlank()) { "Source player ID cannot be blank." }
        val targetPlayerIds = destinationPlayerIds.distinct()
        require(targetPlayerIds.isNotEmpty()) { "A playback destination is required." }

        val syncGroups = playerRemoteGateway.getSyncGroups(connection)
        val sourceGroup = syncGroups.firstOrNull { sourcePlayerId in it.playerIds }
        val sourceLeaderId = sourceGroup?.leaderPlayerId ?: sourcePlayerId
        val sourcePlayerIds = sourceGroup?.playerIds ?: listOf(sourcePlayerId)
        val sourceStatus = playerRemoteGateway.getPlayerStatus(connection, sourceLeaderId)
        if (sourceStatus.mode == LmsPlaybackMode.UNKNOWN) {
            throw LmsProtocolException("Could not verify the current playback state.")
        }

        val targetPlayerIdSet = targetPlayerIds.toSet()
        val originalDestinationGroups = syncGroups.filter { group ->
            group.playerIds.any(targetPlayerIdSet::contains)
        }
        val restorationPlayerIds = (
            sourcePlayerIds +
                targetPlayerIds +
                originalDestinationGroups.flatMap(LmsSyncGroup::playerIds)
            ).toSet()
        val targetLeaderId = if (sourceLeaderId in targetPlayerIds) {
            sourceLeaderId
        } else {
            targetPlayerIds.first()
        }
        val sourceOnlyPlayerIds = sourcePlayerIds.filterNot(targetPlayerIds.toSet()::contains)
        val currentGroupPlayerIds = sourcePlayerIds.toMutableSet()

        var mutationStarted = false
        var transferCommitted = false
        try {
            if (targetLeaderId !in currentGroupPlayerIds) {
                mutationStarted = true
                onCommandStarted()
                playerRemoteGateway.syncPlayers(connection, sourceLeaderId, targetLeaderId)
                currentGroupPlayerIds += targetLeaderId
            }

            targetPlayerIds.filterNot { it == targetLeaderId }.forEach { playerId ->
                if (playerId !in currentGroupPlayerIds) {
                    mutationStarted = true
                    onCommandStarted()
                    playerRemoteGateway.syncPlayers(connection, sourceLeaderId, playerId)
                    currentGroupPlayerIds += playerId
                }
            }

            awaitMatchingPlayback(connection, sourceStatus, targetLeaderId)
            val remainingSourceOnly = sourceOnlyPlayerIds.filter(currentGroupPlayerIds::contains)
            remainingSourceOnly.filterNot { it == sourceLeaderId }.forEach { playerId ->
                mutationStarted = true
                onCommandStarted()
                playerRemoteGateway.unsyncPlayer(connection, playerId)
                currentGroupPlayerIds.remove(playerId)
            }
            verifySyncGroup(
                connection = connection,
                expectedLeaderId = sourceLeaderId,
                expectedPlayerIds = targetPlayerIds.toSet() + sourceLeaderId
            )
            if (targetLeaderId != sourceLeaderId) {
                mutationStarted = true
                onCommandStarted()
                playerRemoteGateway.unsyncPlayer(connection, sourceLeaderId)
                verifySyncGroup(
                    connection = connection,
                    expectedLeaderId = targetLeaderId,
                    expectedPlayerIds = targetPlayerIds.toSet()
                )
                awaitMatchingPlayback(connection, sourceStatus, targetLeaderId)
            }
            transferCommitted = true
            sourceOnlyPlayerIds.forEach { playerId ->
                onCommandStarted()
                playerRemoteGateway.sendCommand(connection, playerId, LmsPlayerCommand.Stop)
            }

            return LmsPlaybackTransferResult(targetLeaderId, targetPlayerIds)
        } catch (exception: CancellationException) {
            if (mutationStarted && !transferCommitted) {
                try {
                    withContext(NonCancellable) {
                        withTimeout(TRANSFER_ROLLBACK_TIMEOUT_MS) {
                            restoreOriginalSyncGroups(
                                connection = connection,
                                originalGroups = syncGroups,
                                affectedPlayerIds = restorationPlayerIds
                            )
                        }
                    }
                } catch (rollbackException: Exception) {
                    exception.addSuppressed(rollbackException)
                    AppLog.warning(
                        AppLogTags.CONNECTION,
                        "player.transfer.rollback_after_cancellation_failed",
                        rollbackException
                    )
                }
            }
            throw exception
        } catch (exception: Exception) {
            if (!mutationStarted || transferCommitted) throw exception

            val rollbackFailure = try {
                withTimeout(TRANSFER_ROLLBACK_TIMEOUT_MS) {
                    restoreOriginalSyncGroups(
                        connection = connection,
                        originalGroups = syncGroups,
                        affectedPlayerIds = restorationPlayerIds
                    )
                }
                null
            } catch (rollbackException: Exception) {
                rollbackException
            }
            throw LmsPlaybackTransferFailure(exception, rollbackFailure)
        }
    }

    private suspend fun restoreOriginalSyncGroups(
        connection: LmsServerConnection,
        originalGroups: List<LmsSyncGroup>,
        affectedPlayerIds: Set<String>
    ) {
        val expectedGroups = originalGroups
            .filter { group -> group.playerIds.any(affectedPlayerIds::contains) }
            .map { it.playerIds.toSet() }
            .toSet()
        val currentGroups = playerRemoteGateway.getSyncGroups(connection)
        val affectedCurrentGroups = currentGroups.filter { group ->
            group.playerIds.any(affectedPlayerIds::contains)
        }
        if (affectedCurrentGroups.map { it.playerIds.toSet() }.toSet() == expectedGroups) return

        val unexpectedPlayers = affectedCurrentGroups
            .flatMap(LmsSyncGroup::playerIds)
            .toSet() - affectedPlayerIds
        if (unexpectedPlayers.isNotEmpty()) {
            throw LmsProtocolException(
                "Player groups changed during transfer; automatic restoration could affect other players."
            )
        }

        affectedCurrentGroups
            .flatMap(LmsSyncGroup::playerIds)
            .distinct()
            .forEach { playerId -> playerRemoteGateway.unsyncPlayer(connection, playerId) }
        originalGroups
            .filter { group -> group.playerIds.any(affectedPlayerIds::contains) }
            .forEach { group ->
                group.playerIds.drop(1).forEach { playerId ->
                    playerRemoteGateway.syncPlayers(connection, group.leaderPlayerId, playerId)
                }
            }

        val restoredGroups = playerRemoteGateway.getSyncGroups(connection)
            .filter { group -> group.playerIds.any(affectedPlayerIds::contains) }
            .map { it.playerIds.toSet() }
            .toSet()
        if (restoredGroups != expectedGroups) {
            throw LmsProtocolException("LMS did not restore the original player groups.")
        }
    }

    private suspend fun awaitMatchingPlayback(
        connection: LmsServerConnection,
        sourceStatus: LmsPlayerStatus,
        destinationLeaderId: String
    ) {
        repeat(PLAYBACK_HANDOFF_STATUS_ATTEMPTS) { attempt ->
            val destinationStatus =
                playerRemoteGateway.getPlayerStatus(connection, destinationLeaderId)
            if (sourceStatus.matchesTransferredPlayback(destinationStatus)) return
            if (attempt < PLAYBACK_HANDOFF_STATUS_ATTEMPTS - 1) {
                delay(PLAYBACK_HANDOFF_STATUS_INTERVAL_MS)
            }
        }
        throw LmsProtocolException("The destination did not start the current playback.")
    }

    private suspend fun verifySyncGroup(
        connection: LmsServerConnection,
        expectedLeaderId: String,
        expectedPlayerIds: Set<String>
    ) {
        if (expectedPlayerIds.size == 1) {
            val groups = playerRemoteGateway.getSyncGroups(connection)
            if (groups.none { expectedLeaderId in it.playerIds }) return
            throw LmsProtocolException("LMS did not separate the destination player.")
        }
        val group = playerRemoteGateway.getSyncGroups(connection)
            .firstOrNull { expectedLeaderId in it.playerIds }
            ?: throw LmsProtocolException("LMS did not create the requested sync group.")
        if (group.leaderPlayerId != expectedLeaderId || group.playerIds.toSet() != expectedPlayerIds) {
            throw LmsProtocolException("LMS did not apply the requested player group and leader.")
        }
    }

    private fun LmsPlayerStatus.matchesTransferredPlayback(other: LmsPlayerStatus): Boolean {
        if (mode != other.mode) return false
        if (mode == LmsPlaybackMode.STOPPED) return true
        val currentTrackId = trackId?.takeIf(String::isNotBlank)
        val otherTrackId = other.trackId?.takeIf(String::isNotBlank)
        if (currentTrackId != null && otherTrackId != null) return currentTrackId == otherTrackId
        val currentTitle = title?.takeIf(String::isNotBlank) ?: return false
        val otherTitle = other.title?.takeIf(String::isNotBlank) ?: return false
        return currentTitle.equals(otherTitle, ignoreCase = true) &&
            (artist.isNullOrBlank() || other.artist.isNullOrBlank() ||
                artist.equals(other.artist, ignoreCase = true))
    }

    private companion object {
        const val PLAYBACK_HANDOFF_STATUS_ATTEMPTS = 5
        const val PLAYBACK_HANDOFF_STATUS_INTERVAL_MS = 300L
        const val TRANSFER_ROLLBACK_TIMEOUT_MS = 30_000L
    }
}
