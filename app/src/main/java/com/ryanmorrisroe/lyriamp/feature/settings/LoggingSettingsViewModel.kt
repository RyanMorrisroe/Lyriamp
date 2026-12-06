package com.ryanmorrisroe.lyriamp.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ryanmorrisroe.lyriamp.data.persistence.DEFAULT_LOG_RETENTION_DAYS
import com.ryanmorrisroe.lyriamp.data.persistence.LoggingMode
import com.ryanmorrisroe.lyriamp.data.persistence.LoggingSettings
import com.ryanmorrisroe.lyriamp.data.persistence.LoggingSettingsRepository
import com.ryanmorrisroe.lyriamp.data.persistence.MAX_LOG_RETENTION_DAYS
import com.ryanmorrisroe.lyriamp.data.persistence.MIN_LOG_RETENTION_DAYS
import com.ryanmorrisroe.lyriamp.logging.AppLog
import com.ryanmorrisroe.lyriamp.logging.AppLogTags
import com.ryanmorrisroe.lyriamp.logging.AppLoggingController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LoggingSettingsState(
    val settings: LoggingSettings = LoggingSettings(
        mode = LoggingMode.PRODUCTION,
        retentionDays = DEFAULT_LOG_RETENTION_DAYS
    ),
    val isLoading: Boolean = true,
    val isReady: Boolean = false,
    val isSaving: Boolean = false,
    val error: String? = null
)

class LoggingSettingsViewModel internal constructor(
    private val repository: LoggingSettingsRepository,
    private val loggingController: AppLoggingController = AppLog
) : ViewModel() {
    private val mutableState = MutableStateFlow(LoggingSettingsState())
    val state = mutableState.asStateFlow()
    private var observation: Job? = null

    init {
        observeSettings()
    }

    fun retry() {
        val current = mutableState.value
        if (current.isLoading || current.isSaving) return
        if (current.isReady) {
            save(current.settings, force = true)
        } else {
            observeSettings()
        }
    }

    private fun observeSettings() {
        observation?.cancel()
        mutableState.update { it.copy(isLoading = true, error = null) }
        observation = viewModelScope.launch {
            try {
                repository.observe().collect { settings ->
                    val applied = try {
                        loggingController.initializeSettings(settings)
                    } catch (exception: CancellationException) {
                        throw exception
                    } catch (exception: Exception) {
                        AppLog.warning(
                            AppLogTags.PREFERENCES,
                            "logging.settings.apply_failed",
                            exception
                        )
                        false
                    }
                    mutableState.update {
                        it.copy(
                            settings = settings,
                            isLoading = false,
                            isReady = true,
                            error = if (applied) {
                                null
                            } else {
                                "Settings were read, but local log files could not be updated."
                            }
                        )
                    }
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                AppLog.warning(
                    AppLogTags.PREFERENCES,
                    "logging.settings.read_failed",
                    exception
                )
                mutableState.update {
                    it.copy(
                        isLoading = false,
                        isReady = false,
                        error = "Could not read logging settings."
                    )
                }
            }
        }
    }

    fun setMode(mode: LoggingMode) {
        save(mutableState.value.settings.copy(mode = mode))
    }

    fun setRetentionDays(days: Int) {
        if (days !in MIN_LOG_RETENTION_DAYS..MAX_LOG_RETENTION_DAYS) {
            mutableState.update {
                it.copy(error = "Retention must be between 1 and 365 days.")
            }
            return
        }
        save(mutableState.value.settings.copy(retentionDays = days))
    }

    private fun save(settings: LoggingSettings, force: Boolean = false) {
        val current = mutableState.value
        if (
            current.isLoading ||
            !current.isReady ||
            current.isSaving ||
            (!force && current.settings == settings)
        ) return

        viewModelScope.launch {
            mutableState.update { it.copy(isSaving = true, error = null) }
            try {
                repository.save(settings)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                AppLog.warning(
                    AppLogTags.PREFERENCES,
                    "logging.settings.save_failed",
                    exception
                )
                mutableState.update {
                    it.copy(
                        isSaving = false,
                        error = "Could not save logging settings. Your previous settings remain active."
                    )
                }
                return@launch
            }

            val applied = try {
                loggingController.updateSettings(settings)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                false
            }
            mutableState.update {
                it.copy(
                    settings = settings,
                    isSaving = false,
                    error = if (applied) {
                        null
                    } else if (settings.mode == LoggingMode.OFF) {
                        "Logging is off, but saved log files could not be deleted."
                    } else {
                        "Settings were saved, but local log files could not be updated."
                    }
                )
            }
        }
    }

    internal class Factory(
        private val repository: LoggingSettingsRepository,
        private val loggingController: AppLoggingController = AppLog
    ) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(LoggingSettingsViewModel::class.java))
            @Suppress("UNCHECKED_CAST")
            return LoggingSettingsViewModel(repository, loggingController) as T
        }
    }
}
