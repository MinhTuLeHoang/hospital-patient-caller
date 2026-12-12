package com.hospital.patientcaller.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

enum class LogLevel(val label: String) {
    INFO("INFO"),
    WARN("WARN"),
    ERROR("ERROR")
}

data class LogEntry(
    val id: Long,
    val timestampMs: Long,
    val level: LogLevel,
    val tag: String,
    val message: String
) {
    fun formatLine(): String {
        val time = SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault()).format(Date(timestampMs))
        return "[$time] [${level.label}] [$tag] $message"
    }
}

/**
 * Bộ ghi nhật ký chẩn đoán trong bộ nhớ (Ring buffer tối đa 250 dòng).
 * Ghi lại các edge-case phần cứng (AudioRecord fallback, BT disconnect, TTS error, Limiter...).
 */
object AppLogger {

    private const val MAX_LOGS = 250
    private val idGenerator = AtomicLong(0L)
    private val lock = Any()
    private val entries = ArrayDeque<LogEntry>(MAX_LOGS)

    private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
    val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

    fun info(tag: String, message: String) = append(LogLevel.INFO, tag, message)

    fun warn(tag: String, message: String) = append(LogLevel.WARN, tag, message)

    fun error(tag: String, message: String, throwable: Throwable? = null) {
        val fullMsg = if (throwable != null) {
            "$message (${throwable.javaClass.simpleName}: ${throwable.message})"
        } else {
            message
        }
        append(LogLevel.ERROR, tag, fullMsg)
    }

    private fun append(level: LogLevel, tag: String, message: String) {
        val entry = LogEntry(
            id = idGenerator.incrementAndGet(),
            timestampMs = System.currentTimeMillis(),
            level = level,
            tag = tag,
            message = message
        )
        synchronized(lock) {
            if (entries.size >= MAX_LOGS) {
                entries.removeLast()
            }
            entries.addFirst(entry)
            _logs.value = entries.toList()
        }
    }

    fun clear() {
        synchronized(lock) {
            entries.clear()
            _logs.value = emptyList()
        }
    }
}
