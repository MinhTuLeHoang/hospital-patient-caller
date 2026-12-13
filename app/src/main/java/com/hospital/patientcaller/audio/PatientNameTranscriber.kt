package com.hospital.patientcaller.audio

import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.hospital.patientcaller.data.AppLogger
import com.hospital.patientcaller.data.HistoryRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Locale

data class SttDiagnosticResult(
    val supported: Boolean,
    val text: String?,
    val elapsedMs: Long,
    val errorCode: Int? = null,
    val errorMessage: String? = null
)

/**
 * Nhận diện tên bệnh nhân từ file WAV / PCM bằng SpeechRecognizer có sẵn của Android (100% Kotlin thuần).
 * Resample về 16kHz + chèn đệm im lặng VAD để SpeechRecognizer nhận diện ổn định qua ParcelFileDescriptor (Android 13+).
 */
class PatientNameTranscriber(
    private val context: Context,
    private val historyRepository: HistoryRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    companion object {
        private const val STT_SAMPLE_RATE = 16000
        private const val LEAD_SILENCE_MS = 300
        private const val TAIL_SILENCE_MS = 500
        private const val CHUNK_MS = 20
    }

    fun isSupported(): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            SpeechRecognizer.isRecognitionAvailable(context)
    }

    fun transcribeAsync(callId: String, wavFile: File) {
        if (!isSupported()) return

        scope.launch {
            val formatted = transcribeBlocking(wavFile)
            if (!formatted.isNullOrBlank()) {
                historyRepository.updateLabel(callId, formatted)
            }
        }
    }

    suspend fun transcribeBlocking(wavFile: File): String? {
        return transcribeWithDiagnostics(wavFile).text
    }

    suspend fun transcribeWithDiagnostics(wavFile: File): SttDiagnosticResult {
        val startMs = System.currentTimeMillis()
        if (!isSupported()) {
            val msg = when {
                Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ->
                    "Cần Android 13+ để nhận diện từ file (máy đang chạy API ${Build.VERSION.SDK_INT})"
                else ->
                    "Không tìm thấy dịch vụ SpeechRecognizer trên thiết bị"
            }
            AppLogger.warn("SpeechToText", msg)
            return SttDiagnosticResult(
                supported = false,
                text = null,
                elapsedMs = System.currentTimeMillis() - startMs,
                errorMessage = msg
            )
        }
        return mutex.withLock {
            runTranscriptionFromFile(wavFile, startMs)
        }
    }

    suspend fun transcribePcmWithDiagnostics(
        pcm: ShortArray,
        offset: Int,
        length: Int,
        sampleRate: Int = PcmAudioProcessor.SAMPLE_RATE
    ): SttDiagnosticResult {
        val startMs = System.currentTimeMillis()
        if (!isSupported()) {
            val msg = when {
                Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ->
                    "Cần Android 13+ để nhận diện từ file (máy đang chạy API ${Build.VERSION.SDK_INT})"
                else ->
                    "Không tìm thấy dịch vụ SpeechRecognizer trên thiết bị"
            }
            AppLogger.warn("SpeechToText", msg)
            return SttDiagnosticResult(
                supported = false,
                text = null,
                elapsedMs = System.currentTimeMillis() - startMs,
                errorMessage = msg
            )
        }
        if (length <= 0) {
            return SttDiagnosticResult(
                supported = true,
                text = null,
                elapsedMs = System.currentTimeMillis() - startMs,
                errorMessage = "Dữ liệu âm thanh rỗng"
            )
        }
        return mutex.withLock {
            runTranscriptionFromPcm(pcm, offset, length, sampleRate, startMs)
        }
    }

    private suspend fun runTranscriptionFromFile(wavFile: File, startMs: Long): SttDiagnosticResult {
        if (!wavFile.exists() || wavFile.length() <= 44L) {
            return SttDiagnosticResult(
                supported = true,
                text = null,
                elapsedMs = System.currentTimeMillis() - startMs,
                errorMessage = "File WAV không tồn tại hoặc rỗng"
            )
        }
        val maxSamples = PcmAudioProcessor.SAMPLE_RATE * 15
        val buffer = ShortArray(maxSamples)
        val loaded = PcmAudioProcessor.readWavIntoBuffer(
            file = wavFile,
            outBuffer = buffer,
            targetSampleRate = PcmAudioProcessor.SAMPLE_RATE
        )
        if (loaded <= 0) {
            return SttDiagnosticResult(
                supported = true,
                text = null,
                elapsedMs = System.currentTimeMillis() - startMs,
                errorMessage = "Không đọc được mẫu PCM từ WAV"
            )
        }
        return runTranscriptionFromPcm(buffer, 0, loaded, PcmAudioProcessor.SAMPLE_RATE, startMs)
    }

    private suspend fun runTranscriptionFromPcm(
        pcm: ShortArray,
        offset: Int,
        length: Int,
        sourceRate: Int,
        startMs: Long
    ): SttDiagnosticResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return SttDiagnosticResult(false, null, System.currentTimeMillis() - startMs)
        }

        val pipe = runCatching { ParcelFileDescriptor.createPipe() }
            .onFailure { AppLogger.error("SpeechToText", "Không thể tạo pipe audio", it) }
            .getOrNull() ?: return SttDiagnosticResult(
            supported = true,
            text = null,
            elapsedMs = System.currentTimeMillis() - startMs,
            errorMessage = "Không thể tạo pipe audio"
        )

        val readFd = pipe[0]
        val writeFd = pipe[1]
        val resultDeferred = CompletableDeferred<Pair<String?, Int?>>()
        var latestPartial: String? = null

        val recognizer = withContext(Dispatchers.Main) {
            runCatching {
                SpeechRecognizer.createSpeechRecognizer(context).apply {
                    setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) {}
                        override fun onBeginningOfSpeech() {}
                        override fun onRmsChanged(rmsdB: Float) {}
                        override fun onBufferReceived(buffer: ByteArray?) {}
                        override fun onEndOfSpeech() {}

                        override fun onPartialResults(partialResults: Bundle?) {
                            val partial = partialResults
                                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                ?.firstOrNull()
                                ?.trim()
                            if (!partial.isNullOrBlank()) {
                                latestPartial = partial
                            }
                        }

                        override fun onEvent(eventType: Int, params: Bundle?) {}

                        override fun onError(error: Int) {
                            val fallback = latestPartial?.takeIf { it.isNotBlank() }
                            AppLogger.warn(
                                "SpeechToText",
                                "SpeechRecognizer error=${describeSttError(error)} (code=$error), partial=${fallback ?: "none"}"
                            )
                            if (!resultDeferred.isCompleted) {
                                resultDeferred.complete(fallback to error)
                            }
                        }

                        override fun onResults(results: Bundle?) {
                            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            val best = matches?.firstOrNull()?.trim() ?: latestPartial
                            if (!resultDeferred.isCompleted) {
                                resultDeferred.complete(best to null)
                            }
                        }
                    })

                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(
                            RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                            RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                        )
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "vi-VN")
                        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                        putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, readFd)
                        putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                        putExtra(
                            RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING,
                            AudioFormat.ENCODING_PCM_16BIT
                        )
                        putExtra(
                            RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE,
                            STT_SAMPLE_RATE
                        )
                    }
                    startListening(intent)
                }
            }.onFailure { e ->
                AppLogger.error("SpeechToText", "Không thể khởi chạy SpeechRecognizer", e)
                if (!resultDeferred.isCompleted) {
                    resultDeferred.complete(null to -1)
                }
            }.getOrNull()
        }

        // Resample về 16kHz + đệm im lặng đầu/đuôi để VAD của hệ thống bắt trọn câu và chốt kết quả ổn định
        val streamJob = scope.launch {
            runCatching {
                val resampledMax = ((length.toLong() * STT_SAMPLE_RATE) / sourceRate + 16).toInt()
                val resampled16k = ShortArray(resampledMax)
                val resampledLen = PcmAudioProcessor.resampleLinear(
                    src = pcm,
                    srcOffset = offset,
                    srcLength = length,
                    srcRate = sourceRate,
                    dst = resampled16k,
                    dstOffset = 0,
                    dstMaxLength = resampled16k.size,
                    dstRate = STT_SAMPLE_RATE
                )

                val chunkSamples = (STT_SAMPLE_RATE * CHUNK_MS) / 1000
                val chunkBytes = ByteArray(chunkSamples * 2)
                val leadChunks = LEAD_SILENCE_MS / CHUNK_MS
                val tailChunks = TAIL_SILENCE_MS / CHUNK_MS

                ParcelFileDescriptor.AutoCloseOutputStream(writeFd).use { outStream ->
                    // 1. Lead silence (300ms)
                    chunkBytes.fill(0)
                    repeat(leadChunks) {
                        outStream.write(chunkBytes)
                        outStream.flush()
                        delay(8L)
                    }

                    // 2. Speech PCM @ 16kHz
                    var pos = 0
                    while (pos < resampledLen) {
                        val n = minOf(chunkSamples, resampledLen - pos)
                        for (i in 0 until n) {
                            val s = resampled16k[pos + i].toInt()
                            chunkBytes[i * 2] = (s and 0xFF).toByte()
                            chunkBytes[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
                        }
                        outStream.write(chunkBytes, 0, n * 2)
                        outStream.flush()
                        pos += n
                        delay(8L)
                    }

                    // 3. Tail silence (500ms)
                    chunkBytes.fill(0)
                    repeat(tailChunks) {
                        outStream.write(chunkBytes)
                        outStream.flush()
                        delay(8L)
                    }
                }
            }.onFailure { e ->
                AppLogger.warn("SpeechToText", "Lỗi stream PCM sang SpeechRecognizer: ${e.message}")
            }
        }

        val outcome = withTimeoutOrNull(8000L) {
            resultDeferred.await()
        }

        streamJob.cancel()
        runCatching { readFd.close() }
        if (recognizer != null) {
            withContext(Dispatchers.Main) {
                runCatching { recognizer.destroy() }
            }
        }

        val elapsed = System.currentTimeMillis() - startMs
        val rawText = outcome?.first
        val errorCode = outcome?.second
        val formatted = if (!rawText.isNullOrBlank()) formatVietnameseName(rawText) else null
        val errMsg = when {
            formatted != null -> null
            outcome == null -> "Quá thời gian chờ phản hồi STT (8s)"
            errorCode != null -> describeSttError(errorCode)
            else -> "Không nhận diện được lời nói"
        }

        return SttDiagnosticResult(
            supported = true,
            text = formatted,
            elapsedMs = elapsed,
            errorCode = if (formatted != null) null else errorCode,
            errorMessage = errMsg
        )
    }

    private fun describeSttError(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_AUDIO -> "Lỗi nguồn âm thanh (ERROR_AUDIO)"
        SpeechRecognizer.ERROR_CLIENT -> "Lỗi phía client (ERROR_CLIENT)"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Thiếu quyền RECORD_AUDIO"
        SpeechRecognizer.ERROR_NETWORK -> "Lỗi mạng (cần mạng hoặc gói ngôn ngữ offline vi-VN)"
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Quá thời gian kết nối mạng STT"
        SpeechRecognizer.ERROR_NO_MATCH -> "Không khớp giọng nói (ERROR_NO_MATCH)"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Bộ nhận diện đang bận"
        SpeechRecognizer.ERROR_SERVER -> "Lỗi máy chủ STT"
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Không phát hiện tiếng nói (ERROR_SPEECH_TIMEOUT)"
        else -> "Lỗi STT ($code)"
    }

    private fun formatVietnameseName(raw: String): String {
        val locale = Locale("vi", "VN")
        return raw.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .joinToString(" ") { word ->
                word.lowercase(locale).replaceFirstChar { ch ->
                    if (ch.isLowerCase()) ch.titlecase(locale) else ch.toString()
                }
            }
    }
}
