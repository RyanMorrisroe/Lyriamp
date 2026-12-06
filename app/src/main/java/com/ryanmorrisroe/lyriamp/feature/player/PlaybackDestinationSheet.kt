package com.ryanmorrisroe.lyriamp.feature.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ryanmorrisroe.lyriamp.data.lms.LmsPlayer
import com.ryanmorrisroe.lyriamp.feature.connection.ConnectionUiState
import com.ryanmorrisroe.lyriamp.feature.connection.playerStatusSubtitle

private enum class PlaybackDestinationMode {
    MOVE,
    MULTIROOM
}
private sealed interface PlaybackDestination {
    data class Player(val id: String, val name: String) : PlaybackDestination
    data class Group(val id: String, val name: String, val playerIds: List<String>) :
        PlaybackDestination
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun PlaybackDestinationSheet(
    state: ConnectionUiState,
    onDismiss: () -> Unit,
    onMoveToPlayer: (String) -> Unit,
    onMoveToGroup: (String) -> Unit,
    onUpdateMultiroom: (List<String>) -> Unit
) {
    var mode by remember { mutableStateOf(PlaybackDestinationMode.MOVE) }
    var selectedDestination by remember { mutableStateOf<PlaybackDestination?>(null) }
    val currentRoomIds = state.selectedPlayerIds.ifEmpty {
        listOfNotNull(state.selectedPlayerId)
    }.toSet()
    var selectedRoomIds by remember(
        state.activeConnection,
        state.selectedPlayerId,
        state.selectedPlayerIds
    ) {
        mutableStateOf(currentRoomIds)
    }
    val isBusy = state.isTransferringPlayback || state.isApplyingPlayerSelection
    val connectedIds = state.players.filter(LmsPlayer::connected).map(LmsPlayer::id).toSet()
    val currentLeaderName = state.players
        .firstOrNull { it.id == state.selectedPlayerId }
        ?.name
        ?: "Current player"
    val currentGroupNames = state.selectedPlayerIds
        .mapNotNull { id -> state.players.firstOrNull { it.id == id }?.name }
    val currentGroupName = currentGroupNames
        .ifEmpty { listOf(currentLeaderName) }
        .joinToString(" + ")
    val trackLabel = state.playerStatus?.let { status ->
        listOfNotNull(status.title, status.artist).joinToString(" · ")
    }?.takeIf(String::isNotBlank) ?: "Current playback"

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .padding(bottom = 12.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Playback destination", style = MaterialTheme.typography.titleLarge)
                        Text(
                            trackLabel,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.semantics {
                            role = Role.Button
                            contentDescription = "Close destination sheet"
                        }
                    ) {
                        Text("×", style = MaterialTheme.typography.headlineSmall)
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = mode == PlaybackDestinationMode.MOVE,
                        onClick = {
                            mode = PlaybackDestinationMode.MOVE
                            selectedDestination = null
                        },
                        label = { Text("Move playback") },
                        modifier = Modifier.testTag("playback-transfer-move-tab")
                    )
                    FilterChip(
                        selected = mode == PlaybackDestinationMode.MULTIROOM,
                        onClick = {
                            mode = PlaybackDestinationMode.MULTIROOM
                            selectedDestination = null
                        },
                        label = { Text("Multiroom") },
                        modifier = Modifier.testTag("playback-transfer-multiroom-tab")
                    )
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            if (mode == PlaybackDestinationMode.MOVE) {
                                "Playing in $currentGroupName"
                            } else {
                                "Multiroom group: $currentGroupName"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            if (mode == PlaybackDestinationMode.MOVE) {
                                "$currentLeaderName leads"
                            } else {
                                "$currentLeaderName remains the leader when possible"
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (mode == PlaybackDestinationMode.MOVE) {
                    Text("Players", style = MaterialTheme.typography.labelLarge)
                    state.players.forEach { player ->
                        val destination = PlaybackDestination.Player(player.id, player.name)
                        DestinationRadioRow(
                            title = player.name,
                            subtitle = playerStatusSubtitle(
                                player,
                                state.playerStatusesById[player.id],
                                player.id in state.playerStatusErrorIds
                            ),
                            selected = selectedDestination == destination,
                            enabled = player.connected && !isBusy,
                            onClick = { selectedDestination = destination }
                        )
                    }
                    Text("Saved player groups", style = MaterialTheme.typography.labelLarge)
                    if (state.playerGroups.isEmpty()) {
                        Text(
                            "No saved groups yet.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else {
                        state.playerGroups.forEach { group ->
                            val availableIds = group.playerIds.filter(connectedIds::contains)
                            val destination = PlaybackDestination.Group(
                                id = group.id,
                                name = group.name,
                                playerIds = availableIds
                            )
                            val subtitle = if (availableIds.size == group.playerIds.size) {
                                "${availableIds.size} players · Preset unchanged"
                            } else {
                                "${availableIds.size} of ${group.playerIds.size} connected"
                            }
                            DestinationRadioRow(
                                title = group.name,
                                subtitle = subtitle,
                                selected = selectedDestination == destination,
                                enabled = availableIds.isNotEmpty() && !isBusy,
                                onClick = { selectedDestination = destination }
                            )
                        }
                    }
                } else {
                    val multiroomPlayers = state.players.filter {
                        it.connected || it.id in selectedRoomIds
                    }
                    if (multiroomPlayers.isEmpty()) {
                        Text(
                            "No connected rooms are available.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        multiroomPlayers.forEach { player ->
                            val checked = player.id in selectedRoomIds
                            DestinationCheckboxRow(
                                title = player.name,
                                subtitle = playerStatusSubtitle(
                                    player,
                                    state.playerStatusesById[player.id],
                                    player.id in state.playerStatusErrorIds
                                ),
                                checked = checked,
                                enabled = !isBusy && player.connected &&
                                    (!checked || selectedRoomIds.size > 1),
                                onCheckedChange = { checked ->
                                    selectedRoomIds = if (checked) {
                                        selectedRoomIds + player.id
                                    } else {
                                        selectedRoomIds - player.id
                                    }
                                }
                            )
                        }
                        Text(
                            "Removed rooms will stop playing. Keep at least one room in the group.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                state.playbackTransferErrorMessage?.let {
                    Text(
                        it,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Button(
                    onClick = {
                        if (mode == PlaybackDestinationMode.MULTIROOM) {
                            onUpdateMultiroom(selectedRoomIds.toList())
                        } else {
                            when (val destination = selectedDestination) {
                                is PlaybackDestination.Player -> onMoveToPlayer(destination.id)
                                is PlaybackDestination.Group -> onMoveToGroup(destination.id)
                                null -> Unit
                            }
                        }
                    },
                    enabled = !isBusy && when (mode) {
                        PlaybackDestinationMode.MOVE -> selectedDestination != null
                        PlaybackDestinationMode.MULTIROOM ->
                            selectedRoomIds.isNotEmpty() && selectedRoomIds != currentRoomIds
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("playback-transfer-action")
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.padding(end = 10.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                    }
                    Text(
                        when {
                            isBusy -> if (mode == PlaybackDestinationMode.MOVE) {
                                "Moving playback..."
                            } else {
                                "Updating multiroom..."
                            }
                            mode == PlaybackDestinationMode.MULTIROOM ->
                                "Update multiroom (${selectedRoomIds.size})"
                            selectedDestination is PlaybackDestination.Player ->
                                "Move playback to ${(selectedDestination as PlaybackDestination.Player).name}"
                            selectedDestination is PlaybackDestination.Group ->
                                "Move playback to ${(selectedDestination as PlaybackDestination.Group).name}"
                            else -> "Choose a destination"
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun DestinationRadioRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { role = Role.RadioButton }
            .clickable(enabled = enabled, onClick = onClick)
            .testTag("playback-destination-$title"),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(selected = selected, onClick = null, enabled = enabled)
            Spacer(Modifier.width(8.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(title, style = MaterialTheme.typography.bodyMedium)
                Text(
                    subtitle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun DestinationCheckboxRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .testTag("playback-multiroom-room-$title"),
        shape = RoundedCornerShape(12.dp),
        color = if (checked) MaterialTheme.colorScheme.secondaryContainer
        else MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
            Spacer(Modifier.width(8.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(title, style = MaterialTheme.typography.bodyMedium)
                Text(
                    subtitle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
