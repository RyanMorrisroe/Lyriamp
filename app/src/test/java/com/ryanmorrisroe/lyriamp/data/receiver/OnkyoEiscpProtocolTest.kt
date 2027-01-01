package com.ryanmorrisroe.lyriamp.data.receiver

import java.io.ByteArrayInputStream
import java.io.EOFException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class OnkyoEiscpProtocolTest {
    @Test
    fun encodesCommandUsingEiscpHeaderAndCarriageReturnTerminator() {
        val frame = OnkyoEiscpProtocol.encode("!1PWRQSTN")

        val header = ByteBuffer.wrap(frame, 0, 16).order(ByteOrder.BIG_ENDIAN)
        val magic = ByteArray(4)
        header.get(magic)
        assertEquals("ISCP", magic.toString(Charsets.US_ASCII))
        assertEquals(16, header.int)
        assertEquals("!1PWRQSTN\r".toByteArray(Charsets.US_ASCII).size, header.int)
        assertEquals(1, header.get().toInt())
        assertEquals("!1PWRQSTN\r", frame.copyOfRange(16, frame.size).toString(Charsets.US_ASCII))
    }

    @Test
    fun rejectsCommandsThatCouldEscapeTheProtocolFrame() {
        assertThrows(IllegalArgumentException::class.java) {
            OnkyoEiscpProtocol.encode("!1PWR01\r!1PWR00")
        }
    }

    @Test
    fun readsAValidResponseFrameAndTrimsTerminators() {
        val response = OnkyoEiscpProtocol.encode("!1PWR01")

        assertEquals(
            "!1PWR01",
            OnkyoEiscpProtocol.readPayload(ByteArrayInputStream(response))
        )
    }

    @Test
    fun rejectsInvalidHeadersAndIncompletePayloads() {
        val invalidHeader = OnkyoEiscpProtocol.encode("!1PWR01").also { it[0] = 'X'.code.toByte() }
        assertThrows(ReceiverProtocolException::class.java) {
            OnkyoEiscpProtocol.readPayload(ByteArrayInputStream(invalidHeader))
        }

        val incomplete = OnkyoEiscpProtocol.encode("!1PWR01").dropLast(1).toByteArray()
        assertThrows(EOFException::class.java) {
            OnkyoEiscpProtocol.readPayload(ByteArrayInputStream(incomplete))
        }
    }
}
