package com.hospital.patientcaller

import android.app.Application
import com.hospital.patientcaller.audio.AmbientNoiseRecorder
import com.hospital.patientcaller.audio.AudioSessionCoordinator
import com.hospital.patientcaller.audio.AudioTestEngine
import com.hospital.patientcaller.audio.BluetoothRouter
import com.hospital.patientcaller.audio.HybridAnnouncerEngine
import com.hospital.patientcaller.audio.LiveIntercomEngine
import com.hospital.patientcaller.audio.NoiseFilterProcessor
import com.hospital.patientcaller.audio.PatientNameTranscriber
import com.hospital.patientcaller.data.HistoryRepository
import com.hospital.patientcaller.data.SettingsRepository
import com.hospital.patientcaller.data.VoiceDebugArchiveRepository

/**
 * Manual DI container siêu nhẹ, không dùng Hilt/Dagger.
 * Không khởi tạo AudioRecord/AudioTrack/TTS trên Main Thread trong onCreate()
 * để giữ Cold Start < 200ms.
 */
class CallerApplication : Application() {

    val settingsRepository: SettingsRepository by lazy {
        SettingsRepository(applicationContext)
    }

    val historyRepository: HistoryRepository by lazy {
        HistoryRepository(applicationContext)
    }

    val voiceDebugArchiveRepository: VoiceDebugArchiveRepository by lazy {
        VoiceDebugArchiveRepository(applicationContext)
    }

    val bluetoothRouter: BluetoothRouter by lazy {
        BluetoothRouter(applicationContext)
    }

    val noiseFilterProcessor: NoiseFilterProcessor by lazy {
        NoiseFilterProcessor()
    }

    val audioSessionCoordinator: AudioSessionCoordinator by lazy {
        AudioSessionCoordinator()
    }

    val patientNameTranscriber: PatientNameTranscriber by lazy {
        PatientNameTranscriber(
            context = applicationContext,
            historyRepository = historyRepository
        )
    }

    val liveIntercomEngine: LiveIntercomEngine by lazy {
        LiveIntercomEngine(
            settingsRepository = settingsRepository,
            bluetoothRouter = bluetoothRouter,
            noiseFilterProcessor = noiseFilterProcessor,
            coordinator = audioSessionCoordinator
        )
    }

    val hybridAnnouncerEngine: HybridAnnouncerEngine by lazy {
        HybridAnnouncerEngine(
            context = applicationContext,
            settingsRepository = settingsRepository,
            historyRepository = historyRepository,
            bluetoothRouter = bluetoothRouter,
            noiseFilterProcessor = noiseFilterProcessor,
            coordinator = audioSessionCoordinator,
            patientNameTranscriber = patientNameTranscriber,
            voiceDebugArchiveRepository = voiceDebugArchiveRepository
        )
    }

    val audioTestEngine: AudioTestEngine by lazy {
        AudioTestEngine(
            bluetoothRouter = bluetoothRouter,
            coordinator = audioSessionCoordinator,
            patientNameTranscriber = patientNameTranscriber,
            hybridAnnouncerEngine = hybridAnnouncerEngine
        )
    }

    val ambientNoiseRecorder: AmbientNoiseRecorder by lazy {
        AmbientNoiseRecorder(
            context = applicationContext,
            bluetoothRouter = bluetoothRouter,
            coordinator = audioSessionCoordinator,
            voiceDebugArchiveRepository = voiceDebugArchiveRepository
        )
    }
}
