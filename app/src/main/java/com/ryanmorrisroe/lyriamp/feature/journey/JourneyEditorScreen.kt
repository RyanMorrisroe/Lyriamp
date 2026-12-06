package com.ryanmorrisroe.lyriamp.feature.journey

import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ryanmorrisroe.lyriamp.data.lms.JourneyDestination
import com.ryanmorrisroe.lyriamp.data.lms.JourneyPreset
import com.ryanmorrisroe.lyriamp.data.lms.JourneyStop
import com.ryanmorrisroe.lyriamp.data.lms.LmsPlayer
import com.ryanmorrisroe.lyriamp.data.lms.SavedLmsPlayerGroup
import com.ryanmorrisroe.lyriamp.feature.connection.ConnectionViewModel
import com.ryanmorrisroe.lyriamp.ui.glyph.BackArrowIcon
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun JourneyEditorScreen(
    connectionViewModel: ConnectionViewModel,
    preset: JourneyPreset?,
    isSaving: Boolean,
    errorMessage: String?,
    onBack: () -> Unit,
    onSave: (String, List<JourneyStop>) -> Unit
) {
    val connectionState by connectionViewModel.uiState.collectAsStateWithLifecycle()
    var name by remember(preset?.id) { mutableStateOf(preset?.name.orEmpty()) }
    var stops by remember(preset?.id) { mutableStateOf(preset?.stops.orEmpty()) }
    var addMenuExpanded by remember { mutableStateOf(false) }
    var draggedStopId by remember { mutableStateOf<String?>(null) }
    val options = remember(connectionState.players, connectionState.playerGroups) {
        buildList {
            connectionState.players.forEach { player ->
                add(
                    JourneyDestinationOption(
                        JourneyDestination.Player(player.id),
                        "Player · ${player.name}"
                    )
                )
            }
            connectionState.playerGroups.forEach { group ->
                add(
                    JourneyDestinationOption(
                        JourneyDestination.SavedGroup(group.id),
                        "Group · ${group.name}"
                    )
                )
            }
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().testTag("journey-editor-screen"),
        topBar = {
            TopAppBar(
                title = { Text(if (preset == null) "Create journey" else "Edit journey") },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.semantics { contentDescription = "Back to journeys" }
                    ) {
                        BackArrowIcon(MaterialTheme.colorScheme.onSurface, Modifier.size(24.dp))
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 4.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onBack, enabled = !isSaving) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = { onSave(name.trim(), stops) },
                        enabled = !isSaving && name.isNotBlank() && stops.size >= 2,
                        modifier = Modifier.weight(1f).testTag("journey-editor-save")
                    ) {
                        Text(if (isSaving) "Saving…" else "Save journey")
                    }
                }
            }
        }
    ) { contentPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(contentPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp)
        ) {
            item(key = "journey-name") {
                Card(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                    Column(
                        Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Name your journey", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it.take(40) },
                            label = { Text("Journey name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("journey-name-field")
                        )
                        Text(
                            "The room playing when you start is the route's starting point.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
            item(key = "journey-destinations") {
                Card(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                    Column(
                        Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Add destinations", style = MaterialTheme.typography.titleMedium)
                        Box {
                            OutlinedButton(
                                onClick = { addMenuExpanded = true },
                                enabled = options.isNotEmpty(),
                                modifier = Modifier.fillMaxWidth().testTag("journey-add-stop")
                            ) {
                                Text("＋ Add a player or group")
                            }
                            DropdownMenu(
                                expanded = addMenuExpanded,
                                onDismissRequest = { addMenuExpanded = false }
                            ) {
                                options.forEach { option ->
                                    DropdownMenuItem(
                                        text = { Text(option.label) },
                                        onClick = {
                                            stops = stops + JourneyStop(
                                                id = UUID.randomUUID().toString(),
                                                destination = option.destination
                                            )
                                            addMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                        Text(
                            "Each stop can be an individual speaker or a saved group.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
            item(key = "journey-stop-heading") {
                Column(
                    Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("Arrange the route", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Grab the handle to reorder. Playback starts from the room already playing.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            if (stops.isEmpty()) {
                item(key = "journey-empty-stops") {
                    Text(
                        "Add at least two destinations to create a route.",
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            itemsIndexed(
                items = stops,
                key = { _, stop -> stop.id }
            ) { index, stop ->
                val label = destinationLabel(
                    stop.destination,
                    connectionState.players,
                    connectionState.playerGroups
                )
                JourneyStopEditorRow(
                    modifier = Modifier
                        .animateItem(placementSpec = spring())
                        .testTag("journey-stop-${stop.id}"),
                    index = index,
                    stopCount = stops.size,
                    stop = stop,
                    label = label,
                    subtitle = destinationSubtitle(
                        stop.destination,
                        connectionState.players,
                        connectionState.playerGroups
                    ),
                    isDragging = draggedStopId == stop.id,
                    stops = stops,
                    onDragStart = { draggedStopId = stop.id },
                    onDragEnd = { draggedStopId = null },
                    onMove = { from, to ->
                        if (from in stops.indices && to in stops.indices && from != to) {
                            stops = stops.toMutableList().apply {
                                add(to, removeAt(from))
                            }
                        }
                    },
                    onRemove = { stopId ->
                        stops = stops.filterNot { it.id == stopId }
                    }
                )
            }
            if (errorMessage != null) {
                item(key = "journey-editor-error") {
                    Text(
                        errorMessage,
                        modifier = Modifier.padding(top = 12.dp),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
private fun JourneyStopEditorRow(
    modifier: Modifier,
    index: Int,
    stopCount: Int,
    stop: JourneyStop,
    label: String,
    subtitle: String,
    isDragging: Boolean,
    stops: List<JourneyStop>,
    onDragStart: () -> Unit,
    onDragEnd: () -> Unit,
    onMove: (Int, Int) -> Unit,
    onRemove: (String) -> Unit
) {
    val currentStops by rememberUpdatedState(stops)
    val currentOnMove by rememberUpdatedState(onMove)
    val routeLineColor = MaterialTheme.colorScheme.outlineVariant
    val routeNodeColor = MaterialTheme.colorScheme.primary
    var rowHeightPx by remember(stop.id) { mutableIntStateOf(0) }
    var dragDistance by remember(stop.id) { mutableFloatStateOf(0f) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .onSizeChanged { rowHeightPx = it.height }
            .background(
                if (isDragging) MaterialTheme.colorScheme.surfaceContainerHigh
                else Color.Transparent,
                RoundedCornerShape(12.dp)
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(width = 36.dp, height = 56.dp)
                .semantics { contentDescription = "Drag $label to reorder" }
                .pointerInput(stop.id) {
                    detectDragGestures(
                        onDragStart = {
                            dragDistance = 0f
                            onDragStart()
                        },
                        onDragEnd = {
                            dragDistance = 0f
                            onDragEnd()
                        },
                        onDragCancel = {
                            dragDistance = 0f
                            onDragEnd()
                        },
                        onDrag = { change, amount ->
                            change.consume()
                            dragDistance += amount.y
                            val step = rowHeightPx.coerceAtLeast(size.height)
                            val moveBy = (dragDistance / step).toInt()
                            if (moveBy != 0) {
                                val from = currentStops.indexOfFirst { it.id == stop.id }
                                if (from >= 0) {
                                    val to = (from + moveBy).coerceIn(currentStops.indices)
                                    if (to != from) {
                                        currentOnMove(from, to)
                                        dragDistance -= moveBy * step
                                    } else {
                                        dragDistance = 0f
                                    }
                                }
                            }
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Text(
                "⠿",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.titleMedium
            )
        }
        Box(
            modifier = Modifier.width(32.dp).heightIn(min = 76.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.matchParentSize()) {
                val centerX = size.width / 2f
                val centerY = size.height / 2f
                if (index > 0) {
                    drawLine(
                        routeLineColor,
                        start = androidx.compose.ui.geometry.Offset(centerX, 0f),
                        end = androidx.compose.ui.geometry.Offset(centerX, centerY),
                        strokeWidth = 2.dp.toPx()
                    )
                }
                if (index < stopCount - 1) {
                    drawLine(
                        routeLineColor,
                        start = androidx.compose.ui.geometry.Offset(centerX, centerY),
                        end = androidx.compose.ui.geometry.Offset(centerX, size.height),
                        strokeWidth = 2.dp.toPx()
                    )
                }
                drawCircle(
                    color = routeNodeColor,
                    radius = 4.dp.toPx(),
                    center = androidx.compose.ui.geometry.Offset(centerX, centerY)
                )
            }
            Box(
                modifier = Modifier.size(24.dp).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "${index + 1}",
                    color = MaterialTheme.colorScheme.onPrimary,
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center
                )
            }
        }
        Surface(
            modifier = Modifier.weight(1f).padding(vertical = 4.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        subtitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                TextButton(
                    onClick = { onRemove(stop.id) },
                    modifier = Modifier.semantics {
                        contentDescription = "Remove $label"
                    }
                ) {
                    Text("Remove")
                }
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

private fun destinationSubtitle(
    destination: JourneyDestination,
    players: List<LmsPlayer>,
    playerGroups: List<SavedLmsPlayerGroup>
): String = when (destination) {
    is JourneyDestination.Player -> "Individual player"
    is JourneyDestination.SavedGroup -> {
        val group = playerGroups.firstOrNull { it.id == destination.groupId }
        group?.playerIds
            ?.mapNotNull { playerId -> players.firstOrNull { it.id == playerId }?.name }
            ?.joinToString(" · ")
            ?.takeIf(String::isNotBlank)
            ?: "Saved speaker group"
    }
}

private data class JourneyDestinationOption(
    val destination: JourneyDestination,
    val label: String
)
