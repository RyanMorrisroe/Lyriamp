package com.ryanmorrisroe.lyriamp.feature.settings

import com.ryanmorrisroe.lyriamp.data.persistence.LoggingMode
import com.ryanmorrisroe.lyriamp.data.persistence.LoggingSettings
import com.ryanmorrisroe.lyriamp.data.persistence.LoggingSettingsRepository
import com.ryanmorrisroe.lyriamp.logging.AppLoggingController
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LoggingSettingsViewModelTest {
    @Test
    fun loadsSavedSettingsBeforeApplyingModeChanges() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val savedSettings = LoggingSettings(LoggingMode.DEVELOPER, 30)
            val repository = FakeRepository(savedSettings)
            val controller = FakeLoggingController()
            val viewModel = LoggingSettingsViewModel(repository, controller)
            advanceUntilIdle()

            assertTrue(viewModel.state.value.isReady)
            assertEquals(savedSettings, viewModel.state.value.settings)
            assertEquals(savedSettings, controller.initializedSettings)

            viewModel.setMode(LoggingMode.OFF)
            advanceUntilIdle()

            val updatedSettings = LoggingSettings(LoggingMode.OFF, 30)
            assertEquals(updatedSettings, repository.settings.value)
            assertEquals(updatedSettings, viewModel.state.value.settings)
            assertEquals(listOf(updatedSettings), controller.updatedSettings)
            assertNull(viewModel.state.value.error)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun failedSaveKeepsPreviousSettingsAndReportsError() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val repository = FakeRepository(
                initialSettings = LoggingSettings(),
                saveFailure = IOException("storage unavailable")
            )
            val controller = FakeLoggingController()
            val viewModel = LoggingSettingsViewModel(repository, controller)
            advanceUntilIdle()

            viewModel.setMode(LoggingMode.OFF)
            advanceUntilIdle()

            assertEquals(LoggingSettings(), repository.settings.value)
            assertEquals(LoggingSettings(), viewModel.state.value.settings)
            assertTrue(viewModel.state.value.error.orEmpty().contains("Could not save"))
            assertTrue(controller.updatedSettings.isEmpty())
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun failedReadCanBeRetriedBeforeSettingsBecomeEditable() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val repository = FakeRepository(
                initialSettings = LoggingSettings(),
                failNextRead = true
            )
            val viewModel = LoggingSettingsViewModel(repository, FakeLoggingController())
            advanceUntilIdle()

            assertFalse(viewModel.state.value.isReady)
            assertEquals("Could not read logging settings.", viewModel.state.value.error)

            viewModel.retry()
            advanceUntilIdle()

            assertTrue(viewModel.state.value.isReady)
            assertNull(viewModel.state.value.error)
        } finally {
            Dispatchers.resetMain()
        }
    }
}

private class FakeRepository(
    initialSettings: LoggingSettings,
    private val saveFailure: Exception? = null,
    private var failNextRead: Boolean = false
) : LoggingSettingsRepository {
    val settings = MutableStateFlow(initialSettings)

    override fun observe(): Flow<LoggingSettings> = flow {
        if (failNextRead) {
            failNextRead = false
            throw IOException("temporary read failure")
        }
        emit(settings.value)
    }

    override suspend fun save(settings: LoggingSettings) {
        saveFailure?.let { throw it }
        this.settings.value = settings
    }
}

private class FakeLoggingController : AppLoggingController {
    var initializedSettings: LoggingSettings? = null
        private set
    val updatedSettings = mutableListOf<LoggingSettings>()

    override suspend fun initializeSettings(settings: LoggingSettings): Boolean {
        if (initializedSettings == null) initializedSettings = settings
        return true
    }

    override suspend fun updateSettings(settings: LoggingSettings): Boolean {
        updatedSettings += settings
        return true
    }
}
