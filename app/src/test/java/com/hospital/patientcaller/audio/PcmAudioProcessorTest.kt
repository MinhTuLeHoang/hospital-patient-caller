package com.hospital.patientcaller.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

class PcmAudioProcessorTest {

    @Test
    fun `normalizeRmsInPlace respects peak headroom without clipping`() {
        val buf = ShortArray(2400) { i ->
            if (i == 100) 20000 else 200 // Spike + quiet floor
        }
        PcmAudioProcessor.normalizeRmsInPlace(buf, 0, buf.size, targetRmsDb = -6f)
        val peak = PcmAudioProcessor.computePeak(buf, 0, buf.size)
        assertTrue("Peak ($peak) must stay below 0.96 to avoid clipping", peak <= 0.96f)
    }

    @Test
    fun `normalizeRmsInPlace boosts quiet speech body even with high consonant spikes`() {
        val buf = ShortArray(2400) { i ->
            if (i % 500 == 0) 24000 else 1200 // High crest factor like mic speech
        }
        val beforeDb = PcmAudioProcessor.computeRmsDb(buf, 0, buf.size)
        PcmAudioProcessor.normalizeRmsInPlace(buf, 0, buf.size, targetRmsDb = -12.5f)
        val afterDb = PcmAudioProcessor.computeRmsDb(buf, 0, buf.size)
        val peak = PcmAudioProcessor.computePeak(buf, 0, buf.size)

        assertTrue("RMS should rise significantly ($beforeDb -> $afterDb)", afterDb - beforeDb > 6f)
        assertTrue("Peak ($peak) must stay <= 0.95 without clipping", peak <= 0.955f)
    }

    @Test
    fun `findTrimBounds trims leading and trailing silence`() {
        val sampleRate = 24000
        val buf = ShortArray(sampleRate) // 1 second
        // Speech between 0.3s and 0.6s
        for (i in (sampleRate * 0.3).toInt() until (sampleRate * 0.6).toInt()) {
            buf[i] = 8000
        }
        val bounds = IntArray(2)
        PcmAudioProcessor.findTrimBounds(buf, buf.size, sampleRate, -40f, bounds)
        assertTrue("Start bound ${bounds[0]} should trim leading silence", bounds[0] > 0)
        assertTrue("End bound ${bounds[1]} should trim trailing silence", bounds[1] < buf.size)
        assertTrue("End > Start", bounds[1] > bounds[0])
    }

    @Test
    fun `findTrimBounds returns zero bounds on silence`() {
        val buf = ShortArray(2400) { 0 }
        val bounds = IntArray(2)
        PcmAudioProcessor.findTrimBounds(buf, buf.size, 24000, -40f, bounds)
        assertEquals(0, bounds[0])
        assertEquals(0, bounds[1])
    }

    @Test
    fun `resampleLinear converts 16kHz to 24kHz accurately`() {
        val src = ShortArray(1600) { i -> ((i % 100) * 100).toShort() }
        val dst = ShortArray(4800)
        val outCount = PcmAudioProcessor.resampleLinear(
            src = src,
            srcOffset = 0,
            srcLength = src.size,
            srcRate = 16000,
            dst = dst,
            dstOffset = 0,
            dstMaxLength = dst.size,
            dstRate = 24000
        )
        assertTrue("Expected ~2400 samples, got $outCount", abs(outCount - 2400) <= 2)
    }

    @Test
    fun `writeWavFile and readWavIntoBuffer roundtrip`() {
        val tempFile = File.createTempFile("test_pcm", ".wav")
        try {
            val src = ShortArray(1000) { i -> (i * 10 - 5000).toShort() }
            PcmAudioProcessor.writeWavFile(tempFile, src, 0, src.size, 24000)

            val out = ShortArray(2000)
            val readCount = PcmAudioProcessor.readWavIntoBuffer(tempFile, out, 24000)
            assertEquals(src.size, readCount)
            for (i in src.indices) {
                assertEquals(src[i], out[i])
            }
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun `timeStretchOla scales duration without exceeding bounds`() {
        val src = ShortArray(24000) { i -> ((i % 200) * 50).toShort() } // 1s @ 24kHz
        val dst = ShortArray(48000)
        val fastLen = PcmAudioProcessor.timeStretchOla(src, 0, src.size, 1.25f, 24000, dst)
        assertTrue("1.25x speed should shorten audio ($fastLen < ${src.size})", fastLen < src.size)

        val slowLen = PcmAudioProcessor.timeStretchOla(src, 0, src.size, 0.8f, 24000, dst)
        assertTrue("0.8x speed should lengthen audio ($slowLen > ${src.size})", slowLen > src.size)
    }
}
