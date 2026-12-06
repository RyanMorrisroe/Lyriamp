package com.ryanmorrisroe.lyriamp.feature.journey

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ryanmorrisroe.lyriamp.data.lms.JourneyCoordinator
import com.ryanmorrisroe.lyriamp.data.lms.JourneyCoordinatorState
import com.ryanmorrisroe.lyriamp.data.lms.JourneyDestination
import com.ryanmorrisroe.lyriamp.data.lms.JourneyPreset
import com.ryanmorrisroe.lyriamp.data.lms.LmsPlayer
import com.ryanmorrisroe.lyriamp.data.lms.SavedLmsPlayerGroup
import com.ryanmorrisroe.lyriamp.feature.connection.ConnectionViewModel
import com.ryanmorrisroe.lyriamp.ui.glyph.BackArrowIcon

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JourneyRoutesScreen(
    connectionViewModel: ConnectionViewModel,
    journeyCoordinator: JourneyCoordinator,
    onBack: () -> Unit
) {
    val connectionState by connectionViewModel.uiState.collectAsStateWithLifecycle()
    val journeyState by journeyCoordinator.state.collectAsStateWithLifecycle()
    var isEditorVisible by rememberSaveable { mutableStateOf(false) }
    var isCreatingPreset by rememberSaveable { mutableStateOf(false) }
    var editingPresetId by rememberSaveable { mutableStateOf<String?>(null) }
    var savePending by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<JourneyPreset?>(null) }
    val editingPreset = journeyState.presets.firstOrNull { it.id == editingPresetId }

    fun closeEditor() {
        isEditorVisible = false
        isCreatingPreset = false
        editingPresetId = null
        savePending = false
    }

    BackHandler(enabled = isEditorVisible, onBack = ::closeEditor)
    LaunchedEffect(journeyCoordinator) {
        journeyCoordinator.clearMessages()
    }
    LaunchedEffect(journeyState.statusMessage, journeyState.errorMessage, journeyState.isBusy) {
        if (savePending && !journeyState.isBusy) {
            when {
                journeyState.statusMessage == "Journey saved." -> closeEditor()
                journeyState.errorMessage != null -> savePending = false
            }
        }
    }

    AnimatedContent(
        targetState = isEditorVisible,
        transitionSpec = {
            if (targetState) {
                (slideInHorizontally { it / 3 } + fadeIn()) togetherWith
                    (slideOutHorizontally { -it / 4 } + fadeOut())
            } else {
                (slideInHorizontally { -it / 4 } + fadeIn()) togetherWith
                    (slideOutHorizontally { it / 3 } + fadeOut())
            }
        },
        label = "journey-route-editor"
    ) { editorVisible ->
        if (editorVisible) {
            JourneyEditorScreen(
                connectionViewModel = connectionViewModel,
                preset = if (isCreatingPreset) null else editingPreset,
                isSaving = journeyState.isBusy,
                errorMessage = journeyState.errorMessage,
                onBack = ::closeEditor,
                onSave = { name, stops ->
                    savePending = true
                    journeyCoordinator.clearMessages()
                    journeyCoordinator.savePreset(name, stops, editingPresetId)
                }
            )
        } else {
            JourneyRoutesListScreen(
                journeyState = journeyState,
                players = connectionState.players,
                playerGroups = connectionState.playerGroups,
                onBack = onBack,
                onCreate = {
                    journeyCoordinator.clearMessages()
                    isCreatingPreset = true
                    editingPresetId = null
                    isEditorVisible = true
                },
                onEdit = { preset ->
                    journeyCoordinator.clearMessages()
                    isCreatingPreset = false
                    editingPresetId = preset.id
                    isEditorVisible = true
                },
                onStart = { journeyCoordinator.activate(it) },
                onDelete = { pendingDelete = it }
            )
        }
    }

    pendingDelete?.let { preset ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete journey?") },
            text = { Text("“${preset.name}” will be removed. An active journey keeps its current route.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        journeyCoordinator.removePreset(preset.id)
                        pendingDelete = null
                    },
                    enabled = !journeyState.isBusy
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun JourneyRoutesListScreen(
    journeyState: JourneyCoordinatorState,
    players: List<LmsPlayer>,
    playerGroups: List<SavedLmsPlayerGroup>,
    onBack: () -> Unit,
    onCreate: () -> Unit,
    onEdit: (JourneyPreset) -> Unit,
    onStart: (String) -> Unit,
    onDelete: (JourneyPreset) -> Unit
) {
    Scaffold(
        modifier = Modifier.testTag("journey-routes-list"),
        topBar = {
            TopAppBar(
                title = { Text("Journeys") },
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
                },
                actions = {
                    TextButton(
                        onClick = onCreate,
                        enabled = journeyState.endpointKey != null && !journeyState.isBusy
                    ) {
                        Text("Create")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .testTag("journey-routes-content")
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (journeyState.endpointKey == null) {
                Text(
                    "Connect to an LMS server to create and manage its journeys.",
                    modifier = Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (journeyState.presets.isEmpty()) {
                Text(
                    "Create a journey to save a route between players and saved groups.",
                    modifier = Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            journeyState.activeRun?.let { activeRun ->
                Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Column(
                        Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Current journey", style = MaterialTheme.typography.titleMedium)
                        Text(activeRun.presetName)
                        Text(
                            if (activeRun.isEnabled) "Journey mode is on" else "Journey mode is off",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!activeRun.isEnabled) {
                            Button(
                                onClick = { onStart(activeRun.presetId) },
                                enabled = !journeyState.isBusy
                            ) {
                                Text("Resume journey")
                            }
                        }
                    }
                }
            }
            journeyState.errorMessage?.let {
                Text(
                    it,
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.error
                )
            }
            journeyState.statusMessage?.let {
                Text(
                    it,
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.primary
                )
            }
            journeyState.presets.forEach { preset ->
                JourneyPresetCard(
                    preset = preset,
                    state = journeyState,
                    players = players,
                    playerGroups = playerGroups,
                    enabled = !journeyState.isBusy,
                    onStart = { onStart(preset.id) },
                    onEdit = { onEdit(preset) },
                    onDelete = { onDelete(preset) }
                )
            }
        }
    }
}

@Composable
private fun JourneyPresetCard(
    preset: JourneyPreset,
    state: JourneyCoordinatorState,
    players: List<LmsPlayer>,
    playerGroups: List<SavedLmsPlayerGroup>,
    enabled: Boolean,
    onStart: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val canStart = preset in state.matchingPresets
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp)
            .testTag("journey-preset-${preset.id}")
    ) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(preset.name, style = MaterialTheme.typography.titleMedium)
            preset.stops.forEachIndexed { index, stop ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "${index + 1}.",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        destinationLabel(stop.destination, players, playerGroups),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            Text(
                if (canStart) "Available from the current player or group"
                else "Select a player or group in this route to start",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onStart, enabled = enabled && canStart) {
                    Text("Start")
                }
                TextButton(onClick = onEdit, enabled = enabled) { Text("Edit") }
                TextButton(onClick = onDelete, enabled = enabled) { Text("Delete") }
            }
        }
    }
}

private fun destinationLabel(
    destination: JourneyDestination,
    players: List<LmsPlayer>,
    playerGroups: List<SavedLmsPlayerGroup>
): String = when (destination) {
    is JourneyDestination.Player ->
        players.firstOrNull { it.id == destination.playerId }?.name ?: "Unavailable player"
    is JourneyDestination.SavedGroup ->
        playerGroups.firstOrNull { it.id == destination.groupId }?.name ?: "Unavailable group"
}
