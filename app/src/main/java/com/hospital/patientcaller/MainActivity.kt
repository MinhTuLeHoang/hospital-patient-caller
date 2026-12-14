package com.hospital.patientcaller

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.hospital.patientcaller.audio.AudioShiftService
import com.hospital.patientcaller.data.AppLogger
import com.hospital.patientcaller.data.AppUpdateChecker
import com.hospital.patientcaller.data.CallStatus
import com.hospital.patientcaller.data.PatientDebugExporter
import com.hospital.patientcaller.ui.AppIconManager
import com.hospital.patientcaller.ui.AudioTestScreen
import com.hospital.patientcaller.ui.HospitalCallerTheme
import com.hospital.patientcaller.ui.KeepScreenOnContainer
import com.hospital.patientcaller.ui.LogScreen
import com.hospital.patientcaller.ui.MainScreen
import com.hospital.patientcaller.ui.SettingsScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class AppScreen {
    MAIN,
    SETTINGS,
    LOGS,
    AUDIO_TEST
}

class MainActivity : ComponentActivity() {

    private val app: CallerApplication
        get() = application as CallerApplication

    override fun onStart() {
        super.onStart()
        app.bluetoothRouter.ensureRegistered()
        app.bluetoothRouter.refreshDevices()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val settings by app.settingsRepository.settingsFlow.collectAsState()
            HospitalCallerTheme(themeId = settings.appTheme) {
                val scope = rememberCoroutineScope()
                val settingsLoaded by app.settingsRepository.isLoaded.collectAsState()
                val history by app.historyRepository.history.collectAsState()
                val btDevices by app.bluetoothRouter.availableDevices.collectAsState()
                val logs by AppLogger.logs.collectAsState()
                val isShiftRunning by AudioShiftService.isRunning.collectAsState()

                val isRecordingName by app.hybridAnnouncerEngine.isRecordingName.collectAsState()
                val isPlayingAnnouncement by app.hybridAnnouncerEngine.isPlayingAnnouncement.collectAsState()
                val activePlayingId by app.hybridAnnouncerEngine.activePlayingId.collectAsState()
                val queuedIds by app.hybridAnnouncerEngine.queuedIds.collectAsState()
                val isTranscribing by app.hybridAnnouncerEngine.isTranscribing.collectAsState()
                val pendingPreview by app.hybridAnnouncerEngine.pendingPreview.collectAsState()
                val pendingBatchPreview by app.hybridAnnouncerEngine.pendingBatchPreview.collectAsState()
                val batchSplitCount by app.hybridAnnouncerEngine.batchSplitCount.collectAsState()
                val announcerRms by app.hybridAnnouncerEngine.micRmsNormalized.collectAsState()
                val announcerStatus by app.hybridAnnouncerEngine.statusMessage.collectAsState()

                val isLiveActive by app.liveIntercomEngine.isLiveActive.collectAsState()
                val liveRms by app.liveIntercomEngine.micRmsNormalized.collectAsState()
                val liveError by app.liveIntercomEngine.errorMessage.collectAsState()

                var currentScreen by remember { mutableStateOf(AppScreen.MAIN) }
                var localHintMessage by remember { mutableStateOf<String?>(null) }
                var liveControlJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
                var pendingDebugExportRecord by remember {
                    mutableStateOf<com.hospital.patientcaller.data.PatientCallRecord?>(null)
                }

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions()
                ) { grants ->
                    if (grants[Manifest.permission.RECORD_AUDIO] == true) {
                        // Không tự động bật thu sau hộp thoại quyền để tránh kẹt Hold-to-Talk
                        localHintMessage = "Đã cấp quyền micro — nhấn giữ nút để nói"
                        app.bluetoothRouter.refreshDevices()
                    } else {
                        AppLogger.warn("Permission", "Người dùng từ chối quyền RECORD_AUDIO")
                        localHintMessage = "Cần cấp quyền Micro để thu âm"
                    }
                }

                LaunchedEffect(localHintMessage, settings.statusMessageDurationSeconds) {
                    if (localHintMessage != null) {
                        delay(settings.statusMessageDurationSeconds.coerceIn(1, 15) * 1000L)
                        localHintMessage = null
                    }
                }

                // Lazy Init audio/TTS trên Dispatchers.IO sau khi UI đã render
                LaunchedEffect(Unit) {
                    app.hybridAnnouncerEngine.ensureInitializedAsync()
                    AppUpdateChecker.cleanupOldApks(applicationContext)
                }

                // Tự động bật/tắt dịch vụ Giữ nền và đồng bộ App Icon theo Theme
                LaunchedEffect(settingsLoaded, settings.appTheme) {
                    if (!settingsLoaded) return@LaunchedEffect
                    AppIconManager.syncLauncherIcon(this@MainActivity, settings.appTheme)
                }

                LaunchedEffect(settingsLoaded, settings.keepBackgroundService) {
                    if (!settingsLoaded) return@LaunchedEffect
                    if (settings.keepBackgroundService && !isShiftRunning) {
                        AudioShiftService.start(this@MainActivity)
                    } else if (!settings.keepBackgroundService && isShiftRunning) {
                        AudioShiftService.stop(this@MainActivity)
                    }
                }

                fun hasAudioPermission(): Boolean {
                    val hasMic = ContextCompat.checkSelfPermission(
                        this,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    if (hasMic) return true

                    val perms = buildList {
                        add(Manifest.permission.RECORD_AUDIO)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            add(Manifest.permission.BLUETOOTH_CONNECT)
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            add(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }.toTypedArray()
                    permissionLauncher.launch(perms)
                    return false
                }

                val connectedBtDevice = remember(btDevices, settings.preferredBluetoothAddress) {
                    app.bluetoothRouter.resolvePreferredDevice(settings.preferredBluetoothAddress)
                }

                val combinedRms = if (isLiveActive) liveRms else announcerRms
                val combinedStatus = when {
                    isTranscribing -> "Đang nhận diện tên bệnh nhân..."
                    localHintMessage != null -> localHintMessage
                    liveError != null -> liveError
                    else -> announcerStatus
                }
                val isBusy = isRecordingName || isLiveActive || isPlayingAnnouncement ||
                    isTranscribing || pendingPreview != null || pendingBatchPreview.isNotEmpty() ||
                    pendingDebugExportRecord != null
                val appVersionName = remember {
                    runCatching {
                        packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
                    }.getOrDefault("")
                }

                when (currentScreen) {
                    AppScreen.LOGS -> {
                        LogScreen(
                            logs = logs,
                            onClearAll = { AppLogger.clear() },
                            onBack = { currentScreen = AppScreen.SETTINGS }
                        )
                    }

                    AppScreen.AUDIO_TEST -> {
                        AudioTestScreen(
                            initialSettings = settings,
                            appVersionName = appVersionName,
                            audioTestEngine = app.audioTestEngine,
                            onApplySettings = { updated ->
                                scope.launch {
                                    app.settingsRepository.saveSettings(updated)
                                    app.historyRepository.trimToLimit(updated.maxHistoryCount)
                                    app.hybridAnnouncerEngine.ensureTemplatesRendered(updated)
                                }
                            },
                            onBack = { currentScreen = AppScreen.SETTINGS }
                        )
                    }

                    AppScreen.SETTINGS -> {
                        SettingsScreen(
                            initialSettings = settings,
                            appVersionName = appVersionName,
                            bluetoothDevices = btDevices,
                            logCount = logs.size,
                            onRefreshBluetooth = { app.bluetoothRouter.refreshDevices() },
                            onOpenLogs = { currentScreen = AppScreen.LOGS },
                            onLoadVoiceArchiveSummaries = { app.voiceDebugArchiveRepository.getDaySummaries() },
                            onExportVoiceHistoryDay = { day -> app.voiceDebugArchiveRepository.exportDayZip(day) },
                            onOpenAudioTest = { draftSettings ->
                                if (hasAudioPermission()) {
                                    app.liveIntercomEngine.stopLive()
                                    app.hybridAnnouncerEngine.stopPlayback()
                                    scope.launch {
                                        app.settingsRepository.saveSettings(draftSettings)
                                    }
                                    currentScreen = AppScreen.AUDIO_TEST
                                }
                            },
                            onSave = { updated ->
                                scope.launch {
                                    app.settingsRepository.saveSettings(updated)
                                    app.historyRepository.trimToLimit(updated.maxHistoryCount)
                                    app.hybridAnnouncerEngine.ensureTemplatesRendered(updated)
                                }
                            },
                            onResetDefaults = {
                                scope.launch {
                                    app.settingsRepository.resetToDefaults()
                                }
                            },
                            onBack = { currentScreen = AppScreen.MAIN }
                        )
                    }

                    AppScreen.MAIN -> {
                        LaunchedEffect(settings.enableAmbientNoiseCapture) {
                            if (!settings.enableAmbientNoiseCapture) {
                                app.ambientNoiseRecorder.stopImmediately()
                            }
                        }
                        KeepScreenOnContainer(
                            keepScreenOn = settings.keepScreenOn,
                            dimAfterIdleSeconds = settings.dimAfterIdleSeconds,
                            dimBrightnessLevel = settings.dimBrightnessLevel,
                            isBusy = isBusy,
                            onDimmedChanged = { dimmed ->
                                app.ambientNoiseRecorder.onDimmedStateChanged(
                                    isDimmed = dimmed && settings.enableAmbientNoiseCapture,
                                    isSystemIdle = {
                                        app.settingsRepository.settingsFlow.value.enableAmbientNoiseCapture &&
                                            !app.hybridAnnouncerEngine.isRecordingName.value &&
                                            !app.liveIntercomEngine.isLiveActive.value &&
                                            !app.hybridAnnouncerEngine.isPlayingAnnouncement.value &&
                                            !app.hybridAnnouncerEngine.isTranscribing.value &&
                                            app.hybridAnnouncerEngine.pendingPreview.value == null &&
                                            app.hybridAnnouncerEngine.pendingBatchPreview.value.isEmpty()
                                    }
                                )
                            }
                        ) {
                            MainScreen(
                                appVersionName = appVersionName,
                                settings = settings,
                                connectedBtDevice = connectedBtDevice,
                                bluetoothDevices = btDevices,
                                isRecordingName = isRecordingName,
                                isLiveIntercomActive = isLiveActive,
                                isPlayingAnnouncement = isPlayingAnnouncement,
                                activePlayingId = activePlayingId,
                                queuedIds = queuedIds,
                                pendingPreview = pendingPreview,
                                pendingBatchPreview = pendingBatchPreview,
                                batchSplitCount = batchSplitCount,
                                micRmsNormalized = combinedRms,
                                statusMessage = combinedStatus,
                                history = history,
                                onApproveAiPreview = { edited ->
                                    app.hybridAnnouncerEngine.approveAiPreview(edited)
                                },
                                onRejectAiPreview = {
                                    app.hybridAnnouncerEngine.rejectAiPreviewToHybrid()
                                },
                                onPauseAiPreviewCountdown = {
                                    app.hybridAnnouncerEngine.pausePreviewCountdown()
                                },
                                onApproveBatchPreview = { items ->
                                    app.hybridAnnouncerEngine.approveBatchPreview(items)
                                },
                                onCancelBatchPreview = {
                                    app.hybridAnnouncerEngine.cancelBatchPreview()
                                },
                                onMarkNextPatient = {
                                    app.hybridAnnouncerEngine.markBatchPatientSplit()
                                },
                                onSelectBluetoothDevice = { address ->
                                    scope.launch {
                                        app.settingsRepository.saveSettings(
                                            settings.copy(preferredBluetoothAddress = address)
                                        )
                                    }
                                },
                                onRefreshBluetooth = { app.bluetoothRouter.refreshDevices() },
                                onOpenBluetoothSystemSettings = {
                                    runCatching {
                                        startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                                    }
                                },
                                onOpenSettings = { currentScreen = AppScreen.SETTINGS },
                                onCycleRoom = {
                                    if (settings.roomPresets.isNotEmpty()) {
                                        val nextIndex = (settings.selectedRoomIndex + 1) % settings.roomPresets.size
                                        val updated = settings.copy(selectedRoomIndex = nextIndex)
                                        scope.launch {
                                            app.settingsRepository.saveSettings(updated)
                                            app.hybridAnnouncerEngine.ensureTemplatesRendered(updated)
                                        }
                                    }
                                },
                                onStartRecordName = {
                                    if (hasAudioPermission()) {
                                        localHintMessage = null
                                        app.liveIntercomEngine.clearError()
                                        app.liveIntercomEngine.stopLive()
                                        app.hybridAnnouncerEngine.startRecordingName()
                                    }
                                },
                                onStopRecordName = {
                                    app.hybridAnnouncerEngine.stopRecordingAndAnnounce()
                                },
                                onCancelRecordName = {
                                    app.hybridAnnouncerEngine.cancelRecording()
                                },
                                onStartLiveIntercom = {
                                    if (hasAudioPermission()) {
                                        localHintMessage = null
                                        app.hybridAnnouncerEngine.clearStatusMessage()
                                        val prev = liveControlJob
                                        liveControlJob = scope.launch {
                                            prev?.join()
                                            app.hybridAnnouncerEngine.pauseForLiveIntercomAndWait()
                                            app.liveIntercomEngine.startLive()
                                        }
                                    }
                                },
                                onStopLiveIntercom = {
                                    val prev = liveControlJob
                                    liveControlJob = scope.launch {
                                        prev?.join()
                                        app.liveIntercomEngine.stopLiveAndWait()
                                        app.hybridAnnouncerEngine.resumeAfterLiveIntercom()
                                    }
                                },
                                onStopPlayback = {
                                    app.hybridAnnouncerEngine.stopPlayback()
                                },
                                onReplayCall = { record ->
                                    app.liveIntercomEngine.stopLive()
                                    app.hybridAnnouncerEngine.replayCall(record)
                                },
                                onUpdateCallStatus = { id, status ->
                                    if (status == CallStatus.ENTERED) {
                                        app.hybridAnnouncerEngine.cancelRecordPlayback(id)
                                    }
                                    scope.launch {
                                        app.historyRepository.updateStatus(id, status)
                                    }
                                },
                                onDeleteRecord = { record ->
                                    app.hybridAnnouncerEngine.cancelRecordPlayback(record.id)
                                    scope.launch {
                                        app.historyRepository.deleteRecord(record.id)
                                    }
                                },
                                onClearAllHistory = {
                                    app.hybridAnnouncerEngine.stopPlayback()
                                    scope.launch {
                                        app.historyRepository.clearAll()
                                    }
                                },
                                onExportDebug = { record ->
                                    pendingDebugExportRecord = record
                                }
                            )
                            val exportTarget = pendingDebugExportRecord
                            if (exportTarget != null) {
                                com.hospital.patientcaller.ui.DebugReasonDialog(
                                    subtitle = "Bệnh nhân: ${exportTarget.label}",
                                    onDismiss = { pendingDebugExportRecord = null },
                                    onConfirm = { reasonNote ->
                                        pendingDebugExportRecord = null
                                        scope.launch {
                                            runCatching {
                                                localHintMessage = "Đang đóng gói dữ liệu debug..."
                                                val zipFile = PatientDebugExporter.exportZip(
                                                    context = this@MainActivity,
                                                    record = exportTarget,
                                                    historyRepository = app.historyRepository,
                                                    settings = settings,
                                                    appVersionName = appVersionName,
                                                    reasonNote = reasonNote
                                                )
                                                localHintMessage = null
                                                val uri = FileProvider.getUriForFile(
                                                    this@MainActivity,
                                                    "${packageName}.fileprovider",
                                                    zipFile
                                                )
                                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                    type = "application/zip"
                                                    putExtra(Intent.EXTRA_STREAM, uri)
                                                    putExtra(Intent.EXTRA_SUBJECT, "Debug audio: ${exportTarget.label}")
                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                }
                                                startActivity(Intent.createChooser(shareIntent, "Gửi gói debug âm thanh"))
                                            }.onFailure { err ->
                                                localHintMessage = "Không thể xuất gói debug: ${err.message}"
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        if (isFinishing) {
            app.ambientNoiseRecorder.stopImmediately()
            app.liveIntercomEngine.stopLive()
            app.hybridAnnouncerEngine.release()
            app.bluetoothRouter.release()
        }
        super.onDestroy()
    }
}
