package com.ryanmorrisroe.lyriamp.feature.player

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import com.ryanmorrisroe.lyriamp.data.lms.LmsConnectionGateway
import com.ryanmorrisroe.lyriamp.data.lms.ActivePlayerSelectionOrigin
import com.ryanmorrisroe.lyriamp.data.lms.ActiveJourneyRun
import com.ryanmorrisroe.lyriamp.data.lms.JourneyCoordinator
import com.ryanmorrisroe.lyriamp.data.lms.JourneyDestination
import com.ryanmorrisroe.lyriamp.data.lms.JourneyEndpointState
import com.ryanmorrisroe.lyriamp.data.lms.JourneyPreset
import com.ryanmorrisroe.lyriamp.data.lms.JourneyStop
import com.ryanmorrisroe.lyriamp.data.lms.LmsActivePlayer
import com.ryanmorrisroe.lyriamp.data.lms.LmsActivePlayerStore
import com.ryanmorrisroe.lyriamp.data.lms.LmsLibraryItem
import com.ryanmorrisroe.lyriamp.data.lms.LmsPlayer
import com.ryanmorrisroe.lyriamp.data.lms.LmsPlayerDirectory
import com.ryanmorrisroe.lyriamp.data.lms.LmsPlayerCommand
import com.ryanmorrisroe.lyriamp.data.lms.LmsPlayerMixerState
import com.ryanmorrisroe.lyriamp.data.lms.LmsPlayerPlaybackOptions
import com.ryanmorrisroe.lyriamp.data.lms.LmsPlayerQueuePage
import com.ryanmorrisroe.lyriamp.data.lms.LmsPlayerRemoteGateway
import com.ryanmorrisroe.lyriamp.data.lms.LmsPlayerStatus
import com.ryanmorrisroe.lyriamp.data.lms.LmsPlaybackMode
import com.ryanmorrisroe.lyriamp.data.lms.LmsPlaybackTransferCoordinator
import com.ryanmorrisroe.lyriamp.data.lms.LmsSyncGroup
import com.ryanmorrisroe.lyriamp.data.lms.LmsQueueAddPosition
import com.ryanmorrisroe.lyriamp.data.lms.LmsQueueItem
import com.ryanmorrisroe.lyriamp.data.lms.LmsRepeatMode
import com.ryanmorrisroe.lyriamp.data.lms.LmsServerConnection
import com.ryanmorrisroe.lyriamp.data.lms.LmsServerInfo
import com.ryanmorrisroe.lyriamp.data.lms.LmsShuffleMode
import com.ryanmorrisroe.lyriamp.data.lms.SavedLmsPlayerGroup
import com.ryanmorrisroe.lyriamp.data.lms.endpointKey
import com.ryanmorrisroe.lyriamp.data.receiver.FakeReceiverController
import com.ryanmorrisroe.lyriamp.data.receiver.FakeReceiverRepository
import com.ryanmorrisroe.lyriamp.data.receiver.ReceiverControllerRegistry
import com.ryanmorrisroe.lyriamp.data.receiver.ReceiverHandoffCoordinator
import com.ryanmorrisroe.lyriamp.data.receiver.receiverTestAssignment
import com.ryanmorrisroe.lyriamp.data.receiver.receiverTestProfile
import com.ryanmorrisroe.lyriamp.data.persistence.JourneyRepository
import com.ryanmorrisroe.lyriamp.data.persistence.PlayerGroupRepository
import com.ryanmorrisroe.lyriamp.feature.connection.ConnectionUiState
import com.ryanmorrisroe.lyriamp.feature.connection.ConnectionViewModel
import com.ryanmorrisroe.lyriamp.feature.journey.JourneyNowPlayingCard
import com.ryanmorrisroe.lyriamp.feature.journey.JourneyRoutesScreen
import com.ryanmorrisroe.lyriamp.feature.receiver.ReceiverManagementViewModel
import com.ryanmorrisroe.lyriamp.ui.theme.LyriampTheme
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class NowPlayingScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun receiverActionAppearsForAssignedPlayerAndRunsAfterRestore() {
        val viewModel = connectedViewModel(compose, FakePlayerRemoteGateway())
        val receiver = receiverTestProfile()
        val repository = FakeReceiverRepository(
            receivers = listOf(receiver),
            assignments = listOf(receiverTestAssignment())
        )
        val controller = FakeReceiverController()
        val activePlayerStore = LmsActivePlayerStore().apply {
            select(
                LmsActivePlayer(
                    connection = LmsServerConnection("lms.local"),
                    playerId = "player-1",
                    playerName = "Living Room",
                    selectionOrigin = ActivePlayerSelectionOrigin.RESTORE
                )
            )
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val registry = ReceiverControllerRegistry(listOf(controller))
        val handoffCoordinator = ReceiverHandoffCoordinator(
            activePlayerStore = activePlayerStore,
            receiverRepository = repository,
            controllerRegistry = registry,
            scope = scope
        )
        val receiverManagementViewModel =
            ReceiverManagementViewModel(repository, registry, handoffCoordinator)
        val receiverViewModelStore = ViewModelStore().apply {
            put("receiver-management", receiverManagementViewModel)
        }
        receiverManagementViewModel.observeEndpoint("http://lms.local:9000")

        try {
            compose.waitUntil(5_000) {
                receiverManagementViewModel.uiState.value.assignments.isNotEmpty()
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
                        onOpenAlbum = {},
                        receiverManagementViewModel = receiverManagementViewModel,
                        receiverHandoffCoordinator = handoffCoordinator
                    )
                }
            }

            val receiverAction = compose.onNodeWithContentDescription(
                "Power on receiver and select the assigned input"
            )
            compose.waitUntil(5_000) {
                handoffCoordinator.state.value.receiverPowerStates["receiver-a"] ==
                    com.ryanmorrisroe.lyriamp.data.receiver.ReceiverPowerState.STANDBY
            }
            receiverAction.assertIsDisplayed()
            receiverAction.assert(hasStateDescription("Standby"))
            receiverAction.performClick()
            compose.waitUntil(5_000) {
                controller.commands.contains("receiver-a:input-10") &&
                    handoffCoordinator.state.value.receiverPowerStates["receiver-a"] ==
                    com.ryanmorrisroe.lyriamp.data.receiver.ReceiverPowerState.ON
            }
            receiverAction.assert(hasStateDescription("On"))
            compose.runOnIdle {
                assertEquals(
                    listOf("receiver-a:power-on", "receiver-a:input-10"),
                    controller.commands
                )
            }
        } finally {
            receiverViewModelStore.clear()
            scope.cancel()
        }
    }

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
    fun volumeSliderStartsCollapsedAndMuteRemainsAvailable() {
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

        compose.waitUntil(5_000) { viewModel.uiState.value.playerMixerState != null }
        compose.onNodeWithTag("now-playing-volume-slider").assertDoesNotExist()
        val muteButton = compose.onNodeWithContentDescription("Mute volume").performScrollTo()
        muteButton.assertIsDisplayed()
        muteButton.performClick()
        compose.waitUntil(5_000) {
            remote.sentCommands.contains(LmsPlayerCommand.SetMuted(true))
        }

        compose.onNodeWithContentDescription("Expand volume slider").performClick()
        val slider = compose.onNodeWithTag("now-playing-volume-slider").performScrollTo()
        slider.assertIsDisplayed()
        slider.performSemanticsAction(SemanticsActions.SetProgress) { setProgress ->
            assertTrue(setProgress(65f))
        }
        slider.assertIsDisplayed()

        compose.onNodeWithContentDescription("Collapse volume slider").performClick()
        compose.onNodeWithTag("now-playing-volume-slider").assertDoesNotExist()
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
        val dragHandle = compose.onNodeWithContentDescription(
            "Drag Next Track to reorder",
            useUnmergedTree = true
        )
        val dragHandleBounds = dragHandle.fetchSemanticsNode().boundsInRoot
        val artworkBounds = compose.onNodeWithTag("queue-artwork-1", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Drag handle bounds $dragHandleBounds overlap artwork bounds $artworkBounds",
            dragHandleBounds.right <= artworkBounds.left
        )
        dragHandle.performTouchInput {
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

    @Test
    fun journeyEntrySitsBelowTransportAndOnlyOffersMatchingRoutes() {
        val players = listOf(
            LmsPlayer("player-1", "Living Room", "Test", true, true),
            LmsPlayer("player-2", "Kitchen", "Test", true, true),
            LmsPlayer("player-3", "Bedroom", "Test", true, true)
        )
        val remote = FakePlayerRemoteGateway()
        val viewModel = connectedViewModel(compose, remote, players)
        val connection = LmsServerConnection("lms.local")
        val endpointKey = connection.endpointKey()
        val matchingPreset = JourneyPreset(
            "matching",
            endpointKey,
            "Evening route",
            listOf(
                JourneyStop("living", JourneyDestination.Player("player-1")),
                JourneyStop("kitchen", JourneyDestination.Player("player-2"))
            )
        )
        val unrelatedPreset = JourneyPreset(
            "unrelated",
            endpointKey,
            "Bedroom route",
            listOf(
                JourneyStop("bedroom", JourneyDestination.Player("player-3")),
                JourneyStop("kitchen-2", JourneyDestination.Player("player-2"))
            )
        )
        val fixture = journeyFixture(
            activePlayer = LmsActivePlayer(
                connection,
                "player-1",
                "Living Room",
                selectionOrigin = ActivePlayerSelectionOrigin.RESTORE
            ),
            players = players,
            presets = listOf(matchingPreset, unrelatedPreset)
        )
        try {
            compose.waitUntil(5_000) {
                fixture.coordinator.state.value.currentDestination != null
            }
            fixture.coordinator.savePreset(
                "New unrelated route",
                listOf(
                    JourneyStop("office", JourneyDestination.Player("player-3")),
                    JourneyStop("patio", JourneyDestination.Player("player-2"))
                )
            )
            compose.waitUntil(5_000) {
                fixture.coordinator.state.value.statusMessage == "Journey saved."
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
                        onOpenAlbum = {},
                        journeyCoordinator = fixture.coordinator
                    )
                }
            }

            val artworkTop =
                compose.onNodeWithTag("now-playing-artwork").fetchSemanticsNode().boundsInRoot.top
            val transportTop =
                compose.onNodeWithContentDescription("Previous")
                    .fetchSemanticsNode().boundsInRoot.top
            val journeyTop =
                compose.onNodeWithTag("journey-now-playing-card")
                    .fetchSemanticsNode().boundsInRoot.top
            assertTrue(artworkTop < transportTop)
            assertTrue(transportTop < journeyTop)

            compose.onNodeWithTag("journey-now-playing-card").performScrollTo()
            compose.onNodeWithTag("journey-now-playing-card")
                .performScrollTo()
                .performClick()
            compose.onNodeWithText("Start · Evening route")
                .performScrollTo()
                .assertIsDisplayed()
            compose.onNodeWithText("Start · Bedroom route").assertDoesNotExist()
            compose.onNodeWithText("Start · New unrelated route").assertDoesNotExist()
            compose.onNodeWithText("Journey saved.").assertDoesNotExist()
        } finally {
            fixture.close()
        }
    }

    @Test
    fun journeyEditorIsAScreenAndDragHandleReordersStops() {
        val players = listOf(
            LmsPlayer("player-1", "Living Room", "Test", true, true),
            LmsPlayer("player-2", "Kitchen", "Test", true, true),
            LmsPlayer("player-3", "Bedroom", "Test", true, true)
        )
        val remote = FakePlayerRemoteGateway()
        val viewModel = connectedViewModel(compose, remote, players)
        val connection = LmsServerConnection("lms.local")
        val endpointKey = connection.endpointKey()
        val preset = JourneyPreset(
            "evening",
            endpointKey,
            "Evening route",
            listOf(
                JourneyStop("kitchen-stop", JourneyDestination.Player("player-2")),
                JourneyStop("bedroom-stop", JourneyDestination.Player("player-3"))
            )
        )
        val fixture = journeyFixture(
            activePlayer = LmsActivePlayer(
                connection,
                "player-1",
                "Living Room",
                selectionOrigin = ActivePlayerSelectionOrigin.RESTORE
            ),
            players = players,
            presets = listOf(preset)
        )
        try {
            compose.setContent {
                LyriampTheme(dynamicColor = false) {
                    JourneyRoutesScreen(
                        connectionViewModel = viewModel,
                        journeyCoordinator = fixture.coordinator,
                        onBack = {}
                    )
                }
            }
            compose.onNodeWithTag("journey-routes-list").assertIsDisplayed()
            compose.onNodeWithContentDescription("Back").assertIsDisplayed()
            compose.onNodeWithText("Route preview").assertDoesNotExist()
            compose.onNodeWithText("Edit").performClick()
            compose.onNodeWithTag("journey-editor-screen").assertIsDisplayed()
            compose.onNodeWithText("Edit journey").assertIsDisplayed()
            compose.onNodeWithText("Route preview").assertDoesNotExist()

            val firstRow = compose.onNodeWithTag("journey-stop-kitchen-stop")
            val secondRow = compose.onNodeWithTag("journey-stop-bedroom-stop")
            val sourceHandle = compose.onNodeWithContentDescription("Drag Kitchen to reorder")
            sourceHandle.performScrollTo()
            val sourceBounds = sourceHandle.fetchSemanticsNode().boundsInRoot
            val targetBounds = secondRow.fetchSemanticsNode().boundsInRoot
            assertTrue(
                firstRow.fetchSemanticsNode().boundsInRoot.top <
                    targetBounds.top
            )
            sourceHandle.performTouchInput {
                down(center)
                moveBy(
                    Offset(0f, targetBounds.center.y - sourceBounds.center.y + targetBounds.height / 2),
                    delayMillis = 300
                )
                up()
            }
            compose.waitUntil(5_000) {
                firstRow.fetchSemanticsNode().boundsInRoot.top >
                    secondRow.fetchSemanticsNode().boundsInRoot.top
            }

            compose.onNodeWithTag("journey-editor-save").assertIsDisplayed()
            compose.onNodeWithTag("journey-editor-save").performClick()
            compose.waitUntil(5_000) {
                fixture.repository.state.value.presets.singleOrNull()
                    ?.stops
                    ?.map(JourneyStop::id) == listOf("bedroom-stop", "kitchen-stop")
            }
            compose.waitForIdle()
            compose.onNodeWithTag("journey-routes-list").assertIsDisplayed()
            compose.onNodeWithTag("journey-editor-screen").assertDoesNotExist()
        } finally {
            fixture.close()
        }
    }

    @Test
    fun collapsedJourneyShowsNamedPreviousAndNextAndOpensFromTheWholePill() {
        val players = listOf(
            LmsPlayer("player-1", "Living Room", "Test", true, true),
            LmsPlayer("player-2", "Bedroom", "Test", true, true),
            LmsPlayer("player-3", "Kitchen", "Test", true, true)
        )
        val stops = listOf(
            JourneyStop("living-room", JourneyDestination.Player("player-1")),
            JourneyStop("bedroom", JourneyDestination.Player("player-2")),
            JourneyStop("kitchen", JourneyDestination.Player("player-3"))
        )
        val connection = LmsServerConnection("lms.local")
        val endpointKey = connection.endpointKey()
        val preset = JourneyPreset("active", endpointKey, "Morning route", stops)
        val run = ActiveJourneyRun(
            endpointKey = endpointKey,
            presetId = preset.id,
            presetName = preset.name,
            stops = stops,
            currentStopIndex = 1,
            isEnabled = true
        )
        val remote = FakePlayerRemoteGateway()
        val viewModel = connectedViewModel(
            compose,
            remote,
            players,
            selectedPlayerId = "player-2"
        )
        val fixture = journeyFixture(
            activePlayer = LmsActivePlayer(
                connection,
                "player-2",
                "Bedroom",
                selectionOrigin = ActivePlayerSelectionOrigin.RESTORE
            ),
            players = players,
            presets = listOf(preset),
            activeRun = run
        )
        try {
            compose.waitUntil(5_000) {
                fixture.coordinator.state.value.activeRun?.presetId == preset.id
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
                        onOpenAlbum = {},
                        journeyCoordinator = fixture.coordinator
                    )
                }
            }

            compose.onNodeWithTag("journey-now-playing-card").performScrollTo()
            compose.onNodeWithText("Morning route · On", useUnmergedTree = true)
                .assertIsDisplayed()
            compose.onNodeWithText("Now playing", useUnmergedTree = true).assertIsDisplayed()
            compose.onNodeWithText("Next stop", useUnmergedTree = true).assertIsDisplayed()
            val currentStopBounds = compose.onNodeWithTag(
                "journey-current-stop-value",
                useUnmergedTree = true
            )
                .fetchSemanticsNode().boundsInRoot
            val nextStopBounds = compose.onNodeWithTag(
                "journey-next-stop-value",
                useUnmergedTree = true
            )
                .fetchSemanticsNode().boundsInRoot
            val controlsBounds = compose.onNodeWithTag(
                "journey-compact-controls",
                useUnmergedTree = true
            )
                .fetchSemanticsNode().boundsInRoot
            assertTrue(nextStopBounds.height > currentStopBounds.height)
            assertTrue(controlsBounds.top >= nextStopBounds.bottom)
            compose.onNodeWithTag("journey-expand").assertIsDisplayed()
            compose.onNodeWithText("Journey mode").assertDoesNotExist()

            compose.onNodeWithTag(
                "journey-now-playing-card",
                useUnmergedTree = true
            ).performTouchInput {
                val headerPoint = Offset(width * 0.08f, height * 0.1f)
                down(headerPoint)
                up()
            }
            compose.onNodeWithText("Journey mode").performScrollTo().assertIsDisplayed()
            compose.onNodeWithTag("journey-collapse").assertIsDisplayed()
            compose.onNodeWithText("Hide").assertDoesNotExist()
            compose.onNodeWithText("Move playback to Kitchen").assertDoesNotExist()
            compose.onNodeWithText("Go").assertDoesNotExist()

            compose.onNodeWithText("1. Living Room").performScrollTo().performClick()
            compose.waitUntil(5_000) {
                fixture.repository.state.value.activeRun?.currentStopIndex == 0 &&
                    !fixture.coordinator.state.value.isBusy
            }
            compose.onNodeWithText("3. Kitchen").performScrollTo().performClick()
            compose.waitUntil(5_000) {
                fixture.repository.state.value.activeRun?.currentStopIndex == 2 &&
                    !fixture.coordinator.state.value.isBusy
            }

            compose.onNodeWithTag("journey-cancel").performScrollTo().performClick()
            compose.waitUntil(5_000) {
                fixture.repository.state.value.activeRun == null &&
                    !fixture.coordinator.state.value.isBusy
            }
            compose.onNodeWithText("Start · Morning route").performScrollTo().assertIsDisplayed()
            compose.onNodeWithTag("journey-collapse").performClick()
            compose.onNodeWithTag("journey-expand").assertIsDisplayed()
        } finally {
            fixture.close()
        }
    }

    @Test
    fun collapsedNextStopButtonAdvancesWithoutExpandingCard() {
        val players = listOf(
            LmsPlayer("player-1", "Living Room", "Test", true, true),
            LmsPlayer("player-2", "Kitchen", "Test", true, true)
        )
        val stops = listOf(
            JourneyStop("living-room", JourneyDestination.Player("player-1")),
            JourneyStop("kitchen", JourneyDestination.Player("player-2"))
        )
        val connection = LmsServerConnection("lms.local")
        val endpointKey = connection.endpointKey()
        val preset = JourneyPreset("active", endpointKey, "Morning route", stops)
        val run = ActiveJourneyRun(
            endpointKey = endpointKey,
            presetId = preset.id,
            presetName = preset.name,
            stops = stops,
            currentStopIndex = 0,
            isEnabled = true
        )
        val fixture = journeyFixture(
            activePlayer = LmsActivePlayer(
                connection,
                "player-1",
                "Living Room",
                selectionOrigin = ActivePlayerSelectionOrigin.RESTORE
            ),
            players = players,
            presets = listOf(preset),
            activeRun = run
        )
        try {
            compose.waitUntil(5_000) {
                fixture.coordinator.state.value.activeRun?.presetId == preset.id
            }
            compose.setContent {
                LyriampTheme(dynamicColor = false) {
                    JourneyNowPlayingCard(
                        journeyCoordinator = fixture.coordinator,
                        players = players,
                        playerGroups = emptyList(),
                        onOpenRoutes = {}
                    )
                }
            }

            compose.onNodeWithTag("journey-compact-previous").assertDoesNotExist()
            compose.onNodeWithText("STOP 1 OF 2", useUnmergedTree = true).assertIsDisplayed()
            compose.onNodeWithTag(
                "journey-next-stop-button",
                useUnmergedTree = true
            ).assertIsEnabled().performClick()
            compose.waitUntil(5_000) {
                fixture.repository.state.value.activeRun?.currentStopIndex == 1 &&
                    !fixture.coordinator.state.value.isBusy
            }

            compose.onNodeWithTag("journey-expand").assertIsDisplayed()
            compose.onNodeWithText("Journey mode", useUnmergedTree = true).assertDoesNotExist()
            compose.onNodeWithTag(
                "journey-next-stop-value",
                useUnmergedTree = true
            ).assertTextContains("Route complete")
            compose.onNodeWithText("STOP 2 OF 2", useUnmergedTree = true).assertIsDisplayed()

            compose.onNodeWithTag("journey-compact-previous")
                .assertTextContains("Living Room")
                .performClick()
            compose.waitUntil(5_000) {
                fixture.repository.state.value.activeRun?.currentStopIndex == 0 &&
                    !fixture.coordinator.state.value.isBusy
            }
            compose.onNodeWithTag("journey-expand").assertIsDisplayed()
        } finally {
            fixture.close()
        }
    }

    @Test
    fun offlinePlayerIsLabeledAndCannotBeSelectedFromJourneyCard() {
        val players = listOf(
            LmsPlayer("player-1", "Living Room", "Test", false, false),
            LmsPlayer("player-2", "Bedroom", "Test", true, true),
            LmsPlayer("player-3", "Kitchen", "Test", false, false)
        )
        val stops = listOf(
            JourneyStop("living-room", JourneyDestination.Player("player-1")),
            JourneyStop("bedroom", JourneyDestination.Player("player-2")),
            JourneyStop("kitchen", JourneyDestination.Player("player-3"))
        )
        val connection = LmsServerConnection("lms.local")
        val endpointKey = connection.endpointKey()
        val preset = JourneyPreset("active", endpointKey, "Morning route", stops)
        val run = ActiveJourneyRun(
            endpointKey = endpointKey,
            presetId = preset.id,
            presetName = preset.name,
            stops = stops,
            currentStopIndex = 1,
            isEnabled = true
        )
        val fixture = journeyFixture(
            activePlayer = LmsActivePlayer(
                connection,
                "player-2",
                "Bedroom",
                selectionOrigin = ActivePlayerSelectionOrigin.RESTORE
            ),
            players = players,
            presets = listOf(preset),
            activeRun = run
        )
        try {
            compose.waitUntil(5_000) {
                fixture.coordinator.state.value.activeRun?.presetId == preset.id
            }
            compose.setContent {
                LyriampTheme(dynamicColor = false) {
                    JourneyNowPlayingCard(
                        journeyCoordinator = fixture.coordinator,
                        players = players,
                        playerGroups = emptyList(),
                        onOpenRoutes = {}
                    )
                }
            }

            compose.onNodeWithTag("journey-current-stop-value", useUnmergedTree = true)
                .assertTextContains("Bedroom")
            compose.onNodeWithTag("journey-next-stop-value", useUnmergedTree = true)
                .assertTextContains("Kitchen (offline)")
            compose.onNodeWithTag("journey-compact-previous")
                .assertTextContains("Living Room (offline)")
                .assertIsNotEnabled()
            compose.onNodeWithTag("journey-next-stop-button").assertIsNotEnabled()

            compose.onNodeWithTag("journey-expand").performClick()
            compose.onNodeWithTag("journey-stop-0", useUnmergedTree = true).assertIsNotEnabled()
            compose.onNodeWithTag("journey-stop-2", useUnmergedTree = true).assertIsNotEnabled()
            compose.onNodeWithText(
                "1. Living Room (offline)",
                useUnmergedTree = true
            ).assertIsDisplayed()
            compose.onNodeWithText(
                "3. Kitchen (offline)",
                useUnmergedTree = true
            ).assertIsDisplayed()
        } finally {
            fixture.close()
        }
    }

    @Test
    fun partiallyOfflineSavedGroupIsLabeledAndRemainsSelectable() {
        val connection = LmsServerConnection("lms.local")
        val endpointKey = connection.endpointKey()
        val players = listOf(
            LmsPlayer("player-1", "Living Room", "Test", true, true),
            LmsPlayer("player-2", "Kitchen", "Test", true, true),
            LmsPlayer("player-3", "Dining Room", "Test", false, false)
        )
        val group = SavedLmsPlayerGroup(
            id = "kitchen-group",
            endpointKey = endpointKey,
            name = "Kitchen speakers",
            playerIds = listOf("player-2", "player-3")
        )
        val stops = listOf(
            JourneyStop("living-room", JourneyDestination.Player("player-1")),
            JourneyStop("kitchen-group", JourneyDestination.SavedGroup(group.id))
        )
        val preset = JourneyPreset("active", endpointKey, "Morning route", stops)
        val run = ActiveJourneyRun(
            endpointKey = endpointKey,
            presetId = preset.id,
            presetName = preset.name,
            stops = stops,
            currentStopIndex = 0,
            isEnabled = true
        )
        val fixture = journeyFixture(
            activePlayer = LmsActivePlayer(
                connection,
                "player-1",
                "Living Room",
                selectionOrigin = ActivePlayerSelectionOrigin.RESTORE
            ),
            players = players,
            presets = listOf(preset),
            activeRun = run,
            playerGroups = listOf(group)
        )
        try {
            compose.waitUntil(5_000) {
                fixture.coordinator.state.value.activeRun?.presetId == preset.id
            }
            compose.setContent {
                LyriampTheme(dynamicColor = false) {
                    JourneyNowPlayingCard(
                        journeyCoordinator = fixture.coordinator,
                        players = players,
                        playerGroups = listOf(group),
                        onOpenRoutes = {}
                    )
                }
            }

            compose.onNodeWithTag("journey-next-stop-value", useUnmergedTree = true)
                .assertTextContains("Kitchen speakers (partially offline)")
            compose.onNodeWithTag("journey-next-stop-button").assertIsEnabled()
            compose.onNodeWithTag("journey-expand").performClick()
            compose.onNodeWithTag("journey-stop-1", useUnmergedTree = true).assertIsEnabled()
        } finally {
            fixture.close()
        }
    }

    @Test
    fun savedGroupWithNoConnectedPlayersIsOfflineAndCannotBeSelected() {
        val connection = LmsServerConnection("lms.local")
        val endpointKey = connection.endpointKey()
        val players = listOf(
            LmsPlayer("player-1", "Living Room", "Test", true, true),
            LmsPlayer("player-2", "Kitchen", "Test", false, false),
            LmsPlayer("player-3", "Dining Room", "Test", false, false)
        )
        val group = SavedLmsPlayerGroup(
            id = "kitchen-group",
            endpointKey = endpointKey,
            name = "Kitchen speakers",
            playerIds = listOf("player-2", "player-3")
        )
        val stops = listOf(
            JourneyStop("living-room", JourneyDestination.Player("player-1")),
            JourneyStop("kitchen-group", JourneyDestination.SavedGroup(group.id))
        )
        val preset = JourneyPreset("active", endpointKey, "Morning route", stops)
        val run = ActiveJourneyRun(
            endpointKey = endpointKey,
            presetId = preset.id,
            presetName = preset.name,
            stops = stops,
            currentStopIndex = 0,
            isEnabled = true
        )
        val fixture = journeyFixture(
            activePlayer = LmsActivePlayer(
                connection,
                "player-1",
                "Living Room",
                selectionOrigin = ActivePlayerSelectionOrigin.RESTORE
            ),
            players = players,
            presets = listOf(preset),
            activeRun = run,
            playerGroups = listOf(group)
        )
        try {
            compose.waitUntil(5_000) {
                fixture.coordinator.state.value.activeRun?.presetId == preset.id
            }
            compose.setContent {
                LyriampTheme(dynamicColor = false) {
                    JourneyNowPlayingCard(
                        journeyCoordinator = fixture.coordinator,
                        players = players,
                        playerGroups = listOf(group),
                        onOpenRoutes = {}
                    )
                }
            }

            compose.onNodeWithTag("journey-next-stop-value", useUnmergedTree = true)
                .assertTextContains("Kitchen speakers (offline)")
            compose.onNodeWithTag("journey-next-stop-button").assertIsNotEnabled()
            compose.onNodeWithTag("journey-expand").performClick()
            compose.onNodeWithTag("journey-stop-1", useUnmergedTree = true).assertIsNotEnabled()
        } finally {
            fixture.close()
        }
    }

    private fun connectedViewModel(
        compose: ComposeContentTestRule,
        remote: FakePlayerRemoteGateway,
        players: List<LmsPlayer> = listOf(LmsPlayer("player-1", "Living Room", "Test", true, true)),
        selectedPlayerId: String = players.first().id
    ): ConnectionViewModel {
        val viewModel = ConnectionViewModel(
            LmsConnectionGateway { LmsServerInfo("test", players.size) },
            LmsPlayerDirectory { players },
            remote
        )
        viewModel.onHostChanged("lms.local")
        viewModel.testConnection()
        compose.waitUntil(5_000) { viewModel.uiState.value.activeConnection != null }
        viewModel.selectPlayer(selectedPlayerId)
        compose.waitUntil(5_000) { !viewModel.uiState.value.isLoadingPlayerQueue }
        return viewModel
    }

    private fun journeyFixture(
        activePlayer: LmsActivePlayer,
        players: List<LmsPlayer>,
        presets: List<JourneyPreset>,
        activeRun: ActiveJourneyRun? = null,
        playerGroups: List<SavedLmsPlayerGroup> = emptyList()
    ): JourneyTestFixture {
        val repository = MemoryJourneyRepository(JourneyEndpointState(presets, activeRun))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val activePlayerStore = LmsActivePlayerStore().apply { select(activePlayer) }
        val coordinator = JourneyCoordinator(
            journeyRepository = repository,
            playerGroupRepository = MemoryPlayerGroupRepository(playerGroups),
            playerDirectory = LmsPlayerDirectory { players },
            playbackTransferCoordinator = LmsPlaybackTransferCoordinator(FakePlayerRemoteGateway()),
            activePlayerStore = activePlayerStore,
            scope = scope
        )
        return JourneyTestFixture(coordinator, repository, scope)
    }

    private class JourneyTestFixture(
        val coordinator: JourneyCoordinator,
        val repository: MemoryJourneyRepository,
        private val scope: CoroutineScope
    ) {
        fun close() = scope.cancel()
    }

    private class MemoryJourneyRepository(
        initialState: JourneyEndpointState
    ) : JourneyRepository {
        val state = MutableStateFlow(initialState)

        override fun observeEndpoint(endpointKey: String): Flow<JourneyEndpointState> =
            state.asStateFlow()

        override suspend fun savePreset(
            endpointKey: String,
            name: String,
            stops: List<JourneyStop>,
            presetId: String?
        ): JourneyPreset {
            val id = presetId ?: "journey-${state.value.presets.size + 1}"
            val preset = JourneyPreset(id, endpointKey, name.trim(), stops.toList())
            state.value = state.value.copy(
                presets = (state.value.presets.filterNot { it.id == id } + preset)
                    .sortedBy(JourneyPreset::name)
            )
            return preset
        }

        override suspend fun removePreset(endpointKey: String, presetId: String): Boolean {
            val remaining = state.value.presets.filterNot { it.id == presetId }
            val removed = remaining.size != state.value.presets.size
            if (removed) state.value = state.value.copy(presets = remaining)
            return removed
        }

        override suspend fun saveActiveRun(endpointKey: String, activeRun: ActiveJourneyRun?) {
            state.value = state.value.copy(activeRun = activeRun)
        }
    }

    private class MemoryPlayerGroupRepository(
        private val groups: List<SavedLmsPlayerGroup>
    ) : PlayerGroupRepository {
        override fun observeGroups(endpointKey: String): Flow<List<SavedLmsPlayerGroup>> =
            flowOf(groups.filter { it.endpointKey == endpointKey })

        override suspend fun saveGroup(
            endpointKey: String,
            name: String,
            playerIds: List<String>
        ): SavedLmsPlayerGroup = throw UnsupportedOperationException()

        override suspend fun updateGroup(
            endpointKey: String,
            groupId: String,
            name: String,
            playerIds: List<String>
        ): Boolean = throw UnsupportedOperationException()

        override suspend fun removeGroup(endpointKey: String, groupId: String): Boolean =
            throw UnsupportedOperationException()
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
        val sentCommands = CopyOnWriteArrayList<LmsPlayerCommand>()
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
            stoppedPlayers.remove(memberPlayerId)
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
            sentCommands += command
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
