package com.ryanmorrisroe.lyriamp.data.persistence

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.ryanmorrisroe.lyriamp.data.lms.LmsLibrarySort
import com.ryanmorrisroe.lyriamp.data.lms.LmsLibrarySortOrder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.displayPreferencesDataStore: DataStore<Preferences> by
    preferencesDataStore(name = "display_preferences")

enum class Appearance { SYSTEM, LIGHT, DARK, AMOLED }

enum class ColorSchemeSource { SYSTEM, CUSTOM }

val DEFAULT_CUSTOM_SEED_COLOR = 0xFF5869A8.toInt()

enum class LibraryLayout { COVER_WALL, COMPACT, COMFORTABLE }

enum class LibraryViewType(val allowsCoverWall: Boolean) {
    ARTISTS(true),
    ALBUMS(true),
    GENRES(false),
    SONGS(false),
    PLAYLISTS(false),
    SEARCH(false)
}

data class LibrarySortPreference(
    val sort: LmsLibrarySort,
    val order: LmsLibrarySortOrder = LmsLibrarySortOrder.ASCENDING
)

data class DisplayPreferences(
    val appearance: Appearance = Appearance.SYSTEM,
    val colorSchemeSource: ColorSchemeSource = ColorSchemeSource.SYSTEM,
    val customSeedColor: Int = DEFAULT_CUSTOM_SEED_COLOR,
    val layouts: Map<LibraryViewType, LibraryLayout> = emptyMap(),
    val sorts: Map<LibraryViewType, LibrarySortPreference> = emptyMap()
) {
    fun layoutFor(type: LibraryViewType): LibraryLayout =
        layouts[type] ?: LibraryLayout.COMFORTABLE

    fun sortFor(type: LibraryViewType): LibrarySortPreference? =
        sorts[type] ?: when (type) {
            LibraryViewType.ARTISTS -> LibrarySortPreference(LmsLibrarySort.ARTIST)
            LibraryViewType.ALBUMS -> LibrarySortPreference(LmsLibrarySort.ALBUM)
            LibraryViewType.SONGS -> LibrarySortPreference(LmsLibrarySort.TITLE)
            LibraryViewType.GENRES,
            LibraryViewType.PLAYLISTS,
            LibraryViewType.SEARCH -> null
        }
}

interface DisplayPreferencesRepository {
    fun observe(): Flow<DisplayPreferences>
    suspend fun setAppearance(appearance: Appearance)
    suspend fun setColorSchemeSource(source: ColorSchemeSource)
    suspend fun setCustomSeedColor(color: Int)
    suspend fun setLayout(type: LibraryViewType, layout: LibraryLayout)
    suspend fun setSort(type: LibraryViewType, preference: LibrarySortPreference)
}

class DataStoreDisplayPreferencesRepository(
    private val dataStore: DataStore<Preferences>
) : DisplayPreferencesRepository {
    override fun observe(): Flow<DisplayPreferences> = dataStore.data.map { preferences ->
        DisplayPreferences(
            appearance = preferences[APPEARANCE]?.let(Appearance::valueOf) ?: Appearance.SYSTEM,
            colorSchemeSource = preferences[COLOR_SCHEME_SOURCE]
                ?.let(ColorSchemeSource::valueOf)
                ?: ColorSchemeSource.SYSTEM,
            customSeedColor = preferences[CUSTOM_SEED_COLOR] ?: DEFAULT_CUSTOM_SEED_COLOR,
            layouts = LibraryViewType.entries.mapNotNull { type ->
                preferences[layoutKey(type)]?.let { value ->
                    val layout = LibraryLayout.valueOf(value)
                    require(layout != LibraryLayout.COVER_WALL || type.allowsCoverWall)
                    type to layout
                }
            }.toMap(),
            sorts = LibraryViewType.entries.mapNotNull { type ->
                preferences[sortKey(type)]?.let { value ->
                    val sort = LmsLibrarySort.valueOf(value)
                    val order = preferences[sortOrderKey(type)]
                        ?.let(LmsLibrarySortOrder::valueOf)
                        ?: LmsLibrarySortOrder.ASCENDING
                    type to LibrarySortPreference(sort, order)
                }
            }.toMap()
        )
    }

    override suspend fun setAppearance(appearance: Appearance) {
        dataStore.edit { it[APPEARANCE] = appearance.name }
    }

    override suspend fun setColorSchemeSource(source: ColorSchemeSource) {
        dataStore.edit { it[COLOR_SCHEME_SOURCE] = source.name }
    }

    override suspend fun setCustomSeedColor(color: Int) {
        val opaqueColor = 0xFF000000.toInt() or (color and 0x00FFFFFF)
        dataStore.edit { it[CUSTOM_SEED_COLOR] = opaqueColor }
    }

    override suspend fun setLayout(type: LibraryViewType, layout: LibraryLayout) {
        require(layout != LibraryLayout.COVER_WALL || type.allowsCoverWall)
        dataStore.edit { it[layoutKey(type)] = layout.name }
    }

    override suspend fun setSort(type: LibraryViewType, preference: LibrarySortPreference) {
        require(type != LibraryViewType.GENRES)
        require(type != LibraryViewType.SEARCH)
        require(type != LibraryViewType.PLAYLISTS)
        require(preference.sort in preference.sort.supportedFor(type))
        dataStore.edit {
            it[sortKey(type)] = preference.sort.name
            it[sortOrderKey(type)] = preference.order.name
        }
    }

    private companion object {
        val APPEARANCE = stringPreferencesKey("appearance")
        val COLOR_SCHEME_SOURCE = stringPreferencesKey("color_scheme_source")
        val CUSTOM_SEED_COLOR = intPreferencesKey("custom_seed_color")
        fun layoutKey(type: LibraryViewType) = stringPreferencesKey("layout_${type.name.lowercase()}")
        fun sortKey(type: LibraryViewType) = stringPreferencesKey("sort_${type.name.lowercase()}")
        fun sortOrderKey(type: LibraryViewType) = stringPreferencesKey("sort_order_${type.name.lowercase()}")
    }
}

private fun LmsLibrarySort.supportedFor(type: LibraryViewType): List<LmsLibrarySort> = when (type) {
    LibraryViewType.ARTISTS -> listOf(
        LmsLibrarySort.ARTIST,
        LmsLibrarySort.NEW,
        LmsLibrarySort.PLAY_COUNT,
        LmsLibrarySort.POPULAR,
        LmsLibrarySort.RECENTLY_PLAYED
    )
    LibraryViewType.ALBUMS -> listOf(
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
    )
    LibraryViewType.SONGS -> listOf(
        LmsLibrarySort.TITLE,
        LmsLibrarySort.TRACK_NUMBER,
        LmsLibrarySort.ALBUM_TRACK
    )
    LibraryViewType.GENRES,
    LibraryViewType.PLAYLISTS,
    LibraryViewType.SEARCH -> emptyList()
}
