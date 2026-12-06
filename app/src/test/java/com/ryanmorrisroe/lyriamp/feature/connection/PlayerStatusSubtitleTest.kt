package com.ryanmorrisroe.lyriamp.feature.connection

import com.ryanmorrisroe.lyriamp.data.lms.LmsPlaybackMode
import com.ryanmorrisroe.lyriamp.data.lms.LmsPlayer
import com.ryanmorrisroe.lyriamp.data.lms.LmsPlayerStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerStatusSubtitleTest {
    private val player = LmsPlayer("player-1", "Living Room", "Squeezebox", true, true)

    @Test
    fun playingPlayerShowsTheTrackName() {
        assertEquals(
            "Current track",
            playerStatusSubtitle(player, status(LmsPlaybackMode.PLAYING, "Current track"), false)
        )
    }

    @Test
    fun pausedOrStoppedPlayerShowsNotPlaying() {
        listOf(LmsPlaybackMode.PAUSED, LmsPlaybackMode.STOPPED).forEach { mode ->
            assertEquals(
                "Not playing",
                playerStatusSubtitle(player, status(mode, "Current track"), false)
            )
        }
    }

    @Test
    fun unavailableStatusDoesNotPretendThePlayerIsPlaying() {
        assertEquals(
            "Could not read current track",
            playerStatusSubtitle(player, status(LmsPlaybackMode.UNKNOWN, null), false)
        )
    }

    @Test
    fun offlineAndUnavailableReadsHaveClearLabels() {
        assertEquals("Offline", playerStatusSubtitle(player.copy(connected = false), null, false))
        assertEquals("Could not read current track", playerStatusSubtitle(player, null, true))
        assertEquals("Loading current track...", playerStatusSubtitle(player, null, false))
    }

    @Test
    fun playingWithoutATitleUsesAnExplicitFallback() {
        assertEquals(
            "Track title unavailable",
            playerStatusSubtitle(player, status(LmsPlaybackMode.PLAYING, " "), false)
        )
    }

    private fun status(mode: LmsPlaybackMode, title: String?) = LmsPlayerStatus(
        mode = mode,
        title = title,
        artist = null,
        album = null,
        positionSeconds = 0.0,
        durationSeconds = null,
        canSeek = false
    )
}
