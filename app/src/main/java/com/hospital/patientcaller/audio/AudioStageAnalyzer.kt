package com.hospital.patientcaller.audio

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min

data class AudioStageMetrics(
    val durationMs: Long,
    val rmsDb: Float,
    val peakDb: Float,
    val noiseFloorDb: Float,
    val estimatedSnrDb: Float,
    val clippedSamples: Int,
    val clippingPercent: Float,
    val waveformBars: FloatArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AudioStageMetrics) return false
        return durationMs == other.durationMs &&
            rmsDb == other.rmsDb &&
            peakDb == other.peakDb &&
            noiseFloorDb == other.noiseFloorDb &&
            estimatedSnrDb == other.estimatedSnrDb &&
            clippedSamples == other.clippedSamples &&
            clippingPercent == other.clippingPercent &&
            waveformBars.contentEquals(other.waveformBars)
    }

    override fun hashCode(): Int {
        var result = durationMs.hashCode()
        result = 31 * result + rmsDb.hashCode()
        result = 31 * result + peakDb.hashCode()
        result = 31 * result + noiseFloorDb.hashCode()
        result = 31 * result + estimatedSnrDb.hashCode()
        result = 31 * result + clippedSamples
        result = 31 * result + clippingPercent.hashCode()
        result = 31 * result + waveformBars.contentHashCode()
        return result
    }
}

/**
 * Phân tích thông số kỹ thuật cho từng tầng âm thanh trong Phòng Lab Test Âm Thanh:
 * - Noise Floor (Sàn ồn P10 theo cửa sổ 10ms)
 * - Avg RMS dBFS & Peak Max dBFS
 * - SNR ước tính (dB)
 * - Tỉ lệ vỡ tiếng (Clipping %)
 * - Mini waveform 64 cột
 */
object AudioStageAnalyzer {

    private const val MIN_DB = -96.0f
    private const val CLIP_THRESHOLD = 32700
    private const val BAR_COUNT = 64

    fun analyze(
        buffer: ShortArray,
        offset: Int,
        length: Int,
        sampleRate: Int = PcmAudioProcessor.SAMPLE_RATE
    ): AudioStageMetrics {
        if (length <= 0) {
            return AudioStageMetrics(
                durationMs = 0L,
                rmsDb = MIN_DB,
                peakDb = MIN_DB,
                noiseFloorDb = MIN_DB,
                estimatedSnrDb = 0f,
                clippedSamples = 0,
                clippingPercent = 0f,
                waveformBars = FloatArray(BAR_COUNT)
            )
        }

        val durationMs = (length.toLong() * 1000L) / sampleRate
        val rmsDb = PcmAudioProcessor.computeRmsDb(buffer, offset, length)
        val peakLinear = PcmAudioProcessor.computePeak(buffer, offset, length)
        val peakDb = if (peakLinear <= 1e-6f) MIN_DB else (20.0 * log10(peakLinear.toDouble())).toFloat().coerceAtLeast(MIN_DB)

        var clipped = 0
        val end = offset + length
        for (i in offset until end) {
            if (abs(buffer[i].toInt()) >= CLIP_THRESHOLD) {
                clipped++
            }
        }
        val clippingPercent = (clipped * 100f) / length.toFloat()

        // Tính sàn ồn P10 trên các cửa sổ 10ms
        val winSize = max(1, sampleRate / 100)
        val winCount = max(1, (length + winSize - 1) / winSize)
        val windowDbs = FloatArray(winCount)
        var wIdx = 0
        var pos = 0
        while (pos < length && wIdx < winCount) {
            val wLen = min(winSize, length - pos)
            windowDbs[wIdx++] = PcmAudioProcessor.computeRmsDb(buffer, offset + pos, wLen)
            pos += winSize
        }
        windowDbs.sort(0, wIdx)
        val p10Idx = ((wIdx - 1) * 0.10f).toInt().coerceIn(0, max(0, wIdx - 1))
        val noiseFloorDb = windowDbs[p10Idx]
        val estimatedSnrDb = (rmsDb - noiseFloorDb).coerceAtLeast(0f)

        // Dựng 64 cột biên độ chuẩn hóa (peak mỗi đoạn)
        val bars = FloatArray(BAR_COUNT)
        val samplesPerBar = max(1, length / BAR_COUNT)
        for (b in 0 until BAR_COUNT) {
            val bStart = offset + min(length - 1, b * samplesPerBar)
            val bEnd = if (b == BAR_COUNT - 1) end else min(end, bStart + samplesPerBar)
            var localPeak = 0
            for (j in bStart until bEnd) {
                val v = abs(buffer[j].toInt())
                if (v > localPeak) localPeak = v
            }
            bars[b] = (localPeak / 32768f).coerceIn(0f, 1f)
        }

        return AudioStageMetrics(
            durationMs = durationMs,
            rmsDb = rmsDb,
            peakDb = peakDb,
            noiseFloorDb = noiseFloorDb,
            estimatedSnrDb = estimatedSnrDb,
            clippedSamples = clipped,
            clippingPercent = clippingPercent,
            waveformBars = bars
        )
    }
}
