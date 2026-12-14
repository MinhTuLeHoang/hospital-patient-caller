package com.hospital.patientcaller.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.zIndex
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.hospital.patientcaller.audio.BluetoothAudioDevice
import com.hospital.patientcaller.audio.HybridAnnouncerEngine.BatchPatientDraftItem
import com.hospital.patientcaller.audio.HybridAnnouncerEngine.PendingAnnouncementPreview
import com.hospital.patientcaller.data.AppSettings
import com.hospital.patientcaller.data.AppThemeId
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
    bluetoothDevices: List<BluetoothAudioDevice>,
    isRecordingName: Boolean,
    isLiveIntercomActive: Boolean,
    isPlayingAnnouncement: Boolean,
    activePlayingId: String?,
    queuedIds: Set<String>,
    pendingPreview: PendingAnnouncementPreview?,
    pendingBatchPreview: List<BatchPatientDraftItem>,
    batchSplitCount: Int,
    micRmsNormalized: Float,
    statusMessage: String?,
    history: List<PatientCallRecord>,
    onApproveAiPreview: (String) -> Unit,
    onRejectAiPreview: () -> Unit,
    onPauseAiPreviewCountdown: () -> Unit,
    onApproveBatchPreview: (List<BatchPatientDraftItem>) -> Unit,
    onCancelBatchPreview: () -> Unit,
    onMarkNextPatient: () -> Unit,
    onSelectBluetoothDevice: (String) -> Unit,
    onRefreshBluetooth: () -> Unit,
    onOpenBluetoothSystemSettings: () -> Unit,
    onOpenSettings: () -> Unit,
    onCycleRoom: () -> Unit,
    onStartRecordName: () -> Unit,
    onStopRecordName: () -> Unit,
    onCancelRecordName: () -> Unit,
    onStartLiveIntercom: () -> Unit,
    onStopLiveIntercom: () -> Unit,
    onStopPlayback: () -> Unit,
    onReplayCall: (PatientCallRecord) -> Unit,
    onUpdateCallStatus: (String, CallStatus) -> Unit,
    onDeleteRecord: (PatientCallRecord) -> Unit,
    onClearAllHistory: () -> Unit,
    onExportDebug: (PatientCallRecord) -> Unit
) {
    val palette = LocalAppPalette.current
    val isMicActive = isRecordingName || isLiveIntercomActive
    val isSpeakerActive = isPlayingAnnouncement || isLiveIntercomActive
    var showBluetoothDialog by remember { mutableStateOf(false) }
    var showClearAllDialog by remember { mutableStateOf(false) }
    val historyListState = rememberLazyListState()

    val topRecordId = history.firstOrNull()?.id
    LaunchedEffect(topRecordId) {
        if (topRecordId != null) {
            historyListState.animateScrollToItem(0)
        }
    }

    val topBarBg = if (connectedBtDevice == null) {
        palette.warnBg.copy(alpha = 0.92f)
    } else {
        palette.surface.copy(alpha = 0.92f)
    }

    ThemedPatternBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = topBarBg,
                        titleContentColor = palette.inkPrimary
                    ),
                    title = {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    onRefreshBluetooth()
                                    showBluetoothDialog = true
                                }
                                .padding(vertical = 4.dp, horizontal = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                color = if (connectedBtDevice != null) {
                                    palette.speakerActiveBg
                                } else {
                                    palette.warnText.copy(alpha = 0.14f)
                                },
                                shape = CircleShape,
                                modifier = Modifier.size(32.dp)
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
                                            palette.speakerActive
                                        } else {
                                            palette.warnText
                                        },
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(0.dp)
                            ) {
                                Text(
                                    text = connectedBtDevice?.name ?: "Chưa kết nối loa Bluetooth",
                                    fontSize = 14.sp,
                                    lineHeight = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (connectedBtDevice != null) palette.inkPrimary else palette.warnText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val btSubtitle = connectedBtDevice?.let { "Bluetooth ${it.typeLabel}" }
                                    ?: "Phát loa máy"
                                val versionSuffix = if (appVersionName.isNotBlank()) " • v$appVersionName" else ""
                                Text(
                                    text = "$btSubtitle$versionSuffix",
                                    fontSize = 11.sp,
                                    lineHeight = 13.sp,
                                    color = if (connectedBtDevice != null) palette.inkMuted else palette.warnText.copy(alpha = 0.85f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (connectedBtDevice == null) {
                                Surface(
                                    color = palette.warnText,
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Kết nối",
                                            color = Color.White,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            } else {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = "Chọn loa Bluetooth",
                                    tint = palette.inkMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = onOpenSettings) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = "Cài đặt",
                                tint = palette.inkSecondary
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
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // 1. Cụm indicator gọn (non-clickable, nhìn liếc mắt biết ngay trạng thái)
                CompactStatusStrip(
                    isMicActive = isMicActive,
                    isSpeakerActive = isSpeakerActive,
                    micRmsNormalized = micRmsNormalized
                )

                // 2. Khe cảnh báo cố định chiều cao 32.dp (chỉ hiện khi có lỗi/cảnh báo -> 0 layout shift)
                ReservedAlertSlot(statusMessage = statusMessage)

                // 3. Thân giữa: Danh sách lịch sử bệnh nhân
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Lịch sử gọi gần nhất",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = palette.inkPrimary
                        )
                        if (history.isNotEmpty()) {
                            IconButton(
                                onClick = { showClearAllDialog = true },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteSweep,
                                    contentDescription = "Xóa toàn bộ lịch sử",
                                    tint = palette.inkMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                    Surface(
                        color = palette.subtle,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = "${history.size}/${settings.maxHistoryCount}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.inkSecondary,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp)
                        )
                    }
                }

                if (history.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.RecordVoiceOver,
                                contentDescription = null,
                                tint = palette.inkMuted.copy(alpha = 0.4f),
                                modifier = Modifier.size(34.dp)
                            )
                            Text(
                                text = "Chưa có lượt gọi nào trong ca này",
                                color = palette.inkMuted,
                                fontSize = 13.sp
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        state = historyListState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 2.dp)
                    ) {
                        items(history, key = { it.id }) { record ->
                            val isPlaying = activePlayingId == record.id
                            SwipeableHistoryItem(
                                modifier = Modifier.animateItem(),
                                canSwipe = !isPlaying,
                                onDelete = { onDeleteRecord(record) }
                            ) {
                                PatientHistoryCard(
                                    record = record,
                                    isCurrentlyPlaying = isPlaying,
                                    isQueued = queuedIds.contains(record.id),
                                    onReplay = { onReplayCall(record) },
                                    onStatusChange = { status -> onUpdateCallStatus(record.id, status) },
                                    onExportDebug = { onExportDebug(record) }
                                )
                            }
                        }
                    }
                }

                // 4. Vùng ngón cái (Thumb Zone) ở đáy màn hình: Preview câu + Nút phụ + Nút gọi chính
                TemplatePreviewChip(
                    settings = settings,
                    onCycleRoom = onCycleRoom,
                    onClick = onOpenSettings
                )

                ThumbZoneControls(
                    triggerMode = settings.micTriggerMode,
                    swapActionZones = settings.swapRecordActionZones,
                    isUsingPhoneSpeaker = connectedBtDevice == null,
                    isRecordingName = isRecordingName,
                    batchSplitCount = batchSplitCount,
                    isLiveIntercomActive = isLiveIntercomActive,
                    isPlayingAnnouncement = isPlayingAnnouncement,
                    onStartRecordName = onStartRecordName,
                    onStopRecordName = onStopRecordName,
                    onCancelRecordName = onCancelRecordName,
                    onMarkNextPatient = onMarkNextPatient,
                    onStartLiveIntercom = onStartLiveIntercom,
                    onStopLiveIntercom = onStopLiveIntercom,
                    onStopPlayback = onStopPlayback
                )
            }
        }
    }

    if (showBluetoothDialog) {
        AlertDialog(
            onDismissRequest = { showBluetoothDialog = false },
            containerColor = palette.surface,
            title = {
                Text(
                    "Loa Bluetooth phát thông báo",
                    fontWeight = FontWeight.Bold,
                    color = palette.inkPrimary,
                    fontSize = 17.sp
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (bluetoothDevices.isEmpty()) {
                        Text(
                            text = "Hiện chưa có loa Bluetooth A2DP/BLE nào đang kết nối với điện thoại.",
                            fontSize = 13.sp,
                            color = palette.inkSecondary
                        )
                    } else {
                        bluetoothDevices.forEach { device ->
                            val isSelected = connectedBtDevice?.address == device.address
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSelected) palette.primarySoft else palette.subtle,
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) palette.primary else palette.border
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onSelectBluetoothDevice(device.address)
                                        showBluetoothDialog = false
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = device.name,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 14.sp,
                                            color = palette.inkPrimary
                                        )
                                        Text(
                                            text = "Bluetooth ${device.typeLabel}",
                                            fontSize = 11.sp,
                                            color = palette.inkMuted
                                        )
                                    }
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = null,
                                            tint = palette.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    onRefreshBluetooth()
                }) {
                    Text("Quét lại")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showBluetoothDialog = false
                    onOpenBluetoothSystemSettings()
                }) {
                    Text("Mở Bluetooth máy")
                }
            }
        )
    }

    if (pendingPreview != null) {
        var editedName by remember(pendingPreview.callId) {
            mutableStateOf(pendingPreview.recognizedName)
        }
        AlertDialog(
            onDismissRequest = onRejectAiPreview,
            containerColor = palette.surface,
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Xác nhận đọc bằng AI",
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = palette.inkPrimary
                    )
                    Surface(
                        color = if (pendingPreview.isPaused) palette.subtle else palette.primarySoft,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = if (pendingPreview.isPaused) "Đã tạm dừng" else "${pendingPreview.remainingSeconds}s",
                            color = if (pendingPreview.isPaused) palette.inkMuted else palette.primary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = editedName,
                        onValueChange = {
                            editedName = it
                            onPauseAiPreviewCountdown()
                        },
                        label = { Text("Tên nhận diện được (chạm để sửa)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = { onApproveAiPreview(editedName) }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { focusState ->
                                if (focusState.isFocused) {
                                    onPauseAiPreviewCountdown()
                                }
                            }
                    )
                    Surface(
                        color = palette.subtle,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "\"${settings.prefixText} ${editedName.ifBlank { pendingPreview.recognizedName }} ${settings.effectiveSuffixText()}\"",
                            fontSize = 13.sp,
                            color = palette.inkSecondary,
                            modifier = Modifier.padding(10.dp)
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
                        onClick = onRejectAiPreview,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, palette.border),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "Dùng giọng thu",
                            color = palette.inkSecondary,
                            fontSize = 13.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Button(
                        onClick = { onApproveAiPreview(editedName) },
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = if (pendingPreview.isPaused) {
                                "Đọc bằng AI"
                            } else {
                                "Đọc bằng AI (${pendingPreview.remainingSeconds}s)"
                            },
                            color = Color.White,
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

    if (pendingBatchPreview.isNotEmpty()) {
        val editableItems = remember(pendingBatchPreview) {
            mutableStateListOf<BatchPatientDraftItem>().apply { addAll(pendingBatchPreview) }
        }
        AlertDialog(
            onDismissRequest = onCancelBatchPreview,
            containerColor = palette.surface,
            title = {
                Text(
                    text = "Xác nhận gọi ${editableItems.size} bệnh nhân",
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = palette.inkPrimary
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    editableItems.forEachIndexed { idx, item ->
                        Surface(
                            color = palette.subtle,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, palette.border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Bệnh nhân #${idx + 1}",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = palette.primary
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        FilterChip(
                                            selected = item.useAiVoice && item.recognizedName.isNotBlank(),
                                            enabled = item.recognizedName.isNotBlank(),
                                            onClick = {
                                                editableItems[idx] = item.copy(useAiVoice = !item.useAiVoice)
                                            },
                                            label = {
                                                Text(
                                                    text = if (item.useAiVoice && item.recognizedName.isNotBlank()) "Đọc AI" else "Giọng thu",
                                                    fontSize = 11.sp
                                                )
                                            }
                                        )
                                        if (editableItems.size > 1) {
                                            IconButton(
                                                onClick = { editableItems.removeAt(idx) },
                                                modifier = Modifier.size(26.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.DeleteOutline,
                                                    contentDescription = "Bỏ qua",
                                                    tint = palette.inkMuted,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (settings.roomPresets.isNotEmpty()) {
                                        val roomIdx = item.roomIndex.coerceIn(0, settings.roomPresets.lastIndex)
                                        val activeRoom = settings.roomPresets[roomIdx]
                                        Surface(
                                            shape = CircleShape,
                                            color = palette.primarySoft,
                                            border = BorderStroke(1.dp, palette.primary),
                                            modifier = Modifier
                                                .size(30.dp)
                                                .clip(CircleShape)
                                                .clickable {
                                                    val nextRoomIdx = (roomIdx + 1) % settings.roomPresets.size
                                                    editableItems[idx] = item.copy(roomIndex = nextRoomIdx)
                                                }
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    text = activeRoom.label,
                                                    color = palette.primary,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = if (activeRoom.label.length >= 3) 9.sp else 12.sp,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }
                                    OutlinedTextField(
                                        value = item.recognizedName,
                                        onValueChange = { newText ->
                                            editableItems[idx] = item.copy(
                                                recognizedName = newText,
                                                useAiVoice = newText.isNotBlank() && (item.useAiVoice || settings.enableAiFullRead)
                                            )
                                        },
                                        placeholder = { Text(item.defaultLabel, fontSize = 13.sp) },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onCancelBatchPreview,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, palette.border),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "Hủy bỏ",
                            color = palette.inkSecondary,
                            fontSize = 13.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Button(
                        onClick = { onApproveBatchPreview(editableItems.toList()) },
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "Gọi tất cả (${editableItems.size})",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        )
    }

    if (showClearAllDialog) {
        AlertDialog(
            onDismissRequest = { showClearAllDialog = false },
            containerColor = palette.surface,
            title = {
                Text(
                    text = "Xóa toàn bộ lịch sử?",
                    fontWeight = FontWeight.Bold,
                    color = palette.inkPrimary
                )
            },
            text = {
                Text(
                    text = "Toàn bộ ${history.size} lượt gọi và file ghi âm đã lưu sẽ bị xóa.",
                    fontSize = 14.sp,
                    color = palette.inkSecondary
                )
            },
            dismissButton = {
                TextButton(onClick = { showClearAllDialog = false }) {
                    Text("Hủy", color = palette.inkSecondary)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearAllDialog = false
                        onClearAllHistory()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.micActive,
                        contentColor = Color.White
                    )
                ) {
                    Text("Xóa tất cả", fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableHistoryItem(
    modifier: Modifier = Modifier,
    canSwipe: Boolean,
    onDelete: () -> Unit,
    content: @Composable () -> Unit
) {
    val palette = LocalAppPalette.current
    val currentOnDelete by rememberUpdatedState(onDelete)
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart && canSwipe) {
                currentOnDelete()
                true
            } else {
                false
            }
        }
    )

    SwipeToDismissBox(
        state = dismissState,
        modifier = modifier,
        enableDismissFromStartToEnd = false,
        enableDismissFromEndToStart = canSwipe,
        backgroundContent = {
            if (dismissState.dismissDirection == SwipeToDismissBoxValue.EndToStart) {
                val isTriggered = dismissState.targetValue == SwipeToDismissBoxValue.EndToStart
                val bgColor by animateColorAsState(
                    targetValue = if (isTriggered) palette.micActive else palette.errorBg,
                    label = "swipeDeleteBg"
                )
                val contentColor by animateColorAsState(
                    targetValue = if (isTriggered) Color.White else palette.errorText,
                    label = "swipeDeleteContent"
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(14.dp))
                        .background(bgColor)
                        .padding(horizontal = 20.dp),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Xóa",
                            tint = contentColor,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Xóa",
                            color = contentColor,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }
                }
            }
        },
        content = { content() }
    )
}

/**
 * Thanh hiển thị trạng thái Micro & Loa dạng flat/non-clickable (không viền nút bấm).
 */
@Composable
private fun CompactStatusStrip(
    isMicActive: Boolean,
    isSpeakerActive: Boolean,
    micRmsNormalized: Float
) {
    val palette = LocalAppPalette.current
    val micColor by animateColorAsState(
        targetValue = if (isMicActive) palette.micActive else palette.inkMuted,
        label = "micColor"
    )
    val speakerColor by animateColorAsState(
        targetValue = if (isSpeakerActive) palette.speakerActive else palette.inkMuted,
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
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(palette.subtle.copy(alpha = 0.78f))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Trạng thái Micro
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (isMicActive) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .scale(micRingScale)
                            .clip(CircleShape)
                            .background(micColor.copy(alpha = 0.25f))
                    )
                }
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(micColor),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
            Text(
                text = if (isMicActive) "Mic đang thu" else "Mic chờ",
                fontSize = 13.sp,
                fontWeight = if (isMicActive) FontWeight.Bold else FontWeight.Medium,
                color = if (isMicActive) micColor else palette.inkSecondary
            )
        }

        Box(
            modifier = Modifier
                .width(1.dp)
                .height(22.dp)
                .background(palette.border)
        )

        // Trạng thái Loa
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = if (isSpeakerActive) "Loa đang phát" else "Loa im lặng",
                fontSize = 13.sp,
                fontWeight = if (isSpeakerActive) FontWeight.Bold else FontWeight.Medium,
                color = if (isSpeakerActive) speakerColor else palette.inkSecondary
            )
            Box(contentAlignment = Alignment.Center) {
                if (isSpeakerActive) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .scale(speakerPulse)
                            .clip(CircleShape)
                            .background(speakerColor.copy(alpha = 0.25f))
                    )
                }
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(speakerColor),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}

/**
 * Khe cố định 32.dp: chỉ hiện thông báo khi có cảnh báo/lỗi, tuyệt đối không làm giật layout.
 */
@Composable
private fun ReservedAlertSlot(statusMessage: String?) {
    val palette = LocalAppPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(32.dp),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = statusMessage,
            transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(150)) },
            label = "alertSlot"
        ) { msg ->
            if (!msg.isNullOrBlank()) {
                Surface(
                    color = palette.warnBg,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, palette.warnText.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxSize()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.WarningAmber,
                            contentDescription = null,
                            tint = palette.warnText,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = msg,
                            color = palette.warnText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            } else {
                Spacer(modifier = Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
private fun TemplatePreviewChip(
    settings: AppSettings,
    onCycleRoom: () -> Unit,
    onClick: () -> Unit
) {
    val palette = LocalAppPalette.current
    val activeRoom = settings.activeRoomOrNull()
    val effectiveSuffix = settings.effectiveSuffixText()

    Surface(
        color = palette.surface.copy(alpha = 0.88f),
        border = BorderStroke(1.dp, palette.border),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (activeRoom != null) {
                Surface(
                    color = palette.primarySoft,
                    border = BorderStroke(1.dp, palette.primary),
                    shape = CircleShape,
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onCycleRoom)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = activeRoom.label,
                            fontSize = if (activeRoom.label.length >= 3) 9.sp else 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.primary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
            Text(
                text = buildAnnotatedString {
                    append("\"${settings.prefixText} ")
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = palette.primary)) {
                        append("[Tên]")
                    }
                    if (effectiveSuffix.isNotEmpty()) {
                        append(" $effectiveSuffix")
                    }
                    append("\" (×${settings.repeatCount})")
                },
                fontSize = 12.sp,
                color = palette.inkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.Default.Edit,
                contentDescription = "Sửa câu mẫu",
                tint = palette.inkMuted,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

@Composable
private fun ThumbZoneControls(
    triggerMode: MicTriggerMode,
    swapActionZones: Boolean,
    isUsingPhoneSpeaker: Boolean,
    isRecordingName: Boolean,
    batchSplitCount: Int,
    isLiveIntercomActive: Boolean,
    isPlayingAnnouncement: Boolean,
    onStartRecordName: () -> Unit,
    onStopRecordName: () -> Unit,
    onCancelRecordName: () -> Unit,
    onMarkNextPatient: () -> Unit,
    onStartLiveIntercom: () -> Unit,
    onStopLiveIntercom: () -> Unit,
    onStopPlayback: () -> Unit
) {
    val palette = LocalAppPalette.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val hitSlopPx = with(density) { 8.dp.toPx() }

    val currentIsRecording by rememberUpdatedState(isRecordingName)
    val currentStartRecord by rememberUpdatedState(onStartRecordName)
    val currentStopRecord by rememberUpdatedState(onStopRecordName)
    val currentCancelRecord by rememberUpdatedState(onCancelRecordName)
    val currentMarkNextPatient by rememberUpdatedState(onMarkNextPatient)

    val currentIsLive by rememberUpdatedState(isLiveIntercomActive)
    val currentStartLive by rememberUpdatedState(onStartLiveIntercom)
    val currentStopLive by rememberUpdatedState(onStopLiveIntercom)

    var isHoveringCancel by remember { mutableStateOf(false) }
    var isHoveringSaveNext by remember { mutableStateOf(false) }
    var justSavedSplit by remember { mutableStateOf(false) }
    var buttonPosInWindow by remember { mutableStateOf(Offset.Zero) }
    var trashBoundsInWindow by remember { mutableStateOf<Rect?>(null) }
    var saveBoundsInWindow by remember { mutableStateOf<Rect?>(null) }
    val uiScope = rememberCoroutineScope()
    val isRecordLockedByPhoneSpeaker = isUsingPhoneSpeaker && isPlayingAnnouncement && !isRecordingName

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Nút chính lớn: Đọc tên bệnh nhân + 2 vùng nổi phía trên (Hủy & Lưu tên) kiểu Liên Quân
        Box(modifier = Modifier.fillMaxWidth()) {
            val recordBgColor by animateColorAsState(
                targetValue = when {
                    isRecordLockedByPhoneSpeaker -> palette.inkMuted.copy(alpha = 0.45f)
                    isRecordingName && isHoveringCancel -> palette.inkSecondary
                    isRecordingName && isHoveringSaveNext -> palette.primary
                    isRecordingName -> palette.micActive
                    else -> palette.primary
                },
                label = "recordBg"
            )
            val recordScale by animateFloatAsState(
                targetValue = if (isRecordingName) 0.985f else 1.0f,
                label = "recordScale"
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(86.dp)
                    .scale(recordScale)
                    .clip(RoundedCornerShape(20.dp))
                    .background(recordBgColor)
                    .onGloballyPositioned { coords ->
                        buttonPosInWindow = coords.positionInWindow()
                    }
                    .pointerInput(triggerMode, isRecordLockedByPhoneSpeaker) {
                        if (isRecordLockedByPhoneSpeaker) return@pointerInput
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (triggerMode == MicTriggerMode.HOLD_TO_TALK) {
                                isHoveringCancel = false
                                isHoveringSaveNext = false
                                justSavedSplit = false
                                currentStartRecord()
                                var cancelled = false
                                var saveDwellJob: kotlinx.coroutines.Job? = null
                                var savedInThisVisit = false
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    val pointerWin = buttonPosInWindow + change.position

                                    val tBounds = trashBoundsInWindow
                                    val hoveringTrash = tBounds != null &&
                                        pointerWin.x >= tBounds.left - hitSlopPx &&
                                        pointerWin.x <= tBounds.right + hitSlopPx &&
                                        pointerWin.y >= tBounds.top - hitSlopPx &&
                                        pointerWin.y <= tBounds.bottom + hitSlopPx
                                    if (hoveringTrash != isHoveringCancel) {
                                        isHoveringCancel = hoveringTrash
                                        if (hoveringTrash) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                    }

                                    val sBounds = saveBoundsInWindow
                                    val hoveringSave = !hoveringTrash && sBounds != null &&
                                        pointerWin.x >= sBounds.left - hitSlopPx &&
                                        pointerWin.x <= sBounds.right + hitSlopPx &&
                                        pointerWin.y >= sBounds.top - hitSlopPx &&
                                        pointerWin.y <= sBounds.bottom + hitSlopPx
                                    if (hoveringSave != isHoveringSaveNext) {
                                        isHoveringSaveNext = hoveringSave
                                        if (hoveringSave && !savedInThisVisit) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            saveDwellJob?.cancel()
                                            saveDwellJob = uiScope.launch {
                                                delay(200L)
                                                if (isHoveringSaveNext && !savedInThisVisit) {
                                                    savedInThisVisit = true
                                                    justSavedSplit = true
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    currentMarkNextPatient()
                                                    delay(550L)
                                                    justSavedSplit = false
                                                }
                                            }
                                        } else if (!hoveringSave) {
                                            saveDwellJob?.cancel()
                                            savedInThisVisit = false
                                        }
                                    }

                                    if (!change.pressed) {
                                        saveDwellJob?.cancel()
                                        if (isHoveringCancel) {
                                            cancelled = true
                                        }
                                        break
                                    }
                                }
                                saveDwellJob?.cancel()
                                isHoveringCancel = false
                                isHoveringSaveNext = false
                                justSavedSplit = false
                                if (cancelled) {
                                    currentCancelRecord()
                                } else {
                                    currentStopRecord()
                                }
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
                    modifier = Modifier.padding(horizontal = 18.dp)
                ) {
                    Icon(
                        imageVector = if (isRecordingName && isHoveringCancel) {
                            Icons.Default.DeleteOutline
                        } else {
                            Icons.Default.RecordVoiceOver
                        },
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                    Column {
                        Text(
                            text = when {
                                isRecordLockedByPhoneSpeaker -> "Đang phát loa máy..."
                                isRecordingName && isHoveringCancel -> "Thả tay để hủy"
                                isRecordingName && justSavedSplit -> "Đã lưu tên #$batchSplitCount!"
                                isRecordingName && batchSplitCount > 0 -> "Đang nghe tên #${batchSplitCount + 1}..."
                                isRecordingName -> "Đang nghe tên bệnh nhân..."
                                else -> "Đọc tên bệnh nhân"
                            },
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (isRecordLockedByPhoneSpeaker) {
                                "Chờ phát xong hoặc bấm Dừng phát"
                            } else if (triggerMode == MicTriggerMode.HOLD_TO_TALK) {
                                when {
                                    isRecordingName && isHoveringCancel -> "Lượt thu này sẽ bị bỏ qua"
                                    isRecordingName && isHoveringSaveNext -> "Kéo về nút để đọc tiếp hoặc buông để xử lý"
                                    isRecordingName -> "Buông để phát • Kéo lên Hủy hoặc Lưu tên"
                                    else -> "Nhấn giữ để đọc tên, buông để phát"
                                }
                            } else {
                                if (isRecordingName) "Chạm lần nữa để dừng & phát" else "Chạm để bắt đầu đọc tên"
                            },
                            color = Color.White.copy(alpha = 0.88f),
                            fontSize = 12.sp
                        )
                    }
                }
            }

            // 2 vùng nổi phía trên hẳn thanh preview (tránh đè lên "(1) Xin mời...") và tách xa 2 bên
            androidx.compose.animation.AnimatedVisibility(
                visible = isRecordingName,
                enter = fadeIn(tween(120)) + scaleIn(tween(120), initialScale = 0.85f),
                exit = fadeOut(tween(110)) + scaleOut(tween(110), targetScale = 0.85f),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .offset(y = (-108).dp)
                    .zIndex(10f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val cancelZone: @Composable () -> Unit = {
                        val trashScale by animateFloatAsState(
                            targetValue = if (isHoveringCancel) 1.08f else 1.0f,
                            label = "trashCancelScale"
                        )
                        val trashBg by animateColorAsState(
                            targetValue = if (isHoveringCancel) palette.micActive else palette.errorBg,
                            label = "trashCancelBg"
                        )
                        val trashContentColor by animateColorAsState(
                            targetValue = if (isHoveringCancel) Color.White else palette.errorText,
                            label = "trashCancelContent"
                        )
                        Surface(
                            color = trashBg,
                            shape = CircleShape,
                            shadowElevation = 6.dp,
                            border = BorderStroke(
                                width = if (isHoveringCancel) 2.dp else 1.dp,
                                color = if (isHoveringCancel) Color.White else palette.micActive.copy(alpha = 0.5f)
                            ),
                            modifier = Modifier
                                .width(106.dp)
                                .scale(trashScale)
                                .onGloballyPositioned { coords ->
                                    trashBoundsInWindow = coords.boundsInWindow()
                                }
                                .then(
                                    if (triggerMode == MicTriggerMode.TAP_TO_TOGGLE) {
                                        Modifier.clickable { currentCancelRecord() }
                                    } else {
                                        Modifier
                                    }
                                )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = "Hủy thu",
                                    tint = trashContentColor,
                                    modifier = Modifier.size(19.dp)
                                )
                                Text(
                                    text = if (isHoveringCancel) "Thả hủy" else "Hủy",
                                    color = trashContentColor,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    val saveZone: @Composable () -> Unit = {
                        val saveScale by animateFloatAsState(
                            targetValue = if (isHoveringSaveNext || justSavedSplit) 1.08f else 1.0f,
                            label = "saveNextScale"
                        )
                        val saveBg by animateColorAsState(
                            targetValue = if (isHoveringSaveNext || justSavedSplit) palette.primary else palette.primarySoft,
                            label = "saveNextBg"
                        )
                        val saveContentColor by animateColorAsState(
                            targetValue = if (isHoveringSaveNext || justSavedSplit) Color.White else palette.primary,
                            label = "saveNextContent"
                        )
                        Surface(
                            color = saveBg,
                            shape = CircleShape,
                            shadowElevation = 6.dp,
                            border = BorderStroke(
                                width = if (isHoveringSaveNext || justSavedSplit) 2.dp else 1.dp,
                                color = if (isHoveringSaveNext || justSavedSplit) Color.White else palette.primary.copy(alpha = 0.6f)
                            ),
                            modifier = Modifier
                                .width(136.dp)
                                .scale(saveScale)
                                .onGloballyPositioned { coords ->
                                    saveBoundsInWindow = coords.boundsInWindow()
                                }
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    currentMarkNextPatient()
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                                    contentDescription = "Lưu tên & đọc tiếp",
                                    tint = saveContentColor,
                                    modifier = Modifier.size(19.dp)
                                )
                                Text(
                                    text = if (batchSplitCount > 0) "Lưu tên ($batchSplitCount)" else "Lưu tên",
                                    color = saveContentColor,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    if (swapActionZones) {
                        saveZone()
                        cancelZone()
                    } else {
                        cancelZone()
                        saveZone()
                    }
                }
            }
        }

        // Nút phụ ở dưới cùng: Nói trực tiếp (Outlined) + nút Dừng phát
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val liveBgColor by animateColorAsState(
                targetValue = if (isLiveIntercomActive) palette.micActive else palette.surface.copy(alpha = 0.94f),
                label = "liveBg"
            )
            val liveTextColor = if (isLiveIntercomActive) Color.White else palette.accent
            val liveBorderColor = if (isLiveIntercomActive) palette.micActive else palette.accent.copy(alpha = 0.65f)
            val liveScale by animateFloatAsState(
                targetValue = if (isLiveIntercomActive) 0.985f else 1.0f,
                label = "liveScale"
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .scale(liveScale)
                    .clip(RoundedCornerShape(12.dp))
                    .background(liveBgColor)
                    .border(1.2.dp, liveBorderColor, RoundedCornerShape(12.dp))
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
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = null,
                        tint = liveTextColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (isLiveIntercomActive) {
                            "Đang nói trực tiếp..."
                        } else {
                            "Nói trực tiếp (Không ghép câu)"
                        },
                        color = liveTextColor,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                }
            }

            if (isPlayingAnnouncement) {
                Button(
                    onClick = onStopPlayback,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.errorBg,
                        contentColor = palette.errorText
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.height(44.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Stop,
                        contentDescription = "Dừng phát",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Dừng", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
fun ThemeSwatchList(
    selectedTheme: AppThemeId,
    onSelect: (AppThemeId) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AppThemeId.entries.forEach { themeId ->
            val p = ThemePalettes.forId(themeId)
            val isSelected = themeId == selectedTheme
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isSelected) p.primarySoft else p.surface,
                border = BorderStroke(
                    width = if (isSelected) 1.5.dp else 1.dp,
                    color = if (isSelected) p.primary else p.border
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSelect(themeId) }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(p.canvas, p.primary, p.accent).forEach { swatch ->
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(swatch)
                                    .border(1.dp, p.border, CircleShape)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = themeId.title,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = p.inkPrimary
                        )
                        Text(
                            text = themeId.subtitle,
                            fontSize = 11.sp,
                            color = p.inkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = p.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PatientHistoryCard(
    record: PatientCallRecord,
    isCurrentlyPlaying: Boolean,
    isQueued: Boolean,
    onReplay: () -> Unit,
    onStatusChange: (CallStatus) -> Unit,
    onExportDebug: () -> Unit
) {
    val palette = LocalAppPalette.current
    val timeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    val timeText = remember(record.timestampMs) { timeFormat.format(Date(record.timestampMs)) }
    val isEntered = record.status == CallStatus.ENTERED
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val currentOnExportDebug by rememberUpdatedState(onExportDebug)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(record.id) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var cancelled = false
                    val holdJob = scope.launch {
                        delay(5000L)
                        if (!cancelled) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            currentOnExportDebug()
                        }
                    }
                    val touchSlop = viewConfiguration.touchSlop
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            cancelled = true
                            holdJob.cancel()
                            break
                        }
                        if (!cancelled && (change.position - down.position).getDistance() > touchSlop) {
                            // Di chuyển ngón tay -> hủy luôn lần giữ này, buộc nhấc tay lên mới tính lại
                            cancelled = true
                            holdJob.cancel()
                        }
                    }
                }
            },
        colors = CardDefaults.cardColors(
            containerColor = when {
                isCurrentlyPlaying -> palette.speakerActiveBg
                isEntered -> palette.subtle
                else -> palette.surface
            }
        ),
        border = BorderStroke(
            width = if (isCurrentlyPlaying) 1.5.dp else 1.dp,
            color = if (isCurrentlyPlaying) palette.speakerActive else palette.border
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
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = record.label,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = if (isEntered) palette.inkSecondary else palette.inkPrimary
                    )
                    Text(
                        text = "Lúc $timeText • Đã gọi ${record.callCount} lần",
                        fontSize = 12.sp,
                        color = palette.inkMuted
                    )
                }

                if (!isEntered) {
                    val canReplay = !isCurrentlyPlaying && !isQueued
                    OutlinedButton(
                        onClick = onReplay,
                        enabled = canReplay,
                        border = BorderStroke(1.dp, if (canReplay) palette.primary else palette.border),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Replay,
                            contentDescription = null,
                            tint = if (canReplay) palette.primary else palette.inkMuted,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Gọi lại",
                            fontSize = 13.sp,
                            color = if (canReplay) palette.primary else palette.inkMuted,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Chỉ báo trạng thái phát (không phải nút bấm)
                when {
                    isCurrentlyPlaying -> {
                        Surface(
                            color = palette.speakerActive.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                    contentDescription = null,
                                    tint = palette.speakerActive,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Đang gọi trên loa...",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.speakerActive
                                )
                            }
                        }
                    }

                    isQueued -> {
                        Surface(
                            color = palette.primarySoft,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "Đang chờ tới lượt...",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    else -> Spacer(modifier = Modifier.width(1.dp))
                }

                FilterChip(
                    selected = isEntered,
                    onClick = {
                        onStatusChange(if (isEntered) CallStatus.CALLING else CallStatus.ENTERED)
                    },
                    leadingIcon = if (isEntered) {
                        {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    } else null,
                    label = {
                        Text(
                            text = if (isEntered) "Đã vào" else "Đánh dấu đã vào",
                            fontSize = 12.sp
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = palette.surface,
                        labelColor = palette.primary,
                        selectedContainerColor = palette.primarySoft,
                        selectedLabelColor = palette.primary,
                        selectedLeadingIconColor = palette.primary
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = isEntered,
                        borderColor = palette.primary.copy(alpha = 0.35f),
                        selectedBorderColor = palette.primary.copy(alpha = 0.25f),
                        borderWidth = 1.dp,
                        selectedBorderWidth = 1.dp
                    )
                )
            }
        }
    }
}
