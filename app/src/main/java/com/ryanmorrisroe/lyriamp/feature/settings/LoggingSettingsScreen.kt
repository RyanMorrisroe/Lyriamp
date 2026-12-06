package com.ryanmorrisroe.lyriamp.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ryanmorrisroe.lyriamp.data.persistence.LoggingMode
import com.ryanmorrisroe.lyriamp.logging.APP_LOG_MAX_STORAGE_MEGABYTES
import com.ryanmorrisroe.lyriamp.ui.glyph.BackArrowIcon
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LoggingSettingsScreen(
    viewModel: LoggingSettingsViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var confirmLoggingOff by remember { mutableStateOf(false) }
    var selectedRetention by remember(state.settings.retentionDays) {
        mutableFloatStateOf(state.settings.retentionDays.toFloat())
    }

    fun selectMode(mode: LoggingMode) {
        if (
            state.isLoading ||
            !state.isReady ||
            state.isSaving ||
            mode == state.settings.mode
        ) return
        if (mode == LoggingMode.OFF) {
            confirmLoggingOff = true
        } else {
            viewModel.setMode(mode)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Logging") },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.semantics {
                            contentDescription = "Back"
                        }
                    ) {
                        BackArrowIcon(
                            MaterialTheme.colorScheme.onSurface,
                            Modifier.size(24.dp)
                        )
                    }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                "Choose what Lyriamp records. App logs stay on this device and are not uploaded.",
                Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                style = MaterialTheme.typography.bodyMedium
            )
            listOf(
                LoggingMode.OFF to (
                    "Off" to "Stops new Lyriamp logs and deletes saved app log files. " +
                        "Android may retain Logcat entries already written."
                    ),
                LoggingMode.PRODUCTION to (
                    "Production" to "Records sanitized warnings and errors in local files and Logcat."
                    ),
                LoggingMode.DEVELOPER to (
                    "Developer" to "Adds detailed sanitized diagnostics in all app builds. " +
                        "Stack traces are included only in debug builds."
                    )
            ).forEach { (mode, option) ->
                ListItem(
                    modifier = Modifier.clickable(
                        enabled = state.isReady && !state.isLoading && !state.isSaving
                    ) { selectMode(mode) },
                    headlineContent = { Text(option.first) },
                    supportingContent = { Text(option.second) },
                    leadingContent = {
                        RadioButton(
                            selected = state.settings.mode == mode,
                            onClick = { selectMode(mode) },
                            enabled = state.isReady && !state.isLoading && !state.isSaving
                        )
                    }
                )
            }

            Text(
                "Local file retention",
                Modifier.padding(start = 16.dp, top = 20.dp, end = 16.dp),
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                "Keep app log files for ${selectedRetention.roundToInt()} days",
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodyLarge
            )
            Slider(
                value = selectedRetention,
                onValueChange = { selectedRetention = it.roundToInt().toFloat() },
                onValueChangeFinished = {
                    viewModel.setRetentionDays(selectedRetention.roundToInt())
                },
                valueRange = 1f..365f,
                steps = 363,
                enabled = state.isReady && !state.isLoading && !state.isSaving,
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .semantics { contentDescription = "Log file retention in days" }
            )
            when {
                selectedRetention.roundToInt() < state.settings.retentionDays ->
                    Text(
                        "Applying this shorter period immediately deletes saved log entries " +
                            "older than ${selectedRetention.roundToInt()} days.",
                        Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        color = MaterialTheme.colorScheme.error
                    )

                selectedRetention.roundToInt() > state.settings.retentionDays ->
                    Text(
                        "A longer period applies to saved files going forward. Deleted logs " +
                            "cannot be restored.",
                        Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
            }
            Text(
                "This limit applies to Lyriamp's local files, not Android's Logcat history. " +
                    "Files may be removed sooner if they exceed the $APP_LOG_MAX_STORAGE_MEGABYTES MB storage limit.",
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodySmall
            )
            if (state.isLoading) {
                CircularProgressIndicator(Modifier.padding(16.dp))
            }
            if (state.isSaving) {
                Text(
                    "Applying logging settings…",
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.bodySmall
                )
            }
            state.error?.let { message ->
                Text(
                    message,
                    Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.error
                )
                if (!state.isLoading && !state.isSaving) {
                    TextButton(
                        onClick = viewModel::retry,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    ) {
                        Text("Retry")
                    }
                }
            }
        }
    }

    if (confirmLoggingOff) {
        AlertDialog(
            onDismissRequest = { confirmLoggingOff = false },
            title = { Text("Turn off logging?") },
            text = {
                Text(
                    "Lyriamp will stop writing new app logs and immediately delete saved " +
                        "Lyriamp log files. Android may retain Logcat entries already written."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmLoggingOff = false
                        viewModel.setMode(LoggingMode.OFF)
                    }
                ) {
                    Text("Turn off and delete logs")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmLoggingOff = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
