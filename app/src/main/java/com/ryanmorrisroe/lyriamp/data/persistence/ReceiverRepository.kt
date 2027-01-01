package com.ryanmorrisroe.lyriamp.data.persistence

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.ryanmorrisroe.lyriamp.data.receiver.PlayerReceiverAssignment
import com.ryanmorrisroe.lyriamp.data.receiver.ReceiverInput
import com.ryanmorrisroe.lyriamp.data.receiver.ReceiverProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

val Context.receiverDataStore: DataStore<Preferences> by preferencesDataStore(name = "receivers")

interface ReceiverRepository {
    fun observeReceivers(): Flow<List<ReceiverProfile>>
    fun observeAllAssignments(): Flow<List<PlayerReceiverAssignment>>
    fun observeAssignments(endpointKey: String): Flow<List<PlayerReceiverAssignment>>
    fun observeOwnedReceiverIds(): Flow<Set<String>>
    fun observeInputSnapshots(): Flow<Map<String, String>>
    suspend fun saveReceiver(receiver: ReceiverProfile): ReceiverProfile
    suspend fun removeReceiver(receiverId: String)
    suspend fun assignPlayer(assignment: PlayerReceiverAssignment)
    suspend fun unassignPlayer(endpointKey: String, playerId: String)
    suspend fun markPoweredOnByLyriamp(receiverId: String)
    suspend fun clearPowerOwnership(receiverId: String)
    suspend fun saveInputSnapshot(receiverId: String, inputId: String)
    suspend fun clearInputSnapshot(receiverId: String)
}

