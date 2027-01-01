package com.ryanmorrisroe.lyriamp.data.receiver

import com.ryanmorrisroe.lyriamp.data.lms.ActivePlayerSelectionOrigin
import com.ryanmorrisroe.lyriamp.data.lms.LmsActivePlayer
import com.ryanmorrisroe.lyriamp.data.lms.LmsActivePlayerStore
import com.ryanmorrisroe.lyriamp.data.lms.LmsServerConnection
import com.ryanmorrisroe.lyriamp.data.persistence.ReceiverRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReceiverHandoffCoordinatorTest {
    @Test
    fun restoreDoesNotWakeReceiverButManualActionDoes() = runTest {
        val repository = FakeReceiverRepository()
        repository.saveReceiver(profile("amp-a"))
        repository.assignPlayer(assignment("player-a", "amp-a", "10"))
        val controller = FakeReceiverController()
        val store = LmsActivePlayerStore()
        val coordinator = coordinator(store, repository, controller, backgroundScope)

        store.select(activePlayer("player-a", ActivePlayerSelectionOrigin.RESTORE))
        runCurrent()

        assertTrue(controller.commands.isEmpty())
        assertTrue(repository.owned.isEmpty())

        coordinator.activateCurrentDestination()
        runCurrent()

        assertEquals(
            listOf("amp-a:power-on", "amp-a:input-10"),
            controller.commands
        )
        assertEquals(setOf("amp-a"), repository.owned)
    }

    @Test
    fun switchesGroupReceiversAndOnlyPowersDownDepartedOwnedReceiver() = runTest {
        val repository = FakeReceiverRepository()
        listOf("amp-a", "amp-b", "amp-c").forEach { repository.saveReceiver(profile(it)) }
        repository.assignPlayer(assignment("player-a", "amp-a", "10"))
        repository.assignPlayer(assignment("player-b", "amp-b", "11"))
        repository.assignPlayer(assignment("player-c", "amp-c", "12"))
        val controller = FakeReceiverController()
        val store = LmsActivePlayerStore()
        coordinator(store, repository, controller, backgroundScope)

        store.select(activePlayer("player-a"))
        runCurrent()
        controller.commands.clear()

        store.select(
            activePlayer(
                playerId = "player-b",
                selectedPlayerIds = listOf("player-b", "player-c")
            )
        )
        runCurrent()

        assertEquals(
            listOf(
                "amp-b:power-on",
                "amp-b:input-11",
                "amp-c:power-on",
                "amp-c:input-12",
                "amp-a:power-off"
            ),
            controller.commands
        )
        assertEquals(setOf("amp-b", "amp-c"), repository.owned)
        assertEquals("player-b", store.activePlayer.value?.playerId)
    }

    @Test
    fun leavesReceiverOnIfLyriampDidNotPowerItOnAndClearsOwnedReceiverOnClear() = runTest {
        val repository = FakeReceiverRepository()
        repository.saveReceiver(profile("amp-a"))
        repository.saveReceiver(profile("amp-b"))
        repository.assignPlayer(assignment("player-a", "amp-a", "10"))
        repository.assignPlayer(assignment("player-b", "amp-b", "11"))
        val controller = FakeReceiverController(
            initialStates = mapOf("amp-a" to ReceiverPowerState.ON)
        )
        val store = LmsActivePlayerStore()
        coordinator(store, repository, controller, backgroundScope)

        store.select(activePlayer("player-a"))
        runCurrent()
        assertTrue(repository.owned.isEmpty())
        store.select(activePlayer("player-b"))
        runCurrent()

        assertFalse(controller.commands.contains("amp-a:power-off"))
        assertEquals(ReceiverPowerState.ON, controller.states["amp-a"])
        assertEquals(setOf("amp-b"), repository.owned)

        store.clear()
        runCurrent()
        assertEquals(ReceiverPowerState.STANDBY, controller.states["amp-b"])
        assertTrue(repository.owned.isEmpty())
    }

    @Test
    fun unassigningAnOwnedReceiverFromTheCurrentRestoredPlayerPowersItDown() = runTest {
        val repository = FakeReceiverRepository()
        repository.saveReceiver(profile("amp-a"))
        repository.assignPlayer(assignment("player-a", "amp-a", "10"))
        val controller = FakeReceiverController()
        val store = LmsActivePlayerStore()
        val coordinator = coordinator(store, repository, controller, backgroundScope)
        store.select(activePlayer("player-a", ActivePlayerSelectionOrigin.RESTORE))
        runCurrent()
        coordinator.activateCurrentDestination()
        runCurrent()

        coordinator.unassignPlayer(ENDPOINT, "player-a")

        assertEquals(ReceiverPowerState.STANDBY, controller.states["amp-a"])
        assertTrue(repository.owned.isEmpty())
        assertTrue(repository.assignments.isEmpty())
    }

    @Test
    fun reportsReceiverFailureWithoutUndoingLmsSelection() = runTest {
        val repository = FakeReceiverRepository()
        repository.saveReceiver(profile("amp-a"))
        repository.assignPlayer(assignment("player-a", "amp-a", "10"))
        val controller = FakeReceiverController(failPowerOn = true)
        val store = LmsActivePlayerStore()
        val coordinator = coordinator(store, repository, controller, backgroundScope)

        store.select(activePlayer("player-a"))
        runCurrent()

        assertEquals("player-a", store.activePlayer.value?.playerId)
        assertFalse(coordinator.state.value.isBusy)
        assertEquals(
            "Could not prepare a receiver. Check its address, network connection, and Network Standby.",
            coordinator.state.value.errorMessage
        )
        assertTrue(repository.owned.isEmpty())
    }

    @Test
    fun restoresOriginalInputWhenLeavingAnAlreadyOnReceiver() = runTest {
        val repository = FakeReceiverRepository()
        repository.saveReceiver(profile("amp-a"))
        repository.assignPlayer(assignment("player-a", "amp-a", "10"))
        val controller = FakeReceiverController(
            initialStates = mapOf("amp-a" to ReceiverPowerState.ON),
            initialInputs = mapOf("amp-a" to "05")
        )
        val store = LmsActivePlayerStore()
        coordinator(store, repository, controller, backgroundScope)

        store.select(activePlayer("player-a"))
        runCurrent()
        assertEquals(mapOf("amp-a" to "05"), repository.inputSnapshots)

        store.select(activePlayer("player-b"))
        runCurrent()

        assertEquals(listOf("amp-a:input-10", "amp-a:input-05"), controller.commands)
        assertEquals("05", controller.inputState["amp-a"])
        assertTrue(repository.inputSnapshots.isEmpty())
        assertEquals(ReceiverPowerState.ON, controller.states["amp-a"])
    }

    @Test
    fun preservesFirstOriginalInputAcrossRepeatedActivation() = runTest {
        val repository = FakeReceiverRepository()
        repository.saveReceiver(profile("amp-a"))
        repository.assignPlayer(assignment("player-a", "amp-a", "10"))
        val controller = FakeReceiverController(
            initialStates = mapOf("amp-a" to ReceiverPowerState.ON),
            initialInputs = mapOf("amp-a" to "05")
        )
        val store = LmsActivePlayerStore()
        val coordinator = coordinator(store, repository, controller, backgroundScope)

        store.select(activePlayer("player-a"))
        runCurrent()
        coordinator.activateCurrentDestination()
        runCurrent()
        store.select(activePlayer("player-b"))
        runCurrent()

        assertEquals(listOf("amp-a:input-10", "amp-a:input-10", "amp-a:input-05"), controller.commands)
        assertEquals("05", controller.inputState["amp-a"])
    }

    @Test
    fun proceedsWithoutUiFailureWhenOriginalInputCannotBeRead() = runTest {
        val repository = FakeReceiverRepository()
        repository.saveReceiver(profile("amp-a"))
        repository.assignPlayer(assignment("player-a", "amp-a", "10"))
        val controller = FakeReceiverController(
            initialStates = mapOf("amp-a" to ReceiverPowerState.ON),
            failInputQuery = true
        )
        val store = LmsActivePlayerStore()
        val coordinator = coordinator(store, repository, controller, backgroundScope)

        store.select(activePlayer("player-a"))
        runCurrent()

        assertEquals(listOf("amp-a:input-10"), controller.commands)
        assertTrue(repository.inputSnapshots.isEmpty())
        assertEquals(null, coordinator.state.value.errorMessage)
        assertFalse(coordinator.state.value.isBusy)
    }

    @Test
    fun restoresOriginalInputWhenCurrentReceiverIsUnassigned() = runTest {
        val repository = FakeReceiverRepository()
        repository.saveReceiver(profile("amp-a"))
        repository.assignPlayer(assignment("player-a", "amp-a", "10"))
        val controller = FakeReceiverController(
            initialStates = mapOf("amp-a" to ReceiverPowerState.ON),
            initialInputs = mapOf("amp-a" to "05")
        )
        val store = LmsActivePlayerStore()
        val coordinator = coordinator(store, repository, controller, backgroundScope)
        store.select(activePlayer("player-a", ActivePlayerSelectionOrigin.RESTORE))
        runCurrent()
        coordinator.activateCurrentDestination()
        runCurrent()

        coordinator.unassignPlayer(ENDPOINT, "player-a")

        assertEquals(listOf("amp-a:input-10", "amp-a:input-05"), controller.commands)
        assertEquals("05", controller.inputState["amp-a"])
        assertTrue(repository.inputSnapshots.isEmpty())
        assertEquals(ReceiverPowerState.ON, controller.states["amp-a"])
    }

    @Test
    fun retainsOriginalInputSnapshotIfRestorationFails() = runTest {
        val repository = FakeReceiverRepository()
        repository.saveReceiver(profile("amp-a"))
        repository.assignPlayer(assignment("player-a", "amp-a", "10"))
        val controller = FakeReceiverController(
            initialStates = mapOf("amp-a" to ReceiverPowerState.ON),
            initialInputs = mapOf("amp-a" to "05"),
            failingInputIds = setOf("05")
        )
        val store = LmsActivePlayerStore()
        val coordinator = coordinator(store, repository, controller, backgroundScope)
        store.select(activePlayer("player-a"))
        runCurrent()

        store.select(activePlayer("player-b"))
        runCurrent()

        assertEquals(mapOf("amp-a" to "05"), repository.inputSnapshots)
        assertEquals(
            "Lyriamp could not restore the receiver's previous input.",
            coordinator.state.value.errorMessage
        )
    }

    @Test
    fun refreshesPowerStateForTheRestoredDestination() = runTest {
        val repository = FakeReceiverRepository()
        repository.saveReceiver(profile("amp-a"))
        repository.assignPlayer(assignment("player-a", "amp-a", "10"))
        val controller = FakeReceiverController(
            initialStates = mapOf("amp-a" to ReceiverPowerState.ON)
        )
        val store = LmsActivePlayerStore()
        val coordinator = coordinator(store, repository, controller, backgroundScope)
        store.select(activePlayer("player-a", ActivePlayerSelectionOrigin.RESTORE))
        runCurrent()

        coordinator.refreshCurrentDestinationPowerStates()
        runCurrent()

        assertEquals(
            mapOf("amp-a" to ReceiverPowerState.ON),
            coordinator.state.value.receiverPowerStates
        )
        assertTrue(controller.commands.isEmpty())
    }

    @Test
    fun storeQueuesEveryChangedSelectionAndIgnoresNoOpUpdates() = runTest {
        val store = LmsActivePlayerStore()
        val received = mutableListOf<String?>()
        val collector = backgroundScope.launch {
            store.selectionTransitions.collect { received += it.current?.playerId }
        }
        store.select(activePlayer("player-a"))
        store.select(activePlayer("player-a"))
        store.select(activePlayer("player-b"))
        store.clear()
        runCurrent()

        assertEquals(listOf("player-a", "player-b", null), received)
        collector.cancel()
    }

    private fun coordinator(
        store: LmsActivePlayerStore,
        repository: FakeReceiverRepository,
        controller: FakeReceiverController,
        scope: kotlinx.coroutines.CoroutineScope
    ) = ReceiverHandoffCoordinator(
        activePlayerStore = store,
        receiverRepository = repository,
        controllerRegistry = ReceiverControllerRegistry(listOf(controller)),
        scope = scope,
        powerStateTimeoutMillis = 1_000,
        powerStatePollMillis = 1
    )

    private class FakeReceiverRepository : ReceiverRepository {
        private val receiverState = MutableStateFlow<List<ReceiverProfile>>(emptyList())
        private val assignmentState = MutableStateFlow<List<PlayerReceiverAssignment>>(emptyList())
        private val ownershipState = MutableStateFlow<Set<String>>(emptySet())
        private val inputSnapshotState = MutableStateFlow<Map<String, String>>(emptyMap())
        val owned: Set<String> get() = ownershipState.value
        val assignments: List<PlayerReceiverAssignment> get() = assignmentState.value
        val inputSnapshots: Map<String, String> get() = inputSnapshotState.value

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
            receiverState.value = receiverState.value.filterNot { it.id == receiver.id } + receiver
            return receiver
        }

        override suspend fun removeReceiver(receiverId: String) {
            receiverState.value = receiverState.value.filterNot { it.id == receiverId }
            assignmentState.value = assignmentState.value.filterNot { it.receiverId == receiverId }
            ownershipState.value -= receiverId
            inputSnapshotState.value -= receiverId
        }

        override suspend fun assignPlayer(assignment: PlayerReceiverAssignment) {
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

    private class FakeReceiverController(
        initialStates: Map<String, ReceiverPowerState> = emptyMap(),
        private val failPowerOn: Boolean = false,
        initialInputs: Map<String, String> = emptyMap(),
        private val failInputQuery: Boolean = false,
        private val failingInputIds: Set<String> = emptySet()
    ) : ReceiverController {
        override val driverId = TEST_DRIVER_ID
        override val defaultPort: Int? = null
        val states = initialStates.toMutableMap()
        val commands = mutableListOf<String>()
        private val inputs = initialInputs.toMutableMap()
        val inputState: Map<String, String> get() = inputs.toMap()

        override suspend fun probe(receiver: ReceiverProfile) =
            ReceiverProbeResult(powerState(receiver))

        override suspend fun powerState(receiver: ReceiverProfile): ReceiverPowerState =
            states[receiver.id] ?: ReceiverPowerState.STANDBY

        override suspend fun powerOn(receiver: ReceiverProfile) {
            commands += "${receiver.id}:power-on"
            if (failPowerOn) throw ReceiverControlException("Device refused command.")
            states[receiver.id] = ReceiverPowerState.ON
        }

        override suspend fun powerOff(receiver: ReceiverProfile) {
            commands += "${receiver.id}:power-off"
            states[receiver.id] = ReceiverPowerState.STANDBY
        }

        override suspend fun selectedInput(receiver: ReceiverProfile): String? {
            if (failInputQuery) throw ReceiverControlException("Input query failed.")
            return inputs[receiver.id]
        }

        override suspend fun selectInput(receiver: ReceiverProfile, inputId: String) {
            commands += "${receiver.id}:input-$inputId"
            if (inputId in failingInputIds) {
                throw ReceiverControlException("Input selection failed.")
            }
            inputs[receiver.id] = inputId
        }
    }

    private fun profile(id: String) = ReceiverProfile(
        id = id,
        name = id,
        driverId = TEST_DRIVER_ID,
        host = "$id.local"
    )

    private fun assignment(playerId: String, receiverId: String, inputId: String) =
        PlayerReceiverAssignment(
            endpointKey = ENDPOINT,
            playerId = playerId,
            receiverId = receiverId,
            input = ReceiverInput(inputId, "Input $inputId")
        )

    private fun activePlayer(
        playerId: String,
        origin: ActivePlayerSelectionOrigin = ActivePlayerSelectionOrigin.USER,
        selectedPlayerIds: List<String> = listOf(playerId)
    ) = LmsActivePlayer(
        connection = LmsServerConnection("lms.local"),
        playerId = playerId,
        playerName = playerId,
        selectedPlayerIds = selectedPlayerIds,
        selectionOrigin = origin
    )

    private companion object {
        const val TEST_DRIVER_ID = "test.receiver"
        const val ENDPOINT = "http://lms.local:9000"
    }
}
