package com.hospital.patientcaller.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsJsonSerializerTest {

    @Test
    fun `toJson and fromJson round-trip preserves all settings`() {
        val original = AppSettings(
            prefixText = "Mời",
            suffixText = "vào phòng 2",
            ttsSpeechRate = 1.25f,
            ttsPitch = 0.9f,
            recordedVoiceSpeed = 1.15f,
            repeatCount = 3,
            repeatIntervalMs = 2000L,
            splicePaddingMs = 180L,
            leadInSilenceMs = 500L,
            tailCaptureMs = 320L,
            preferredBluetoothAddress = "AA:BB:CC:DD:EE:FF",
            enableHardwareNoiseSuppressor = false,
            enableEchoCanceler = false,
            enableSpeechToText = false,
            enableAiFullRead = false,
            sttAutoApproveSeconds = 5,
            noiseReductionLevel = NoiseReductionLevel.HIGH,
            micGainFactor = 3.5f,
            enableVoiceNormalization = false,
            targetRmsDb = -11f,
            limiterCeilingDb = -2f,
            limiterAttackMs = 10f,
            limiterReleaseMs = 120f,
            silenceTrimThresholdDb = -38f,
            maxHistoryCount = 20,
            micTriggerMode = MicTriggerMode.TAP_TO_TOGGLE,
            appTheme = AppThemeId.WARM_MOCHA,
            keepScreenOn = false,
            keepBackgroundService = false,
            dimAfterIdleSeconds = 60,
            dimBrightnessLevel = 0.2f,
            statusMessageDurationSeconds = 8
        )

        val json = SettingsJsonSerializer.toJson(original, "1.3.3")
        val restored = SettingsJsonSerializer.fromJson(json).getOrThrow()

        assertEquals(original, restored)
    }

    @Test
    fun `fromJson clamps out-of-range values and falls back on missing fields`() {
        val raw = """
            {
              "schemaVersion": 1,
              "settings": {
                "micGainFactor": 99.0,
                "repeatCount": 100,
                "noiseReductionLevel": "UNKNOWN_ENUM"
              }
            }
        """.trimIndent()

        val restored = SettingsJsonSerializer.fromJson(raw).getOrThrow()
        assertEquals(6.0f, restored.micGainFactor)
        assertEquals(5, restored.repeatCount)
        assertEquals(AppSettings().noiseReductionLevel, restored.noiseReductionLevel)
        assertEquals(AppSettings().prefixText, restored.prefixText)
    }

    @Test
    fun `fromJson returns failure on non-json text`() {
        val res = SettingsJsonSerializer.fromJson("not valid json")
        assertTrue(res.isFailure)
    }
}
