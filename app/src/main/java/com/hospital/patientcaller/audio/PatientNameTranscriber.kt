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
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileInputStream
import java.util.Locale

/**
 * Nhận diện tên bệnh nhân từ file WAV đã thu bằng SpeechRecognizer có sẵn của Android (100% Kotlin thuần).
 * Chạy bất đồng bộ hoàn toàn (stream PCM qua ParcelFileDescriptor trên Android 13+), không block Main Thread
 * và không xung đột micro lúc đang giữ nút thu.
 */
class PatientNameTranscriber(
    private val context: Context,
    private val historyRepository: HistoryRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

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
        if (!isSupported()) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !SpeechRecognizer.isRecognitionAvailable(context)
            ) {
                AppLogger.warn("SpeechToText", "Thiết bị không hỗ trợ SpeechRecognizer")
            }
            return null
        }
        return mutex.withLock {
            runTranscription(wavFile)
        }
    }

    private suspend fun runTranscription(wavFile: File): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        if (!wavFile.exists() || wavFile.length() <= 44L) return null

        val pipe = runCatching { ParcelFileDescriptor.createPipe() }
            .onFailure { AppLogger.error("SpeechToText", "Không thể tạo pipe audio", it) }
            .getOrNull() ?: return null

        val readFd = pipe[0]
        val writeFd = pipe[1]
        val resultDeferred = CompletableDeferred<String?>()

        // SpeechRecognizer yêu cầu tạo & gọi startListening trên Main Thread, nhưng xử lý thực tế chạy ở system service
        val recognizer = withContext(Dispatchers.Main) {
            runCatching {
                SpeechRecognizer.createSpeechRecognizer(context).apply {
                    setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) {}
                        override fun onBeginningOfSpeech() {}
                        override fun onRmsChanged(rmsdB: Float) {}
                        override fun onBufferReceived(buffer: ByteArray?) {}
                        override fun onEndOfSpeech() {}
                        override fun onPartialResults(partialResults: Bundle?) {}
                        override fun onEvent(eventType: Int, params: Bundle?) {}

                        override fun onError(error: Int) {
                            if (error != SpeechRecognizer.ERROR_NO_MATCH &&
                                error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                            ) {
                                AppLogger.warn("SpeechToText", "SpeechRecognizer error code=$error")
                            }
                            resultDeferred.complete(null)
                        }

                        override fun onResults(results: Bundle?) {
                            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            val best = matches?.firstOrNull()?.trim()
                            resultDeferred.complete(best)
                        }
                    })

                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(
                            RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                            RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                        )
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "vi-VN")
                        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                        putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, readFd)
                        putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                        putExtra(
                            RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING,
                            AudioFormat.ENCODING_PCM_16BIT
                        )
                        putExtra(
                            RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE,
                            PcmAudioProcessor.SAMPLE_RATE
                        )
                    }
                    startListening(intent)
                }
            }.onFailure { e ->
                AppLogger.error("SpeechToText", "Không thể khởi chạy SpeechRecognizer", e)
                resultDeferred.complete(null)
            }.getOrNull()
        }

        // Stream dữ liệu PCM từ file WAV sang pipe trên Dispatchers.IO (không block Main Thread)
        val streamJob = scope.launch {
            runCatching {
                ParcelFileDescriptor.AutoCloseOutputStream(writeFd).use { outStream ->
                    FileInputStream(wavFile).use { fis ->
                        val header = ByteArray(44)
                        val headerRead = fis.read(header)
                        if (headerRead == 44) {
                            val buf = ByteArray(4096)
                            var n: Int
                            while (fis.read(buf).also { n = it } > 0) {
                                outStream.write(buf, 0, n)
                            }
                            outStream.flush()
                        }
                    }
                }
            }.onFailure { e ->
                AppLogger.warn("SpeechToText", "Lỗi stream PCM sang SpeechRecognizer: ${e.message}")
            }
        }

        val transcript = withTimeoutOrNull(7000L) {
            resultDeferred.await()
        }

        streamJob.cancel()
        runCatching { readFd.close() }
        if (recognizer != null) {
            withContext(Dispatchers.Main) {
                runCatching { recognizer.destroy() }
            }
        }

        return if (!transcript.isNullOrBlank()) {
            formatVietnameseName(transcript)
        } else {
            null
        }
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
