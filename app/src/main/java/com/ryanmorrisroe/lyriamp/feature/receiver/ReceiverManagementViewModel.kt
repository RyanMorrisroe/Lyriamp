package com.ryanmorrisroe.lyriamp.feature.receiver

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ryanmorrisroe.lyriamp.data.receiver.PlayerReceiverAssignment
import com.ryanmorrisroe.lyriamp.data.receiver.ReceiverControllerRegistry
import com.ryanmorrisroe.lyriamp.data.receiver.ReceiverDriverOption
import com.ryanmorrisroe.lyriamp.data.receiver.ReceiverHandoffCoordinator
import com.ryanmorrisroe.lyriamp.data.receiver.ReceiverHandoffState
import com.ryanmorrisroe.lyriamp.data.receiver.ReceiverInput
import com.ryanmorrisroe.lyriamp.data.receiver.ReceiverProbeResult
import com.ryanmorrisroe.lyriamp.data.receiver.ReceiverProfile
import com.ryanmorrisroe.lyriamp.data.persistence.ReceiverRepository
import com.ryanmorrisroe.lyriamp.logging.AppLog
import com.ryanmorrisroe.lyriamp.logging.AppLogTags
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ReceiverManagementUiState(
    val receivers: List<ReceiverProfile> = emptyList(),
    val supportedDrivers: List<ReceiverDriverOption> = emptyList(),
    val assignments: List<PlayerReceiverAssignment> = emptyList(),
    val allAssignments: List<PlayerReceiverAssignment> = emptyList(),
    val endpointKey: String? = null,
    val isBusy: Boolean = false,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    val probeResult: ReceiverProbeResult? = null,
    val handoffState: ReceiverHandoffState = ReceiverHandoffState()
)

