package com.ryanmorrisroe.lyriamp.logging

import android.util.Log
import com.ryanmorrisroe.lyriamp.data.persistence.LoggingMode
import com.ryanmorrisroe.lyriamp.data.persistence.LoggingSettings
import java.io.File
import java.time.Clock
import java.time.Instant
import java.util.concurrent.Executors
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.asCoroutineDispatcher

internal enum class AppLogLevel(val priority: Int) {
    DEBUG(Log.DEBUG),
    WARN(Log.WARN),
    ERROR(Log.ERROR)
}

internal data class AppLogRecord(
    val timestamp: Instant,
    val level: AppLogLevel,
    val tag: String,
    val event: String,
    val exceptionType: String? = null,
    val statusCode: Int? = null,
    val stackFrames: List<String> = emptyList()
) {
    fun toLogcatMessage(): String = buildString {
        append(event)
        exceptionType?.let { append(" exception=").append(it) }
        statusCode?.let { append(" status=").append(it) }
        if (stackFrames.isNotEmpty()) {
            stackFrames.forEach { frame ->
                append('\n').append("at ").append(frame)
            }
        }
    }

    fun toFileLine(): String = listOf(
        timestamp.toString(),
        level.name,
        tag,
        event,
        exceptionType.orEmpty(),
        statusCode?.toString().orEmpty(),
        stackFrames.joinToString(";")
    ).joinToString("|") { it.toLogField() }
}

internal interface AppLogcatSink {
    fun write(record: AppLogRecord)
}

internal interface AppLogFileSink {
    fun append(record: AppLogRecord)
    fun pruneExpired(retentionDays: Int, now: Instant)
    fun deleteAll()
}

internal interface AppLoggingController {
    suspend fun initializeSettings(settings: LoggingSettings): Boolean
    suspend fun updateSettings(settings: LoggingSettings): Boolean
}

internal class AndroidLogcatSink : AppLogcatSink {
    override fun write(record: AppLogRecord) {
        Log.println(record.level.priority, record.tag, record.toLogcatMessage())
    }
}

internal class AppLogger(
    private val logcatSink: AppLogcatSink,
    private val fileSink: AppLogFileSink,
    scope: CoroutineScope,
    private val debugBuild: Boolean,
    private val clock: Clock = Clock.systemUTC()
) : AppLoggingController {
    private val lock = Any()
    private val commands = Channel<Command>(Channel.UNLIMITED)
    private var settings: LoggingSettings? = null
    private var generation = 0L
    private var configurationApplied = false
    private var configurationCompletion: CompletableDeferred<Boolean>? = null

    init {
        scope.launch {
            for (command in commands) {
                process(command)
            }
        }
    }

    fun debug(tag: String, event: String, exception: Exception? = null) {
        record(AppLogLevel.DEBUG, tag, event, exception, null)
    }

    fun warning(
        tag: String,
        event: String,
        exception: Exception? = null,
        statusCode: Int? = null
    ) {
        record(AppLogLevel.WARN, tag, event, exception, statusCode)
    }

    fun error(
        tag: String,
        event: String,
        exception: Exception? = null,
        statusCode: Int? = null
    ) {
        record(AppLogLevel.ERROR, tag, event, exception, statusCode)
    }

    override suspend fun initializeSettings(settings: LoggingSettings): Boolean =
        configure(settings, onlyIfUninitialized = true)

    override suspend fun updateSettings(settings: LoggingSettings): Boolean =
        configure(settings, onlyIfUninitialized = false)

    private suspend fun configure(
        newSettings: LoggingSettings,
        onlyIfUninitialized: Boolean
    ): Boolean {
        val completion = synchronized(lock) {
            if (onlyIfUninitialized && settings != null) {
                return@synchronized configurationCompletion
                    ?: CompletableDeferred<Boolean>().apply {
                        complete(configurationApplied)
                    }
            }
            if (settings == newSettings && configurationApplied) return true
            configurationCompletion?.takeIf {
                settings == newSettings && !it.isCompleted
            }?.let { return@synchronized it }

            val pendingCompletion = CompletableDeferred<Boolean>()
            settings = newSettings
            configurationApplied = false
            generation += 1
            configurationCompletion = pendingCompletion
            check(
                commands.trySend(
                    Command.Configure(newSettings, generation, pendingCompletion)
                ).isSuccess
            ) { "Logging worker is not available." }
            pendingCompletion
        }
        return completion.await()
    }

    private fun record(
        level: AppLogLevel,
        tag: String,
        event: String,
        exception: Exception?,
        statusCode: Int?
    ) {
        synchronized(lock) {
            val currentSettings = settings ?: return
            if (currentSettings.mode == LoggingMode.OFF) return
            if (level == AppLogLevel.DEBUG && currentSettings.mode != LoggingMode.DEVELOPER) {
                return
            }

            val record = AppLogRecord(
                timestamp = clock.instant(),
                level = level,
                tag = tag.toLogTag(),
                event = event.toLogToken(),
                exceptionType = exception?.javaClass?.simpleName?.toLogToken(),
                statusCode = statusCode,
                stackFrames = if (debugBuild && exception != null) {
                    exception.stackTrace.take(MAX_STACK_FRAMES).map(StackTraceElement::toString)
                } else {
                    emptyList()
                }
            )
            logcatSink.write(record)
            commands.trySend(Command.Write(record, generation))
        }
    }

    private fun process(command: Command) {
        when (command) {
            is Command.Configure -> {
                val applied = try {
                    if (command.settings.mode == LoggingMode.OFF) {
                        fileSink.deleteAll()
                    } else {
                        fileSink.pruneExpired(command.settings.retentionDays, clock.instant())
                    }
                    true
                } catch (exception: Exception) {
                    recordFileSinkFailure(exception)
                    false
                }
                synchronized(lock) {
                    if (generation == command.generation) configurationApplied = applied
                }
                command.completion.complete(applied)
            }

            is Command.Write -> {
                val shouldWrite = synchronized(lock) {
                    val currentSettings = settings
                    currentSettings != null &&
                        generation == command.generation &&
                        currentSettings.mode != LoggingMode.OFF &&
                        (command.record.level != AppLogLevel.DEBUG ||
                            currentSettings.mode == LoggingMode.DEVELOPER)
                }
                if (shouldWrite) {
                    try {
                        fileSink.append(command.record)
                    } catch (exception: Exception) {
                        recordFileSinkFailure(exception)
                    }
                }
            }
        }
    }

    private fun recordFileSinkFailure(exception: Exception) {
        synchronized(lock) {
            if (settings?.mode == null || settings?.mode == LoggingMode.OFF) return
            logcatSink.write(
                AppLogRecord(
                    timestamp = clock.instant(),
                    level = AppLogLevel.WARN,
                    tag = LOGGING_TAG,
                    event = "local_log_storage_failed",
                    exceptionType = exception.javaClass.simpleName.toLogToken(),
                    stackFrames = if (debugBuild) {
                        exception.stackTrace.take(MAX_STACK_FRAMES)
                            .map(StackTraceElement::toString)
                    } else {
                        emptyList()
                    }
                )
            )
        }
    }

    private sealed interface Command {
        data class Configure(
            val settings: LoggingSettings,
            val generation: Long,
            val completion: CompletableDeferred<Boolean>
        ) : Command

        data class Write(
            val record: AppLogRecord,
            val generation: Long
        ) : Command
    }

    private companion object {
        const val LOGGING_TAG = "LyriampLogging"
        const val MAX_STACK_FRAMES = 40
    }
}

