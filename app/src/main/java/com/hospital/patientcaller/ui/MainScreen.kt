package com.hospital.patientcaller.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
    settings: AppSettings,
    connectedBtDevice: BluetoothAudioDevice?,
    isShiftServiceRunning: Boolean,
    isRecordingName: Boolean,
    isLiveIntercomActive: Boolean,
    isPlayingAnnouncement: Boolean,
    micRmsNormalized: Float,
    statusMessage: String?,
    history: List<PatientCallRecord>,
    onToggleShiftService: (Boolean) -> Unit,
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
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                ),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (connectedBtDevice != null) {
                                Icons.Default.Bluetooth
                            } else {
                                Icons.Default.BluetoothDisabled
                            },
                            contentDescription = null,
                            tint = if (connectedBtDevice != null) Color(0xFF1565C0) else Color(0xFFC62828)
                        )
                        Column {
                            Text(
                                text = connectedBtDevice?.name ?: "Chưa kết nối loa Bluetooth",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = connectedBtDevice?.let { "Bluetooth ${it.typeLabel} sẵn sàng" }
                                    ?: "Phát qua loa mặc định",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                            )
                        }
                    }
                },
                actions = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(end = 4.dp)
                    ) {
                        Text(text = "Trực ca", fontSize = 12.sp)
                        Spacer(modifier = Modifier.width(4.dp))
                        Switch(
                            checked = isShiftServiceRunning,
                            onCheckedChange = onToggleShiftService
                        )
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Cài đặt"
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Cụm Indicator trạng thái trực quan (Mic & Loa)
            StatusIndicatorRow(
                isMicActive = isMicActive,
                isSpeakerActive = isSpeakerActive,
                micRmsNormalized = micRmsNormalized
            )

            if (!statusMessage.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = statusMessage,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            // Khu vực điều khiển chính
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

            // Danh sách N bệnh nhân gần nhất
            Text(
                text = "Bệnh nhân gần nhất (${history.size}/${settings.maxHistoryCount})",
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp
            )

            if (history.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Chưa có lượt gọi nào trong ca này",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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
private fun StatusIndicatorRow(
    isMicActive: Boolean,
    isSpeakerActive: Boolean,
    micRmsNormalized: Float
) {
    val micColor by animateColorAsState(
        targetValue = if (isMicActive) Color(0xFFD32F2F) else Color(0xFF78909C),
        label = "micColor"
    )
    val speakerColor by animateColorAsState(
        targetValue = if (isSpeakerActive) Color(0xFF1976D2) else Color(0xFF78909C),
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
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Indicator Mic
        Card(
            modifier = Modifier.weight(1f),
            colors = CardDefaults.cardColors(
                containerColor = if (isMicActive) Color(0xFFFFEBEE) else MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (isMicActive) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .scale(micRingScale)
                                .clip(CircleShape)
                                .background(micColor.copy(alpha = 0.25f))
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(micColor),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = "Micro",
                            tint = Color.White
                        )
                    }
                }
                Column {
                    Text(
                        text = if (isMicActive) "ĐANG THU ÂM" else "Micro chờ",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = micColor
                    )
                    Text(
                        text = if (isMicActive) "Đang nhận giọng" else "Sẵn sàng",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Indicator Loa
        Card(
            modifier = Modifier.weight(1f),
            colors = CardDefaults.cardColors(
                containerColor = if (isSpeakerActive) Color(0xFFE3F2FD) else MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (isSpeakerActive) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .scale(speakerPulse)
                                .clip(CircleShape)
                                .background(speakerColor.copy(alpha = 0.25f))
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(speakerColor),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "Loa Bluetooth",
                            tint = Color.White
                        )
                    }
                }
                Column {
                    Text(
                        text = if (isSpeakerActive) "ĐANG PHÁT LOA" else "Loa chờ",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = speakerColor
                    )
                    Text(
                        text = if (isSpeakerActive) "Đang phát ra loa" else "Im lặng",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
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
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Nút lớn: Đọc tên bệnh nhân (Hybrid Splicing)
        val recordBgColor = if (isRecordingName) Color(0xFFD32F2F) else Color(0xFF1565C0)
        val recordModifier = Modifier
            .fillMaxWidth()
            .height(78.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(recordBgColor)
            .pointerInput(triggerMode, isRecordingName) {
                if (triggerMode == MicTriggerMode.HOLD_TO_TALK) {
                    detectTapGestures(
                        onPress = {
                            onStartRecordName()
                            try {
                                awaitRelease()
                            } finally {
                                onStopRecordName()
                            }
                        }
                    )
                } else {
                    detectTapGestures(
                        onTap = {
                            if (isRecordingName) onStopRecordName() else onStartRecordName()
                        }
                    )
                }
            }

        Box(
            modifier = recordModifier,
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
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
                            "Nhấn giữ để đọc tên, thả ra để ghép câu gọi"
                        } else {
                            if (isRecordingName) "Chạm lần nữa để phát" else "Chạm để bắt đầu đọc tên"
                        },
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 12.sp
                    )
                }
            }
        }

        // Hàng nút phụ: Nói trực tiếp + Dừng phát (nếu đang phát)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val liveBgColor = if (isLiveIntercomActive) Color(0xFFD32F2F) else Color(0xFF2E7D32)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(54.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(liveBgColor)
                    .pointerInput(triggerMode, isLiveIntercomActive) {
                        if (triggerMode == MicTriggerMode.HOLD_TO_TALK) {
                            detectTapGestures(
                                onPress = {
                                    onStartLiveIntercom()
                                    try {
                                        awaitRelease()
                                    } finally {
                                        onStopLiveIntercom()
                                    }
                                }
                            )
                        } else {
                            detectTapGestures(
                                onTap = {
                                    if (isLiveIntercomActive) onStopLiveIntercom() else onStartLiveIntercom()
                                }
                            )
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
                        tint = Color.White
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
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF455A64)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.height(54.dp)
                ) {
                    Icon(imageVector = Icons.Default.Stop, contentDescription = "Dừng phát")
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Dừng")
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
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(12.dp)
            ),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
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
                        fontSize = 15.sp
                    )
                    Text(
                        text = "Lúc $timeText • Đã gọi ${record.callCount} lần",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedButton(
                    onClick = onReplay,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Replay,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Gọi lại", fontSize = 13.sp)
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CallStatus.entries.forEach { status ->
                    FilterChip(
                        selected = record.status == status,
                        onClick = { onStatusChange(status) },
                        label = { Text(status.label, fontSize = 12.sp) }
                    )
                }
            }
        }
    }
}
