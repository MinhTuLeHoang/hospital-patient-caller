package com.hospital.patientcaller.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.core.content.FileProvider
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.hospital.patientcaller.audio.AudioPipelineStage
import com.hospital.patientcaller.audio.AudioTestEngine
import com.hospital.patientcaller.audio.SttDiagnosticResult
import com.hospital.patientcaller.data.AppSettings
import com.hospital.patientcaller.data.MicTriggerMode
import com.hospital.patientcaller.data.NoiseReductionLevel
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AudioTestScreen(
    initialSettings: AppSettings,
    appVersionName: String,
    audioTestEngine: AudioTestEngine,
    onApplySettings: (AppSettings) -> Unit,
    onBack: () -> Unit
) {
    BackHandler {
        audioTestEngine.stopAll()
        onBack()
    }

    DisposableEffect(Unit) {
        onDispose {
            audioTestEngine.stopAll()
        }
    }

    val palette = LocalAppPalette.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var draft by remember(initialSettings) { mutableStateOf(initialSettings) }
    var showConfigPanel by remember { mutableStateOf(true) }
    var isExporting by remember { mutableStateOf(false) }
    var showExportReasonDialog by remember { mutableStateOf(false) }
    var exportError by remember { mutableStateOf<String?>(null) }

    val isRecordingName by audioTestEngine.isRecordingName.collectAsState()
    val isLiveActive by audioTestEngine.isLiveActive.collectAsState()
    val micRms by audioTestEngine.micRmsNormalized.collectAsState()
    val micDb by audioTestEngine.micDb.collectAsState()
    val activeStageId by audioTestEngine.activeStageId.collectAsState()
    val stages by audioTestEngine.stages.collectAsState()
    val isTranscribing by audioTestEngine.isTranscribing.collectAsState()
    val sttResult by audioTestEngine.sttResult.collectAsState()
    val statusMessage by audioTestEngine.statusMessage.collectAsState()

    val currentDraft by rememberUpdatedState(draft)

    val performExportZip: (String) -> Unit = { reasonNote ->
        if (!isExporting && stages.isNotEmpty()) {
            isExporting = true
            exportError = null
            coroutineScope.launch {
                runCatching {
                    val zipFile = audioTestEngine.exportTestZip(
                        context = context,
                        settings = currentDraft,
                        appVersionName = appVersionName,
                        reasonNote = reasonNote
                    )
                    val uri = FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        zipFile
                    )
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "application/zip"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_SUBJECT, "Audio Lab debug ZIP")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(shareIntent, "Gửi gói debug Audio Lab"))
                }.onFailure { err ->
                    exportError = "Lỗi export ZIP: ${err.message}"
                }
                isExporting = false
            }
        }
    }

    val triggerExportZip: () -> Unit = {
        if (!isExporting && stages.isNotEmpty()) {
            showExportReasonDialog = true
        }
    }

    if (showExportReasonDialog) {
        DebugReasonDialog(
            subtitle = "Audio Lab (${stages.size} tầng âm thanh)",
            onDismiss = { showExportReasonDialog = false },
            onConfirm = { reasonNote ->
                showExportReasonDialog = false
                performExportZip(reasonNote)
            }
        )
    }

    // Tính toán lại toàn bộ các Row âm thanh ngay khi người dùng chỉnh thông số phần mềm
    LaunchedEffect(
        draft.noiseReductionLevel,
        draft.micGainFactor,
        draft.silenceTrimThresholdDb,
        draft.enableVoiceNormalization,
        draft.targetRmsDb,
        draft.nameEmphasisDb,
        draft.recordedVoiceSpeed,
        draft.limiterCeilingDb,
        draft.splicePaddingMs,
        draft.prefixText,
        draft.suffixText,
        draft.ttsSpeechRate,
        draft.ttsPitch
    ) {
        if (audioTestEngine.hasRecordedSample()) {
            audioTestEngine.reprocessWithDraft(draft)
        }
    }

    ThemedPatternBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = palette.surface.copy(alpha = 0.94f),
                        titleContentColor = palette.inkPrimary
                    ),
                    title = {
                        Column {
                            Text("Phòng thử & Tinh chỉnh âm thanh", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Text("Không lưu vào lịch sử bệnh nhân", fontSize = 11.sp, color = palette.inkMuted)
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = {
                            audioTestEngine.stopAll()
                            onBack()
                        }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Quay lại"
                            )
                        }
                    },
                    actions = {
                        if (stages.isNotEmpty()) {
                            IconButton(
                                onClick = triggerExportZip,
                                enabled = !isExporting
                            ) {
                                if (isExporting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.Share,
                                        contentDescription = "Export ZIP & Chia sẻ"
                                    )
                                }
                            }
                        }
                        TextButton(onClick = {
                            onApplySettings(draft)
                            audioTestEngine.stopAll()
                            onBack()
                        }) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Lưu", fontWeight = FontWeight.Bold)
                        }
                    }
                )
            },
            bottomBar = {
                AudioTestBottomControls(
                    micTriggerMode = draft.micTriggerMode,
                    isRecordingName = isRecordingName,
                    isLiveActive = isLiveActive,
                    micRmsNormalized = micRms,
                    micDb = micDb,
                    onStartRecord = { audioTestEngine.startRecordNameTest(currentDraft) },
                    onStopRecord = { audioTestEngine.stopRecordNameTest(currentDraft) },
                    onStartLive = { audioTestEngine.startLiveIntercomTest(currentDraft) },
                    onStopLive = { audioTestEngine.stopLiveIntercomTest(currentDraft) }
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val displayMsg = exportError ?: statusMessage
                if (!displayMsg.isNullOrBlank()) {
                    Surface(
                        color = palette.warnBg,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = displayMsg,
                            color = palette.warnText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                // 1. Kết quả các tầng âm thanh (Audio Pipeline Rows)
                if (stages.isEmpty()) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = palette.surface),
                        border = BorderStroke(1.dp, palette.border),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.GraphicEq,
                                contentDescription = null,
                                tint = palette.primary.copy(alpha = 0.6f),
                                modifier = Modifier.size(32.dp)
                            )
                            Text(
                                text = "Chưa có mẫu thu thử",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = palette.inkPrimary
                            )
                            Text(
                                text = "Nhấn \"Đọc tên bệnh nhân\" hoặc \"Nói trực tiếp\" bên dưới để thu mẫu. Sau đó bạn có thể kéo các thanh chỉnh âm thanh để nghe & so sánh từng tầng ngay lập tức.",
                                fontSize = 12.sp,
                                color = palette.inkSecondary
                            )
                        }
                    }
                } else {
                    Text(
                        text = "Kết quả xử lý theo từng tầng (${stages.size} bước)",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = palette.inkPrimary
                    )

                    stages.forEach { stage ->
                        AudioStageCard(
                            stage = stage,
                            isPlaying = activeStageId == stage.id,
                            onTogglePlay = { audioTestEngine.playStage(stage, draft) }
                        )
                    }

                    // Card chẩn đoán Speech-to-Text
                    SttDiagnosticCard(
                        enabled = draft.enableSpeechToText,
                        isTranscribing = isTranscribing,
                        result = sttResult,
                        isPlayingAi = activeStageId == "final_ai",
                        onRetryStt = { audioTestEngine.rerunSttDiagnostic() },
                        onPlayFullAi = { text -> audioTestEngine.playFullAiPreview(text, draft) }
                    )

                    OutlinedButton(
                        onClick = triggerExportZip,
                        enabled = !isExporting,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, palette.primary)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = null,
                            tint = palette.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isExporting) "Đang đóng gói ZIP..." else "Export toàn bộ tầng âm thanh (.zip) & Chia sẻ",
                            fontWeight = FontWeight.SemiBold,
                            color = palette.primary
                        )
                    }
                }

                // 2. Bộ chỉnh thông số âm thanh trực tiếp (Live DSP Config)
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = palette.surface),
                    border = BorderStroke(1.dp, palette.border),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showConfigPanel = !showConfigPanel },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Bộ chỉnh thông số âm thanh",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = palette.primary
                                )
                                Text(
                                    text = "Chỉnh xong tự tính lại ngay các bước phần mềm bên trên",
                                    fontSize = 11.sp,
                                    color = palette.inkMuted
                                )
                            }
                            Icon(
                                imageVector = if (showConfigPanel) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = null,
                                tint = palette.inkSecondary
                            )
                        }

                        AnimatedVisibility(visible = showConfigPanel) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                HorizontalDivider(color = palette.border)

                                // Phần cứng (lần thu tiếp theo)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    SettingLabelWithHelp(
                                        text = "Khử nhiễu phần cứng (lần thu sau)",
                                        help = SettingHelpCatalog.hardwareNs,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Switch(
                                        checked = draft.enableHardwareNoiseSuppressor,
                                        onCheckedChange = { draft = draft.copy(enableHardwareNoiseSuppressor = it) }
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    SettingLabelWithHelp(
                                        text = "Khử tiếng vọng AEC (lần thu sau)",
                                        help = SettingHelpCatalog.echoCanceler,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Switch(
                                        checked = draft.enableEchoCanceler,
                                        onCheckedChange = { draft = draft.copy(enableEchoCanceler = it) }
                                    )
                                }

                                SettingLabelWithHelp(
                                    text = "Mức lọc ồn phần mềm (HPF + Noise Gate)",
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

                                TestFloatSlider(
                                    title = "Hệ số kích âm Micro (Gain)",
                                    help = SettingHelpCatalog.micGain,
                                    valueText = String.format("%.1fx", draft.micGainFactor),
                                    value = draft.micGainFactor,
                                    valueRange = 1.0f..6.0f,
                                    onValueChange = { draft = draft.copy(micGainFactor = it) }
                                )

                                TestFloatSlider(
                                    title = "Ngưỡng cắt khoảng lặng (Silence Trim)",
                                    help = SettingHelpCatalog.silenceTrimDb,
                                    valueText = "${draft.silenceTrimThresholdDb.roundToInt()} dBFS",
                                    value = draft.silenceTrimThresholdDb,
                                    valueRange = -60f..-20f,
                                    onValueChange = { draft = draft.copy(silenceTrimThresholdDb = it) }
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    SettingLabelWithHelp(
                                        text = "Cân bằng âm lượng giọng nói (RMS)",
                                        help = SettingHelpCatalog.voiceNormalization,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Switch(
                                        checked = draft.enableVoiceNormalization,
                                        onCheckedChange = { draft = draft.copy(enableVoiceNormalization = it) }
                                    )
                                }

                                if (draft.enableVoiceNormalization) {
                                    TestFloatSlider(
                                        title = "Mức cân bằng âm lượng (Target RMS)",
                                        help = SettingHelpCatalog.targetRmsDb,
                                        valueText = "${draft.targetRmsDb.roundToInt()} dBFS",
                                        value = draft.targetRmsDb,
                                        valueRange = -25f..-6f,
                                        onValueChange = { draft = draft.copy(targetRmsDb = it) }
                                    )
                                }

                                TestFloatSlider(
                                    title = "Độ nhấn mạnh tên bệnh nhân",
                                    help = SettingHelpCatalog.nameEmphasisDb,
                                    valueText = String.format("+%.1f dB", draft.nameEmphasisDb),
                                    value = draft.nameEmphasisDb,
                                    valueRange = 0f..10f,
                                    onValueChange = { draft = draft.copy(nameEmphasisDb = it) }
                                )

                                TestFloatSlider(
                                    title = "Tốc độ giọng thu âm",
                                    help = SettingHelpCatalog.recordedVoiceSpeed,
                                    valueText = String.format("%.2fx", draft.recordedVoiceSpeed),
                                    value = draft.recordedVoiceSpeed,
                                    valueRange = 0.75f..1.5f,
                                    onValueChange = { draft = draft.copy(recordedVoiceSpeed = it) }
                                )

                                TestFloatSlider(
                                    title = "Trần chặn Limiter (Ceiling)",
                                    help = SettingHelpCatalog.limiterCeilingDb,
                                    valueText = "${draft.limiterCeilingDb.roundToInt()} dBFS",
                                    value = draft.limiterCeilingDb,
                                    valueRange = -15f..0f,
                                    onValueChange = { draft = draft.copy(limiterCeilingDb = it) }
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    SettingLabelWithHelp(
                                        text = "Nhận diện tên (Speech-to-Text)",
                                        help = SettingHelpCatalog.speechToText,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Switch(
                                        checked = draft.enableSpeechToText,
                                        onCheckedChange = { draft = draft.copy(enableSpeechToText = it) }
                                    )
                                }

                                TestFloatSlider(
                                    title = "Tốc độ đọc TTS (Giọng AI)",
                                    help = SettingHelpCatalog.ttsSpeechRate,
                                    valueText = String.format("%.2fx", draft.ttsSpeechRate),
                                    value = draft.ttsSpeechRate,
                                    valueRange = 0.5f..2.0f,
                                    onValueChange = { draft = draft.copy(ttsSpeechRate = it) }
                                )

                                TestFloatSlider(
                                    title = "Cao độ giọng TTS (Pitch)",
                                    help = SettingHelpCatalog.ttsPitch,
                                    valueText = String.format("%.2f", draft.ttsPitch),
                                    value = draft.ttsPitch,
                                    valueRange = 0.5f..1.5f,
                                    onValueChange = { draft = draft.copy(ttsPitch = it) }
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun AudioStageCard(
    stage: AudioPipelineStage,
    isPlaying: Boolean,
    onTogglePlay: () -> Unit
) {
    val palette = LocalAppPalette.current
    val m = stage.metrics
    val hasClipping = m.clippingPercent > 0.1f

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (isPlaying) palette.speakerActiveBg else palette.surface
        ),
        border = BorderStroke(
            width = if (isPlaying) 1.5.dp else 1.dp,
            color = if (isPlaying) palette.speakerActive else palette.border
        ),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stage.title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = palette.inkPrimary
                    )
                    Text(
                        text = stage.subtitle,
                        fontSize = 11.sp,
                        color = if (stage.length == 0) palette.errorText else palette.inkSecondary
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedButton(
                    onClick = onTogglePlay,
                    enabled = stage.length > 0,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    border = BorderStroke(1.dp, if (isPlaying) palette.micActive else palette.primary)
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.Stop else Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = if (isPlaying) palette.micActive else palette.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (isPlaying) "Dừng" else "Nghe",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isPlaying) palette.micActive else palette.primary
                    )
                }
            }

            Surface(
                color = palette.subtle,
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    text = stage.configTag,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.inkSecondary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }

            if (stage.length > 0) {
                MiniWaveformBar(
                    bars = m.waveformBars,
                    activeColor = if (isPlaying) palette.speakerActive else palette.primary,
                    mutedColor = palette.border,
                    trimStartRatio = stage.trimStartRatio,
                    trimEndRatio = stage.trimEndRatio
                )

                // Lưới thông số kỹ thuật
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MetricChip(
                        label = "Sàn ồn (Min)",
                        value = "${m.noiseFloorDb.roundToInt()} dB",
                        modifier = Modifier.weight(1f)
                    )
                    MetricChip(
                        label = "TB (RMS)",
                        value = "${m.rmsDb.roundToInt()} dB",
                        modifier = Modifier.weight(1f)
                    )
                    MetricChip(
                        label = "Đỉnh (Max)",
                        value = "${m.peakDb.roundToInt()} dB",
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MetricChip(
                        label = "SNR",
                        value = "+${m.estimatedSnrDb.roundToInt()} dB",
                        modifier = Modifier.weight(1f)
                    )
                    MetricChip(
                        label = "Vỡ tiếng",
                        value = String.format("%.2f%%", m.clippingPercent),
                        isAlert = hasClipping,
                        modifier = Modifier.weight(1f)
                    )
                    MetricChip(
                        label = "Thời lượng",
                        value = "${m.durationMs} ms",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniWaveformBar(
    bars: FloatArray,
    activeColor: Color,
    mutedColor: Color,
    trimStartRatio: Float? = null,
    trimEndRatio: Float? = null
) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp)
            .clip(RoundedCornerShape(6.dp))
    ) {
        if (bars.isEmpty()) return@Canvas
        val step = size.width / bars.size.toFloat()
        val barWidth = (step * 0.65f).coerceAtLeast(1.5f)
        val midY = size.height / 2f

        for (i in bars.indices) {
            val ratio = i.toFloat() / bars.size.toFloat()
            val insideTrim = if (trimStartRatio != null && trimEndRatio != null) {
                ratio in trimStartRatio..trimEndRatio
            } else {
                true
            }
            val barH = (bars[i] * size.height * 0.9f).coerceAtLeast(3f)
            val x = i * step + (step - barWidth) / 2f
            drawRoundRect(
                color = if (insideTrim) activeColor else mutedColor,
                topLeft = Offset(x, midY - barH / 2f),
                size = Size(barWidth, barH),
                cornerRadius = CornerRadius(2f, 2f)
            )
        }
    }
}

@Composable
private fun MetricChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    isAlert: Boolean = false
) {
    val palette = LocalAppPalette.current
    Surface(
        modifier = modifier,
        color = if (isAlert) palette.errorBg else palette.subtle,
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                fontSize = 10.sp,
                color = if (isAlert) palette.errorText else palette.inkMuted
            )
            Text(
                text = value,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = if (isAlert) palette.errorText else palette.inkPrimary
            )
        }
    }
}

