package com.ryanmorrisroe.lyriamp.data.receiver

const val ONKYO_EISCP_DRIVER_ID = "onkyo_eiscp"

data class ReceiverProfile(
    val id: String,
    val name: String,
    val driverId: String,
    val host: String,
    val port: Int? = null
) {
    init {
        require(id.isNotBlank()) { "Receiver ID cannot be blank." }
        require(name.isNotBlank()) { "Receiver name cannot be blank." }
        require(driverId.isNotBlank()) { "Receiver driver cannot be blank." }
        require(host.isNotBlank()) { "Receiver address cannot be blank." }
        require(port == null || port in 1..65535) { "Receiver port is invalid." }
    }
}

data class ReceiverInput(
    val id: String,
    val displayName: String
) {
    init {
        require(id.isNotBlank()) { "Receiver input identifier cannot be blank." }
        require(displayName.isNotBlank()) { "Receiver input name cannot be blank." }
    }
}

data class PlayerReceiverAssignment(
    val endpointKey: String,
    val playerId: String,
    val receiverId: String,
    val input: ReceiverInput
) {
    init {
        require(endpointKey.isNotBlank()) { "Server endpoint cannot be blank." }
        require(playerId.isNotBlank()) { "Player ID cannot be blank." }
        require(receiverId.isNotBlank()) { "Receiver ID cannot be blank." }
    }
}

enum class ReceiverPowerState {
    ON,
    STANDBY
}

data class ReceiverProbeResult(
    val powerState: ReceiverPowerState,
    val availableInputs: List<ReceiverInput> = emptyList(),
    val selectedInputId: String? = null
)

data class ReceiverDriverOption(
    val id: String,
    val displayName: String,
    val setupGuidance: String = "",
    val inputGuidance: String = ""
)

interface ReceiverController {
    val driverId: String
    val displayName: String get() = driverId
    val setupGuidance: String get() = ""
    val inputGuidance: String get() = ""
    val defaultPort: Int?

    suspend fun probe(receiver: ReceiverProfile): ReceiverProbeResult
    fun inputSuggestions(receiver: ReceiverProfile): List<ReceiverInput> = emptyList()
    suspend fun powerState(receiver: ReceiverProfile): ReceiverPowerState
    suspend fun powerOn(receiver: ReceiverProfile)
    suspend fun powerOff(receiver: ReceiverProfile)
    suspend fun selectedInput(receiver: ReceiverProfile): String?
    suspend fun selectInput(receiver: ReceiverProfile, inputId: String)
}

class ReceiverControllerRegistry(controllers: List<ReceiverController>) {
    private val controllersById = controllers.associateBy(ReceiverController::driverId)

    init {
        require(controllersById.size == controllers.size) {
            "Receiver driver IDs must be unique."
        }
        require(controllersById.keys.all(String::isNotBlank)) {
            "Receiver driver IDs cannot be blank."
        }
        require(controllersById.values.all { it.displayName.isNotBlank() }) {
            "Receiver driver display names cannot be blank."
        }
    }

    fun find(driverId: String): ReceiverController? = controllersById[driverId]

    fun require(driverId: String): ReceiverController =
        find(driverId) ?: throw UnsupportedReceiverDriverException()

    fun supportedDriverIds(): Set<String> = controllersById.keys

    fun supportedDrivers(): List<ReceiverDriverOption> =
        controllersById.values
            .map { controller ->
                ReceiverDriverOption(
                    id = controller.driverId,
                    displayName = controller.displayName,
                    setupGuidance = controller.setupGuidance,
                    inputGuidance = controller.inputGuidance
                )
            }
            .sortedBy(ReceiverDriverOption::displayName)

    fun inputSuggestions(receiver: ReceiverProfile): List<ReceiverInput> =
        find(receiver.driverId)?.inputSuggestions(receiver).orEmpty()
}

class UnsupportedReceiverDriverException :
    IllegalStateException("This receiver type is not supported.")
