package com.hospital.patientcaller.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hospital.patientcaller.audio.BluetoothAudioDevice
import com.hospital.patientcaller.data.AppSettings
import com.hospital.patientcaller.data.MicTriggerMode
import com.hospital.patientcaller.data.NoiseReductionLevel
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    initialSettings: AppSettings,
    bluetoothDevices: List<BluetoothAudioDevice>,
    logCount: Int,
    onRefreshBluetooth: () -> Unit,
    onOpenLogs: () -> Unit,
    onSave: (AppSettings) -> Unit,
    onResetDefaults: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val palette = LocalAppPalette.current
    var draft by remember(initialSettings) { mutableStateOf(initialSettings) }

    ThemedPatternBackground {
        Scaffold(
            containerColor = Color.Transparent,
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
                    IconButton(onClick = {
                        onResetDefaults()
                        draft = AppSettings()
                    }) {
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
            // 1. Câu gọi & Lặp lại
            SettingsCard(title = "1. Câu gọi & Lặp lại") {
                OutlinedTextField(
                    value = draft.prefixText,
                    onValueChange = { draft = draft.copy(prefixText = it) },
                    label = { Text("Câu mở đầu (Prefix)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                OutlinedTextField(
                    value = draft.suffixText,
                    onValueChange = { draft = draft.copy(suffixText = it) },
                    label = { Text("Câu kết thúc (Suffix)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                FloatSliderSetting(
                    title = "Tốc độ đọc TTS (Giọng AI)",
                    valueText = String.format("%.2fx", draft.ttsSpeechRate),
                    value = draft.ttsSpeechRate,
                    valueRange = 0.5f..2.0f,
                    onValueChange = { draft = draft.copy(ttsSpeechRate = it) }
                )

                FloatSliderSetting(
                    title = "Tốc độ giọng thu âm (Giữ nguyên cao độ)",
                    valueText = String.format("%.2fx", draft.recordedVoiceSpeed),
                    value = draft.recordedVoiceSpeed,
                    valueRange = 0.75f..1.5f,
                    onValueChange = { draft = draft.copy(recordedVoiceSpeed = it) }
                )

                FloatSliderSetting(
                    title = "Cao độ giọng TTS (Pitch)",
                    valueText = String.format("%.2f", draft.ttsPitch),
                    value = draft.ttsPitch,
                    valueRange = 0.5f..1.5f,
                    onValueChange = { draft = draft.copy(ttsPitch = it) }
                )

                IntSliderSetting(
                    title = "Số lần lặp lại",
                    valueText = "${draft.repeatCount} lần",
                    value = draft.repeatCount,
                    valueRange = 1..5,
                    onValueChange = { draft = draft.copy(repeatCount = it) }
                )

                LongSliderSetting(
                    title = "Khoảng nghỉ giữa các lần lặp",
                    valueText = "${draft.repeatIntervalMs} ms",
                    value = draft.repeatIntervalMs,
                    valueRange = 500L..5000L,
                    step = 100L,
                    onValueChange = { draft = draft.copy(repeatIntervalMs = it) }
                )

                LongSliderSetting(
                    title = "Khoảng nghỉ ghép nối (Padding)",
                    valueText = "${draft.splicePaddingMs} ms",
                    value = draft.splicePaddingMs,
                    valueRange = 0L..500L,
                    step = 20L,
                    onValueChange = { draft = draft.copy(splicePaddingMs = it) }
                )

                LongSliderSetting(
                    title = "Khoảng im lặng mở đầu Bluetooth (Lead-in)",
                    valueText = "${draft.leadInSilenceMs} ms",
                    value = draft.leadInSilenceMs,
                    valueRange = 0L..1000L,
                    step = 50L,
                    onValueChange = { draft = draft.copy(leadInSilenceMs = it) }
                )

                LongSliderSetting(
                    title = "Thu thêm đuôi sau khi buông tay (Tail)",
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
                    checked = draft.enableHardwareNoiseSuppressor,
                    onCheckedChange = { draft = draft.copy(enableHardwareNoiseSuppressor = it) }
                )

                SwitchSetting(
                    title = "Khử tiếng vọng (Echo Canceler)",
                    checked = draft.enableEchoCanceler,
                    onCheckedChange = { draft = draft.copy(enableEchoCanceler = it) }
                )

                SwitchSetting(
                    title = "Nhận diện tên bệnh nhân (Speech-to-Text)",
                    checked = draft.enableSpeechToText,
                    onCheckedChange = { draft = draft.copy(enableSpeechToText = it) }
                )

                SwitchSetting(
                    title = "Đọc toàn bộ bằng AI khi STT nhận diện được",
                    checked = draft.enableAiFullRead,
                    onCheckedChange = { draft = draft.copy(enableAiFullRead = it) }
                )

                IntSliderSetting(
                    title = "Thời gian chờ duyệt AI (0 = đọc ngay)",
                    valueText = if (draft.sttAutoApproveSeconds == 0) "Đọc ngay" else "${draft.sttAutoApproveSeconds} giây",
                    value = draft.sttAutoApproveSeconds,
                    valueRange = 0..10,
                    onValueChange = { draft = draft.copy(sttAutoApproveSeconds = it) }
                )

                Text("Mức độ khử nhiễu phần mềm (HPF + Noise Gate)", fontWeight = FontWeight.Medium)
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
                    valueText = String.format("%.1fx", draft.micGainFactor),
                    value = draft.micGainFactor,
                    valueRange = 1.0f..6.0f,
                    onValueChange = { draft = draft.copy(micGainFactor = it) }
                )

                SwitchSetting(
                    title = "Cân bằng âm lượng giọng nói (Chuẩn hóa RMS)",
                    checked = draft.enableVoiceNormalization,
                    onCheckedChange = { draft = draft.copy(enableVoiceNormalization = it) }
                )

                FloatSliderSetting(
                    title = "Mức cân bằng âm lượng (Target RMS)",
                    valueText = "${draft.targetRmsDb.roundToInt()} dBFS",
                    value = draft.targetRmsDb,
                    valueRange = -25f..-6f,
                    onValueChange = { draft = draft.copy(targetRmsDb = it) }
                )

                FloatSliderSetting(
                    title = "Trần chặn Limiter (Ceiling)",
                    valueText = "${draft.limiterCeilingDb.roundToInt()} dBFS",
                    value = draft.limiterCeilingDb,
                    valueRange = -15f..0f,
                    onValueChange = { draft = draft.copy(limiterCeilingDb = it) }
                )

                FloatSliderSetting(
                    title = "Limiter Attack",
                    valueText = "${draft.limiterAttackMs.roundToInt()} ms",
                    value = draft.limiterAttackMs,
                    valueRange = 1f..50f,
                    onValueChange = { draft = draft.copy(limiterAttackMs = it) }
                )

                FloatSliderSetting(
                    title = "Limiter Release",
                    valueText = "${draft.limiterReleaseMs.roundToInt()} ms",
                    value = draft.limiterReleaseMs,
                    valueRange = 10f..500f,
                    onValueChange = { draft = draft.copy(limiterReleaseMs = it) }
                )

                FloatSliderSetting(
                    title = "Ngưỡng cắt khoảng lặng (Silence Trim)",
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

                Text("Chế độ bấm nút Micro", fontWeight = FontWeight.Medium, color = palette.inkPrimary)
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
                    title = "Giữ nền (chạy ngầm ổn định khi tắt màn hình)",
                    checked = draft.keepBackgroundService,
                    onCheckedChange = { draft = draft.copy(keepBackgroundService = it) }
                )

                SwitchSetting(
                    title = "Giữ màn hình luôn sáng (Keep-Screen-On)",
                    checked = draft.keepScreenOn,
                    onCheckedChange = { draft = draft.copy(keepScreenOn = it) }
                )

                IntSliderSetting(
                    title = "Tự giảm sáng khi rảnh (0 = tắt)",
                    valueText = if (draft.dimAfterIdleSeconds == 0) "Tắt" else "${draft.dimAfterIdleSeconds} giây",
                    value = draft.dimAfterIdleSeconds,
                    valueRange = 0..300,
                    onValueChange = { draft = draft.copy(dimAfterIdleSeconds = it) }
                )

                FloatSliderSetting(
                    title = "Độ sáng khi treo chờ",
                    valueText = "${(draft.dimBrightnessLevel * 100).roundToInt()}%",
                    value = draft.dimBrightnessLevel,
                    valueRange = 0.01f..0.5f,
                    onValueChange = { draft = draft.copy(dimBrightnessLevel = it) }
                )

                IntSliderSetting(
                    title = "Thời gian hiện thông báo lỗi/trạng thái",
                    valueText = "${draft.statusMessageDurationSeconds} giây",
                    value = draft.statusMessageDurationSeconds,
                    valueRange = 1..15,
                    onValueChange = { draft = draft.copy(statusMessageDurationSeconds = it) }
                )
            }

            // 4. Chẩn đoán
            OutlinedButton(
                onClick = onOpenLogs,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(imageVector = Icons.Default.BugReport, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Xem nhật ký chẩn đoán ($logCount dòng)")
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
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            fontSize = 14.sp,
            color = LocalAppPalette.current.inkPrimary
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun FloatSliderSetting(
    title: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = title, fontSize = 14.sp, color = LocalAppPalette.current.inkPrimary)
            Text(text = valueText, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange
        )
    }
}

@Composable
private fun IntSliderSetting(
    title: String,
    valueText: String,
    value: Int,
    valueRange: IntRange,
    onValueChange: (Int) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = title, fontSize = 14.sp, color = LocalAppPalette.current.inkPrimary)
            Text(text = valueText, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        }
        Slider(
            value = value.toFloat().coerceIn(valueRange.first.toFloat(), valueRange.last.toFloat()),
            onValueChange = { onValueChange(it.roundToInt()) },
            valueRange = valueRange.first.toFloat()..valueRange.last.toFloat()
        )
    }
}

@Composable
private fun LongSliderSetting(
    title: String,
    valueText: String,
    value: Long,
    valueRange: LongRange,
    step: Long,
    onValueChange: (Long) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = title, fontSize = 14.sp, color = LocalAppPalette.current.inkPrimary)
            Text(text = valueText, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        }
        Slider(
            value = value.toFloat().coerceIn(valueRange.first.toFloat(), valueRange.last.toFloat()),
            onValueChange = { raw ->
                val snapped = ((raw / step).roundToInt() * step).coerceIn(valueRange.first, valueRange.last)
                onValueChange(snapped)
            },
            valueRange = valueRange.first.toFloat()..valueRange.last.toFloat()
        )
    }
}