class ReceiverManagementViewModel(
    private val receiverRepository: ReceiverRepository,
    private val controllerRegistry: ReceiverControllerRegistry,
    private val handoffCoordinator: ReceiverHandoffCoordinator
) : ViewModel() {
    private val mutableUiState = MutableStateFlow(
        ReceiverManagementUiState(supportedDrivers = controllerRegistry.supportedDrivers())
    )
    val uiState = mutableUiState.asStateFlow()
    private var assignmentsJob: Job? = null

    init {
        viewModelScope.launch {
            receiverRepository.observeReceivers().collect { receivers ->
                mutableUiState.update { it.copy(receivers = receivers) }
            }
        }
        viewModelScope.launch {
            receiverRepository.observeAllAssignments().collect { assignments ->
                mutableUiState.update { it.copy(allAssignments = assignments) }
            }
        }
        viewModelScope.launch {
            handoffCoordinator.state.collect { handoffState ->
                mutableUiState.update { it.copy(handoffState = handoffState) }
            }
        }
    }

    fun observeEndpoint(endpointKey: String?) {
        if (mutableUiState.value.endpointKey == endpointKey) return
        assignmentsJob?.cancel()
        mutableUiState.update {
            it.copy(endpointKey = endpointKey, assignments = emptyList())
        }
        if (endpointKey == null) return
        assignmentsJob = viewModelScope.launch {
            receiverRepository.observeAssignments(endpointKey).collect { assignments ->
                mutableUiState.update { state ->
                    if (state.endpointKey == endpointKey) state.copy(assignments = assignments)
                    else state
                }
            }
        }
    }

    fun clearMessages() {
        mutableUiState.update { it.copy(errorMessage = null, statusMessage = null) }
    }

    fun inputSuggestions(receiverId: String): List<ReceiverInput> {
        val receiver = mutableUiState.value.receivers.firstOrNull { it.id == receiverId }
            ?: return emptyList()
        return controllerRegistry.inputSuggestions(receiver)
    }

    fun probeReceiver(driverId: String, name: String, host: String) {
        clearMessages()
        mutableUiState.update { it.copy(isBusy = true, probeResult = null) }
        if (controllerRegistry.find(driverId) == null) {
            mutableUiState.update {
                it.copy(isBusy = false, errorMessage = "Choose a supported receiver type.")
            }
            return
        }
        viewModelScope.launch {
            try {
                val receiver = ReceiverProfile(
                    id = "probe",
                    name = name.trim().ifBlank { "Receiver" },
                    driverId = driverId,
                    host = host
                )
                val result = controllerRegistry.require(receiver.driverId).probe(receiver)
                mutableUiState.update {
                    it.copy(
                        isBusy = false,
                        probeResult = result,
                        statusMessage =
                            "Receiver reached. Use the selected type's guidance when assigning an input."
                    )
                }
                AppLog.debug(AppLogTags.RECEIVER, "receiver.probe_succeeded")
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                AppLog.warning(AppLogTags.RECEIVER, "receiver.probe_failed", exception)
                mutableUiState.update {
                    it.copy(
                        isBusy = false,
                        errorMessage =
                            "Could not reach the receiver. Check its address, local-network access, and Network Standby."
                    )
                }
            }
        }
    }

    fun saveReceiver(receiverId: String?, driverId: String, name: String, host: String) {
        clearMessages()
        mutableUiState.update { it.copy(isBusy = true) }
        if (controllerRegistry.find(driverId) == null) {
            mutableUiState.update {
                it.copy(isBusy = false, errorMessage = "Choose a supported receiver type.")
            }
            return
        }
        viewModelScope.launch {
            try {
                receiverRepository.saveReceiver(
                    ReceiverProfile(
                        id = receiverId ?: UUID.randomUUID().toString(),
                        name = name.trim(),
                        driverId = driverId,
                        host = host.trim()
                    )
                )
                mutableUiState.update {
                    it.copy(isBusy = false, statusMessage = "Receiver saved.")
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                AppLog.warning(AppLogTags.RECEIVER, "receiver.profile_save_failed", exception)
                mutableUiState.update {
                    it.copy(
                        isBusy = false,
                        errorMessage = exception.message?.takeIf {
                            it == "A receiver with this address already exists."
                        } ?: "Could not save this receiver."
                    )
                }
            }
        }
    }

    fun assignPlayer(
        endpointKey: String,
        playerId: String,
        receiverId: String,
        inputId: String,
        inputName: String
    ) {
        clearMessages()
        mutableUiState.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            try {
                handoffCoordinator.assignPlayer(
                    PlayerReceiverAssignment(
                        endpointKey = endpointKey,
                        playerId = playerId,
                        receiverId = receiverId,
                        input = ReceiverInput(inputId.trim(), inputName.trim())
                    )
                )
                mutableUiState.update {
                    it.copy(isBusy = false, statusMessage = "Receiver assigned.")
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                AppLog.warning(AppLogTags.RECEIVER, "receiver.assignment_failed", exception)
                mutableUiState.update {
                    it.copy(
                        isBusy = false,
                        errorMessage = exception.message?.takeIf {
                            it == "This receiver is assigned to another player. Remove that assignment first." ||
                                it == "Choose a saved receiver."
                        } ?: "Could not assign this receiver."
                    )
                }
            }
        }
    }

    fun unassignPlayer(endpointKey: String, playerId: String) {
        clearMessages()
        mutableUiState.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            try {
                handoffCoordinator.unassignPlayer(endpointKey, playerId)
                mutableUiState.update {
                    it.copy(isBusy = false, statusMessage = "Receiver unassigned.")
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                AppLog.warning(AppLogTags.RECEIVER, "receiver.unassignment_failed", exception)
                mutableUiState.update {
                    it.copy(isBusy = false, errorMessage = "Could not unassign this receiver.")
                }
            }
        }
    }

    fun removeReceiver(receiverId: String) {
        clearMessages()
        mutableUiState.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            handoffCoordinator.removeReceiver(receiverId)
            val handoffState = handoffCoordinator.state.value
            mutableUiState.update {
                it.copy(
                    isBusy = false,
                    statusMessage = handoffState.statusMessage,
                    errorMessage = handoffState.errorMessage
                )
            }
        }
    }

    class Factory(
        private val receiverRepository: ReceiverRepository,
        private val controllerRegistry: ReceiverControllerRegistry,
        private val handoffCoordinator: ReceiverHandoffCoordinator
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (!modelClass.isAssignableFrom(ReceiverManagementViewModel::class.java)) {
                throw IllegalArgumentException("Unsupported ViewModel: ${modelClass.name}")
            }
            return ReceiverManagementViewModel(
                receiverRepository,
                controllerRegistry,
                handoffCoordinator
            ) as T
        }
    }
}
