package com.ryanmorrisroe.lyriamp.data.receiver

import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

interface EiscpTransport {
    suspend fun send(host: String, port: Int, command: String)
    suspend fun query(host: String, port: Int, command: String, responsePrefix: String): String
}

class OnkyoEiscpController(
    private val transport: EiscpTransport = SocketEiscpTransport()
) : ReceiverController {
    override val driverId: String = ONKYO_EISCP_DRIVER_ID
    override val displayName: String = "Onkyo"
    override val setupGuidance: String =
        "eISCP · port 60128 · Main zone. Enable Network Standby to wake from standby."
    override val inputGuidance: String =
        "Probe confirms reachability, but does not retrieve a model-specific input list. " +
            "Common Onkyo code suggestions and manual entry are available when assigning a player."
    override val defaultPort: Int = DEFAULT_PORT

    private val endpointLocks = ConcurrentHashMap<String, Mutex>()

    override suspend fun probe(receiver: ReceiverProfile): ReceiverProbeResult =
        withEndpointLock(receiver) {
            ReceiverProbeResult(powerState = readPowerState(receiver))
        }

    override suspend fun powerState(receiver: ReceiverProfile): ReceiverPowerState =
        withEndpointLock(receiver) { readPowerState(receiver) }

    override fun inputSuggestions(receiver: ReceiverProfile): List<ReceiverInput> =
        OnkyoInputCatalog.suggestions

    override suspend fun powerOn(receiver: ReceiverProfile) {
        withEndpointLock(receiver) {
            transport.send(receiver.host, portFor(receiver), "!1PWR01")
        }
    }

    override suspend fun powerOff(receiver: ReceiverProfile) {
        withEndpointLock(receiver) {
            transport.send(receiver.host, portFor(receiver), "!1PWR00")
        }
    }

    override suspend fun selectedInput(receiver: ReceiverProfile): String =
        withEndpointLock(receiver) { readSelectedInput(receiver) }

    override suspend fun selectInput(receiver: ReceiverProfile, inputId: String) {
        val normalizedInputId = inputId.trim().uppercase(Locale.ROOT)
        require(INPUT_ID_PATTERN.matches(normalizedInputId)) {
            "Enter a two-character hexadecimal Onkyo input identifier."
        }
        withEndpointLock(receiver) {
            transport.send(receiver.host, portFor(receiver), "!1SLI$normalizedInputId")
            withTimeout(INPUT_CONFIRM_TIMEOUT_MILLIS) {
                repeat(INPUT_CONFIRM_ATTEMPTS) { attempt ->
                    if (readSelectedInput(receiver) == normalizedInputId) return@withTimeout
                    if (attempt < INPUT_CONFIRM_ATTEMPTS - 1) delay(INPUT_RETRY_DELAY_MILLIS)
                }
                throw ReceiverControlException("The receiver did not select that input.")
            }
        }
    }

    private suspend fun readPowerState(receiver: ReceiverProfile): ReceiverPowerState {
        val response = transport.query(
            receiver.host,
            portFor(receiver),
            "!1PWRQSTN",
            "!1PWR"
        )
        return when (response.removePrefix("!1PWR").take(2)) {
            "00" -> ReceiverPowerState.STANDBY
            "01" -> ReceiverPowerState.ON
            else -> throw ReceiverProtocolException()
        }
    }

    private suspend fun readSelectedInput(receiver: ReceiverProfile): String {
        val response = transport.query(
            receiver.host,
            portFor(receiver),
            "!1SLIQSTN",
            "!1SLI"
        )
        val input = response.removePrefix("!1SLI").take(2).uppercase(Locale.ROOT)
        if (!INPUT_ID_PATTERN.matches(input)) throw ReceiverProtocolException()
        return input
    }

    private fun portFor(receiver: ReceiverProfile): Int = receiver.port ?: DEFAULT_PORT

    private suspend fun <T> withEndpointLock(
        receiver: ReceiverProfile,
        action: suspend () -> T
    ): T {
        val key = "${receiver.host.lowercase(Locale.ROOT)}:${portFor(receiver)}"
        return endpointLocks.getOrPut(key) { Mutex() }.withLock { action() }
    }

    companion object {
        const val DEFAULT_PORT = 60128
        private const val INPUT_CONFIRM_TIMEOUT_MILLIS = 5_000L
        private const val INPUT_CONFIRM_ATTEMPTS = 8
        private const val INPUT_RETRY_DELAY_MILLIS = 250L
        private val INPUT_ID_PATTERN = Regex("""[0-9A-F]{2}""")
    }
}

