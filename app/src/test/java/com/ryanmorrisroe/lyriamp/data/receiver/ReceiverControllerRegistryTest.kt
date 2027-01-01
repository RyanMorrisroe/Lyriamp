package com.ryanmorrisroe.lyriamp.data.receiver

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class ReceiverControllerRegistryTest {
    @Test
    fun findsDriversByStableIdentifier() {
        val controller = StubController("vendor.driver", "Vendor")
        val registry = ReceiverControllerRegistry(listOf(controller))

        assertEquals(controller, registry.find("vendor.driver"))
        assertNull(registry.find("unknown"))
        assertEquals(setOf("vendor.driver"), registry.supportedDriverIds())
        assertEquals(
            listOf(ReceiverDriverOption("vendor.driver", "Vendor")),
            registry.supportedDrivers()
        )
    }

    @Test
    fun rejectsDuplicateDriverIdentifiersAndUnknownRequiredDrivers() {
        assertThrows(IllegalArgumentException::class.java) {
            ReceiverControllerRegistry(listOf(StubController("dup"), StubController("dup")))
        }
        assertThrows(IllegalArgumentException::class.java) {
            ReceiverControllerRegistry(listOf(StubController("")))
        }
        assertThrows(UnsupportedReceiverDriverException::class.java) {
            ReceiverControllerRegistry(emptyList()).require("missing")
        }
    }

    private class StubController(
        override val driverId: String,
        override val displayName: String = driverId
    ) : ReceiverController {
        override val defaultPort: Int? = null
        override suspend fun probe(receiver: ReceiverProfile) = ReceiverProbeResult(ReceiverPowerState.ON)
        override suspend fun powerState(receiver: ReceiverProfile) = ReceiverPowerState.ON
        override suspend fun powerOn(receiver: ReceiverProfile) = Unit
        override suspend fun powerOff(receiver: ReceiverProfile) = Unit
        override suspend fun selectedInput(receiver: ReceiverProfile): String? = null
        override suspend fun selectInput(receiver: ReceiverProfile, inputId: String) = Unit
    }
}
