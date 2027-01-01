package com.ryanmorrisroe.lyriamp.data.receiver

import com.ryanmorrisroe.lyriamp.data.lms.ActivePlayerSelectionOrigin
import com.ryanmorrisroe.lyriamp.data.lms.LmsActivePlayer
import com.ryanmorrisroe.lyriamp.data.lms.LmsActivePlayerStore
import com.ryanmorrisroe.lyriamp.data.lms.LmsActivePlayerTransition
import com.ryanmorrisroe.lyriamp.data.lms.endpointKey
import com.ryanmorrisroe.lyriamp.data.persistence.ReceiverRepository
import com.ryanmorrisroe.lyriamp.logging.AppLog
import com.ryanmorrisroe.lyriamp.logging.AppLogTags
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout

data class ReceiverHandoffState(
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val revision: Long = 0,
    val receiverPowerStates: Map<String, ReceiverPowerState> = emptyMap()
)

class ReceiverHandoffCoordinator(
    private val activePlayerStore: LmsActivePlayerStore,
    private val receiverRepository: ReceiverRepository,
    private val controllerRegistry: ReceiverControllerRegistry,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val powerStateTimeoutMillis: Long = POWER_STATE_TIMEOUT_MILLIS,
    private val powerStatePollMillis: Long = POWER_STATE_POLL_MILLIS
) {
    private val operationMutex = Mutex()
    private val mutableState = MutableStateFlow(ReceiverHandoffState())
    val state = mutableState.asStateFlow()
    private val transitionJob: Job = scope.launch {
        activePlayerStore.selectionTransitions.collect { transition ->
            operationMutex.withLock { handleTransition(transition) }
        }
    }

    fun activateCurrentDestination() {
        val activePlayer = activePlayerStore.activePlayer.value
        if (activePlayer == null) {
            setError("Choose a player before controlling its receiver.")
            return
        }
        scope.launch {
            operationMutex.withLock {
                beginOperation()
                try {
                    val assignments = assignmentsFor(activePlayer)
                    if (assignments.isEmpty()) {
                        setError("No receiver is assigned to this destination.")
                        return@withLock
                    }
                    val failures = prepareReceivers(assignments, activePlayer)
                    finishOperation(
                        failures = failures,
                        successMessage = "Receiver input ready.",
                        failureMessage = PREPARE_FAILURE_MESSAGE
                    )
                } catch (exception: CancellationException) {
                    throw exception
                } catch (exception: Exception) {
                    logFailure("receiver.manual_control_failed", exception)
                    setError(PREPARE_FAILURE_MESSAGE)
                }
            }
        }
    }

    fun refreshCurrentDestinationPowerStates() {
        val expectedSelection = activePlayerStore.activePlayer.value ?: return
        scope.launch {
            operationMutex.withLock {
                try {
                    val assignments = assignmentsFor(expectedSelection)
                    val receivers = receiverRepository.observeReceivers()
                        .first()
                        .associateBy(ReceiverProfile::id)
                    assignments.distinctBy(PlayerReceiverAssignment::receiverId).forEach {
                        assignment ->
                        if (!isCurrentSelection(expectedSelection)) return@forEach
                        val receiver = receivers[assignment.receiverId]
                        if (receiver == null) {
                            updatePowerState(assignment.receiverId, null)
                            logFailure(
                                "receiver.profile_missing",
                                ReceiverConfigurationException()
                            )
                            return@forEach
                        }
                        try {
                            val state = controllerRegistry.require(receiver.driverId)
                                .powerState(receiver)
                            updatePowerState(receiver.id, state)
                        } catch (exception: CancellationException) {
                            throw exception
                        } catch (exception: Exception) {
                            updatePowerState(receiver.id, null)
                            logFailure("receiver.power_status_refresh_failed", exception)
                        }
                    }
                } catch (exception: CancellationException) {
                    throw exception
                } catch (exception: Exception) {
                    logFailure("receiver.power_status_refresh_failed", exception)
                }
            }
        }
    }

    suspend fun removeReceiver(receiverId: String) {
        operationMutex.withLock {
            beginOperation()
            try {
                val receiver = receiverRepository.observeReceivers().first()
                    .firstOrNull { it.id == receiverId }
                val previousInput = receiverRepository.observeInputSnapshots()
                    .first()[receiverId]
                if (receiver != null && previousInput != null &&
                    !restoreSavedInput(receiver, previousInput)
                ) {
                    setError(RESTORE_INPUT_FAILURE_MESSAGE)
                    return@withLock
                }
                if (receiverRepository.observeOwnedReceiverIds().first().contains(receiverId) &&
                    receiver != null
                ) {
                    val controller = controllerRegistry.require(receiver.driverId)
                    val powerState = controller.powerState(receiver)
                    updatePowerState(receiver.id, powerState)
                    if (powerState != ReceiverPowerState.STANDBY) {
                        controller.powerOff(receiver)
                        awaitPowerState(controller, receiver, ReceiverPowerState.STANDBY)
                    }
                    updatePowerState(receiver.id, ReceiverPowerState.STANDBY)
                    receiverRepository.clearPowerOwnership(receiverId)
                }
                receiverRepository.removeReceiver(receiverId)
                finishOperation(0, "Receiver removed.", PREPARE_FAILURE_MESSAGE)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                logFailure("receiver.remove_failed", exception)
                setError(SHUTDOWN_FAILURE_MESSAGE)
            }
        }
    }

    suspend fun assignPlayer(assignment: PlayerReceiverAssignment) {
        operationMutex.withLock {
            receiverRepository.assignPlayer(assignment)
            reconcileAfterAssignmentChange()
        }
    }

    suspend fun unassignPlayer(endpointKey: String, playerId: String) {
        operationMutex.withLock {
            receiverRepository.unassignPlayer(endpointKey, playerId)
            reconcileAfterAssignmentChange()
        }
    }

    private suspend fun handleTransition(transition: LmsActivePlayerTransition) {
        if (transition.current?.selectionOrigin == ActivePlayerSelectionOrigin.RESTORE) return
        if (activePlayerStore.activePlayer.value != transition.current) return
        if (transition.previous == null && transition.current == null) return
        beginOperation()
        try {
            val newAssignments = transition.current?.let { assignmentsFor(it) }.orEmpty()
            val failures = prepareReceivers(newAssignments, transition.current)
            val targetReceiverIds = newAssignments.map(PlayerReceiverAssignment::receiverId).toSet()
            val ownedReceiverIds = receiverRepository.observeOwnedReceiverIds().first()
            val snapshotReceiverIds = receiverRepository.observeInputSnapshots().first().keys
            val departedReceiverIds =
                (ownedReceiverIds + snapshotReceiverIds) - targetReceiverIds
            val restoreFailures = restorePreviousInputs(
                departedReceiverIds,
                transition.current
            )
            val shutdownFailures = powerDownOwnedReceivers(
                departedReceiverIds - restoreFailures,
                transition.current
            )
            val totalFailures = failures + restoreFailures.size + shutdownFailures
            finishOperation(
                failures = totalFailures,
                successMessage = null,
                failureMessage = when {
                    restoreFailures.isNotEmpty() && failures == 0 && shutdownFailures == 0 ->
                        RESTORE_INPUT_FAILURE_MESSAGE
                    shutdownFailures > 0 && failures == 0 && restoreFailures.isEmpty() ->
                        SHUTDOWN_FAILURE_MESSAGE
                    else -> PREPARE_FAILURE_MESSAGE
                }
            )
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            logFailure("receiver.handoff_failed", exception)
            setError(PREPARE_FAILURE_MESSAGE)
        }
    }

    private suspend fun reconcileAfterAssignmentChange() {
        val current = activePlayerStore.activePlayer.value
        if (current != null && current.selectionOrigin != ActivePlayerSelectionOrigin.RESTORE) {
            handleTransition(LmsActivePlayerTransition(current, current))
            return
        }
        beginOperation()
        try {
            val selectedReceiverIds = current?.let { assignmentsFor(it) }
                ?.map(PlayerReceiverAssignment::receiverId)
                ?.toSet()
                .orEmpty()
            val ownedReceiverIds = receiverRepository.observeOwnedReceiverIds().first()
            val snapshotReceiverIds = receiverRepository.observeInputSnapshots().first().keys
            val departedReceiverIds = (ownedReceiverIds + snapshotReceiverIds) -
                selectedReceiverIds
            val restoreFailures = restorePreviousInputs(
                departedReceiverIds,
                current
            )
            val shutdownFailures = powerDownOwnedReceivers(
                departedReceiverIds - restoreFailures,
                current
            )
            val failures = restoreFailures.size + shutdownFailures
            finishOperation(
                failures = failures,
                successMessage = null,
                failureMessage = when {
                    restoreFailures.isNotEmpty() && shutdownFailures == 0 ->
                        RESTORE_INPUT_FAILURE_MESSAGE
                    shutdownFailures > 0 && restoreFailures.isEmpty() ->
                        SHUTDOWN_FAILURE_MESSAGE
                    else -> PREPARE_FAILURE_MESSAGE
                }
            )
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            logFailure("receiver.assignment_reconcile_failed", exception)
            setError(SHUTDOWN_FAILURE_MESSAGE)
        }
    }

    private suspend fun prepareReceivers(
        assignments: List<PlayerReceiverAssignment>,
        expectedSelection: LmsActivePlayer?
    ): Int {
        if (assignments.isEmpty()) return 0
        val receivers = receiverRepository.observeReceivers().first().associateBy(ReceiverProfile::id)
        var failures = 0
        assignments.distinctBy(PlayerReceiverAssignment::receiverId).forEach { assignment ->
            if (!isCurrentSelection(expectedSelection)) return@forEach
            val receiver = receivers[assignment.receiverId]
            if (receiver == null) {
                failures++
                logFailure("receiver.profile_missing", ReceiverConfigurationException())
                return@forEach
            }
            try {
                val controller = controllerRegistry.require(receiver.driverId)
                AppLog.debug(AppLogTags.RECEIVER, "receiver.power_state_query")
                val powerState = controller.powerState(receiver)
                updatePowerState(receiver.id, powerState)
                if (powerState == ReceiverPowerState.STANDBY) {
                    AppLog.debug(AppLogTags.RECEIVER, "receiver.power_on_requested")
                    controller.powerOn(receiver)
                    awaitPowerState(controller, receiver, ReceiverPowerState.ON)
                    receiverRepository.markPoweredOnByLyriamp(receiver.id)
                    updatePowerState(receiver.id, ReceiverPowerState.ON)
                    AppLog.debug(AppLogTags.RECEIVER, "receiver.power_on_confirmed")
                } else if (
                    !receiverRepository.observeOwnedReceiverIds().first().contains(receiver.id)
                ) {
                    capturePreviousInput(receiver, controller, assignment.input.id)
                }
                if (!isCurrentSelection(expectedSelection)) return@forEach
                AppLog.debug(AppLogTags.RECEIVER, "receiver.input_selection_requested")
                controller.selectInput(receiver, assignment.input.id)
                AppLog.debug(AppLogTags.RECEIVER, "receiver.input_selected")
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                updatePowerState(receiver.id, null)
                failures++
                logFailure("receiver.prepare_failed", exception)
            }
        }
        return failures
    }

    private suspend fun capturePreviousInput(
        receiver: ReceiverProfile,
        controller: ReceiverController,
        assignedInputId: String
    ) {
        if (receiver.id in receiverRepository.observeInputSnapshots().first()) return
        try {
            val previousInput = controller.selectedInput(receiver)
                ?.takeIf(String::isNotBlank)
            if (previousInput == null) {
                AppLog.warning(AppLogTags.RECEIVER, "receiver.input_snapshot_unavailable")
            } else if (previousInput != assignedInputId) {
                receiverRepository.saveInputSnapshot(receiver.id, previousInput)
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            AppLog.warning(
                AppLogTags.RECEIVER,
                "receiver.input_snapshot_unavailable",
                exception
            )
        }
    }

    private suspend fun restorePreviousInputs(
        receiverIds: Set<String>,
        expectedSelection: LmsActivePlayer?
    ): Set<String> {
        if (receiverIds.isEmpty()) return emptySet()
        val inputSnapshots = receiverRepository.observeInputSnapshots().first()
        val receivers = receiverRepository.observeReceivers().first()
            .associateBy(ReceiverProfile::id)
        val failedReceiverIds = mutableSetOf<String>()
        receiverIds.forEach { receiverId ->
            if (!isCurrentSelection(expectedSelection) ||
                isReceiverInCurrentSelection(receiverId)
            ) {
                return@forEach
            }
            val previousInput = inputSnapshots[receiverId] ?: return@forEach
            val receiver = receivers[receiverId]
            if (receiver == null) {
                failedReceiverIds += receiverId
                logFailure("receiver.profile_missing", ReceiverConfigurationException())
                return@forEach
            }
            if (!restoreSavedInput(receiver, previousInput)) {
                failedReceiverIds += receiverId
            }
        }
        return failedReceiverIds
    }

    private suspend fun restoreSavedInput(
        receiver: ReceiverProfile,
        inputId: String
    ): Boolean {
        return try {
            controllerRegistry.require(receiver.driverId).selectInput(receiver, inputId)
            receiverRepository.clearInputSnapshot(receiver.id)
            AppLog.debug(AppLogTags.RECEIVER, "receiver.previous_input_restored")
            true
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            logFailure("receiver.previous_input_restore_failed", exception)
            false
        }
    }

    private suspend fun powerDownOwnedReceivers(
        receiverIds: Set<String>,
        expectedSelection: LmsActivePlayer?
    ): Int {
        if (receiverIds.isEmpty()) return 0
        val receivers = receiverRepository.observeReceivers().first().associateBy(ReceiverProfile::id)
        val ownedIds = receiverRepository.observeOwnedReceiverIds().first()
        var failures = 0
        receiverIds.filter(ownedIds::contains).forEach { receiverId ->
            if (isReceiverInCurrentSelection(receiverId)) return@forEach
            val receiver = receivers[receiverId] ?: return@forEach
            try {
                val controller = controllerRegistry.require(receiver.driverId)
                val powerState = controller.powerState(receiver)
                updatePowerState(receiver.id, powerState)
                if (powerState != ReceiverPowerState.STANDBY) {
                    AppLog.debug(AppLogTags.RECEIVER, "receiver.owned_standby_requested")
                    controller.powerOff(receiver)
                    awaitPowerState(controller, receiver, ReceiverPowerState.STANDBY)
                }
                receiverRepository.clearPowerOwnership(receiverId)
                updatePowerState(receiver.id, ReceiverPowerState.STANDBY)
                AppLog.debug(AppLogTags.RECEIVER, "receiver.owned_standby_completed")
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                updatePowerState(receiver.id, null)
                failures++
                logFailure("receiver.owned_standby_failed", exception)
            }
            if (!isCurrentSelection(expectedSelection)) return@forEach
        }
        return failures
    }

    private suspend fun awaitPowerState(
        controller: ReceiverController,
        receiver: ReceiverProfile,
        expectedState: ReceiverPowerState
    ) {
        try {
            withTimeout(powerStateTimeoutMillis) {
                while (controller.powerState(receiver) != expectedState) {
                    delay(powerStatePollMillis)
                }
            }
        } catch (exception: TimeoutCancellationException) {
            throw ReceiverControlException("The receiver did not reach the requested power state.")
        }
    }

    private suspend fun assignmentsFor(
        player: LmsActivePlayer
    ): List<PlayerReceiverAssignment> {
        val endpointKey = player.connection.endpointKey()
        val selectedIds = player.selectedPlayerIds.toSet()
        return receiverRepository.observeAssignments(endpointKey).first()
            .filter { it.playerId in selectedIds }
    }

    private suspend fun isReceiverInCurrentSelection(receiverId: String): Boolean {
        val current = activePlayerStore.activePlayer.value ?: return false
        return assignmentsFor(current).any { it.receiverId == receiverId }
    }

    private fun isCurrentSelection(expectedSelection: LmsActivePlayer?): Boolean =
        activePlayerStore.activePlayer.value == expectedSelection

    private fun updatePowerState(receiverId: String, powerState: ReceiverPowerState?) {
        mutableState.update { current ->
            current.copy(
                receiverPowerStates = if (powerState == null) {
                    current.receiverPowerStates - receiverId
                } else {
                    current.receiverPowerStates + (receiverId to powerState)
                }
            )
        }
    }

    private fun beginOperation() {
        mutableState.update { current -> current.copy(
            isBusy = true,
            statusMessage = null,
            errorMessage = null,
            revision = current.revision + 1
        ) }
        AppLog.debug(AppLogTags.RECEIVER, "receiver.handoff_started")
    }

    private fun finishOperation(
        failures: Int,
        successMessage: String?,
        failureMessage: String
    ) {
        mutableState.update { current -> current.copy(
            isBusy = false,
            statusMessage = if (failures == 0) successMessage else null,
            errorMessage = if (failures > 0) failureMessage else null,
            revision = current.revision + 1
        ) }
    }

    private fun setError(message: String) {
        mutableState.update { current ->
            current.copy(
                isBusy = false,
                errorMessage = message,
                revision = current.revision + 1
            )
        }
    }

    private fun logFailure(event: String, exception: Exception) {
        AppLog.warning(AppLogTags.RECEIVER, event, exception)
    }

    private companion object {
        const val POWER_STATE_TIMEOUT_MILLIS = 6_000L
        const val POWER_STATE_POLL_MILLIS = 300L
        const val PREPARE_FAILURE_MESSAGE =
            "Could not prepare a receiver. Check its address, network connection, and Network Standby."
        const val SHUTDOWN_FAILURE_MESSAGE =
            "Lyriamp could not turn off a receiver it powered on; it may remain on."
        const val RESTORE_INPUT_FAILURE_MESSAGE =
            "Lyriamp could not restore the receiver's previous input."
    }
}

class ReceiverConfigurationException :
    IllegalStateException("A receiver assignment could not be resolved.")