class DataStoreReceiverRepository(
    private val dataStore: DataStore<Preferences>
) : ReceiverRepository {
    override fun observeReceivers(): Flow<List<ReceiverProfile>> =
        dataStore.data.map { decode(it[RECEIVER_DATA]).receivers }

    override fun observeAllAssignments(): Flow<List<PlayerReceiverAssignment>> =
        dataStore.data.map { decode(it[RECEIVER_DATA]).assignments }

    override fun observeAssignments(endpointKey: String): Flow<List<PlayerReceiverAssignment>> {
        require(endpointKey.isNotBlank()) { "Server endpoint cannot be blank." }
        return dataStore.data.map { preferences ->
            decode(preferences[RECEIVER_DATA]).assignments
                .filter { it.endpointKey == endpointKey }
                .sortedWith(compareBy(PlayerReceiverAssignment::playerId))
        }
    }

    override fun observeOwnedReceiverIds(): Flow<Set<String>> =
        dataStore.data.map { decode(it[RECEIVER_DATA]).ownedReceiverIds }

    override fun observeInputSnapshots(): Flow<Map<String, String>> =
        dataStore.data.map { decode(it[RECEIVER_DATA]).inputSnapshots }

    override suspend fun saveReceiver(receiver: ReceiverProfile): ReceiverProfile {
        val normalized = receiver.copy(
            name = receiver.name.trim(),
            driverId = receiver.driverId.trim(),
            host = normalizeReceiverHost(receiver.host)
        )
        var saved: ReceiverProfile? = null
        dataStore.edit { preferences ->
            val current = decode(preferences[RECEIVER_DATA])
            val duplicate = current.receivers.firstOrNull {
                it.id != normalized.id && it.host.equals(normalized.host, ignoreCase = true)
            }
            require(duplicate == null) { "A receiver with this address already exists." }
            require(normalized.driverId.isNotBlank()) { "Receiver driver cannot be blank." }
            val updated = current.copy(
                receivers = (current.receivers.filterNot { it.id == normalized.id } + normalized)
                    .sortedBy(ReceiverProfile::name)
            )
            preferences[RECEIVER_DATA] = encode(updated).toString()
            saved = normalized
        }
        return checkNotNull(saved)
    }

    override suspend fun removeReceiver(receiverId: String) {
        require(receiverId.isNotBlank()) { "Receiver ID cannot be blank." }
        dataStore.edit { preferences ->
            val current = decode(preferences[RECEIVER_DATA])
            preferences[RECEIVER_DATA] = encode(
                current.copy(
                    receivers = current.receivers.filterNot { it.id == receiverId },
                    assignments = current.assignments.filterNot { it.receiverId == receiverId },
                    ownedReceiverIds = current.ownedReceiverIds - receiverId,
                    inputSnapshots = current.inputSnapshots - receiverId
                )
            ).toString()
        }
    }

    override suspend fun assignPlayer(assignment: PlayerReceiverAssignment) {
        dataStore.edit { preferences ->
            val current = decode(preferences[RECEIVER_DATA])
            require(current.receivers.any { it.id == assignment.receiverId }) {
                "Choose a saved receiver."
            }
            val existingForReceiver = current.assignments.firstOrNull {
                it.receiverId == assignment.receiverId &&
                    (it.endpointKey != assignment.endpointKey ||
                        it.playerId != assignment.playerId)
            }
            require(existingForReceiver == null) {
                "This receiver is assigned to another player. Remove that assignment first."
            }
            val updated = current.copy(
                assignments = current.assignments
                    .filterNot {
                        it.endpointKey == assignment.endpointKey &&
                            it.playerId == assignment.playerId
                    } + assignment
            )
            preferences[RECEIVER_DATA] = encode(updated).toString()
        }
    }

    override suspend fun unassignPlayer(endpointKey: String, playerId: String) {
        require(endpointKey.isNotBlank()) { "Server endpoint cannot be blank." }
        require(playerId.isNotBlank()) { "Player ID cannot be blank." }
        dataStore.edit { preferences ->
            val current = decode(preferences[RECEIVER_DATA])
            preferences[RECEIVER_DATA] = encode(
                current.copy(
                    assignments = current.assignments.filterNot {
                        it.endpointKey == endpointKey && it.playerId == playerId
                    }
                )
            ).toString()
        }
    }

    override suspend fun markPoweredOnByLyriamp(receiverId: String) {
        require(receiverId.isNotBlank()) { "Receiver ID cannot be blank." }
        dataStore.edit { preferences ->
            val current = decode(preferences[RECEIVER_DATA])
            require(current.receivers.any { it.id == receiverId }) {
                "The receiver is no longer saved."
            }
            preferences[RECEIVER_DATA] = encode(
                current.copy(ownedReceiverIds = current.ownedReceiverIds + receiverId)
            ).toString()
        }
    }

    override suspend fun clearPowerOwnership(receiverId: String) {
        require(receiverId.isNotBlank()) { "Receiver ID cannot be blank." }
        dataStore.edit { preferences ->
            val current = decode(preferences[RECEIVER_DATA])
            preferences[RECEIVER_DATA] = encode(
                current.copy(ownedReceiverIds = current.ownedReceiverIds - receiverId)
            ).toString()
        }
    }

    override suspend fun saveInputSnapshot(receiverId: String, inputId: String) {
        require(receiverId.isNotBlank()) { "Receiver ID cannot be blank." }
        require(inputId.isNotBlank()) { "Receiver input identifier cannot be blank." }
        dataStore.edit { preferences ->
            val current = decode(preferences[RECEIVER_DATA])
            require(current.receivers.any { it.id == receiverId }) {
                "The receiver is no longer saved."
            }
            preferences[RECEIVER_DATA] = encode(
                current.copy(
                    inputSnapshots = current.inputSnapshots +
                        (receiverId to (current.inputSnapshots[receiverId] ?: inputId))
                )
            ).toString()
        }
    }

    override suspend fun clearInputSnapshot(receiverId: String) {
        require(receiverId.isNotBlank()) { "Receiver ID cannot be blank." }
        dataStore.edit { preferences ->
            val current = decode(preferences[RECEIVER_DATA])
            preferences[RECEIVER_DATA] = encode(
                current.copy(inputSnapshots = current.inputSnapshots - receiverId)
            ).toString()
        }
    }

    private fun decode(serialized: String?): ReceiverRepositorySnapshot {
        if (serialized == null) return ReceiverRepositorySnapshot()
        val root = try {
            Json.parseToJsonElement(serialized).jsonObject
        } catch (exception: SerializationException) {
            throw IllegalStateException("Saved receiver data is invalid.", exception)
        } catch (exception: IllegalArgumentException) {
            throw IllegalStateException("Saved receiver data is invalid.", exception)
        }
        val version = root["version"]?.jsonPrimitive?.intOrNull
            ?: throw IllegalStateException("Saved receiver data has no version.")
        require(version in MIN_SUPPORTED_DATA_VERSION..DATA_VERSION) {
            "Saved receiver data version is unsupported."
        }
        val receivers = root["receivers"]?.jsonArray?.map(::decodeReceiver).orEmpty()
        val assignments = root["assignments"]?.jsonArray?.map(::decodeAssignment).orEmpty()
        val ownedReceiverIds = root["ownedReceiverIds"]?.jsonArray
            ?.map { element ->
                element.jsonPrimitive.contentOrNull
                    ?: throw IllegalStateException("Saved receiver ownership is invalid.")
            }
            ?.toSet()
            .orEmpty()
        val inputSnapshots = root["inputSnapshots"]?.jsonObject?.mapValues { (_, value) ->
            value.jsonPrimitive.contentOrNull
                ?.takeIf(String::isNotBlank)
                ?: throw IllegalStateException("Saved receiver input snapshot is invalid.")
        }.orEmpty()
        require(receivers.map(ReceiverProfile::id).distinct().size == receivers.size) {
            "Saved receiver IDs must be unique."
        }
        require(
            assignments.map { it.endpointKey to it.playerId }.distinct().size ==
                assignments.size
        ) { "Saved player assignments must be unique." }
        require(assignments.map(PlayerReceiverAssignment::receiverId).distinct().size ==
            assignments.size
        ) { "Saved receivers cannot be assigned more than once." }
        require(assignments.all { assignment ->
            receivers.any { receiver -> receiver.id == assignment.receiverId }
        }) { "Saved player assignment references an unknown receiver." }
        require(ownedReceiverIds.all { id -> receivers.any { it.id == id } }) {
            "Saved receiver ownership references an unknown receiver."
        }
        require(inputSnapshots.keys.all { id -> receivers.any { it.id == id } }) {
            "Saved receiver input snapshot references an unknown receiver."
        }
        return ReceiverRepositorySnapshot(
            receivers = receivers,
            assignments = assignments,
            ownedReceiverIds = ownedReceiverIds,
            inputSnapshots = inputSnapshots
        )
    }

    private fun decodeReceiver(element: kotlinx.serialization.json.JsonElement): ReceiverProfile {
        val value = element.jsonObject
        return ReceiverProfile(
            id = value.requiredString("id"),
            name = value.requiredString("name"),
            driverId = value.requiredString("driverId"),
            host = value.requiredString("host"),
            port = value["port"]?.takeUnless { it == JsonNull }?.jsonPrimitive?.intOrNull
        )
    }

    private fun decodeAssignment(element: kotlinx.serialization.json.JsonElement): PlayerReceiverAssignment {
        val value = element.jsonObject
        val input = value["input"]?.jsonObject
            ?: throw IllegalStateException("Saved receiver input is missing.")
        return PlayerReceiverAssignment(
            endpointKey = value.requiredString("endpointKey"),
            playerId = value.requiredString("playerId"),
            receiverId = value.requiredString("receiverId"),
            input = ReceiverInput(
                id = input.requiredString("id"),
                displayName = input.requiredString("displayName")
            )
        )
    }

    private fun JsonObject.requiredString(key: String): String =
        this[key]?.jsonPrimitive?.contentOrNull
            ?.takeIf(String::isNotBlank)
            ?: throw IllegalStateException("Saved receiver data is missing a required field.")

    private fun encode(snapshot: ReceiverRepositorySnapshot) = buildJsonObject {
        put("version", DATA_VERSION)
        put("receivers", buildJsonArray {
            snapshot.receivers.forEach { receiver ->
                add(buildJsonObject {
                    put("id", receiver.id)
                    put("name", receiver.name)
                    put("driverId", receiver.driverId)
                    put("host", receiver.host)
                    receiver.port?.let { put("port", it) }
                })
            }
        })
        put("assignments", buildJsonArray {
            snapshot.assignments.forEach { assignment ->
                add(buildJsonObject {
                    put("endpointKey", assignment.endpointKey)
                    put("playerId", assignment.playerId)
                    put("receiverId", assignment.receiverId)
                    put("input", buildJsonObject {
                        put("id", assignment.input.id)
                        put("displayName", assignment.input.displayName)
                    })
                })
            }
        })
        put("ownedReceiverIds", buildJsonArray {
            snapshot.ownedReceiverIds.sorted().forEach { add(JsonPrimitive(it)) }
        })
        put("inputSnapshots", buildJsonObject {
            snapshot.inputSnapshots.toSortedMap().forEach { (receiverId, inputId) ->
                put(receiverId, inputId)
            }
        })
    }

    private fun normalizeReceiverHost(host: String): String {
        val normalized = host.trim().removePrefix("[").removeSuffix("]")
        require(
            normalized.isNotBlank() && normalized.none(Char::isWhitespace) &&
                "://" !in normalized && '/' !in normalized && '?' !in normalized &&
                '#' !in normalized && '@' !in normalized
        ) { "Enter a receiver IP address or hostname." }
        return normalized
    }

    private data class ReceiverRepositorySnapshot(
        val receivers: List<ReceiverProfile> = emptyList(),
        val assignments: List<PlayerReceiverAssignment> = emptyList(),
        val ownedReceiverIds: Set<String> = emptySet(),
        val inputSnapshots: Map<String, String> = emptyMap()
    )

    private companion object {
        val RECEIVER_DATA = stringPreferencesKey("receiver_repository_v1")
        const val MIN_SUPPORTED_DATA_VERSION = 1
        const val DATA_VERSION = 2
    }
}
