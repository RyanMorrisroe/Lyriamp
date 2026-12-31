package com.ryanmorrisroe.lyriamp.feature.settings

import com.ryanmorrisroe.lyriamp.data.lms.LmsLibrarySort
import com.ryanmorrisroe.lyriamp.data.persistence.Appearance
import com.ryanmorrisroe.lyriamp.data.persistence.ColorSchemeSource
import com.ryanmorrisroe.lyriamp.data.persistence.DisplayPreferences
import com.ryanmorrisroe.lyriamp.data.persistence.DisplayPreferencesRepository
import com.ryanmorrisroe.lyriamp.data.persistence.LibraryLayout
import com.ryanmorrisroe.lyriamp.data.persistence.LibrarySortPreference
import com.ryanmorrisroe.lyriamp.data.persistence.LibraryViewType
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DisplayPreferencesViewModelTest {
    @Test
    fun observesSavedPreferencesAndForwardsAppearanceChanges() {
        runDisplayViewModelTest {
            val repository = FakeDisplayPreferencesRepository(
                DisplayPreferences(appearance = Appearance.LIGHT)
            )
            val viewModel = DisplayPreferencesViewModel(repository)
            advanceUntilIdle()

            assertEquals(Appearance.LIGHT, viewModel.state.value.preferences.appearance)

            viewModel.setAppearance(Appearance.DARK)
            advanceUntilIdle()

            assertEquals(Appearance.DARK, repository.preferences.value.appearance)
            assertEquals(Appearance.DARK, viewModel.state.value.preferences.appearance)
            assertNull(viewModel.state.value.error)
        }
    }

    @Test
    fun failedReadCanBeRetried() {
        runDisplayViewModelTest {
            val savedPreferences = DisplayPreferences(appearance = Appearance.AMOLED)
            val repository = FakeDisplayPreferencesRepository(
                savedPreferences,
                failNextRead = true
            )
            val viewModel = DisplayPreferencesViewModel(repository)
            advanceUntilIdle()

            assertTrue(viewModel.state.value.error.orEmpty().startsWith("Could not read display settings:"))

            viewModel.retry()
            advanceUntilIdle()

            assertEquals(savedPreferences, viewModel.state.value.preferences)
            assertNull(viewModel.state.value.error)
        }
    }

    @Test
    fun failedSaveKeepsObservedPreferencesAndReportsError() {
        runDisplayViewModelTest {
            val initialPreferences = DisplayPreferences()
            val repository = FakeDisplayPreferencesRepository(
                initialPreferences,
                saveFailure = IOException("storage unavailable")
            )
            val viewModel = DisplayPreferencesViewModel(repository)
            advanceUntilIdle()

            viewModel.setAppearance(Appearance.DARK)
            advanceUntilIdle()

            assertEquals(initialPreferences, viewModel.state.value.preferences)
            assertEquals(
                "Could not save display settings: storage unavailable",
                viewModel.state.value.error
            )
        }
    }
}

private class FakeDisplayPreferencesRepository(
    initialPreferences: DisplayPreferences,
    private var failNextRead: Boolean = false,
    private val saveFailure: Exception? = null
) : DisplayPreferencesRepository {
    val preferences = MutableStateFlow(initialPreferences)

    override fun observe(): Flow<DisplayPreferences> = flow {
        if (failNextRead) {
            failNextRead = false
            throw IOException("temporary read failure")
        }
        emitAll(preferences)
    }

    override suspend fun setAppearance(appearance: Appearance) {
        update { it.copy(appearance = appearance) }
    }

    override suspend fun setColorSchemeSource(source: ColorSchemeSource) {
        update { it.copy(colorSchemeSource = source) }
    }

    override suspend fun setCustomSeedColor(color: Int) {
        update { it.copy(customSeedColor = color) }
    }

    override suspend fun setLayout(type: LibraryViewType, layout: LibraryLayout) {
        update { it.copy(layouts = it.layouts + (type to layout)) }
    }

    override suspend fun setSort(type: LibraryViewType, preference: LibrarySortPreference) {
        update { it.copy(sorts = it.sorts + (type to preference)) }
    }

    private suspend fun update(transform: (DisplayPreferences) -> DisplayPreferences) {
        saveFailure?.let { throw it }
        preferences.value = transform(preferences.value)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
private fun runDisplayViewModelTest(block: suspend TestScope.() -> Unit) {
    runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            block()
        } finally {
            Dispatchers.resetMain()
        }
    }
}
