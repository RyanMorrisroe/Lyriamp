package com.ryanmorrisroe.lyriamp.data.lms

import org.junit.Assert.assertThrows
import org.junit.Test

class LmsActivePlayerTest {
    @Test
    fun rejectsBlankSavedGroupId() {
        assertThrows(IllegalArgumentException::class.java) {
            activePlayer(selectedGroupId = " ")
        }
    }

    @Test
    fun rejectsDuplicatePlayerIdsInSelection() {
        assertThrows(IllegalArgumentException::class.java) {
            activePlayer(selectedPlayerIds = listOf("room", "room"))
        }
    }

    private fun activePlayer(
        selectedPlayerIds: List<String> = listOf("room"),
        selectedGroupId: String? = null
    ) = LmsActivePlayer(
        connection = LmsServerConnection("lms.local"),
        playerId = "room",
        playerName = "Room",
        selectedPlayerIds = selectedPlayerIds,
        selectedGroupId = selectedGroupId
    )
}
