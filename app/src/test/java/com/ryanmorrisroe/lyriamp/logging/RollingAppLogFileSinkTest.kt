package com.ryanmorrisroe.lyriamp.logging

import java.nio.file.Files
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RollingAppLogFileSinkTest {
    @Test
    fun prunesRecordsOlderThanExactRetentionCutoff() {
        val directory = Files.createTempDirectory("lyriamp-log-files").toFile()
        try {
            val store = RollingAppLogFileSink(directory)
            store.append(record("2026-01-02T11:00:00Z", "old"))
            store.append(record("2026-01-03T11:59:59Z", "expired"))
            store.append(record("2026-01-03T12:00:00Z", "cutoff"))
            store.append(record("2026-01-04T11:59:59Z", "new"))

            store.pruneExpired(
                retentionDays = 1,
                now = Instant.parse("2026-01-04T12:00:00Z")
            )

            val content = directory.listFiles()!!.filter { it.extension == "log" }
                .flatMap { it.readLines() }
            assertEquals(2, content.size)
            assertTrue(content.any { it.contains("|cutoff|") })
            assertTrue(content.any { it.contains("|new|") })
            assertFalse(content.any { it.contains("|expired|") })
            assertFalse(content.any { it.contains("|old|") })
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun deleteAllRemovesAppOwnedLogFiles() {
        val directory = Files.createTempDirectory("lyriamp-log-clear").toFile()
        try {
            val store = RollingAppLogFileSink(directory)
            store.append(record("2026-01-01T10:00:00Z", "one"))
            store.append(record("2026-01-02T10:00:00Z", "two"))

            store.deleteAll()

            assertTrue(directory.listFiles().orEmpty().isEmpty())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun enforcesMaximumStorageByRemovingOldestFiles() {
        val directory = Files.createTempDirectory("lyriamp-log-size").toFile()
        try {
            val store = RollingAppLogFileSink(directory, maxBytes = 80)
            store.append(record("2026-01-01T10:00:00Z", "first"))
            store.append(record("2026-01-02T10:00:00Z", "second"))
            store.append(record("2026-01-03T10:00:00Z", "third"))

            val files = directory.listFiles().orEmpty()
            assertTrue(files.sumOf { it.length() } <= 80)
            assertFalse(files.any { it.readText().contains("|first|") })
            assertTrue(files.any { it.readText().contains("|third|") })
        } finally {
            directory.deleteRecursively()
        }
    }

    private fun record(timestamp: String, event: String) = AppLogRecord(
        timestamp = Instant.parse(timestamp),
        level = AppLogLevel.WARN,
        tag = "Test",
        event = event
    )
}