@Composable
private fun SttDiagnosticCard(
    enabled: Boolean,
    isTranscribing: Boolean,
    result: SttDiagnosticResult?,
    isPlayingAi: Boolean,
    onRetryStt: () -> Unit,
    onPlayFullAi: (String) -> Unit
) {
    val palette = LocalAppPalette.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = palette.surface),
        border = BorderStroke(1.dp, palette.border),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Chẩn đoán Speech-to-Text (STT)",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = palette.primary
                )
                OutlinedButton(
                    onClick = onRetryStt,
                    enabled = !isTranscribing,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Thử lại STT", fontSize = 12.sp)
                }
            }

            when {
                !enabled -> {
                    Text(
                        text = "STT đang tắt trong bộ chỉnh bên dưới (bạn vẫn có thể bấm \"Thử lại STT\" để test riêng).",
                        fontSize = 12.sp,
                        color = palette.inkMuted
                    )
                }

                isTranscribing -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text("Đang nhận diện giọng nói (16kHz VAD pipe)...", fontSize = 12.sp, color = palette.inkSecondary)
                    }
                }

                result == null -> {
                    Text("Chưa có kết quả STT.", fontSize = 12.sp, color = palette.inkMuted)
                }

                !result.text.isNullOrBlank() -> {
                    Surface(
                        color = palette.primarySoft,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Nhận diện được (${result.elapsedMs}ms):", fontSize = 11.sp, color = palette.inkSecondary)
                                Text(
                                    text = result.text,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.primary
                                )
                            }
                            OutlinedButton(
                                onClick = { onPlayFullAi(result.text) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Icon(
                                    imageVector = if (isPlayingAi) Icons.Default.Stop else Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(if (isPlayingAi) "Dừng" else "Nghe AI", fontSize = 12.sp)
                            }
                        }
                    }
                }

                else -> {
                    Surface(
                        color = palette.errorBg,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "${result.errorMessage ?: "Không nhận diện được"} (${result.elapsedMs}ms)",
                            fontSize = 12.sp,
                            color = palette.errorText,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TestFloatSlider(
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
            Text(text = valueText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        }
        SafeThumbSlider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange
        )
    }
}

