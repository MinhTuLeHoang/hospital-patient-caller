package com.hospital.patientcaller.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.hospital.patientcaller.MainActivity
import com.hospital.patientcaller.data.AppLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * ForegroundService siêu nhẹ (chỉ mediaPlayback) giữ tiến trình & kết nối Bluetooth ổn định.
 * Không dùng loại microphone để tránh Android 14+ SecurityException khi chưa bấm mic.
 */
class AudioShiftService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        createNotificationChannel()
        val ok = runCatching {
            startForeground(NOTIFICATION_ID, buildNotification())
        }.onFailure { e ->
            AppLogger.error("AudioShiftService", "startForeground thất bại", e)
            stopSelf()
        }.isSuccess

        if (!ok) return START_NOT_STICKY

        acquireWakeLock()
        _isRunning.value = true
        return START_STICKY
    }

    override fun onDestroy() {
        _isRunning.value = false
        releaseWakeLock()
        super.onDestroy()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PatientCaller::ShiftWakeLock").apply {
            setReferenceCounted(false)
            // Timeout an toàn 12 giờ (43_200_000 ms) để không kẹt pin vĩnh viễn nếu quên tắt
            acquire(12L * 60L * 60L * 1000L)
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Giữ nền gọi bệnh nhân",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Giữ kết nối loa Bluetooth ổn định khi tắt hoặc chuyển màn hình"
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE)
        }
        val stopIntent = Intent(this, AudioShiftService::class.java).apply {
            action = ACTION_STOP
        }.let {
            PendingIntent.getService(this, 1, it, PendingIntent.FLAG_IMMUTABLE)
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Đang giữ nền gọi bệnh nhân")
            .setContentText("Kết nối loa Bluetooth luôn sẵn sàng")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Tắt giữ nền", stopIntent)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "patient_caller_shift"
        private const val NOTIFICATION_ID = 1001
        private const val ACTION_STOP = "com.hospital.patientcaller.STOP_SHIFT"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context) {
            runCatching {
                val intent = Intent(context, AudioShiftService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }.onFailure { e ->
                AppLogger.error("AudioShiftService", "Không thể bật dịch vụ giữ nền", e)
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, AudioShiftService::class.java))
            }
        }
    }
}
