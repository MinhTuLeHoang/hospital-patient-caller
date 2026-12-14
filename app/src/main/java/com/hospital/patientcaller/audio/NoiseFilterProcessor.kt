package com.hospital.patientcaller.audio

import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import com.hospital.patientcaller.data.NoiseReductionLevel
import kotlin.math.PI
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

    // Trạng thái Adaptive Noise Gate theo năng lượng RMS (primitive fields -> zero allocation)
    private var gateEnergy: Float = 0f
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
        gateEnergy = 0f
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

        // So sánh trực tiếp theo bình phương năng lượng (yHpf^2 vs threshold^2) để tránh sqrt() mỗi sample
        val gateThresholdSq = gateThreshold * gateThreshold

        // Symmetric 5ms RMS energy EMA: không bị gai nhiễu đơn lẻ đẩy vọt như peak-follower,
        // nhưng vẫn vượt ngưỡng trong < 0.2ms khi có âm bật hơi T/P.
        val rmsAlpha = exp(-1.0f / (0.005f * sampleRate))
        val gainOpenSmooth = 0.08f   // mở gate nhanh (<1ms) để giữ trọn phụ âm bật hơi đầu từ
        val gainCloseSmooth = 0.0015f // đóng gate êm (~30-60ms) để không bị khựng giữa các âm tiết

        val end = offset + length
        for (i in offset until end) {
            val x = buffer[i].toFloat() / 32768.0f

            // 1. High-Pass Filter cắt tiếng ù điều hòa/quạt
            val yHpf = hpfAlpha * (hpfPrevOutput + x - hpfPrevInput)
            hpfPrevInput = x
            hpfPrevOutput = yHpf

            // 2. RMS Energy Noise Gate (đo năng lượng thực, mở nhanh - đóng êm)
            val energy = yHpf * yHpf
            gateEnergy = rmsAlpha * gateEnergy + (1.0f - rmsAlpha) * energy

            val targetGain = if (gateEnergy >= gateThresholdSq) 1.0f else gateFloor
            val smooth = if (targetGain > gateGain) gainOpenSmooth else gainCloseSmooth
            gateGain += (targetGain - gateGain) * smooth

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
