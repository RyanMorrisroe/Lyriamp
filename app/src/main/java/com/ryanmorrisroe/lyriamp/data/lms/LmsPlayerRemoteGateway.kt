package com.ryanmorrisroe.lyriamp.data.lms

data class LmsPlayerStatus(
    val mode: LmsPlaybackMode,
    val title: String?,
    val artist: String?,
    val album: String?,
    val positionSeconds: Double,
    val durationSeconds: Double?,
    val canSeek: Boolean,
    val artworkId: String? = null,
    val artworkUrl: String? = null,
    val playlistIndex: Int? = null,
    val trackId: String? = null
)

data class LmsQueueItem(
    val index: Int,
    val trackId: String?,
    val title: String,
    val artist: String?,
    val album: String?,
    val durationSeconds: Double?,
    val artworkId: String?,
    val artworkUrl: String?
)

data class LmsPlayerQueuePage(
    val items: List<LmsQueueItem>,
    val offset: Int,
    val totalCount: Int,
    val currentIndex: Int?
)

enum class LmsQueueAddPosition {
    END,
    NEXT
}

data class LmsPlayerMixerState(
    val volumePercent: Int,
    val isMuted: Boolean
)

data class LmsPlayerPlaybackOptions(
    val shuffleMode: LmsShuffleMode,
    val repeatMode: LmsRepeatMode
)

data class LmsSyncGroup(val playerIds: List<String>) {
    init {
        require(playerIds.size >= 2) { "A sync group must contain at least two players." }
        require(playerIds.all(String::isNotBlank)) { "Player IDs cannot be blank." }
        require(playerIds.distinct().size == playerIds.size) {
            "A sync group cannot contain duplicate players."
        }
    }

    val leaderPlayerId: String
        get() = playerIds.first()
}

enum class LmsShuffleMode(val cliValue: Int) {
    OFF(0),
    SONGS(1),
    ALBUMS(2);

    companion object {
        fun fromCliValue(value: Int): LmsShuffleMode? = entries.firstOrNull { it.cliValue == value }
    }
}

enum class LmsRepeatMode(val cliValue: Int) {
    OFF(0),
    TRACK(1),
    PLAYLIST(2);

    companion object {
        fun fromCliValue(value: Int): LmsRepeatMode? = entries.firstOrNull { it.cliValue == value }
    }
}

enum class LmsPlaybackMode {
    PLAYING,
    PAUSED,
    STOPPED,
    UNKNOWN
}

sealed interface LmsPlayerCommand {
    data object Play : LmsPlayerCommand
    data object Pause : LmsPlayerCommand
    data object Stop : LmsPlayerCommand
    data object Next : LmsPlayerCommand
    data object Previous : LmsPlayerCommand
    data class JumpTo(val playlistIndex: Int) : LmsPlayerCommand {
        init {
            require(playlistIndex >= 0) { "Playlist index cannot be negative." }
        }
    }
    data class SeekTo(val positionSeconds: Int) : LmsPlayerCommand {
        init {
            require(positionSeconds >= 0) { "Seek position cannot be negative." }
        }
    }
    data class SetVolume(val percent: Int) : LmsPlayerCommand {
        init {
            require(percent in 0..100) { "Volume must be between 0 and 100." }
        }
    }
    data class SetMuted(val muted: Boolean) : LmsPlayerCommand
    data class SetPower(val poweredOn: Boolean) : LmsPlayerCommand
    data class SetShuffleMode(val mode: LmsShuffleMode) : LmsPlayerCommand
    data class SetRepeatMode(val mode: LmsRepeatMode) : LmsPlayerCommand

    fun toCliTokens(): List<String> = when (this) {
        Play -> listOf("play")
        Pause -> listOf("pause")
        Stop -> listOf("stop")
        Next -> listOf("playlist", "index", "+1")
        Previous -> listOf("playlist", "index", "-1")
        is JumpTo -> listOf("playlist", "index", playlistIndex.toString())
        is SeekTo -> listOf("time", positionSeconds.toString())
        is SetVolume -> listOf("mixer", "volume", percent.toString())
        is SetMuted -> listOf("mixer", "muting", if (muted) "1" else "0")
        is SetPower -> listOf("power", if (poweredOn) "1" else "0")
        is SetShuffleMode -> listOf("playlist", "shuffle", mode.cliValue.toString())
        is SetRepeatMode -> listOf("playlist", "repeat", mode.cliValue.toString())
    }
}

interface LmsPlayerRemoteGateway {
    suspend fun getPlayerStatus(connection: LmsServerConnection, playerId: String): LmsPlayerStatus

    suspend fun getSyncGroupMembers(connection: LmsServerConnection, playerId: String): List<String>

    suspend fun getSyncGroups(connection: LmsServerConnection): List<LmsSyncGroup>

    suspend fun syncPlayers(
        connection: LmsServerConnection,
        leaderPlayerId: String,
        memberPlayerId: String
    )

    suspend fun unsyncPlayer(connection: LmsServerConnection, playerId: String)

    suspend fun getPlayerQueue(
        connection: LmsServerConnection,
        playerId: String,
        offset: Int,
        limit: Int
    ): LmsPlayerQueuePage

    suspend fun addQueueItem(
        connection: LmsServerConnection,
        playerId: String,
        item: LmsLibraryItem,
        position: LmsQueueAddPosition
    )

    suspend fun removeQueueItem(
        connection: LmsServerConnection,
        playerId: String,
        index: Int
    )

    suspend fun moveQueueItem(
        connection: LmsServerConnection,
        playerId: String,
        fromIndex: Int,
        toIndex: Int
    )

    suspend fun getPlayerMixerState(
        connection: LmsServerConnection,
        playerId: String
    ): LmsPlayerMixerState

    suspend fun getPlayerPlaybackOptions(
        connection: LmsServerConnection,
        playerId: String
    ): LmsPlayerPlaybackOptions

    suspend fun sendCommand(
        connection: LmsServerConnection,
        playerId: String,
        command: LmsPlayerCommand
    )
}