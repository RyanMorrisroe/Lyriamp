package com.ryanmorrisroe.lyriamp

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.ryanmorrisroe.lyriamp.data.lms.LmsLibraryItemType
import com.ryanmorrisroe.lyriamp.data.lms.JourneyCoordinator
import com.ryanmorrisroe.lyriamp.data.persistence.LastSessionLocation
import com.ryanmorrisroe.lyriamp.data.persistence.LastSessionRepository
import com.ryanmorrisroe.lyriamp.data.persistence.LastSessionSnapshot
import com.ryanmorrisroe.lyriamp.data.lms.LmsPlayer
import com.ryanmorrisroe.lyriamp.data.lms.endpointKey
import com.ryanmorrisroe.lyriamp.data.receiver.ReceiverHandoffCoordinator
import com.ryanmorrisroe.lyriamp.feature.connection.ConnectionViewModel
import com.ryanmorrisroe.lyriamp.feature.connection.ConnectionsScreen
import com.ryanmorrisroe.lyriamp.feature.connection.PlayerSelectionScreen
import com.ryanmorrisroe.lyriamp.feature.connection.ServerSetupScreen
import com.ryanmorrisroe.lyriamp.feature.library.LibraryScreen
import com.ryanmorrisroe.lyriamp.feature.library.LibraryLocation
import com.ryanmorrisroe.lyriamp.feature.library.LibraryViewModel
import com.ryanmorrisroe.lyriamp.feature.library.HomeViewModel
import com.ryanmorrisroe.lyriamp.feature.library.libraryLocationKey
import com.ryanmorrisroe.lyriamp.feature.player.NowPlayingScreen
import com.ryanmorrisroe.lyriamp.feature.player.PlayerQueueScreen
import com.ryanmorrisroe.lyriamp.feature.receiver.ReceiverAssignmentScreen
import com.ryanmorrisroe.lyriamp.feature.receiver.ReceiverManagementScreen
import com.ryanmorrisroe.lyriamp.feature.receiver.ReceiverManagementViewModel
import com.ryanmorrisroe.lyriamp.feature.journey.JourneyRoutesScreen
import com.ryanmorrisroe.lyriamp.feature.settings.ColorSettingsScreen
import com.ryanmorrisroe.lyriamp.feature.settings.DisplaySettingsScreen
import com.ryanmorrisroe.lyriamp.feature.settings.DisplayPreferencesViewModel
import com.ryanmorrisroe.lyriamp.feature.settings.HomeCustomizationScreen
import com.ryanmorrisroe.lyriamp.feature.settings.LookAndFeelScreen
import com.ryanmorrisroe.lyriamp.feature.settings.LoggingSettingsScreen
import com.ryanmorrisroe.lyriamp.feature.settings.LoggingSettingsViewModel
import com.ryanmorrisroe.lyriamp.feature.settings.SettingsScreen
import com.ryanmorrisroe.lyriamp.logging.AppLog
import com.ryanmorrisroe.lyriamp.logging.AppLogTags
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel

