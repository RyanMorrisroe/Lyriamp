package com.ryanmorrisroe.lyriamp.logging

import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.ryanmorrisroe.lyriamp.data.persistence.LoggingMode
import com.ryanmorrisroe.lyriamp.data.persistence.LoggingSettings

@OptIn(ExperimentalCoroutinesApi::class)
class AppLoggerTest {
    @Test
    fun productionLogsWarningsButNotDebugEvents() = runTest {
        val logcat = RecordingLogcatSink()
        val file = RecordingFileSink()
        val logger = AppLogger(
            logcatSink = logcat,
            fileSink = file,
            scope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler)),
            debugBuild = true
        )
        logger.initializeSettings(LoggingSettings(LoggingMode.PRODUCTION, 90))

        logger.debug("Library", "library.page.loaded")
        logger.warning(
            "Connection",
            "server.connect.failed",
            IllegalStateException("private server detail"),
            statusCode = 401
        )

        assertEquals(1, logcat.records.size)
        assertEquals(1, file.records.size)
        val record = logcat.records.single()
        assertEquals("server.connect.failed", record.event)
        assertEquals("IllegalStateException", record.exceptionType)
        assertEquals(401, record.statusCode)
        assertTrue(record.stackFrames.isNotEmpty())
        assertFalse(record.toLogcatMessage().contains("private server detail"))
        assertFalse(record.toFileLine().contains("private server detail"))
    }

    @Test
    fun developerModeAddsDebugEventsAndOffClearsFilesAndSuppressesBothSinks() = runTest {
        val logcat = RecordingLogcatSink()
        val file = RecordingFileSink()
        val logger = AppLogger(
            logcatSink = logcat,
            fileSink = file,
            scope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler)),
            debugBuild = false
        )
        logger.initializeSettings(LoggingSettings())
        logger.updateSettings(LoggingSettings(LoggingMode.DEVELOPER, 90))

        logger.debug("Library", "library.page.fallback")
        logger.error("Playback", "player.command.failed", IllegalArgumentException("private"))

        assertEquals(2, logcat.records.size)
        assertEquals(2, file.records.size)
        assertTrue(logcat.records.all { it.stackFrames.isEmpty() })

        logger.updateSettings(LoggingSettings(LoggingMode.OFF, 90))
        val logcatCountAtDisable = logcat.records.size
        val fileCountAtDisable = file.records.size
        logger.error("Playback", "player.command.failed")

        assertEquals(1, file.deleteCount)
        assertEquals(logcatCountAtDisable, logcat.records.size)
        assertEquals(fileCountAtDisable, file.records.size)
    }

    private class RecordingLogcatSink : AppLogcatSink {
        val records = mutableListOf<AppLogRecord>()

        override fun write(record: AppLogRecord) {
            records += record
        }
    }

    private class RecordingFileSink : AppLogFileSink {
        val records = mutableListOf<AppLogRecord>()
        var deleteCount = 0

        override fun append(record: AppLogRecord) {
            records += record
        }

        override fun pruneExpired(retentionDays: Int, now: Instant) = Unit

        override fun deleteAll() {
            deleteCount++
            records.clear()
        }
    }
}