class ReceiverControlException(message: String) : IllegalStateException(message)

class SocketEiscpTransport(
    private val connectTimeoutMillis: Int = 3_000,
    private val readTimeoutMillis: Int = 3_000
) : EiscpTransport {
    override suspend fun send(host: String, port: Int, command: String) {
        withContext(Dispatchers.IO) {
            openSocket(host, port).use { socket ->
                socket.getOutputStream().apply {
                    write(OnkyoEiscpProtocol.encode(command))
                    flush()
                }
            }
        }
    }

    override suspend fun query(
        host: String,
        port: Int,
        command: String,
        responsePrefix: String
    ): String = withContext(Dispatchers.IO) {
        openSocket(host, port).use { socket ->
            socket.getOutputStream().apply {
                write(OnkyoEiscpProtocol.encode(command))
                flush()
            }
            val deadline = System.nanoTime() + readTimeoutMillis * 1_000_000L
            while (true) {
                val remainingMillis =
                    ((deadline - System.nanoTime()) / 1_000_000L).toInt()
                if (remainingMillis <= 0) throw SocketTimeoutException()
                socket.soTimeout = remainingMillis
                val response = OnkyoEiscpProtocol.readPayload(socket.getInputStream())
                if (response.startsWith(responsePrefix)) return@withContext response
            }
            @Suppress("UNREACHABLE_CODE")
            throw IOException("No matching eISCP response.")
        }
    }

    private fun openSocket(host: String, port: Int): Socket =
        Socket().apply {
            connect(InetSocketAddress(host, port), connectTimeoutMillis)
            soTimeout = readTimeoutMillis
        }
}

object OnkyoInputCatalog {
    val suggestions = listOf(
        ReceiverInput("00", "VIDEO1 / VCR-DVR / STB-DVR"),
        ReceiverInput("01", "VIDEO2 / CBL-SAT"),
        ReceiverInput("02", "VIDEO3 / GAME-TV / GAME"),
        ReceiverInput("03", "Video 4 / AUX"),
        ReceiverInput("04", "VIDEO5 / AUX2 / GAME2"),
        ReceiverInput("05", "VIDEO6 / PC"),
        ReceiverInput("06", "VIDEO7"),
        ReceiverInput("07", "HIDDEN1 / EXTRA1"),
        ReceiverInput("08", "HIDDEN2 / EXTRA2"),
        ReceiverInput("09", "HIDDEN3 / EXTRA3"),
        ReceiverInput("10", "DVD / BD-DVD"),
        ReceiverInput("11", "Streaming box / STRM BOX"),
        ReceiverInput("12", "TV"),
        ReceiverInput("20", "TAPE / TV-TAPE"),
        ReceiverInput("21", "Tape 2"),
        ReceiverInput("22", "Phono"),
        ReceiverInput("23", "CD / TV-CD"),
        ReceiverInput("24", "FM"),
        ReceiverInput("25", "AM"),
        ReceiverInput("26", "Tuner"),
        ReceiverInput("27", "Music server / P4S / DLNA"),
        ReceiverInput("28", "Internet radio / IRADIO favorite"),
        ReceiverInput("29", "USB / USB front"),
        ReceiverInput("2A", "USB rear"),
        ReceiverInput("2B", "Network / NET"),
        ReceiverInput("2D", "AirPlay"),
        ReceiverInput("2E", "Bluetooth"),
        ReceiverInput("2F", "USB DAC input"),
        ReceiverInput("30", "Multi-channel"),
        ReceiverInput("31", "XM"),
        ReceiverInput("32", "Sirius"),
        ReceiverInput("33", "DAB"),
        ReceiverInput("40", "Universal port"),
        ReceiverInput("41", "Line"),
        ReceiverInput("42", "Line 2"),
        ReceiverInput("44", "Optical"),
        ReceiverInput("45", "Coaxial"),
        ReceiverInput("55", "HDMI 5"),
        ReceiverInput("56", "HDMI 6"),
        ReceiverInput("57", "HDMI 7")
    )
}
