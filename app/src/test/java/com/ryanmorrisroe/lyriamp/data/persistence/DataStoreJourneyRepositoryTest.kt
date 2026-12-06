package com.ryanmorrisroe.lyriamp.data.persistence

import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.okio.OkioStorage
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferencesSerializer
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.ryanmorrisroe.lyriamp.data.lms.ActiveJourneyRun
import com.ryanmorrisroe.lyriamp.data.lms.JourneyDestination
import com.ryanmorrisroe.lyriamp.data.lms.JourneyStop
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

class DataStoreJourneyRepositoryTest {
    private val journeysKey = stringPreferencesKey("journeys_v1")

    @Test
    fun persistsEndpointScopedPresetsAndKeepsActiveRouteSnapshotAfterEditsAndDeletion() = runTest {
        val directory = Files.createTempDirectory("lyriamp-journeys").toFile()
        val dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = DataStoreFactory.create(
                storage = OkioStorage(
                    fileSystem = FileSystem.SYSTEM,
                    serializer = PreferencesSerializer,
                    producePath = {
                        File(directory, "saved_servers.preferences_pb").absolutePath.toPath()
                    }
                ),
                scope = dataStoreScope
            )
            val repository = DataStoreJourneyRepository(dataStore)
            val localEndpoint = "http://lms.local:9000"
            val remoteEndpoint = "https://lms.local:9000"
            val originalStops = listOf(
                JourneyStop("stop-1", JourneyDestination.Player("living-room")),
                JourneyStop("stop-2", JourneyDestination.SavedGroup("downstairs")),
                JourneyStop("stop-3", JourneyDestination.Player("living-room"))
            )
            val localPreset = repository.savePreset(
                endpointKey = localEndpoint,
                name = "  Evening route  ",
                stops = originalStops
            )
            val remotePreset = repository.savePreset(
                endpointKey = remoteEndpoint,
                name = "Remote route",
                stops = listOf(
                    JourneyStop("remote-1", JourneyDestination.Player("office")),
                    JourneyStop("remote-2", JourneyDestination.Player("bedroom"))
                )
            )
            val activeSnapshot = ActiveJourneyRun(
                endpointKey = localEndpoint,
                presetId = localPreset.id,
                presetName = localPreset.name,
                stops = originalStops,
                currentStopIndex = 1,
                isEnabled = true
            )
            repository.saveActiveRun(localEndpoint, activeSnapshot)

            val editedStops = listOf(
                JourneyStop("stop-2", JourneyDestination.SavedGroup("downstairs")),
                JourneyStop("stop-1", JourneyDestination.Player("living-room"))
            )
            val editedPreset = repository.savePreset(
                endpointKey = localEndpoint,
                name = "Revised route",
                stops = editedStops,
                presetId = localPreset.id
            )

            assertEquals("Evening route", localPreset.name)
            assertEquals("Revised route", editedPreset.name)
            assertFalse(repository.removePreset(remoteEndpoint, localPreset.id))
            assertEquals(listOf(editedPreset), repository.observeEndpoint(localEndpoint).first().presets)
            assertEquals(listOf(remotePreset), repository.observeEndpoint(remoteEndpoint).first().presets)
            assertEquals(activeSnapshot, repository.observeEndpoint(localEndpoint).first().activeRun)

            assertTrue(repository.removePreset(localEndpoint, localPreset.id))
            val afterDelete = repository.observeEndpoint(localEndpoint).first()
            assertTrue(afterDelete.presets.isEmpty())
            assertEquals(activeSnapshot, afterDelete.activeRun)
            assertThrows(IllegalArgumentException::class.java) {
                localPreset.copy(stops = listOf(originalStops.first()))
            }
        } finally {
            dataStoreScope.cancel()
            directory.deleteRecursively()
        }
    }

    @Test
    fun rejectsMalformedAndInconsistentPersistedJourneyData() = runTest {
        val directory = Files.createTempDirectory("lyriamp-journeys-invalid").toFile()
        val dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore = DataStoreFactory.create(
            storage = OkioStorage(
                fileSystem = FileSystem.SYSTEM,
                serializer = PreferencesSerializer,
                producePath = {
                    File(directory, "saved_servers.preferences_pb").absolutePath.toPath()
                }
            ),
            scope = dataStoreScope
        )
        val repository = DataStoreJourneyRepository(dataStore)
        val endpointKey = "http://lms.local:9000"
        val stopsJson =
            """[{"id":"living","type":"player","destinationId":"living-room"},{"id":"office","type":"player","destinationId":"office"}]"""
        try {
            val stops = listOf(
                JourneyStop("living", JourneyDestination.Player("living-room")),
                JourneyStop("office", JourneyDestination.Player("office"))
            )
            val missingPresetException = try {
                repository.savePreset(endpointKey, "Route", stops, "missing")
                null
            } catch (exception: IllegalStateException) {
                exception
            }
            assertEquals("This saved journey no longer exists.", missingPresetException?.message)

            val mismatchedRunException = try {
                repository.saveActiveRun(
                    endpointKey,
                    ActiveJourneyRun(
                        endpointKey = "https://other.local:9000",
                        presetId = "route",
                        presetName = "Route",
                        stops = stops,
                        currentStopIndex = 0,
                        isEnabled = true
                    )
                )
                null
            } catch (exception: IllegalArgumentException) {
                exception
            }
            assertEquals("Active journey must belong to this server endpoint.", mismatchedRunException?.message)

            assertDecodeFailure(repository, dataStore, endpointKey, "{", "Saved journeys have invalid data.")
            assertDecodeFailure(
                repository,
                dataStore,
                endpointKey,
                """{"endpoints":{}}""",
                "Saved journeys are missing a data version."
            )
            assertDecodeFailure(
                repository,
                dataStore,
                endpointKey,
                """{"version":2,"endpoints":{}}""",
                "Saved journeys use an unsupported data version."
            )
            assertDecodeFailure(
                repository,
                dataStore,
                endpointKey,
                """{"version":1}""",
                "Saved journeys are missing endpoint data."
            )
            assertDecodeFailure(
                repository,
                dataStore,
                endpointKey,
                """{"version":1,"endpoints":{"$endpointKey":{"presets":[{"id":"route","endpointKey":"$endpointKey","name":"Route","stops":[{"id":"living","type":"unknown","destinationId":"living-room"},{"id":"office","type":"player","destinationId":"office"}]}]}}}""",
                "Saved journey has an unknown destination type."
            )
            assertDecodeFailure(
                repository,
                dataStore,
                endpointKey,
                """{"version":1,"endpoints":{"$endpointKey":{"presets":[{"id":"route","endpointKey":"https://other.local:9000","name":"Route","stops":$stopsJson}]}}}""",
                "Saved journey endpoint data is inconsistent."
            )
            assertDecodeFailure(
                repository,
                dataStore,
                endpointKey,
                """{"version":1,"endpoints":{"$endpointKey":{"activeRun":{"endpointKey":"$endpointKey","presetId":"route","presetName":"Route","stops":$stopsJson,"isEnabled":true}}}}""",
                "Saved journey has no current stop."
            )
            assertDecodeFailure(
                repository,
                dataStore,
                endpointKey,
                """{"version":1,"endpoints":{"$endpointKey":{"activeRun":{"endpointKey":"$endpointKey","presetId":"route","presetName":"Route","stops":$stopsJson,"currentStopIndex":0}}}}""",
                "Saved journey has no active mode state."
            )
        } finally {
            dataStoreScope.cancel()
            directory.deleteRecursively()
        }
    }

    private suspend fun assertDecodeFailure(
        repository: JourneyRepository,
        dataStore: androidx.datastore.core.DataStore<Preferences>,
        endpointKey: String,
        serialized: String,
        expectedMessage: String
    ) {
        dataStore.edit { preferences -> preferences[journeysKey] = serialized }
        val exception = try {
            repository.observeEndpoint(endpointKey).first()
            null
        } catch (expected: IllegalStateException) {
            expected
        }
        assertEquals(expectedMessage, exception?.message)
    }
}
