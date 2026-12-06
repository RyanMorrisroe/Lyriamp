package com.ryanmorrisroe.lyriamp.data.persistence

import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.okio.OkioStorage
import androidx.datastore.preferences.core.PreferencesSerializer
import com.ryanmorrisroe.lyriamp.data.lms.LmsServerConnection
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DataStoreSavedServerRepositoryTest {
    @Test
    fun savesEncryptedCredentialsLoadsAndUpdatesProfileThenRemovesIt() = runTest {
        val directory = Files.createTempDirectory("lyriamp-saved-servers").toFile()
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
                scope = dataStoreScope,
            )
            val repository = DataStoreSavedServerRepository(dataStore, TestCredentialCipher())
            val connection = com.ryanmorrisroe.lyriamp.data.lms.LmsServerConnection(
                host = "lms.local",
                port = 9000,
                useHttps = true,
                username = "listener",
                password = "private-password"
            )

            val saved = repository.save(connection, "Living Room Server")
            val storedValues = dataStore.data.first().asMap().values.joinToString()
            assertFalse(storedValues.contains("listener"))
            assertFalse(storedValues.contains("private-password"))
            assertTrue(saved.hasCredentials)
            assertEquals("Living Room Server", saved.name)
            assertEquals("Living Room Server", saved.displayName)
            assertEquals(connection, repository.getConnection(saved.id))
            assertEquals(listOf(saved), repository.observeServers().first())

            val updated = repository.save(connection.copy(password = "new-password"), " ")
            assertEquals(saved.id, updated.id)
            assertNull(updated.name)
            assertEquals("lms.local", updated.displayName)
            assertEquals(
                connection.copy(password = "new-password"),
                repository.getConnection(updated.id)
            )
            assertEquals(1, repository.observeServers().first().size)

            val editedConnection = LmsServerConnection(
                host = "basement.local",
                port = 9100,
                useHttps = true,
                username = "new-listener",
                password = "edited-password"
            )
            val edited = repository.update(updated.id, editedConnection, "Basement Server")
            assertEquals(updated.id, edited?.id)
            assertEquals("Basement Server", edited?.name)
            assertEquals("basement.local", edited?.host)
            assertEquals(editedConnection, repository.getConnection(updated.id))

            val unnamed = repository.update(
                updated.id,
                LmsServerConnection("garage.local", 9200, false),
                " "
            )
            assertEquals("garage.local", unnamed?.host)
            assertNull(unnamed?.name)
            assertFalse(unnamed?.hasCredentials ?: true)
            assertNull(repository.update("missing-id", editedConnection, "Missing")?.name)

            repository.remove(updated.id)
            assertNull(repository.getConnection(updated.id))
            assertTrue(repository.observeServers().first().isEmpty())
        } finally {
            dataStoreScope.cancel()
            directory.deleteRecursively()
        }
    }

    private class TestCredentialCipher : CredentialCipher {
        override fun encrypt(plaintext: ByteArray): ByteArray = plaintext.map { byte ->
            (byte.toInt() xor 0x5A).toByte()
        }.toByteArray()

        override fun decrypt(ciphertext: ByteArray): ByteArray = encrypt(ciphertext)
    }
}