package com.ryanmorrisroe.lyriamp.logging

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.time.ZoneOffset

internal class RollingAppLogFileSink(
    private val directory: File,
    private val maxBytes: Long = MAX_LOG_STORAGE_BYTES
) : AppLogFileSink {
    init {
        require(maxBytes > 0) { "Maximum log storage must be positive." }
    }

    @Synchronized
    override fun append(record: AppLogRecord) {
        ensureDirectory()
        val date = LocalDate.ofInstant(record.timestamp, ZoneOffset.UTC)
        val file = File(directory, "$FILE_PREFIX$date$FILE_SUFFIX")
        file.appendText(record.toFileLine() + "\n", StandardCharsets.UTF_8)
        enforceSizeLimit()
    }

    @Synchronized
    override fun pruneExpired(retentionDays: Int, now: Instant) {
        require(retentionDays in 1..365) { "Log retention must be between 1 and 365 days." }
        if (!directory.exists()) return

        val cutoff = now.minus(Duration.ofDays(retentionDays.toLong()))
        logFiles().forEach { file ->
            val fileDate = parseDate(file) ?: return@forEach
            val fileStart = fileDate.atStartOfDay(ZoneOffset.UTC).toInstant()
            val fileEnd = fileStart.plus(Duration.ofDays(1))
            when {
                !fileEnd.isAfter(cutoff) -> deleteFile(file)
                fileStart.isBefore(cutoff) -> pruneBoundaryFile(file, cutoff)
            }
        }
        enforceSizeLimit()
    }

    @Synchronized
    override fun deleteAll() {
        if (!directory.exists()) return
        logFiles(includeTemporary = true).forEach(::deleteFile)
    }

    private fun ensureDirectory() {
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Could not create local log storage.")
        }
        if (!directory.isDirectory) throw IOException("Local log storage is unavailable.")
    }

    private fun logFiles(includeTemporary: Boolean = false): List<File> {
        if (!directory.exists()) return emptyList()
        val files = directory.listFiles()
            ?: throw IOException("Could not inspect local log storage.")
        return files.filter { file ->
            file.isFile && (
                file.name.matches(LOG_FILE_PATTERN) ||
                    (includeTemporary && file.name.matches(TEMP_FILE_PATTERN))
                )
        }.sortedBy(File::getName)
    }

    private fun parseDate(file: File): LocalDate? {
        val dateText = LOG_FILE_PATTERN.matchEntire(file.name)?.groupValues?.getOrNull(1)
            ?: return null
        return try {
            LocalDate.parse(dateText)
        } catch (_: DateTimeParseException) {
            null
        }
    }

    private fun pruneBoundaryFile(file: File, cutoff: Instant) {
        val temporaryFile = File(directory, "${file.name}.tmp")
        var retainedAny = false
        try {
            temporaryFile.bufferedWriter(StandardCharsets.UTF_8).use { writer ->
                file.bufferedReader(StandardCharsets.UTF_8).useLines { lines ->
                    lines.forEach { line ->
                        val timestamp = parseRecordTimestamp(line)
                        if (timestamp != null && !timestamp.isBefore(cutoff)) {
                            writer.append(line).append('\n')
                            retainedAny = true
                        }
                    }
                }
            }
            if (retainedAny) {
                replaceFile(temporaryFile, file)
            } else {
                deleteFile(temporaryFile)
                deleteFile(file)
            }
        } catch (exception: IOException) {
            temporaryFile.delete()
            throw exception
        }
    }

    private fun parseRecordTimestamp(line: String): Instant? {
        val timestamp = line.substringBefore('|')
        return try {
            Instant.parse(timestamp)
        } catch (_: DateTimeParseException) {
            null
        }
    }

    private fun enforceSizeLimit() {
        val files = logFiles().toMutableList()
        var storedBytes = files.sumOf(File::length)
        while (storedBytes > maxBytes && files.isNotEmpty()) {
            val oldest = files.removeAt(0)
            storedBytes -= oldest.length()
            deleteFile(oldest)
        }
    }

    private fun replaceFile(source: File, destination: File) {
        try {
            Files.move(
                source.toPath(),
                destination.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                source.toPath(),
                destination.toPath(),
                StandardCopyOption.REPLACE_EXISTING
            )
        }
    }

    private fun deleteFile(file: File) {
        if (!file.delete() && file.exists()) throw IOException("Could not delete local log file.")
    }

    private companion object {
        const val FILE_PREFIX = "lyriamp-"
        const val FILE_SUFFIX = ".log"
        const val MAX_LOG_STORAGE_BYTES = APP_LOG_MAX_STORAGE_MEGABYTES * 1024L * 1024L
        val LOG_FILE_PATTERN = Regex("""lyriamp-(\d{4}-\d{2}-\d{2})\.log""")
        val TEMP_FILE_PATTERN = Regex("""lyriamp-\d{4}-\d{2}-\d{2}\.log\.tmp""")
    }
}

internal const val APP_LOG_MAX_STORAGE_MEGABYTES = 20
