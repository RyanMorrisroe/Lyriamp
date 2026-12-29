package com.ryanmorrisroe.lyriamp.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.PagingState
import androidx.paging.cachedIn
import com.ryanmorrisroe.lyriamp.data.lms.LmsActivePlayer
import com.ryanmorrisroe.lyriamp.data.lms.LmsActivePlayerStore
import com.ryanmorrisroe.lyriamp.data.lms.LmsLibraryFilter
import com.ryanmorrisroe.lyriamp.data.lms.LmsLibraryGateway
import com.ryanmorrisroe.lyriamp.data.lms.LmsLibraryItem
import com.ryanmorrisroe.lyriamp.data.lms.LmsLibraryItemType
import com.ryanmorrisroe.lyriamp.data.lms.LmsLibraryPage
import com.ryanmorrisroe.lyriamp.data.lms.LmsLibraryQuery
import com.ryanmorrisroe.lyriamp.data.lms.LmsLibrarySearchResults
import com.ryanmorrisroe.lyriamp.data.lms.LmsLibrarySort
import com.ryanmorrisroe.lyriamp.data.lms.LmsLibrarySortOrder
import com.ryanmorrisroe.lyriamp.data.lms.LmsServerConnection
import com.ryanmorrisroe.lyriamp.data.lms.isLmsArtworkId
import com.ryanmorrisroe.lyriamp.data.lms.sortedForAlbumTracks
import com.ryanmorrisroe.lyriamp.data.persistence.DisplayPreferencesRepository
import com.ryanmorrisroe.lyriamp.data.persistence.HomeSectionType
import com.ryanmorrisroe.lyriamp.data.persistence.LastSessionScrollAnchor
import com.ryanmorrisroe.lyriamp.data.persistence.LastSessionTabSnapshot
import com.ryanmorrisroe.lyriamp.data.persistence.LastSessionLocation
import com.ryanmorrisroe.lyriamp.data.persistence.LibrarySortPreference
import com.ryanmorrisroe.lyriamp.data.persistence.LibraryViewType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LibraryLocation(
    val title: String,
    val query: LmsLibraryQuery? = null,
    val filter: LmsLibraryFilter = LmsLibraryFilter()
)

data class LibraryCategory(
    val title: String,
    val query: LmsLibraryQuery
)

private fun sortPreferenceFor(
    location: LibraryLocation,
    searchText: String,
    preferences: Map<LibraryViewType, LibrarySortPreference>
): LibrarySortPreference? {
    if (searchText.isNotBlank()) return null
    val type = when (location.query) {
        LmsLibraryQuery.ARTISTS -> LibraryViewType.ARTISTS
        LmsLibraryQuery.ALBUMS -> LibraryViewType.ALBUMS
        LmsLibraryQuery.GENRES -> LibraryViewType.GENRES
        LmsLibraryQuery.TRACKS,
        LmsLibraryQuery.PLAYLIST_TRACKS -> LibraryViewType.SONGS
        LmsLibraryQuery.PLAYLISTS,
        LmsLibraryQuery.FAVORITES,
        null -> null
    } ?: return null
    return preferences[type] ?: when (type) {
        LibraryViewType.ARTISTS -> LibrarySortPreference(LmsLibrarySort.ARTIST)
        LibraryViewType.ALBUMS -> LibrarySortPreference(LmsLibrarySort.ALBUM)
        LibraryViewType.SONGS -> LibrarySortPreference(LmsLibrarySort.TITLE)
        LibraryViewType.GENRES,
        LibraryViewType.PLAYLISTS,
        LibraryViewType.SEARCH -> null
    }
}

private data class ArtistArtworkCacheKey(
    val serverUrl: String,
    val username: String?,
    val artistId: String
)

enum class LibraryTab(
    val title: String,
    val query: LmsLibraryQuery?,
    val searchItemType: LmsLibraryItemType?
) {
    HOME("Home", null, null),
    ARTISTS("Artists", LmsLibraryQuery.ARTISTS, LmsLibraryItemType.ARTIST),
    ALBUMS("Albums", LmsLibraryQuery.ALBUMS, LmsLibraryItemType.ALBUM),
    GENRES("Genres", LmsLibraryQuery.GENRES, LmsLibraryItemType.GENRE),
    SONGS("Songs", LmsLibraryQuery.TRACKS, LmsLibraryItemType.TRACK),
    PLAYLISTS("Playlists", LmsLibraryQuery.PLAYLISTS, null)
}

internal data class HomeSectionSeeAllTarget(
    val tab: LibraryTab,
    val viewType: LibraryViewType,
    val sortPreference: LibrarySortPreference
)

