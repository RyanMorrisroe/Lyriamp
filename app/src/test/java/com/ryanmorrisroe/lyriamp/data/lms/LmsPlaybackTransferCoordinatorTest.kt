package com.ryanmorrisroe.lyriamp.data.lms

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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

        var failure: LmsPlaybackTransferFailure? = null
        try {
            coordinator.move(
                connection = LmsServerConnection("lms.local"),
                sourcePlayerId = "source",
                destinationPlayerIds = listOf("target"),
                onCommandStarted = { commandsStarted = true }
            )
        } catch (exception: LmsPlaybackTransferFailure) {
            failure = exception
        }

        assertTrue(commandsStarted)
        assertEquals("The destination did not start the current playback.", failure?.transferFailure?.message)
        assertEquals(null, failure?.rollbackFailure)
        assertFalse(gateway.stoppedPlayerIds.isNotEmpty())
        assertTrue(gateway.syncGroups.isEmpty())
    }

    @Test
    fun restoresTheOriginalSourceAndDestinationGroupsWhenPlaybackCannotBeVerified() = runTest {
        val originalGroups = listOf(
            LmsSyncGroup(listOf("source", "source-room")),
            LmsSyncGroup(listOf("target", "target-room"))
        )
        val gateway = TransferGateway(
            destinationMatches = false,
            initialSyncGroups = originalGroups
        )

        var failure: LmsPlaybackTransferFailure? = null
        try {
            LmsPlaybackTransferCoordinator(gateway).move(
                connection = LmsServerConnection("lms.local"),
                sourcePlayerId = "source",
                destinationPlayerIds = listOf("target")
            )
        } catch (exception: LmsPlaybackTransferFailure) {
            failure = exception
        }

        assertNotNull(failure)
        assertEquals(null, failure?.rollbackFailure)
        assertEquals(originalGroups, gateway.syncGroups)
        assertFalse(gateway.stoppedPlayerIds.isNotEmpty())
    }

    @Test
    fun reportsWhenOriginalGroupsCannotBeRestored() = runTest {
        val gateway = TransferGateway(
            destinationMatches = false,
            failRestoration = true
        )

        var failure: LmsPlaybackTransferFailure? = null
        try {
            LmsPlaybackTransferCoordinator(gateway).move(
                connection = LmsServerConnection("lms.local"),
                sourcePlayerId = "source",
                destinationPlayerIds = listOf("target")
            )
        } catch (exception: LmsPlaybackTransferFailure) {
            failure = exception
        }

        assertNotNull(failure?.rollbackFailure)
        assertTrue(failure?.message?.contains("could not be restored") == true)
        assertFalse(gateway.stoppedPlayerIds.isNotEmpty())
    }

    private class TransferGateway(
        private val destinationMatches: Boolean,
        initialSyncGroups: List<LmsSyncGroup> = emptyList(),
        private val failRestoration: Boolean = false
    ) : LmsPlayerRemoteGateway {
        var syncGroups: List<LmsSyncGroup> = initialSyncGroups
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
            val groupsToMerge = syncGroups.filter { group ->
                leaderPlayerId in group.playerIds || memberPlayerId in group.playerIds
            }
            val mergedPlayerIds = buildList {
                add(leaderPlayerId)
                groupsToMerge.flatMap(LmsSyncGroup::playerIds).forEach(::add)
                add(memberPlayerId)
            }.distinct()
            syncGroups = syncGroups.filterNot(groupsToMerge::contains) +
                LmsSyncGroup(mergedPlayerIds)
        }

        override suspend fun unsyncPlayer(connection: LmsServerConnection, playerId: String) {
            if (failRestoration) throw IllegalStateException("Could not restore player groups.")
            val group = syncGroups.firstOrNull { playerId in it.playerIds } ?: return
            val remaining = group.playerIds.filterNot { it == playerId }
            syncGroups = syncGroups.filterNot { it == group } + if (remaining.size >= 2) {
                val nextLeader = group.leaderPlayerId.takeIf(remaining::contains) ?: remaining.first()
                listOf(LmsSyncGroup(listOf(nextLeader) + remaining.filterNot { it == nextLeader }))
            } else {
                emptyList()
            }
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
