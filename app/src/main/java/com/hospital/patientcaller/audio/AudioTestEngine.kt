package com.hospital.patientcaller.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.DynamicsProcessing
import com.hospital.patientcaller.data.AppLogger
import com.hospital.patientcaller.data.AppSettings
import com.hospital.patientcaller.data.NoiseReductionLevel
import com.hospital.patientcaller.data.SettingsJsonSerializer
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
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
import kotlin.math.max
import kotlin.math.min

enum class AudioTestSourceMode {
    RECORD_NAME,
    LIVE_INTERCOM
}

data class AudioPipelineStage(
    val id: String,
    val title: String,
    val subtitle: String,
    val configTag: String,
    val pcm: ShortArray,
    val length: Int,
    val metrics: AudioStageMetrics,
    val trimStartRatio: Float? = null,
    val trimEndRatio: Float? = null,
    val useLimiterOnPlay: Boolean = false
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AudioPipelineStage) return false
        return id == other.id &&
            title == other.title &&
            subtitle == other.subtitle &&
            configTag == other.configTag &&
            length == other.length &&
            metrics == other.metrics &&
            trimStartRatio == other.trimStartRatio &&
            trimEndRatio == other.trimEndRatio &&
            useLimiterOnPlay == other.useLimiterOnPlay
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + title.hashCode()
        result = 31 * result + subtitle.hashCode()
        result = 31 * result + configTag.hashCode()
        result = 31 * result + length
        result = 31 * result + metrics.hashCode()
        result = 31 * result + (trimStartRatio?.hashCode() ?: 0)
        result = 31 * result + (trimEndRatio?.hashCode() ?: 0)
        result = 31 * result + useLimiterOnPlay.hashCode()
        return result
    }
}

/**
 * Engine cho Phòng Lab Test Âm Thanh (AudioTestScreen):
 * - Thu 1 lần vào [rawBuffer] (không ghi vào HistoryRepository).
 * - Khi người dùng kéo slider / đổi switch DSP, gọi [reprocessWithDraft] để tính lại ngay lập tức
 *   từng tầng (Raw -> Lọc ồn -> Gain & Trim -> Cân bằng RMS & Tốc độ -> Câu ghép mẫu) mà không cần thu lại.
 */
