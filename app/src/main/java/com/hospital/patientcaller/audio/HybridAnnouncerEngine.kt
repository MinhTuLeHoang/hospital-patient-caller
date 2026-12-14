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
import com.hospital.patientcaller.data.VoiceDebugArchiveRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min
import kotlin.math.pow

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
    private val coordinator: AudioSessionCoordinator,
    private val patientNameTranscriber: PatientNameTranscriber,
    private val voiceDebugArchiveRepository: VoiceDebugArchiveRepository? = null
) {
    private val appVersionName: String by lazy {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
        }.getOrDefault("")
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _isRecordingName = MutableStateFlow(false)
    val isRecordingName: StateFlow<Boolean> = _isRecordingName.asStateFlow()

    private val _isPlayingAnnouncement = MutableStateFlow(false)
    val isPlayingAnnouncement: StateFlow<Boolean> = _isPlayingAnnouncement.asStateFlow()

    private val _isTranscribing = MutableStateFlow(false)
    val isTranscribing: StateFlow<Boolean> = _isTranscribing.asStateFlow()

    data class PendingAnnouncementPreview(
        val callId: String,
        val wavFilePath: String,
        val recognizedName: String,
        val remainingSeconds: Int,
        val isPaused: Boolean = false
    )

    data class BatchPatientDraftItem(
        val callId: String,
        val wavFilePath: String,
        val recognizedName: String,
        val defaultLabel: String,
        val useAiVoice: Boolean,
        val roomIndex: Int = 0
    )

    private val _pendingPreview = MutableStateFlow<PendingAnnouncementPreview?>(null)
    val pendingPreview: StateFlow<PendingAnnouncementPreview?> = _pendingPreview.asStateFlow()

    private val _pendingBatchPreview = MutableStateFlow<List<BatchPatientDraftItem>>(emptyList())
    val pendingBatchPreview: StateFlow<List<BatchPatientDraftItem>> = _pendingBatchPreview.asStateFlow()

    private val _batchSplitCount = MutableStateFlow(0)
    val batchSplitCount: StateFlow<Int> = _batchSplitCount.asStateFlow()

    private val _activePlayingId = MutableStateFlow<String?>(null)
    val activePlayingId: StateFlow<String?> = _activePlayingId.asStateFlow()

    private val _queuedIds = MutableStateFlow<Set<String>>(emptySet())
    val queuedIds: StateFlow<Set<String>> = _queuedIds.asStateFlow()

    private val _micRmsNormalized = MutableStateFlow(0f)
    val micRmsNormalized: StateFlow<Float> = _micRmsNormalized.asStateFlow()

    private val _isTtsReady = MutableStateFlow(false)
    val isTtsReady: StateFlow<Boolean> = _isTtsReady.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    // Pre-allocated buffers (Zero-Allocation trong quá trình ghi/xử lý/phát)
    private val maxRecordSamples = PcmAudioProcessor.SAMPLE_RATE * 45 // Tối đa 45 giây (hỗ trợ thu nhiều tên liên tiếp)
    private val recordBuffer = ShortArray(maxRecordSamples)
    private val rawCaptureBuffer = ShortArray(maxRecordSamples)
    private val segmentWorkBuffer = ShortArray(maxRecordSamples)
    private var recordedSampleCount = 0
    private val splitMarkersLock = Any()
    private val splitSampleMarkers = mutableListOf<Int>()

    private val maxTtsSamples = PcmAudioProcessor.SAMPLE_RATE * 10 // Tối đa 10 giây cho mỗi đoạn TTS
    private val prefixBuffer = ShortArray(maxTtsSamples)
    private var prefixSampleCount = 0
    private val suffixBuffer = ShortArray(maxTtsSamples)
    private var suffixSampleCount = 0

    private val silenceBuffer = ShortArray(PcmAudioProcessor.SAMPLE_RATE) // Tối đa 1 giây khoảng nghỉ
    private val trimBounds = IntArray(2)
    private val replayBuffer = ShortArray(maxRecordSamples)
    private val timeStretchBuffer = ShortArray(maxRecordSamples)
    private val rawReadChunk = ShortArray(4096)

    private val prefixFile: File get() = File(context.cacheDir, "tts_prefix.wav")
    private val suffixFile: File get() = File(context.cacheDir, "tts_suffix.wav")
    private val ttsKeyFile: File get() = File(context.cacheDir, "tts_cache_key.txt")

    private var tts: TextToSpeech? = null
    private var lastRenderedKey: String? = null
    private var initializedPreferGoogleTts: Boolean? = null
    private var activeTtsPackage: String? = null
    private var ttsInitDeferred: CompletableDeferred<Boolean>? = null
    private val pendingUtterances = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()

    companion object {
        private const val GOOGLE_TTS_PACKAGE = "com.google.android.tts"
    }

    @Volatile
    private var activeRecord: AudioRecord? = null
    @Volatile
    private var keepCapturingAudio = false
    @Volatile
    private var recordingPressStartedAtMs = 0L
    private var captureStartedSignal: CompletableDeferred<Unit>? = null
    private var recordJob: Job? = null
    @Volatile
    private var playbackJob: Job? = null
    @Volatile
    private var currentItemJob: Job? = null
    private var clearMessageJob: Job? = null
    private var previewCountdownJob: Job? = null

    private data class QueuedAnnouncement(
        val recordId: String,
        val wavFilePath: String,
        val isReplay: Boolean,
        val ttsFullText: String? = null,
        val remainingRepeatsOverride: Int? = null,
        val skipCallCountIncrement: Boolean = false,
        val roomIndexOverride: Int? = null
    )

    private val templateMutex = Mutex()
    private val queueLock = Any()
    private val pendingQueue = ArrayDeque<QueuedAnnouncement>()
    private var isPausedForLive = false
    private var currentPlayingItem: QueuedAnnouncement? = null
    private var currentRepetitionIndex = 0
    private var currentTotalRepeats = 1

    /**
     * Lazy init trên Dispatchers.IO (không chạy trên Main Thread lúc mở app).
     */
    fun ensureInitializedAsync() {
        scope.launch {
            val loadedSettings = settingsRepository.awaitLoaded()
            ensureTtsReady(loadedSettings.preferGoogleTts)
            ensureTemplatesRendered(loadedSettings)
        }
    }

    private fun isGoogleTtsInstalled(): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo(GOOGLE_TTS_PACKAGE, 0)
            true
        }.getOrDefault(false)
    }

    private suspend fun createAndInitTts(enginePackage: String?): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        ttsInitDeferred = deferred
        lateinit var instance: TextToSpeech
        val listener = TextToSpeech.OnInitListener { status ->
            if (status == TextToSpeech.SUCCESS) {
                val viLocale = Locale("vi", "VN")
                val langRes = instance.setLanguage(viLocale)
                if (langRes == TextToSpeech.LANG_MISSING_DATA || langRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                    AppLogger.warn(
                        "HybridTTS",
                        "Engine ${enginePackage ?: "default"} thiếu gói Tiếng Việt (vi-VN), dùng ngôn ngữ mặc định"
                    )
                    instance.setLanguage(Locale.getDefault())
                }
                instance.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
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
                tts = instance
                activeTtsPackage = enginePackage ?: instance.defaultEngine
                _isTtsReady.value = true
                AppLogger.info("HybridTTS", "Khởi tạo TTS thành công: engine=$activeTtsPackage")
                deferred.complete(true)
            } else {
                AppLogger.warn("HybridTTS", "TextToSpeech (${enginePackage ?: "default"}) thất bại (status=$status)")
                runCatching { instance.shutdown() }
                deferred.complete(false)
            }
        }
        instance = if (enginePackage != null) {
            TextToSpeech(context, listener, enginePackage)
        } else {
            TextToSpeech(context, listener)
        }
        return deferred.await()
    }

    private suspend fun ensureTtsReady(
        preferGoogleTts: Boolean = settingsRepository.settingsFlow.value.preferGoogleTts
    ): Boolean {
        if (_isTtsReady.value && tts != null && initializedPreferGoogleTts == preferGoogleTts) {
            return true
        }
        if (tts != null && initializedPreferGoogleTts != preferGoogleTts) {
            runCatching {
                tts?.stop()
                tts?.shutdown()
            }
            tts = null
            _isTtsReady.value = false
            ttsInitDeferred = null
            lastRenderedKey = null
            activeTtsPackage = null
        } else {
            ttsInitDeferred?.let { return it.await() }
        }

        initializedPreferGoogleTts = preferGoogleTts
        val wantGoogle = preferGoogleTts && isGoogleTtsInstalled()
        if (wantGoogle && createAndInitTts(GOOGLE_TTS_PACKAGE)) {
            return true
        }
        val ok = createAndInitTts(null)
        if (!ok) {
            _isTtsReady.value = false
            ttsInitDeferred = null
        }
        return ok
    }

    suspend fun ensureTemplatesRendered(settings: AppSettings) = templateMutex.withLock {
        val effectiveSuffix = settings.effectiveSuffixText()
        val key = "${settings.prefixText}|$effectiveSuffix|${settings.ttsSpeechRate}|${settings.ttsPitch}|${settings.enableVoiceNormalization}|${settings.targetRmsDb}|${settings.nameEmphasisDb}|${settings.preferGoogleTts}"
        if (lastRenderedKey == null && ttsKeyFile.exists()) {
            lastRenderedKey = runCatching { ttsKeyFile.readText() }.getOrNull()
        }

        val cacheValid = lastRenderedKey == key &&
            initializedPreferGoogleTts == settings.preferGoogleTts &&
            prefixFile.exists() &&
            suffixFile.exists()
        if (!cacheValid) {
            if (ensureTtsReady(settings.preferGoogleTts)) {
                val engine = tts ?: return
                engine.setSpeechRate(settings.ttsSpeechRate)
                engine.setPitch(settings.ttsPitch)

                var allOk = true
                if (settings.prefixText.isNotBlank()) {
                    allOk = allOk && synthesizeBlocking(engine, settings.prefixText, prefixFile, "utt_prefix")
                } else {
                    prefixSampleCount = 0
                }

                if (effectiveSuffix.isNotBlank()) {
                    allOk = allOk && synthesizeBlocking(engine, effectiveSuffix, suffixFile, "utt_suffix")
                } else {
                    suffixSampleCount = 0
                }

                if (allOk) {
                    lastRenderedKey = key
                    runCatching { ttsKeyFile.writeText(key) }
                }
            }
        }

        val templateTargetDb = (settings.targetRmsDb - settings.nameEmphasisDb * 0.5f).coerceAtLeast(-28f)
        val templateGain = 10.0f.pow(-settings.nameEmphasisDb / 20.0f).coerceIn(0.25f, 1.0f)
        prefixSampleCount = if (settings.prefixText.isNotBlank() && prefixFile.exists()) {
            val count = PcmAudioProcessor.readWavIntoBuffer(prefixFile, prefixBuffer, PcmAudioProcessor.SAMPLE_RATE)
            if (settings.enableVoiceNormalization) {
                PcmAudioProcessor.normalizeRmsInPlace(prefixBuffer, 0, count, templateTargetDb)
            } else {
                PcmAudioProcessor.applyGainInPlace(prefixBuffer, 0, count, templateGain)
            }
            count
        } else {
            0
        }
        suffixSampleCount = if (effectiveSuffix.isNotBlank() && suffixFile.exists()) {
            val count = PcmAudioProcessor.readWavIntoBuffer(suffixFile, suffixBuffer, PcmAudioProcessor.SAMPLE_RATE)
            if (settings.enableVoiceNormalization) {
                PcmAudioProcessor.normalizeRmsInPlace(suffixBuffer, 0, count, templateTargetDb)
            } else {
                PcmAudioProcessor.applyGainInPlace(suffixBuffer, 0, count, templateGain)
            }
            count
        } else {
            0
        }
        Unit
    }

    private suspend fun synthesizeBlocking(
        engine: TextToSpeech,
        text: String,
        outFile: File,
        utteranceId: String
    ): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        pendingUtterances[utteranceId] = deferred
        val spokenText = if (activeTtsPackage == GOOGLE_TTS_PACKAGE) {
            text
        } else {
            text.lowercase(Locale("vi", "VN"))
        }
        val res = engine.synthesizeToFile(spokenText, null, outFile, utteranceId)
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
        if (_isRecordingName.value || recordJob?.isActive == true) return
        clearStatusMessage()
        recordedSampleCount = 0
        recordingPressStartedAtMs = System.currentTimeMillis()
        synchronized(splitMarkersLock) {
            splitSampleMarkers.clear()
            _batchSplitCount.value = 0
        }
        _isRecordingName.value = true
        val startedSignal = CompletableDeferred<Unit>()
        captureStartedSignal = startedSignal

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
                        startedSignal.complete(Unit)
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
                    keepCapturingAudio = true
                    startedSignal.complete(Unit)

                    while (isActive && keepCapturingAudio && recordedSampleCount < maxRecordSamples) {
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

                            System.arraycopy(
                                recordBuffer,
                                recordedSampleCount,
                                rawCaptureBuffer,
                                recordedSampleCount,
                                writtenSamples
                            )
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
                    startedSignal.complete(Unit)
                    keepCapturingAudio = false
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

    /**
     * Đánh dấu mốc cắt tên bệnh nhân hiện tại trong lúc vẫn đang giữ nút thu (chế độ xoay chiêu nhiều tên).
     * Trả về tổng số tên đã đánh dấu.
     */
    fun markBatchPatientSplit(): Int {
        if (!_isRecordingName.value) return _batchSplitCount.value
        val currentSamples = recordedSampleCount
        val minGapSamples = PcmAudioProcessor.SAMPLE_RATE / 4 // Chống đụng nhầm < 250ms
        return synchronized(splitMarkersLock) {
            val last = splitSampleMarkers.lastOrNull() ?: 0
            if (currentSamples - last >= minGapSamples) {
                splitSampleMarkers.add(currentSamples)
                _batchSplitCount.value = splitSampleMarkers.size
            }
            splitSampleMarkers.size
        }
    }

    fun cancelRecording() {
        if (!_isRecordingName.value && recordJob?.isActive != true) return
        _isRecordingName.value = false
        keepCapturingAudio = false
        _micRmsNormalized.value = 0f
        synchronized(splitMarkersLock) {
            splitSampleMarkers.clear()
            _batchSplitCount.value = 0
        }
        emitStatus("Đã hủy lượt thu.")

        // Đẩy AudioRecord.stop() sang Dispatchers.IO để Main Thread phản hồi tức thì (< 1ms)
        val jobToCancel = recordJob
        val recToStop = activeRecord
        scope.launch {
            runCatching { recToStop?.stop() }
            jobToCancel?.cancel()
            recordedSampleCount = 0
        }
    }

    fun stopRecordingAndAnnounce() {
        if (!_isRecordingName.value && recordJob?.isActive != true) return
        val holdDurationMs = System.currentTimeMillis() - recordingPressStartedAtMs
        _isRecordingName.value = false

        scope.launch {
            val settings = settingsRepository.awaitLoaded()
            if (holdDurationMs < settings.minHoldDurationMs) {
                keepCapturingAudio = false
                _micRmsNormalized.value = 0f
                synchronized(splitMarkersLock) {
                    splitSampleMarkers.clear()
                    _batchSplitCount.value = 0
                }
                runCatching { activeRecord?.stop() }
                recordJob?.cancel()
                recordedSampleCount = 0
                emitStatus("Nhấn giữ quá ngắn.")
                AppLogger.warn(
                    "HybridRecord",
                    "Hủy lượt thu vì giữ quá ngắn (${holdDurationMs}ms < ${settings.minHoldDurationMs}ms)"
                )
                return@launch
            }
            // Đợi AudioRecord khởi động xong (tránh trường hợp nói tên ngắn 2 chữ như "Lê Phát" bị hụt do HAL warmup)
            withTimeoutOrNull(1500L) { captureStartedSignal?.await() }
            // Thu thêm một khoảng ngắn sau khi buông tay để âm cuối không bị cắt ngang
            val tailMs = settings.tailCaptureMs.coerceAtLeast(120L)
            if (keepCapturingAudio) {
                delay(tailMs)
            }
            keepCapturingAudio = false
            runCatching { activeRecord?.stop() }
            recordJob?.join()
            val totalRecorded = recordedSampleCount
            val markers = synchronized(splitMarkersLock) {
                val copy = splitSampleMarkers.toList()
                splitSampleMarkers.clear()
                _batchSplitCount.value = 0
                copy
            }
            val minSamples = PcmAudioProcessor.SAMPLE_RATE / 25 // 40ms
            if (totalRecorded <= minSamples) {
                val ms = (totalRecorded * 1000) / PcmAudioProcessor.SAMPLE_RATE
                emitStatus("Đoạn ghi âm quá ngắn.")
                AppLogger.warn("HybridRecord", "Đoạn ghi âm quá ngắn (${ms}ms / $totalRecorded samples)")
                return@launch
            }

            if (markers.isNotEmpty()) {
                processBatchRecording(totalRecorded, markers, settings)
                return@launch
            }

            // Cắt khoảng lặng trước khi kích gain để tránh micGainFactor đẩy nhiễu nền vượt ngưỡng trim
            PcmAudioProcessor.findTrimBounds(
                buffer = recordBuffer,
                length = totalRecorded,
                sampleRate = PcmAudioProcessor.SAMPLE_RATE,
                thresholdDb = settings.silenceTrimThresholdDb,
                outBounds = trimBounds
            )
            val trimStart = trimBounds[0]
            val trimLength = trimBounds[1] - trimStart
            val minSpeechSamples = ((PcmAudioProcessor.SAMPLE_RATE * settings.minSpeechDurationMs.coerceIn(40L, 1000L)) / 1000L).toInt()
            if (trimLength <= minSpeechSamples) {
                emitStatus("Không phát hiện giọng nói.")
                AppLogger.warn(
                    "HybridRecord",
                    "Không phát hiện giọng nói vượt ngưỡng ${settings.silenceTrimThresholdDb}dB"
                )
                return@launch
            }

            PcmAudioProcessor.applyGainInPlace(
                buffer = recordBuffer,
                offset = trimStart,
                length = trimLength,
                gainFactor = settings.micGainFactor
            )

            if (settings.enableVoiceNormalization) {
                val boostedVoiceTargetDb = (settings.targetRmsDb + settings.nameEmphasisDb * 0.5f).coerceAtMost(-5f)
                PcmAudioProcessor.normalizeRmsInPlace(
                    buffer = recordBuffer,
                    offset = trimStart,
                    length = trimLength,
                    targetRmsDb = boostedVoiceTargetDb
                )
            }

            val finalLength = PcmAudioProcessor.timeStretchOla(
                src = recordBuffer,
                srcOffset = trimStart,
                srcLength = trimLength,
                speed = settings.recordedVoiceSpeed,
                sampleRate = PcmAudioProcessor.SAMPLE_RATE,
                dst = timeStretchBuffer
            )
            PcmAudioProcessor.applyEdgeFadeInPlace(
                buffer = timeStretchBuffer,
                offset = 0,
                length = finalLength,
                sampleRate = PcmAudioProcessor.SAMPLE_RATE
            )

            val callId = historyRepository.generateCallId()
            val rawWavFile = historyRepository.createNewRawWavFile(callId)
            PcmAudioProcessor.writeWavFile(
                file = rawWavFile,
                pcm = rawCaptureBuffer,
                offset = 0,
                length = totalRecorded,
                sampleRate = PcmAudioProcessor.SAMPLE_RATE
            )
            val wavFile = historyRepository.createNewWavFile(callId)
            PcmAudioProcessor.writeWavFile(
                file = wavFile,
                pcm = timeStretchBuffer,
                offset = 0,
                length = finalLength,
                sampleRate = PcmAudioProcessor.SAMPLE_RATE
            )

            val record = historyRepository.addCallRecord(
                id = callId,
                wavFilePath = wavFile.absolutePath,
                initialCallCount = settings.repeatCount,
                maxHistoryCount = settings.maxHistoryCount
            )
            if (settings.enableVoiceDebugArchive) {
                voiceDebugArchiveRepository?.archiveVoiceAsync(
                    record = record,
                    rawFile = rawWavFile,
                    outputFile = wavFile,
                    settings = settings,
                    appVersionName = appVersionName
                )
            }

            if (settings.enableAiFullRead && settings.enableSpeechToText && patientNameTranscriber.isSupported()) {
                _isTranscribing.value = true
                val sttResult = try {
                    patientNameTranscriber.transcribePcmWithDiagnostics(
                        pcm = recordBuffer,
                        offset = trimStart,
                        length = trimLength,
                        sampleRate = PcmAudioProcessor.SAMPLE_RATE
                    )
                } finally {
                    _isTranscribing.value = false
                }
                val recognized = sttResult.text

                if (!recognized.isNullOrBlank()) {
                    historyRepository.updateLabel(callId, recognized)
                    if (settings.sttAutoApproveSeconds <= 0) {
                        enqueueAnnouncement(
                            QueuedAnnouncement(
                                recordId = callId,
                                wavFilePath = wavFile.absolutePath,
                                isReplay = false,
                                ttsFullText = recognized.trim()
                            )
                        )
                    } else {
                        startPreviewCountdown(
                            callId = callId,
                            wavFilePath = wavFile.absolutePath,
                            recognizedName = recognized,
                            seconds = settings.sttAutoApproveSeconds
                        )
                    }
                    return@launch
                }
            } else if (settings.enableSpeechToText) {
                patientNameTranscriber.transcribeAsync(callId, wavFile)
            }

            enqueueAnnouncement(
                QueuedAnnouncement(
                    recordId = callId,
                    wavFilePath = wavFile.absolutePath,
                    isReplay = false
                )
            )
        }
    }

    private suspend fun processBatchRecording(
        totalRecorded: Int,
        markers: List<Int>,
        settings: AppSettings
    ) {
        val boundsList = mutableListOf<Pair<Int, Int>>()
        var prev = 0
        for (m in markers) {
            val clamped = m.coerceIn(prev, totalRecorded)
            if (clamped > prev) {
                boundsList += prev to clamped
            }
            prev = clamped
        }
        if (totalRecorded - prev > PcmAudioProcessor.SAMPLE_RATE / 10) {
            boundsList += prev to totalRecorded
        }

        val drafts = mutableListOf<BatchPatientDraftItem>()
        val sttSupported = settings.enableSpeechToText && patientNameTranscriber.isSupported()
        if (sttSupported) {
            _isTranscribing.value = true
        }
        try {
            for ((segStart, segEnd) in boundsList) {
                val segLen = segEnd - segStart
                if (segLen <= PcmAudioProcessor.SAMPLE_RATE / 25) continue

                System.arraycopy(recordBuffer, segStart, segmentWorkBuffer, 0, segLen)
                PcmAudioProcessor.findTrimBounds(
                    buffer = segmentWorkBuffer,
                    length = segLen,
                    sampleRate = PcmAudioProcessor.SAMPLE_RATE,
                    thresholdDb = settings.silenceTrimThresholdDb,
                    outBounds = trimBounds
                )
                val trimStart = trimBounds[0]
                val trimLength = trimBounds[1] - trimStart
                val minSpeechSamples = ((PcmAudioProcessor.SAMPLE_RATE * settings.minSpeechDurationMs.coerceIn(40L, 1000L)) / 1000L).toInt()
                if (trimLength <= minSpeechSamples) continue

                PcmAudioProcessor.applyGainInPlace(
                    buffer = segmentWorkBuffer,
                    offset = trimStart,
                    length = trimLength,
                    gainFactor = settings.micGainFactor
                )

                if (settings.enableVoiceNormalization) {
                    val boostedVoiceTargetDb = (settings.targetRmsDb + settings.nameEmphasisDb * 0.5f).coerceAtMost(-5f)
                    PcmAudioProcessor.normalizeRmsInPlace(
                        buffer = segmentWorkBuffer,
                        offset = trimStart,
                        length = trimLength,
                        targetRmsDb = boostedVoiceTargetDb
                    )
                }

                val finalLength = PcmAudioProcessor.timeStretchOla(
                    src = segmentWorkBuffer,
                    srcOffset = trimStart,
                    srcLength = trimLength,
                    speed = settings.recordedVoiceSpeed,
                    sampleRate = PcmAudioProcessor.SAMPLE_RATE,
                    dst = timeStretchBuffer
                )
                PcmAudioProcessor.applyEdgeFadeInPlace(
                    buffer = timeStretchBuffer,
                    offset = 0,
                    length = finalLength,
                    sampleRate = PcmAudioProcessor.SAMPLE_RATE
                )

                val callId = historyRepository.generateCallId()
                val rawWavFile = historyRepository.createNewRawWavFile(callId)
                PcmAudioProcessor.writeWavFile(
                    file = rawWavFile,
                    pcm = rawCaptureBuffer,
                    offset = segStart,
                    length = segLen,
                    sampleRate = PcmAudioProcessor.SAMPLE_RATE
                )
                val wavFile = historyRepository.createNewWavFile(callId)
                PcmAudioProcessor.writeWavFile(
                    file = wavFile,
                    pcm = timeStretchBuffer,
                    offset = 0,
                    length = finalLength,
                    sampleRate = PcmAudioProcessor.SAMPLE_RATE
                )

                val record = historyRepository.addCallRecord(
                    id = callId,
                    wavFilePath = wavFile.absolutePath,
                    initialCallCount = settings.repeatCount,
                    maxHistoryCount = settings.maxHistoryCount
                )
                if (settings.enableVoiceDebugArchive) {
                    voiceDebugArchiveRepository?.archiveVoiceAsync(
                        record = record,
                        rawFile = rawWavFile,
                        outputFile = wavFile,
                        settings = settings,
                        appVersionName = appVersionName
                    )
                }

                var recognized = ""
                if (sttSupported) {
                    val sttRes = patientNameTranscriber.transcribePcmWithDiagnostics(
                        pcm = segmentWorkBuffer,
                        offset = trimStart,
                        length = trimLength,
                        sampleRate = PcmAudioProcessor.SAMPLE_RATE
                    )
                    recognized = sttRes.text.orEmpty()
                    if (recognized.isNotBlank()) {
                        historyRepository.updateLabel(callId, recognized)
                    }
                }

                drafts += BatchPatientDraftItem(
                    callId = callId,
                    wavFilePath = wavFile.absolutePath,
                    recognizedName = recognized,
                    defaultLabel = record.label,
                    useAiVoice = settings.enableAiFullRead && recognized.isNotBlank(),
                    roomIndex = settings.selectedRoomIndex
                )
            }
        } finally {
            _isTranscribing.value = false
        }

        if (drafts.isEmpty()) {
            emitStatus("Không phát hiện giọng nói hợp lệ trong các đoạn đã tách.")
        } else {
            _pendingBatchPreview.value = drafts
        }
    }

    fun approveBatchPreview(items: List<BatchPatientDraftItem>) {
        _pendingBatchPreview.value = emptyList()
        if (items.isEmpty()) return
        scope.launch {
            items.forEach { item ->
                val cleanName = item.recognizedName.trim()
                if (cleanName.isNotEmpty()) {
                    historyRepository.updateLabel(item.callId, cleanName)
                }
                enqueueAnnouncement(
                    QueuedAnnouncement(
                        recordId = item.callId,
                        wavFilePath = item.wavFilePath,
                        isReplay = false,
                        ttsFullText = if (item.useAiVoice && cleanName.isNotEmpty()) cleanName else null,
                        roomIndexOverride = item.roomIndex
                    )
                )
            }
        }
    }

    fun cancelBatchPreview() {
        _pendingBatchPreview.value = emptyList()
    }

    private fun buildFullSentence(settings: AppSettings, name: String): String {
        return listOf(settings.prefixText.trim(), name.trim(), settings.suffixText.trim())
            .filter { it.isNotEmpty() }
            .joinToString(" ")
    }

    private fun startPreviewCountdown(
        callId: String,
        wavFilePath: String,
        recognizedName: String,
        seconds: Int
    ) {
        previewCountdownJob?.cancel()
        _pendingPreview.value = PendingAnnouncementPreview(
            callId = callId,
            wavFilePath = wavFilePath,
            recognizedName = recognizedName,
            remainingSeconds = seconds
        )
        previewCountdownJob = scope.launch {
            var rem = seconds
            while (rem > 0) {
                delay(1000L)
                val current = _pendingPreview.value ?: return@launch
                if (current.callId != callId || current.isPaused) return@launch
                rem -= 1
                if (rem <= 0) {
                    approveAiPreview(current.recognizedName)
                    return@launch
                } else {
                    _pendingPreview.value = current.copy(remainingSeconds = rem)
                }
            }
        }
    }

    fun pausePreviewCountdown() {
        val current = _pendingPreview.value ?: return
        if (!current.isPaused) {
            previewCountdownJob?.cancel()
            _pendingPreview.value = current.copy(isPaused = true)
        }
    }

    fun approveAiPreview(editedName: String) {
        val preview = _pendingPreview.value ?: return
        previewCountdownJob?.cancel()
        _pendingPreview.value = null

        val cleanName = editedName.trim().ifEmpty { preview.recognizedName }
        scope.launch {
            historyRepository.updateLabel(preview.callId, cleanName)
            enqueueAnnouncement(
                QueuedAnnouncement(
                    recordId = preview.callId,
                    wavFilePath = preview.wavFilePath,
                    isReplay = false,
                    ttsFullText = cleanName
                )
            )
        }
    }

    fun rejectAiPreviewToHybrid() {
        val preview = _pendingPreview.value ?: return
        previewCountdownJob?.cancel()
        _pendingPreview.value = null

        enqueueAnnouncement(
            QueuedAnnouncement(
                recordId = preview.callId,
                wavFilePath = preview.wavFilePath,
                isReplay = false,
                ttsFullText = null
            )
        )
    }

    fun replayCall(record: PatientCallRecord) {
        clearStatusMessage()
        scope.launch {
            val settings = settingsRepository.awaitLoaded()
            val canUseFullAi = settings.enableAiFullRead &&
                !record.label.startsWith("Bệnh nhân #") &&
                record.label.isNotBlank()
            val aiPatientName = if (canUseFullAi) record.label.trim() else null
            enqueueAnnouncement(
                QueuedAnnouncement(
                    recordId = record.id,
                    wavFilePath = record.wavFilePath,
                    isReplay = true,
                    ttsFullText = aiPatientName
                )
            )
        }
    }

    private fun enqueueAnnouncement(item: QueuedAnnouncement) {
        synchronized(queueLock) {
            if (item.isReplay &&
                (_activePlayingId.value == item.recordId || pendingQueue.any { it.recordId == item.recordId })
            ) {
                return
            }
            pendingQueue.addLast(item)
            _queuedIds.value = pendingQueue.map { it.recordId }.toSet()
            if (!isPausedForLive && playbackJob?.isActive != true) {
                playbackJob = scope.launch { processQueueLoop() }
            }
        }
    }

    private suspend fun processQueueLoop() {
        val initialSettings = settingsRepository.awaitLoaded()
        ensureTemplatesRendered(initialSettings)

        val minTrackBytes = AudioTrack.getMinBufferSize(
            PcmAudioProcessor.SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        var audioTrack: AudioTrack? = null
        var limiter: DynamicsProcessing? = null
        var totalFramesWritten = 0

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

            bluetoothRouter.applyPreferredDevice(audioTrack, initialSettings.preferredBluetoothAddress)
            limiter = PcmAudioProcessor.attachLimiter(audioTrack.audioSessionId, initialSettings)

            _isPlayingAnnouncement.value = true
            audioTrack.play()

            // Lead-in silence 1 lần duy nhất lúc đánh thức loa Bluetooth cho cả hàng đợi
            val leadInSamples = ((initialSettings.leadInSilenceMs * PcmAudioProcessor.SAMPLE_RATE) / 1000L)
                .toInt()
                .coerceIn(0, silenceBuffer.size)
            if (leadInSamples > 0) {
                totalFramesWritten += writeChunked(audioTrack, silenceBuffer, 0, leadInSamples) {
                    playbackJobActive()
                }
            }

            while (playbackJobActive()) {
                val next = synchronized(queueLock) {
                    if (pendingQueue.isEmpty()) null
                    else {
                        val popped = pendingQueue.removeFirst()
                        _queuedIds.value = pendingQueue.map { it.recordId }.toSet()
                        popped
                    }
                } ?: break

                val settings = settingsRepository.awaitLoaded()
                val repeatCount = next.remainingRepeatsOverride
                    ?: if (next.isReplay) 1 else settings.repeatCount.coerceIn(1, 5)
                var itemCancelled = false

                val itemJob = synchronized(queueLock) {
                    _activePlayingId.value = next.recordId
                    currentPlayingItem = next
                    currentRepetitionIndex = 0
                    currentTotalRepeats = repeatCount
                    scope.launch(start = CoroutineStart.LAZY) {
                        try {
                            if (next.isReplay && !next.skipCallCountIncrement) {
                                historyRepository.incrementCallCount(next.recordId)
                            }
                            val effectiveSettings = if (next.roomIndexOverride != null && settings.roomPresets.isNotEmpty()) {
                                settings.copy(selectedRoomIndex = next.roomIndexOverride.coerceIn(0, settings.roomPresets.lastIndex))
                            } else {
                                settings
                            }
                            val nameLength = if (!next.ttsFullText.isNullOrBlank()) {
                                synthesizeAiNameToReplayBuffer(next.recordId, next.ttsFullText, effectiveSettings)
                            } else {
                                loadWavToReplayBuffer(next.wavFilePath)
                            }
                            if (nameLength <= 0) return@launch

                            totalFramesWritten += writeSplicedItemToTrack(
                                track = audioTrack,
                                nameBuffer = replayBuffer,
                                nameOffset = 0,
                                nameLength = nameLength,
                                settings = effectiveSettings,
                                repeatCount = repeatCount
                            )
                        } catch (e: Exception) {
                            if (e is kotlinx.coroutines.CancellationException) {
                                itemCancelled = true
                            } else {
                                emitStatus(e.message ?: "Lỗi phát thông báo")
                                AppLogger.error("HybridPlay", "Lỗi phát thông báo", e)
                            }
                        } finally {
                            synchronized(queueLock) {
                                if (_activePlayingId.value == next.recordId) {
                                    _activePlayingId.value = null
                                }
                                if (currentPlayingItem?.recordId == next.recordId) {
                                    currentPlayingItem = null
                                }
                                if (currentItemJob == coroutineContext[Job]) {
                                    currentItemJob = null
                                }
                            }
                        }
                    }.also { currentItemJob = it }
                }
                itemJob.start()
                itemJob.join()

                if (itemCancelled && playbackJobActive()) {
                    // Cắt ngang ngay âm thanh của bệnh nhân đã vào nhưng giữ kết nối AudioTrack liên tục
                    runCatching {
                        audioTrack.pause()
                        audioTrack.flush()
                        audioTrack.play()
                    }
                    totalFramesWritten = 0
                }

                val hasMore = synchronized(queueLock) { pendingQueue.isNotEmpty() }
                if (hasMore && playbackJobActive()) {
                    // Ghi khoảng lặng PCM thay vì delay() để loa Bluetooth không bị ngủ giữa các bệnh nhân
                    totalFramesWritten += writeSilenceMs(audioTrack, settings.repeatIntervalMs) {
                        playbackJobActive()
                    }
                }
            }

            if (playbackJobActive() && totalFramesWritten > 0) {
                PcmAudioProcessor.awaitPlaybackDrained(
                    track = audioTrack,
                    totalFramesWritten = totalFramesWritten,
                    sampleRate = PcmAudioProcessor.SAMPLE_RATE,
                    isCancelled = { !playbackJobActive() }
                )
            }
        } catch (e: Exception) {
            if (e !is kotlinx.coroutines.CancellationException) {
                emitStatus(e.message ?: "Lỗi phát hàng đợi")
                AppLogger.error("HybridPlay", "Lỗi phát hàng đợi", e)
            }
        } finally {
            _isPlayingAnnouncement.value = false
            _activePlayingId.value = null
            runCatching { limiter?.release() }
            runCatching {
                audioTrack?.let { track ->
                    if (!playbackJobActive()) {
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

    private suspend fun synthesizeAiNameToReplayBuffer(
        callId: String,
        patientName: String,
        settings: AppSettings
    ): Int {
        if (!ensureTtsReady(settings.preferGoogleTts)) {
            emitStatus("TTS chưa sẵn sàng.")
            return 0
        }
        val engine = tts ?: return 0
        val nameSpeechRate = (settings.ttsSpeechRate * 0.85f).coerceIn(0.5f, 2.0f)
        engine.setSpeechRate(nameSpeechRate)
        engine.setPitch(settings.ttsPitch)

        val tempFile = File(context.cacheDir, "tts_name_$callId.wav")
        val ok = try {
            synthesizeBlocking(engine, patientName, tempFile, "utt_name_$callId")
        } finally {
            engine.setSpeechRate(settings.ttsSpeechRate)
        }
        if (!ok || !tempFile.exists()) {
            emitStatus("Không thể tổng hợp giọng AI.")
            runCatching { tempFile.delete() }
            return 0
        }

        val loadedSamples = PcmAudioProcessor.readWavIntoBuffer(
            file = tempFile,
            outBuffer = replayBuffer,
            targetSampleRate = PcmAudioProcessor.SAMPLE_RATE
        )
        runCatching { tempFile.delete() }
        if (loadedSamples <= 0) return 0

        if (settings.enableVoiceNormalization) {
            val boostedTargetDb = (settings.targetRmsDb + settings.nameEmphasisDb * 0.5f).coerceAtMost(-5f)
            PcmAudioProcessor.normalizeRmsInPlace(replayBuffer, 0, loadedSamples, boostedTargetDb)
        }
        PcmAudioProcessor.applyEdgeFadeInPlace(
            buffer = replayBuffer,
            offset = 0,
            length = loadedSamples,
            sampleRate = PcmAudioProcessor.SAMPLE_RATE
        )
        return loadedSamples
    }

    private fun loadWavToReplayBuffer(wavFilePath: String): Int {
        val file = File(wavFilePath)
        if (!file.exists()) {
            emitStatus("Không tìm thấy file ghi âm.")
            AppLogger.error("HybridReplay", "Thiếu file WAV: $wavFilePath")
            return 0
        }
        val loadedSamples = PcmAudioProcessor.readWavIntoBuffer(
            file = file,
            outBuffer = replayBuffer,
            targetSampleRate = PcmAudioProcessor.SAMPLE_RATE
        )
        if (loadedSamples <= 0) {
            emitStatus("File ghi âm rỗng.")
            AppLogger.warn("HybridReplay", "File WAV rỗng: $wavFilePath")
            return 0
        }
        return loadedSamples
    }

    private suspend fun writeSplicedItemToTrack(
        track: AudioTrack,
        nameBuffer: ShortArray,
        nameOffset: Int,
        nameLength: Int,
        settings: AppSettings,
        repeatCount: Int
    ): Int {
        ensureTemplatesRendered(settings)
        val paddingSamples = ((settings.splicePaddingMs * PcmAudioProcessor.SAMPLE_RATE) / 1000L)
            .toInt()
            .coerceIn(0, silenceBuffer.size)

        var framesWritten = 0
        val repeats = repeatCount.coerceIn(1, 5)
        for (i in 0 until repeats) {
            if (!itemPlaybackActive()) break
            synchronized(queueLock) {
                currentRepetitionIndex = i
            }

            if (prefixSampleCount > 0) {
                framesWritten += writeChunked(track, prefixBuffer, 0, prefixSampleCount)
            }
            if (paddingSamples > 0 && prefixSampleCount > 0) {
                framesWritten += writeChunked(track, silenceBuffer, 0, paddingSamples)
            }

            framesWritten += writeChunked(track, nameBuffer, nameOffset, nameLength)

            if (paddingSamples > 0 && suffixSampleCount > 0) {
                framesWritten += writeChunked(track, silenceBuffer, 0, paddingSamples)
            }
            if (suffixSampleCount > 0) {
                framesWritten += writeChunked(track, suffixBuffer, 0, suffixSampleCount)
            }

            if (i < repeats - 1 && itemPlaybackActive()) {
                framesWritten += writeSilenceMs(track, settings.repeatIntervalMs) { itemPlaybackActive() }
            }
        }
        return framesWritten
    }

    private fun writeSilenceMs(
        track: AudioTrack,
        durationMs: Long,
        keepGoing: () -> Boolean
    ): Int {
        var remaining = ((durationMs.coerceAtLeast(0L) * PcmAudioProcessor.SAMPLE_RATE) / 1000L).toInt()
        var total = 0
        while (remaining > 0 && keepGoing()) {
            val len = min(remaining, silenceBuffer.size)
            val written = writeChunked(track, silenceBuffer, 0, len, keepGoing)
            total += written
            if (written < len) break
            remaining -= written
        }
        return total
    }

    private fun playbackJobActive(): Boolean = playbackJob?.isActive == true

    private fun itemPlaybackActive(): Boolean =
        playbackJobActive() && currentItemJob?.isActive == true

    private fun writeChunked(
        track: AudioTrack,
        data: ShortArray,
        offset: Int,
        length: Int,
        keepGoing: () -> Boolean = { itemPlaybackActive() }
    ): Int {
        var written = 0
        val chunk = 1024
        while (written < length && keepGoing()) {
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

    /**
     * Ngừng phát ngay lập tức bệnh nhân có [recordId] (kể cả đang đọc lặp lần 1/2)
     * và xóa khỏi hàng đợi nếu đang chờ, nhưng vẫn giữ hàng đợi chạy tiếp các bệnh nhân sau.
     */
    fun cancelRecordPlayback(recordId: String) {
        val jobToCancel = synchronized(queueLock) {
            val removed = pendingQueue.removeAll { it.recordId == recordId }
            if (removed) {
                _queuedIds.value = pendingQueue.map { it.recordId }.toSet()
            }
            if (_activePlayingId.value == recordId) currentItemJob else null
        }
        jobToCancel?.cancel()
    }

    /**
     * Tạm dừng hàng đợi khi người dùng bấm "Nói trực tiếp":
     * giữ nguyên phần lặp còn lại của câu đang đọc dở (ví dụ đang đọc lần 2 thì chỉ lặp lại đúng lần 2)
     * và giữ toàn bộ hàng đợi phía sau để phát tiếp sau khi nói trực tiếp xong.
     */
    suspend fun pauseForLiveIntercomAndWait() {
        val jobToAwait: Job?
        val itemToCancel: Job?
        synchronized(queueLock) {
            isPausedForLive = true
            val current = currentPlayingItem
            if (current != null && playbackJob?.isActive == true) {
                val remaining = (currentTotalRepeats - currentRepetitionIndex).coerceAtLeast(1)
                pendingQueue.addFirst(
                    current.copy(
                        remainingRepeatsOverride = remaining,
                        skipCallCountIncrement = true
                    )
                )
                _queuedIds.value = pendingQueue.map { it.recordId }.toSet()
            }
            currentPlayingItem = null
            _activePlayingId.value = null
            itemToCancel = currentItemJob
            currentItemJob = null
            jobToAwait = playbackJob
            playbackJob = null
        }
        itemToCancel?.cancel()
        jobToAwait?.cancel()
        withTimeoutOrNull(500L) { jobToAwait?.join() }
        _isPlayingAnnouncement.value = false
    }

    fun resumeAfterLiveIntercom() {
        synchronized(queueLock) {
            isPausedForLive = false
            if (pendingQueue.isNotEmpty() && playbackJob?.isActive != true) {
                playbackJob = scope.launch { processQueueLoop() }
            }
        }
    }

    fun stopPlayback() {
        val itemJobToCancel: Job?
        synchronized(queueLock) {
            isPausedForLive = false
            pendingQueue.clear()
            _queuedIds.value = emptySet()
            _activePlayingId.value = null
            currentPlayingItem = null
            itemJobToCancel = currentItemJob
            currentItemJob = null
        }
        itemJobToCancel?.cancel()
        playbackJob?.cancel()
        playbackJob = null
        _isPlayingAnnouncement.value = false
    }

    private fun emitStatus(msg: String) {
        _statusMessage.value = msg
        clearMessageJob?.cancel()
        clearMessageJob = scope.launch {
            val durationMs = settingsRepository.settingsFlow.value.statusMessageDurationSeconds
                .coerceIn(1, 15) * 1000L
            delay(durationMs)
            if (_statusMessage.value == msg) {
                _statusMessage.value = null
            }
        }
    }

    fun clearStatusMessage() {
        clearMessageJob?.cancel()
        _statusMessage.value = null
    }

    /**
     * Dựng mẫu câu ghép Hybrid (Prefix + Padding + Tên thu âm + Padding + Suffix) cho Phòng Lab Test Âm Thanh.
     */
    suspend fun renderTestHybridSentence(
        settings: AppSettings,
        nameBuffer: ShortArray,
        nameLength: Int,
        outBuffer: ShortArray
    ): Int {
        ensureTemplatesRendered(settings)
        val paddingSamples = ((settings.splicePaddingMs * PcmAudioProcessor.SAMPLE_RATE) / 1000L)
            .toInt()
            .coerceIn(0, silenceBuffer.size)

        var pos = 0
        fun append(src: ShortArray, len: Int) {
            val toCopy = min(len, outBuffer.size - pos)
            if (toCopy > 0) {
                System.arraycopy(src, 0, outBuffer, pos, toCopy)
                pos += toCopy
            }
        }
        fun appendSilence(len: Int) {
            val toFill = min(len, outBuffer.size - pos)
            if (toFill > 0) {
                for (i in 0 until toFill) outBuffer[pos + i] = 0
                pos += toFill
            }
        }

        if (prefixSampleCount > 0) append(prefixBuffer, prefixSampleCount)
        if (paddingSamples > 0 && prefixSampleCount > 0) appendSilence(paddingSamples)
        append(nameBuffer, nameLength)
        if (paddingSamples > 0 && suffixSampleCount > 0) appendSilence(paddingSamples)
        if (suffixSampleCount > 0) append(suffixBuffer, suffixSampleCount)
        return pos
    }

    /**
     * Dựng mẫu câu Full AI TTS cho Phòng Lab Test Âm Thanh.
     */
    suspend fun renderTestFullAiSentence(
        settings: AppSettings,
        recognizedName: String,
        outBuffer: ShortArray
    ): Int {
        if (!ensureTtsReady()) return 0
        val engine = tts ?: return 0
        val nameSpeechRate = (settings.ttsSpeechRate * 0.85f).coerceIn(0.5f, 2.0f)
        engine.setSpeechRate(nameSpeechRate)
        engine.setPitch(settings.ttsPitch)

        val tempFile = File(context.cacheDir, "tts_test_preview.wav")
        val ok = try {
            synthesizeBlocking(engine, recognizedName.trim(), tempFile, "utt_test_preview")
        } finally {
            engine.setSpeechRate(settings.ttsSpeechRate)
        }
        if (!ok || !tempFile.exists()) {
            runCatching { tempFile.delete() }
            return 0
        }
        val nameBuf = ShortArray(maxTtsSamples)
        val loaded = PcmAudioProcessor.readWavIntoBuffer(
            file = tempFile,
            outBuffer = nameBuf,
            targetSampleRate = PcmAudioProcessor.SAMPLE_RATE
        )
        runCatching { tempFile.delete() }
        if (loaded <= 0) return 0

        if (settings.enableVoiceNormalization) {
            val boostedTargetDb = (settings.targetRmsDb + settings.nameEmphasisDb * 0.5f).coerceAtMost(-5f)
            PcmAudioProcessor.normalizeRmsInPlace(nameBuf, 0, loaded, boostedTargetDb)
        }
        PcmAudioProcessor.applyEdgeFadeInPlace(
            buffer = nameBuf,
            offset = 0,
            length = loaded,
            sampleRate = PcmAudioProcessor.SAMPLE_RATE
        )
        return renderTestHybridSentence(settings, nameBuf, loaded, outBuffer)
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
