package com.hospital.patientcaller.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.DynamicsProcessing
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.hospital.patientcaller.data.AppSettings
import com.hospital.patientcaller.data.HistoryRepository
import com.hospital.patientcaller.data.PatientCallRecord
import com.hospital.patientcaller.data.SettingsRepository
import kotlinx.coroutines.CompletableDeferred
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
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Locale
import kotlin.math.min

/**
 * Hybrid Audio Splicing Engine:
 * - Pre-render câu mẫu tĩnh (Prefix/Suffix) bằng TextToSpeech ra file WAV trong cacheDir.
 * - Ghi âm tên bệnh nhân với vòng lặp Zero-Allocation, khử nhiễu, cắt khoảng lặng, chuẩn hóa RMS.
 * - Ghép [Prefix] + [Padding] + [Tên bệnh nhân] + [Padding] + [Suffix] và phát lặp K lần qua Bluetooth.
 */
class HybridAnnouncerEngine(
    private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val historyRepository: HistoryRepository,
    private val bluetoothRouter: BluetoothRouter,
    private val noiseFilterProcessor: NoiseFilterProcessor
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _isRecordingName = MutableStateFlow(false)
    val isRecordingName: StateFlow<Boolean> = _isRecordingName.asStateFlow()

    private val _isPlayingAnnouncement = MutableStateFlow(false)
    val isPlayingAnnouncement: StateFlow<Boolean> = _isPlayingAnnouncement.asStateFlow()

    private val _micRmsNormalized = MutableStateFlow(0f)
    val micRmsNormalized: StateFlow<Float> = _micRmsNormalized.asStateFlow()

    private val _isTtsReady = MutableStateFlow(false)
    val isTtsReady: StateFlow<Boolean> = _isTtsReady.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    // Pre-allocated buffers (Zero-Allocation trong quá trình ghi/xử lý/phát)
    private val maxRecordSamples = PcmAudioProcessor.SAMPLE_RATE * 15 // Tối đa 15 giây tên bệnh nhân
    private val recordBuffer = ShortArray(maxRecordSamples)
    private var recordedSampleCount = 0

    private val maxTtsSamples = PcmAudioProcessor.SAMPLE_RATE * 10 // Tối đa 10 giây cho mỗi đoạn TTS
    private val prefixBuffer = ShortArray(maxTtsSamples)
    private var prefixSampleCount = 0
    private val suffixBuffer = ShortArray(maxTtsSamples)
    private var suffixSampleCount = 0

    private val silenceBuffer = ShortArray(PcmAudioProcessor.SAMPLE_RATE) // Tối đa 1 giây khoảng nghỉ
    private val trimBounds = IntArray(2)
    private val replayBuffer = ShortArray(maxRecordSamples)

    private val minRecordBufBytes = AudioRecord.getMinBufferSize(
        PcmAudioProcessor.SAMPLE_RATE,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT
    ).coerceAtLeast(2048)
    private val readChunkSamples = minRecordBufBytes / 2

    private val prefixFile: File get() = File(context.cacheDir, "tts_prefix.wav")
    private val suffixFile: File get() = File(context.cacheDir, "tts_suffix.wav")
    private val ttsKeyFile: File get() = File(context.cacheDir, "tts_cache_key.txt")

    private var tts: TextToSpeech? = null
    private var lastRenderedKey: String? = null
    private var ttsInitDeferred: CompletableDeferred<Boolean>? = null
    private var pendingUtterances = mutableMapOf<String, CompletableDeferred<Boolean>>()

    private var recordJob: Job? = null
    private var playbackJob: Job? = null

    /**
     * Lazy init trên Dispatchers.IO (không chạy trên Main Thread lúc mở app).
     */
    fun ensureInitializedAsync() {
        scope.launch {
            ensureTtsReady()
            ensureTemplatesRendered(settingsRepository.settingsFlow.value)
        }
    }

    private suspend fun ensureTtsReady(): Boolean {
        if (_isTtsReady.value && tts != null) return true
        ttsInitDeferred?.let { return it.await() }

        val deferred = CompletableDeferred<Boolean>()
        ttsInitDeferred = deferred

        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val viLocale = Locale("vi", "VN")
                val langRes = tts?.setLanguage(viLocale)
                if (langRes == TextToSpeech.LANG_MISSING_DATA || langRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts?.setLanguage(Locale.getDefault())
                }
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {
                        utteranceId?.let { pendingUtterances.remove(it)?.complete(true) }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        utteranceId?.let { pendingUtterances.remove(it)?.complete(false) }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        utteranceId?.let { pendingUtterances.remove(it)?.complete(false) }
                    }
                })
                _isTtsReady.value = true
                deferred.complete(true)
            } else {
                _isTtsReady.value = false
                deferred.complete(false)
            }
        }
        return deferred.await()
    }

    suspend fun ensureTemplatesRendered(settings: AppSettings) {
        val key = "${settings.prefixText}|${settings.suffixText}|${settings.ttsSpeechRate}|${settings.ttsPitch}"
        if (lastRenderedKey == null && ttsKeyFile.exists()) {
            lastRenderedKey = runCatching { ttsKeyFile.readText() }.getOrNull()
        }

        val cacheValid = lastRenderedKey == key && prefixFile.exists() && suffixFile.exists()
        if (!cacheValid) {
            if (ensureTtsReady()) {
                val engine = tts ?: return
                engine.setSpeechRate(settings.ttsSpeechRate)
                engine.setPitch(settings.ttsPitch)

                if (settings.prefixText.isNotBlank()) {
                    synthesizeBlocking(engine, settings.prefixText, prefixFile, "utt_prefix")
                } else {
                    prefixSampleCount = 0
                }

                if (settings.suffixText.isNotBlank()) {
                    synthesizeBlocking(engine, settings.suffixText, suffixFile, "utt_suffix")
                } else {
                    suffixSampleCount = 0
                }

                lastRenderedKey = key
                runCatching { ttsKeyFile.writeText(key) }
            }
        }

        prefixSampleCount = if (settings.prefixText.isNotBlank() && prefixFile.exists()) {
            PcmAudioProcessor.readWavIntoBuffer(prefixFile, prefixBuffer, PcmAudioProcessor.SAMPLE_RATE)
        } else {
            0
        }
        suffixSampleCount = if (settings.suffixText.isNotBlank() && suffixFile.exists()) {
            PcmAudioProcessor.readWavIntoBuffer(suffixFile, suffixBuffer, PcmAudioProcessor.SAMPLE_RATE)
        } else {
            0
        }
    }

    private suspend fun synthesizeBlocking(
        engine: TextToSpeech,
        text: String,
        outFile: File,
        utteranceId: String
    ): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        pendingUtterances[utteranceId] = deferred
        val res = engine.synthesizeToFile(text, null, outFile, utteranceId)
        if (res != TextToSpeech.SUCCESS) {
            pendingUtterances.remove(utteranceId)
            return false
        }
        return withTimeoutOrNull(8000L) { deferred.await() } ?: false
    }

    @SuppressLint("MissingPermission")
    fun startRecordingName() {
        if (_isRecordingName.value) return
        stopPlayback()
        _statusMessage.value = null
        recordedSampleCount = 0

        recordJob = scope.launch {
            val settings = settingsRepository.settingsFlow.value
            var audioRecord: AudioRecord? = null
            try {
                audioRecord = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    PcmAudioProcessor.SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    readChunkSamples * 4
                )
                if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
                    _statusMessage.value = "Không thể mở micro."
                    return@launch
                }

                noiseFilterProcessor.resetFilterState()
                noiseFilterProcessor.attachHardwareEffects(
                    audioSessionId = audioRecord.audioSessionId,
                    enableNoiseSuppressor = settings.enableHardwareNoiseSuppressor,
                    enableEchoCanceler = settings.enableEchoCanceler
                )

                audioRecord.startRecording()
                _isRecordingName.value = true

                while (isActive && _isRecordingName.value && recordedSampleCount < maxRecordSamples) {
                    val toRead = min(readChunkSamples, maxRecordSamples - recordedSampleCount)
                    val read = audioRecord.read(recordBuffer, recordedSampleCount, toRead)
                    if (read > 0) {
                        val liveSettings = settingsRepository.settingsFlow.value
                        noiseFilterProcessor.processInPlace(
                            buffer = recordBuffer,
                            offset = recordedSampleCount,
                            length = read,
                            sampleRate = PcmAudioProcessor.SAMPLE_RATE,
                            level = liveSettings.noiseReductionLevel
                        )
                        PcmAudioProcessor.applyGainInPlace(
                            buffer = recordBuffer,
                            offset = recordedSampleCount,
                            length = read,
                            gainFactor = liveSettings.micGainFactor
                        )
                        _micRmsNormalized.value = PcmAudioProcessor.computeNormalizedRms(
                            recordBuffer, recordedSampleCount, read
                        )
                        recordedSampleCount += read
                    }
                }
            } catch (e: Exception) {
                _statusMessage.value = e.message ?: "Lỗi ghi âm tên bệnh nhân"
            } finally {
                _isRecordingName.value = false
                _micRmsNormalized.value = 0f
                noiseFilterProcessor.releaseHardwareEffects()
                runCatching {
                    audioRecord?.stop()
                    audioRecord?.release()
                }
            }
        }
    }

    fun stopRecordingAndAnnounce() {
        if (!_isRecordingName.value) return
        _isRecordingName.value = false

        scope.launch {
            recordJob?.join()
            val totalRecorded = recordedSampleCount
            if (totalRecorded <= PcmAudioProcessor.SAMPLE_RATE / 10) {
                _statusMessage.value = "Đoạn ghi âm quá ngắn."
                return@launch
            }

            val settings = settingsRepository.settingsFlow.value
            PcmAudioProcessor.findTrimBounds(
                buffer = recordBuffer,
                length = totalRecorded,
                sampleRate = PcmAudioProcessor.SAMPLE_RATE,
                thresholdDb = settings.silenceTrimThresholdDb,
                outBounds = trimBounds
            )
            val trimStart = trimBounds[0]
            val trimLength = trimBounds[1] - trimStart
            if (trimLength <= PcmAudioProcessor.SAMPLE_RATE / 15) {
                _statusMessage.value = "Không phát hiện giọng nói."
                return@launch
            }

            PcmAudioProcessor.normalizeRmsInPlace(
                buffer = recordBuffer,
                offset = trimStart,
                length = trimLength,
                targetRmsDb = settings.targetRmsDb
            )

            val callId = historyRepository.generateCallId()
            val wavFile = historyRepository.createNewWavFile(callId)
            PcmAudioProcessor.writeWavFile(
                file = wavFile,
                pcm = recordBuffer,
                offset = trimStart,
                length = trimLength,
                sampleRate = PcmAudioProcessor.SAMPLE_RATE
            )

            val count = historyRepository.history.value.size + 1
            historyRepository.addCallRecord(
                id = callId,
                label = "Bệnh nhân #$count",
                wavFilePath = wavFile.absolutePath,
                initialCallCount = settings.repeatCount,
                maxHistoryCount = settings.maxHistoryCount
            )

            playSplicedAnnouncement(
                nameBuffer = recordBuffer,
                nameOffset = trimStart,
                nameLength = trimLength,
                settings = settings
            )
        }
    }

    fun replayCall(record: PatientCallRecord) {
        stopPlayback()
        playbackJob = scope.launch {
            val file = File(record.wavFilePath)
            if (!file.exists()) {
                _statusMessage.value = "Không tìm thấy file ghi âm."
                return@launch
            }
            val loadedSamples = PcmAudioProcessor.readWavIntoBuffer(
                file = file,
                outBuffer = replayBuffer,
                targetSampleRate = PcmAudioProcessor.SAMPLE_RATE
            )
            if (loadedSamples <= 0) {
                _statusMessage.value = "File ghi âm rỗng."
                return@launch
            }
            val settings = settingsRepository.settingsFlow.value
            historyRepository.incrementCallCount(record.id)
            playSplicedInternal(
                nameBuffer = replayBuffer,
                nameOffset = 0,
                nameLength = loadedSamples,
                settings = settings
            )
        }
    }

    private fun playSplicedAnnouncement(
        nameBuffer: ShortArray,
        nameOffset: Int,
        nameLength: Int,
        settings: AppSettings
    ) {
        stopPlayback()
        playbackJob = scope.launch {
            playSplicedInternal(nameBuffer, nameOffset, nameLength, settings)
        }
    }

    private suspend fun playSplicedInternal(
        nameBuffer: ShortArray,
        nameOffset: Int,
        nameLength: Int,
        settings: AppSettings
    ) {
        ensureTemplatesRendered(settings)

        val paddingSamples = ((settings.splicePaddingMs * PcmAudioProcessor.SAMPLE_RATE) / 1000L)
            .toInt()
            .coerceIn(0, silenceBuffer.size)

        val minTrackBytes = AudioTrack.getMinBufferSize(
            PcmAudioProcessor.SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        var audioTrack: AudioTrack? = null
        var limiter: DynamicsProcessing? = null

        try {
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
                .setBufferSizeInBytes(minTrackBytes * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            if (audioTrack.state != AudioTrack.STATE_INITIALIZED) {
                _statusMessage.value = "Không thể mở loa phát."
                return
            }

            bluetoothRouter.applyPreferredDevice(audioTrack, settings.preferredBluetoothAddress)
            limiter = PcmAudioProcessor.attachLimiter(audioTrack.audioSessionId, settings)

            _isPlayingAnnouncement.value = true
            audioTrack.play()

            val repeats = settings.repeatCount.coerceIn(1, 5)
            for (i in 0 until repeats) {
                if (!playbackJobActive()) break

                if (prefixSampleCount > 0) {
                    writeChunked(audioTrack, prefixBuffer, 0, prefixSampleCount)
                }
                if (paddingSamples > 0 && prefixSampleCount > 0) {
                    writeChunked(audioTrack, silenceBuffer, 0, paddingSamples)
                }

                writeChunked(audioTrack, nameBuffer, nameOffset, nameLength)

                if (paddingSamples > 0 && suffixSampleCount > 0) {
                    writeChunked(audioTrack, silenceBuffer, 0, paddingSamples)
                }
                if (suffixSampleCount > 0) {
                    writeChunked(audioTrack, suffixBuffer, 0, suffixSampleCount)
                }

                if (i < repeats - 1 && playbackJobActive()) {
                    delay(settings.repeatIntervalMs)
                }
            }
        } catch (e: Exception) {
            _statusMessage.value = e.message ?: "Lỗi phát thông báo"
        } finally {
            _isPlayingAnnouncement.value = false
            runCatching { limiter?.release() }
            runCatching {
                audioTrack?.pause()
                audioTrack?.flush()
                audioTrack?.release()
            }
        }
    }

    private fun playbackJobActive(): Boolean = playbackJob?.isActive == true

    private fun writeChunked(track: AudioTrack, data: ShortArray, offset: Int, length: Int) {
        var written = 0
        val chunk = 1024
        while (written < length && playbackJobActive()) {
            val count = min(chunk, length - written)
            val res = track.write(data, offset + written, count)
            if (res <= 0) break
            written += res
        }
    }

    fun stopPlayback() {
        playbackJob?.cancel()
        playbackJob = null
        _isPlayingAnnouncement.value = false
    }

    fun release() {
        stopPlayback()
        recordJob?.cancel()
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
    }
}
