package com.hospital.patientcaller.audio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import com.hospital.patientcaller.data.AppLogger
import com.hospital.patientcaller.data.VoiceDebugArchiveRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Calendar
import kotlin.math.min

/**
 * Thu âm nhiễu nền tự động khi máy đang ở chế độ tiết kiệm pin (màn hình tối) và hệ thống rảnh:
 * - Khung giờ: Thứ 2 - Thứ 6, 08:30–11:30 hoặc 14:00–16:00.
 * - Mỗi lần thu 4 giây (Zero-Allocation buffer) hoàn toàn trên Dispatchers.IO.
 * - Dùng tryWithMicLock: nếu micro đang bận hoặc user chạm màn hình thoát tiết kiệm pin,
 *   dừng tức thì để nhường ưu tiên tuyệt đối cho thao tác của user.
 */
class AmbientNoiseRecorder(
    private val context: Context,
    private val bluetoothRouter: BluetoothRouter,
    private val coordinator: AudioSessionCoordinator,
    private val voiceDebugArchiveRepository: VoiceDebugArchiveRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val maxSamples = PcmAudioProcessor.SAMPLE_RATE * CAPTURE_DURATION_SECONDS
    private val captureBuffer = ShortArray(maxSamples)
    private val rawReadChunk = ShortArray(4096)

    @Volatile
    private var keepCapturing = false
    @Volatile
    private var activeRecord: AudioRecord? = null
    @Volatile
    private var lastCaptureTimestampMs = 0L

    private var monitorJob: Job? = null

    fun onDimmedStateChanged(isDimmed: Boolean, isSystemIdle: () -> Boolean) {
        if (!isDimmed) {
            stopImmediately()
            return
        }
        if (monitorJob?.isActive == true) return

        monitorJob = scope.launch {
            while (isActive) {
                val now = System.currentTimeMillis()
                val cooldownOk = now - lastCaptureTimestampMs >= CAPTURE_COOLDOWN_MS
                if (cooldownOk && isWithinCaptureWindow(now) && isSystemIdle() && hasMicPermission()) {
                    captureOnceIfIdle(isSystemIdle)
                }
                delay(CHECK_INTERVAL_MS)
            }
        }
    }

    fun stopImmediately() {
        keepCapturing = false
        monitorJob?.cancel()
        monitorJob = null
        val rec = activeRecord
        if (rec != null) {
            scope.launch {
                runCatching { rec.stop() }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun captureOnceIfIdle(isSystemIdle: () -> Boolean) {
        coordinator.tryWithMicLock {
            if (!isSystemIdle()) return@tryWithMicLock

            val opened = openAudioRecordWithFallback() ?: return@tryWithMicLock
            val rec = opened.first
            val actualRate = opened.second
            val chunkSamples = opened.third
            activeRecord = rec
            var totalWritten = 0
            var completedCleanly = false

            try {
                bluetoothRouter.findBuiltInMic()?.let { rec.setPreferredDevice(it) }
                rec.startRecording()
                keepCapturing = true

                while (scope.isActive && keepCapturing && totalWritten < maxSamples) {
                    if (!isSystemIdle()) break
                    val remaining = maxSamples - totalWritten
                    val toRead = min(chunkSamples, remaining)
                    val read = if (actualRate == PcmAudioProcessor.SAMPLE_RATE) {
                        rec.read(captureBuffer, totalWritten, toRead)
                    } else {
                        rec.read(rawReadChunk, 0, min(toRead, rawReadChunk.size))
                    }
                    if (read > 0) {
                        val written = if (actualRate == PcmAudioProcessor.SAMPLE_RATE) {
                            read
                        } else {
                            PcmAudioProcessor.resampleLinear(
                                src = rawReadChunk,
                                srcOffset = 0,
                                srcLength = read,
                                srcRate = actualRate,
                                dst = captureBuffer,
                                dstOffset = totalWritten,
                                dstMaxLength = maxSamples - totalWritten,
                                dstRate = PcmAudioProcessor.SAMPLE_RATE
                            )
                        }
                        totalWritten += written
                    } else if (read < 0) {
                        break
                    }
                }
                completedCleanly = keepCapturing && isSystemIdle() && totalWritten >= maxSamples
            } catch (e: Exception) {
                AppLogger.warn("AmbientNoise", "Lỗi thu nhiễu nền: ${e.message}")
            } finally {
                keepCapturing = false
                activeRecord = null
                runCatching {
                    rec.stop()
                    rec.release()
                }
            }

            if (completedCleanly) {
                val now = System.currentTimeMillis()
                lastCaptureTimestampMs = now
                voiceDebugArchiveRepository.archiveAmbientNoiseAsync(
                    pcmCopy = captureBuffer.copyOf(totalWritten),
                    sampleRate = PcmAudioProcessor.SAMPLE_RATE,
                    timestampMs = now
                )
            }
        }
    }

    private fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    private fun openAudioRecordWithFallback(): Triple<AudioRecord, Int, Int>? {
        val candidates = intArrayOf(PcmAudioProcessor.SAMPLE_RATE, 16000, 48000, 44100)
        for (rate in candidates) {
            val minBytes = AudioRecord.getMinBufferSize(
                rate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBytes <= 0) continue
            val chunk = (minBytes / 2).coerceIn(512, rawReadChunk.size)
            val rec = runCatching {
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    rate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    chunk * 4
                )
            }.getOrNull()
            if (rec != null && rec.state == AudioRecord.STATE_INITIALIZED) {
                return Triple(rec, rate, chunk)
            }
            runCatching { rec?.release() }
        }
        return null
    }

    companion object {
        const val CAPTURE_DURATION_SECONDS = 4
        private const val CAPTURE_COOLDOWN_MS = 60 * 60_000L // 1 giờ
        private const val CHECK_INTERVAL_MS = 60_000L

        internal fun isWithinCaptureWindow(nowMs: Long): Boolean {
            val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
            val dayOfWeek = cal.get(Calendar.DAY_OF_WEEK)
            if (dayOfWeek !in Calendar.MONDAY..Calendar.FRIDAY) return false

            val minuteOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
            val inMorning = minuteOfDay in (8 * 60 + 30) until (11 * 60 + 30)
            val inAfternoon = minuteOfDay in (14 * 60) until (16 * 60)
            return inMorning || inAfternoon
        }
    }
}
