package com.hospital.patientcaller.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Serialize/Deserialize toàn bộ [AppSettings] sang JSON chuẩn bằng `org.json` (0 KB dependency)
 * để Export ra Clipboard hoặc Import lại cấu hình.
 */
object SettingsJsonSerializer {

    private const val SCHEMA_VERSION = 1

    fun toJson(settings: AppSettings, appVersion: String = ""): String {
        val root = JSONObject()
        root.put("schemaVersion", SCHEMA_VERSION)
        if (appVersion.isNotBlank()) {
            root.put("appVersion", appVersion)
        }

        val cfg = JSONObject().apply {
            put("prefixText", settings.prefixText)
            put("suffixText", settings.suffixText)
            put("roomPresets", JSONArray().apply {
                settings.roomPresets.forEach { room ->
                    put(JSONObject().apply {
                        put("label", room.label)
                        put("value", room.value)
                    })
                }
            })
            put("selectedRoomIndex", settings.selectedRoomIndex)
            put("ttsSpeechRate", settings.ttsSpeechRate.toDouble())
            put("ttsPitch", settings.ttsPitch.toDouble())
            put("recordedVoiceSpeed", settings.recordedVoiceSpeed.toDouble())
            put("repeatCount", settings.repeatCount)
            put("repeatIntervalMs", settings.repeatIntervalMs)
            put("splicePaddingMs", settings.splicePaddingMs)
            put("leadInSilenceMs", settings.leadInSilenceMs)
            put("tailCaptureMs", settings.tailCaptureMs)
            put("minHoldDurationMs", settings.minHoldDurationMs)
            put("minSpeechDurationMs", settings.minSpeechDurationMs)

            put("preferredBluetoothAddress", settings.preferredBluetoothAddress)
            put("enableHardwareNoiseSuppressor", settings.enableHardwareNoiseSuppressor)
            put("enableEchoCanceler", settings.enableEchoCanceler)
            put("enableSpeechToText", settings.enableSpeechToText)
            put("enableAiFullRead", settings.enableAiFullRead)
            put("preferGoogleTts", settings.preferGoogleTts)
            put("sttAutoApproveSeconds", settings.sttAutoApproveSeconds)
            put("noiseReductionLevel", settings.noiseReductionLevel.name)
            put("micGainFactor", settings.micGainFactor.toDouble())
            put("enableVoiceNormalization", settings.enableVoiceNormalization)
            put("targetRmsDb", settings.targetRmsDb.toDouble())
            put("nameEmphasisDb", settings.nameEmphasisDb.toDouble())
            put("limiterCeilingDb", settings.limiterCeilingDb.toDouble())
            put("limiterAttackMs", settings.limiterAttackMs.toDouble())
            put("limiterReleaseMs", settings.limiterReleaseMs.toDouble())
            put("silenceTrimThresholdDb", settings.silenceTrimThresholdDb.toDouble())

            put("maxHistoryCount", settings.maxHistoryCount)
            put("micTriggerMode", settings.micTriggerMode.name)
            put("swapRecordActionZones", settings.swapRecordActionZones)
            put("appTheme", settings.appTheme.name)
            put("keepScreenOn", settings.keepScreenOn)
            put("keepBackgroundService", settings.keepBackgroundService)
            put("dimAfterIdleSeconds", settings.dimAfterIdleSeconds)
            put("dimBrightnessLevel", settings.dimBrightnessLevel.toDouble())
            put("statusMessageDurationSeconds", settings.statusMessageDurationSeconds)
            put("enableVoiceDebugArchive", settings.enableVoiceDebugArchive)
            put("enableAmbientNoiseCapture", settings.enableAmbientNoiseCapture)
        }
        root.put("settings", cfg)
        return root.toString(2)
    }

    fun fromJson(rawJson: String): Result<AppSettings> = runCatching {
        val trimmed = rawJson.trim()
        require(trimmed.startsWith("{")) { "Nội dung Clipboard không phải JSON hợp lệ." }
        val root = JSONObject(trimmed)
        val obj = root.optJSONObject("settings") ?: root
        val d = AppSettings()
        val parsedRooms = obj.optJSONArray("roomPresets")?.let { arr ->
            val list = mutableListOf<RoomPreset>()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val label = item.optString("label", "").trim()
                val value = item.optString("value", "").trim()
                if (label.isNotEmpty() || value.isNotEmpty()) {
                    list += RoomPreset(label = label.ifEmpty { value }, value = value.ifEmpty { label })
                }
            }
            list.ifEmpty { null }
        } ?: d.roomPresets