internal fun homeSectionSeeAllTarget(type: HomeSectionType): HomeSectionSeeAllTarget {
    val (tab, viewType, sort) = when (type) {
        HomeSectionType.RECENTLY_ADDED_ALBUMS ->
            Triple(LibraryTab.ALBUMS, LibraryViewType.ALBUMS, LmsLibrarySort.NEW)
        HomeSectionType.MOST_PLAYED_ALBUMS ->
            Triple(LibraryTab.ALBUMS, LibraryViewType.ALBUMS, LmsLibrarySort.PLAY_COUNT)
        HomeSectionType.RECENTLY_PLAYED_ALBUMS ->
            Triple(LibraryTab.ALBUMS, LibraryViewType.ALBUMS, LmsLibrarySort.RECENTLY_PLAYED)
        HomeSectionType.RECENTLY_ADDED_ARTISTS ->
            Triple(LibraryTab.ARTISTS, LibraryViewType.ARTISTS, LmsLibrarySort.NEW)
        HomeSectionType.MOST_PLAYED_ARTISTS ->
            Triple(LibraryTab.ARTISTS, LibraryViewType.ARTISTS, LmsLibrarySort.PLAY_COUNT)
        HomeSectionType.RECENTLY_PLAYED_ARTISTS ->
            Triple(LibraryTab.ARTISTS, LibraryViewType.ARTISTS, LmsLibrarySort.RECENTLY_PLAYED)
    }
    return HomeSectionSeeAllTarget(
        tab = tab,
        viewType = viewType,
        sortPreference = LibrarySortPreference(sort, LmsLibrarySortOrder.DESCENDING)
    )
}

data class LibraryTabState(
    val locations: List<LibraryLocation>,
    val anchor: LastSessionScrollAnchor? = null
)

data class LibraryUiState(
    val locationStack: List<LibraryLocation> = listOf(LibraryLocation("Library")),
    val searchText: String = "",
    val activePlayer: LmsActivePlayer? = null,
    val isPlayingItem: Boolean = false,
    val message: String? = null,
    val playbackRevision: Int = 0,
    val scrollAnchor: LastSessionScrollAnchor? = null,
    val selectedTab: LibraryTab = LibraryTab.HOME,
    val lastVisitedTab: LibraryTab? = null,
    val tabs: Map<LibraryTab, LibraryTabState> = emptyMap(),
    val searchItemType: LmsLibraryItemType? = null
) {
    val location: LibraryLocation
        get() = locationStack.last()

    val isAtRoot: Boolean
        get() = locationStack.size == 1
}

