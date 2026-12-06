package com.ryanmorrisroe.lyriamp.data.lms

sealed interface JourneyDestination {
    data class Player(val playerId: String) : JourneyDestination {
        init {
            require(playerId.isNotBlank()) { "Player ID cannot be blank." }
        }
    }

    data class SavedGroup(val groupId: String) : JourneyDestination {
        init {
            require(groupId.isNotBlank()) { "Player group ID cannot be blank." }
        }
    }
}

data class JourneyStop(
    val id: String,
    val destination: JourneyDestination
) {
    init {
        require(id.isNotBlank()) { "Journey stop ID cannot be blank." }
    }
}

data class JourneyPreset(
    val id: String,
    val endpointKey: String,
    val name: String,
    val stops: List<JourneyStop>
) {
    init {
        require(id.isNotBlank()) { "Journey ID cannot be blank." }
        require(endpointKey.isNotBlank()) { "Server endpoint cannot be blank." }
        require(name.isNotBlank()) { "Journey name cannot be blank." }
        require(stops.size >= 2) { "A journey must contain at least two stops." }
        require(stops.map(JourneyStop::id).distinct().size == stops.size) {
            "Journey stop IDs cannot be duplicated."
        }
    }
}

data class ActiveJourneyRun(
    val endpointKey: String,
    val presetId: String,
    val presetName: String,
    val stops: List<JourneyStop>,
    val currentStopIndex: Int,
    val isEnabled: Boolean
) {
    init {
        require(endpointKey.isNotBlank()) { "Server endpoint cannot be blank." }
        require(presetId.isNotBlank()) { "Journey ID cannot be blank." }
        require(presetName.isNotBlank()) { "Journey name cannot be blank." }
        require(stops.isNotEmpty()) { "An active journey must contain at least one stop." }
        require(currentStopIndex in stops.indices) {
            "Current journey stop must be inside the route."
        }
    }
}

data class JourneyEndpointState(
    val presets: List<JourneyPreset> = emptyList(),
    val activeRun: ActiveJourneyRun? = null
) {
    val enabledJourney: ActiveJourneyRun?
        get() = activeRun?.takeIf(ActiveJourneyRun::isEnabled)
}

fun LmsActivePlayer.journeyDestination(): JourneyDestination? =
    selectedGroupId?.let(JourneyDestination::SavedGroup)
        ?: selectedPlayerIds.singleOrNull()?.let(JourneyDestination::Player)
