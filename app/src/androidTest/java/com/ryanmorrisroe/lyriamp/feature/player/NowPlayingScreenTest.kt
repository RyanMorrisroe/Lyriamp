package com.ryanmorrisroe.lyriamp.feature.player

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.unit.dp
import com.ryanmorrisroe.lyriamp.data.lms.LmsConnectionGateway
import com.ryanmorrisroe.lyriamp.data.lms.LmsLibraryItem
import com.ryanmorrisroe.lyriamp.data.lms.LmsPlayer
import com.ryanmorrisroe.lyriamp.data.lms.LmsPlayerCommand
import com.ryanmorrisroe.lyriamp.data.lms.LmsPlayerDirectory
import com.ryanmorrisroe.lyriamp.data.lms.LmsPlayerMixerState
import com.ryanmorrisroe.lyriamp.data.lms.LmsPlayerPlaybackOptions
import com.ryanmorrisroe.lyriamp.data.lms.LmsPlayerQueuePage
import com.ryanmorrisroe.lyriamp.data.lms.LmsPlayerRemoteGateway
import com.ryanmorrisroe.lyriamp.data.lms.LmsPlayerStatus
import com.ryanmorrisroe.lyriamp.data.lms.LmsPlaybackMode
import com.ryanmorrisroe.lyriamp.data.lms.LmsSyncGroup
import com.ryanmorrisroe.lyriamp.data.lms.LmsQueueAddPosition
import com.ryanmorrisroe.lyriamp.data.lms.LmsQueueItem
import com.ryanmorrisroe.lyriamp.data.lms.LmsRepeatMode
import com.ryanmorrisroe.lyriamp.data.lms.LmsServerConnection
import com.ryanmorrisroe.lyriamp.data.lms.LmsServerInfo
import com.ryanmorrisroe.lyriamp.data.lms.LmsShuffleMode
import com.ryanmorrisroe.lyriamp.data.lms.SavedLmsPlayerGroup
import com.ryanmorrisroe.lyriamp.feature.connection.ConnectionUiState
import com.ryanmorrisroe.lyriamp.feature.connection.ConnectionViewModel
import com.ryanmorrisroe.lyriamp.ui.theme.LyriampTheme
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class NowPlayingScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun downSwipeDismissesFullScreenNowPlaying() {
        val remote = FakePlayerRemoteGateway()
        val viewModel = connectedViewModel(compose, remote)
        var dismissals = 0

        compose.setContent {
            LyriampTheme(dynamicColor = false) {
                NowPlayingScreen(
                    player = null,
                    connectionViewModel = viewModel,
                    onBack = { dismissals++ },
                    onOpenPlayers = {},
                    onAddToQueue = {},
                    onOpenQueue = {},
                    onOpenArtist = {},
                    onOpenAlbum = {}
                )
            }
        }

        compose.onNodeWithTag("now-playing-screen").performTouchInput {
            down(center)
            moveBy(Offset(0f, -200f), delayMillis = 400)
            up()
        }
        compose.runOnIdle { assertEquals(0, dismissals) }

        compose.onNodeWithTag("now-playing-dismiss-handle").performTouchInput {
            down(center)
            moveBy(Offset(0f, 20f), delayMillis = 100)
            up()
        }
        compose.runOnIdle { assertEquals(0, dismissals) }

        compose.onNodeWithTag("now-playing-dismiss-handle").performTouchInput {
            down(center)
            moveBy(Offset(0f, 200f), delayMillis = 400)
            up()
        }
        compose.runOnIdle { assertEquals(1, dismissals) }
    }

    @Test
    fun artworkDownSwipeDismissesOnlyWhenStartedAtTop() {
        val remote = FakePlayerRemoteGateway()
        val viewModel = connectedViewModel(compose, remote)
        var dismissals = 0

        compose.setContent {
            LyriampTheme(dynamicColor = false) {
                NowPlayingScreen(
                    player = null,
                    connectionViewModel = viewModel,
                    onBack = { dismissals++ },
                    onOpenPlayers = {},
                    onAddToQueue = {},
                    onOpenQueue = {},
                    onOpenArtist = {},
                    onOpenAlbum = {}
                )
            }
        }

        compose.onNodeWithTag("now-playing-screen").performTouchInput {
            down(center)
            moveBy(Offset(0f, -200f), delayMillis = 400)
            up()
        }
        compose.runOnIdle { }

        compose.onNodeWithTag("now-playing-artwork").performTouchInput {
            down(center)
            moveBy(Offset(0f, 200f), delayMillis = 400)
            up()
        }
        compose.runOnIdle { assertEquals(0, dismissals) }

        compose.onNodeWithTag("now-playing-screen").performTouchInput {
            down(center)
            moveBy(Offset(0f, 400f), delayMillis = 400)
            up()
        }
        compose.runOnIdle { }

        compose.onNodeWithTag("now-playing-artwork").performTouchInput {
            down(center)
            moveBy(Offset(0f, 200f), delayMillis = 400)
            up()
        }
        compose.runOnIdle { assertEquals(1, dismissals) }
    }

    @Test
    fun showsCurrentPlayerAndQueueMetadataWithLibraryActions() {
        val remote = FakePlayerRemoteGateway()
        val viewModel = connectedViewModel(compose, remote)
        var openedArtist: String? = null
        var openedAlbum: String? = null

        compose.setContent {
            LyriampTheme(dynamicColor = false) {
                NowPlayingScreen(
                    player = null,
                    connectionViewModel = viewModel,
                    onBack = {},
                    onOpenPlayers = {},
                    onAddToQueue = {},
                    onOpenQueue = {},
                    onOpenArtist = { openedArtist = it },
                    onOpenAlbum = { openedAlbum = it }
                )
            }
        }

        compose.onNodeWithContentDescription("Back").assertExists()
        compose.onNodeWithContentDescription("Previous").assertExists()
        compose.onNodeWithContentDescription("Pause").assertExists()
        compose.onNodeWithContentDescription("Next").assertExists()
        compose.onNodeWithText("Shuffle · Songs").assertExists()
        compose.onNodeWithText("Repeat · Playlist").assertExists()

        compose.onNodeWithTag("queue-track-1").performScrollTo().performClick()
        compose.waitUntil(5_000) { remote.jumps.isNotEmpty() }
        compose.onNodeWithText("Next Artist").performScrollTo().performClick()
        compose.onNodeWithText("Next Album").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Remove Last Track from queue")
            .performScrollTo()
            .assertExists()
        compose.onNodeWithContentDescription("Transfer playback").performClick()
        compose.onNodeWithText("Playback destination").assertExists()
        compose.runOnIdle {
            assertEquals("Next Artist", openedArtist)
            assertEquals("Next Album", openedAlbum)
            assertEquals(listOf(1), remote.jumps.toList())
        }
    }

    @Test
    fun queuePreviewRendersBelowTheNowPlayingArtwork() {
        val remote = FakePlayerRemoteGateway()
        val viewModel = connectedViewModel(compose, remote)

        compose.setContent {
            LyriampTheme(dynamicColor = false) {
                NowPlayingScreen(
                    player = null,
                    connectionViewModel = viewModel,
                    onBack = {},
                    onOpenPlayers = {},
                    onAddToQueue = {},
                    onOpenQueue = {},
                    onOpenArtist = {},
                    onOpenAlbum = {}
                )
            }
        }

        compose.onNodeWithTag("now-playing-artwork").assertIsDisplayed()
        compose.onNodeWithTag("queue-track-1").assertIsNotDisplayed()
    }

    @Test
    fun playerShortcutOpensThePlayersScreen() {
        val remote = FakePlayerRemoteGateway()
        val viewModel = connectedViewModel(compose, remote)
        var playersOpened = false

        compose.setContent {
            LyriampTheme(dynamicColor = false) {
                NowPlayingScreen(
                    player = null,
                    connectionViewModel = viewModel,
                    onBack = {},
                    onOpenPlayers = { playersOpened = true },
                    onAddToQueue = {},
                    onOpenQueue = {},
                    onOpenArtist = {},
                    onOpenAlbum = {}
                )
            }
        }

        compose.onNodeWithContentDescription("Choose player").performClick()
        compose.runOnIdle { assertTrue(playersOpened) }
    }

    @Test
    fun tappingMoveDestinationsImmediatelyInvokesTransferCallbacks() {
        val state = ConnectionUiState(
            players = listOf(
                LmsPlayer("player-1", "Living Room", "Test", true, true),
                LmsPlayer("player-2", "Kitchen", "Test", true, true),
                LmsPlayer("player-3", "Bedroom", "Test", true, true)
            ),
            selectedPlayerId = "player-1",
            selectedPlayerIds = listOf("player-1"),
            playerGroups = listOf(
                SavedLmsPlayerGroup(
                    id = "group-1",
                    endpointKey = "http://lms.local:9000",
                    name = "Kitchen and Bedroom",
                    playerIds = listOf("player-2", "player-3")
                )
            )
        )
        var movedPlayerId: String? = null
        var movedGroupId: String? = null

        compose.setContent {
            LyriampTheme(dynamicColor = false) {
                PlaybackDestinationSheet(
                    state = state,
                    onDismiss = {},
                    onMoveToPlayer = { movedPlayerId = it },
                    onMoveToGroup = { movedGroupId = it },
                    onUpdateMultiroom = {}
                )
            }
        }

        compose.onNodeWithTag("playback-transfer-action").assertDoesNotExist()
        compose.onNodeWithTag("playback-destination-Living Room").assertDoesNotExist()
        compose.onNodeWithTag("playback-destination-Kitchen").performClick()
        compose.runOnIdle { assertEquals("player-2", movedPlayerId) }
        val groupDestination = compose.onNodeWithTag("playback-destination-Kitchen and Bedroom")
        groupDestination.assertTextContains("2 players")
        compose.onNodeWithText("Preset unchanged").assertDoesNotExist()
        groupDestination.performClick()
        compose.runOnIdle { assertEquals("group-1", movedGroupId) }
    }

    @Test
    fun activeGroupShowsAllPlayersAndHidesTheSameSavedGroupAsADestination() {
        val state = ConnectionUiState(
            players = listOf(
                LmsPlayer("player-1", "Living Room", "Test", true, true),
                LmsPlayer("player-2", "Kitchen", "Test", true, true),
                LmsPlayer("player-3", "Bedroom", "Test", true, true)
            ),
            selectedPlayerId = "player-1",
            selectedPlayerIds = listOf("player-1", "player-2"),
            playerGroups = listOf(
                SavedLmsPlayerGroup(
                    id = "downstairs",
                    endpointKey = "http://lms.local:9000",
                    name = "Downstairs",
                    playerIds = listOf("player-1", "player-2")
                )
            )
        )

        compose.setContent {
            LyriampTheme(dynamicColor = false) {
                PlaybackDestinationSheet(
                    state = state,
                    onDismiss = {},
                    onMoveToPlayer = {},
                    onMoveToGroup = {},
                    onUpdateMultiroom = {}
                )
            }
        }

        compose.onNodeWithTag("playback-destination-Living Room").assertExists()
        compose.onNodeWithTag("playback-destination-Kitchen").assertExists()
        compose.onNodeWithTag("playback-destination-Bedroom").assertExists()
        compose.onNodeWithTag("playback-destination-Downstairs").assertDoesNotExist()
        compose.onNodeWithText("No other saved groups.").assertExists()
    }

    @Test
    fun destinationSheetAddsRoomsImmediatelyWithoutChangingTheCurrentLeader() {
        val remote = FakePlayerRemoteGateway()
        val players = listOf(
            LmsPlayer("player-1", "Living Room", "Test", true, true),
            LmsPlayer("player-2", "Kitchen", "Test", true, true),
            LmsPlayer("player-3", "Bedroom", "Test", true, true)
        )
        val viewModel = connectedViewModel(compose, remote, players)
        compose.waitUntil(5_000) {
            viewModel.uiState.value.playerStatusesById.keys.containsAll(players.map(LmsPlayer::id))
        }

        compose.setContent {
            LyriampTheme(dynamicColor = false) {
                NowPlayingScreen(
                    player = null,
                    connectionViewModel = viewModel,
                    onBack = {},
                    onOpenPlayers = {},
                    onAddToQueue = {},
                    onOpenQueue = {},
                    onOpenArtist = {},
                    onOpenAlbum = {}
                )
            }
        }

        compose.onNodeWithContentDescription("Transfer playback").performClick()
        compose.onNodeWithText("Playback destination").assertExists()
        compose.onNodeWithTag("playback-transfer-action").assertDoesNotExist()
        compose.onNodeWithTag("playback-transfer-multiroom-tab").performClick()
        compose.onNodeWithTag("playback-multiroom-room-Kitchen")
            .assertTextContains("Current Track")
        compose.onNodeWithTag("playback-multiroom-room-Kitchen").performClick()
        compose.waitUntil(5_000) {
            viewModel.uiState.value.selectedPlayerIds == listOf("player-1", "player-2") &&
                !viewModel.uiState.value.isTransferringPlayback
        }
        compose.onNodeWithTag("playback-multiroom-room-Bedroom").performClick()
        compose.waitUntil(5_000) {
            viewModel.uiState.value.selectedPlayerIds == listOf("player-1", "player-2", "player-3") &&
                !viewModel.uiState.value.isTransferringPlayback
        }

        assertEquals("player-1", viewModel.uiState.value.selectedPlayerId)
        compose.onNodeWithText("3 players").assertIsDisplayed()
        compose.onNodeWithText("Living Room + Kitchen + Bedroom").assertDoesNotExist()
        compose.onNodeWithText("Playback destination").assertExists()
    }

    @Test
    fun multiroomSheetRemovesAndStopsAPlayerRemovedFromTheGroup() {
        val remote = FakePlayerRemoteGateway()
        val players = listOf(
            LmsPlayer("player-1", "Living Room", "Test", true, true),
            LmsPlayer("player-2", "Kitchen", "Test", true, true)
        )
        val viewModel = connectedViewModel(compose, remote, players)
        compose.waitUntil(5_000) {
            viewModel.uiState.value.selectedPlayerId == "player-1" &&
                !viewModel.uiState.value.isApplyingPlayerSelection
        }
        viewModel.addPlayerToCurrentSelection("player-2")
        compose.waitUntil(5_000) {
            viewModel.uiState.value.selectedPlayerIds == listOf("player-1", "player-2")
        }

        compose.setContent {
            LyriampTheme(dynamicColor = false) {
                NowPlayingScreen(
                    player = null,
                    connectionViewModel = viewModel,
                    onBack = {},
                    onOpenPlayers = {},
                    onAddToQueue = {},
                    onOpenQueue = {},
                    onOpenArtist = {},
                    onOpenAlbum = {}
                )
            }
        }

        compose.onNodeWithContentDescription("Transfer playback").performClick()
        compose.onNodeWithTag("playback-transfer-multiroom-tab").performClick()
        compose.onNodeWithTag("playback-multiroom-room-Kitchen").performClick()
        compose.waitUntil(5_000) {
            viewModel.uiState.value.selectedPlayerIds == listOf("player-1") &&
                !viewModel.uiState.value.isTransferringPlayback &&
                viewModel.uiState.value.playerStatusesById["player-2"]?.mode == LmsPlaybackMode.STOPPED
        }

        assertEquals(listOf("player-2"), remote.stoppedPlayers.toList())
        assertEquals("player-1", viewModel.uiState.value.selectedPlayerId)
        compose.onNodeWithText("Playback destination").assertExists()
        compose.onNodeWithTag("playback-multiroom-room-Kitchen")
            .assertTextContains("Not playing")
    }

    @Test
    fun longSinglePlayerNameIsEllipsizedWithoutWrappingTheTopBar() {
        val longPlayerName = "Kitchen Front Room Hyperboom Bedroom Speaker"
        val viewModel = connectedViewModel(
            compose,
            FakePlayerRemoteGateway(),
            listOf(LmsPlayer("player-1", longPlayerName, "Test", true, true))
        )

        compose.setContent {
            LyriampTheme(dynamicColor = false) {
                NowPlayingScreen(
                    player = null,
                    connectionViewModel = viewModel,
                    onBack = {},
                    onOpenPlayers = {},
                    onAddToQueue = {},
                    onOpenQueue = {},
                    onOpenArtist = {},
                    onOpenAlbum = {}
                )
            }
        }

        val nameBounds = compose.onNodeWithText(longPlayerName, useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        val titleBounds = compose.onNodeWithText("Now Playing", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        val maxLabelWidth = with(compose.density) { 120.dp.toPx() }
        val maxSingleLineHeight = with(compose.density) { 32.dp.toPx() }

        assertTrue(nameBounds.width <= maxLabelWidth + 1f)
        assertTrue(nameBounds.height <= maxSingleLineHeight)
        assertTrue(titleBounds.height <= maxSingleLineHeight)
    }

    @Test
    fun fullQueueUsesLongPressDragAndXRemoval() {
        val remote = FakePlayerRemoteGateway()
        val viewModel = connectedViewModel(compose, remote)

        compose.setContent {
            LyriampTheme(dynamicColor = false) {
                PlayerQueueScreen(
                    connectionViewModel = viewModel,
                    onBack = {},
                    onAddToQueue = {}
                )
            }
        }

        compose.onNodeWithContentDescription("Back").assertExists()
        compose.onNodeWithTag("queue-now-playing").assertExists()
        compose.onNodeWithTag("queue-now-playing-artwork").assertExists()
        compose.onNodeWithText("Now playing").assertExists()
        compose.onNodeWithText("Current Track").assertExists()
        compose.onNodeWithText("Queue Artist").assertExists()
        compose.onNodeWithContentDescription("Remove Next Track from queue").assertExists()
        compose.onNodeWithText("Up").assertDoesNotExist()
        compose.onNodeWithText("Down").assertDoesNotExist()
        val dragHandleBounds = compose.onNodeWithContentDescription(
            "Drag Next Track to reorder"
        ).fetchSemanticsNode().boundsInRoot
        val artworkBounds = compose.onNodeWithTag("queue-artwork-1")
            .fetchSemanticsNode().boundsInRoot
        assertTrue(dragHandleBounds.right <= artworkBounds.left)
        compose.onNodeWithContentDescription("Drag Next Track to reorder")
            .performTouchInput {
                down(center)
                moveBy(Offset(0f, 100f), delayMillis = 400)
                up()
            }

        compose.waitUntil(5_000) { remote.moves.isNotEmpty() }
        assertEquals(listOf(1 to 2), remote.moves.toList())
    }

    @Test
    fun clickingQueueTrackJumpsToItsAbsoluteIndex() {
        val remote = FakePlayerRemoteGateway()
        val viewModel = connectedViewModel(compose, remote)

        compose.setContent {
            LyriampTheme(dynamicColor = false) {
                PlayerQueueScreen(
                    connectionViewModel = viewModel,
                    onBack = {},
                    onAddToQueue = {}
                )
            }
        }

        compose.onNodeWithTag("queue-track-1").performClick()
        compose.waitUntil(5_000) { remote.jumps.isNotEmpty() }
        assertEquals(listOf(1), remote.jumps.toList())
    }

    private fun connectedViewModel(
        compose: ComposeContentTestRule,
        remote: FakePlayerRemoteGateway,
        players: List<LmsPlayer> = listOf(LmsPlayer("player-1", "Living Room", "Test", true, true))
    ): ConnectionViewModel {
        val viewModel = ConnectionViewModel(
            LmsConnectionGateway { LmsServerInfo("test", players.size) },
            LmsPlayerDirectory { players },
            remote
        )
        viewModel.onHostChanged("lms.local")
        viewModel.testConnection()
        compose.waitUntil(5_000) { viewModel.uiState.value.activeConnection != null }
        viewModel.selectPlayer("player-1")
        compose.waitUntil(5_000) { !viewModel.uiState.value.isLoadingPlayerQueue }
        return viewModel
    }

    private class FakePlayerRemoteGateway : LmsPlayerRemoteGateway {
        private val queue = mutableListOf(
            LmsQueueItem(0, "current", "Current Track", "Queue Artist", "Queue Album", 120.0, null, null),
            LmsQueueItem(1, "next", "Next Track", "Next Artist", "Next Album", 130.0, null, null),
            LmsQueueItem(2, "last", "Last Track", "Last Artist", "Last Album", 140.0, null, null)
        )
        val moves = CopyOnWriteArrayList<Pair<Int, Int>>()
        val jumps = CopyOnWriteArrayList<Int>()
        val stoppedPlayers = CopyOnWriteArrayList<String>()
        private val syncGroups = mutableListOf<MutableList<String>>()
        private var currentIndex = 0

        override suspend fun getPlayerStatus(
            connection: LmsServerConnection,
            playerId: String
        ) = LmsPlayerStatus(
            mode = if (playerId in stoppedPlayers) LmsPlaybackMode.STOPPED else LmsPlaybackMode.PLAYING,
            title = queue.getOrNull(currentIndex)?.title ?: "Current Track",
            artist = null,
            album = null,
            positionSeconds = 12.0,
            durationSeconds = 120.0,
            canSeek = true,
            playlistIndex = currentIndex,
            trackId = queue.getOrNull(currentIndex)?.trackId
        )

        override suspend fun getSyncGroupMembers(
            connection: LmsServerConnection,
            playerId: String
        ) = syncGroups.firstOrNull { playerId in it }?.toList() ?: listOf(playerId)

        override suspend fun getSyncGroups(connection: LmsServerConnection) =
            syncGroups.map { LmsSyncGroup(it.toList()) }

        override suspend fun syncPlayers(
            connection: LmsServerConnection,
            leaderPlayerId: String,
            memberPlayerId: String
        ) {
            syncGroups.firstOrNull { memberPlayerId in it }?.let { oldGroup ->
                oldGroup.remove(memberPlayerId)
                if (oldGroup.size < 2) syncGroups.remove(oldGroup)
            }
            val group = syncGroups.firstOrNull { leaderPlayerId in it }
                ?: mutableListOf(leaderPlayerId).also(syncGroups::add)
            if (memberPlayerId !in group) group += memberPlayerId
        }

        override suspend fun unsyncPlayer(connection: LmsServerConnection, playerId: String) {
            syncGroups.firstOrNull { playerId in it }?.let { group ->
                group.remove(playerId)
                if (group.size < 2) syncGroups.remove(group)
            }
        }

        override suspend fun getPlayerQueue(
            connection: LmsServerConnection,
            playerId: String,
            offset: Int,
            limit: Int
        ): LmsPlayerQueuePage {
            val indexedQueue = queue.mapIndexed { index, item -> item.copy(index = index) }
            return LmsPlayerQueuePage(
                indexedQueue.drop(offset).take(limit),
                offset,
                indexedQueue.size,
                currentIndex
            )
        }

        override suspend fun addQueueItem(
            connection: LmsServerConnection,
            playerId: String,
            item: LmsLibraryItem,
            position: LmsQueueAddPosition
        ) = Unit

        override suspend fun removeQueueItem(
            connection: LmsServerConnection,
            playerId: String,
            index: Int
        ) {
            queue.removeAt(index)
        }

        override suspend fun moveQueueItem(
            connection: LmsServerConnection,
            playerId: String,
            fromIndex: Int,
            toIndex: Int
        ) {
            moves += fromIndex to toIndex
            queue.add(toIndex, queue.removeAt(fromIndex))
        }

        override suspend fun getPlayerMixerState(
            connection: LmsServerConnection,
            playerId: String
        ) = LmsPlayerMixerState(50, false)

        override suspend fun getPlayerPlaybackOptions(
            connection: LmsServerConnection,
            playerId: String
        ) = LmsPlayerPlaybackOptions(LmsShuffleMode.SONGS, LmsRepeatMode.PLAYLIST)

        override suspend fun sendCommand(
            connection: LmsServerConnection,
            playerId: String,
            command: LmsPlayerCommand
        ) {
            when (command) {
                is LmsPlayerCommand.JumpTo -> {
                    jumps += command.playlistIndex
                    currentIndex = command.playlistIndex
                }
                LmsPlayerCommand.Stop -> stoppedPlayers += playerId
                else -> Unit
            }
        }
    }
}
