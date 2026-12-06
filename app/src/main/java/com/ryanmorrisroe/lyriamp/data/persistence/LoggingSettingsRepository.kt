package com.ryanmorrisroe.lyriamp.data.persistence

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.loggingSettingsDataStore: DataStore<Preferences> by
    preferencesDataStore(name = "logging_settings")

enum class LoggingMode {
    OFF,
    PRODUCTION,
    DEVELOPER
}

const val MIN_LOG_RETENTION_DAYS = 1
const val DEFAULT_LOG_RETENTION_DAYS = 90
const val MAX_LOG_RETENTION_DAYS = 365

data class LoggingSettings(
    val mode: LoggingMode = LoggingMode.PRODUCTION,
    val retentionDays: Int = DEFAULT_LOG_RETENTION_DAYS
) {
    init {
        require(retentionDays in MIN_LOG_RETENTION_DAYS..MAX_LOG_RETENTION_DAYS) {
            "Log retention must be between $MIN_LOG_RETENTION_DAYS and $MAX_LOG_RETENTION_DAYS days."
        }
    }
}

interface LoggingSettingsRepository {
    fun observe(): Flow<LoggingSettings>
    suspend fun save(settings: LoggingSettings)
}

class DataStoreLoggingSettingsRepository(
    private val dataStore: DataStore<Preferences>
) : LoggingSettingsRepository {
    override fun observe(): Flow<LoggingSettings> = dataStore.data.map { preferences ->
        LoggingSettings(
            mode = preferences[MODE]
                ?.let { storedMode -> LoggingMode.entries.firstOrNull { it.name == storedMode } }
                ?: LoggingMode.PRODUCTION,
            retentionDays = preferences[RETENTION_DAYS]
                ?.takeIf { it in MIN_LOG_RETENTION_DAYS..MAX_LOG_RETENTION_DAYS }
                ?: DEFAULT_LOG_RETENTION_DAYS
        )
    }

    override suspend fun save(settings: LoggingSettings) {
        dataStore.edit { preferences ->
            preferences[MODE] = settings.mode.name
            preferences[RETENTION_DAYS] = settings.retentionDays
        }
    }

    private companion object {
        val MODE = stringPreferencesKey("mode")
        val RETENTION_DAYS = intPreferencesKey("retention_days")
    }
}
