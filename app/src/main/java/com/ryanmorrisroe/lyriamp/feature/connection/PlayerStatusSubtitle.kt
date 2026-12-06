package com.ryanmorrisroe.lyriamp.feature.connection

import com.ryanmorrisroe.lyriamp.data.lms.LmsPlaybackMode
import com.ryanmorrisroe.lyriamp.data.lms.LmsPlayer
import com.ryanmorrisroe.lyriamp.data.lms.LmsPlayerStatus

internal fun playerStatusSubtitle(
    player: LmsPlayer,
    status: LmsPlayerStatus?,
    failed: Boolean
): String = when {
    !player.connected -> "Offline"
    failed -> "Could not read current track"
    status == null -> "Loading current track..."
    status.mode == LmsPlaybackMode.PLAYING ->
        status.title?.trim()?.takeIf(String::isNotBlank) ?: "Track title unavailable"
    status.mode == LmsPlaybackMode.UNKNOWN -> "Could not read current track"
    else -> "Not playing"
}
