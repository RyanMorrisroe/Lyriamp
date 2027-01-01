@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.ryanmorrisroe.lyriamp.feature.receiver

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ryanmorrisroe.lyriamp.data.lms.LmsPlayer
import com.ryanmorrisroe.lyriamp.data.receiver.PlayerReceiverAssignment
import com.ryanmorrisroe.lyriamp.data.receiver.ReceiverDriverOption
import com.ryanmorrisroe.lyriamp.data.receiver.ReceiverProfile
import com.ryanmorrisroe.lyriamp.ui.glyph.BackArrowIcon

@Composable
fun ReceiverManagementScreen(
    viewModel: ReceiverManagementViewModel,
    endpointKey: String?,
    players: List<LmsPlayer>,
    onBack: () -> Unit,
    onAssignReceiver: (playerId: String?, receiverId: String?) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(endpointKey) { viewModel.observeEndpoint(endpointKey) }
    var editingReceiver by remember { mutableStateOf<ReceiverProfile?>(null) }
    var isCreatingReceiver by remember { mutableStateOf(false) }
    var receiverToRemove by remember { mutableStateOf<ReceiverProfile?>(null) }

    LaunchedEffect(state.statusMessage) {
        if (state.statusMessage == "Receiver saved.") {
            editingReceiver = null
            isCreatingReceiver = false
        }
        if (state.statusMessage == "Receiver removed.") receiverToRemove = null
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Receivers") },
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Saved receivers", style = MaterialTheme.typography.titleMedium)
            Text(
                "Receivers are set up separately, then assigned to an LMS player.",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (state.receivers.isEmpty()) {
                Text("No receivers saved yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            state.receivers.forEach { receiver ->
                val assignment = state.allAssignments.firstOrNull {
                    it.receiverId == receiver.id
                }
                val assignmentLabel = when {
                    assignment == null -> "Not assigned"
                    assignment.endpointKey == endpointKey -> {
                        val playerName = players.firstOrNull { it.id == assignment.playerId }?.name
                        "Assigned to ${playerName ?: "a player"}"
                    }
                    else -> "Assigned on another server"
                }
                ListItem(
                    headlineContent = { Text(receiver.name) },
                    supportingContent = {
                        Column {
                            Text("${receiver.host} · ${receiver.port ?: 60128} · Main zone")
                            Text(assignmentLabel)
                        }
                    },
                    trailingContent = {
                        Column(horizontalAlignment = Alignment.End) {
                            TextButton(
                                onClick = {
                                    viewModel.clearMessages()
                                    editingReceiver = receiver
                                }
                            ) {
                                Text("Edit")
                            }
                            TextButton(
                                enabled = assignment == null && endpointKey != null &&
                                    players.isNotEmpty(),
                                onClick = { onAssignReceiver(null, receiver.id) }
                            ) {
                                Text("Assign")
                            }
                            TextButton(onClick = { receiverToRemove = receiver }) {
                                Text("Remove")
                            }
                        }
                    }
                )
            }
            Button(
                onClick = {
                    viewModel.clearMessages()
                    isCreatingReceiver = true
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("+ Create receiver")
            }
            if (endpointKey == null) {
                Text(
                    "Connect to an LMS server to assign a receiver to a player.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (!isCreatingReceiver && editingReceiver == null && receiverToRemove == null) {
                state.statusMessage?.let {
                    Text(it, color = MaterialTheme.colorScheme.primary)
                }
                state.errorMessage?.let {
                    Text(it, color = MaterialTheme.colorScheme.error)
                }
            }
            state.handoffState.errorMessage?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
            }
            if (state.isBusy) {
                CircularProgressIndicator()
            }
        }
    }

    if (isCreatingReceiver || editingReceiver != null) {
        val currentReceiver = editingReceiver
        ReceiverProfileDialog(
            title = if (currentReceiver == null) "Create receiver" else "Edit receiver",
            initialName = currentReceiver?.name.orEmpty(),
            initialHost = currentReceiver?.host.orEmpty(),
            supportedDrivers = state.supportedDrivers,
            initialDriverId = currentReceiver?.driverId,
            isBusy = state.isBusy,
            errorMessage = state.errorMessage,
            statusMessage = state.statusMessage,
            onDismiss = {
                editingReceiver = null
                isCreatingReceiver = false
                viewModel.clearMessages()
            },
            onProbe = viewModel::probeReceiver,
            onSave = { driverId, name, host ->
                viewModel.saveReceiver(currentReceiver?.id, driverId, name, host)
            }
        )
    }

    receiverToRemove?.let { receiver ->
        AlertDialog(
            onDismissRequest = { receiverToRemove = null },
            title = { Text("Remove ${receiver.name}?") },
            text = {
                Column {
                    Text(
                        "This removes its player assignment. If Lyriamp powered it on, Lyriamp will try to put it in standby first."
                    )
                    state.errorMessage?.let {
                        Text(it, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !state.isBusy,
                    onClick = { viewModel.removeReceiver(receiver.id) }
                ) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { receiverToRemove = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ReceiverProfileDialog(
    title: String,
    initialName: String,
    initialHost: String,
    supportedDrivers: List<ReceiverDriverOption>,
    initialDriverId: String?,
    isBusy: Boolean,
    errorMessage: String?,
    statusMessage: String?,
    onDismiss: () -> Unit,
    onProbe: (String, String, String) -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var name by remember(title, initialName) { mutableStateOf(initialName) }
    var host by remember(title, initialHost) { mutableStateOf(initialHost) }
    var driverId by remember(title, initialDriverId, supportedDrivers) {
        mutableStateOf(initialDriverId ?: supportedDrivers.firstOrNull()?.id.orEmpty())
    }
    val selectedDriver = supportedDrivers.firstOrNull { it.id == driverId }
    val context = LocalContext.current
    val permissionRequired = Build.VERSION.SDK_INT >= 37
    var hasLocalNetworkPermission by remember {
        mutableStateOf(
            !permissionRequired ||
                context.checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var showPermissionRationale by remember { mutableStateOf(false) }
    var pendingProbe by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasLocalNetworkPermission = granted
        val request = pendingProbe
        pendingProbe = null
        if (granted && request != null) onProbe(request.first, request.second, request.third)
    }

    fun requestProbe() {
        if (hasLocalNetworkPermission) {
            onProbe(driverId, name, host)
        } else {
            pendingProbe = Triple(driverId, name, host)
            showPermissionRationale = true
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Receiver type", style = MaterialTheme.typography.labelMedium)
                DropdownChoice(
                    label = selectedDriver?.displayName
                        ?: if (driverId.isBlank()) "Choose receiver type" else "Unsupported receiver type",
                    choices = supportedDrivers.map { it.id to it.displayName },
                    selectedId = driverId,
                    enabled = !isBusy,
                    modifier = Modifier.testTag("receiver-type-dropdown"),
                    onSelect = { driverId = it }
                )
                selectedDriver?.setupGuidance
                    ?.takeIf(String::isNotBlank)
                    ?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Receiver name") },
                    singleLine = true,
                    enabled = !isBusy
                )
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text("Receiver IP address") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    enabled = !isBusy
                )
                selectedDriver?.inputGuidance
                    ?.takeIf(String::isNotBlank)
                    ?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                statusMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isBusy,
                onClick = { onSave(driverId, name, host) }
            ) { Text("Save receiver") }
        },
        dismissButton = {
            Row {
                TextButton(
                    enabled = !isBusy && host.isNotBlank(),
                    onClick = ::requestProbe
                ) { Text(if (isBusy) "Checking..." else "Probe") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )

    if (showPermissionRationale) {
        AlertDialog(
            onDismissRequest = {
                showPermissionRationale = false
                pendingProbe = null
            },
            title = { Text("Allow local-network access") },
            text = {
                Text("Lyriamp needs local-network access to probe this receiver. It will contact only the address you enter.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showPermissionRationale = false
                        permissionLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
                    }
                ) { Text("Continue") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showPermissionRationale = false
                        pendingProbe = null
                    }
                ) { Text("Not now") }
            }
        )
    }
}

@Composable
fun ReceiverAssignmentScreen(
    viewModel: ReceiverManagementViewModel,
    endpointKey: String?,
    players: List<LmsPlayer>,
    initialPlayerId: String?,
    initialReceiverId: String?,
    onBack: () -> Unit,
    onManageReceivers: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(endpointKey) { viewModel.observeEndpoint(endpointKey) }
    var selectedPlayerId by remember(endpointKey, initialPlayerId) {
        mutableStateOf(initialPlayerId ?: players.firstOrNull()?.id)
    }
    var selectedReceiverId by remember(initialReceiverId) {
        mutableStateOf(initialReceiverId)
    }
    var inputId by remember { mutableStateOf("") }
    var inputName by remember { mutableStateOf("") }
    var isCustomInput by remember { mutableStateOf(false) }
    val assignment = state.assignments.firstOrNull {
        it.playerId == selectedPlayerId
    }
    LaunchedEffect(assignment, initialReceiverId) {
        if (assignment != null) {
            selectedReceiverId = assignment.receiverId
            inputId = assignment.input.id
            inputName = assignment.input.displayName
            isCustomInput = viewModel.inputSuggestions(assignment.receiverId)
                .none { it.id == assignment.input.id }
        } else if (selectedReceiverId == null) {
            selectedReceiverId = initialReceiverId
            inputId = ""
            inputName = ""
            isCustomInput = false
        } else {
            inputId = ""
            inputName = ""
            isCustomInput = false
        }
    }
    LaunchedEffect(state.statusMessage) {
        if (state.statusMessage == "Receiver assigned." ||
            state.statusMessage == "Receiver unassigned."
        ) onBack()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Assign receiver") },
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("LMS player", style = MaterialTheme.typography.labelMedium)
            DropdownChoice(
                label = players.firstOrNull { it.id == selectedPlayerId }?.name
                    ?: "Choose player",
                choices = players.map { it.id to it.name },
                selectedId = selectedPlayerId,
                onSelect = { playerId ->
                    if (playerId == selectedPlayerId) return@DropdownChoice
                    selectedPlayerId = playerId
                    inputId = ""
                    inputName = ""
                    isCustomInput = false
                }
            )
            Text("Receiver", style = MaterialTheme.typography.labelMedium)
            val usedReceiverIds = state.allAssignments
                .filterNot {
                    it.endpointKey == endpointKey && it.playerId == selectedPlayerId
                }
                .map(PlayerReceiverAssignment::receiverId)
                .toSet()
            DropdownChoice(
                label = state.receivers.firstOrNull { it.id == selectedReceiverId }?.name
                    ?: "Choose saved receiver",
                choices = state.receivers.map { receiver ->
                    receiver.id to if (receiver.id in usedReceiverIds) {
                        "${receiver.name} · assigned"
                    } else {
                        receiver.name
                    }
                },
                selectedId = selectedReceiverId,
                disabledIds = usedReceiverIds,
                onSelect = { receiverId ->
                    if (receiverId == selectedReceiverId) return@DropdownChoice
                    selectedReceiverId = receiverId
                    inputId = ""
                    inputName = ""
                    isCustomInput = false
                }
            )
            Text("Main zone · only zone supported in v1", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Input source", style = MaterialTheme.typography.labelMedium)
            val inputSuggestions = selectedReceiverId
                ?.let(viewModel::inputSuggestions)
                .orEmpty()
            val selectedSuggestion = inputSuggestions.firstOrNull {
                it.id == inputId && !isCustomInput
            }
            DropdownChoice(
                label = selectedSuggestion?.let { "${it.displayName} · ${it.id}" }
                    ?: if (isCustomInput) "Custom input code" else "Choose an input source",
                choices = inputSuggestions.map { it.id to "${it.displayName} · ${it.id}" } +
                    (CUSTOM_INPUT_OPTION_ID to "Custom input code"),
                selectedId = if (isCustomInput) CUSTOM_INPUT_OPTION_ID else selectedSuggestion?.id,
                onSelect = { selectedId ->
                    if (selectedId == CUSTOM_INPUT_OPTION_ID) {
                        isCustomInput = true
                        inputId = ""
                        inputName = ""
                    } else {
                        isCustomInput = false
                        inputId = selectedId
                        inputName = inputSuggestions.first { it.id == selectedId }.displayName
                    }
                }
            )
            if (isCustomInput) {
                OutlinedTextField(
                    value = inputId,
                    onValueChange = { inputId = it.uppercase().take(2) },
                    label = { Text("Custom Onkyo input code") },
                    supportingText = { Text("Enter a two-character hexadecimal code.") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                    singleLine = true,
                    enabled = !state.isBusy,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = inputName,
                    onValueChange = { inputName = it },
                    label = { Text("Input display name") },
                    supportingText = { Text("Shown in player and receiver settings.") },
                    singleLine = true,
                    enabled = !state.isBusy,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Text(
                "Choose a common input code for this model. Available inputs and names vary; use Custom input code if the source is not listed.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
            state.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            state.statusMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
            Button(
                enabled = !state.isBusy && endpointKey != null && selectedPlayerId != null &&
                    selectedReceiverId != null && inputId.length == 2 &&
                    inputId.all { it.isDigit() || it in 'A'..'F' } &&
                    inputName.isNotBlank() && selectedReceiverId !in usedReceiverIds,
                onClick = {
                    val endpoint = endpointKey ?: return@Button
                    val player = selectedPlayerId ?: return@Button
                    val receiver = selectedReceiverId ?: return@Button
                    viewModel.assignPlayer(endpoint, player, receiver, inputId, inputName)
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (assignment == null) "Assign receiver" else "Save assignment")
            }
            if (assignment != null) {
                OutlinedButton(
                    enabled = !state.isBusy && endpointKey != null && selectedPlayerId != null,
                    onClick = {
                        val endpoint = endpointKey ?: return@OutlinedButton
                        val player = selectedPlayerId ?: return@OutlinedButton
                        viewModel.unassignPlayer(endpoint, player)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Remove assignment") }
            }
            OutlinedButton(onClick = onManageReceivers, modifier = Modifier.fillMaxWidth()) {
                Text("Manage receivers")
            }
            if (state.isBusy) CircularProgressIndicator()
            if (state.receivers.isEmpty()) {
                Text("Create a receiver before assigning one.")
            }
        }
    }
}

private const val CUSTOM_INPUT_OPTION_ID = "__custom_input__"

@Composable
private fun DropdownChoice(
    label: String,
    choices: List<Pair<String, String>>,
    selectedId: String?,
    disabledIds: Set<String> = emptySet(),
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onSelect: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        OutlinedButton(
            onClick = { expanded = true },
            enabled = enabled && choices.isNotEmpty(),
            modifier = modifier.fillMaxWidth()
        ) { Text(label) }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            choices.forEach { (id, name) ->
                DropdownMenuItem(
                    text = { Text(name) },
                    enabled = id !in disabledIds,
                    onClick = {
                        onSelect(id)
                        expanded = false
                    }
                )
            }
        }
    }
}
