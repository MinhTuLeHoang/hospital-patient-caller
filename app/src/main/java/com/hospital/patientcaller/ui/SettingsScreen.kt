package com.hospital.patientcaller.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.core.content.FileProvider
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hospital.patientcaller.audio.BluetoothAudioDevice
import com.hospital.patientcaller.data.AppReleaseInfo
import com.hospital.patientcaller.data.AppSettings
import com.hospital.patientcaller.data.AppUpdateChecker
import com.hospital.patientcaller.data.ArchiveDay
import com.hospital.patientcaller.data.DayArchiveSummary
import com.hospital.patientcaller.data.MicTriggerMode
import com.hospital.patientcaller.data.NoiseReductionLevel
import com.hospital.patientcaller.data.RoomPreset
import com.hospital.patientcaller.data.SettingsJsonSerializer
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    initialSettings: AppSettings,
    appVersionName: String,
    bluetoothDevices: List<BluetoothAudioDevice>,
    logCount: Int,
    onRefreshBluetooth: () -> Unit,
    onOpenLogs: () -> Unit,
    onOpenAudioTest: (AppSettings) -> Unit,
    onLoadVoiceArchiveSummaries: suspend () -> List<DayArchiveSummary> = { emptyList() },
    onExportVoiceHistoryDay: suspend (ArchiveDay) -> java.io.File? = { null },
    onSave: (AppSettings) -> Unit,
    onResetDefaults: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val palette = LocalAppPalette.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val uriHandler = LocalUriHandler.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var draft by remember(initialSettings) { mutableStateOf(initialSettings) }
    var showResetConfirm by remember { mutableStateOf(false) }

    var isCheckingUpdate by remember { mutableStateOf(false) }
    var availableRelease by remember { mutableStateOf<AppReleaseInfo?>(null) }
    var isDownloadingUpdate by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableStateOf(0) }
    var downloadedApkFile by remember { mutableStateOf<java.io.File?>(null) }
    var showVoiceExportDialog by remember { mutableStateOf(false) }
    var isLoadingSummaries by remember { mutableStateOf(false) }
    var isExportingVoices by remember { mutableStateOf(false) }
    var daySummaries by remember { mutableStateOf<List<DayArchiveSummary>>(emptyList()) }

    ThemedPatternBackground {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = palette.surface.copy(alpha = 0.92f),
                        titleContentColor = palette.inkPrimary
                    ),
                title = { Text("Cấu hình hệ thống", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Quay lại"
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onOpenLogs) {
                        Icon(
                            imageVector = Icons.Default.BugReport,
                            contentDescription = "Nhật ký chẩn đoán"
                        )
                    }
                    IconButton(onClick = { showResetConfirm = true }) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Khôi phục mặc định"
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 0. Phòng Lab Test Âm Thanh (chỉ truy cập từ Settings)
            OutlinedButton(
                onClick = { onOpenAudioTest(draft) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, palette.primary)
            ) {
                Icon(
                    imageVector = Icons.Default.GraphicEq,
                    contentDescription = null,
                    tint = palette.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Mở Phòng thử & Tinh chỉnh âm thanh",
                    fontWeight = FontWeight.Bold,
                    color = palette.primary
                )
            }

            // 1. Câu gọi & Lặp lại
            SettingsCard(title = "1. Câu gọi & Lặp lại") {
                SettingLabelWithHelp(
                    text = "Câu mở đầu (Prefix)",
                    help = SettingHelpCatalog.prefixText
                )
                OutlinedTextField(
                    value = draft.prefixText,
                    onValueChange = { draft = draft.copy(prefixText = it) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                SettingLabelWithHelp(
                    text = "Từ nối sau tên (Suffix)",
                    help = SettingHelpCatalog.suffixText
                )
                OutlinedTextField(
                    value = draft.suffixText,
                    onValueChange = { draft = draft.copy(suffixText = it) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                SettingLabelWithHelp(
                    text = "Danh sách phòng siêu âm (Label & Tên đọc)",
                    help = SettingHelpCatalog.roomPresets
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    draft.roomPresets.forEachIndexed { idx, room ->
                        FilterChip(
                            selected = draft.selectedRoomIndex == idx,
                            onClick = { draft = draft.copy(selectedRoomIndex = idx) },
                            label = { Text("Phòng ${room.label.ifBlank { "#${idx + 1}" }}") }
                        )
                    }
                }
                draft.roomPresets.forEachIndexed { idx, room ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = room.label,
                            onValueChange = { newLabel ->
                                val updated = draft.roomPresets.toMutableList()
                                updated[idx] = room.copy(label = newLabel)
                                draft = draft.copy(roomPresets = updated)
                            },
                            label = { Text("Label") },
                            singleLine = true,
                            modifier = Modifier.width(84.dp)
                        )
                        OutlinedTextField(
                            value = room.value,
                            onValueChange = { newVal ->
                                val updated = draft.roomPresets.toMutableList()
                                updated[idx] = room.copy(value = newVal)
                                draft = draft.copy(roomPresets = updated)
                            },
                            label = { Text("Tên đọc") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = {
                                if (draft.roomPresets.size > 1) {
                                    val updated = draft.roomPresets.toMutableList().apply { removeAt(idx) }
                                    val nextIdx = draft.selectedRoomIndex.coerceIn(0, updated.lastIndex)
                                    draft = draft.copy(roomPresets = updated, selectedRoomIndex = nextIdx)
                                }
                            },
                            enabled = draft.roomPresets.size > 1
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "Xóa phòng",
                                tint = if (draft.roomPresets.size > 1) palette.inkMuted else palette.border
                            )
                        }
                    }
                }
                TextButton(
                    onClick = {
                        val nextNum = draft.roomPresets.size + 1
                        val updated = draft.roomPresets + RoomPreset(
                            label = "$nextNum",
                            value = "phòng siêu âm số $nextNum"
                        )
                        draft = draft.copy(roomPresets = updated)
                    }
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Thêm phòng")
                }

                FloatSliderSetting(
                    title = "Tốc độ đọc TTS (Giọng AI)",
                    help = SettingHelpCatalog.ttsSpeechRate,
                    valueText = String.format("%.2fx", draft.ttsSpeechRate),
                    value = draft.ttsSpeechRate,
                    valueRange = 0.5f..2.0f,
                    onValueChange = { draft = draft.copy(ttsSpeechRate = it) }
                )

                FloatSliderSetting(
                    title = "Tốc độ giọng thu âm (Giữ nguyên cao độ)",
                    help = SettingHelpCatalog.recordedVoiceSpeed,
                    valueText = String.format("%.2fx", draft.recordedVoiceSpeed),
                    value = draft.recordedVoiceSpeed,
                    valueRange = 0.75f..1.5f,
                    onValueChange = { draft = draft.copy(recordedVoiceSpeed = it) }
                )

                FloatSliderSetting(
                    title = "Cao độ giọng TTS (Pitch)",
                    help = SettingHelpCatalog.ttsPitch,
                    valueText = String.format("%.2f", draft.ttsPitch),
                    value = draft.ttsPitch,
                    valueRange = 0.5f..1.5f,
                    onValueChange = { draft = draft.copy(ttsPitch = it) }
                )

                IntSliderSetting(
                    title = "Số lần lặp lại",
                    help = SettingHelpCatalog.repeatCount,
                    valueText = "${draft.repeatCount} lần",
                    value = draft.repeatCount,
                    valueRange = 1..5,
                    onValueChange = { draft = draft.copy(repeatCount = it) }
                )

                LongSliderSetting(
                    title = "Khoảng nghỉ giữa các lần lặp",
                    help = SettingHelpCatalog.repeatIntervalMs,
                    valueText = "${draft.repeatIntervalMs} ms",
                    value = draft.repeatIntervalMs,
                    valueRange = 500L..5000L,
                    step = 100L,
                    onValueChange = { draft = draft.copy(repeatIntervalMs = it) }
                )

                LongSliderSetting(
                    title = "Khoảng nghỉ ghép nối (Padding)",
                    help = SettingHelpCatalog.splicePaddingMs,
                    valueText = "${draft.splicePaddingMs} ms",
                    value = draft.splicePaddingMs,
                    valueRange = 0L..500L,
                    step = 20L,
                    onValueChange = { draft = draft.copy(splicePaddingMs = it) }
                )

                LongSliderSetting(
                    title = "Khoảng im lặng mở đầu Bluetooth (Lead-in)",
                    help = SettingHelpCatalog.leadInSilenceMs,
                    valueText = "${draft.leadInSilenceMs} ms",
                    value = draft.leadInSilenceMs,
                    valueRange = 0L..1000L,
                    step = 50L,
                    onValueChange = { draft = draft.copy(leadInSilenceMs = it) }
                )

                LongSliderSetting(
                    title = "Thu thêm đuôi sau khi buông tay (Tail)",
                    help = SettingHelpCatalog.tailCaptureMs,
                    valueText = "${draft.tailCaptureMs} ms",
                    value = draft.tailCaptureMs,
                    valueRange = 0L..800L,
                    step = 40L,
                    onValueChange = { draft = draft.copy(tailCaptureMs = it) }
                )
            }

            // 2. Âm thanh, Khử nhiễu & Limiter (DSP)
            SettingsCard(title = "2. Âm thanh, Khử nhiễu & Limiter (DSP)") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Loa Bluetooth ưu tiên", fontWeight = FontWeight.Medium)
                    OutlinedButton(onClick = onRefreshBluetooth) {
                        Text("Quét lại")
                    }
                }

                if (bluetoothDevices.isEmpty()) {
                    Text(
                        text = "Chưa phát hiện loa Bluetooth A2DP/BLE đang kết nối.",
                        fontSize = 13.sp,
                        color = palette.inkMuted
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = draft.preferredBluetoothAddress.isBlank(),
                            onClick = { draft = draft.copy(preferredBluetoothAddress = "") },
                            label = { Text("Tự động (Loa đầu tiên)") }
                        )
                        bluetoothDevices.forEach { device ->
                            FilterChip(
                                selected = draft.preferredBluetoothAddress == device.address,
                                onClick = { draft = draft.copy(preferredBluetoothAddress = device.address) },
                                label = { Text("${device.name} (${device.typeLabel})") }
                            )
                        }
                    }
                }

                SwitchSetting(
                    title = "Khử nhiễu phần cứng (NoiseSuppressor)",
                    help = SettingHelpCatalog.hardwareNs,
                    checked = draft.enableHardwareNoiseSuppressor,
                    onCheckedChange = { draft = draft.copy(enableHardwareNoiseSuppressor = it) }
                )

                SwitchSetting(
                    title = "Khử tiếng vọng (Echo Canceler)",
                    help = SettingHelpCatalog.echoCanceler,
                    checked = draft.enableEchoCanceler,
                    onCheckedChange = { draft = draft.copy(enableEchoCanceler = it) }
                )

                SwitchSetting(
                    title = "Nhận diện tên bệnh nhân (Speech-to-Text)",
                    help = SettingHelpCatalog.speechToText,
                    checked = draft.enableSpeechToText,
                    onCheckedChange = { draft = draft.copy(enableSpeechToText = it) }
                )

                SwitchSetting(
                    title = "Đọc toàn bộ bằng AI khi STT nhận diện được",
                    help = SettingHelpCatalog.aiFullRead,
                    checked = draft.enableAiFullRead,
                    onCheckedChange = { draft = draft.copy(enableAiFullRead = it) }
                )

                SwitchSetting(
                    title = "Ưu tiên giọng Google (tránh lỗi đọc Samsung)",
                    help = SettingHelpCatalog.preferGoogleTts,
                    checked = draft.preferGoogleTts,
                    onCheckedChange = { draft = draft.copy(preferGoogleTts = it) }
                )

                IntSliderSetting(
                    title = "Thời gian chờ duyệt AI (0 = đọc ngay)",
                    help = SettingHelpCatalog.sttAutoApprove,
                    valueText = if (draft.sttAutoApproveSeconds == 0) "Đọc ngay" else "${draft.sttAutoApproveSeconds} giây",
                    value = draft.sttAutoApproveSeconds,
                    valueRange = 0..20,
                    onValueChange = { draft = draft.copy(sttAutoApproveSeconds = it) }
                )

                SettingLabelWithHelp(
                    text = "Mức độ khử nhiễu phần mềm (HPF + Noise Gate)",
                    help = SettingHelpCatalog.noiseReductionLevel
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NoiseReductionLevel.entries.forEach { level ->
                        FilterChip(
                            selected = draft.noiseReductionLevel == level,
                            onClick = { draft = draft.copy(noiseReductionLevel = level) },
                            label = { Text(level.label) }
                        )
                    }
                }

                FloatSliderSetting(
                    title = "Hệ số kích âm Micro (Gain)",
                    help = SettingHelpCatalog.micGain,
                    valueText = String.format("%.1fx", draft.micGainFactor),
                    value = draft.micGainFactor,
                    valueRange = 1.0f..6.0f,
                    onValueChange = { draft = draft.copy(micGainFactor = it) }
                )

                SwitchSetting(
                    title = "Cân bằng âm lượng giọng nói (Chuẩn hóa RMS)",
                    help = SettingHelpCatalog.voiceNormalization,
                    checked = draft.enableVoiceNormalization,
                    onCheckedChange = { draft = draft.copy(enableVoiceNormalization = it) }
                )

                FloatSliderSetting(
                    title = "Mức cân bằng âm lượng (Target RMS)",
                    help = SettingHelpCatalog.targetRmsDb,
                    valueText = "${draft.targetRmsDb.roundToInt()} dBFS",
                    value = draft.targetRmsDb,
                    valueRange = -25f..-6f,
                    onValueChange = { draft = draft.copy(targetRmsDb = it) }
                )

                FloatSliderSetting(
                    title = "Độ nhấn mạnh tên bệnh nhân",
                    help = SettingHelpCatalog.nameEmphasisDb,
                    valueText = String.format("+%.1f dB", draft.nameEmphasisDb),
                    value = draft.nameEmphasisDb,
                    valueRange = 0f..10f,
                    onValueChange = { draft = draft.copy(nameEmphasisDb = it) }
                )

                FloatSliderSetting(
                    title = "Trần chặn Limiter (Ceiling)",
                    help = SettingHelpCatalog.limiterCeilingDb,
                    valueText = "${draft.limiterCeilingDb.roundToInt()} dBFS",
                    value = draft.limiterCeilingDb,
                    valueRange = -15f..0f,
                    onValueChange = { draft = draft.copy(limiterCeilingDb = it) }
                )

                FloatSliderSetting(
                    title = "Limiter Attack",
                    help = SettingHelpCatalog.limiterAttackMs,
                    valueText = "${draft.limiterAttackMs.roundToInt()} ms",
                    value = draft.limiterAttackMs,
                    valueRange = 1f..50f,
                    onValueChange = { draft = draft.copy(limiterAttackMs = it) }
                )

                FloatSliderSetting(
                    title = "Limiter Release",
                    help = SettingHelpCatalog.limiterReleaseMs,
                    valueText = "${draft.limiterReleaseMs.roundToInt()} ms",
                    value = draft.limiterReleaseMs,
                    valueRange = 10f..500f,
                    onValueChange = { draft = draft.copy(limiterReleaseMs = it) }
                )

                FloatSliderSetting(
                    title = "Ngưỡng cắt khoảng lặng (Silence Trim)",
                    help = SettingHelpCatalog.silenceTrimDb,
                    valueText = "${draft.silenceTrimThresholdDb.roundToInt()} dBFS",
                    value = draft.silenceTrimThresholdDb,
                    valueRange = -60f..-20f,
                    onValueChange = { draft = draft.copy(silenceTrimThresholdDb = it) }
                )
            }

            // 3. Giao diện & Giữ nền
            SettingsCard(title = "3. Giao diện & Giữ nền") {
                IntSliderSetting(
                    title = "Số bệnh nhân lưu lịch sử tối đa",
                    help = SettingHelpCatalog.maxHistoryCount,
                    valueText = "${draft.maxHistoryCount}",
                    value = draft.maxHistoryCount,
                    valueRange = 3..50,
                    onValueChange = { draft = draft.copy(maxHistoryCount = it) }
                )

                Text("Chế độ giao diện (Theme)", fontWeight = FontWeight.Medium, color = palette.inkPrimary)
                ThemeSwatchList(
                    selectedTheme = draft.appTheme,
                    onSelect = { draft = draft.copy(appTheme = it) }
                )

                SettingLabelWithHelp(
                    text = "Chế độ bấm nút Micro",
                    help = SettingHelpCatalog.micTriggerMode
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MicTriggerMode.entries.forEach { mode ->
                        FilterChip(
                            selected = draft.micTriggerMode == mode,
                            onClick = { draft = draft.copy(micTriggerMode = mode) },
                            label = { Text(mode.label) }
                        )
                    }
                }

                SwitchSetting(
                    title = "Đổi vị trí: Lưu tên bên trái, Hủy bên phải",
                    help = SettingHelpCatalog.swapRecordActionZones,
                    checked = draft.swapRecordActionZones,
                    onCheckedChange = { draft = draft.copy(swapRecordActionZones = it) }
                )

                SwitchSetting(
                    title = "Giữ nền (chạy ngầm ổn định khi tắt màn hình)",
                    help = SettingHelpCatalog.keepBackgroundService,
                    checked = draft.keepBackgroundService,
                    onCheckedChange = { draft = draft.copy(keepBackgroundService = it) }
                )

                SwitchSetting(
                    title = "Giữ màn hình luôn sáng (Keep-Screen-On)",
                    help = SettingHelpCatalog.keepScreenOn,
                    checked = draft.keepScreenOn,
                    onCheckedChange = { draft = draft.copy(keepScreenOn = it) }
                )

                IntSliderSetting(
                    title = "Tự giảm sáng khi rảnh (0 = tắt)",
                    help = SettingHelpCatalog.dimAfterIdle,
                    valueText = if (draft.dimAfterIdleSeconds == 0) "Tắt" else "${draft.dimAfterIdleSeconds} giây",
                    value = draft.dimAfterIdleSeconds,
                    valueRange = 0..300,
                    onValueChange = { draft = draft.copy(dimAfterIdleSeconds = it) }
                )

                FloatSliderSetting(
                    title = "Độ sáng khi treo chờ",
                    help = SettingHelpCatalog.dimBrightness,
                    valueText = "${(draft.dimBrightnessLevel * 100).roundToInt()}%",
                    value = draft.dimBrightnessLevel,
                    valueRange = 0.01f..0.5f,
                    onValueChange = { draft = draft.copy(dimBrightnessLevel = it) }
                )

                IntSliderSetting(
                    title = "Thời gian hiện thông báo lỗi/trạng thái",
                    help = SettingHelpCatalog.statusDuration,
                    valueText = "${draft.statusMessageDurationSeconds} giây",
                    value = draft.statusMessageDurationSeconds,
                    valueRange = 1..15,
                    onValueChange = { draft = draft.copy(statusMessageDurationSeconds = it) }
                )
            }

            // 4. Lưu dữ liệu Debug (Voices 2 ngày & Nhiễu nền lúc rảnh)
            SettingsCard(title = "4. Lưu dữ liệu Debug") {
                SwitchSetting(
                    title = "Lưu lịch sử giọng nói (2 ngày)",
                    help = SettingHelpCatalog.enableVoiceDebugArchive,
                    checked = draft.enableVoiceDebugArchive,
                    onCheckedChange = { draft = draft.copy(enableVoiceDebugArchive = it) }
                )

                SwitchSetting(
                    title = "Thu nhiễu nền khi rảnh (tiết kiệm pin)",
                    help = SettingHelpCatalog.enableAmbientNoiseCapture,
                    checked = draft.enableAmbientNoiseCapture,
                    onCheckedChange = { draft = draft.copy(enableAmbientNoiseCapture = it) }
                )

                OutlinedButton(
                    onClick = {
                        showVoiceExportDialog = true
                        isLoadingSummaries = true
                        scope.launch {
                            runCatching { onLoadVoiceArchiveSummaries() }
                                .onSuccess { daySummaries = it }
                                .onFailure { err ->
                                    snackbarHostState.showSnackbar("Không thể đọc danh sách voice: ${err.message}")
                                }
                            isLoadingSummaries = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(imageVector = Icons.Default.Share, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Export History Voices (Today / Yesterday)")
                }
            }

            // 5. Quản lý cấu hình (Export / Import / Reset) & Chẩn đoán
            SettingsCard(title = "5. Sao lưu cấu hình & Chẩn đoán") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val json = SettingsJsonSerializer.toJson(draft, appVersionName)
                            clipboard.setText(AnnotatedString(json))
                            scope.launch {
                                snackbarHostState.showSnackbar("Đã sao chép toàn bộ cấu hình (JSON) vào Clipboard")
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Export Config",
                            fontSize = 13.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            val clipText = clipboard.getText()?.text.orEmpty()
                            SettingsJsonSerializer.fromJson(clipText)
                                .onSuccess { imported ->
                                    draft = imported
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Đã nạp cấu hình từ Clipboard (bấm Lưu để áp dụng)")
                                    }
                                }
                                .onFailure { err ->
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Clipboard không hợp lệ: ${err.message}")
                                    }
                                }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentPaste,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Import Config",
                            fontSize = 13.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                OutlinedButton(
                    onClick = { showResetConfirm = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.micActive),
                    border = BorderStroke(1.dp, palette.micActive.copy(alpha = 0.5f))
                ) {
                    Icon(Icons.Default.RestartAlt, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Khôi phục toàn bộ về mặc định (Reset to Default)")
                }

                OutlinedButton(
                    onClick = onOpenLogs,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(imageVector = Icons.Default.BugReport, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Xem nhật ký chẩn đoán ($logCount dòng)")
                }

                HorizontalDivider(color = palette.border)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Phiên bản hiện tại",
                            fontSize = 12.sp,
                            color = palette.inkMuted
                        )
                        Text(
                            text = if (appVersionName.isNotBlank()) "v$appVersionName" else "Không rõ",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            if (isCheckingUpdate) return@OutlinedButton
                            isCheckingUpdate = true
                            scope.launch {
                                val cleanup = AppUpdateChecker.cleanupOldApksWithReport(context)
                                if (cleanup.foundCount > 0) {
                                    val freedMb = String.format("%.1f MB", cleanup.freedBytes / (1024f * 1024f))
                                    val cleanupMsg = if (cleanup.failedCount == 0) {
                                        "Phát hiện ${cleanup.foundCount} file APK cũ — đã xóa thành công ($freedMb)"
                                    } else {
                                        "Phát hiện ${cleanup.foundCount} file APK cũ — xóa xong ${cleanup.deletedCount}, lỗi ${cleanup.failedCount} file"
                                    }
                                    snackbarHostState.showSnackbar(cleanupMsg)
                                }

                                AppUpdateChecker.checkLatestRelease(appVersionName)
                                    .onSuccess { release ->
                                        if (release == null) {
                                            snackbarHostState.showSnackbar("Bạn đang dùng phiên bản mới nhất (v$appVersionName)")
                                        } else {
                                            downloadedApkFile = null
                                            downloadProgress = 0
                                            availableRelease = release
                                        }
                                    }
                                    .onFailure { err ->
                                        snackbarHostState.showSnackbar("Không kiểm tra được cập nhật: ${err.message}")
                                    }
                                isCheckingUpdate = false
                            }
                        },
                        enabled = !isCheckingUpdate,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        if (isCheckingUpdate) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.SystemUpdate,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isCheckingUpdate) "Đang kiểm tra..." else "Kiểm tra cập nhật",
                            fontSize = 13.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            Button(
                onClick = {
                    onSave(draft)
                    onBack()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(imageVector = Icons.Default.Save, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Lưu cấu hình & Áp dụng", fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            containerColor = palette.surface,
            title = { Text("Khôi phục cấu hình mặc định?", fontWeight = FontWeight.Bold) },
            text = {
                Text("Toàn bộ câu gọi, thông số lọc ồn, Gain, Limiter và giao diện sẽ trở về mặc định ban đầu.")
            },
            confirmButton = {
                TextButton(onClick = {
                    showResetConfirm = false
                    onResetDefaults()
                    draft = AppSettings()
                    scope.launch {
                        snackbarHostState.showSnackbar("Đã khôi phục toàn bộ cấu hình về mặc định")
                    }
                }) {
                    Text("Khôi phục", color = palette.micActive, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text("Hủy")
                }
            }
        )
    }

    if (showVoiceExportDialog) {
        AlertDialog(
            onDismissRequest = {
                if (!isExportingVoices) showVoiceExportDialog = false
            },
            containerColor = palette.surface,
            title = { Text("Export History Voices", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Chọn ngày muốn nén (.zip) và chia sẻ (Messenger, Zalo...). Mỗi lượt gồm raw.wav, output.wav và debug_info.json (chỉ giữ 2 ngày gần nhất).",
                        fontSize = 13.sp,
                        color = palette.inkSecondary
                    )
                    if (isLoadingSummaries) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text("Đang kiểm tra dữ liệu...", fontSize = 13.sp)
                        }
                    } else if (isExportingVoices) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text("Đang nén file ZIP...", fontSize = 13.sp)
                        }
                    } else {
                        daySummaries.forEach { summary ->
                            val sizeMb = summary.totalBytes / (1024f * 1024f)
                            val sizeText = if (summary.totalBytes > 0L) {
                                String.format("%.2f MB", sizeMb)
                            } else {
                                "0 MB"
                            }
                            OutlinedButton(
                                onClick = {
                                    isExportingVoices = true
                                    scope.launch {
                                        runCatching {
                                            val zipFile = onExportVoiceHistoryDay(summary.day)
                                            if (zipFile == null) {
                                                snackbarHostState.showSnackbar("Không có voice nào trong ngày ${summary.dateKey}")
                                            } else {
                                                val uri = FileProvider.getUriForFile(
                                                    context,
                                                    "${context.packageName}.fileprovider",
                                                    zipFile
                                                )
                                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                    type = "application/zip"
                                                    putExtra(Intent.EXTRA_STREAM, uri)
                                                    putExtra(
                                                        Intent.EXTRA_SUBJECT,
                                                        "Voice History ${summary.day.label} (${summary.dateKey})"
                                                    )
                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                }
                                                context.startActivity(
                                                    Intent.createChooser(
                                                        shareIntent,
                                                        "Chia sẻ Voice History (${summary.day.label})"
                                                    )
                                                )
                                                showVoiceExportDialog = false
                                            }
                                        }.onFailure { err ->
                                            snackbarHostState.showSnackbar("Lỗi export voice: ${err.message}")
                                        }
                                        isExportingVoices = false
                                    }
                                },
                                enabled = (summary.voiceCount + summary.ambientCount) > 0 && !isExportingVoices,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = "${summary.day.label} (${summary.dateKey})",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp
                                    )
                                    val countParts = buildList {
                                        if (summary.voiceCount > 0) add("${summary.voiceCount} lượt thu")
                                        if (summary.ambientCount > 0) add("${summary.ambientCount} nhiễu nền")
                                    }
                                    Text(
                                        text = if (countParts.isNotEmpty()) {
                                            "${countParts.joinToString(" • ")} • $sizeText"
                                        } else {
                                            "Chưa có dữ liệu"
                                        },
                                        fontSize = 12.sp,
                                        color = palette.inkMuted
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
                    onClick = { showVoiceExportDialog = false },
                    enabled = !isExportingVoices
                ) {
                    Text("Đóng")
                }
            }
        )
    }

    val release = availableRelease
    if (release != null) {
        val sizeMbText = if (release.sizeBytes > 0) {
            String.format("%.1f MB", release.sizeBytes / (1024f * 1024f))
        } else {
            ""
        }
        AlertDialog(
            onDismissRequest = {
                if (!isDownloadingUpdate) {
                    availableRelease = null
                }
            },
            containerColor = palette.surface,
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Có bản cập nhật mới v${release.versionName}",
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = palette.inkPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { availableRelease = null },
                        enabled = !isDownloadingUpdate,
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Đóng",
                            tint = palette.inkMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = buildString {
                            append("Phiên bản hiện tại: v$appVersionName")
                            if (sizeMbText.isNotEmpty()) append(" • Dung lượng: $sizeMbText")
                        },
                        fontSize = 13.sp,
                        color = palette.inkSecondary
                    )
                    if (release.releaseNotes.isNotBlank()) {
                        Text(
                            text = release.releaseNotes.take(400),
                            fontSize = 12.sp,
                            color = palette.inkMuted
                        )
                    }
                    if (isDownloadingUpdate) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            LinearProgressIndicator(
                                progress = { (downloadProgress / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = "Đang tải APK... $downloadProgress%",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.primary
                            )
                        }
                    } else if (downloadedApkFile != null) {
                        Text(
                            text = "Đã tải xong! File cài đặt sẽ tự động được dọn sạch ở lần mở app sau.",
                            fontSize = 12.sp,
                            color = palette.primary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            },
            confirmButton = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            runCatching { uriHandler.openUri(release.htmlUrl) }
                        },
                        enabled = !isDownloadingUpdate,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, palette.border),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "Mở GitHub",
                            fontSize = 13.sp,
                            color = palette.inkSecondary,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Button(
                        enabled = !isDownloadingUpdate,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        onClick = {
                            val readyFile = downloadedApkFile
                            if (readyFile != null && readyFile.exists()) {
                                val opened = AppUpdateChecker.installApk(context, readyFile)
                                if (!opened) {
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Hãy bật 'Cho phép cài đặt từ nguồn này' rồi bấm Cài đặt lại")
                                    }
                                }
                            } else {
                                isDownloadingUpdate = true
                                downloadProgress = 0
                                scope.launch {
                                    AppUpdateChecker.downloadApk(
                                        context = context,
                                        downloadUrl = release.downloadUrl,
                                        fileName = release.assetName,
                                        onProgress = { pct -> downloadProgress = pct }
                                    ).onSuccess { apk ->
                                        downloadedApkFile = apk
                                        val opened = AppUpdateChecker.installApk(context, apk)
                                        if (!opened) {
                                            snackbarHostState.showSnackbar("Hãy bật 'Cho phép từ nguồn này' rồi bấm Cài đặt ngay")
                                        }
                                    }.onFailure { err ->
                                        snackbarHostState.showSnackbar("Lỗi tải cập nhật: ${err.message}")
                                    }
                                    isDownloadingUpdate = false
                                }
                            }
                        }
                    ) {
                        Text(
                            text = if (downloadedApkFile != null) "Cài đặt ngay" else "Tải & Cài đặt",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    val palette = LocalAppPalette.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = palette.surface.copy(alpha = 0.96f)),
        border = BorderStroke(1.dp, palette.border),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                color = palette.primary,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
            content()
        }
    }
}

