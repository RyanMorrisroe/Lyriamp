package com.ryanmorrisroe.lyriamp.media

import android.os.Bundle
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.SessionError
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.ryanmorrisroe.lyriamp.LyriampApplication
import com.ryanmorrisroe.lyriamp.R
import com.ryanmorrisroe.lyriamp.data.lms.ActiveJourneyRun
import com.ryanmorrisroe.lyriamp.data.lms.JourneyCoordinator
import com.ryanmorrisroe.lyriamp.data.lms.JourneyCoordinatorState
import com.ryanmorrisroe.lyriamp.data.lms.JourneyDestination
import com.ryanmorrisroe.lyriamp.data.lms.JourneyStop
import java.util.concurrent.CopyOnWriteArraySet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@UnstableApi
class LmsRemotePlaybackService : MediaSessionService() {
    private lateinit var mediaSession: MediaSession
    private lateinit var remotePlayer: LmsRemotePlayer
    private lateinit var journeyCoordinator: JourneyCoordinator
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val connectedControllers = CopyOnWriteArraySet<MediaSession.ControllerInfo>()
    private val journeyCallback = object : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val defaultCommands = if (controller.isTrusted) {
                MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
            } else {
                MediaSession.ConnectionResult.DEFAULT_UNTRUSTED_SESSION_COMMANDS
            }
            val sessionCommands = defaultCommands.buildUpon()
                .add(PREVIOUS_JOURNEY_COMMAND)
                .add(NEXT_JOURNEY_COMMAND)
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
                .setAvailableSessionCommands(sessionCommands)
                .setMediaButtonPreferences(journeyButtons(journeyCoordinator.state.value))
                .build()
        }

        override fun onPostConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ) {
            connectedControllers += controller
            val buttons = journeyButtons(journeyCoordinator.state.value)
            session.setMediaButtonPreferences(controller, buttons)
            session.setCustomLayout(controller, buttons)
        }

        override fun onDisconnected(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ) {
            connectedControllers -= controller
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                ACTION_PREVIOUS_JOURNEY -> journeyCoordinator.previous()
                ACTION_NEXT_JOURNEY -> journeyCoordinator.next()
                else -> return Futures.immediateFuture(
                    SessionResult(SessionError.ERROR_NOT_SUPPORTED)
                )
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    override fun onCreate() {
        super.onCreate()
        val app = application as LyriampApplication
        journeyCoordinator = app.journeyCoordinator
        remotePlayer = LmsRemotePlayer(
            app.activePlayerStore,
            app.playerRemoteGateway,
            app,
            app.artworkImageLoader
        )
        mediaSession = MediaSession.Builder(this, remotePlayer)
            .setCallback(journeyCallback)
            .build()
        serviceScope.launch {
            journeyCoordinator.state.collectLatest { state ->
                val buttons = journeyButtons(state)
                connectedControllers.forEach { controller ->
                    mediaSession.setMediaButtonPreferences(controller, buttons)
                    mediaSession.setCustomLayout(controller, buttons)
                }
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession = mediaSession

    override fun onDestroy() {
        mediaSession.release()
        remotePlayer.release()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun journeyButtons(state: JourneyCoordinatorState): List<CommandButton> {
        val run = state.activeRun?.takeIf(ActiveJourneyRun::isEnabled)
            ?: return emptyList()
        val previous = run.stops.getOrNull(run.currentStopIndex - 1)
        val next = run.stops.getOrNull(run.currentStopIndex + 1)
        return listOf(
            CommandButton.Builder(CommandButton.ICON_UNDEFINED)
                .setCustomIconResId(R.drawable.ic_journey_previous)
                .setDisplayName(previous?.let { "Previous · ${destinationName(it, state)}" } ?: "Previous · Start")
                .setSessionCommand(PREVIOUS_JOURNEY_COMMAND)
                .setEnabled(previous != null)
                .setSlots(CommandButton.SLOT_BACK_SECONDARY)
                .build(),
            CommandButton.Builder(CommandButton.ICON_UNDEFINED)
                .setCustomIconResId(R.drawable.ic_journey_next)
                .setDisplayName(next?.let { "Next · ${destinationName(it, state)}" } ?: "Next · End")
                .setSessionCommand(NEXT_JOURNEY_COMMAND)
                .setEnabled(next != null)
                .setSlots(CommandButton.SLOT_FORWARD_SECONDARY)
                .build()
        )
    }

    private fun destinationName(stop: JourneyStop, state: JourneyCoordinatorState): String =
        when (val destination = stop.destination) {
            is JourneyDestination.Player ->
                state.players.firstOrNull { it.id == destination.playerId }?.name
                    ?: destination.playerId
            is JourneyDestination.SavedGroup ->
                state.playerGroups.firstOrNull { it.id == destination.groupId }?.name
                    ?: "Unavailable group"
        }

    private companion object {
        const val ACTION_PREVIOUS_JOURNEY = "com.ryanmorrisroe.lyriamp.journey.PREVIOUS"
        const val ACTION_NEXT_JOURNEY = "com.ryanmorrisroe.lyriamp.journey.NEXT"
        val PREVIOUS_JOURNEY_COMMAND =
            SessionCommand(ACTION_PREVIOUS_JOURNEY, Bundle.EMPTY)
        val NEXT_JOURNEY_COMMAND =
            SessionCommand(ACTION_NEXT_JOURNEY, Bundle.EMPTY)
    }
}