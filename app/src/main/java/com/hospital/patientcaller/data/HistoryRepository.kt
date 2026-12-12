package com.hospital.patientcaller.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

enum class CallStatus(val label: String) {
    CALLING("Đang gọi"),
    ENTERED("Đã vào"),
    ABSENT("Vắng mặt")
}

data class PatientCallRecord(
    val id: String,
    val label: String,
    val wavFilePath: String,
    val timestampMs: Long,
    val callCount: Int,
    val status: CallStatus
)

/**
 * Lưu lịch sử N bệnh nhân gần nhất (metadata JSON + file WAV giọng đọc tên).
 * Dùng org.json tích hợp sẵn trong Android SDK để không tăng dung lượng APK.
 */
class HistoryRepository(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    private val historyDir: File
        get() = File(context.filesDir, "patient_calls").apply { if (!exists()) mkdirs() }

    private val metadataFile: File
        get() = File(context.filesDir, "patient_history.json")

    private val _history = MutableStateFlow<List<PatientCallRecord>>(emptyList())
    val history: StateFlow<List<PatientCallRecord>> = _history.asStateFlow()

    init {
        scope.launch { loadFromDisk() }
    }

    fun createNewWavFile(callId: String): File = File(historyDir, "call_$callId.wav")

    fun generateCallId(): String = UUID.randomUUID().toString().take(8)

    suspend fun addCallRecord(
        id: String,
        label: String,
        wavFilePath: String,
        initialCallCount: Int,
        maxHistoryCount: Int
    ): PatientCallRecord = mutex.withLock {
        val record = PatientCallRecord(
            id = id,
            label = label,
            wavFilePath = wavFilePath,
            timestampMs = System.currentTimeMillis(),
            callCount = initialCallCount,
            status = CallStatus.CALLING
        )
        val combined = listOf(record) + _history.value
        val trimmed = combined.take(maxHistoryCount)
        val dropped = combined.drop(maxHistoryCount)
        dropped.forEach { old -> runCatching { File(old.wavFilePath).delete() } }

        _history.value = trimmed
        persistToDisk(trimmed)
        record
    }

    suspend fun incrementCallCount(id: String) = mutex.withLock {
        val updated = _history.value.map { item ->
            if (item.id == id) {
                item.copy(
                    callCount = item.callCount + 1,
                    timestampMs = System.currentTimeMillis(),
                    status = CallStatus.CALLING
                )
            } else {
                item
            }
        }
        _history.value = updated
        persistToDisk(updated)
    }

    suspend fun updateStatus(id: String, status: CallStatus) = mutex.withLock {
        val updated = _history.value.map { item ->
            if (item.id == id) item.copy(status = status) else item
        }
        _history.value = updated
        persistToDisk(updated)
    }

    suspend fun trimToLimit(maxHistoryCount: Int) = mutex.withLock {
        val current = _history.value
        if (current.size <= maxHistoryCount) return@withLock
        val kept = current.take(maxHistoryCount)
        val dropped = current.drop(maxHistoryCount)
        dropped.forEach { old -> runCatching { File(old.wavFilePath).delete() } }
        _history.value = kept
        persistToDisk(kept)
    }

    suspend fun clearAll() = mutex.withLock {
        _history.value.forEach { item -> runCatching { File(item.wavFilePath).delete() } }
        _history.value = emptyList()
        persistToDisk(emptyList())
    }

    private suspend fun loadFromDisk() = mutex.withLock {
        if (!metadataFile.exists()) return@withLock
        runCatching {
            val raw = metadataFile.readText()
            val arr = JSONArray(raw)
            val list = ArrayList<PatientCallRecord>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val wavPath = obj.getString("wavFilePath")
                if (File(wavPath).exists()) {
                    list.add(
                        PatientCallRecord(
                            id = obj.getString("id"),
                            label = obj.getString("label"),
                            wavFilePath = wavPath,
                            timestampMs = obj.getLong("timestampMs"),
                            callCount = obj.getInt("callCount"),
                            status = runCatching {
                                CallStatus.valueOf(obj.getString("status"))
                            }.getOrDefault(CallStatus.CALLING)
                        )
                    )
                }
            }
            _history.value = list
        }
    }

    private fun persistToDisk(list: List<PatientCallRecord>) {
        runCatching {
            val arr = JSONArray()
            list.forEach { item ->
                val obj = JSONObject().apply {
                    put("id", item.id)
                    put("label", item.label)
                    put("wavFilePath", item.wavFilePath)
                    put("timestampMs", item.timestampMs)
                    put("callCount", item.callCount)
                    put("status", item.status.name)
                }
                arr.put(obj)
            }
            metadataFile.writeText(arr.toString())
        }
    }
}