@Composable
private fun SwitchSetting(
    title: String,
    help: SettingHelpInfo,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        SettingLabelWithHelp(
            text = title,
            help = help,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun FloatSliderSetting(
    title: String,
    help: SettingHelpInfo,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SettingLabelWithHelp(
                text = title,
                help = help,
                modifier = Modifier.weight(1f)
            )
            Text(text = valueText, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        }
        SafeThumbSlider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange
        )
    }
}

@Composable
private fun IntSliderSetting(
    title: String,
    help: SettingHelpInfo,
    valueText: String,
    value: Int,
    valueRange: IntRange,
    onValueChange: (Int) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SettingLabelWithHelp(
                text = title,
                help = help,
                modifier = Modifier.weight(1f)
            )
            Text(text = valueText, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        }
        SafeThumbSlider(
            value = value.toFloat().coerceIn(valueRange.first.toFloat(), valueRange.last.toFloat()),
            onValueChange = { onValueChange(it.roundToInt()) },
            valueRange = valueRange.first.toFloat()..valueRange.last.toFloat()
        )
    }
}

@Composable
private fun LongSliderSetting(
    title: String,
    help: SettingHelpInfo,
    valueText: String,
    value: Long,
    valueRange: LongRange,
    step: Long,
    onValueChange: (Long) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SettingLabelWithHelp(
                text = title,
                help = help,
                modifier = Modifier.weight(1f)
            )
            Text(text = valueText, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        }
        SafeThumbSlider(
            value = value.toFloat().coerceIn(valueRange.first.toFloat(), valueRange.last.toFloat()),
            onValueChange = { raw ->
                val snapped = ((raw / step).roundToInt() * step).coerceIn(valueRange.first, valueRange.last)
                onValueChange(snapped)
            },
            valueRange = valueRange.first.toFloat()..valueRange.last.toFloat()
        )
    }
}
