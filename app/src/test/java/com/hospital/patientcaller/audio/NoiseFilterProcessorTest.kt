package com.hospital.patientcaller.audio

import com.hospital.patientcaller.data.NoiseReductionLevel
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class NoiseFilterProcessorTest {

    @Test
    fun `energy gate attenuates -45dB hiss with -33dB spikes on MEDIUM`() {
        val sampleRate = 24000
        val total = sampleRate / 2 // 500ms
        // -45dB RMS ~ 0.0056 (~184) with periodic -33dB (~720) spikes every 5ms (120 samples)
        val buf = ShortArray(total) { i ->
            if (i % 120 == 0) 720 else if (i % 2 == 0) 160 else -160
        }
        val beforeDb = PcmAudioProcessor.computeRmsDb(buf, total / 2, total / 2)

        val processor = NoiseFilterProcessor()
        processor.processInPlace(buf, 0, total, sampleRate, NoiseReductionLevel.MEDIUM)

        val afterDb = PcmAudioProcessor.computeRmsDb(buf, total / 2, total / 2)
        assertTrue(
            "Expected MEDIUM energy gate to attenuate spiky -45dB noise ($beforeDb -> $afterDb)",
            afterDb < beforeDb - 10f
        )
    }

    @Test
    fun `energy gate opens rapidly for short 10ms plosive consonant`() {
        val sampleRate = 24000
        val leadSilence = sampleRate / 5 // 200ms silence so gate settles to gateFloor
        val plosiveLen = sampleRate / 100 // 10ms plosive burst (T/P)
        val buf = ShortArray(leadSilence + plosiveLen) { i ->
            if (i < leadSilence) {
                if (i % 2 == 0) 40 else -40
            } else {
                // -18dB (~4100) at 1kHz
                (4100.0 * sin(2.0 * PI * 1000.0 * (i - leadSilence) / sampleRate)).toInt().toShort()
            }
        }
        val plosiveBeforeDb = PcmAudioProcessor.computeRmsDb(buf, leadSilence, plosiveLen)

        val processor = NoiseFilterProcessor()
        processor.processInPlace(buf, 0, buf.size, sampleRate, NoiseReductionLevel.MEDIUM)

        val plosiveAfterDb = PcmAudioProcessor.computeRmsDb(buf, leadSilence, plosiveLen)
        assertTrue(
            "Short 10ms plosive should not be clipped by gate ($plosiveBeforeDb -> $plosiveAfterDb)",
            plosiveAfterDb > plosiveBeforeDb - 3.0f
        )
    }
}
