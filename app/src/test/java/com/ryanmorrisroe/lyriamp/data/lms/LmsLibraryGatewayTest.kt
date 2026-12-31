package com.ryanmorrisroe.lyriamp.data.lms

import org.junit.Assert.assertEquals
import org.junit.Test

class LmsLibraryGatewayTest {
    @Test
    fun exposesOnlySortOptionsSupportedByEachQuery() {
        val expectedOptions = mapOf(
            LmsLibraryQuery.ARTISTS to listOf(
                LmsLibrarySort.ARTIST,
                LmsLibrarySort.NEW,
                LmsLibrarySort.PLAY_COUNT,
                LmsLibrarySort.POPULAR,
                LmsLibrarySort.RECENTLY_PLAYED
            ),
            LmsLibraryQuery.ALBUMS to listOf(
                LmsLibrarySort.ALBUM,
                LmsLibrarySort.ARTIST_ALBUM,
                LmsLibrarySort.YEAR_ALBUM,
                LmsLibrarySort.YEAR_ARTIST_ALBUM,
                LmsLibrarySort.ART_FLOW,
                LmsLibrarySort.NEW,
                LmsLibrarySort.CHANGED,
                LmsLibrarySort.PLAY_COUNT,
                LmsLibrarySort.POPULAR,
                LmsLibrarySort.RECENTLY_PLAYED,
                LmsLibrarySort.RANDOM
            ),
            LmsLibraryQuery.GENRES to emptyList(),
            LmsLibraryQuery.TRACKS to listOf(
                LmsLibrarySort.TITLE,
                LmsLibrarySort.TRACK_NUMBER,
                LmsLibrarySort.ALBUM_TRACK
            ),
            LmsLibraryQuery.PLAYLISTS to emptyList(),
            LmsLibraryQuery.PLAYLIST_TRACKS to listOf(
                LmsLibrarySort.TITLE,
                LmsLibrarySort.TRACK_NUMBER,
                LmsLibrarySort.ALBUM_TRACK
            ),
            LmsLibraryQuery.FAVORITES to emptyList()
        )

        expectedOptions.forEach { (query, expected) ->
            assertEquals(query.name, expected, query.supportedSortOptions())
        }
    }
}
