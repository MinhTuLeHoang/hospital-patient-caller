package com.hospital.patientcaller.audio

import android.media.AudioTrack
import android.media.audiofx.DynamicsProcessing
import com.hospital.patientcaller.data.AppLogger
import com.hospital.patientcaller.data.AppSettings
import kotlinx.coroutines.delay
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Zero-Allocation DSP & tiện ích WAV 24kHz 16-bit Mono.
 * Mọi hàm xử lý đều thao tác trực tiếp trên ShortArray/ByteArray đã cấp phát sẵn.
 */
object PcmAudioProcessor {

    const val SAMPLE_RATE = 24000
    private const val MIN_DB = -96.0f
    private const val LIMITER_RATIO = 10.0f
    private const val LIMITER_POST_GAIN_DB = 0.0f
    private const val PEAK_HEADROOM = 0.95f

    fun computeRmsDb(buffer: ShortArray, offset: Int, length: Int): Float {
        if (length <= 0) return MIN_DB
        var sumSq = 0.0
        val end = offset + length
        for (i in offset until end) {
            val norm = buffer[i].toDouble() / 32768.0
            sumSq += norm * norm
        }
        val rms = sqrt(sumSq / length.toDouble())
        if (rms <= 1e-6) return MIN_DB
        return (20.0 * log10(rms)).toFloat().coerceAtLeast(MIN_DB)
    }

    fun computeNormalizedRms(buffer: ShortArray, offset: Int, length: Int): Float {
        val db = computeRmsDb(buffer, offset, length)
        return ((db + 60f) / 60f).coerceIn(0f, 1f)
    }

    fun computePeak(buffer: ShortArray, offset: Int, length: Int): Float {
        if (length <= 0) return 0f
        var maxSample = 0
        val end = offset + length
        for (i in offset until end) {
            val s = abs(buffer[i].toInt())
            if (s > maxSample) maxSample = s
        }
        return maxSample.toFloat() / 32768.0f
    }

    fun applyGainInPlace(buffer: ShortArray, offset: Int, length: Int, gainFactor: Float) {
        if (length <= 0 || gainFactor == 1.0f) return
        val end = offset + length
        for (i in offset until end) {
            val scaled = buffer[i].toFloat() * gainFactor
            buffer[i] = when {
                scaled > 32767f -> 32767
                scaled < -32768f -> -32768
                else -> scaled.toInt().toShort()
            }
        }
    }

    /**
     * Cắt khoảng lặng đầu/cuối theo cửa sổ 10ms, ghi kết quả [startSample, endSample] vào outBounds (size >= 2).
     * Zero-Allocation.
     */
    fun findTrimBounds(
        buffer: ShortArray,
        length: Int,
        sampleRate: Int,
        thresholdDb: Float,
        outBounds: IntArray
    ) {
        if (length <= 0) {
            outBounds[0] = 0
            outBounds[1] = 0
            return
        }
        val windowSize = max(1, sampleRate / 100) // 10ms
        val leadPaddingSamples = windowSize * 5   // giữ lại 50ms đệm đầu
        val tailPaddingSamples = windowSize * 15  // giữ lại 150ms đệm đuôi để âm cuối tròn tiếng

        var startSample = 0
        var foundStart = false
        var pos = 0
        while (pos < length) {
            val winLen = min(windowSize, length - pos)
            if (computeRmsDb(buffer, pos, winLen) >= thresholdDb) {
                startSample = max(0, pos - leadPaddingSamples)
                foundStart = true
                break
            }
            pos += windowSize
        }

        if (!foundStart) {
            outBounds[0] = 0
            outBounds[1] = 0
            return
        }

        var endSample = length
        pos = length - windowSize
        while (pos >= startSample) {
            val safePos = max(0, pos)
            val winLen = min(windowSize, length - safePos)
            if (computeRmsDb(buffer, safePos, winLen) >= thresholdDb) {
                endSample = min(length, safePos + winLen + tailPaddingSamples)
                break
            }
            pos -= windowSize
        }

        outBounds[0] = startSample
        outBounds[1] = max(startSample, endSample)
    }

