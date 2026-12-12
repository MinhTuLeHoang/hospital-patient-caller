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
import com.hospital.patientcaller.data.AppLogger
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
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min

/**
 * Hybrid Audio Splicing Engine:
 * - Pre-render câu mẫu tĩnh (Prefix/Suffix) bằng TextToSpeech ra file WAV trong cacheDir.
 * - Ghi âm tên bệnh nhân với vòng lặp Zero-Allocation, khử nhiễu, cắt khoảng lặng, chuẩn hóa RMS.
 * - Ghép [Lead-in] + [Prefix] + [Padding] + [Tên bệnh nhân] + [Padding] + [Suffix] và phát lặp K lần qua Bluetooth.
 */
class HybridAnnouncerEngine(
    private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val historyRepository: HistoryRepository,
    private val bluetoothRouter: BluetoothRouter,
    private val noiseFilterProcessor: NoiseFilterProcessor,
    private val coordinator: AudioSessionCoordinator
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
    private val rawReadChunk = ShortArray(4096)

    private val prefixFile: File get() = File(context.cacheDir, "tts_prefix.wav")
    private val suffixFile: File get() = File(context.cacheDir, "tts_suffix.wav")
    private val ttsKeyFile: File get() = File(context.cacheDir, "tts_cache_key.txt")

    private var tts: TextToSpeech? = null
    private var lastRenderedKey: String? = null
    private var ttsInitDeferred: CompletableDeferred<Boolean>? = null
    private val pendingUtterances = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()

    @Volatile
    private var activeRecord: AudioRecord? = null
    private var recordJob: Job? = null
    private var playbackJob: Job? = null
    private var clearMessageJob: Job? = null

    /**
     * Lazy init trên Dispatchers.IO (không chạy trên Main Thread lúc mở app).
     */
    fun ensureInitializedAsync() {
        scope.launch {
            val loadedSettings = settingsRepository.awaitLoaded()
            ensureTtsReady()
            ensureTemplatesRendered(loadedSettings)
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
                    AppLogger.warn("HybridTTS", "Máy thiếu gói giọng Tiếng Việt (vi-VN), dùng ngôn ngữ mặc định")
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
                        AppLogger.error("HybridTTS", "Lỗi tổng hợp TTS utterance=$utteranceId code=$errorCode")
                        utteranceId?.let { pendingUtterances.remove(it)?.complete(false) }
                    }
                })
                _isTtsReady.value = true
                deferred.complete(true)
            } else {
                AppLogger.error("HybridTTS", "TextToSpeech khởi tạo thất bại (status=$status)")
                _isTtsReady.value = false
                deferred.complete(false)
            }
        }
        return deferred.await()
    }

    suspend fun ensureTemplatesRendered(settings: AppSettings) {
        val key = "${settings.prefixText}|${settings.suffixText}|${settings.ttsSpeechRate}|${settings.ttsPitch}|${settings.targetRmsDb}"
        if (lastRenderedKey == null && ttsKeyFile.exists()) {
            lastRenderedKey = runCatching { ttsKeyFile.readText() }.getOrNull()
        }

        val cacheValid = lastRenderedKey == key && prefixFile.exists() && suffixFile.exists()
        if (!cacheValid) {
            if (ensureTtsReady()) {
                val engine = tts ?: return
                engine.setSpeechRate(settings.ttsSpeechRate)
                engine.setPitch(settings.ttsPitch)

                var allOk = true
                if (settings.prefixText.isNotBlank()) {
                    allOk = allOk && synthesizeBlocking(engine, settings.prefixText, prefixFile, "utt_prefix")
                } else {
                    prefixSampleCount = 0
                }

                if (settings.suffixText.isNotBlank()) {
                    allOk = allOk && synthesizeBlocking(engine, settings.suffixText, suffixFile, "utt_suffix")
                } else {
                    suffixSampleCount = 0
                }

                if (allOk) {
                    lastRenderedKey = key
                    runCatching { ttsKeyFile.writeText(key) }
                }
            }
        }

        prefixSampleCount = if (settings.prefixText.isNotBlank() && prefixFile.exists()) {
            val count = PcmAudioProcessor.readWavIntoBuffer(prefixFile, prefixBuffer, PcmAudioProcessor.SAMPLE_RATE)
            PcmAudioProcessor.normalizeRmsInPlace(prefixBuffer, 0, count, settings.targetRmsDb)
            count
        } else {
            0
        }
        suffixSampleCount = if (settings.suffixText.isNotBlank() && suffixFile.exists()) {
            val count = PcmAudioProcessor.readWavIntoBuffer(suffixFile, suffixBuffer, PcmAudioProcessor.SAMPLE_RATE)
            PcmAudioProcessor.normalizeRmsInPlace(suffixBuffer, 0, count, settings.targetRmsDb)
            count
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
            AppLogger.error("HybridTTS", "synthesizeToFile thất bại cho '$text' (code=$res)")
            return false
        }
        val ok = withTimeoutOrNull(8000L) { deferred.await() } ?: false
        if (!ok) {
            pendingUtterances.remove(utteranceId)
            AppLogger.warn("HybridTTS", "Quá thời gian tổng hợp TTS cho '$text'")
        }
        return ok
    }

    @SuppressLint("MissingPermission")
    fun startRecordingName() {
        if (_isRecordingName.value) return
        stopPlayback()
        clearStatusMessage()
        recordedSampleCount = 0

        val prevRecordJob = recordJob
        recordJob = scope.launch {
            prevRecordJob?.join()
            coordinator.withMicLock {
                val settings = settingsRepository.awaitLoaded()
                var audioRecord: AudioRecord? = null
                try {
                    val opened = openAudioRecordWithFallback() ?: run {
                        emitStatus("Không thể mở micro.")
                        AppLogger.error("HybridRecord", "Tất cả sample rate AudioRecord đều thất bại")
                        return@withMicLock
                    }
                    audioRecord = opened.first
                    val actualRate = opened.second
                    val chunkSamples = opened.third
                    activeRecord = audioRecord

                    bluetoothRouter.findBuiltInMic()?.let { mic ->
                        audioRecord.setPreferredDevice(mic)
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
                        val remaining = maxRecordSamples - recordedSampleCount
                        val toRead = min(chunkSamples, remaining)
                        val read = if (actualRate == PcmAudioProcessor.SAMPLE_RATE) {
                            audioRecord.read(recordBuffer, recordedSampleCount, toRead)
                        } else {
                            audioRecord.read(rawReadChunk, 0, min(toRead, rawReadChunk.size))
                        }

                        if (read > 0) {
                            val liveSettings = settingsRepository.settingsFlow.value
                            val writtenSamples = if (actualRate == PcmAudioProcessor.SAMPLE_RATE) {
                                read
                            } else {
                                PcmAudioProcessor.resampleLinear(
                                    src = rawReadChunk,
                                    srcOffset = 0,
                                    srcLength = read,
                                    srcRate = actualRate,
                                    dst = recordBuffer,
                                    dstOffset = recordedSampleCount,
                                    dstMaxLength = maxRecordSamples - recordedSampleCount,
                                    dstRate = PcmAudioProcessor.SAMPLE_RATE
                                )
                            }

                            noiseFilterProcessor.processInPlace(
                                buffer = recordBuffer,
                                offset = recordedSampleCount,
                                length = writtenSamples,
                                sampleRate = PcmAudioProcessor.SAMPLE_RATE,
                                level = liveSettings.noiseReductionLevel
                            )
                            _micRmsNormalized.value = PcmAudioProcessor.computeNormalizedRms(
                                recordBuffer, recordedSampleCount, writtenSamples
                            )
                            recordedSampleCount += writtenSamples
                        } else if (read < 0) {
                            AppLogger.warn("HybridRecord", "AudioRecord.read trả về mã lỗi $read")
                            break
                        }
                    }
                } catch (e: Exception) {
                    emitStatus(e.message ?: "Lỗi ghi âm tên bệnh nhân")
                    AppLogger.error("HybridRecord", "Lỗi ghi âm tên bệnh nhân", e)
                } finally {
                    _isRecordingName.value = false
                    _micRmsNormalized.value = 0f
                    activeRecord = null
                    noiseFilterProcessor.releaseHardwareEffects()
                    runCatching {
                        audioRecord?.stop()
                        audioRecord?.release()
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
                if (rate != PcmAudioProcessor.SAMPLE_RATE) {
                    AppLogger.warn("HybridRecord", "Micro không hỗ trợ 24kHz, dùng fallback ${rate}Hz")
                }
                return Triple(rec, rate, chunk)
            }
            runCatching { rec?.release() }
        }
        return null
    }

    fun stopRecordingAndAnnounce() {
        if (!_isRecordingName.value && recordJob?.isActive != true) return
        _isRecordingName.value = false
        runCatching { activeRecord?.stop() }

        scope.launch {
            recordJob?.join()
            val totalRecorded = recordedSampleCount
            if (totalRecorded <= PcmAudioProcessor.SAMPLE_RATE / 10) {
                emitStatus("Đoạn ghi âm quá ngắn.")
                AppLogger.warn("HybridRecord", "Đoạn ghi âm quá ngắn ($totalRecorded samples)")
                return@launch
            }

            val settings = settingsRepository.awaitLoaded()
            // Kích gain tạm thời để phát hiện tiếng nói rõ hơn khi trim, sau đó chuẩn hóa về targetRmsDb
            PcmAudioProcessor.applyGainInPlace(
                buffer = recordBuffer,
                offset = 0,
                length = totalRecorded,
                gainFactor = settings.micGainFactor
            )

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
                emitStatus("Không phát hiện giọng nói.")
                AppLogger.warn(
                    "HybridRecord",
                    "Không phát hiện giọng nói vượt ngưỡng ${settings.silenceTrimThresholdDb}dB"
                )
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

            historyRepository.addCallRecord(
                id = callId,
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
        clearStatusMessage()
        playbackJob = scope.launch {
            val file = File(record.wavFilePath)
            if (!file.exists()) {
                emitStatus("Không tìm thấy file ghi âm.")
                AppLogger.error("HybridReplay", "Thiếu file WAV: ${record.wavFilePath}")
                return@launch
            }
            val loadedSamples = PcmAudioProcessor.readWavIntoBuffer(
                file = file,
                outBuffer = replayBuffer,
                targetSampleRate = PcmAudioProcessor.SAMPLE_RATE
            )
            if (loadedSamples <= 0) {
                emitStatus("File ghi âm rỗng.")
                AppLogger.warn("HybridReplay", "File WAV rỗng: ${record.wavFilePath}")
                return@launch
            }
            val settings = settingsRepository.awaitLoaded()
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

        val leadInSamples = ((settings.leadInSilenceMs * PcmAudioProcessor.SAMPLE_RATE) / 1000L)
            .toInt()
            .coerceIn(0, silenceBuffer.size)

        val minTrackBytes = AudioTrack.getMinBufferSize(
            PcmAudioProcessor.SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        var audioTrack: AudioTrack? = null
        var limiter: DynamicsProcessing? = null
        var totalFramesWritten = 0
        var cancelledByUser = false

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
                emitStatus("Không thể mở loa phát.")
                AppLogger.error("HybridPlay", "AudioTrack STATE_UNINITIALIZED")
                return
            }

            bluetoothRouter.applyPreferredDevice(audioTrack, settings.preferredBluetoothAddress)
            limiter = PcmAudioProcessor.attachLimiter(audioTrack.audioSessionId, settings)

            _isPlayingAnnouncement.value = true
            audioTrack.play()

            // Lead-in silence để loa Bluetooth kịp "thức" trước chữ đầu tiên
            if (leadInSamples > 0) {
                totalFramesWritten += writeChunked(audioTrack, silenceBuffer, 0, leadInSamples)
            }

            val repeats = settings.repeatCount.coerceIn(1, 5)
            for (i in 0 until repeats) {
                if (!playbackJobActive()) {
                    cancelledByUser = true
                    break
                }

                if (prefixSampleCount > 0) {
                    totalFramesWritten += writeChunked(audioTrack, prefixBuffer, 0, prefixSampleCount)
                }
                if (paddingSamples > 0 && prefixSampleCount > 0) {
                    totalFramesWritten += writeChunked(audioTrack, silenceBuffer, 0, paddingSamples)
                }

                totalFramesWritten += writeChunked(audioTrack, nameBuffer, nameOffset, nameLength)

                if (paddingSamples > 0 && suffixSampleCount > 0) {
                    totalFramesWritten += writeChunked(audioTrack, silenceBuffer, 0, paddingSamples)
                }
                if (suffixSampleCount > 0) {
                    totalFramesWritten += writeChunked(audioTrack, suffixBuffer, 0, suffixSampleCount)
                }

                if (i < repeats - 1 && playbackJobActive()) {
                    delay(settings.repeatIntervalMs)
                }
            }

            if (!cancelledByUser && playbackJobActive()) {
                PcmAudioProcessor.awaitPlaybackDrained(
                    track = audioTrack,
                    totalFramesWritten = totalFramesWritten,
                    sampleRate = PcmAudioProcessor.SAMPLE_RATE,
                    isCancelled = { !playbackJobActive() }
                )
            }
        } catch (e: Exception) {
            if (e !is kotlinx.coroutines.CancellationException) {
                emitStatus(e.message ?: "Lỗi phát thông báo")
                AppLogger.error("HybridPlay", "Lỗi phát thông báo", e)
            } else {
                cancelledByUser = true
            }
        } finally {
            _isPlayingAnnouncement.value = false
            runCatching { limiter?.release() }
            runCatching {
                audioTrack?.let { track ->
                    if (cancelledByUser || !playbackJobActive()) {
                        track.pause()
                        track.flush()
                    } else {
                        track.stop()
                    }
                    track.release()
                }
            }
        }
    }

    private fun playbackJobActive(): Boolean = playbackJob?.isActive == true

    private fun writeChunked(track: AudioTrack, data: ShortArray, offset: Int, length: Int): Int {
        var written = 0
        val chunk = 1024
        while (written < length && playbackJobActive()) {
            val count = min(chunk, length - written)
            val res = track.write(data, offset + written, count)
            if (res <= 0) {
                AppLogger.warn("HybridPlay", "AudioTrack.write trả về $res")
                break
            }
            written += res
        }
        return written
    }

    fun stopPlayback() {
        playbackJob?.cancel()
        playbackJob = null
        _isPlayingAnnouncement.value = false
    }

    private fun emitStatus(msg: String) {
        _statusMessage.value = msg
        clearMessageJob?.cancel()
        clearMessageJob = scope.launch {
            delay(3500L)
            if (_statusMessage.value == msg) {
                _statusMessage.value = null
            }
        }
    }

    fun clearStatusMessage() {
        clearMessageJob?.cancel()
        _statusMessage.value = null
    }

    fun release() {
        stopPlayback()
        _isRecordingName.value = false
        runCatching { activeRecord?.stop() }
        recordJob?.cancel()
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        _isTtsReady.value = false
        ttsInitDeferred = null
        lastRenderedKey = null
        pendingUtterances.clear()
    }
}
