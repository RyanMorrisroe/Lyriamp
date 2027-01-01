package com.ryanmorrisroe.lyriamp

import android.os.Bundle
import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.core.view.WindowCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.ryanmorrisroe.lyriamp.logging.AppLog
import com.ryanmorrisroe.lyriamp.logging.AppLogTags
import com.ryanmorrisroe.lyriamp.feature.connection.ConnectionViewModel
import com.ryanmorrisroe.lyriamp.feature.library.HomeViewModel
import com.ryanmorrisroe.lyriamp.feature.library.LibraryViewModel
import com.ryanmorrisroe.lyriamp.feature.receiver.ReceiverManagementViewModel
import com.ryanmorrisroe.lyriamp.feature.settings.DisplayPreferencesViewModel
import com.ryanmorrisroe.lyriamp.feature.settings.LoggingSettingsViewModel
import com.ryanmorrisroe.lyriamp.data.persistence.Appearance
import com.ryanmorrisroe.lyriamp.media.LmsRemotePlaybackService
import com.ryanmorrisroe.lyriamp.ui.theme.LyriampTheme
import kotlinx.coroutines.flow.MutableStateFlow

@UnstableApi
class MainActivity : ComponentActivity() {
    private var mediaControllerFuture: ListenableFuture<MediaController>? = null
    private val mediaController = MutableStateFlow<MediaController?>(null)
    private var shouldRecheckConnectionOnStart = false

    private val connectionViewModel: ConnectionViewModel by viewModels {
        val app = application as LyriampApplication
        ConnectionViewModel.Factory(
            app.connectionGateway,
            app.playerDirectory,
            app.playerRemoteGateway,
            app.activePlayerStore,
            app.savedServerRepository,
            app.playerGroupRepository,
            app.playbackTransferCoordinator
        )
    }

    private val libraryViewModel: LibraryViewModel by viewModels {
        val app = application as LyriampApplication
        LibraryViewModel.Factory(
            app.libraryGateway,
            app.activePlayerStore,
            app.displayPreferencesRepository
        )
    }
    private val displayPreferencesViewModel: DisplayPreferencesViewModel by viewModels {
        DisplayPreferencesViewModel.Factory(
            (application as LyriampApplication).displayPreferencesRepository
        )
    }
    private val loggingSettingsViewModel: LoggingSettingsViewModel by viewModels {
        LoggingSettingsViewModel.Factory(
            (application as LyriampApplication).loggingSettingsRepository
        )
    }
    private val homeViewModel: HomeViewModel by viewModels {
        val app = application as LyriampApplication
        HomeViewModel.Factory(
            app.libraryGateway,
            app.activePlayerStore,
            app.homePreferencesRepository
        )
    }
    private val receiverManagementViewModel: ReceiverManagementViewModel by viewModels {
        val app = application as LyriampApplication
        ReceiverManagementViewModel.Factory(
            app.receiverRepository,
            app.receiverControllerRegistry,
            app.receiverHandoffCoordinator
        )
    }

    override fun onStart() {
        super.onStart()
        if (shouldRecheckConnectionOnStart) {
            shouldRecheckConnectionOnStart = false
            connectionViewModel.recheckActiveConnectionAfterForeground()
        }
        val token = SessionToken(
            this,
            ComponentName(this, LmsRemotePlaybackService::class.java)
        )
        val future = MediaController.Builder(this, token).buildAsync()
        mediaControllerFuture = future
        future.addListener({
            if (mediaControllerFuture == future) {
                mediaController.value = try {
                    future.get()
                } catch (_: java.util.concurrent.CancellationException) {
                    null
                } catch (exception: Exception) {
                    AppLog.warning(
                        AppLogTags.MEDIA,
                        "media.controller_connection_failed",
                        exception
                    )
                    null
                }
            }
        }, MoreExecutors.directExecutor())
    }

    override fun onStop() {
        if (!isChangingConfigurations) shouldRecheckConnectionOnStart = true
        mediaController.value = null
        mediaControllerFuture?.let { MediaController.releaseFuture(it) }
        mediaControllerFuture = null
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val displayState by displayPreferencesViewModel.state.collectAsStateWithLifecycle()
            val darkTheme = when (displayState.preferences.appearance) {
                Appearance.SYSTEM -> isSystemInDarkTheme()
                Appearance.LIGHT -> false
                Appearance.DARK -> true
                Appearance.AMOLED -> true
            }
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
            LyriampTheme(
                darkTheme = darkTheme,
                colorSchemeSource = displayState.preferences.colorSchemeSource,
                customSeedColor = displayState.preferences.customSeedColor,
                amoled = displayState.preferences.appearance == Appearance.AMOLED
            ) {
                val player by mediaController.collectAsStateWithLifecycle()
                LyriampAppNavigation(
                    connectionViewModel = connectionViewModel,
                    libraryViewModel = libraryViewModel,
                    displayPreferencesViewModel = displayPreferencesViewModel,
                    loggingSettingsViewModel = loggingSettingsViewModel,
                    homeViewModel = homeViewModel,
                    mediaPlayer = player,
                    lastSessionRepository = (application as LyriampApplication).lastSessionRepository,
                    journeyCoordinator = (application as LyriampApplication).journeyCoordinator,
                    receiverManagementViewModel = receiverManagementViewModel,
                    receiverHandoffCoordinator =
                        (application as LyriampApplication).receiverHandoffCoordinator
                )
            }
        }
    }
}