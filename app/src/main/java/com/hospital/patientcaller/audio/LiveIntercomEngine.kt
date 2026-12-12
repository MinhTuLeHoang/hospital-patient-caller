package com.hospital.patientcaller.audio

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.DynamicsProcessing
import com.hospital.patientcaller.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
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
    private val noiseFilterProcessor: NoiseFilterProcessor
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var streamJob: Job? = null

    private val _isLiveActive = MutableStateFlow(false)
    val isLiveActive: StateFlow<Boolean> = _isLiveActive.asStateFlow()

    private val _micRmsNormalized = MutableStateFlow(0f)
    val micRmsNormalized: StateFlow<Float> = _micRmsNormalized.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    // Cấp phát sẵn 1 lần duy nhất cho vòng lặp đọc/phát (Zero-Allocation)
    private val minRecordBufBytes = AudioRecord.getMinBufferSize(
        PcmAudioProcessor.SAMPLE_RATE,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT
    ).coerceAtLeast(2048)

    private val minTrackBufBytes = AudioTrack.getMinBufferSize(
        PcmAudioProcessor.SAMPLE_RATE,
        AudioFormat.CHANNEL_OUT_MONO,
        AudioFormat.ENCODING_PCM_16BIT
    ).coerceAtLeast(2048)

    private val frameSampleCount = max(minRecordBufBytes, minTrackBufBytes) / 2
    private val sharedFrameBuffer = ShortArray(frameSampleCount)

    @SuppressLint("MissingPermission")
    fun startLive() {
        if (_isLiveActive.value) return
        _errorMessage.value = null

        streamJob = scope.launch {
            val settings = settingsRepository.settingsFlow.value
            var audioRecord: AudioRecord? = null
            var audioTrack: AudioTrack? = null
            var limiter: DynamicsProcessing? = null

            try {
                audioRecord = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                    PcmAudioProcessor.SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    frameSampleCount * 2
                )

                if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
                    _errorMessage.value = "Không thể khởi tạo micro."
                    return@launch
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
                    .setBufferSizeInBytes(frameSampleCount * 2)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()

                if (audioTrack.state != AudioTrack.STATE_INITIALIZED) {
                    _errorMessage.value = "Không thể khởi tạo loa phát."
                    return@launch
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

                // Vòng lặp Zero-Allocation
                while (isActive && _isLiveActive.value) {
                    val readCount = audioRecord.read(sharedFrameBuffer, 0, frameSampleCount)
                    if (readCount > 0) {
                        val liveSettings = settingsRepository.settingsFlow.value
                        noiseFilterProcessor.processInPlace(
                            buffer = sharedFrameBuffer,
                            offset = 0,
                            length = readCount,
                            sampleRate = PcmAudioProcessor.SAMPLE_RATE,
                            level = liveSettings.noiseReductionLevel
                        )
                        PcmAudioProcessor.applyGainInPlace(
                            buffer = sharedFrameBuffer,
                            offset = 0,
                            length = readCount,
                            gainFactor = liveSettings.micGainFactor
                        )
                        _micRmsNormalized.value = PcmAudioProcessor.computeNormalizedRms(
                            sharedFrameBuffer, 0, readCount
                        )
                        audioTrack.write(sharedFrameBuffer, 0, readCount)
                    }
                }
            } catch (e: Exception) {
                _errorMessage.value = e.message ?: "Lỗi luồng nói trực tiếp"
            } finally {
                _isLiveActive.value = false
                _micRmsNormalized.value = 0f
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

    fun stopLive() {
        _isLiveActive.value = false
        streamJob?.cancel()
        streamJob = null
    }
}