internal object AppLog : AppLoggingController {
    private val writerDispatcher by lazy {
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "LyriampLogWriter").apply { isDaemon = true }
        }.asCoroutineDispatcher()
    }
    private val writerScope by lazy {
        CoroutineScope(SupervisorJob() + writerDispatcher)
    }
    @Volatile
    private var logger: AppLogger? = null

    fun initialize(noBackupFilesDirectory: File, debugBuild: Boolean) {
        if (logger != null) return
        synchronized(this) {
            if (logger == null) {
                logger = AppLogger(
                    logcatSink = AndroidLogcatSink(),
                    fileSink = RollingAppLogFileSink(
                        File(noBackupFilesDirectory, "lyriamp-logs")
                    ),
                    scope = writerScope,
                    debugBuild = debugBuild
                )
            }
        }
    }

    override suspend fun initializeSettings(settings: LoggingSettings): Boolean =
        checkNotNull(logger) { "Logging must be initialized before settings are applied." }
            .initializeSettings(settings)

    override suspend fun updateSettings(settings: LoggingSettings): Boolean =
        checkNotNull(logger) { "Logging must be initialized before settings are applied." }
            .updateSettings(settings)

    fun debug(tag: String, event: String, exception: Exception? = null) {
        logger?.debug(tag, event, exception)
    }

    fun warning(
        tag: String,
        event: String,
        exception: Exception? = null,
        statusCode: Int? = null
    ) {
        logger?.warning(tag, event, exception, statusCode)
    }

    fun error(
        tag: String,
        event: String,
        exception: Exception? = null,
        statusCode: Int? = null
    ) {
        logger?.error(tag, event, exception, statusCode)
    }
}

internal object AppLogTags {
    const val ARTWORK = "LmsArtwork"
    const val CONNECTION = "LmsConnection"
    const val JOURNEY = "LmsJourney"
    const val LIBRARY = "LmsLibrary"
    const val MEDIA = "LmsMedia"
    const val PREFERENCES = "LmsPrefs"
    const val RECEIVER = "LmsReceiver"
}

private const val LOG_FIELD_MAX_LENGTH = 160

private fun String.toLogTag(): String = toLogToken().take(23)

private fun String.toLogToken(): String = buildString {
    for (character in this@toLogToken) {
        if (length == LOG_FIELD_MAX_LENGTH) break
        append(
            if (character.isLetterOrDigit() || character in "._-") {
                character
            } else {
                '_'
            }
        )
    }
}.ifEmpty { "unknown" }

private fun String.toLogField(): String = replace('|', '_')
    .replace('\r', '_')
    .replace('\n', '_')
