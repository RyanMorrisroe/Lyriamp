package com.ryanmorrisroe.lyriamp.data.persistence

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.ryanmorrisroe.lyriamp.data.lms.ActiveJourneyRun
import com.ryanmorrisroe.lyriamp.data.lms.JourneyDestination
import com.ryanmorrisroe.lyriamp.data.lms.JourneyEndpointState
import com.ryanmorrisroe.lyriamp.data.lms.JourneyPreset
import com.ryanmorrisroe.lyriamp.data.lms.JourneyStop
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

interface JourneyRepository {
    fun observeEndpoint(endpointKey: String): Flow<JourneyEndpointState>

    suspend fun savePreset(
        endpointKey: String,
        name: String,
        stops: List<JourneyStop>,
        presetId: String? = null
    ): JourneyPreset

    suspend fun removePreset(endpointKey: String, presetId: String): Boolean

    suspend fun saveActiveRun(endpointKey: String, activeRun: ActiveJourneyRun?)
}

class DataStoreJourneyRepository(
    private val dataStore: DataStore<Preferences>
) : JourneyRepository {
    override fun observeEndpoint(endpointKey: String): Flow<JourneyEndpointState> {
        require(endpointKey.isNotBlank()) { "Server endpoint cannot be blank." }
        return dataStore.data.map { preferences ->
            decode(preferences[JOURNEYS])[endpointKey] ?: JourneyEndpointState()
        }
    }

    override suspend fun savePreset(
        endpointKey: String,
        name: String,
        stops: List<JourneyStop>,
        presetId: String?
    ): JourneyPreset {
        require(endpointKey.isNotBlank()) { "Server endpoint cannot be blank." }
        val trimmedName = name.trim()
        val id = presetId ?: UUID.randomUUID().toString()
        val preset = JourneyPreset(id, endpointKey, trimmedName, stops.toList())
        dataStore.edit { preferences ->
            val endpoints = decode(preferences[JOURNEYS]).toMutableMap()
            val state = endpoints[endpointKey] ?: JourneyEndpointState()
            val existing = state.presets.firstOrNull { it.id == id }
            if (presetId != null && existing == null) {
                throw IllegalStateException("This saved journey no longer exists.")
            }
            endpoints[endpointKey] = state.copy(
                presets = (state.presets.filterNot { it.id == id } + preset)
                    .sortedWith(
                        compareBy<JourneyPreset, String>(String.CASE_INSENSITIVE_ORDER) { it.name }
                            .thenBy { it.id }
                    )
            )
            preferences[JOURNEYS] = encode(endpoints).toString()
        }
        return preset
    }

    override suspend fun removePreset(endpointKey: String, presetId: String): Boolean {
        require(endpointKey.isNotBlank()) { "Server endpoint cannot be blank." }
        require(presetId.isNotBlank()) { "Journey ID cannot be blank." }
        var removed = false
        dataStore.edit { preferences ->
            val endpoints = decode(preferences[JOURNEYS]).toMutableMap()
            val state = endpoints[endpointKey] ?: return@edit
            val remaining = state.presets.filterNot { it.id == presetId }
            removed = remaining.size != state.presets.size
            if (removed) {
                endpoints[endpointKey] = state.copy(presets = remaining)
                preferences[JOURNEYS] = encode(endpoints).toString()
            }
        }
        return removed
    }

    override suspend fun saveActiveRun(endpointKey: String, activeRun: ActiveJourneyRun?) {
        require(endpointKey.isNotBlank()) { "Server endpoint cannot be blank." }
        require(activeRun == null || activeRun.endpointKey == endpointKey) {
            "Active journey must belong to this server endpoint."
        }
        dataStore.edit { preferences ->
            val endpoints = decode(preferences[JOURNEYS]).toMutableMap()
            val state = endpoints[endpointKey] ?: JourneyEndpointState()
            endpoints[endpointKey] = state.copy(activeRun = activeRun)
            preferences[JOURNEYS] = encode(endpoints).toString()
        }
    }

    private fun decode(serialized: String?): Map<String, JourneyEndpointState> {
        if (serialized == null) return emptyMap()
        val root = try {
            Json.parseToJsonElement(serialized).jsonObject
        } catch (exception: SerializationException) {
            throw IllegalStateException("Saved journeys have invalid data.", exception)
        }
        val version = root["version"]?.jsonPrimitive?.intOrNull
            ?: throw IllegalStateException("Saved journeys are missing a data version.")
        if (version != STORAGE_VERSION) {
            throw IllegalStateException("Saved journeys use an unsupported data version.")
        }
        val endpointObject = root["endpoints"]?.jsonObject
            ?: throw IllegalStateException("Saved journeys are missing endpoint data.")
        return endpointObject.mapValues { (endpointKey, value) ->
            val endpoint = value.jsonObject
            val presets = endpoint["presets"]?.jsonArray?.map(::decodePreset).orEmpty()
            val activeRun = endpoint["activeRun"]
                ?.takeUnless { it == JsonNull }
                ?.let { decodeActiveRun(it.jsonObject) }
            if (presets.any { it.endpointKey != endpointKey } ||
                activeRun?.endpointKey?.let { it != endpointKey } == true
            ) {
                throw IllegalStateException("Saved journey endpoint data is inconsistent.")
            }
            JourneyEndpointState(presets, activeRun)
        }
    }

    private fun encode(endpoints: Map<String, JourneyEndpointState>) = buildJsonObject {
        put("version", STORAGE_VERSION)
        put("endpoints", buildJsonObject {
            endpoints.forEach { (endpointKey, state) ->
                put(endpointKey, buildJsonObject {
                    put("presets", buildJsonArray {
                        state.presets.forEach { add(encodePreset(it)) }
                    })
                    if (state.activeRun == null) {
                        put("activeRun", JsonNull)
                    } else {
                        put("activeRun", encodeActiveRun(state.activeRun))
                    }
                })
            }
        })
    }

    private fun encodePreset(preset: JourneyPreset) = buildJsonObject {
        put("id", preset.id)
        put("endpointKey", preset.endpointKey)
        put("name", preset.name)
        put("stops", encodeStops(preset.stops))
    }

    private fun decodePreset(value: kotlinx.serialization.json.JsonElement): JourneyPreset {
        val preset = value.jsonObject
        return JourneyPreset(
            id = preset.requiredString("id"),
            endpointKey = preset.requiredString("endpointKey"),
            name = preset.requiredString("name"),
            stops = decodeStops(preset.requiredArray("stops"))
        )
    }

    private fun encodeActiveRun(run: ActiveJourneyRun) = buildJsonObject {
        put("endpointKey", run.endpointKey)
        put("presetId", run.presetId)
        put("presetName", run.presetName)
        put("stops", encodeStops(run.stops))
        put("currentStopIndex", run.currentStopIndex)
        put("isEnabled", run.isEnabled)
    }

    private fun decodeActiveRun(value: JsonObject): ActiveJourneyRun =
        ActiveJourneyRun(
            endpointKey = value.requiredString("endpointKey"),
            presetId = value.requiredString("presetId"),
            presetName = value.requiredString("presetName"),
            stops = decodeStops(value.requiredArray("stops")),
            currentStopIndex = value["currentStopIndex"]?.jsonPrimitive?.intOrNull
                ?: throw IllegalStateException("Saved journey has no current stop."),
            isEnabled = value["isEnabled"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull()
                ?: throw IllegalStateException("Saved journey has no active mode state.")
        )

    private fun encodeStops(stops: List<JourneyStop>) = buildJsonArray {
        stops.forEach { stop ->
            add(buildJsonObject {
                put("id", stop.id)
                when (val destination = stop.destination) {
                    is JourneyDestination.Player -> {
                        put("type", "player")
                        put("destinationId", destination.playerId)
                    }
                    is JourneyDestination.SavedGroup -> {
                        put("type", "group")
                        put("destinationId", destination.groupId)
                    }
                }
            })
        }
    }

    private fun decodeStops(values: JsonArray): List<JourneyStop> =
        values.map { element ->
            val stop = element.jsonObject
            val destinationId = stop.requiredString("destinationId")
            val destination = when (stop.requiredString("type")) {
                "player" -> JourneyDestination.Player(destinationId)
                "group" -> JourneyDestination.SavedGroup(destinationId)
                else -> throw IllegalStateException("Saved journey has an unknown destination type.")
            }
            JourneyStop(stop.requiredString("id"), destination)
        }

    private fun JsonObject.requiredString(key: String): String =
        this[key]?.takeUnless { it == JsonNull }?.jsonPrimitive?.contentOrNull
            ?: throw IllegalStateException("Saved journey is missing $key.")

    private fun JsonObject.requiredArray(key: String): JsonArray =
        this[key]?.jsonArray ?: throw IllegalStateException("Saved journey is missing $key.")

    private companion object {
        const val STORAGE_VERSION = 1
        val JOURNEYS = stringPreferencesKey("journeys_v1")
    }
}
