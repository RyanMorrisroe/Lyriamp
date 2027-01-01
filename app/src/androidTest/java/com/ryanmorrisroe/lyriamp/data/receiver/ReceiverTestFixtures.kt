package com.ryanmorrisroe.lyriamp.data.receiver

import com.ryanmorrisroe.lyriamp.data.persistence.ReceiverRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map

internal class FakeReceiverRepository(
    receivers: List<ReceiverProfile> = emptyList(),
    assignments: List<PlayerReceiverAssignment> = emptyList(),
    ownedReceiverIds: Set<String> = emptySet()
) : ReceiverRepository {
    private val receiverState = MutableStateFlow(receivers)
    private val assignmentState = MutableStateFlow(assignments)
    private val ownershipState = MutableStateFlow(ownedReceiverIds)
    private val inputSnapshotState = MutableStateFlow<Map<String, String>>(emptyMap())

    override fun observeReceivers(): Flow<List<ReceiverProfile>> = receiverState.asStateFlow()

    override fun observeAllAssignments(): Flow<List<PlayerReceiverAssignment>> =
        assignmentState.asStateFlow()

    override fun observeAssignments(endpointKey: String): Flow<List<PlayerReceiverAssignment>> =
        assignmentState.asStateFlow().map { assignments ->
            assignments.filter { it.endpointKey == endpointKey }
        }

    override fun observeOwnedReceiverIds(): Flow<Set<String>> = ownershipState.asStateFlow()

    override fun observeInputSnapshots(): Flow<Map<String, String>> =
        inputSnapshotState.asStateFlow()

    override suspend fun saveReceiver(receiver: ReceiverProfile): ReceiverProfile {
        receiverState.value = (receiverState.value.filterNot { it.id == receiver.id } + receiver)
        return receiver
    }

    override suspend fun removeReceiver(receiverId: String) {
        receiverState.value = receiverState.value.filterNot { it.id == receiverId }
        assignmentState.value = assignmentState.value.filterNot {
            it.receiverId == receiverId
        }
        ownershipState.value -= receiverId
        inputSnapshotState.value -= receiverId
    }

    override suspend fun assignPlayer(assignment: PlayerReceiverAssignment) {
        require(receiverState.value.any { it.id == assignment.receiverId })
        require(assignmentState.value.none {
            it.receiverId == assignment.receiverId &&
                (it.endpointKey != assignment.endpointKey || it.playerId != assignment.playerId)
        })
        assignmentState.value = assignmentState.value.filterNot {
            it.endpointKey == assignment.endpointKey && it.playerId == assignment.playerId
        } + assignment
    }

    override suspend fun unassignPlayer(endpointKey: String, playerId: String) {
        assignmentState.value = assignmentState.value.filterNot {
            it.endpointKey == endpointKey && it.playerId == playerId
        }
    }

    override suspend fun markPoweredOnByLyriamp(receiverId: String) {
        ownershipState.value += receiverId
    }

    override suspend fun clearPowerOwnership(receiverId: String) {
        ownershipState.value -= receiverId
    }

    override suspend fun saveInputSnapshot(receiverId: String, inputId: String) {
        inputSnapshotState.value = inputSnapshotState.value +
            (receiverId to (inputSnapshotState.value[receiverId] ?: inputId))
    }

    override suspend fun clearInputSnapshot(receiverId: String) {
        inputSnapshotState.value -= receiverId
    }
}

internal class FakeReceiverController : ReceiverController {
    override val driverId = ONKYO_EISCP_DRIVER_ID
    override val displayName = "Onkyo"
    override val defaultPort = 60128
    val commands = mutableListOf<String>()
    private val states = mutableMapOf<String, ReceiverPowerState>()

    override suspend fun probe(receiver: ReceiverProfile) =
        ReceiverProbeResult(powerState(receiver))

    override fun inputSuggestions(receiver: ReceiverProfile): List<ReceiverInput> =
        OnkyoInputCatalog.suggestions

    override suspend fun powerState(receiver: ReceiverProfile): ReceiverPowerState =
        states[receiver.id] ?: ReceiverPowerState.STANDBY

    override suspend fun powerOn(receiver: ReceiverProfile) {
        commands += "${receiver.id}:power-on"
        states[receiver.id] = ReceiverPowerState.ON
    }

    override suspend fun powerOff(receiver: ReceiverProfile) {
        commands += "${receiver.id}:power-off"
        states[receiver.id] = ReceiverPowerState.STANDBY
    }

    override suspend fun selectedInput(receiver: ReceiverProfile): String? = null

    override suspend fun selectInput(receiver: ReceiverProfile, inputId: String) {
        commands += "${receiver.id}:input-$inputId"
    }
}

internal fun receiverTestProfile(
    id: String = "receiver-a",
    name: String = "Living Room Receiver",
    host: String = "192.0.2.10"
) = ReceiverProfile(
    id = id,
    name = name,
    driverId = ONKYO_EISCP_DRIVER_ID,
    host = host
)

internal fun receiverTestAssignment(
    playerId: String = "player-1",
    receiverId: String = "receiver-a",
    endpointKey: String = "http://lms.local:9000",
    inputId: String = "10"
) = PlayerReceiverAssignment(
    endpointKey = endpointKey,
    playerId = playerId,
    receiverId = receiverId,
    input = ReceiverInput(inputId, "TV")
)