val libraryCategories = listOf(
    LibraryCategory("Artists", LmsLibraryQuery.ARTISTS),
    LibraryCategory("Albums", LmsLibraryQuery.ALBUMS),
    LibraryCategory("Genres", LmsLibraryQuery.GENRES),
    LibraryCategory("Songs", LmsLibraryQuery.TRACKS),
    LibraryCategory("Playlists", LmsLibraryQuery.PLAYLISTS)
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class LibraryViewModel(
    private val libraryGateway: LmsLibraryGateway,
    private val activePlayerStore: LmsActivePlayerStore,
    private val displayPreferencesRepository: DisplayPreferencesRepository? = null
) : ViewModel() {
    private val mutableLocationStack = MutableStateFlow(listOf(LibraryLocation("Library")))
    private val mutableSearchText = MutableStateFlow("")
    private val mutableIsPlayingItem = MutableStateFlow(false)
    private val mutableMessage = MutableStateFlow<String?>(null)
    private val mutablePlaybackRevision = MutableStateFlow(0)
    private val mutableRestoredScrollAnchor = MutableStateFlow<LastSessionScrollAnchor?>(null)
    private val mutableSelectedTab = MutableStateFlow(LibraryTab.HOME)
    private val mutableLastVisitedTab = MutableStateFlow<LibraryTab?>(null)
    private val mutableTabs = MutableStateFlow<Map<LibraryTab, LibraryTabState>>(emptyMap())
    private val mutableSearchItemType = MutableStateFlow<LmsLibraryItemType?>(null)
    private val mutableSortPreferences =
        MutableStateFlow<Map<LibraryViewType, LibrarySortPreference>>(emptyMap())
    private val artistArtworkCache = LinkedHashMap<ArtistArtworkCacheKey, String>(
        MAX_CACHED_ARTIST_ARTWORK,
        0.75f,
        true
    )
    init {
        displayPreferencesRepository?.let { repository ->
            viewModelScope.launch {
                try {
                    repository.observe().collect { preferences ->
                        mutableSortPreferences.value = preferences.sorts
                    }
                } catch (exception: CancellationException) {
                    throw exception
                } catch (_: Exception) {
                    mutableSortPreferences.value = emptyMap()
                }
            }
        }
    }
    private val tabState = combine(mutableSelectedTab, mutableLastVisitedTab, mutableTabs) { selected, last, tabs ->
        Triple(selected, last, tabs)
    }
    private val debouncedSearch = mutableSearchText
        .map(String::trim)
        .debounce(SEARCH_DEBOUNCE_MILLIS)
        .distinctUntilChanged()
    private val searchState = combine(debouncedSearch, mutableSearchItemType) { term, itemType ->
        LibrarySearchState(term, itemType.takeIf { term.isNotEmpty() })
    }
    private val locationState = combine(
        mutableLocationStack,
        mutableSearchText,
        activePlayerStore.activePlayer
    ) { locationStack, searchText, activePlayer ->
        Triple(locationStack, searchText, activePlayer)
    }
    private val playbackState = combine(
        mutableIsPlayingItem,
        mutableMessage,
        mutablePlaybackRevision
    ) { isPlayingItem, message, playbackRevision ->
        Triple(isPlayingItem, message, playbackRevision)
    }

    val uiState = combine(
        locationState,
        playbackState,
        mutableRestoredScrollAnchor,
        tabState,
        mutableSearchItemType
    ) { location, playback, anchor, tabs, searchItemType ->
        LibraryUiState(
            locationStack = location.first,
            searchText = location.second,
            activePlayer = location.third,
            isPlayingItem = playback.first,
            message = playback.second,
            playbackRevision = playback.third,
            scrollAnchor = anchor,
            selectedTab = tabs.first,
            lastVisitedTab = tabs.second,
            tabs = tabs.third,
            searchItemType = searchItemType
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        LibraryUiState(activePlayer = activePlayerStore.activePlayer.value)
    )

    val items: Flow<PagingData<LmsLibraryItem>> = combine(
        mutableLocationStack,
        searchState,
        activePlayerStore.activePlayer,
        mutableRestoredScrollAnchor,
        mutableSortPreferences
    ) { locationStack, search, activePlayer, anchor, sortPreferences ->
        val locationKey = libraryLocationKey(locationStack)
        val matchingAnchor = anchor?.takeIf {
            it.locationKey == locationKey && it.searchText == search.term
        }
        LibraryLoadRequest(
            locationStack.last(),
            search.term,
            activePlayer,
            matchingAnchor?.index,
            sortPreferenceFor(locationStack.last(), search.term, sortPreferences),
            search.itemType
        )
    }.flatMapLatest { request ->
        val player = request.activePlayer
        when {
            player == null -> flowOf(PagingData.empty())
            request.searchTerm.isNotEmpty() -> Pager(pagingConfig, initialKey = request.initialKey) {
                LmsLibrarySearchPagingSource(
                    libraryGateway,
                    player,
                    request.searchTerm,
                    request.searchItemType
                )
            }.flow
            request.location.query != null -> {
                val query = request.location.query
                if (query == LmsLibraryQuery.TRACKS && request.location.filter.albumId != null) {
                    Pager(pagingConfig, initialKey = request.initialKey) {
                        LmsAlbumTracksPagingSource(
                            libraryGateway,
                            player,
                            request.location.filter
                        )
                    }.flow
                } else {
                    Pager(pagingConfig, initialKey = request.initialKey) {
                        LmsLibraryPagingSource(
                            libraryGateway,
                            player,
                            query,
                            request.location.filter,
                            request.sortPreference
                        )
                    }.flow
                }
            }
            else -> flowOf(PagingData.empty())
        }
    }.cachedIn(viewModelScope)

    fun setSearchText(value: String) {
        if (value.isBlank() && mutableSearchText.value.isNotBlank()) {
            mutableRestoredScrollAnchor.value = mutableTabs.value[mutableSelectedTab.value]?.anchor
                ?.takeIf { it.searchText.isBlank() && it.locationKey == libraryLocationKey(mutableLocationStack.value) }
            mutableSearchItemType.value = null
        } else if (value.isNotBlank() && mutableSearchText.value.isBlank()) {
            mutableRestoredScrollAnchor.value = null
            mutableSearchItemType.value = null
        }
        mutableSearchText.value = value
    }

    fun restoreSession(
        locationStack: List<LibraryLocation>,
        searchText: String,
        scrollAnchor: LastSessionScrollAnchor?,
        activeTab: String? = null,
        lastVisitedTab: String? = null,
        tabs: Map<String, LastSessionTabSnapshot> = emptyMap()
    ) {
        mutableLocationStack.value = if (locationStack.firstOrNull()?.title == "Library") {
            locationStack
        } else {
            listOf(LibraryLocation("Library")) + locationStack
        }
        mutableSearchText.value = searchText
        mutableSearchItemType.value = null
        mutableRestoredScrollAnchor.value = scrollAnchor
        val restoredTabs = tabs.mapNotNull { (name, snapshot) ->
            val tab = LibraryTab.entries.find {
                it.name == name &&
                    it != LibraryTab.HOME &&
                    it != LibraryTab.PLAYLISTS
            }
                ?: return@mapNotNull null
            val locations = snapshot.locationStack.map { LibraryLocation(it.title, it.query, it.filter) }
            if (locations.getOrNull(1)?.query != tab.query) return@mapNotNull null
            tab to LibraryTabState(locations, snapshot.scrollAnchor)
        }.toMap()
        val restoredSelection = LibraryTab.entries.find { it.name == activeTab }
            ?: LibraryTab.entries.find {
                it.query != null && it.query == mutableLocationStack.value.getOrNull(1)?.query
            }
            ?: LibraryTab.HOME
        val hasPlaylistLocation = mutableLocationStack.value.any {
            it.query == LmsLibraryQuery.PLAYLISTS ||
                it.query == LmsLibraryQuery.PLAYLIST_TRACKS
        }
        val selected = if (
            restoredSelection == LibraryTab.PLAYLISTS || hasPlaylistLocation
        ) {
            mutableLocationStack.value = listOf(LibraryLocation("Library"))
            mutableRestoredScrollAnchor.value = null
            LibraryTab.HOME
        } else {
            restoredSelection
        }
        mutableSelectedTab.value = selected
        mutableLastVisitedTab.value = LibraryTab.entries.find {
            it.name == lastVisitedTab &&
                it != LibraryTab.HOME &&
                it != LibraryTab.PLAYLISTS
        }
            ?: selected.takeUnless { it == LibraryTab.HOME }
        mutableTabs.value = if (selected == LibraryTab.HOME || searchText.isNotBlank() && selected in restoredTabs) restoredTabs else {
            restoredTabs + (selected to LibraryTabState(mutableLocationStack.value, scrollAnchor))
        }
    }

    fun resetToRoot() {
        mutableLocationStack.value = listOf(LibraryLocation("Library"))
        mutableSearchText.value = ""
        mutableSearchItemType.value = null
        mutableRestoredScrollAnchor.value = null
        mutableSelectedTab.value = LibraryTab.HOME
        mutableLastVisitedTab.value = null
        mutableTabs.value = emptyMap()
    }

    fun openCategory(category: LibraryCategory) {
        val tab = LibraryTab.entries.first { it.query == category.query }
        selectTab(tab)
    }

    fun openTabRoot(tab: LibraryTab) {
        require(tab.query != null) { "A library category tab is required." }
        rememberCurrentTab()
        val locations = listOf(
            LibraryLocation("Library"),
            LibraryLocation(tab.title, tab.query)
        )
        mutableSearchText.value = ""
        mutableSelectedTab.value = tab
        mutableLocationStack.value = locations
        mutableRestoredScrollAnchor.value = null
        mutableTabs.update { it + (tab to LibraryTabState(locations)) }
        mutableLastVisitedTab.value = tab
    }

    fun openPinnedLocation(locations: List<LibraryLocation>, tab: LibraryTab) {
        rememberCurrentTab()
        mutableSearchText.value = ""
        mutableSearchItemType.value = null
        mutableRestoredScrollAnchor.value = null
        mutableSelectedTab.value = tab
        mutableLocationStack.value = locations
        mutableLastVisitedTab.value = tab.takeUnless { it == LibraryTab.HOME }
        if (tab != LibraryTab.HOME) {
            mutableTabs.update {
                it + (tab to LibraryTabState(locations))
            }
        }
    }

    fun selectTab(tab: LibraryTab) {
        if (mutableSearchText.value.isNotBlank()) {
            mutableSearchItemType.value = tab.searchItemType
            mutableRestoredScrollAnchor.value = null
            return
        }
        if (tab == mutableSelectedTab.value) return
        rememberCurrentTab()
        mutableSearchText.value = ""
        mutableSearchItemType.value = null
        mutableSelectedTab.value = tab
        if (tab == LibraryTab.HOME) {
            mutableLocationStack.value = listOf(LibraryLocation("Library"))
            mutableRestoredScrollAnchor.value = null
        } else {
            val saved = mutableTabs.value[tab] ?: LibraryTabState(
                listOf(LibraryLocation("Library"), LibraryLocation(tab.title, tab.query))
            )
            mutableLocationStack.value = saved.locations
            mutableRestoredScrollAnchor.value = saved.anchor?.takeIf { it.searchText.isBlank() }
            mutableLastVisitedTab.value = tab
        }
    }

    fun updateScrollAnchor(anchor: LastSessionScrollAnchor) {
        val tab = mutableSelectedTab.value
        if (tab != LibraryTab.HOME && anchor.searchText.isBlank() &&
            anchor.locationKey == libraryLocationKey(mutableLocationStack.value)
        ) {
            mutableTabs.update { it + (tab to LibraryTabState(mutableLocationStack.value, anchor)) }
        }
    }

    fun isCurrentLocation(locations: List<LibraryLocation>, searchText: String): Boolean =
        mutableLocationStack.value == locations && mutableSearchText.value == searchText

    fun currentTab(): LibraryTab = mutableSelectedTab.value

    fun lastVisitedTab(): LibraryTab? = mutableLastVisitedTab.value

    private fun rememberCurrentTab() {
        val tab = mutableSelectedTab.value
        if (tab != LibraryTab.HOME) {
            val previous = mutableTabs.value[tab]
            mutableTabs.update {
                it + (tab to LibraryTabState(
                    mutableLocationStack.value,
                    previous?.anchor?.takeIf { anchor ->
                        anchor.locationKey == libraryLocationKey(mutableLocationStack.value)
                    }
                ))
            }
        }
    }

    fun savedTabs(): Map<String, LastSessionTabSnapshot> =
        mutableTabs.value.mapKeys { it.key.name }.mapValues { (_, state) ->
            LastSessionTabSnapshot(
                state.locations.map { LastSessionLocation(it.title, it.query, it.filter) },
                state.anchor
            )
        }

    fun openItem(item: LmsLibraryItem) {
        val nextLocation = when (item.type) {
            LmsLibraryItemType.ARTIST -> LibraryLocation(
                item.title,
                LmsLibraryQuery.ALBUMS,
                LmsLibraryFilter(artistId = item.id)
            )
            LmsLibraryItemType.ALBUM -> LibraryLocation(
                item.title,
                LmsLibraryQuery.TRACKS,
                LmsLibraryFilter(albumId = item.id)
            )
            LmsLibraryItemType.GENRE -> LibraryLocation(
                item.title,
                LmsLibraryQuery.ARTISTS,
                LmsLibraryFilter(genreId = item.id)
            )
            LmsLibraryItemType.PLAYLIST -> if (item.isContainer) {
                if (mutableLocationStack.value.last().query == LmsLibraryQuery.FAVORITES) {
                    LibraryLocation(
                        item.title,
                        LmsLibraryQuery.FAVORITES,
                        LmsLibraryFilter(favoriteId = item.id)
                    )
                } else {
                    LibraryLocation(
                        item.title,
                        LmsLibraryQuery.PLAYLISTS,
                        LmsLibraryFilter(folderId = item.id)
                    )
                }
            } else {
                LibraryLocation(
                    item.title,
                    LmsLibraryQuery.PLAYLIST_TRACKS,
                    LmsLibraryFilter(playlistId = item.id)
                )
            }
            LmsLibraryItemType.TRACK -> null
        }
        if (nextLocation != null) {
            mutableSearchText.value = ""
            mutableSearchItemType.value = null
            mutableLocationStack.update { it + nextLocation }
            mutableRestoredScrollAnchor.value = null
            rememberCurrentTab()
        }
    }

    fun openMetadataItem(type: LmsLibraryItemType, title: String) {
        val query = when (type) {
            LmsLibraryItemType.ARTIST -> LmsLibraryQuery.ARTISTS
            LmsLibraryItemType.ALBUM -> LmsLibraryQuery.ALBUMS
            else -> throw IllegalArgumentException("Only artist and album metadata can be browsed.")
        }
        val normalizedTitle = title.trim()
        rememberCurrentTab()
        mutableLocationStack.value = listOf(LibraryLocation("Library"))
        mutableSearchText.value = ""
        mutableSearchItemType.value = null
        mutableRestoredScrollAnchor.value = null
        mutableSelectedTab.value = LibraryTab.HOME
        mutableMessage.value = null
        if (normalizedTitle.isBlank()) return
        val player = activePlayerStore.activePlayer.value
        if (player == null) {
            setSearchText(normalizedTitle)
            return
        }
        viewModelScope.launch {
            try {
                val page = libraryGateway.getPage(
                    connection = player.connection,
                    query = query,
                    offset = 0,
                    limit = METADATA_MATCH_LIMIT,
                    search = normalizedTitle
                )
                val exactMatches = page.items.filter {
                    it.type == type && it.title.trim().equals(normalizedTitle, ignoreCase = true)
                }
                if (page.totalCount <= page.items.size && exactMatches.size == 1) {
                    val tab = if (type == LmsLibraryItemType.ARTIST) {
                        LibraryTab.ARTISTS
                    } else {
                        LibraryTab.ALBUMS
                    }
                    val tabLocations = listOf(
                        LibraryLocation("Library"),
                        LibraryLocation(tab.title, tab.query)
                    )
                    mutableTabs.update {
                        it + (tab to LibraryTabState(tabLocations))
                    }
                    mutableLocationStack.value = tabLocations
                    mutableSelectedTab.value = tab
                    mutableLastVisitedTab.value = tab
                    openItem(exactMatches.single())
                } else {
                    setSearchText(normalizedTitle)
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (_: Exception) {
                setSearchText(normalizedTitle)
                mutableMessage.value = "Could not verify the library match. Showing search results."
            }
        }
    }

    fun navigateToBreadcrumb(index: Int) {
        if (index == 0) {
            selectTab(LibraryTab.HOME)
            return
        }
        mutableLocationStack.update { stack ->
            if (index in stack.indices) stack.take(index + 1) else stack
        }
        mutableRestoredScrollAnchor.value = null
        rememberCurrentTab()
    }

    fun navigateBack() {
        if (mutableLocationStack.value.size <= 2 && mutableSelectedTab.value != LibraryTab.HOME) {
            selectTab(LibraryTab.HOME)
            return
        }
        mutableLocationStack.update { stack ->
            if (stack.size > 1) stack.dropLast(1) else stack
        }
        mutableRestoredScrollAnchor.value = null
        rememberCurrentTab()
    }

    fun clearMessage() {
        mutableMessage.value = null
    }

    suspend fun resolveArtistArtwork(
        connection: LmsServerConnection,
        item: LmsLibraryItem
    ): String? {
        val cacheKey = ArtistArtworkCacheKey(
            serverUrl = connection.jsonRpcUrl(),
            username = connection.username,
            artistId = item.id
        )
        synchronized(artistArtworkCache) {
            artistArtworkCache[cacheKey]?.let { return it }
        }

        val itemArtworkUrl = item.artworkUrl?.takeIf(String::isNotBlank)
            ?: item.artworkId?.takeIf(String::isLmsArtworkId)?.let { "/music/$it/cover.jpg" }
        val artworkUrl = itemArtworkUrl
            ?: libraryGateway.getArtistArtworkUrl(connection, item.id)
            ?: return null

        synchronized(artistArtworkCache) {
            artistArtworkCache[cacheKey] = artworkUrl
            if (artistArtworkCache.size > MAX_CACHED_ARTIST_ARTWORK) {
                artistArtworkCache.remove(artistArtworkCache.keys.first())
            }
        }
        return artworkUrl
    }

    suspend fun resolvePinnedArtwork(
        connection: LmsServerConnection,
        item: LmsLibraryItem
    ): String? = when (item.type) {
        LmsLibraryItemType.ARTIST -> resolveArtistArtwork(connection, item)
        LmsLibraryItemType.ALBUM -> {
            val page = libraryGateway.getPage(
                connection = connection,
                query = LmsLibraryQuery.ALBUMS,
                offset = 0,
                limit = 1,
                filter = LmsLibraryFilter(albumId = item.id)
            )
            val album = page.items.firstOrNull { it.id == item.id }
                ?: page.items.firstOrNull()
            album?.artworkUrl
                ?: album?.artworkId?.let { "/music/$it/cover.jpg" }
        }
        LmsLibraryItemType.GENRE,
        LmsLibraryItemType.PLAYLIST,
        LmsLibraryItemType.TRACK -> null
    }

    fun playNow(item: LmsLibraryItem, onCompleted: (() -> Unit)? = null) {
        val player = activePlayerStore.activePlayer.value
        if (player == null) {
            mutableMessage.value = "Select a connected player to play music."
            return
        }
        if (item.isContainer) return
        mutableIsPlayingItem.value = true
        mutableMessage.value = null
        viewModelScope.launch {
            try {
                libraryGateway.playNow(player.connection, player.playerId, item)
                mutablePlaybackRevision.update { it + 1 }
                mutableMessage.value = "Playing ${item.title}."
                activePlayerStore.requestPlaybackRefresh()
                onCompleted?.invoke()
            } catch (exception: CancellationException) {
                throw exception
            } catch (_: Exception) {
                mutableMessage.value = "Could not play ${item.title}."
            } finally {
                mutableIsPlayingItem.value = false
            }
        }
    }

    class Factory(
        private val libraryGateway: LmsLibraryGateway,
        private val activePlayerStore: LmsActivePlayerStore,
        private val displayPreferencesRepository: DisplayPreferencesRepository? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (!modelClass.isAssignableFrom(LibraryViewModel::class.java)) {
                throw IllegalArgumentException("Unsupported ViewModel: ${modelClass.name}")
            }
            return LibraryViewModel(
                libraryGateway,
                activePlayerStore,
                displayPreferencesRepository
            ) as T
        }
    }

    private data class LibraryLoadRequest(
        val location: LibraryLocation,
        val searchTerm: String,
        val activePlayer: LmsActivePlayer?,
        val initialKey: Int?,
        val sortPreference: LibrarySortPreference?,
        val searchItemType: LmsLibraryItemType?
    )

    private data class LibrarySearchState(
        val term: String,
        val itemType: LmsLibraryItemType?
    )

    private companion object {
        const val PAGE_SIZE = 30
        const val METADATA_MATCH_LIMIT = 100
        const val MAX_CACHED_ARTIST_ARTWORK = 256
        const val SEARCH_DEBOUNCE_MILLIS = 300L
        val pagingConfig = PagingConfig(
            pageSize = PAGE_SIZE,
            initialLoadSize = PAGE_SIZE,
            prefetchDistance = 8,
            enablePlaceholders = true,
            maxSize = PAGE_SIZE * 4,
            jumpThreshold = PAGE_SIZE * 4
        )
    }
}

internal class LmsAlbumTracksPagingSource(
    private val gateway: LmsLibraryGateway,
    private val activePlayer: LmsActivePlayer,
    private val filter: LmsLibraryFilter
) : PagingSource<Int, LmsLibraryItem>() {
    private var sortedAlbumTracks: List<LmsLibraryItem>? = null

    override val jumpingSupported: Boolean = true

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, LmsLibraryItem> = try {
        val limit = params.loadSize.coerceIn(1, MAX_PAGE_SIZE)
        val tracks = sortedAlbumTracks ?: fetchAndSortAlbumTracks()
        sortedAlbumTracks = tracks
        val offset = (params.key ?: 0).coerceIn(0, tracks.size)
        val end = (offset + limit).coerceAtMost(tracks.size)
        val pageItems = if (offset < end) tracks.subList(offset, end) else emptyList()

        return LoadResult.Page(
            data = pageItems,
            prevKey = if (offset == 0) null else (offset - limit).coerceAtLeast(0),
            nextKey = if (end >= tracks.size) null else end,
            itemsBefore = offset,
            itemsAfter = (tracks.size - end).coerceAtLeast(0)
        )
    } catch (exception: CancellationException) {
        throw exception
    } catch (exception: Exception) {
        LoadResult.Error(exception)
    }

    private suspend fun fetchAndSortAlbumTracks(): List<LmsLibraryItem> {
        val tracks = mutableListOf<LmsLibraryItem>()
        var offset = 0
        var totalCount: Int? = null

        while (totalCount == null || offset < totalCount) {
            val page = gateway.getPage(
                activePlayer.connection,
                LmsLibraryQuery.TRACKS,
                offset,
                MAX_PAGE_SIZE,
                filter
            )
            totalCount = page.totalCount
            if (page.items.isEmpty()) break
            tracks.addAll(page.items)
            offset += page.items.size
        }

        return tracks.sortedForAlbumTracks()
    }

    override fun getRefreshKey(state: PagingState<Int, LmsLibraryItem>): Int? =
        state.anchorPosition

    private companion object {
        const val MAX_PAGE_SIZE = 100
    }
}

internal class LmsLibraryPagingSource(
    private val gateway: LmsLibraryGateway,
    private val activePlayer: LmsActivePlayer,
    private val query: LmsLibraryQuery,
    private val filter: LmsLibraryFilter,
    private val sortPreference: LibrarySortPreference? = null
) : PagingSource<Int, LmsLibraryItem>() {
    private var cachedTotalCount: Int? = null
    override val jumpingSupported: Boolean = true

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, LmsLibraryItem> = try {
        var offset = params.key ?: 0
        val limit = params.loadSize.coerceIn(1, MAX_PAGE_SIZE)
        val sort = sortPreference?.sort
        val reverseServerResults = if (
            sort != null &&
            sortPreference.order == LmsLibrarySortOrder.DESCENDING
        ) {
            !sort.naturallyDescending
        } else if (
            sort != null &&
            sortPreference.order == LmsLibrarySortOrder.ASCENDING
        ) {
            sort.naturallyDescending
        } else {
            false
        }
        if (reverseServerResults) {
            val totalCount = cachedTotalCount ?: gateway.getPage(
                activePlayer.connection,
                query,
                0,
                1,
                filter,
                sort = sort
            ).totalCount
            cachedTotalCount = totalCount
            offset = offset.coerceIn(0, totalCount)
            val displayLimit = limit.coerceAtMost(totalCount - offset)
            val serverOffset = (totalCount - offset - displayLimit).coerceAtLeast(0)
            val serverLimit = displayLimit.coerceAtLeast(0)
            val page = if (serverLimit == 0) {
                LmsLibraryPage(emptyList(), serverOffset, totalCount)
            } else {
                gateway.getPage(
                    activePlayer.connection,
                    query,
                    serverOffset,
                    serverLimit,
                    filter,
                    sort = sort
                )
            }
            val items = page.items.asReversed()
            return LoadResult.Page(
                data = items,
                prevKey = if (offset == 0) null else (offset - limit).coerceAtLeast(0),
                nextKey = if (items.isEmpty() || offset + items.size >= totalCount) {
                    null
                } else {
                    offset + items.size
                },
                itemsBefore = offset,
                itemsAfter = (totalCount - offset - items.size).coerceAtLeast(0)
            )
        }
        var page = gateway.getPage(
            activePlayer.connection,
            query,
            offset,
            limit,
            filter,
            sort = sort
        )
        if (offset > 0 && offset >= page.totalCount) {
            offset = (page.totalCount - 1).coerceAtLeast(0)
            if (page.totalCount > 0) {
                page = gateway.getPage(
                    activePlayer.connection,
                    query,
                    offset,
                    limit,
                    filter,
                    sort = sort
                )
            }
        }
        LoadResult.Page(
            data = page.items,
            prevKey = if (offset == 0) null else (offset - limit).coerceAtLeast(0),
            nextKey = if (page.items.isEmpty() || offset + page.items.size >= page.totalCount) {
                null
            } else {
                offset + page.items.size
            },
            itemsBefore = offset,
            itemsAfter = (page.totalCount - offset - page.items.size).coerceAtLeast(0)
        )
    } catch (exception: CancellationException) {
        throw exception
    } catch (exception: Exception) {
        LoadResult.Error(exception)
    }

    // Placeholders make the anchor position the absolute LMS result offset.
    override fun getRefreshKey(state: PagingState<Int, LmsLibraryItem>): Int? = state.anchorPosition

    private companion object {
        const val MAX_PAGE_SIZE = 100
    }
}

internal class LmsLibrarySearchPagingSource(
    private val gateway: LmsLibraryGateway,
    private val activePlayer: LmsActivePlayer,
    private val term: String,
    private val itemType: LmsLibraryItemType? = null
) : PagingSource<Int, LmsLibraryItem>() {
    override val jumpingSupported: Boolean = true

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, LmsLibraryItem> = try {
        val limit = params.loadSize.coerceIn(1, MAX_PAGE_SIZE)
        val firstPages = gateway.search(
            activePlayer.connection,
            term,
            0,
            limit
        )
        if (itemType != null) {
            loadItemTypePage(firstPages, itemType, params.key ?: 0, limit)
        } else {
            loadCombinedPage(firstPages, params.key ?: 0, limit)
        }
    } catch (exception: CancellationException) {
        throw exception
    } catch (exception: Exception) {
        LoadResult.Error(exception)
    }

    private suspend fun loadItemTypePage(
        firstPages: LmsLibrarySearchResults,
        itemType: LmsLibraryItemType,
        requestedOffset: Int,
        limit: Int
    ): LoadResult.Page<Int, LmsLibraryItem> {
        val firstPage = firstPages.pageFor(itemType)
        val totalCount = firstPage.totalCount
        val offset = requestedOffset.coerceIn(0, totalCount)
        val requestedEnd = (offset.toLong() + limit).coerceAtMost(totalCount.toLong()).toInt()
        val requestedCount = requestedEnd - offset
        val categoryPage = if (
            requestedCount == 0 ||
            offset >= firstPage.offset &&
            requestedEnd <= firstPage.offset + firstPage.items.size
        ) {
            firstPage
        } else {
            gateway.search(
                activePlayer.connection,
                term,
                offset,
                requestedCount
            ).pageFor(itemType)
        }
        val pageStart = offset - categoryPage.offset
        val items = if (requestedCount == 0) {
            emptyList()
        } else {
            categoryPage.items.subList(pageStart, pageStart + requestedCount)
        }
        val nextOffset = offset + items.size
        return LoadResult.Page(
            data = items,
            prevKey = if (offset == 0) null else (offset - limit).coerceAtLeast(0),
            nextKey = if (items.isEmpty() || nextOffset >= totalCount) null else nextOffset,
            itemsBefore = offset,
            itemsAfter = (totalCount - nextOffset).coerceAtLeast(0)
        )
    }

    private suspend fun loadCombinedPage(
        firstPages: LmsLibrarySearchResults,
        requestedOffset: Int,
        limit: Int
    ): LoadResult.Page<Int, LmsLibraryItem> {
        val totalCount = firstPages.artists.totalCount +
            firstPages.albums.totalCount +
            firstPages.genres.totalCount +
            firstPages.tracks.totalCount
        val offset = requestedOffset.coerceIn(0, totalCount)
        val requestedEnd = (offset.toLong() + limit).coerceAtMost(totalCount.toLong()).toInt()
        val categories = listOf(
            firstPages.artists to 0,
            firstPages.albums to firstPages.artists.totalCount,
            firstPages.genres to firstPages.artists.totalCount + firstPages.albums.totalCount,
            firstPages.tracks to firstPages.artists.totalCount +
                firstPages.albums.totalCount +
                firstPages.genres.totalCount
        )
        val items = buildList {
            categories.forEachIndexed { index, (firstPage, categoryStart) ->
                val categoryEnd = categoryStart + firstPage.totalCount
                val rangeStart = maxOf(offset, categoryStart)
                val rangeEnd = minOf(requestedEnd, categoryEnd)
                if (rangeStart < rangeEnd) {
                    val categoryOffset = rangeStart - categoryStart
                    val categoryLimit = rangeEnd - rangeStart
                    val categoryPage = if (
                        categoryOffset >= firstPage.offset &&
                        categoryOffset + categoryLimit <= firstPage.offset + firstPage.items.size
                    ) {
                        firstPage
                    } else {
                        gateway.search(
                            activePlayer.connection,
                            term,
                            categoryOffset,
                            categoryLimit
                        ).pageAt(index)
                    }
                    val pageStart = categoryOffset - categoryPage.offset
                    addAll(categoryPage.items.subList(pageStart, pageStart + categoryLimit))
                }
            }
        }
        val nextOffset = offset + items.size
        return LoadResult.Page(
            data = items,
            prevKey = if (offset == 0) null else (offset - limit).coerceAtLeast(0),
            nextKey = if (items.isEmpty() || nextOffset >= totalCount) null else nextOffset,
            itemsBefore = offset,
            itemsAfter = (totalCount - nextOffset).coerceAtLeast(0)
        )
    }

    // Search pages use absolute offsets within either the combined or selected-type result set.
    override fun getRefreshKey(state: PagingState<Int, LmsLibraryItem>): Int? = state.anchorPosition

    private companion object {
        const val MAX_PAGE_SIZE = 100
    }
}

private fun LmsLibrarySearchResults.pageAt(index: Int): LmsLibraryPage = when (index) {
    0 -> artists
    1 -> albums
    2 -> genres
    else -> tracks
}

private fun LmsLibrarySearchResults.pageFor(type: LmsLibraryItemType): LmsLibraryPage = when (type) {
    LmsLibraryItemType.ARTIST -> artists
    LmsLibraryItemType.ALBUM -> albums
    LmsLibraryItemType.GENRE -> genres
    LmsLibraryItemType.TRACK -> tracks
    LmsLibraryItemType.PLAYLIST -> throw IllegalArgumentException("Playlist search is not supported.")
}

fun libraryLocationKey(locationStack: List<LibraryLocation>): String =
    locationStack.joinToString("/") { location ->
        listOf(
            location.title,
            location.query?.name.orEmpty(),
            location.filter.artistId.orEmpty(),
            location.filter.albumId.orEmpty(),
            location.filter.genreId.orEmpty(),
            location.filter.playlistId.orEmpty(),
            location.filter.folderId.orEmpty()
        ).joinToString("|")
    }