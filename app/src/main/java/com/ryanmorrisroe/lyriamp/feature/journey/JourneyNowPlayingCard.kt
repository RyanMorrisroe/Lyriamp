package com.ryanmorrisroe.lyriamp.feature.journey

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ryanmorrisroe.lyriamp.R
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
                            run.isEnabled -> buildString {
                                append(
                                    "${run.presetName} · ${currentStop?.let {
                                        destinationLabel(it.destination, players, playerGroups)
                                    }.orEmpty()}"
                                )
                                append(
                                    nextStop?.let {
                                        " → ${destinationLabel(it.destination, players, playerGroups)}"
                                    } ?: " · complete"
                                )
                            }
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .testTag("journey-compact-controls"),
                    horizontalArrangement = Arrangement.spacedBy(
                        16.dp,
                        Alignment.CenterHorizontally
                    ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = journeyCoordinator::previous,
                        enabled = previousStop != null && !state.isBusy,
                        modifier = Modifier
                            .semantics {
                                contentDescription = previousStop?.let {
                                    "Previous · ${destinationLabel(it.destination, players, playerGroups)}"
                                } ?: "No previous journey stop"
                            }
                            .testTag("journey-compact-previous")
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_journey_previous),
                            contentDescription = null,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    IconButton(
                        onClick = journeyCoordinator::next,
                        enabled = nextStop != null && !state.isBusy,
                        modifier = Modifier
                            .semantics {
                                contentDescription = nextStop?.let {
                                    "Next · ${destinationLabel(it.destination, players, playerGroups)}"
                                } ?: "No next journey stop"
                            }
                            .testTag("journey-compact-next")
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_journey_next),
                            contentDescription = null,
                            modifier = Modifier.size(24.dp)
                        )
                    }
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
                            "At ${
                                currentStop?.let {
                                    destinationLabel(it.destination, players, playerGroups)
                                }.orEmpty()
                            } · stop ${run.currentStopIndex + 1} of ${run.stops.size}",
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
                            val label = destinationLabel(stop.destination, players, playerGroups)
                            val isCurrent = index == run.currentStopIndex
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(
                                        if (!isCurrent && run.isEnabled) {
                                            Modifier.clickable(
                                                enabled = !state.isBusy,
                                                onClick = { journeyCoordinator.selectStop(index) }
                                            ).semantics {
                                                contentDescription = "Move playback to $label"
                                            }
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    if (isCurrent) "●" else "○",
                                    color = if (isCurrent) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    "${index + 1}. $label",
                                    modifier = Modifier.weight(1f).padding(start = 10.dp),
                                    color = if (isCurrent) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            TextButton(
                                onClick = journeyCoordinator::previous,
                                enabled = run.isEnabled && previousStop != null && !state.isBusy
                            ) {
                                Text(
                                    "Previous · ${previousStop?.let {
                                        destinationLabel(it.destination, players, playerGroups)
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
