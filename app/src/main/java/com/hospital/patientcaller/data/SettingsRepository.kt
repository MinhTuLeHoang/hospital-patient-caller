package com.hospital.patientcaller.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import org.json.JSONArray
import org.json.JSONObject

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "caller_settings")

class SettingsRepository(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private object Keys {
        val PREFIX_TEXT = stringPreferencesKey("prefix_text")
        val SUFFIX_TEXT = stringPreferencesKey("suffix_text")
        val ROOM_PRESETS_JSON = stringPreferencesKey("room_presets_json")
        val SELECTED_ROOM_INDEX = intPreferencesKey("selected_room_index")
        val TTS_SPEECH_RATE = floatPreferencesKey("tts_speech_rate")
        val TTS_PITCH = floatPreferencesKey("tts_pitch")
        val RECORDED_VOICE_SPEED = floatPreferencesKey("recorded_voice_speed")
        val REPEAT_COUNT = intPreferencesKey("repeat_count")
        val REPEAT_INTERVAL_MS = longPreferencesKey("repeat_interval_ms")
        val SPLICE_PADDING_MS = longPreferencesKey("splice_padding_ms")
        val LEAD_IN_SILENCE_MS = longPreferencesKey("lead_in_silence_ms")
        val TAIL_CAPTURE_MS = longPreferencesKey("tail_capture_ms")
        val MIN_HOLD_DURATION_MS = longPreferencesKey("min_hold_duration_ms")
        val MIN_SPEECH_DURATION_MS = longPreferencesKey("min_speech_duration_ms")

        val PREFERRED_BT_ADDRESS = stringPreferencesKey("preferred_bt_address")
        val ENABLE_HW_NS = booleanPreferencesKey("enable_hw_ns")
        val ENABLE_AEC = booleanPreferencesKey("enable_aec")
        val ENABLE_STT = booleanPreferencesKey("enable_stt")
        val ENABLE_AI_FULL_READ = booleanPreferencesKey("enable_ai_full_read")
        val PREFER_GOOGLE_TTS = booleanPreferencesKey("prefer_google_tts")
        val STT_AUTO_APPROVE_SECONDS = intPreferencesKey("stt_auto_approve_seconds")
        val NOISE_REDUCTION_LEVEL = stringPreferencesKey("noise_reduction_level")
        val MIC_GAIN_FACTOR = floatPreferencesKey("mic_gain_factor")
        val ENABLE_VOICE_NORMALIZATION = booleanPreferencesKey("enable_voice_normalization")
        val TARGET_RMS_DB = floatPreferencesKey("target_rms_db")
        val NAME_EMPHASIS_DB = floatPreferencesKey("name_emphasis_db")
        val LIMITER_CEILING_DB = floatPreferencesKey("limiter_ceiling_db")
        val LIMITER_ATTACK_MS = floatPreferencesKey("limiter_attack_ms")
        val LIMITER_RELEASE_MS = floatPreferencesKey("limiter_release_ms")
        val SILENCE_TRIM_THRESHOLD_DB = floatPreferencesKey("silence_trim_threshold_db")

        val MAX_HISTORY_COUNT = intPreferencesKey("max_history_count")
        val MIC_TRIGGER_MODE = stringPreferencesKey("mic_trigger_mode")
        val SWAP_RECORD_ACTION_ZONES = booleanPreferencesKey("swap_record_action_zones")
        val APP_THEME = stringPreferencesKey("app_theme")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val KEEP_BACKGROUND_SERVICE = booleanPreferencesKey("keep_background_service")
        val DIM_AFTER_IDLE_SECONDS = intPreferencesKey("dim_after_idle_seconds")
        val DIM_BRIGHTNESS_LEVEL = floatPreferencesKey("dim_brightness_level")
        val STATUS_MESSAGE_DURATION_SEC = intPreferencesKey("status_message_duration_sec")
        val ENABLE_VOICE_DEBUG_ARCHIVE = booleanPreferencesKey("enable_voice_debug_archive")
        val ENABLE_AMBIENT_NOISE_CAPTURE = booleanPreferencesKey("enable_ambient_noise_capture")
    }

    private val defaults = AppSettings()
    private val _isLoaded = MutableStateFlow(false)
    val isLoaded: StateFlow<Boolean> = _isLoaded.asStateFlow()

    val settingsFlow: StateFlow<AppSettings> = context.settingsDataStore.data
        .map { prefs ->
            val rawRoomsJson = prefs[Keys.ROOM_PRESETS_JSON]
            val rooms = decodeRooms(rawRoomsJson) ?: defaults.roomPresets
            val savedSuffix = prefs[Keys.SUFFIX_TEXT]
            val resolvedSuffix = when {
                savedSuffix == null -> defaults.suffixText
                rawRoomsJson == null && savedSuffix == "tới phòng siêu âm" -> defaults.suffixText
                else -> savedSuffix
            }
            AppSettings(
                prefixText = prefs[Keys.PREFIX_TEXT] ?: defaults.prefixText,
                suffixText = resolvedSuffix,
                roomPresets = rooms,
                selectedRoomIndex = (prefs[Keys.SELECTED_ROOM_INDEX] ?: defaults.selectedRoomIndex)
                    .coerceIn(0, (rooms.size - 1).coerceAtLeast(0)),
                ttsSpeechRate = prefs[Keys.TTS_SPEECH_RATE] ?: defaults.ttsSpeechRate,
                ttsPitch = prefs[Keys.TTS_PITCH] ?: defaults.ttsPitch,
                recordedVoiceSpeed = prefs[Keys.RECORDED_VOICE_SPEED] ?: defaults.recordedVoiceSpeed,
                repeatCount = prefs[Keys.REPEAT_COUNT] ?: defaults.repeatCount,
                repeatIntervalMs = prefs[Keys.REPEAT_INTERVAL_MS] ?: defaults.repeatIntervalMs,
                splicePaddingMs = prefs[Keys.SPLICE_PADDING_MS] ?: defaults.splicePaddingMs,
                leadInSilenceMs = prefs[Keys.LEAD_IN_SILENCE_MS] ?: defaults.leadInSilenceMs,
                tailCaptureMs = prefs[Keys.TAIL_CAPTURE_MS] ?: defaults.tailCaptureMs,
                minHoldDurationMs = prefs[Keys.MIN_HOLD_DURATION_MS] ?: defaults.minHoldDurationMs,
                minSpeechDurationMs = prefs[Keys.MIN_SPEECH_DURATION_MS] ?: defaults.minSpeechDurationMs,

                preferredBluetoothAddress = prefs[Keys.PREFERRED_BT_ADDRESS] ?: defaults.preferredBluetoothAddress,
                enableHardwareNoiseSuppressor = prefs[Keys.ENABLE_HW_NS] ?: defaults.enableHardwareNoiseSuppressor,
                enableEchoCanceler = prefs[Keys.ENABLE_AEC] ?: defaults.enableEchoCanceler,
                enableSpeechToText = prefs[Keys.ENABLE_STT] ?: defaults.enableSpeechToText,
                enableAiFullRead = prefs[Keys.ENABLE_AI_FULL_READ] ?: defaults.enableAiFullRead,
                preferGoogleTts = prefs[Keys.PREFER_GOOGLE_TTS] ?: defaults.preferGoogleTts,
                sttAutoApproveSeconds = prefs[Keys.STT_AUTO_APPROVE_SECONDS] ?: defaults.sttAutoApproveSeconds,
                noiseReductionLevel = prefs[Keys.NOISE_REDUCTION_LEVEL]
                    ?.let { runCatching { NoiseReductionLevel.valueOf(it) }.getOrNull() }
                    ?: defaults.noiseReductionLevel,
                micGainFactor = prefs[Keys.MIC_GAIN_FACTOR] ?: defaults.micGainFactor,
                enableVoiceNormalization = prefs[Keys.ENABLE_VOICE_NORMALIZATION] ?: defaults.enableVoiceNormalization,
                targetRmsDb = prefs[Keys.TARGET_RMS_DB] ?: defaults.targetRmsDb,
                nameEmphasisDb = prefs[Keys.NAME_EMPHASIS_DB] ?: defaults.nameEmphasisDb,
                limiterCeilingDb = prefs[Keys.LIMITER_CEILING_DB] ?: defaults.limiterCeilingDb,
                limiterAttackMs = prefs[Keys.LIMITER_ATTACK_MS] ?: defaults.limiterAttackMs,
                limiterReleaseMs = prefs[Keys.LIMITER_RELEASE_MS] ?: defaults.limiterReleaseMs,
                silenceTrimThresholdDb = prefs[Keys.SILENCE_TRIM_THRESHOLD_DB] ?: defaults.silenceTrimThresholdDb,

                maxHistoryCount = prefs[Keys.MAX_HISTORY_COUNT] ?: defaults.maxHistoryCount,
                micTriggerMode = prefs[Keys.MIC_TRIGGER_MODE]
                    ?.let { runCatching { MicTriggerMode.valueOf(it) }.getOrNull() }
                    ?: defaults.micTriggerMode,
                swapRecordActionZones = prefs[Keys.SWAP_RECORD_ACTION_ZONES] ?: defaults.swapRecordActionZones,
                appTheme = prefs[Keys.APP_THEME]
                    ?.let { runCatching { AppThemeId.valueOf(it) }.getOrNull() }
                    ?: defaults.appTheme,
                keepScreenOn = prefs[Keys.KEEP_SCREEN_ON] ?: defaults.keepScreenOn,
                keepBackgroundService = prefs[Keys.KEEP_BACKGROUND_SERVICE] ?: defaults.keepBackgroundService,
                dimAfterIdleSeconds = prefs[Keys.DIM_AFTER_IDLE_SECONDS] ?: defaults.dimAfterIdleSeconds,
                dimBrightnessLevel = prefs[Keys.DIM_BRIGHTNESS_LEVEL] ?: defaults.dimBrightnessLevel,
                statusMessageDurationSeconds = prefs[Keys.STATUS_MESSAGE_DURATION_SEC] ?: defaults.statusMessageDurationSeconds,
                enableVoiceDebugArchive = prefs[Keys.ENABLE_VOICE_DEBUG_ARCHIVE] ?: defaults.enableVoiceDebugArchive,
                enableAmbientNoiseCapture = prefs[Keys.ENABLE_AMBIENT_NOISE_CAPTURE] ?: defaults.enableAmbientNoiseCapture
            )
        }
        .onEach { _isLoaded.value = true }
        .stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = defaults
        )

    /**
     * Đợi DataStore đọc xong từ đĩa trước khi khởi tạo TTS/Audio ở lần mở app đầu tiên.
     */
    suspend fun awaitLoaded(): AppSettings {
        if (!_isLoaded.value) {
            isLoaded.first { it }
        }
        return settingsFlow.value
    }

    suspend fun saveSettings(settings: AppSettings) {
        context.settingsDataStore.edit { prefs ->
            val sanitizedRooms = settings.roomPresets
                .map { RoomPreset(it.label.trim(), it.value.trim()) }
                .filter { it.label.isNotEmpty() || it.value.isNotEmpty() }
                .ifEmpty { DefaultRoomPresets }
            prefs[Keys.PREFIX_TEXT] = settings.prefixText
            prefs[Keys.SUFFIX_TEXT] = settings.suffixText
            prefs[Keys.ROOM_PRESETS_JSON] = encodeRooms(sanitizedRooms)
            prefs[Keys.SELECTED_ROOM_INDEX] = settings.selectedRoomIndex.coerceIn(0, sanitizedRooms.lastIndex)
            prefs[Keys.TTS_SPEECH_RATE] = settings.ttsSpeechRate.coerceIn(0.5f, 2.0f)
            prefs[Keys.TTS_PITCH] = settings.ttsPitch.coerceIn(0.5f, 1.5f)
            prefs[Keys.RECORDED_VOICE_SPEED] = settings.recordedVoiceSpeed.coerceIn(0.75f, 1.5f)
            prefs[Keys.REPEAT_COUNT] = settings.repeatCount.coerceIn(1, 5)
            prefs[Keys.REPEAT_INTERVAL_MS] = settings.repeatIntervalMs.coerceIn(500L, 5000L)
            prefs[Keys.SPLICE_PADDING_MS] = settings.splicePaddingMs.coerceIn(0L, 500L)
            prefs[Keys.LEAD_IN_SILENCE_MS] = settings.leadInSilenceMs.coerceIn(0L, 1000L)
            prefs[Keys.TAIL_CAPTURE_MS] = settings.tailCaptureMs.coerceIn(0L, 800L)
            prefs[Keys.MIN_HOLD_DURATION_MS] = settings.minHoldDurationMs.coerceIn(0L, 2000L)
            prefs[Keys.MIN_SPEECH_DURATION_MS] = settings.minSpeechDurationMs.coerceIn(40L, 1000L)

            prefs[Keys.PREFERRED_BT_ADDRESS] = settings.preferredBluetoothAddress
            prefs[Keys.ENABLE_HW_NS] = settings.enableHardwareNoiseSuppressor
            prefs[Keys.ENABLE_AEC] = settings.enableEchoCanceler
            prefs[Keys.ENABLE_STT] = settings.enableSpeechToText
            prefs[Keys.ENABLE_AI_FULL_READ] = settings.enableAiFullRead
            prefs[Keys.PREFER_GOOGLE_TTS] = settings.preferGoogleTts
            prefs[Keys.STT_AUTO_APPROVE_SECONDS] = settings.sttAutoApproveSeconds.coerceIn(0, 20)
            prefs[Keys.NOISE_REDUCTION_LEVEL] = settings.noiseReductionLevel.name
            prefs[Keys.MIC_GAIN_FACTOR] = settings.micGainFactor.coerceIn(1.0f, 6.0f)
            prefs[Keys.ENABLE_VOICE_NORMALIZATION] = settings.enableVoiceNormalization
            prefs[Keys.TARGET_RMS_DB] = settings.targetRmsDb.coerceIn(-25f, -6f)
            prefs[Keys.NAME_EMPHASIS_DB] = settings.nameEmphasisDb.coerceIn(0f, 10f)
            prefs[Keys.LIMITER_CEILING_DB] = settings.limiterCeilingDb.coerceIn(-15f, 0f)
            prefs[Keys.LIMITER_ATTACK_MS] = settings.limiterAttackMs.coerceIn(1f, 50f)
            prefs[Keys.LIMITER_RELEASE_MS] = settings.limiterReleaseMs.coerceIn(10f, 500f)
            prefs[Keys.SILENCE_TRIM_THRESHOLD_DB] = settings.silenceTrimThresholdDb.coerceIn(-60f, -20f)

            prefs[Keys.MAX_HISTORY_COUNT] = settings.maxHistoryCount.coerceIn(3, 50)
            prefs[Keys.MIC_TRIGGER_MODE] = settings.micTriggerMode.name
            prefs[Keys.SWAP_RECORD_ACTION_ZONES] = settings.swapRecordActionZones
            prefs[Keys.APP_THEME] = settings.appTheme.name
            prefs[Keys.KEEP_SCREEN_ON] = settings.keepScreenOn
            prefs[Keys.KEEP_BACKGROUND_SERVICE] = settings.keepBackgroundService
            prefs[Keys.DIM_AFTER_IDLE_SECONDS] = settings.dimAfterIdleSeconds.coerceIn(0, 300)
            prefs[Keys.DIM_BRIGHTNESS_LEVEL] = settings.dimBrightnessLevel.coerceIn(0.01f, 0.5f)
            prefs[Keys.STATUS_MESSAGE_DURATION_SEC] = settings.statusMessageDurationSeconds.coerceIn(1, 15)
            prefs[Keys.ENABLE_VOICE_DEBUG_ARCHIVE] = settings.enableVoiceDebugArchive
            prefs[Keys.ENABLE_AMBIENT_NOISE_CAPTURE] = settings.enableAmbientNoiseCapture
        }
    }

    suspend fun resetToDefaults() {
        saveSettings(AppSettings())
    }

    private fun encodeRooms(rooms: List<RoomPreset>): String {
        val arr = JSONArray()
        rooms.forEach { r ->
            arr.put(JSONObject().apply {
                put("label", r.label)
                put("value", r.value)
            })
        }
        return arr.toString()
    }

    private fun decodeRooms(raw: String?): List<RoomPreset>? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val arr = JSONArray(raw)
            val list = mutableListOf<RoomPreset>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val label = obj.optString("label", "").trim()
                val value = obj.optString("value", "").trim()
                if (label.isNotEmpty() || value.isNotEmpty()) {
                    list += RoomPreset(label = label.ifEmpty { value }, value = value.ifEmpty { label })
                }
            }
            list.ifEmpty { null }
        }.getOrNull()
    }
}
