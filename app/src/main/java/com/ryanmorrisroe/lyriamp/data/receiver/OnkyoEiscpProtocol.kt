package com.ryanmorrisroe.lyriamp.data.receiver

import java.io.EOFException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

internal object OnkyoEiscpProtocol {
    private const val HEADER_SIZE = 16
    private const val MAX_DATA_SIZE = 4_096
    private val commandPattern = Regex("""!1[A-Z]{3}[A-Z0-9]{1,8}""")

    fun encode(command: String): ByteArray {
        require(commandPattern.matches(command)) { "Invalid eISCP command." }
        val payload = "$command\r".toByteArray(StandardCharsets.US_ASCII)
        val header = ByteBuffer.allocate(HEADER_SIZE).order(ByteOrder.BIG_ENDIAN)
            .put(byteArrayOf('I'.code.toByte(), 'S'.code.toByte(), 'C'.code.toByte(), 'P'.code.toByte()))
            .putInt(HEADER_SIZE)
            .putInt(payload.size)
            .put(1)
            .put(byteArrayOf(0, 0, 0))
            .array()
        return header + payload
    }

    fun readPayload(input: InputStream): String {
        val header = ByteArray(HEADER_SIZE)
        readFully(input, header)
        val buffer = ByteBuffer.wrap(header).order(ByteOrder.BIG_ENDIAN)
        val magic = ByteArray(4)
        buffer.get(magic)
        val headerSize = buffer.int
        val dataSize = buffer.int
        val version = buffer.get().toInt() and 0xff
        if (
            !magic.contentEquals(byteArrayOf(
                'I'.code.toByte(), 'S'.code.toByte(), 'C'.code.toByte(), 'P'.code.toByte()
            )) ||
            headerSize != HEADER_SIZE ||
            dataSize !in 1..MAX_DATA_SIZE ||
            version != 1
        ) {
            throw ReceiverProtocolException()
        }
        val payload = ByteArray(dataSize)
        readFully(input, payload)
        return payload.toString(StandardCharsets.US_ASCII)
            .trimEnd('\r', '\n', '\u001a', '\u0000')
    }

    private fun readFully(input: InputStream, destination: ByteArray) {
        var offset = 0
        while (offset < destination.size) {
            val read = input.read(destination, offset, destination.size - offset)
            if (read < 0) throw EOFException("Incomplete eISCP frame.")
            offset += read
        }
    }
}

class ReceiverProtocolException :
    IllegalStateException("The receiver returned an invalid or unsupported response.")