class AudioTestEngine(
    private val bluetoothRouter: BluetoothRouter,
    private val coordinator: AudioSessionCoordinator,
    private val patientNameTranscriber: PatientNameTranscriber,
    private val hybridAnnouncerEngine: HybridAnnouncerEngine
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val noiseFilter = NoiseFilterProcessor()

    private val maxRawSamples = PcmAudioProcessor.SAMPLE_RATE * 15
    private val rawBuffer = ShortArray(maxRawSamples)
    private var rawLength = 0
    private var lastSourceMode: AudioTestSourceMode = AudioTestSourceMode.RECORD_NAME

    private val rawReadChunk = ShortArray(4096)
    private val workDenoised = ShortArray(maxRawSamples)
    private val workGainTrim = ShortArray(maxRawSamples)
    private val workNormSpeed = ShortArray(maxRawSamples)
    private val workFinalSentence = ShortArray(PcmAudioProcessor.SAMPLE_RATE * 25)
    private val trimBounds = IntArray(2)

    @Volatile
    private var activeRecord: AudioRecord? = null
    @Volatile
    private var keepCapturing = false
    private var captureStartedSignal: CompletableDeferred<Unit>? = null
    private var captureJob: Job? = null
    private var liveJob: Job? = null
    private var playJob: Job? = null
    private var reprocessJob: Job? = null
    private var sttJob: Job? = null

    private val _isRecordingName = MutableStateFlow(false)
    val isRecordingName: StateFlow<Boolean> = _isRecordingName.asStateFlow()

    private val _isLiveActive = MutableStateFlow(false)
    val isLiveActive: StateFlow<Boolean> = _isLiveActive.asStateFlow()

    private val _micRmsNormalized = MutableStateFlow(0f)
    val micRmsNormalized: StateFlow<Float> = _micRmsNormalized.asStateFlow()

    private val _micDb = MutableStateFlow(-96f)
    val micDb: StateFlow<Float> = _micDb.asStateFlow()

    private val _activeStageId = MutableStateFlow<String?>(null)
    val activeStageId: StateFlow<String?> = _activeStageId.asStateFlow()

    private val _stages = MutableStateFlow<List<AudioPipelineStage>>(emptyList())
    val stages: StateFlow<List<AudioPipelineStage>> = _stages.asStateFlow()

    private val _isTranscribing = MutableStateFlow(false)
    val isTranscribing: StateFlow<Boolean> = _isTranscribing.asStateFlow()

    private val _sttResult = MutableStateFlow<SttDiagnosticResult?>(null)
    val sttResult: StateFlow<SttDiagnosticResult?> = _sttResult.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    fun hasRecordedSample(): Boolean = rawLength > 0

    @SuppressLint("MissingPermission")
    fun startRecordNameTest(settings: AppSettings) {
        if (_isRecordingName.value || _isLiveActive.value) return
        stopPlayback()
        _statusMessage.value = null
        _sttResult.value = null
        rawLength = 0
        lastSourceMode = AudioTestSourceMode.RECORD_NAME
        _isRecordingName.value = true

        val started = CompletableDeferred<Unit>()
        captureStartedSignal = started

        val prev = captureJob
        captureJob = scope.launch {
            prev?.join()
            coordinator.withMicLock {
                var rec: AudioRecord? = null
                try {
                    val opened = openAudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION) ?: run {
                        _statusMessage.value = "Không thể mở micro."
                        started.complete(Unit)
                        return@withMicLock
                    }
                    rec = opened.first
                    val actualRate = opened.second
                    val chunkSamples = opened.third
                    activeRecord = rec

                    bluetoothRouter.findBuiltInMic()?.let { rec.setPreferredDevice(it) }
                    noiseFilter.resetFilterState()
                    noiseFilter.attachHardwareEffects(
                        audioSessionId = rec.audioSessionId,
                        enableNoiseSuppressor = settings.enableHardwareNoiseSuppressor,
                        enableEchoCanceler = settings.enableEchoCanceler
                    )

                    rec.startRecording()
                    keepCapturing = true
                    started.complete(Unit)

                    while (isActive && keepCapturing && rawLength < maxRawSamples) {
                        val remaining = maxRawSamples - rawLength
                        val toRead = min(chunkSamples, remaining)
                        val read = if (actualRate == PcmAudioProcessor.SAMPLE_RATE) {
                            rec.read(rawBuffer, rawLength, toRead)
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
                                    dst = rawBuffer,
                                    dstOffset = rawLength,
                                    dstMaxLength = maxRawSamples - rawLength,
                                    dstRate = PcmAudioProcessor.SAMPLE_RATE
                                )
                            }
                            _micDb.value = PcmAudioProcessor.computeRmsDb(rawBuffer, rawLength, written)
                            _micRmsNormalized.value = PcmAudioProcessor.computeNormalizedRms(rawBuffer, rawLength, written)
                            rawLength += written
                        } else if (read < 0) {
                            break
                        }
                    }
                } catch (e: Exception) {
                    _statusMessage.value = e.message ?: "Lỗi ghi âm thử"
                    AppLogger.error("AudioTest", "Lỗi startRecordNameTest", e)
                } finally {
                    started.complete(Unit)
                    keepCapturing = false
                    _isRecordingName.value = false
                    _micRmsNormalized.value = 0f
                    _micDb.value = -96f
                    activeRecord = null
                    noiseFilter.releaseHardwareEffects()
                    runCatching {
                        rec?.stop()
                        rec?.release()
                    }
                }
            }
        }
    }

    fun stopRecordNameTest(draftSettings: AppSettings) {
        if (!_isRecordingName.value && captureJob?.isActive != true) return
        _isRecordingName.value = false

        scope.launch {
            withTimeoutOrNull(1500L) { captureStartedSignal?.await() }
            val tailMs = draftSettings.tailCaptureMs.coerceAtLeast(120L)
            if (keepCapturing) delay(tailMs)
            keepCapturing = false
            runCatching { activeRecord?.stop() }
            captureJob?.join()

            if (rawLength <= PcmAudioProcessor.SAMPLE_RATE / 25) {
                _statusMessage.value = "Đoạn thu quá ngắn (< 40ms)."
                return@launch
            }

            reprocessInternal(draftSettings, runStt = draftSettings.enableSpeechToText)
        }
    }

    @SuppressLint("MissingPermission")
    fun startLiveIntercomTest(settings: AppSettings) {
        if (_isLiveActive.value || _isRecordingName.value) return
        stopPlayback()
        _statusMessage.value = null
        _sttResult.value = null
        rawLength = 0
        lastSourceMode = AudioTestSourceMode.LIVE_INTERCOM

        val prev = liveJob
        liveJob = scope.launch {
            prev?.join()
            coordinator.withMicLock {
                var rec: AudioRecord? = null
                var track: AudioTrack? = null
                var limiter: DynamicsProcessing? = null
                val outScratch = ShortArray(4096)

                try {
                    val (openedRec, actualRate, readSamples) = openAudioRecord(
                        MediaRecorder.AudioSource.VOICE_COMMUNICATION
                    ) ?: run {
                        _statusMessage.value = "Không thể mở micro."
                        return@withMicLock
                    }
                    rec = openedRec
                    activeRecord = openedRec
                    bluetoothRouter.findBuiltInMic()?.let { rec.setPreferredDevice(it) }

                    val minTrackBytes = AudioTrack.getMinBufferSize(
                        PcmAudioProcessor.SAMPLE_RATE,
                        AudioFormat.CHANNEL_OUT_MONO,
                        AudioFormat.ENCODING_PCM_16BIT
                    ).coerceAtLeast(2048)

                    track = AudioTrack.Builder()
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
                        .setBufferSizeInBytes(max(minTrackBytes, 4096) * 2)
                        .setTransferMode(AudioTrack.MODE_STREAM)
                        .build()

                    if (track.state != AudioTrack.STATE_INITIALIZED) {
                        _statusMessage.value = "Không thể mở loa phát."
                        return@withMicLock
                    }

                    bluetoothRouter.applyPreferredDevice(track, settings.preferredBluetoothAddress)
                    noiseFilter.resetFilterState()
                    noiseFilter.attachHardwareEffects(
                        audioSessionId = rec.audioSessionId,
                        enableNoiseSuppressor = settings.enableHardwareNoiseSuppressor,
                        enableEchoCanceler = settings.enableEchoCanceler
                    )
                    limiter = PcmAudioProcessor.attachLimiter(track.audioSessionId, settings)

                    rec.startRecording()
                    track.play()
                    _isLiveActive.value = true

                    while (isActive && _isLiveActive.value) {
                        val readCount = rec.read(rawReadChunk, 0, min(readSamples, rawReadChunk.size))
                        if (readCount > 0) {
                            val resampledLen = if (actualRate == PcmAudioProcessor.SAMPLE_RATE) {
                                System.arraycopy(rawReadChunk, 0, outScratch, 0, readCount)
                                readCount
                            } else {
                                PcmAudioProcessor.resampleLinear(
                                    src = rawReadChunk,
                                    srcOffset = 0,
                                    srcLength = readCount,
                                    srcRate = actualRate,
                                    dst = outScratch,
                                    dstOffset = 0,
                                    dstMaxLength = outScratch.size,
                                    dstRate = PcmAudioProcessor.SAMPLE_RATE
                                )
                            }

                            // Lưu bản thô chưa xử lý vào rawBuffer (tối đa 15s gần nhất) để phân tích sau khi buông
                            val space = maxRawSamples - rawLength
                            if (space > 0) {
                                val toStore = min(resampledLen, space)
                                System.arraycopy(outScratch, 0, rawBuffer, rawLength, toStore)
                                rawLength += toStore
                            }

                            // Phát live qua lọc ồn + gain + limiter giống LiveIntercomEngine
                            noiseFilter.processInPlace(
                                buffer = outScratch,
                                offset = 0,
                                length = resampledLen,
                                sampleRate = PcmAudioProcessor.SAMPLE_RATE,
                                level = settings.noiseReductionLevel
                            )
                            PcmAudioProcessor.applyGainInPlace(
                                buffer = outScratch,
                                offset = 0,
                                length = resampledLen,
                                gainFactor = settings.micGainFactor
                            )
                            _micDb.value = PcmAudioProcessor.computeRmsDb(outScratch, 0, resampledLen)
                            _micRmsNormalized.value = PcmAudioProcessor.computeNormalizedRms(outScratch, 0, resampledLen)
                            track.write(outScratch, 0, resampledLen)
                        } else if (readCount < 0) {
                            break
                        }
                    }
                } catch (e: Exception) {
                    _statusMessage.value = e.message ?: "Lỗi phát trực tiếp"
                    AppLogger.error("AudioTest", "Lỗi startLiveIntercomTest", e)
                } finally {
                    _isLiveActive.value = false
                    _micRmsNormalized.value = 0f
                    _micDb.value = -96f
                    activeRecord = null
                    noiseFilter.releaseHardwareEffects()
                    runCatching { limiter?.release() }
                    runCatching {
                        rec?.stop()
                        rec?.release()
                    }
                    runCatching {
                        track?.pause()
                        track?.flush()
                        track?.release()
                    }
                }
            }
        }
    }

    fun stopLiveIntercomTest(draftSettings: AppSettings) {
        if (!_isLiveActive.value && liveJob?.isActive != true) return
        _isLiveActive.value = false
        runCatching { activeRecord?.stop() }
        scope.launch {
            liveJob?.join()
            if (rawLength > PcmAudioProcessor.SAMPLE_RATE / 25) {
                reprocessInternal(draftSettings, runStt = false)
            }
        }
    }

    /**
     * Tính toán lại toàn bộ các tầng âm thanh ngay lập tức khi người dùng đổi thông số DSP.
     */
    fun reprocessWithDraft(draftSettings: AppSettings) {
        if (rawLength <= 0 || _isRecordingName.value || _isLiveActive.value) return
        reprocessJob?.cancel()
        reprocessJob = scope.launch(Dispatchers.Default) {
            delay(45L) // debounce nhẹ khi kéo slider liên tục
            reprocessInternal(draftSettings, runStt = false)
        }
    }

    fun rerunSttDiagnostic() {
        if (rawLength <= 0) return
        sttJob?.cancel()
        sttJob = scope.launch {
            _isTranscribing.value = true
            try {
                // Ưu tiên chạy trên buffer đã lọc ồn + gain/trim nếu có, fallback rawBuffer
                val stagesNow = _stages.value
                val targetStage = stagesNow.firstOrNull { it.id == "norm_speed" }
                    ?: stagesNow.firstOrNull { it.id == "gain_trim" }
                    ?: stagesNow.firstOrNull { it.id == "raw" }
                val res = if (targetStage != null && targetStage.length > 0) {
                    patientNameTranscriber.transcribePcmWithDiagnostics(
                        pcm = targetStage.pcm,
                        offset = 0,
                        length = targetStage.length,
                        sampleRate = PcmAudioProcessor.SAMPLE_RATE
                    )
                } else {
                    patientNameTranscriber.transcribePcmWithDiagnostics(
                        pcm = rawBuffer,
                        offset = 0,
                        length = rawLength,
                        sampleRate = PcmAudioProcessor.SAMPLE_RATE
                    )
                }
                _sttResult.value = res
            } finally {
                _isTranscribing.value = false
            }
        }
    }

    private suspend fun reprocessInternal(settings: AppSettings, runStt: Boolean) {
        val len = rawLength
        if (len <= 0) {
            _stages.value = emptyList()
            return
        }

        val list = mutableListOf<AudioPipelineStage>()

        // 1. RAW
        val rawCopy = rawBuffer.copyOf(len)
        val rawMetrics = AudioStageAnalyzer.analyze(rawCopy, 0, len)
        list += AudioPipelineStage(
            id = "raw",
            title = "1. Âm thanh gốc (Raw Mic)",
            subtitle = "Tín hiệu thô thu trực tiếp từ Micro (sau hiệu ứng phần cứng nếu bật)",
            configTag = buildString {
                append("HW NS: ${if (settings.enableHardwareNoiseSuppressor) "Bật" else "Tắt"}")
                append(" • AEC: ${if (settings.enableEchoCanceler) "Bật" else "Tắt"}")
            },
            pcm = rawCopy,
            length = len,
            metrics = rawMetrics
        )

        // 2. DENOISED (HPF + Noise Gate)
        System.arraycopy(rawBuffer, 0, workDenoised, 0, len)
        if (settings.noiseReductionLevel != NoiseReductionLevel.OFF) {
            noiseFilter.resetFilterState()
            noiseFilter.processInPlace(
                buffer = workDenoised,
                offset = 0,
                length = len,
                sampleRate = PcmAudioProcessor.SAMPLE_RATE,
                level = settings.noiseReductionLevel
            )
            val denoisedCopy = workDenoised.copyOf(len)
            list += AudioPipelineStage(
                id = "denoised",
                title = "2. Sau lọc ồn phần mềm",
                subtitle = "High-Pass Filter cắt tiếng ù nền + Adaptive Noise Gate",
                configTag = "Mức lọc: ${settings.noiseReductionLevel.label}",
                pcm = denoisedCopy,
                length = len,
                metrics = AudioStageAnalyzer.analyze(denoisedCopy, 0, len)
            )
        }

        // 3. TRIM & GAIN (hoặc GAIN ở chế độ Nói trực tiếp)
        System.arraycopy(workDenoised, 0, workGainTrim, 0, len)

        if (lastSourceMode == AudioTestSourceMode.LIVE_INTERCOM) {
            PcmAudioProcessor.applyGainInPlace(workGainTrim, 0, len, settings.micGainFactor)
            val gainCopy = workGainTrim.copyOf(len)
            list += AudioPipelineStage(
                id = "gain_live",
                title = "3. Sau kích âm Gain (Live Out)",
                subtitle = "Phát qua Limiter trần ${settings.limiterCeilingDb.toInt()} dBFS",
                configTag = "Gain ${String.format("%.1fx", settings.micGainFactor)} • Ceiling ${settings.limiterCeilingDb.toInt()} dBFS",
                pcm = gainCopy,
                length = len,
                metrics = AudioStageAnalyzer.analyze(gainCopy, 0, len),
                useLimiterOnPlay = true
            )
            _stages.value = list
            return
        }

        // Record Name mode -> Cắt khoảng lặng trước khi kích gain để tránh đẩy nhiễu nền vượt ngưỡng trim
        PcmAudioProcessor.findTrimBounds(
            buffer = workGainTrim,
            length = len,
            sampleRate = PcmAudioProcessor.SAMPLE_RATE,
            thresholdDb = settings.silenceTrimThresholdDb,
            outBounds = trimBounds
        )
        val trimStart = trimBounds[0]
        val trimEnd = trimBounds[1]
        val trimLen = (trimEnd - trimStart).coerceAtLeast(0)
        val minValid = PcmAudioProcessor.SAMPLE_RATE / 25

        if (trimLen <= minValid) {
            list += AudioPipelineStage(
                id = "gain_trim",
                title = "3. Sau cắt khoảng lặng & kích Gain",
                subtitle = "BỊ CẮT HẾT: Ngưỡng Silence Trim (${settings.silenceTrimThresholdDb.toInt()} dBFS) cao hơn giọng nói!",
                configTag = "Trim ${settings.silenceTrimThresholdDb.toInt()} dBFS • Gain ${String.format("%.1fx", settings.micGainFactor)}",
                pcm = ShortArray(0),
                length = 0,
                metrics = AudioStageAnalyzer.analyze(workGainTrim, 0, 0),
                trimStartRatio = 0f,
                trimEndRatio = 0f
            )
            _stages.value = list
            return
        }

        PcmAudioProcessor.applyGainInPlace(workGainTrim, trimStart, trimLen, settings.micGainFactor)

        val gainTrimCopy = ShortArray(trimLen)
        System.arraycopy(workGainTrim, trimStart, gainTrimCopy, 0, trimLen)
        val removedMs = ((len - trimLen) * 1000L) / PcmAudioProcessor.SAMPLE_RATE
        list += AudioPipelineStage(
            id = "gain_trim",
            title = "3. Sau cắt khoảng lặng & kích Gain",
            subtitle = "Đã cắt ${removedMs}ms khoảng lặng đầu/đuôi",
            configTag = "Trim ${settings.silenceTrimThresholdDb.toInt()} dBFS • Gain ${String.format("%.1fx", settings.micGainFactor)}",
            pcm = gainTrimCopy,
            length = trimLen,
            metrics = AudioStageAnalyzer.analyze(gainTrimCopy, 0, trimLen),
            trimStartRatio = trimStart.toFloat() / len.toFloat(),
            trimEndRatio = trimEnd.toFloat() / len.toFloat()
        )

        // 4. NORMALIZE & TIME-STRETCH
        System.arraycopy(gainTrimCopy, 0, workNormSpeed, 0, trimLen)
        if (settings.enableVoiceNormalization) {
            val boostedVoiceTargetDb = (settings.targetRmsDb + settings.nameEmphasisDb * 0.5f).coerceAtMost(-5f)
            PcmAudioProcessor.normalizeRmsInPlace(
                buffer = workNormSpeed,
                offset = 0,
                length = trimLen,
                targetRmsDb = boostedVoiceTargetDb
            )
        }
        val finalBuffer = ShortArray(maxRawSamples)
        val finalLen = PcmAudioProcessor.timeStretchOla(
            src = workNormSpeed,
            srcOffset = 0,
            srcLength = trimLen,
            speed = settings.recordedVoiceSpeed,
            sampleRate = PcmAudioProcessor.SAMPLE_RATE,
            dst = finalBuffer
        )
        PcmAudioProcessor.applyEdgeFadeInPlace(
            buffer = finalBuffer,
            offset = 0,
            length = finalLen,
            sampleRate = PcmAudioProcessor.SAMPLE_RATE
        )
        val normSpeedCopy = finalBuffer.copyOf(finalLen)
        list += AudioPipelineStage(
            id = "norm_speed",
            title = "4. Sau cân bằng giọng & Tốc độ",
            subtitle = if (settings.enableVoiceNormalization) {
                "Chuẩn hóa RMS về ${settings.targetRmsDb.toInt()} dBFS + Tốc độ ${String.format("%.2fx", settings.recordedVoiceSpeed)}"
            } else {
                "Tắt cân bằng RMS • Tốc độ ${String.format("%.2fx", settings.recordedVoiceSpeed)}"
            },
            configTag = "Target ${settings.targetRmsDb.toInt()} dBFS • ${String.format("%.2fx", settings.recordedVoiceSpeed)}",
            pcm = normSpeedCopy,
            length = finalLen,
            metrics = AudioStageAnalyzer.analyze(normSpeedCopy, 0, finalLen),
            useLimiterOnPlay = true
        )

        // 5. FINAL HYBRID SENTENCE (Prefix + Padding + Name + Padding + Suffix)
        val sentenceLen = hybridAnnouncerEngine.renderTestHybridSentence(
            settings = settings,
            nameBuffer = normSpeedCopy,
            nameLength = finalLen,
            outBuffer = workFinalSentence
        )
        if (sentenceLen > 0) {
            val sentenceCopy = workFinalSentence.copyOf(sentenceLen)
            list += AudioPipelineStage(
                id = "final_hybrid",
                title = "5. Câu ghép hoàn chỉnh (Phát qua Limiter)",
                subtitle = "\"${settings.prefixText}\" + [Tên thu] + \"${settings.effectiveSuffixText()}\"",
                configTag = "Padding ${settings.splicePaddingMs}ms • Ceiling ${settings.limiterCeilingDb.toInt()} dBFS",
                pcm = sentenceCopy,
                length = sentenceLen,
                metrics = AudioStageAnalyzer.analyze(sentenceCopy, 0, sentenceLen),
                useLimiterOnPlay = true
            )
        }

        _stages.value = list

        if (runStt) {
            sttJob?.cancel()
            sttJob = scope.launch {
                _isTranscribing.value = true
                try {
                    // Dùng tín hiệu giọng sạch 1.0x (workNormSpeed trước khi đổi tốc độ) để STT nhận diện chính xác nhất
                    if (settings.enableVoiceNormalization) {
                        // Đã normalize ở workNormSpeed
                    }
                    _sttResult.value = patientNameTranscriber.transcribePcmWithDiagnostics(
                        pcm = workNormSpeed,
                        offset = 0,
                        length = trimLen,
                        sampleRate = PcmAudioProcessor.SAMPLE_RATE
                    )
                } finally {
                    _isTranscribing.value = false
                }
            }
        }
    }

    fun playStage(stage: AudioPipelineStage, settings: AppSettings) {
        if (_activeStageId.value == stage.id) {
            stopPlayback()
            return
        }
        if (stage.length <= 0) return
        stopPlayback()

        playJob = scope.launch {
            _activeStageId.value = stage.id
            var track: AudioTrack? = null
            var limiter: DynamicsProcessing? = null
            try {
                val minBytes = AudioTrack.getMinBufferSize(
                    PcmAudioProcessor.SAMPLE_RATE,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(4096)

                track = AudioTrack.Builder()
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
                    .setBufferSizeInBytes(minBytes * 2)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()

                if (track.state != AudioTrack.STATE_INITIALIZED) {
                    _statusMessage.value = "Không thể mở loa phát."
                    return@launch
                }

                bluetoothRouter.applyPreferredDevice(track, settings.preferredBluetoothAddress)
                if (stage.useLimiterOnPlay) {
                    limiter = PcmAudioProcessor.attachLimiter(track.audioSessionId, settings)
                }

                track.play()
                var pos = 0
                val chunk = 1024
                while (isActive && pos < stage.length) {
                    val count = min(chunk, stage.length - pos)
                    val written = track.write(stage.pcm, pos, count)
                    if (written <= 0) break
                    pos += written
                }
                if (isActive) {
                    PcmAudioProcessor.awaitPlaybackDrained(
                        track = track,
                        totalFramesWritten = pos,
                        sampleRate = PcmAudioProcessor.SAMPLE_RATE,
                        isCancelled = { !isActive }
                    )
                }
            } catch (e: Exception) {
                if (e !is kotlinx.coroutines.CancellationException) {
                    _statusMessage.value = e.message ?: "Lỗi phát mẫu thử"
                }
            } finally {
                _activeStageId.value = null
                runCatching { limiter?.release() }
                runCatching {
                    track?.pause()
                    track?.flush()
                    track?.release()
                }
            }
        }
    }

    fun playFullAiPreview(text: String, settings: AppSettings) {
        if (text.isBlank()) return
        if (_activeStageId.value == "final_ai") {
            stopPlayback()
            return
        }
        stopPlayback()
        playJob = scope.launch {
            _activeStageId.value = "final_ai"
            val aiBuf = ShortArray(PcmAudioProcessor.SAMPLE_RATE * 20)
            val len = hybridAnnouncerEngine.renderTestFullAiSentence(settings, text, aiBuf)
            if (len <= 0) {
                _activeStageId.value = null
                _statusMessage.value = "TTS chưa sẵn sàng để đọc mẫu AI."
                return@launch
            }
            _activeStageId.value = null
            val fakeStage = AudioPipelineStage(
                id = "final_ai",
                title = "AI Full",
                subtitle = "",
                configTag = "",
                pcm = aiBuf,
                length = len,
                metrics = AudioStageAnalyzer.analyze(aiBuf, 0, len),
                useLimiterOnPlay = true
            )
            playStage(fakeStage, settings)
        }
    }

    fun stopPlayback() {
        playJob?.cancel()
        playJob = null
        _activeStageId.value = null
    }

    fun stopAll() {
        stopPlayback()
        _isRecordingName.value = false
        _isLiveActive.value = false
        keepCapturing = false
        runCatching { activeRecord?.stop() }
        captureJob?.cancel()
        liveJob?.cancel()
        sttJob?.cancel()
        reprocessJob?.cancel()
    }

    /**
     * Đóng gói toàn bộ các tầng âm thanh đã xử lý (.wav) + thông số phân tích + STT + AppSettings
     * thành 1 file `.zip` trong `cacheDir/debug_exports/` để chia sẻ nhanh qua Share Sheet.
     */
    suspend fun exportTestZip(
        context: Context,
        settings: AppSettings,
        appVersionName: String,
        reasonNote: String? = null
    ): File = withContext(Dispatchers.IO) {
        val currentStages = _stages.value
        require(currentStages.isNotEmpty()) { "Chưa có dữ liệu thu thử để export." }

        val exportDir = File(context.cacheDir, "debug_exports").apply {
            if (!exists()) mkdirs()
            val cutoff = System.currentTimeMillis() - 3600_000L
            listFiles()?.forEach { f ->
                if (f.lastModified() < cutoff) runCatching { f.delete() }
            }
        }

        val timeTag = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val zipFile = File(exportDir, "debug_${timeTag}_lab.zip")
        val tempWav = File(exportDir, "tmp_stage.wav")

        val infoJson = JSONObject().apply {
            put("appVersion", appVersionName)
            put("exportedAt", SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()))
            put("sourceMode", lastSourceMode.name)
            _sttResult.value?.let { stt ->
                put("sttResult", JSONObject().apply {
                    put("supported", stt.supported)
                    put("text", stt.text ?: JSONObject.NULL)
                    put("elapsedMs", stt.elapsedMs)
                    put("errorCode", stt.errorCode ?: JSONObject.NULL)
                    put("errorMessage", stt.errorMessage ?: JSONObject.NULL)
                })
            }
            put("stages", JSONArray().apply {
                currentStages.forEach { st ->
                    val m = st.metrics
                    put(JSONObject().apply {
                        put("id", st.id)
                        put("title", st.title)
                        put("configTag", st.configTag)
                        put("durationMs", m.durationMs)
                        put("noiseFloorDb", m.noiseFloorDb.toDouble())
                        put("rmsDb", m.rmsDb.toDouble())
                        put("peakDb", m.peakDb.toDouble())
                        put("estimatedSnrDb", m.estimatedSnrDb.toDouble())
                        put("clippingPercent", m.clippingPercent.toDouble())
                    })
                }
            })
            put("settings", JSONObject(SettingsJsonSerializer.toJson(settings, appVersionName)).optJSONObject("settings"))
            put("recentLogs", JSONArray().apply {
                AppLogger.logs.value.takeLast(80).forEach { entry ->
                    put("[${entry.level.name}] ${entry.tag}: ${entry.message}")
                }
            })
        }.toString(2)

        try {
            ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
                currentStages.forEachIndexed { idx, st ->
                    if (st.length > 0) {
                        PcmAudioProcessor.writeWavFile(
                            file = tempWav,
                            pcm = st.pcm,
                            offset = 0,
                            length = st.length,
                            sampleRate = PcmAudioProcessor.SAMPLE_RATE
                        )
                        zos.putNextEntry(ZipEntry("${idx + 1}_${st.id}.wav"))
                        BufferedInputStream(FileInputStream(tempWav)).use { bis ->
                            val buf = ByteArray(8192)
                            var n: Int
                            while (bis.read(buf).also { n = it } > 0) {
                                zos.write(buf, 0, n)
                            }
                        }
                        zos.closeEntry()
                    }
                }
                zos.putNextEntry(ZipEntry("test_debug_info.json"))
                zos.write(infoJson.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
                com.hospital.patientcaller.data.PatientDebugExporter.writeReasonEntryIfPresent(
                    zos = zos,
                    reasonNote = reasonNote,
                    appVersionName = appVersionName,
                    contextLine = "Audio Lab (${lastSourceMode.name}, ${currentStages.size} stages)"
                )
            }
        } finally {
            runCatching { tempWav.delete() }
        }

        zipFile
    }

    @SuppressLint("MissingPermission")
    private fun openAudioRecord(audioSource: Int): Triple<AudioRecord, Int, Int>? {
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
                    audioSource,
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
}