    /**
     * Chuẩn hóa RMS về targetRmsDb kết hợp Soft-Knee Speech Compressor (Zero-Allocation):
     * - Nếu không chạm trần peak: khuếch đại tuyến tính chuẩn xác.
     * - Nếu có vài đỉnh nhọn (phụ âm bật hơi): nén êm phần đỉnh vượt 0.60f tiến về 0.95f
     *   để phần thân giọng nói vẫn đạt đủ targetRmsDb mà không bị kẹt nhỏ tiếng và 0% clipping.
     */
    fun normalizeRmsInPlace(buffer: ShortArray, offset: Int, length: Int, targetRmsDb: Float) {
        if (length <= 0) return
        val currentDb = computeRmsDb(buffer, offset, length)
        if (currentDb <= MIN_DB + 1f) return
        val peak = computePeak(buffer, offset, length)
        if (peak <= 1e-5f) return

        val desiredGain = 10.0f.pow((targetRmsDb - currentDb) / 20.0f).coerceIn(0.1f, 12.0f)
        val maxSafeGain = PEAK_HEADROOM / peak
        if (desiredGain <= maxSafeGain) {
            applyGainInPlace(buffer, offset, length, desiredGain)
            return
        }

        val threshold = 0.60f
        val headroom = PEAK_HEADROOM - threshold
        val end = offset + length
        for (i in offset until end) {
            val scaled = (buffer[i].toFloat() / 32768.0f) * desiredGain
            val absVal = abs(scaled)
            val outNorm = if (absVal <= threshold) {
                scaled
            } else {
                val excess = absVal - threshold
                val compressed = threshold + headroom * (excess / (excess + headroom))
                if (scaled >= 0f) compressed else -compressed
            }
            val sampleInt = (outNorm * 32767.0f).toInt()
            buffer[i] = sampleInt.coerceIn(-32768, 32767).toShort()
        }
    }

    /**
     * Tạo fade-in/fade-out mượt ở 2 đầu đoạn thu để nối câu tự nhiên, không bị khựng/pop.
     */
    fun applyEdgeFadeInPlace(
        buffer: ShortArray,
        offset: Int,
        length: Int,
        sampleRate: Int,
        fadeInMs: Int = 15,
        fadeOutMs: Int = 35
    ) {
        if (length <= 0) return
        val fadeInSamples = min((sampleRate * fadeInMs) / 1000, length / 3)
        val fadeOutSamples = min((sampleRate * fadeOutMs) / 1000, length / 2)

        for (i in 0 until fadeInSamples) {
            val factor = i.toFloat() / fadeInSamples.toFloat()
            buffer[offset + i] = (buffer[offset + i] * factor).toInt().toShort()
        }
        for (i in 0 until fadeOutSamples) {
            val factor = (fadeOutSamples - i).toFloat() / fadeOutSamples.toFloat()
            val idx = offset + length - fadeOutSamples + i
            buffer[idx] = (buffer[idx] * factor).toInt().toShort()
        }
    }

    /**
     * Đổi tốc độ đọc (Time-Stretch) giữ nguyên cao độ giọng nói bằng Overlap-Add (OLA)
     * với cửa sổ Hann 30ms (50% overlap). Zero-Allocation khi dùng chung dstBuffer cấp phát sẵn.
     * Trả về số lượng sample mới trong dstBuffer.
     */
    fun timeStretchOla(
        src: ShortArray,
        srcOffset: Int,
        srcLength: Int,
        speed: Float,
        sampleRate: Int,
        dst: ShortArray
    ): Int {
        if (srcLength <= 0) return 0
        val clampedSpeed = speed.coerceIn(0.75f, 1.5f)
        if (abs(clampedSpeed - 1.0f) < 0.02f) {
            val count = min(srcLength, dst.size)
            System.arraycopy(src, srcOffset, dst, 0, count)
            return count
        }

        val winSize = ((sampleRate * 30) / 1000).coerceAtLeast(120) // 30ms = 720 samples @ 24kHz
        val synthesisHop = winSize / 2                               // 50% overlap
        val analysisHop = max(1, (synthesisHop * clampedSpeed).toInt())

        val outLen = min((srcLength / clampedSpeed).toInt() + winSize, dst.size)
        // Xóa sạch vùng nhớ đích trước khi cộng chồng (zero allocation)
        for (i in 0 until outLen) {
            dst[i] = 0
        }

        var inPos = 0
        var outPos = 0
        while (inPos + winSize <= srcLength && outPos + winSize <= outLen) {
            for (i in 0 until winSize) {
                // Cửa sổ tam giác (Bartlett) 50% overlap có tổng trọng số luôn = 1.0 (COLAs)
                val half = winSize / 2f
                val w = if (i < half) i / half else (winSize - i) / half
                val sample = src[srcOffset + inPos + i].toFloat() * w
                val sum = dst[outPos + i].toFloat() + sample
                dst[outPos + i] = when {
                    sum > 32767f -> 32767
                    sum < -32768f -> -32768
                    else -> sum.toInt().toShort()
                }
            }
            inPos += analysisHop
            outPos += synthesisHop
        }

        return min(outPos + synthesisHop, outLen)
    }

