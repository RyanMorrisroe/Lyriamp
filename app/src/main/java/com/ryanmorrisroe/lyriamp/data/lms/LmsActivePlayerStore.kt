package com.ryanmorrisroe.lyriamp.data.lms

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.channels.Channel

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

data class LmsActivePlayerTransition(
    val previous: LmsActivePlayer?,
    val current: LmsActivePlayer?
)

class LmsActivePlayerStore {
    private val mutableActivePlayer = MutableStateFlow<LmsActivePlayer?>(null)
    val activePlayer = mutableActivePlayer.asStateFlow()
    private val selectionEvents = Channel<LmsActivePlayerTransition>(Channel.UNLIMITED)
    val selectionTransitions = selectionEvents.receiveAsFlow()
    private val mutablePlaybackRefreshRevision = MutableStateFlow(0L)
    val playbackRefreshRevision = mutablePlaybackRefreshRevision.asStateFlow()
    private val selectionLock = Any()

    fun select(player: LmsActivePlayer) {
        updateSelection(player)
    }

    fun clear() {
        updateSelection(null)
    }

    fun requestPlaybackRefresh() {
        mutablePlaybackRefreshRevision.update { it + 1 }
    }

    private fun updateSelection(player: LmsActivePlayer?) {
        synchronized(selectionLock) {
            val previous = mutableActivePlayer.value
            if (previous == player) return
            mutableActivePlayer.value = player
            check(selectionEvents.trySend(LmsActivePlayerTransition(previous, player)).isSuccess) {
                "Player-selection event queue is unavailable."
            }
        }
    }
}