@Composable
private fun AudioTestBottomControls(
    micTriggerMode: MicTriggerMode,
    isRecordingName: Boolean,
    isLiveActive: Boolean,
    micRmsNormalized: Float,
    micDb: Float,
    onStartRecord: () -> Unit,
    onStopRecord: () -> Unit,
    onStartLive: () -> Unit,
    onStopLive: () -> Unit
) {
    val palette = LocalAppPalette.current
    val currentStartRecord by rememberUpdatedState(onStartRecord)
    val currentStopRecord by rememberUpdatedState(onStopRecord)
    val currentStartLive by rememberUpdatedState(onStartLive)
    val currentStopLive by rememberUpdatedState(onStopLive)

    Surface(
        color = palette.surface,
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, palette.border)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isRecordingName || isLiveActive) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LinearProgressIndicator(
                        progress = { micRmsNormalized.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .weight(1f)
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = palette.micActive,
                        trackColor = palette.subtle
                    )
                    Text(
                        text = "${micDb.roundToInt()} dBFS",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.micActive
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Nút 1: Đọc tên bệnh nhân (test)
                val recordModifier = if (micTriggerMode == MicTriggerMode.HOLD_TO_TALK) {
                    Modifier
                        .weight(1f)
                        .height(50.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isRecordingName) palette.micActive else palette.primary)
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onPress = {
                                    currentStartRecord()
                                    try {
                                        awaitRelease()
                                    } finally {
                                        currentStopRecord()
                                    }
                                }
                            )
                        }
                } else {
                    Modifier
                        .weight(1f)
                        .height(50.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isRecordingName) palette.micActive else palette.primary)
                        .clickable {
                            if (isRecordingName) currentStopRecord() else currentStartRecord()
                        }
                }

                Box(modifier = recordModifier, contentAlignment = Alignment.Center) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.RecordVoiceOver,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (isRecordingName) "Đang thu..." else "Đọc tên bệnh nhân",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }

                // Nút 2: Nói trực tiếp (test)
                val liveModifier = if (micTriggerMode == MicTriggerMode.HOLD_TO_TALK) {
                    Modifier
                        .weight(1f)
                        .height(50.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onPress = {
                                    currentStartLive()
                                    try {
                                        awaitRelease()
                                    } finally {
                                        currentStopLive()
                                    }
                                }
                            )
                        }
                } else {
                    Modifier
                        .weight(1f)
                        .height(50.dp)
                }

                if (micTriggerMode == MicTriggerMode.HOLD_TO_TALK) {
                    Surface(
                        modifier = liveModifier,
                        shape = RoundedCornerShape(14.dp),
                        color = if (isLiveActive) palette.micActive else palette.surface,
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isLiveActive) palette.micActive else palette.primary
                        )
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Mic,
                                    contentDescription = null,
                                    tint = if (isLiveActive) Color.White else palette.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (isLiveActive) "Đang phát..." else "Nói trực tiếp",
                                    color = if (isLiveActive) Color.White else palette.primary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                } else {
                    OutlinedButton(
                        onClick = { if (isLiveActive) currentStopLive() else currentStartLive() },
                        modifier = liveModifier,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (isLiveActive) palette.micActive else palette.surface,
                            contentColor = if (isLiveActive) Color.White else palette.primary
                        ),
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isLiveActive) palette.micActive else palette.primary
                        )
                    ) {
                        Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isLiveActive) "Dừng phát" else "Nói trực tiếp",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }
    }
}
