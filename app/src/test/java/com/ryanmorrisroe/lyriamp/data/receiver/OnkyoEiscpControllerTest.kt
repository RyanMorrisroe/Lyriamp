package com.ryanmorrisroe.lyriamp.data.receiver

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OnkyoEiscpControllerTest {
    @Test
    fun probesPowerAndUsesDefaultPortAndHost() = runTest {
        val transport = FakeEiscpTransport(powerResponse = "!1PWR01")
        val controller = OnkyoEiscpController(transport)

        val result = controller.probe(receiver)

        assertEquals(ReceiverPowerState.ON, result.powerState)
        assertTrue(result.availableInputs.isEmpty())
        assertEquals(listOf(Triple("192.168.1.45", 60128, "!1PWRQSTN")), transport.queries)
    }

    @Test
    fun providesCommonInputSuggestionsWithoutClaimingTheyWereEnumerated() = runTest {
        val controller = OnkyoEiscpController(FakeEiscpTransport(powerResponse = "!1PWR01"))

        val suggestions = controller.inputSuggestions(receiver)

        assertEquals(ReceiverInput("05", "VIDEO6 / PC"), suggestions.first { it.id == "05" })
        assertTrue(suggestions.any { it.id == "10" && it.displayName == "DVD / BD-DVD" })
    }

    @Test
    fun sendsPowerCommandsAndSelectsVerifiedInput() = runTest {
        val transport = FakeEiscpTransport(
            powerResponse = "!1PWR00",
            inputResponses = ArrayDeque(listOf("!1SLI10"))
        )
        val controller = OnkyoEiscpController(transport)

        controller.powerOn(receiver)
        controller.powerOff(receiver)
        controller.selectInput(receiver, "10")

        assertEquals(
            listOf("!1PWR01", "!1PWR00", "!1SLI10"),
            transport.commands
        )
        assertEquals("!1SLIQSTN", transport.queries.last().third)
    }

    @Test
    fun validatesInputIdentifiersBeforeSending() = runTest {
        val transport = FakeEiscpTransport(powerResponse = "!1PWR01")
        val controller = OnkyoEiscpController(transport)

        assertSuspendThrows(IllegalArgumentException::class.java) {
            controller.selectInput(receiver, "HDMI 1")
        }
        assertTrue(transport.commands.isEmpty())
    }

    @Test
    fun rejectsUnknownPowerAndMalformedInputResponses() = runTest {
        val powerController = OnkyoEiscpController(
            FakeEiscpTransport(powerResponse = "!1PWRQSTN")
        )
        assertSuspendThrows(ReceiverProtocolException::class.java) {
            powerController.powerState(receiver)
        }

        val inputController = OnkyoEiscpController(
            FakeEiscpTransport(
                powerResponse = "!1PWR01",
                inputResponses = ArrayDeque(listOf("!1SLIXX"))
            )
        )
        assertSuspendThrows(ReceiverProtocolException::class.java) {
            inputController.selectedInput(receiver)
        }
    }

    private suspend fun assertSuspendThrows(
        expected: Class<out Throwable>,
        action: suspend () -> Unit
    ) {
        try {
            action()
        } catch (exception: Exception) {
            if (expected.isInstance(exception)) return
            throw exception
        }
        throw AssertionError("Expected ${expected.simpleName}.")
    }

    private class FakeEiscpTransport(
        private val powerResponse: String,
        private val inputResponses: ArrayDeque<String> = ArrayDeque(listOf("!1SLI10"))
    ) : EiscpTransport {
        val commands = mutableListOf<String>()
        val queries = mutableListOf<Triple<String, Int, String>>()

        override suspend fun send(host: String, port: Int, command: String) {
            commands += command
        }

        override suspend fun query(
            host: String,
            port: Int,
            command: String,
            responsePrefix: String
        ): String {
            queries += Triple(host, port, command)
            return when (responsePrefix) {
                "!1PWR" -> powerResponse
                "!1SLI" -> inputResponses.removeFirstOrNull() ?: "!1SLI10"
                else -> error("Unexpected response type.")
            }
        }
    }

    private companion object {
        val receiver = ReceiverProfile(
            id = "living-room",
            name = "Living Room",
            driverId = ONKYO_EISCP_DRIVER_ID,
            host = "192.168.1.45"
        )
    }
}