    /**
     * Resample tuyến tính từ srcRate về dstRate vào outBuffer. Trả về số sample đã ghi.
     */
    fun resampleLinear(
        src: ShortArray,
        srcOffset: Int,
        srcLength: Int,
        srcRate: Int,
        dst: ShortArray,
        dstOffset: Int,
        dstMaxLength: Int,
        dstRate: Int
    ): Int {
        if (srcLength <= 0 || dstMaxLength <= 0) return 0
        if (srcRate == dstRate) {
            val count = min(srcLength, dstMaxLength)
            System.arraycopy(src, srcOffset, dst, dstOffset, count)
            return count
        }
        val ratio = srcRate.toDouble() / dstRate.toDouble()
        val targetCount = min((srcLength / ratio).toInt(), dstMaxLength)
        for (i in 0 until targetCount) {
            val srcPos = i * ratio
            val idx0 = srcPos.toInt().coerceIn(0, srcLength - 1)
            val idx1 = (idx0 + 1).coerceIn(0, srcLength - 1)
            val frac = (srcPos - idx0).toFloat()
            val s0 = src[srcOffset + idx0].toFloat()
            val s1 = src[srcOffset + idx1].toFloat()
            dst[dstOffset + i] = (s0 + (s1 - s0) * frac).toInt().toShort()
        }
        return targetCount
    }

    /**
     * Chờ AudioTrack phát hết số frame đã ghi vào buffer trước khi stop/release (tránh cắt đuôi câu).
     */
    suspend fun awaitPlaybackDrained(
        track: AudioTrack,
        totalFramesWritten: Int,
        sampleRate: Int,
        isCancelled: () -> Boolean
    ) {
        if (totalFramesWritten <= 0) return
        val maxWaitMs = ((totalFramesWritten.toLong() * 1000L) / sampleRate) + 800L
        val startMs = System.currentTimeMillis()
        var lastHead = -1
        var stallCount = 0

        while (!isCancelled()) {
            val head = runCatching { track.playbackHeadPosition }.getOrDefault(totalFramesWritten)
            if (head >= totalFramesWritten) break
            if (head == lastHead) {
                stallCount++
                if (stallCount > 25) break // ~500ms không tiến triển -> thoát an toàn
            } else {
                stallCount = 0
                lastHead = head
            }
            if (System.currentTimeMillis() - startMs >= maxWaitMs) {
                AppLogger.warn("PcmAudioProcessor", "Chờ phát hết buffer quá thời gian (${maxWaitMs}ms)")
                break
            }
            delay(20L)
        }
    }

