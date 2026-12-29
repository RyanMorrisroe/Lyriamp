package com.ryanmorrisroe.lyriamp.feature.settings

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ryanmorrisroe.lyriamp.data.persistence.Appearance
import com.ryanmorrisroe.lyriamp.data.persistence.ColorSchemeSource
import com.ryanmorrisroe.lyriamp.data.persistence.DisplayPreferences
import com.ryanmorrisroe.lyriamp.data.persistence.DisplayPreferencesRepository
import com.ryanmorrisroe.lyriamp.data.persistence.LibraryLayout
import com.ryanmorrisroe.lyriamp.data.persistence.LibrarySortPreference
import com.ryanmorrisroe.lyriamp.data.persistence.LibraryViewType
import com.ryanmorrisroe.lyriamp.ui.theme.LyriampTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LookAndFeelScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun displayScreenPersistsAmoledAppearance() {
        val repository = FakeDisplayPreferencesRepository()
        val viewModel = DisplayPreferencesViewModel(repository)
        compose.setContent {
            LyriampTheme(dynamicColor = false) {
                DisplaySettingsScreen(viewModel, onBack = {})
            }
        }

        compose.onNodeWithText("AMOLED").performClick()
        compose.waitUntil(5_000) {
            repository.preferences.value.appearance == Appearance.AMOLED
        }
        compose.onNodeWithText("Dark theme with pure-black surfaces").assertExists()
    }

    @Test
    fun customColorScreenAcceptsAndPersistsAnyHexSeed() {
        val repository = FakeDisplayPreferencesRepository()
        val viewModel = DisplayPreferencesViewModel(repository)
        compose.setContent {
            LyriampTheme(dynamicColor = false) {
                ColorSettingsScreen(viewModel, onBack = {})
            }
        }

        compose.onNodeWithText("Custom color").performClick()
        compose.waitUntil(5_000) {
            repository.preferences.value.colorSchemeSource == ColorSchemeSource.CUSTOM
        }
        compose.onNodeWithText("Choose").performClick()
        compose.onNodeWithContentDescription("Hex color input")
            .performTextReplacement("#123456")
        compose.onNodeWithText("Apply").performClick()

        compose.waitUntil(5_000) {
            repository.preferences.value.customSeedColor == 0xFF123456.toInt()
        }
        compose.onNodeWithText("#123456").assertExists()
    }
}

private class FakeDisplayPreferencesRepository : DisplayPreferencesRepository {
    val preferences = MutableStateFlow(DisplayPreferences())

    override fun observe() = preferences

    override suspend fun setAppearance(appearance: Appearance) {
        preferences.update { it.copy(appearance = appearance) }
    }

    override suspend fun setColorSchemeSource(source: ColorSchemeSource) {
        preferences.update { it.copy(colorSchemeSource = source) }
    }

    override suspend fun setCustomSeedColor(color: Int) {
        preferences.update { it.copy(customSeedColor = color) }
    }

    override suspend fun setLayout(type: LibraryViewType, layout: LibraryLayout) {
        preferences.update { it.copy(layouts = it.layouts + (type to layout)) }
    }

    override suspend fun setSort(type: LibraryViewType, preference: LibrarySortPreference) {
        preferences.update { it.copy(sorts = it.sorts + (type to preference)) }
    }
}
