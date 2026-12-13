package com.hospital.patientcaller.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class AudioStageAnalyzerTest {

    @Test
    fun `analyze computes accurate peak, rms, noise floor, and clipping`() {
        val sampleRate = PcmAudioProcessor.SAMPLE_RATE
        val totalSamples = sampleRate // 1 second
        val buffer = ShortArray(totalSamples)

        // 0..300ms: low noise (~ -46 dBFS), 300..1000ms: 1kHz tone at 0.5 amplitude (~ -6 dB peak, -9 dB rms)
        for (i in 0 until (sampleRate * 3) / 10) {
            buffer[i] = if (i % 2 == 0) 160 else -160
        }
        for (i in (sampleRate * 3) / 10 until totalSamples) {
            val angle = 2.0 * PI * 1000.0 * i / sampleRate
            buffer[i] = (sin(angle) * 16384.0).toInt().toShort()
        }

        val metrics = AudioStageAnalyzer.analyze(buffer, 0, totalSamples, sampleRate)
        assertEquals(1000L, metrics.durationMs)
        assertTrue("Peak should be near -6 dB, was ${metrics.peakDb}", metrics.peakDb in -7.0f..-5.5f)
        assertTrue("Noise floor should be near -46 dB, was ${metrics.noiseFloorDb}", metrics.noiseFloorDb in -48.0f..-44.0f)
        assertTrue("SNR should be positive", metrics.estimatedSnrDb > 30f)
        assertEquals(0, metrics.clippedSamples)
        assertEquals(64, metrics.waveformBars.size)
    }

    @Test
    fun `analyze detects clipped samples`() {
        val buffer = ShortArray(100) { if (it < 25) 32767 else 1000 }
        val metrics = AudioStageAnalyzer.analyze(buffer, 0, buffer.size)
        assertEquals(25, metrics.clippedSamples)
        assertEquals(25.0f, metrics.clippingPercent, 0.01f)
    }
}