    /**
     * Gắn DynamicsProcessing Limiter ở tầng C++ hệ thống (AudioFlinger) vào AudioTrack.
     */
    fun attachLimiter(audioSessionId: Int, settings: AppSettings): DynamicsProcessing? {
        return runCatching {
            val config = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                1,
                false, 0,
                false, 0,
                false, 0,
                true
            ).build()

            DynamicsProcessing(0, audioSessionId, config).apply {
                val limiter = DynamicsProcessing.Limiter(
                    true,
                    true,
                    0,
                    settings.limiterAttackMs,
                    settings.limiterReleaseMs,
                    LIMITER_RATIO,
                    settings.limiterCeilingDb,
                    LIMITER_POST_GAIN_DB
                )
                setLimiterAllChannelsTo(limiter)
                enabled = true
            }
        }.onFailure { e ->
            AppLogger.warn("PcmAudioProcessor", "Thiết bị không hỗ trợ DynamicsProcessing Limiter: ${e.message}")
        }.getOrNull()
    }

    fun writeWavFile(file: File, pcm: ShortArray, offset: Int, length: Int, sampleRate: Int = SAMPLE_RATE) {
        val byteDataLen = length * 2
        val totalDataLen = byteDataLen + 36
        val header = ByteArray(44)

        header[0] = 'R'.code.toByte(); header[1] = 'I'.code.toByte()
        header[2] = 'F'.code.toByte(); header[3] = 'F'.code.toByte()
        writeIntLE(header, 4, totalDataLen)
        header[8] = 'W'.code.toByte(); header[9] = 'A'.code.toByte()
        header[10] = 'V'.code.toByte(); header[11] = 'E'.code.toByte()
        header[12] = 'f'.code.toByte(); header[13] = 'm'.code.toByte()
        header[14] = 't'.code.toByte(); header[15] = ' '.code.toByte()
        writeIntLE(header, 16, 16)
        writeShortLE(header, 20, 1)
        writeShortLE(header, 22, 1)
        writeIntLE(header, 24, sampleRate)
        writeIntLE(header, 28, sampleRate * 2)
        writeShortLE(header, 32, 2)
        writeShortLE(header, 34, 16)
        header[36] = 'd'.code.toByte(); header[37] = 'a'.code.toByte()
        header[38] = 't'.code.toByte(); header[39] = 'a'.code.toByte()
        writeIntLE(header, 40, byteDataLen)

        FileOutputStream(file).use { fos ->
            fos.write(header)
            val byteBuf = ByteArray(4096)
            var idx = offset
            val end = offset + length
            while (idx < end) {
                var bPos = 0
                while (idx < end && bPos < byteBuf.size) {
                    val s = pcm[idx].toInt()
                    byteBuf[bPos++] = (s and 0xFF).toByte()
                    byteBuf[bPos++] = ((s ushr 8) and 0xFF).toByte()
                    idx++
                }
                fos.write(byteBuf, 0, bPos)
            }
        }
    }

    fun readWavIntoBuffer(
        file: File,
        outBuffer: ShortArray,
        targetSampleRate: Int = SAMPLE_RATE
    ): Int {
        if (!file.exists()) return 0
        val bytes = FileInputStream(file).use { it.readBytes() }
        if (bytes.size < 44) return 0

        var srcChannels = 1
        var srcSampleRate = targetSampleRate
        var dataOffset = -1
        var dataSize = 0

        var pos = 12
        while (pos + 8 <= bytes.size) {
            val chunkId = String(bytes, pos, 4, Charsets.US_ASCII)
            val chunkSize = readIntLE(bytes, pos + 4)
            val chunkDataStart = pos + 8
            if (chunkId == "fmt " && chunkDataStart + 16 <= bytes.size) {
                srcChannels = readShortLE(bytes, chunkDataStart + 2).coerceAtLeast(1)
                srcSampleRate = readIntLE(bytes, chunkDataStart + 4).coerceAtLeast(8000)
            } else if (chunkId == "data") {
                dataOffset = chunkDataStart
                dataSize = min(chunkSize, bytes.size - chunkDataStart)
                break
            }
            pos = chunkDataStart + chunkSize + (chunkSize and 1)
        }

        if (dataOffset < 0 || dataSize <= 0) return 0

        val frameBytes = 2 * srcChannels
        val totalSrcFrames = dataSize / frameBytes
        if (totalSrcFrames <= 0) return 0

        if (srcSampleRate == targetSampleRate && srcChannels == 1) {
            val count = min(totalSrcFrames, outBuffer.size)
            for (i in 0 until count) {
                val bIdx = dataOffset + i * 2
                val lo = bytes[bIdx].toInt() and 0xFF
                val hi = bytes[bIdx + 1].toInt()
                outBuffer[i] = ((hi shl 8) or lo).toShort()
            }
            return count
        }

        val ratio = srcSampleRate.toDouble() / targetSampleRate.toDouble()
        val targetCount = min((totalSrcFrames / ratio).toInt(), outBuffer.size)
        for (i in 0 until targetCount) {
            val srcPos = i * ratio
            val idx0 = srcPos.toInt().coerceIn(0, totalSrcFrames - 1)
            val idx1 = (idx0 + 1).coerceIn(0, totalSrcFrames - 1)
            val frac = (srcPos - idx0).toFloat()

            val s0 = readMonoFrame(bytes, dataOffset + idx0 * frameBytes, srcChannels)
            val s1 = readMonoFrame(bytes, dataOffset + idx1 * frameBytes, srcChannels)
            outBuffer[i] = (s0 + (s1 - s0) * frac).toInt().toShort()
        }
        return targetCount
    }

    private fun readMonoFrame(bytes: ByteArray, offset: Int, channels: Int): Float {
        var sum = 0f
        for (c in 0 until channels) {
            val bIdx = offset + c * 2
            val lo = bytes[bIdx].toInt() and 0xFF
            val hi = bytes[bIdx + 1].toInt()
            sum += ((hi shl 8) or lo).toShort().toFloat()
        }
        return sum / channels.toFloat()
    }

    private fun writeIntLE(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = (value and 0xFF).toByte()
        buf[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        buf[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        buf[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }

    private fun writeShortLE(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = (value and 0xFF).toByte()
        buf[offset + 1] = ((value ushr 8) and 0xFF).toByte()
    }

    private fun readIntLE(buf: ByteArray, offset: Int): Int {
        return (buf[offset].toInt() and 0xFF) or
            ((buf[offset + 1].toInt() and 0xFF) shl 8) or
            ((buf[offset + 2].toInt() and 0xFF) shl 16) or
            ((buf[offset + 3].toInt() and 0xFF) shl 24)
    }

    private fun readShortLE(buf: ByteArray, offset: Int): Int {
        return (buf[offset].toInt() and 0xFF) or
            ((buf[offset + 1].toInt() and 0xFF) shl 8)
    }
}
