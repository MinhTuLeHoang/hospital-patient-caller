package com.hospital.patientcaller.audio

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.DynamicsProcessing
import com.hospital.patientcaller.data.AppLogger
import com.hospital.patientcaller.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.max

/**
 * Nói gì phát đó trực tiếp ra loa Bluetooth + DynamicsProcessing Limiter chặn trần.
 * Vòng lặp Zero-Allocation: tái sử dụng hoàn toàn mảng đệm ShortArray cấp phát sẵn.
 */
class LiveIntercomEngine(
    private val settingsRepository: SettingsRepository,
    private val bluetoothRouter: BluetoothRouter,
    private val noiseFilterProcessor: NoiseFilterProcessor,
    private val coordinator: AudioSessionCoordinator
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var streamJob: Job? = null
    private var clearErrorJob: Job? = null

    @Volatile
    private var activeRecord: AudioRecord? = null

    private val _isLiveActive = MutableStateFlow(false)
    val isLiveActive: StateFlow<Boolean> = _isLiveActive.asStateFlow()

    private val _micRmsNormalized = MutableStateFlow(0f)
    val micRmsNormalized: StateFlow<Float> = _micRmsNormalized.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val minTrackBufBytes = AudioTrack.getMinBufferSize(
        PcmAudioProcessor.SAMPLE_RATE,
        AudioFormat.CHANNEL_OUT_MONO,
        AudioFormat.ENCODING_PCM_16BIT
    ).coerceAtLeast(2048)

    // Đệm đủ lớn cho cả fallback sample rate 48kHz (gấp đôi 24kHz)
    private val maxFrameSamples = max(minTrackBufBytes, 4096)
    private val sharedFrameBuffer = ShortArray(maxFrameSamples)
    private val resampledBuffer = ShortArray(maxFrameSamples)

    @SuppressLint("MissingPermission")
    fun startLive() {
        if (_isLiveActive.value) return
        _errorMessage.value = null
        clearErrorJob?.cancel()

        val previousJob = streamJob
        streamJob = scope.launch {
            previousJob?.join()
            coordinator.withMicLock {
                val settings = settingsRepository.awaitLoaded()
                var audioRecord: AudioRecord? = null
                var audioTrack: AudioTrack? = null
                var limiter: DynamicsProcessing? = null

                try {
                    val (rec, actualRate, readSamples) = openAudioRecordWithFallback() ?: run {
                        emitError("Không thể khởi tạo micro.")
                        AppLogger.error("LiveIntercom", "Tất cả sample rate AudioRecord đều thất bại")
                        return@withMicLock
                    }
                    audioRecord = rec
                    activeRecord = rec

                    bluetoothRouter.findBuiltInMic()?.let { mic ->
                        rec.setPreferredDevice(mic)
                    }

                    audioTrack = AudioTrack.Builder()
                        .setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build()
                        )
                        .setAudioFormat(
                            AudioFormat.Builder()
                                .setSampleRate(PcmAudioProcessor.SAMPLE_RATE)
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                .build()
                        )
                        .setBufferSizeInBytes(maxFrameSamples * 2)
                        .setTransferMode(AudioTrack.MODE_STREAM)
                        .build()

                    if (audioTrack.state != AudioTrack.STATE_INITIALIZED) {
                        emitError("Không thể khởi tạo loa phát.")
                        AppLogger.error("LiveIntercom", "AudioTrack STATE_UNINITIALIZED")
                        return@withMicLock
                    }

                    bluetoothRouter.applyPreferredDevice(audioTrack, settings.preferredBluetoothAddress)
                    noiseFilterProcessor.resetFilterState()
                    noiseFilterProcessor.attachHardwareEffects(
                        audioSessionId = audioRecord.audioSessionId,
                        enableNoiseSuppressor = settings.enableHardwareNoiseSuppressor,
                        enableEchoCanceler = settings.enableEchoCanceler
                    )
                    limiter = PcmAudioProcessor.attachLimiter(audioTrack.audioSessionId, settings)

                    audioRecord.startRecording()
                    audioTrack.play()
                    _isLiveActive.value = true

                    while (isActive && _isLiveActive.value) {
                        val readCount = audioRecord.read(sharedFrameBuffer, 0, readSamples)
                        if (readCount > 0) {
                            val liveSettings = settingsRepository.settingsFlow.value
                            val outBuf: ShortArray
                            val outLen: Int
                            if (actualRate == PcmAudioProcessor.SAMPLE_RATE) {
                                outBuf = sharedFrameBuffer
                                outLen = readCount
                            } else {
                                outBuf = resampledBuffer
                                outLen = PcmAudioProcessor.resampleLinear(
                                    src = sharedFrameBuffer,
                                    srcOffset = 0,
                                    srcLength = readCount,
                                    srcRate = actualRate,
                                    dst = resampledBuffer,
                                    dstOffset = 0,
                                    dstMaxLength = resampledBuffer.size,
                                    dstRate = PcmAudioProcessor.SAMPLE_RATE
                                )
                            }

                            noiseFilterProcessor.processInPlace(
                                buffer = outBuf,
                                offset = 0,
                                length = outLen,
                                sampleRate = PcmAudioProcessor.SAMPLE_RATE,
                                level = liveSettings.noiseReductionLevel
                            )
                            PcmAudioProcessor.applyGainInPlace(
                                buffer = outBuf,
                                offset = 0,
                                length = outLen,
                                gainFactor = liveSettings.micGainFactor
                            )
                            _micRmsNormalized.value = PcmAudioProcessor.computeNormalizedRms(
                                outBuf, 0, outLen
                            )
                            audioTrack.write(outBuf, 0, outLen)
                        } else if (readCount < 0) {
                            AppLogger.warn("LiveIntercom", "AudioRecord.read trả về mã lỗi $readCount")
                            break
                        }
                    }
                } catch (e: Exception) {
                    emitError(e.message ?: "Lỗi luồng nói trực tiếp")
                    AppLogger.error("LiveIntercom", "Lỗi luồng nói trực tiếp", e)
                } finally {
                    _isLiveActive.value = false
                    _micRmsNormalized.value = 0f
                    activeRecord = null
                    noiseFilterProcessor.releaseHardwareEffects()
                    runCatching { limiter?.release() }
                    runCatching {
                        audioRecord?.stop()
                        audioRecord?.release()
                    }
                    runCatching {
                        audioTrack?.pause()
                        audioTrack?.flush()
                        audioTrack?.release()
                    }
                }
            }
        }
    }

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
            val bufSamples = (minBytes / 2).coerceIn(512, maxFrameSamples)
            val rec = runCatching {
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                    rate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufSamples * 2
                )
            }.getOrNull()
            if (rec != null && rec.state == AudioRecord.STATE_INITIALIZED) {
                if (rate != PcmAudioProcessor.SAMPLE_RATE) {
                    AppLogger.warn("LiveIntercom", "Micro không hỗ trợ 24kHz, dùng fallback ${rate}Hz")
                }
                return Triple(rec, rate, bufSamples)
            }
            runCatching { rec?.release() }
        }
        return null
    }

    fun stopLive() {
        _isLiveActive.value = false
        runCatching { activeRecord?.stop() }
        streamJob?.cancel()
    }

    suspend fun stopLiveAndWait() {
        stopLive()
        streamJob?.join()
    }

    private fun emitError(msg: String) {
        _errorMessage.value = msg
        clearErrorJob?.cancel()
        clearErrorJob = scope.launch {
            val durationMs = settingsRepository.settingsFlow.value.statusMessageDurationSeconds
                .coerceIn(1, 15) * 1000L
            delay(durationMs)
            if (_errorMessage.value == msg) {
                _errorMessage.value = null
            }
        }
    }

    fun clearError() {
        clearErrorJob?.cancel()
        _errorMessage.value = null
    }
}
