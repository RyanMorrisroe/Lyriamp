package com.ryanmorrisroe.lyriamp.feature.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.ryanmorrisroe.lyriamp.data.persistence.LoggingMode
import com.ryanmorrisroe.lyriamp.data.persistence.LoggingSettings
import com.ryanmorrisroe.lyriamp.data.persistence.LoggingSettingsRepository
import com.ryanmorrisroe.lyriamp.logging.AppLogger
import com.ryanmorrisroe.lyriamp.logging.AndroidLogcatSink
import com.ryanmorrisroe.lyriamp.logging.RollingAppLogFileSink
import com.ryanmorrisroe.lyriamp.ui.theme.LyriampTheme
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class LoggingSettingsScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private var logDirectory: File? = null
    private var logScope: CoroutineScope? = null

    @After
    fun cleanUp() {
        logScope?.cancel()
        logDirectory?.deleteRecursively()
    }

    @Test
    fun backButtonIsVisibleAndTurningOffConfirmsAndDeletesLocalLogs() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = context.cacheDir.resolve("logging-settings-${System.nanoTime()}")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        logDirectory = directory
        logScope = scope
        val event = "emulator_log_collection_probe_${System.currentTimeMillis()}"
        val logger = AppLogger(
            logcatSink = AndroidLogcatSink(),
            fileSink = RollingAppLogFileSink(directory),
            scope = scope,
            debugBuild = false
        )
        val initialSettings = LoggingSettings()
        runBlocking { logger.initializeSettings(initialSettings) }
        logger.warning("EmulatorLogTest", event)
        compose.waitUntil(5_000) {
            directory.listFiles()
                ?.filter { it.extension == "log" }
                ?.any { it.readText().contains(event) } == true
        }

        val repository = FakeLoggingSettingsRepository(initialSettings)
        val viewModel = LoggingSettingsViewModel(repository, logger)
        var wentBack = false
        compose.setContent {
            LyriampTheme {
                LoggingSettingsScreen(viewModel) { wentBack = true }
            }
        }

        compose.onNodeWithContentDescription("Back").assertIsDisplayed().performClick()
        compose.onNodeWithText("Production").assertIsDisplayed()
        compose.onNodeWithText("Keep app log files for 90 days").assertIsDisplayed()
        compose.runOnIdle { assertTrue(wentBack) }

        compose.onNodeWithText("Off").performClick()
        compose.onNodeWithText("Turn off logging?").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle {
            assertTrue(repository.settings.value.mode == LoggingMode.PRODUCTION)
            assertTrue(directory.listFiles()?.any { it.extension == "log" } == true)
        }

        compose.onNodeWithText("Off").performClick()
        compose.onNodeWithText("Turn off and delete logs").performClick()
        compose.waitUntil(5_000) {
            repository.settings.value.mode == LoggingMode.OFF &&
                directory.listFiles().isNullOrEmpty()
        }
    }
}

private class FakeLoggingSettingsRepository(
    initialSettings: LoggingSettings
) : LoggingSettingsRepository {
    val settings = MutableStateFlow(initialSettings)

    override fun observe(): Flow<LoggingSettings> = settings

    override suspend fun save(settings: LoggingSettings) {
        this.settings.value = settings
    }
}
