package com.hospital.patientcaller.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hospital.patientcaller.audio.BluetoothAudioDevice
import com.hospital.patientcaller.data.AppSettings
import com.hospital.patientcaller.data.CallStatus
import com.hospital.patientcaller.data.MicTriggerMode
import com.hospital.patientcaller.data.PatientCallRecord
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    appVersionName: String,
    settings: AppSettings,
    connectedBtDevice: BluetoothAudioDevice?,
    isRecordingName: Boolean,
    isLiveIntercomActive: Boolean,
    isPlayingAnnouncement: Boolean,
    micRmsNormalized: Float,
    statusMessage: String?,
    history: List<PatientCallRecord>,
    onOpenSettings: () -> Unit,
    onStartRecordName: () -> Unit,
    onStopRecordName: () -> Unit,
    onStartLiveIntercom: () -> Unit,
    onStopLiveIntercom: () -> Unit,
    onStopPlayback: () -> Unit,
    onReplayCall: (PatientCallRecord) -> Unit,
    onUpdateCallStatus: (String, CallStatus) -> Unit
) {
    val isMicActive = isRecordingName || isLiveIntercomActive
    val isSpeakerActive = isPlayingAnnouncement || isLiveIntercomActive

    Scaffold(
        containerColor = MedicalColors.Background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MedicalColors.Surface,
                    titleContentColor = MedicalColors.SlateText
                ),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            color = if (connectedBtDevice != null) {
                                MedicalColors.SpeakerActiveBg
                            } else {
                                MedicalColors.ErrorBg
                            },
                            shape = CircleShape,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (connectedBtDevice != null) {
                                        Icons.Default.Bluetooth
                                    } else {
                                        Icons.Default.BluetoothDisabled
                                    },
                                    contentDescription = null,
                                    tint = if (connectedBtDevice != null) {
                                        MedicalColors.SpeakerActive
                                    } else {
                                        MedicalColors.ErrorText
                                    },
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Column {
                            Text(
                                text = connectedBtDevice?.name ?: "Chưa kết nối loa Bluetooth",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = MedicalColors.SlateText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val btSubtitle = connectedBtDevice?.let { "Bluetooth ${it.typeLabel} sẵn sàng" }
                                ?: "Phát qua loa mặc định"
                            val versionSuffix = if (appVersionName.isNotBlank()) " • v$appVersionName" else ""
                            Text(
                                text = "$btSubtitle$versionSuffix",
                                fontSize = 11.sp,
                                color = MedicalColors.SlateMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Cài đặt",
                            tint = MedicalColors.SlateDark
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
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StatusIndicatorRow(
                isMicActive = isMicActive,
                isSpeakerActive = isSpeakerActive,
                micRmsNormalized = micRmsNormalized
            )

            // Thanh trạng thái cố định chiều cao 40.dp — tuyệt đối không gây layout shift
            FixedStatusBanner(
                statusMessage = statusMessage,
                triggerMode = settings.micTriggerMode
            )

            PrimaryControlsCard(
                triggerMode = settings.micTriggerMode,
                isRecordingName = isRecordingName,
                isLiveIntercomActive = isLiveIntercomActive,
                isPlayingAnnouncement = isPlayingAnnouncement,
                onStartRecordName = onStartRecordName,
                onStopRecordName = onStopRecordName,
                onStartLiveIntercom = onStartLiveIntercom,
                onStopLiveIntercom = onStopLiveIntercom,
                onStopPlayback = onStopPlayback
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Lịch sử gọi gần nhất",
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = MedicalColors.SlateText
                )
                Surface(
                    color = MedicalColors.SurfaceMuted,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = "${history.size}/${settings.maxHistoryCount}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MedicalColors.SlateMuted,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
            }

            if (history.isEmpty()) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    colors = CardDefaults.cardColors(containerColor = MedicalColors.Surface),
                    border = BorderStroke(1.dp, MedicalColors.Border),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.RecordVoiceOver,
                                contentDescription = null,
                                tint = MedicalColors.SlateMuted.copy(alpha = 0.45f),
                                modifier = Modifier.size(36.dp)
                            )
                            Text(
                                text = "Chưa có lượt gọi nào trong ca này",
                                color = MedicalColors.SlateMuted,
                                fontSize = 14.sp
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 12.dp)
                ) {
                    items(history, key = { it.id }) { record ->
                        PatientHistoryCard(
                            record = record,
                            onReplay = { onReplayCall(record) },
                            onStatusChange = { status -> onUpdateCallStatus(record.id, status) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FixedStatusBanner(
    statusMessage: String?,
    triggerMode: MicTriggerMode
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
    ) {
        AnimatedContent(
            targetState = statusMessage,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(180)) },
            label = "statusBanner"
        ) { msg ->
            if (!msg.isNullOrBlank()) {
                Surface(
                    color = MedicalColors.WarnBg,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MedicalColors.WarnText.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxSize()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.WarningAmber,
                            contentDescription = null,
                            tint = MedicalColors.WarnText,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = msg,
                            color = MedicalColors.WarnText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            } else {
                Surface(
                    color = MedicalColors.SurfaceMuted,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircleOutline,
                            contentDescription = null,
                            tint = MedicalColors.TealPrimary,
                            modifier = Modifier.size(17.dp)
                        )
                        Text(
                            text = if (triggerMode == MicTriggerMode.HOLD_TO_TALK) {
                                "Hệ thống sẵn sàng • Nhấn giữ để thu, buông để phát"
                            } else {
                                "Hệ thống sẵn sàng • Chạm để bật hoặc tắt micro"
                            },
                            color = MedicalColors.SlateMuted,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusIndicatorRow(
    isMicActive: Boolean,
    isSpeakerActive: Boolean,
    micRmsNormalized: Float
) {
    val micColor by animateColorAsState(
        targetValue = if (isMicActive) MedicalColors.MicActive else MedicalColors.SlateMuted,
        label = "micColor"
    )
    val speakerColor by animateColorAsState(
        targetValue = if (isSpeakerActive) MedicalColors.SpeakerActive else MedicalColors.SlateMuted,
        label = "speakerColor"
    )
    val micRingScale by animateFloatAsState(
        targetValue = if (isMicActive) 1.0f + (micRmsNormalized * 0.45f) else 1.0f,
        label = "micRingScale"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "speakerWave")
    val speakerPulse by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(550),
            repeatMode = RepeatMode.Reverse
        ),
        label = "speakerPulse"
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Card(
            modifier = Modifier.weight(1f),
            colors = CardDefaults.cardColors(
                containerColor = if (isMicActive) MedicalColors.MicActiveBg else MedicalColors.Surface
            ),
            border = BorderStroke(
                1.dp,
                if (isMicActive) MedicalColors.MicActive.copy(alpha = 0.4f) else MedicalColors.Border
            ),
            shape = RoundedCornerShape(14.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (isMicActive) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .scale(micRingScale)
                                .clip(CircleShape)
                                .background(micColor.copy(alpha = 0.22f))
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(micColor),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = "Micro",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Column {
                    Text(
                        text = if (isMicActive) "ĐANG THU ÂM" else "Micro chờ",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = if (isMicActive) micColor else MedicalColors.SlateText
                    )
                    Text(
                        text = if (isMicActive) "Đang nhận giọng" else "Sẵn sàng",
                        fontSize = 11.sp,
                        color = MedicalColors.SlateMuted
                    )
                }
            }
        }

        Card(
            modifier = Modifier.weight(1f),
            colors = CardDefaults.cardColors(
                containerColor = if (isSpeakerActive) MedicalColors.SpeakerActiveBg else MedicalColors.Surface
            ),
            border = BorderStroke(
                1.dp,
                if (isSpeakerActive) MedicalColors.SpeakerActive.copy(alpha = 0.4f) else MedicalColors.Border
            ),
            shape = RoundedCornerShape(14.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (isSpeakerActive) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .scale(speakerPulse)
                                .clip(CircleShape)
                                .background(speakerColor.copy(alpha = 0.22f))
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(speakerColor),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "Loa Bluetooth",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Column {
                    Text(
                        text = if (isSpeakerActive) "ĐANG PHÁT LOA" else "Loa chờ",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = if (isSpeakerActive) speakerColor else MedicalColors.SlateText
                    )
                    Text(
                        text = if (isSpeakerActive) "Đang phát ra loa" else "Im lặng",
                        fontSize = 11.sp,
                        color = MedicalColors.SlateMuted
                    )
                }
            }
        }
    }
}

@Composable
private fun PrimaryControlsCard(
    triggerMode: MicTriggerMode,
    isRecordingName: Boolean,
    isLiveIntercomActive: Boolean,
    isPlayingAnnouncement: Boolean,
    onStartRecordName: () -> Unit,
    onStopRecordName: () -> Unit,
    onStartLiveIntercom: () -> Unit,
    onStopLiveIntercom: () -> Unit,
    onStopPlayback: () -> Unit
) {
    val currentIsRecording by rememberUpdatedState(isRecordingName)
    val currentStartRecord by rememberUpdatedState(onStartRecordName)
    val currentStopRecord by rememberUpdatedState(onStopRecordName)

    val currentIsLive by rememberUpdatedState(isLiveIntercomActive)
    val currentStartLive by rememberUpdatedState(onStartLiveIntercom)
    val currentStopLive by rememberUpdatedState(onStopLiveIntercom)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val recordBgColor by animateColorAsState(
            targetValue = if (isRecordingName) MedicalColors.MicActive else MedicalColors.TealPrimary,
            label = "recordBg"
        )
        val recordScale by animateFloatAsState(
            targetValue = if (isRecordingName) 0.985f else 1.0f,
            label = "recordScale"
        )

        // Chỉ key theo triggerMode để tránh hủy coroutine đang nhấn giữ khi state thay đổi
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(82.dp)
                .scale(recordScale)
                .clip(RoundedCornerShape(16.dp))
                .background(recordBgColor)
                .pointerInput(triggerMode) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        if (triggerMode == MicTriggerMode.HOLD_TO_TALK) {
                            currentStartRecord()
                            waitForUpOrCancellation()
                            currentStopRecord()
                        } else {
                            val up = waitForUpOrCancellation()
                            if (up != null) {
                                if (currentIsRecording) currentStopRecord() else currentStartRecord()
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(horizontal = 16.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.RecordVoiceOver,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(30.dp)
                )
                Column {
                    Text(
                        text = if (isRecordingName) "Đang nghe tên bệnh nhân..." else "Đọc tên bệnh nhân",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (triggerMode == MicTriggerMode.HOLD_TO_TALK) {
                            if (isRecordingName) "Buông tay để ghép câu & phát loa" else "Nhấn giữ để đọc tên, buông để phát"
                        } else {
                            if (isRecordingName) "Chạm lần nữa để dừng & phát" else "Chạm để bắt đầu đọc tên"
                        },
                        color = Color.White.copy(alpha = 0.88f),
                        fontSize = 12.sp
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val liveBgColor by animateColorAsState(
                targetValue = if (isLiveIntercomActive) MedicalColors.MicActive else MedicalColors.SlateDark,
                label = "liveBg"
            )
            val liveScale by animateFloatAsState(
                targetValue = if (isLiveIntercomActive) 0.985f else 1.0f,
                label = "liveScale"
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(54.dp)
                    .scale(liveScale)
                    .clip(RoundedCornerShape(14.dp))
                    .background(liveBgColor)
                    .pointerInput(triggerMode) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            if (triggerMode == MicTriggerMode.HOLD_TO_TALK) {
                                currentStartLive()
                                waitForUpOrCancellation()
                                currentStopLive()
                            } else {
                                val up = waitForUpOrCancellation()
                                if (up != null) {
                                    if (currentIsLive) currentStopLive() else currentStartLive()
                                }
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = if (isLiveIntercomActive) "Đang nói trực tiếp..." else "Nói trực tiếp",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp
                    )
                }
            }

            if (isPlayingAnnouncement) {
                Button(
                    onClick = onStopPlayback,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MedicalColors.ErrorBg,
                        contentColor = MedicalColors.ErrorText
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.height(54.dp)
                ) {
                    Icon(imageVector = Icons.Default.Stop, contentDescription = "Dừng phát")
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Dừng", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun PatientHistoryCard(
    record: PatientCallRecord,
    onReplay: () -> Unit,
    onStatusChange: (CallStatus) -> Unit
) {
    val timeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    val timeText = remember(record.timestampMs) { timeFormat.format(Date(record.timestampMs)) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MedicalColors.Surface),
        border = BorderStroke(1.dp, MedicalColors.Border),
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
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = record.label,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = MedicalColors.SlateText
                    )
                    Text(
                        text = "Lúc $timeText • Đã gọi ${record.callCount} lần",
                        fontSize = 12.sp,
                        color = MedicalColors.SlateMuted
                    )
                }

                OutlinedButton(
                    onClick = onReplay,
                    border = BorderStroke(1.dp, MedicalColors.TealPrimary),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Replay,
                        contentDescription = null,
                        tint = MedicalColors.TealPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Gọi lại",
                        fontSize = 13.sp,
                        color = MedicalColors.TealPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CallStatus.entries.forEach { status ->
                    FilterChip(
                        selected = record.status == status,
                        onClick = { onStatusChange(status) },
                        label = { Text(status.label, fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MedicalColors.TealContainer,
                            selectedLabelColor = MedicalColors.OnTealContainer
                        )
                    )
                }
            }
        }
    }
}
