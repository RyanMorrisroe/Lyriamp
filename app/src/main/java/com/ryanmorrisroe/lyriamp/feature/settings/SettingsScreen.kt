package com.ryanmorrisroe.lyriamp.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import com.ryanmorrisroe.lyriamp.ui.glyph.BackArrowIcon

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onConnections: () -> Unit,
    onLookAndFeel: () -> Unit = {},
    onCustomizeHome: () -> Unit = {},
    onJourneys: () -> Unit = {},
    onLogging: () -> Unit = {},
    onReceivers: () -> Unit = {}
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.semantics { contentDescription = "Back" }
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
        Column(Modifier.fillMaxSize().padding(padding)) {
            ListItem(
                modifier = Modifier.clickable(onClick = onLookAndFeel),
                headlineContent = { Text("Look and Feel") },
                supportingContent = { Text("Display, colors, and appearance") }
            )
            ListItem(
                modifier = Modifier.clickable(onClick = onLogging),
                headlineContent = { Text("Logging") },
                supportingContent = {
                    Text("Choose diagnostic detail and local log retention")
                }
            )
            ListItem(
                modifier = Modifier.clickable(onClick = onCustomizeHome),
                headlineContent = { Text("Customize Home") },
                supportingContent = { Text("Pins, dynamic sections, and layout") }
            )
            ListItem(
                modifier = Modifier.clickable(onClick = onJourneys),
                headlineContent = { Text("Journeys") },
                supportingContent = { Text("Create and edit room routes") }
            )
            ListItem(
                modifier = Modifier.clickable(onClick = onReceivers),
                headlineContent = { Text("Receivers") },
                supportingContent = { Text("Manage receiver profiles and player assignments") }
            )
            ListItem(
                modifier = Modifier.clickable(onClick = onConnections),
                headlineContent = { Text("Connections") },
                supportingContent = { Text("Manage servers") }
            )
        }
    }
}
