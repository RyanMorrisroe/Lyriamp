package com.ryanmorrisroe.lyriamp.data.lms

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class LmsActivePlayer(
    val connection: LmsServerConnection,
    val playerId: String,
    val playerName: String,
    val selectedPlayerIds: List<String> = listOf(playerId),
    val selectedGroupId: String? = null,
    val selectionOrigin: ActivePlayerSelectionOrigin = ActivePlayerSelectionOrigin.USER
) {
    init {
        require(playerId.isNotBlank()) { "Player ID cannot be blank." }
        require(selectedPlayerIds.isNotEmpty()) { "A player selection cannot be empty." }
        require(playerId in selectedPlayerIds) { "The active player must be part of the selection." }
        require(selectedGroupId == null || selectedGroupId.isNotBlank()) {
            "Player group ID cannot be blank."
        }
        require(selectedPlayerIds.distinct().size == selectedPlayerIds.size) {
            "A player selection cannot contain duplicate players."
        }
    }
}

enum class ActivePlayerSelectionOrigin {
    USER,
    JOURNEY,
    RESTORE
}

class LmsActivePlayerStore {
    private val mutableActivePlayer = MutableStateFlow<LmsActivePlayer?>(null)
    val activePlayer = mutableActivePlayer.asStateFlow()
    private val mutablePlaybackRefreshRevision = MutableStateFlow(0L)
    val playbackRefreshRevision = mutablePlaybackRefreshRevision.asStateFlow()

    fun select(player: LmsActivePlayer) {
        mutableActivePlayer.value = player
    }

    fun clear() {
        mutableActivePlayer.value = null
    }

    fun requestPlaybackRefresh() {
        mutablePlaybackRefreshRevision.update { it + 1 }
    }
}