package com.hospital.patientcaller

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.hospital.patientcaller.audio.AudioShiftService
import com.hospital.patientcaller.ui.KeepScreenOnContainer
import com.hospital.patientcaller.ui.MainScreen
import com.hospital.patientcaller.ui.SettingsScreen
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val app: CallerApplication
        get() = application as CallerApplication

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            MaterialTheme {
                val scope = rememberCoroutineScope()
                val settings by app.settingsRepository.settingsFlow.collectAsState()
                val history by app.historyRepository.history.collectAsState()
                val btDevices by app.bluetoothRouter.availableDevices.collectAsState()
                val isShiftRunning by AudioShiftService.isRunning.collectAsState()

                val isRecordingName by app.hybridAnnouncerEngine.isRecordingName.collectAsState()
                val isPlayingAnnouncement by app.hybridAnnouncerEngine.isPlayingAnnouncement.collectAsState()
                val announcerRms by app.hybridAnnouncerEngine.micRmsNormalized.collectAsState()
                val announcerStatus by app.hybridAnnouncerEngine.statusMessage.collectAsState()

                val isLiveActive by app.liveIntercomEngine.isLiveActive.collectAsState()
                val liveRms by app.liveIntercomEngine.micRmsNormalized.collectAsState()
                val liveError by app.liveIntercomEngine.errorMessage.collectAsState()

                var showSettings by remember { mutableStateOf(false) }
                var pendingMicAction by remember { mutableStateOf<(() -> Unit)?>(null) }

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions()
                ) { grants ->
                    if (grants[Manifest.permission.RECORD_AUDIO] == true) {
                        pendingMicAction?.invoke()
                    }
                    pendingMicAction = null
                }

                // Lazy Init audio/TTS trên Dispatchers.IO sau khi UI đã render
                LaunchedEffect(Unit) {
                    app.hybridAnnouncerEngine.ensureInitializedAsync()
                }

                fun withAudioPermission(action: () -> Unit) {
                    val hasMic = ContextCompat.checkSelfPermission(
                        this,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED

                    if (hasMic) {
                        action()
                    } else {
                        pendingMicAction = action
                        val perms = buildList {
                            add(Manifest.permission.RECORD_AUDIO)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                add(Manifest.permission.BLUETOOTH_CONNECT)
                            }
                        }.toTypedArray()
                        permissionLauncher.launch(perms)
                    }
                }

                val connectedBtDevice = remember(btDevices, settings.preferredBluetoothAddress) {
                    app.bluetoothRouter.resolvePreferredDevice(settings.preferredBluetoothAddress)
                }

                val combinedRms = if (isLiveActive) liveRms else announcerRms
                val combinedStatus = liveError ?: announcerStatus
                val isBusy = isRecordingName || isLiveActive || isPlayingAnnouncement

                if (showSettings) {
                    SettingsScreen(
                        initialSettings = settings,
                        bluetoothDevices = btDevices,
                        onRefreshBluetooth = { app.bluetoothRouter.refreshDevices() },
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
                        onBack = { showSettings = false }
                    )
                } else {
                    KeepScreenOnContainer(
                        keepScreenOn = settings.keepScreenOn,
                        dimAfterIdleSeconds = settings.dimAfterIdleSeconds,
                        dimBrightnessLevel = settings.dimBrightnessLevel,
                        isBusy = isBusy
                    ) {
                        MainScreen(
                            settings = settings,
                            connectedBtDevice = connectedBtDevice,
                            isShiftServiceRunning = isShiftRunning,
                            isRecordingName = isRecordingName,
                            isLiveIntercomActive = isLiveActive,
                            isPlayingAnnouncement = isPlayingAnnouncement,
                            micRmsNormalized = combinedRms,
                            statusMessage = combinedStatus,
                            history = history,
                            onToggleShiftService = { enable ->
                                if (enable) {
                                    AudioShiftService.start(this@MainActivity)
                                } else {
                                    AudioShiftService.stop(this@MainActivity)
                                }
                            },
                            onOpenSettings = { showSettings = true },
                            onStartRecordName = {
                                withAudioPermission {
                                    app.liveIntercomEngine.stopLive()
                                    app.hybridAnnouncerEngine.startRecordingName()
                                }
                            },
                            onStopRecordName = {
                                app.hybridAnnouncerEngine.stopRecordingAndAnnounce()
                            },
                            onStartLiveIntercom = {
                                withAudioPermission {
                                    app.hybridAnnouncerEngine.stopPlayback()
                                    app.liveIntercomEngine.startLive()
                                }
                            },
                            onStopLiveIntercom = {
                                app.liveIntercomEngine.stopLive()
                            },
                            onStopPlayback = {
                                app.hybridAnnouncerEngine.stopPlayback()
                            },
                            onReplayCall = { record ->
                                app.liveIntercomEngine.stopLive()
                                app.hybridAnnouncerEngine.replayCall(record)
                            },
                            onUpdateCallStatus = { id, status ->
                                scope.launch {
                                    app.historyRepository.updateStatus(id, status)
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        if (isFinishing) {
            app.liveIntercomEngine.stopLive()
            app.hybridAnnouncerEngine.release()
            app.bluetoothRouter.release()
        }
        super.onDestroy()
    }
}
