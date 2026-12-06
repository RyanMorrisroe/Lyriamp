package com.ryanmorrisroe.lyriamp.data.lms

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LmsPlaybackTransferCoordinatorTest {
    @Test
    fun movesPlaybackAndReturnsOnlyAfterDestinationAndGroupAreVerified() = runTest {
        val gateway = TransferGateway(destinationMatches = true)
        val coordinator = LmsPlaybackTransferCoordinator(gateway)
        var commandsStarted = false

        val result = coordinator.move(
            connection = LmsServerConnection("lms.local"),
            sourcePlayerId = "source",
            destinationPlayerIds = listOf("target"),
            onCommandStarted = { commandsStarted = true }
        )

        assertTrue(commandsStarted)
        assertEquals(LmsPlaybackTransferResult("target", listOf("target")), result)
        assertEquals(listOf("source"), gateway.stoppedPlayerIds)
        assertTrue(gateway.syncGroups.isEmpty())
    }

    @Test
    fun doesNotReportSuccessWhenDestinationPlaybackCannotBeVerified() = runTest {
        val gateway = TransferGateway(destinationMatches = false)
        val coordinator = LmsPlaybackTransferCoordinator(gateway)
        var commandsStarted = false

        var failure: LmsProtocolException? = null
        try {
            coordinator.move(
                connection = LmsServerConnection("lms.local"),
                sourcePlayerId = "source",
                destinationPlayerIds = listOf("target"),
                onCommandStarted = { commandsStarted = true }
            )
        } catch (exception: LmsProtocolException) {
            failure = exception
        }

        assertTrue(commandsStarted)
        assertEquals("The destination did not start the current playback.", failure?.message)
        assertFalse(gateway.stoppedPlayerIds.isNotEmpty())
    }

    private class TransferGateway(
        private val destinationMatches: Boolean
    ) : LmsPlayerRemoteGateway {
        var syncGroups: List<LmsSyncGroup> = emptyList()
            private set
        val stoppedPlayerIds = mutableListOf<String>()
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

        override suspend fun getPlayerStatus(
            connection: LmsServerConnection,
            playerId: String
        ): LmsPlayerStatus = if (playerId == "target" && !destinationMatches) {
            sourceStatus.copy(title = "Different song", trackId = "different-track")
        } else {
            sourceStatus
        }

        override suspend fun getSyncGroupMembers(
            connection: LmsServerConnection,
            playerId: String
        ): List<String> = syncGroups.firstOrNull { playerId in it.playerIds }?.playerIds.orEmpty()

        override suspend fun getSyncGroups(connection: LmsServerConnection): List<LmsSyncGroup> =
            syncGroups

        override suspend fun syncPlayers(
            connection: LmsServerConnection,
            leaderPlayerId: String,
            memberPlayerId: String
        ) {
            syncGroups = listOf(LmsSyncGroup(listOf(leaderPlayerId, memberPlayerId)))
        }

        override suspend fun unsyncPlayer(connection: LmsServerConnection, playerId: String) {
            val group = syncGroups.firstOrNull { playerId in it.playerIds } ?: return
            val remaining = group.playerIds.filterNot { it == playerId }
            syncGroups = if (remaining.size >= 2) listOf(LmsSyncGroup(remaining)) else emptyList()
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
        ) {
            if (command == LmsPlayerCommand.Stop) stoppedPlayerIds += playerId
        }
    }
}
