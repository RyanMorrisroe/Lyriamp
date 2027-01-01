package com.ryanmorrisroe.lyriamp.data.persistence

import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.okio.OkioStorage
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferencesSerializer
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.ryanmorrisroe.lyriamp.data.receiver.ONKYO_EISCP_DRIVER_ID
import com.ryanmorrisroe.lyriamp.data.receiver.PlayerReceiverAssignment
import com.ryanmorrisroe.lyriamp.data.receiver.ReceiverInput
import com.ryanmorrisroe.lyriamp.data.receiver.ReceiverProfile
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okio.FileSystem
import okio.Path.Companion.toPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DataStoreReceiverRepositoryTest {
    @Test
    fun persistsProfilesAssignmentsAndPowerOwnershipAcrossRepositoryRecreation() = runTest {
        val directory = Files.createTempDirectory("lyriamp-receivers").toFile()
        val firstScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        var secondScope: CoroutineScope? = null
        try {
            val repository = DataStoreReceiverRepository(dataStore(directory, firstScope))
            val saved = repository.saveReceiver(receiver.copy(name = "  Living Room  ", host = " 192.168.1.45 "))
            val assignment = PlayerReceiverAssignment(
                endpointKey = "http://lms.local:9000",
                playerId = "living-room",
                receiverId = saved.id,
                input = ReceiverInput("10", "BD/DVD")
            )
            repository.assignPlayer(assignment)
            repository.markPoweredOnByLyriamp(saved.id)
            repository.saveInputSnapshot(saved.id, "05")

            assertEquals("Living Room", saved.name)
            assertEquals("192.168.1.45", saved.host)
            assertEquals(listOf(assignment.copy(receiverId = saved.id)), repository.observeAssignments(
                "http://lms.local:9000"
            ).first())
            assertEquals(setOf(saved.id), repository.observeOwnedReceiverIds().first())
            assertEquals(mapOf(saved.id to "05"), repository.observeInputSnapshots().first())

            firstScope.cancel()
            val reopenedScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            secondScope = reopenedScope
            val reopened = DataStoreReceiverRepository(dataStore(directory, reopenedScope))
            assertEquals(listOf(saved), reopened.observeReceivers().first())
            assertEquals(setOf(saved.id), reopened.observeOwnedReceiverIds().first())
            assertEquals(mapOf(saved.id to "05"), reopened.observeInputSnapshots().first())
            assertEquals(
                listOf(assignment),
                reopened.observeAssignments("http://lms.local:9000").first()
            )

            reopened.clearPowerOwnership(saved.id)
            reopened.clearInputSnapshot(saved.id)
            reopened.unassignPlayer(assignment.endpointKey, assignment.playerId)
            assertTrue(reopened.observeOwnedReceiverIds().first().isEmpty())
            assertTrue(reopened.observeInputSnapshots().first().isEmpty())
            assertTrue(reopened.observeAssignments(assignment.endpointKey).first().isEmpty())
        } finally {
            firstScope.cancel()
            secondScope?.cancel()
            directory.deleteRecursively()
        }
    }

    @Test
    fun rejectsDuplicateReceiverAddressAndEnforcesOneAssignmentPerReceiver() = runTest {
        val directory = Files.createTempDirectory("lyriamp-receivers-unique").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val repository = DataStoreReceiverRepository(dataStore(directory, scope))
            repository.saveReceiver(receiver)
            var duplicateAddressRejected = false
            try {
                repository.saveReceiver(receiver.copy(id = "other", name = "Duplicate"))
            } catch (_: IllegalArgumentException) {
                duplicateAddressRejected = true
            }
            assertTrue(duplicateAddressRejected)
            repository.saveReceiver(receiver.copy(id = "office", name = "Office", host = "192.168.1.72"))
            repository.assignPlayer(assignment(receiverId = receiver.id))
            var duplicateAssignmentRejected = false
            try {
                repository.assignPlayer(
                    assignment(
                        endpointKey = "https://other:9000",
                        playerId = "office",
                        receiverId = receiver.id
                    )
                )
            } catch (_: IllegalArgumentException) {
                duplicateAssignmentRejected = true
            }
            assertTrue(duplicateAssignmentRejected)

            assertEquals(
                listOf(assignment(receiverId = receiver.id)),
                repository.observeAssignments("http://lms.local:9000").first()
            )
        } finally {
            scope.cancel()
            directory.deleteRecursively()
        }
    }

    @Test
    fun removingReceiverCleansItsAssignmentsAndPowerOwnership() = runTest {
        val directory = Files.createTempDirectory("lyriamp-receivers-remove").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val repository = DataStoreReceiverRepository(dataStore(directory, scope))
            repository.saveReceiver(receiver)
            repository.assignPlayer(assignment(receiverId = receiver.id))
            repository.markPoweredOnByLyriamp(receiver.id)
            repository.saveInputSnapshot(receiver.id, "05")

            repository.removeReceiver(receiver.id)

            assertTrue(repository.observeReceivers().first().isEmpty())
            assertTrue(repository.observeAssignments("http://lms.local:9000").first().isEmpty())
            assertTrue(repository.observeOwnedReceiverIds().first().isEmpty())
            assertTrue(repository.observeInputSnapshots().first().isEmpty())
            assertFalse(repository.observeReceivers().first().any { it.id == receiver.id })
        } finally {
            scope.cancel()
            directory.deleteRecursively()
        }
    }

    @Test
    fun readsVersionOneReceiverDataWithoutInputSnapshots() = runTest {
        val directory = Files.createTempDirectory("lyriamp-receivers-v1").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store = dataStore(directory, scope)
            store.edit { preferences ->
                preferences[stringPreferencesKey("receiver_repository_v1")] =
                    """{"version":1,"receivers":[{"id":"legacy","name":"Legacy","driverId":"onkyo_eiscp","host":"192.0.2.20"}],"assignments":[],"ownedReceiverIds":[]}"""
            }
            val repository = DataStoreReceiverRepository(store)

            assertEquals(emptyMap<String, String>(), repository.observeInputSnapshots().first())
            repository.saveInputSnapshot("legacy", "05")
            assertEquals(mapOf("legacy" to "05"), repository.observeInputSnapshots().first())
        } finally {
            scope.cancel()
            directory.deleteRecursively()
        }
    }

    private fun dataStore(directory: File, scope: CoroutineScope): DataStore<Preferences> =
        DataStoreFactory.create(
            storage = OkioStorage(
                fileSystem = FileSystem.SYSTEM,
                serializer = PreferencesSerializer,
                producePath = {
                    File(directory, "receivers.preferences_pb").absolutePath.toPath()
                }
            ),
            scope = scope
        )

    private fun assignment(
        endpointKey: String = "http://lms.local:9000",
        playerId: String = "living-room",
        receiverId: String
    ) = PlayerReceiverAssignment(
        endpointKey = endpointKey,
        playerId = playerId,
        receiverId = receiverId,
        input = ReceiverInput("10", "BD/DVD")
    )

    private companion object {
        val receiver = ReceiverProfile(
            id = "living-room-receiver",
            name = "Living Room",
            driverId = ONKYO_EISCP_DRIVER_ID,
            host = "192.168.1.45"
        )
    }
}
