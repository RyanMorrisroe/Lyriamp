package com.ryanmorrisroe.lyriamp.feature.journey

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ryanmorrisroe.lyriamp.data.lms.JourneyCoordinator
import com.ryanmorrisroe.lyriamp.data.lms.JourneyDestination
import com.ryanmorrisroe.lyriamp.data.lms.LmsPlayer
import com.ryanmorrisroe.lyriamp.data.lms.SavedLmsPlayerGroup

@Composable
fun JourneyNowPlayingCard(
    journeyCoordinator: JourneyCoordinator,
    players: List<LmsPlayer>,
    playerGroups: List<SavedLmsPlayerGroup>,
    onOpenRoutes: () -> Unit
) {
    val state by journeyCoordinator.state.collectAsStateWithLifecycle()
    var expanded by remember { mutableStateOf(false) }
    val run = state.activeRun
    val currentStop = run?.stops?.getOrNull(run.currentStopIndex)
    val previousStop = run?.stops?.getOrNull(run.currentStopIndex - 1)
    val nextStop = run?.stops?.getOrNull(run.currentStopIndex + 1)
    val currentPresentation = currentStop?.let {
        destinationPresentation(it.destination, players, playerGroups)
    }
    val nextPresentation = nextStop?.let {
        destinationPresentation(it.destination, players, playerGroups)
    }
    val previousPresentation = previousStop?.let {
        destinationPresentation(it.destination, players, playerGroups)
    }
    val previousIsAvailable = previousPresentation != null &&
        previousPresentation.availability != JourneyDestinationAvailability.OFFLINE
    val nextIsAvailable = nextStop?.let {
        destinationPresentation(it.destination, players, playerGroups).availability !=
            JourneyDestinationAvailability.OFFLINE
    } == true
    val nextButtonEnabled = nextStop != null && nextIsAvailable && !state.isBusy
    val expansionDescription = if (expanded) {
        "Collapse journey controls"
    } else {
        "Expand journey controls"
    }

    val cardModifier = Modifier
        .fillMaxWidth()
        .testTag("journey-now-playing-card")
        .then(
            if (expanded) {
                Modifier
            } else {
                Modifier.clickable(
                    onClickLabel = "Open journey controls",
                    onClick = { expanded = true }
                )
            }
        )
    Card(cardModifier) {
        Column(
            Modifier.fillMaxWidth().padding(if (expanded) 16.dp else 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Journey",
                        style = if (expanded) {
                            MaterialTheme.typography.titleMedium
                        } else {
                            MaterialTheme.typography.titleSmall
                        }
                    )
                    Text(
                        when {
                            run == null && state.matchingPresets.isNotEmpty() ->
                                "${state.matchingPresets.size} journey${if (state.matchingPresets.size == 1) "" else "s"} available"
                            run == null -> state.currentDestination?.let {
                                "No route for ${destinationLabel(it, players, playerGroups)}"
                            } ?: "Choose a player or group"
                            run.isEnabled && expanded -> buildString {
                                append(
                                    "${run.presetName} · ${currentPresentation?.label.orEmpty()}"
                                )
                                append(
                                    nextPresentation?.let { " → ${it.label}" } ?: " · complete"
                                )
                            }
                            run.isEnabled -> "${run.presetName} · On"
                            else -> "${run.presetName} · off"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                IconButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier
                        .semantics { contentDescription = expansionDescription }
                        .testTag(if (expanded) "journey-collapse" else "journey-expand")
                ) {
                    JourneyExpandIcon(expanded)
                }
            }
            if (!expanded && run?.isEnabled == true) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                        .testTag("journey-collapsed-summary"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(0.85f)
                                .testTag("journey-current-stop")
                        ) {
                            Text(
                                "Now playing",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                currentPresentation?.label.orEmpty(),
                                modifier = Modifier.testTag("journey-current-stop-value"),
                                style = MaterialTheme.typography.bodySmall,
                                color = currentPresentation?.let {
                                    destinationTextColor(
                                        it,
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } ?: MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Surface(
                            modifier = Modifier
                                .weight(1.15f)
                                .clickable(
                                    enabled = nextButtonEnabled,
                                    role = Role.Button,
                                    onClickLabel = nextPresentation?.let {
                                        "Move playback to ${it.label}"
                                    } ?: "Journey complete",
                                    onClick = journeyCoordinator::next
                                )
                                .semantics {
                                    contentDescription = nextPresentation?.let {
                                        "Move playback to ${it.label}"
                                    } ?: "Journey complete"
                                }
                                .testTag("journey-next-stop-button"),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ) {
                            Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                Text(
                                    if (nextPresentation == null) "Journey" else "Next stop",
                                    modifier = Modifier.testTag("journey-next-stop-label"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        nextPresentation?.label ?: "Route complete",
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("journey-next-stop-value"),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = nextPresentation?.let {
                                            destinationTextColor(
                                                it,
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                        } ?: MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (nextPresentation != null) {
                                        Text(
                                            "→",
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(
                                    ((run.currentStopIndex + 1).toFloat() / run.stops.size)
                                        .coerceIn(0f, 1f)
                                )
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                    }
                }
            }
            if (!expanded && run?.isEnabled == true) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .heightIn(min = 48.dp)
                        .testTag("journey-compact-controls"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // The weighted box lets long names ellipsize without squeezing the stop count.
                    Box(Modifier.weight(1f)) {
                        previousPresentation?.let { previous ->
                            OutlinedButton(
                                onClick = journeyCoordinator::previous,
                                enabled = previousIsAvailable && !state.isBusy,
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                modifier = Modifier
                                    .semantics {
                                        contentDescription = "Previous · ${previous.label}"
                                    }
                                    .testTag("journey-compact-previous")
                            ) {
                                Text(
                                    "‹",
                                    modifier = Modifier
                                        .padding(end = 6.dp)
                                        .clearAndSetSemantics {},
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    previous.label,
                                    color = destinationTextColor(previous, Color.Unspecified),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    Text(
                        "STOP ${run.currentStopIndex + 1} OF ${run.stops.size}",
                        modifier = Modifier.testTag("journey-compact-stop-count"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (expanded) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (run != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Journey mode", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    if (run.isEnabled) "Room controls are active"
                                    else "Route progress is saved",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = run.isEnabled,
                                onCheckedChange = journeyCoordinator::setEnabled,
                                enabled = !state.isBusy,
                                modifier = Modifier.semantics {
                                    contentDescription = "Journey mode"
                                }
                            )
                        }
                        Text(
                            "At ${currentPresentation?.label.orEmpty()} · stop ${run.currentStopIndex + 1} of ${run.stops.size}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.semantics {
                                contentDescription =
                                    "Stop ${run.currentStopIndex + 1} of ${run.stops.size}"
                            },
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            run.stops.forEachIndexed { index, _ ->
                                Box(
                                    Modifier
                                        .size(if (index == run.currentStopIndex) 8.dp else 6.dp)
                                        .background(
                                            if (index == run.currentStopIndex) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.outlineVariant
                                            },
                                            CircleShape
                                        )
                                )
                            }
                        }
                        run.stops.forEachIndexed { index, stop ->
                            val presentation = destinationPresentation(
                                stop.destination,
                                players,
                                playerGroups
                            )
                            val label = presentation.label
                            val isCurrent = index == run.currentStopIndex
                            val canSelectStop = !isCurrent &&
                                run.isEnabled &&
                                presentation.availability !=
                                JourneyDestinationAvailability.OFFLINE
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(
                                        if (!isCurrent && run.isEnabled) {
                                            Modifier.clickable(
                                                enabled = canSelectStop && !state.isBusy,
                                                onClick = { journeyCoordinator.selectStop(index) }
                                            ).semantics {
                                                contentDescription = if (
                                                    presentation.availability ==
                                                    JourneyDestinationAvailability.OFFLINE
                                                ) {
                                                    "Unavailable stop: $label"
                                                } else {
                                                    "Move playback to $label"
                                                }
                                            }
                                        } else {
                                            Modifier.semantics {
                                                contentDescription = if (isCurrent) {
                                                    "Current stop: $label"
                                                } else {
                                                    "Unavailable stop: $label"
                                                }
                                            }
                                        }
                                    )
                                    .testTag("journey-stop-$index")
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    if (isCurrent) "●" else "○",
                                    color = destinationTextColor(
                                        presentation,
                                        if (isCurrent) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                )
                                Text(
                                    "${index + 1}. $label",
                                    modifier = Modifier.weight(1f).padding(start = 10.dp),
                                    color = destinationTextColor(
                                        presentation,
                                        if (isCurrent) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurface
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            TextButton(
                                onClick = journeyCoordinator::previous,
                                enabled = run.isEnabled && previousStop != null &&
                                    previousIsAvailable && !state.isBusy
                            ) {
                                Text(
                                    "Previous · ${previousStop?.let {
                                        destinationPresentation(
                                            it.destination,
                                            players,
                                            playerGroups
                                        ).label
                                    } ?: "—"}"
                                )
                            }
                            TextButton(onClick = onOpenRoutes) {
                                Text("Edit routes")
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = journeyCoordinator::cancel,
                                enabled = !state.isBusy,
                                modifier = Modifier.testTag("journey-cancel")
                            ) {
                                Text("Cancel journey")
                            }
                        }
                    } else {
                        val matchingPresets = state.matchingPresets
                        if (matchingPresets.isEmpty()) {
                            Text(
                                "Choose a player or group included in a route to start.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Text("Start a route from this player or group.")
                            matchingPresets.forEach { preset ->
                                Button(
                                    onClick = { journeyCoordinator.activate(preset.id) },
                                    enabled = !state.isBusy,
                                    modifier = Modifier.fillMaxWidth().testTag(
                                        "journey-start-${preset.id}"
                                    )
                                ) {
                                    Text("Start · ${preset.name}")
                                }
                            }
                        }
                    }
                    state.errorMessage?.let {
                        Text(it, color = MaterialTheme.colorScheme.error)
                    }
                    if (run == null) {
                        TextButton(onClick = onOpenRoutes) {
                            Text("Edit routes")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun JourneyExpandIcon(expanded: Boolean) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(Modifier.size(24.dp)) {
        val left = size.width * 0.25f
        val right = size.width * 0.75f
        val centerX = size.width * 0.5f
        val upper = size.height * 0.4f
        val lower = size.height * 0.6f
        val strokeWidth = size.minDimension * 0.08f
        val firstStart = if (expanded) Offset(left, lower) else Offset(left, upper)
        val center = if (expanded) Offset(centerX, upper) else Offset(centerX, lower)
        val secondEnd = if (expanded) Offset(right, lower) else Offset(right, upper)
        drawLine(color, firstStart, center, strokeWidth, cap = StrokeCap.Round)
        drawLine(color, center, secondEnd, strokeWidth, cap = StrokeCap.Round)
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

private enum class JourneyDestinationAvailability {
    AVAILABLE,
    PARTIALLY_OFFLINE,
    OFFLINE
}

private data class JourneyDestinationPresentation(
    val label: String,
    val availability: JourneyDestinationAvailability
)

private fun destinationPresentation(
    destination: JourneyDestination,
    players: List<LmsPlayer>,
    playerGroups: List<SavedLmsPlayerGroup>
): JourneyDestinationPresentation {
    val label = destinationLabel(destination, players, playerGroups)
    val availability = when (destination) {
        is JourneyDestination.Player -> {
            if (players.any { it.id == destination.playerId && it.connected }) {
                JourneyDestinationAvailability.AVAILABLE
            } else {
                JourneyDestinationAvailability.OFFLINE
            }
        }
        is JourneyDestination.SavedGroup -> {
            val group = playerGroups.firstOrNull { it.id == destination.groupId }
            if (group == null) {
                JourneyDestinationAvailability.OFFLINE
            } else {
                val connectedIds = players.asSequence()
                    .filter(LmsPlayer::connected)
                    .map(LmsPlayer::id)
                    .toSet()
                val connectedCount = group.playerIds.count(connectedIds::contains)
                when {
                    connectedCount == 0 -> JourneyDestinationAvailability.OFFLINE
                    connectedCount < group.playerIds.size ->
                        JourneyDestinationAvailability.PARTIALLY_OFFLINE
                    else -> JourneyDestinationAvailability.AVAILABLE
                }
            }
        }
    }
    val suffix = when (availability) {
        JourneyDestinationAvailability.AVAILABLE -> ""
        JourneyDestinationAvailability.PARTIALLY_OFFLINE -> " (partially offline)"
        JourneyDestinationAvailability.OFFLINE -> " (offline)"
    }
    return JourneyDestinationPresentation("$label$suffix", availability)
}

@Composable
private fun destinationTextColor(
    presentation: JourneyDestinationPresentation,
    availableColor: Color
): Color = when (presentation.availability) {
    JourneyDestinationAvailability.AVAILABLE -> availableColor
    JourneyDestinationAvailability.PARTIALLY_OFFLINE -> MaterialTheme.colorScheme.tertiary
    JourneyDestinationAvailability.OFFLINE -> MaterialTheme.colorScheme.error
}