        AppSettings(
            prefixText = obj.optString("prefixText", d.prefixText),
            suffixText = obj.optString("suffixText", d.suffixText),
            roomPresets = parsedRooms,
            selectedRoomIndex = obj.optInt("selectedRoomIndex", d.selectedRoomIndex)
                .coerceIn(0, (parsedRooms.size - 1).coerceAtLeast(0)),
            ttsSpeechRate = obj.optDouble("ttsSpeechRate", d.ttsSpeechRate.toDouble()).toFloat().coerceIn(0.5f, 2.0f),
            ttsPitch = obj.optDouble("ttsPitch", d.ttsPitch.toDouble()).toFloat().coerceIn(0.5f, 1.5f),
            recordedVoiceSpeed = obj.optDouble("recordedVoiceSpeed", d.recordedVoiceSpeed.toDouble()).toFloat().coerceIn(0.75f, 1.5f),
            repeatCount = obj.optInt("repeatCount", d.repeatCount).coerceIn(1, 5),
            repeatIntervalMs = obj.optLong("repeatIntervalMs", d.repeatIntervalMs).coerceIn(500L, 5000L),
            splicePaddingMs = obj.optLong("splicePaddingMs", d.splicePaddingMs).coerceIn(0L, 500L),
            leadInSilenceMs = obj.optLong("leadInSilenceMs", d.leadInSilenceMs).coerceIn(0L, 1000L),
            tailCaptureMs = obj.optLong("tailCaptureMs", d.tailCaptureMs).coerceIn(0L, 800L),
            minHoldDurationMs = obj.optLong("minHoldDurationMs", d.minHoldDurationMs).coerceIn(0L, 2000L),
            minSpeechDurationMs = obj.optLong("minSpeechDurationMs", d.minSpeechDurationMs).coerceIn(40L, 1000L),

            preferredBluetoothAddress = obj.optString("preferredBluetoothAddress", d.preferredBluetoothAddress),
            enableHardwareNoiseSuppressor = obj.optBoolean("enableHardwareNoiseSuppressor", d.enableHardwareNoiseSuppressor),
            enableEchoCanceler = obj.optBoolean("enableEchoCanceler", d.enableEchoCanceler),
            enableSpeechToText = obj.optBoolean("enableSpeechToText", d.enableSpeechToText),
            enableAiFullRead = obj.optBoolean("enableAiFullRead", d.enableAiFullRead),
            preferGoogleTts = obj.optBoolean("preferGoogleTts", d.preferGoogleTts),
            sttAutoApproveSeconds = obj.optInt("sttAutoApproveSeconds", d.sttAutoApproveSeconds).coerceIn(0, 20),
            noiseReductionLevel = obj.optString("noiseReductionLevel", d.noiseReductionLevel.name)
                .let { name -> runCatching { NoiseReductionLevel.valueOf(name) }.getOrNull() }
                ?: d.noiseReductionLevel,
            micGainFactor = obj.optDouble("micGainFactor", d.micGainFactor.toDouble()).toFloat().coerceIn(1.0f, 6.0f),
            enableVoiceNormalization = obj.optBoolean("enableVoiceNormalization", d.enableVoiceNormalization),
            targetRmsDb = obj.optDouble("targetRmsDb", d.targetRmsDb.toDouble()).toFloat().coerceIn(-25f, -6f),
            nameEmphasisDb = obj.optDouble("nameEmphasisDb", d.nameEmphasisDb.toDouble()).toFloat().coerceIn(0f, 10f),
            limiterCeilingDb = obj.optDouble("limiterCeilingDb", d.limiterCeilingDb.toDouble()).toFloat().coerceIn(-15f, 0f),
            limiterAttackMs = obj.optDouble("limiterAttackMs", d.limiterAttackMs.toDouble()).toFloat().coerceIn(1f, 50f),
            limiterReleaseMs = obj.optDouble("limiterReleaseMs", d.limiterReleaseMs.toDouble()).toFloat().coerceIn(10f, 500f),
            silenceTrimThresholdDb = obj.optDouble("silenceTrimThresholdDb", d.silenceTrimThresholdDb.toDouble()).toFloat().coerceIn(-60f, -20f),

            maxHistoryCount = obj.optInt("maxHistoryCount", d.maxHistoryCount).coerceIn(3, 50),
            micTriggerMode = obj.optString("micTriggerMode", d.micTriggerMode.name)
                .let { name -> runCatching { MicTriggerMode.valueOf(name) }.getOrNull() }
                ?: d.micTriggerMode,
            swapRecordActionZones = obj.optBoolean("swapRecordActionZones", d.swapRecordActionZones),
            appTheme = obj.optString("appTheme", d.appTheme.name)
                .let { name -> runCatching { AppThemeId.valueOf(name) }.getOrNull() }
                ?: d.appTheme,
            keepScreenOn = obj.optBoolean("keepScreenOn", d.keepScreenOn),
            keepBackgroundService = obj.optBoolean("keepBackgroundService", d.keepBackgroundService),
            dimAfterIdleSeconds = obj.optInt("dimAfterIdleSeconds", d.dimAfterIdleSeconds).coerceIn(0, 300),
            dimBrightnessLevel = obj.optDouble("dimBrightnessLevel", d.dimBrightnessLevel.toDouble()).toFloat().coerceIn(0.01f, 0.5f),
            statusMessageDurationSeconds = obj.optInt("statusMessageDurationSeconds", d.statusMessageDurationSeconds).coerceIn(1, 15),
            enableVoiceDebugArchive = obj.optBoolean("enableVoiceDebugArchive", d.enableVoiceDebugArchive),
            enableAmbientNoiseCapture = obj.optBoolean("enableAmbientNoiseCapture", d.enableAmbientNoiseCapture)
        )
    }
}
