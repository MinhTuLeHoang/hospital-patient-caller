package com.hospital.patientcaller.audio

import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import com.hospital.patientcaller.data.NoiseReductionLevel
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp

/**
 * Khử nhiễu đa tầng:
 * 1. Tầng phần cứng (C++ AudioFlinger): NoiseSuppressor + AcousticEchoCanceler.
 * 2. Tầng phần mềm (Zero-Allocation): 1st-order High-Pass Filter (~80Hz-120Hz) + Adaptive Noise Gate.
 */
class NoiseFilterProcessor {

    private var noiseSuppressor: NoiseSuppressor? = null
    private var echoCanceler: AcousticEchoCanceler? = null

    // Trạng thái bộ lọc thông cao (primitive fields -> zero allocation)
    private var hpfPrevInput: Float = 0f
    private var hpfPrevOutput: Float = 0f

    // Trạng thái Adaptive Noise Gate (primitive fields -> zero allocation)
    private var gateEnvelope: Float = 0f
    private var gateGain: Float = 1f

    fun attachHardwareEffects(
        audioSessionId: Int,
        enableNoiseSuppressor: Boolean,
        enableEchoCanceler: Boolean
    ) {
        releaseHardwareEffects()
        if (enableNoiseSuppressor && NoiseSuppressor.isAvailable()) {
            runCatching {
                noiseSuppressor = NoiseSuppressor.create(audioSessionId)?.apply {
                    enabled = true
                }
            }
        }
        if (enableEchoCanceler && AcousticEchoCanceler.isAvailable()) {
            runCatching {
                echoCanceler = AcousticEchoCanceler.create(audioSessionId)?.apply {
                    enabled = true
                }
            }
        }
    }

    fun releaseHardwareEffects() {
        runCatching { noiseSuppressor?.release() }
        noiseSuppressor = null
        runCatching { echoCanceler?.release() }
        echoCanceler = null
    }

    fun resetFilterState() {
        hpfPrevInput = 0f
        hpfPrevOutput = 0f
        gateEnvelope = 0f
        gateGain = 1f
    }

    /**
     * Xử lý khử nhiễu trực tiếp trên mảng đệm cấp phát sẵn (Zero-Allocation).
     */
    fun processInPlace(
        buffer: ShortArray,
        offset: Int,
        length: Int,
        sampleRate: Int,
        level: NoiseReductionLevel
    ) {
        if (level == NoiseReductionLevel.OFF || length <= 0) return

        val cutoffHz = when (level) {
            NoiseReductionLevel.OFF -> 0f
            NoiseReductionLevel.LOW -> 80f
            NoiseReductionLevel.MEDIUM -> 100f
            NoiseReductionLevel.HIGH -> 120f
        }

        // Ngưỡng tuyến tính tương ứng mức dBFS (-50dB, -42dB, -34dB)
        val gateThreshold = when (level) {
            NoiseReductionLevel.OFF -> 0f
            NoiseReductionLevel.LOW -> 0.00316f
            NoiseReductionLevel.MEDIUM -> 0.00794f
            NoiseReductionLevel.HIGH -> 0.01995f
        }

        val gateFloor = when (level) {
            NoiseReductionLevel.OFF -> 1.0f
            NoiseReductionLevel.LOW -> 0.25f
            NoiseReductionLevel.MEDIUM -> 0.08f
            NoiseReductionLevel.HIGH -> 0.02f
        }

        // Hệ số 1st-order High-Pass Filter: alpha = RC / (RC + dt)
        val rc = 1.0f / (2.0f * PI.toFloat() * cutoffHz)
        val dt = 1.0f / sampleRate.toFloat()
        val hpfAlpha = rc / (rc + dt)

        // Hệ số Envelope follower (~5ms attack, ~80ms release)
        val envAttack = exp(-1.0f / (0.005f * sampleRate))
        val envRelease = exp(-1.0f / (0.080f * sampleRate))
        val gainSmooth = 0.02f

        val end = offset + length
        for (i in offset until end) {
            val x = buffer[i].toFloat() / 32768.0f

            // 1. High-Pass Filter cắt tiếng ù điều hòa/quạt
            val yHpf = hpfAlpha * (hpfPrevOutput + x - hpfPrevInput)
            hpfPrevInput = x
            hpfPrevOutput = yHpf

            // 2. Adaptive Noise Gate
            val absY = abs(yHpf)
            val envCoeff = if (absY > gateEnvelope) envAttack else envRelease
            gateEnvelope = envCoeff * gateEnvelope + (1.0f - envCoeff) * absY

            val targetGain = if (gateEnvelope >= gateThreshold) 1.0f else gateFloor
            gateGain += (targetGain - gateGain) * gainSmooth

            val outFloat = yHpf * gateGain * 32767.0f
            val clamped = when {
                outFloat > 32767.0f -> 32767
                outFloat < -32768.0f -> -32768
                else -> outFloat.toInt()
            }
            buffer[i] = clamped.toShort()
        }
    }
}
