package com.hospital.patientcaller.data

enum class NoiseReductionLevel(val label: String) {
    OFF("Tắt"),
    LOW("Nhẹ"),
    MEDIUM("Vừa"),
    HIGH("Mạnh")
}

enum class MicTriggerMode(val label: String) {
    HOLD_TO_TALK("Nhấn giữ để nói"),
    TAP_TO_TOGGLE("Chạm bật / tắt")
}

enum class AppThemeId(val title: String, val subtitle: String) {
    LAVENDER_MIST("Lavender Mist", "Tím phấn dịu mắt & Periwinkle"),
    BLUSH_PETAL("Blush Petal", "Hồng phấn ngọt ngào & thanh thoát"),
    WARM_MOCHA("Warm Mocha", "Nâu latte ấm áp & sang trọng"),
    EDITORIAL_SLATE("Editorial Slate", "Thanh lịch, tối giản & hiện đại")
}

data class RoomPreset(
    val label: String,
    val value: String
)

val DefaultRoomPresets = listOf(
    RoomPreset(label = "1", value = "phòng siêu âm số 1"),
    RoomPreset(label = "2", value = "phòng siêu âm số 2"),
    RoomPreset(label = "VIP", value = "phòng siêu âm VIP")
)

/**
 * Toàn bộ tham số cấu hình của ứng dụng (Zero Hardcode).
 * Mọi ngưỡng DSP, thời gian chờ, câu mẫu và hành vi UI đều đọc từ đây.
 */
data class AppSettings(
    // 1. Câu gọi & Lặp lại
    val prefixText: String = "Xin mời bệnh nhân",
    val suffixText: String = "đến",
    val roomPresets: List<RoomPreset> = DefaultRoomPresets,
    val selectedRoomIndex: Int = 0,
    val ttsSpeechRate: Float = 0.95f,
    val ttsPitch: Float = 1.1f,
    val recordedVoiceSpeed: Float = 1.0f,
    val repeatCount: Int = 2,
    val repeatIntervalMs: Long = 1500L,
    val splicePaddingMs: Long = 80L,
    val leadInSilenceMs: Long = 400L,
    val tailCaptureMs: Long = 280L,
    val minHoldDurationMs: Long = 250L,
    val minSpeechDurationMs: Long = 100L,

    // 2. Âm thanh, Khử nhiễu & Limiter (DSP)
    val preferredBluetoothAddress: String = "",
    val enableHardwareNoiseSuppressor: Boolean = true,
    val enableEchoCanceler: Boolean = true,
    val enableSpeechToText: Boolean = true,
    val enableAiFullRead: Boolean = true,
    val preferGoogleTts: Boolean = true,
    val sttAutoApproveSeconds: Int = 5,
    val noiseReductionLevel: NoiseReductionLevel = NoiseReductionLevel.MEDIUM,
    val micGainFactor: Float = 2.5f,
    val enableVoiceNormalization: Boolean = true,
    val targetRmsDb: Float = -15f,
    val nameEmphasisDb: Float = 4.5f,
    val limiterCeilingDb: Float = -5f,
    val limiterAttackMs: Float = 5f,
    val limiterReleaseMs: Float = 60f,
    val silenceTrimThresholdDb: Float = -42f,

    // 3. Giao diện & Giữ nền
    val maxHistoryCount: Int = 10,
    val micTriggerMode: MicTriggerMode = MicTriggerMode.HOLD_TO_TALK,
    val swapRecordActionZones: Boolean = false,
    val appTheme: AppThemeId = AppThemeId.BLUSH_PETAL,
    val keepScreenOn: Boolean = true,
    val keepBackgroundService: Boolean = true,
    val dimAfterIdleSeconds: Int = 30,
    val dimBrightnessLevel: Float = 0.01f,
    val statusMessageDurationSeconds: Int = 5,

    // 4. Lưu dữ liệu Debug
    val enableVoiceDebugArchive: Boolean = true,
    val enableAmbientNoiseCapture: Boolean = true
) {
    fun activeRoomOrNull(): RoomPreset? {
        if (roomPresets.isEmpty()) return null
        return roomPresets[selectedRoomIndex.coerceIn(0, roomPresets.lastIndex)]
    }

    fun effectiveSuffixText(): String {
        val base = suffixText.trim()
        val roomVal = activeRoomOrNull()?.value?.trim().orEmpty()
        return listOf(base, roomVal).filter { it.isNotEmpty() }.joinToString(" ")
    }
}