@Composable
fun LyriampAppNavigation(
    connectionViewModel: ConnectionViewModel,
    libraryViewModel: LibraryViewModel,
    displayPreferencesViewModel: DisplayPreferencesViewModel,
    loggingSettingsViewModel: LoggingSettingsViewModel,
    homeViewModel: HomeViewModel,
    mediaPlayer: Player?,
    lastSessionRepository: LastSessionRepository,
    journeyCoordinator: JourneyCoordinator,
    receiverManagementViewModel: ReceiverManagementViewModel,
    receiverHandoffCoordinator: ReceiverHandoffCoordinator
) {
    val navController = rememberNavController()
    val scope = rememberCoroutineScope()
    val connectionState by connectionViewModel.uiState.collectAsStateWithLifecycle()
    val receiverEndpointKey = connectionState.activeConnection?.endpointKey()
    LaunchedEffect(receiverEndpointKey) {
        receiverManagementViewModel.observeEndpoint(receiverEndpointKey)
    }
    var pendingRestore by remember { mutableStateOf<LastSessionSnapshot?>(null) }
    var recoverySnapshot by remember { mutableStateOf<LastSessionSnapshot?>(null) }
    val sessionSaves = remember { Channel<LastSessionSnapshot>(Channel.CONFLATED) }
    var sessionSaveError by remember { mutableStateOf<String?>(null) }
    var failedSnapshot by remember { mutableStateOf<LastSessionSnapshot?>(null) }

    LaunchedEffect(lastSessionRepository) {
        for (snapshot in sessionSaves) {
            try {
                lastSessionRepository.save(snapshot)
                sessionSaveError = null
                failedSnapshot = null
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                AppLog.warning(
                    AppLogTags.PREFERENCES,
                    "last_session.save_failed",
                    exception
                )
                failedSnapshot = snapshot
                sessionSaveError = "Could not save your library position: ${exception.message}"
            }
        }
    }

    fun openConnections() {
        navController.navigate(CONNECTIONS_ROUTE) {
            popUpTo(navController.graph.id) { inclusive = true }
            launchSingleTop = true
        }
    }

    fun openLibraryAsRoot() {
        navController.navigate(LIBRARY_ROUTE) {
            popUpTo(navController.graph.id) { inclusive = true }
            launchSingleTop = true
        }
    }

    fun openRestoreAsRoot() {
        navController.navigate(RESTORING_ROUTE) {
            popUpTo(navController.graph.id) { inclusive = true }
            launchSingleTop = true
        }
    }

    fun openReceiverAssignment(playerId: String?, receiverId: String?) {
        navController.navigate(
            "$RECEIVER_ASSIGNMENT_BASE?playerId=${Uri.encode(playerId.orEmpty())}" +
                "&receiverId=${Uri.encode(receiverId.orEmpty())}"
        )
    }

    fun restoreLibrary(snapshot: LastSessionSnapshot) {
        libraryViewModel.restoreSession(
            locationStack = snapshot.locationStack.map { location ->
                LibraryLocation(location.title, location.query, location.filter)
            },
            searchText = snapshot.searchText,
            scrollAnchor = snapshot.scrollAnchor,
            activeTab = snapshot.activeTab,
            lastVisitedTab = snapshot.lastVisitedTab,
            tabs = snapshot.tabs
        )
    }

    LaunchedEffect(
        connectionState.offlineMessage,
        connectionState.connectionRecoveryRequired
    ) {
        if (
            connectionState.offlineMessage != null ||
            connectionState.connectionRecoveryRequired
        ) {
            if (recoverySnapshot == null) {
                recoverySnapshot = try {
                    lastSessionRepository.load()
                } catch (exception: CancellationException) {
                    throw exception
                } catch (exception: Exception) {
                    AppLog.warning(
                        AppLogTags.PREFERENCES,
                        "last_session.recovery_load_failed",
                        exception
                    )
                    null
                }
            }
            if (navController.currentDestination?.route != CONNECTIONS_ROUTE) {
                openConnections()
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = RESTORING_ROUTE,
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        enterTransition = { EnterTransition.None },
        exitTransition = { ExitTransition.None },
        popEnterTransition = { EnterTransition.None },
        popExitTransition = { ExitTransition.None }
    ) {
        composable(RESTORING_ROUTE) {
            LaunchedEffect(Unit) {
                val snapshot = try {
                    lastSessionRepository.load()
                } catch (exception: CancellationException) {
                    throw exception
                } catch (exception: Exception) {
                    AppLog.warning(
                        AppLogTags.PREFERENCES,
                        "last_session.load_failed",
                        exception
                    )
                    null
                }
                if (snapshot == null) {
                    openConnections()
                } else {
                    pendingRestore = snapshot
                }
            }
            val snapshot = pendingRestore
            if (snapshot == null) {
                RestoringScreen()
            } else {
                RestoreLastSessionScreen(
                    snapshot = snapshot,
                    connectionViewModel = connectionViewModel,
                    onUnavailable = {
                        recoverySnapshot = snapshot
                        pendingRestore = null
                        if (
                            connectionViewModel.uiState.value.offlineMessage == null &&
                            !connectionViewModel.uiState.value.connectionRecoveryRequired
                        ) {
                            openConnections()
                        }
                    },
                    onConnected = { player ->
                        if (player == null) {
                            navController.navigate("$PLAYER_SELECTION_ROUTE?$ORIGIN_ARGUMENT=restore") {
                                popUpTo(RESTORING_ROUTE) { inclusive = true }
                            }
                        } else {
                            connectionViewModel.restorePlayerSelection(
                                playerId = player.id,
                                playerIds = snapshot.selectedPlayerIds,
                                selectedGroupId = snapshot.selectedGroupId,
                                onApplied = {
                                    restoreLibrary(snapshot)
                                    pendingRestore = null
                                    recoverySnapshot = null
                                    navController.navigate(LIBRARY_ROUTE) {
                                        popUpTo(RESTORING_ROUTE) { inclusive = true }
                                        launchSingleTop = true
                                    }
                                },
                                onFailure = {
                                    navController.navigate("$PLAYER_SELECTION_ROUTE?$ORIGIN_ARGUMENT=restore") {
                                        popUpTo(RESTORING_ROUTE) { inclusive = true }
                                    }
                                }
                            )
                        }
                    }
                )
            }
        }
        composable(CONNECTIONS_ROUTE) {
            ConnectionsScreen(
                viewModel = connectionViewModel,
                onAddServer = {
                    connectionViewModel.clearConnectionRecovery()
                    pendingRestore = null
                    navController.navigate(SERVER_SETUP_ROUTE)
                },
                onConnectSavedServer = { profileId ->
                    connectionViewModel.clearConnectionRecovery()
                    pendingRestore = null
                    recoverySnapshot = null
                    navController.navigate(
                        "$SERVER_SETUP_ROUTE?profileId=${Uri.encode(profileId)}"
                    )
                },
                onEditSavedServer = { profileId ->
                    connectionViewModel.clearConnectionRecovery()
                    pendingRestore = null
                    recoverySnapshot = null
                    navController.navigate(
                        "$SERVER_SETUP_ROUTE?profileId=${Uri.encode(profileId)}&edit=true"
                    )
                },
                retryLastSessionProfileId = recoverySnapshot
                    ?.serverProfileId
                    ?.takeIf {
                        connectionState.offlineMessage != null &&
                            it == connectionState.serverProfileId
                    },
                onRetryLastSession = {
                    connectionViewModel.clearConnectionRecovery()
                    pendingRestore = null
                    recoverySnapshot = null
                    openRestoreAsRoot()
                },
                onRemoveSavedServer = { profileId ->
                    scope.launch {
                        if (lastSessionRepository.load()?.serverProfileId == profileId) {
                            lastSessionRepository.clear()
                            recoverySnapshot = null
                        }
                        connectionViewModel.removeSavedServer(profileId)
                    }
                },
                onBack = if (navController.previousBackStackEntry != null) {
                    {
                        if (libraryViewModel.uiState.value.activePlayer == null) openConnections()
                        else navController.popBackStack()
                    }
                } else null
            )
        }
        composable(
            route = "$SERVER_SETUP_ROUTE?$PROFILE_ID_ARGUMENT={$PROFILE_ID_ARGUMENT}&$EDIT_MODE_ARGUMENT={$EDIT_MODE_ARGUMENT}",
            arguments = listOf(
                navArgument(PROFILE_ID_ARGUMENT) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
                navArgument(EDIT_MODE_ARGUMENT) {
                    type = NavType.BoolType
                    defaultValue = false
                }
            )
        ) { entry ->
            ServerSetupScreen(
                viewModel = connectionViewModel,
                savedProfileId = entry.arguments?.getString(PROFILE_ID_ARGUMENT),
                editMode = entry.arguments?.getBoolean(EDIT_MODE_ARGUMENT) ?: false,
                onBack = {
                    if (!navController.popBackStack()) openConnections()
                },
                onConnected = {
                    navController.navigate("$PLAYER_SELECTION_ROUTE?$ORIGIN_ARGUMENT=setup") {
                        popUpTo(entry.destination.id) { inclusive = true }
                    }
                }
            )
        }
        composable(
            route = "$PLAYER_SELECTION_ROUTE?origin={$ORIGIN_ARGUMENT}",
            arguments = listOf(
                navArgument(ORIGIN_ARGUMENT) {
                    type = NavType.StringType
                    defaultValue = "setup"
                }
            )
        ) { entry ->
            val origin = entry.arguments?.getString(ORIGIN_ARGUMENT)
            PlayerSelectionScreen(
                viewModel = connectionViewModel,
                onPlayerSelected = {
                    when (origin) {
                        "setup" -> {
                            libraryViewModel.resetToRoot()
                            openLibraryAsRoot()
                        }
                        "restore" -> {
                            pendingRestore?.let(::restoreLibrary)
                            pendingRestore = null
                            recoverySnapshot = null
                            openLibraryAsRoot()
                        }
                        else -> navController.popBackStack()
                    }
                },
                onBack = {
                    if (!navController.popBackStack()) openConnections()
                },
                onChangeServer = ::openConnections,
                onManageReceivers = { navController.navigate(RECEIVERS_ROUTE) },
                onAssignReceiver = { playerId ->
                    openReceiverAssignment(playerId, null)
                },
                receiverHandoffCoordinator = receiverHandoffCoordinator
            )
        }
        composable(
            route = LIBRARY_DESTINATION_ROUTE,
            arguments = listOf(
                navArgument(QUEUE_PICKER_ARGUMENT) {
                    type = NavType.BoolType
                    defaultValue = false
                }
            )
        ) { entry ->
            val queuePickerMode = entry.arguments?.getBoolean(QUEUE_PICKER_ARGUMENT) ?: false
            LibraryScreen(
                viewModel = libraryViewModel,
                connectionViewModel = connectionViewModel,
                homeViewModel = homeViewModel,
                mediaPlayer = mediaPlayer,
                onChangePlayer = {
                    navController.navigate("$PLAYER_SELECTION_ROUTE?origin=library")
                },
                displayPreferencesViewModel = displayPreferencesViewModel,
                onOpenSettings = { navController.navigate(SETTINGS_ROUTE) },
                onCustomizeHome = { navController.navigate(HOME_CUSTOMIZATION_ROUTE) },
                onOpenNowPlaying = { navController.navigate(NOW_PLAYING_ROUTE) },
                sessionError = sessionSaveError,
                onRetrySessionSave = { failedSnapshot?.let { sessionSaves.trySend(it) } },
                queuePickerMode = queuePickerMode,
                onBackFromQueuePicker = {
                    if (!navController.popBackStack(NOW_PLAYING_ROUTE, inclusive = false)) {
                        navController.popBackStack()
                    }
                },
                onLibraryStateChanged = { locations, searchText, anchor ->
                    val player = libraryViewModel.uiState.value.activePlayer
                    val profileId = connectionViewModel.uiState.value.serverProfileId
                    if (player != null && profileId != null &&
                        libraryViewModel.isCurrentLocation(locations, searchText)
                    ) {
                        val snapshot = LastSessionSnapshot(
                            serverProfileId = profileId,
                            playerId = player.playerId,
                            selectedPlayerIds = player.selectedPlayerIds,
                            selectedGroupId = player.selectedGroupId,
                            locationStack = locations.map { location ->
                                LastSessionLocation(location.title, location.query, location.filter)
                            },
                            searchText = searchText,
                            scrollAnchor = anchor?.takeIf {
                                it.locationKey == libraryLocationKey(locations) &&
                                    it.searchText == searchText
                            },
                            activeTab = libraryViewModel.currentTab().name,
                            lastVisitedTab = libraryViewModel.lastVisitedTab()?.name,
                            tabs = libraryViewModel.savedTabs()
                        )
                        if (sessionSaves.trySend(snapshot).isFailure) {
                            failedSnapshot = snapshot
                            sessionSaveError = "Could not queue your library position for saving."
                        }
                    }
                }
            )
        }
        composable(SETTINGS_ROUTE) {
            SettingsScreen(
                onBack = { navController.popBackStack() },
                onConnections = { navController.navigate(CONNECTIONS_ROUTE) },
                onLookAndFeel = { navController.navigate(LOOK_AND_FEEL_ROUTE) },
                onLogging = { navController.navigate(LOGGING_SETTINGS_ROUTE) },
                onCustomizeHome = { navController.navigate(HOME_CUSTOMIZATION_ROUTE) },
                onJourneys = { navController.navigate(JOURNEY_SETTINGS_ROUTE) },
                onReceivers = { navController.navigate(RECEIVERS_ROUTE) }
            )
        }
        composable(RECEIVERS_ROUTE) {
            ReceiverManagementScreen(
                viewModel = receiverManagementViewModel,
                endpointKey = receiverEndpointKey,
                players = connectionState.players,
                onBack = {
                    if (!navController.popBackStack()) openConnections()
                },
                onAssignReceiver = ::openReceiverAssignment
            )
        }
        composable(
            route = RECEIVER_ASSIGNMENT_ROUTE,
            arguments = listOf(
                navArgument(RECEIVER_PLAYER_ID_ARGUMENT) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
                navArgument(RECEIVER_ID_ARGUMENT) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                }
            )
        ) { entry ->
            ReceiverAssignmentScreen(
                viewModel = receiverManagementViewModel,
                endpointKey = receiverEndpointKey,
                players = connectionState.players,
                initialPlayerId = entry.arguments
                    ?.getString(RECEIVER_PLAYER_ID_ARGUMENT)
                    ?.takeIf(String::isNotBlank),
                initialReceiverId = entry.arguments
                    ?.getString(RECEIVER_ID_ARGUMENT)
                    ?.takeIf(String::isNotBlank),
                onBack = {
                    if (!navController.popBackStack()) openConnections()
                },
                onManageReceivers = { navController.navigate(RECEIVERS_ROUTE) }
            )
        }
        composable(LOOK_AND_FEEL_ROUTE) {
            LookAndFeelScreen(
                viewModel = displayPreferencesViewModel,
                onBack = { navController.popBackStack() },
                onDisplay = { navController.navigate(DISPLAY_SETTINGS_ROUTE) },
                onColors = { navController.navigate(COLOR_SETTINGS_ROUTE) }
            )
        }
        composable(DISPLAY_SETTINGS_ROUTE) {
            DisplaySettingsScreen(
                viewModel = displayPreferencesViewModel,
                onBack = { navController.popBackStack() }
            )
        }
        composable(COLOR_SETTINGS_ROUTE) {
            ColorSettingsScreen(
                viewModel = displayPreferencesViewModel,
                onBack = { navController.popBackStack() }
            )
        }
        composable(LOGGING_SETTINGS_ROUTE) {
            LoggingSettingsScreen(
                viewModel = loggingSettingsViewModel,
                onBack = { navController.popBackStack() }
            )
        }
        composable(JOURNEY_SETTINGS_ROUTE) {
            JourneyRoutesScreen(
                connectionViewModel = connectionViewModel,
                journeyCoordinator = journeyCoordinator,
                onBack = { navController.popBackStack() }
            )
        }
        composable(HOME_CUSTOMIZATION_ROUTE) {
            HomeCustomizationScreen(
                viewModel = homeViewModel,
                onBack = { navController.popBackStack() }
            )
        }
        composable(
            route = NOW_PLAYING_ROUTE,
            enterTransition = {
                slideInVertically(
                    initialOffsetY = { fullHeight -> fullHeight },
                    animationSpec = tween(360, easing = FastOutSlowInEasing)
                )
            },
            exitTransition = { ExitTransition.None },
            popEnterTransition = { EnterTransition.None },
            popExitTransition = {
                slideOutVertically(
                    targetOffsetY = { fullHeight -> fullHeight },
                    animationSpec = tween(360, easing = FastOutSlowInEasing)
                )
            }
        ) {
            NowPlayingScreen(
                player = mediaPlayer,
                connectionViewModel = connectionViewModel,
                journeyCoordinator = journeyCoordinator,
                receiverManagementViewModel = receiverManagementViewModel,
                receiverHandoffCoordinator = receiverHandoffCoordinator,
                onBack = { navController.popBackStack() },
                onOpenPlayers = {
                    navController.navigate("$PLAYER_SELECTION_ROUTE?origin=now-playing")
                },
                onAddToQueue = { navController.navigate(QUEUE_PICKER_ROUTE) },
                onOpenQueue = { navController.navigate(PLAYER_QUEUE_ROUTE) },
                onOpenArtist = { title ->
                    if (!navController.popBackStack(LIBRARY_ROUTE, inclusive = false)) {
                        libraryViewModel.resetToRoot()
                        openLibraryAsRoot()
                    }
                    libraryViewModel.openMetadataItem(LmsLibraryItemType.ARTIST, title)
                },
                onOpenAlbum = { title ->
                    if (!navController.popBackStack(LIBRARY_ROUTE, inclusive = false)) {
                        libraryViewModel.resetToRoot()
                        openLibraryAsRoot()
                    }
                    libraryViewModel.openMetadataItem(LmsLibraryItemType.ALBUM, title)
                },
                onOpenJourneys = { navController.navigate(JOURNEY_SETTINGS_ROUTE) }
            )
        }
        composable(PLAYER_QUEUE_ROUTE) {
            PlayerQueueScreen(
                connectionViewModel = connectionViewModel,
                onBack = { navController.popBackStack() },
                onAddToQueue = {
                    navController.navigate(QUEUE_PICKER_ROUTE) {
                        popUpTo(NOW_PLAYING_ROUTE) { inclusive = false }
                    }
                }
            )
        }
    }
}

private const val CONNECTIONS_ROUTE = "connections"
private const val RESTORING_ROUTE = "restoring"
private const val SERVER_SETUP_ROUTE = "server-setup"
private const val PLAYER_SELECTION_ROUTE = "player-selection"
private const val QUEUE_PICKER_ARGUMENT = "queuePicker"
private const val LIBRARY_DESTINATION_ROUTE = "library?queuePicker={$QUEUE_PICKER_ARGUMENT}"
private const val LIBRARY_ROUTE = "library?queuePicker=false"
private const val QUEUE_PICKER_ROUTE = "library?queuePicker=true"
private const val NOW_PLAYING_ROUTE = "now-playing"
private const val PLAYER_QUEUE_ROUTE = "player-queue"
private const val SETTINGS_ROUTE = "settings"
private const val LOOK_AND_FEEL_ROUTE = "settings/look-and-feel"
private const val DISPLAY_SETTINGS_ROUTE = "settings/look-and-feel/display"
private const val COLOR_SETTINGS_ROUTE = "settings/look-and-feel/colors"
private const val LOGGING_SETTINGS_ROUTE = "settings/logging"
private const val HOME_CUSTOMIZATION_ROUTE = "settings/home"
private const val JOURNEY_SETTINGS_ROUTE = "settings/journeys"
private const val RECEIVERS_ROUTE = "receivers"
private const val RECEIVER_ASSIGNMENT_BASE = "receiver-assignment"
private const val RECEIVER_PLAYER_ID_ARGUMENT = "playerId"
private const val RECEIVER_ID_ARGUMENT = "receiverId"
private const val RECEIVER_ASSIGNMENT_ROUTE =
    "$RECEIVER_ASSIGNMENT_BASE?playerId={$RECEIVER_PLAYER_ID_ARGUMENT}&receiverId={$RECEIVER_ID_ARGUMENT}"
private const val PROFILE_ID_ARGUMENT = "profileId"
private const val EDIT_MODE_ARGUMENT = "edit"
private const val ORIGIN_ARGUMENT = "origin"

@Composable
private fun RestoreLastSessionScreen(
    snapshot: LastSessionSnapshot,
    connectionViewModel: ConnectionViewModel,
    onUnavailable: () -> Unit,
    onConnected: (LmsPlayer?) -> Unit
) {
    val context = LocalContext.current
    val permissionRequired = Build.VERSION.SDK_INT >= 37
    var hasNetworkPermission by remember(snapshot.serverProfileId) {
        mutableStateOf(
            !permissionRequired || context.checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var showPermissionRationale by remember(snapshot.serverProfileId) {
        mutableStateOf(permissionRequired && !hasNetworkPermission)
    }
    var hasStartedRestore by remember(snapshot.serverProfileId) { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            hasNetworkPermission = true
        } else {
            connectionViewModel.onLocalNetworkPermissionDenied()
            onUnavailable()
        }
    }

    LaunchedEffect(hasNetworkPermission, snapshot.serverProfileId) {
        if (hasNetworkPermission && !hasStartedRestore) {
            hasStartedRestore = true
            if (connectionViewModel.connectSavedServer(snapshot.serverProfileId)) {
                val connectedIds = connectionViewModel.uiState.value.players
                    .filter(LmsPlayer::connected)
                    .map(LmsPlayer::id)
                    .toSet()
                val requiredIds = snapshot.selectedPlayerIds.ifEmpty { listOf(snapshot.playerId) }
                val player = connectionViewModel.uiState.value.players.firstOrNull {
                    it.id == snapshot.playerId && it.connected &&
                        requiredIds.all(connectedIds::contains)
                }
                onConnected(player)
            } else {
                onUnavailable()
            }
        }
    }

    if (showPermissionRationale) {
        AlertDialog(
            onDismissRequest = {
                showPermissionRationale = false
                connectionViewModel.onLocalNetworkPermissionDenied()
                onUnavailable()
            },
            title = { Text("Reconnect to your LMS") },
            text = {
                Text("Lyriamp needs local-network access to reconnect to your saved server. It does not scan for servers.")
            },
            confirmButton = {
                TextButton(onClick = {
                    showPermissionRationale = false
                    permissionLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
                }) { Text("Continue") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showPermissionRationale = false
                    connectionViewModel.onLocalNetworkPermissionDenied()
                    onUnavailable()
                }) { Text("Not now") }
            }
        )
    }
    RestoringScreen()
}

@Composable
private fun RestoringScreen() {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CircularProgressIndicator()
        Text("Restoring your last session...", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
