package com.ryanmorrisroe.lyriamp.data.persistence

import androidx.datastore.core.DataStoreFactory
import androidx.datastore.preferences.core.PreferencesSerializer
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okio.FileSystem
import okio.Path.Companion.toPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class LoggingSettingsRepositoryTest {
    @Test
    fun defaultsToProductionWithNinetyDayRetention() = runTest {
        withRepository { repository, _ ->
            assertEquals(LoggingSettings(), repository.observe().first())
        }
    }

    @Test
    fun persistsModeAndRetentionDays() = runTest {
        withRepository { repository, _ ->
            val settings = LoggingSettings(LoggingMode.DEVELOPER, 365)
            repository.save(settings)

            assertEquals(settings, repository.observe().first())
        }
    }

    @Test
    fun invalidStoredSettingsUseSafeDefaults() = runTest {
        withRepository { repository, dataStore ->
            dataStore.edit {
                it[stringPreferencesKey("mode")] = "INVALID"
                it[intPreferencesKey("retention_days")] = 366
            }

            assertEquals(LoggingSettings(), repository.observe().first())
        }
    }

    @Test
    fun rejectsRetentionOutsideSupportedRange() {
        assertThrows(IllegalArgumentException::class.java) {
            LoggingSettings(retentionDays = 0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            LoggingSettings(retentionDays = 366)
        }
    }

    private suspend fun withRepository(
        block: suspend (LoggingSettingsRepository, androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences>) -> Unit
    ) {
        val directory = Files.createTempDirectory("lyriamp-logging-settings").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store = DataStoreFactory.create(
                storage = androidx.datastore.core.okio.OkioStorage(
                    fileSystem = FileSystem.SYSTEM,
                    serializer = PreferencesSerializer,
                    producePath = {
                        directory.resolve("logging.preferences_pb").absolutePath.toPath()
                    }
                ),
                scope = scope
            )
            block(DataStoreLoggingSettingsRepository(store), store)
        } finally {
            scope.cancel()
            directory.deleteRecursively()
        }
    }
}
