package com.hospital.patientcaller.audio

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import com.hospital.patientcaller.data.AppLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class BluetoothAudioDevice(
    val name: String,
    val address: String,
    val typeLabel: String,
    val deviceInfo: AudioDeviceInfo
)

/**
 * Quét & khóa AudioDeviceInfo Bluetooth A2DP / BLE Headset / BLE Speaker riêng cho app.
 * Đồng thời cung cấp findBuiltInMic() để ép AudioRecord thu bằng mic máy, tránh tụt sang SCO.
 */
class BluetoothRouter(context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var callbackRegistered = false

    private val _availableDevices = MutableStateFlow<List<BluetoothAudioDevice>>(emptyList())
    val availableDevices: StateFlow<List<BluetoothAudioDevice>> = _availableDevices.asStateFlow()

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refreshDevices()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refreshDevices()
        }
    }

    init {
        ensureRegistered()
        refreshDevices()
    }

    fun ensureRegistered() {
        if (!callbackRegistered) {
            audioManager.registerAudioDeviceCallback(deviceCallback, null)
            callbackRegistered = true
        }
    }

    fun refreshDevices() {
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val btDevices = outputs.filter { info ->
            info.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    info.type == AudioDeviceInfo.TYPE_BLE_HEADSET) ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    info.type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
        }.map { info ->
            val addr = info.address.orEmpty()
            val name = info.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Loa Bluetooth"
            val typeLabel = if (info.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) "A2DP" else "BLE"
            BluetoothAudioDevice(
                name = name,
                address = addr,
                typeLabel = typeLabel,
                deviceInfo = info
            )
        }
        _availableDevices.value = btDevices
    }

    fun resolvePreferredDevice(preferredAddress: String): BluetoothAudioDevice? {
        val devices = _availableDevices.value
        if (devices.isEmpty()) return null
        if (preferredAddress.isNotBlank()) {
            devices.firstOrNull { it.address == preferredAddress }?.let { return it }
        }
        return devices.firstOrNull()
    }

    fun applyPreferredDevice(audioTrack: AudioTrack, preferredAddress: String): BluetoothAudioDevice? {
        val devices = _availableDevices.value
        val target = resolvePreferredDevice(preferredAddress)
        if (target == null) {
            AppLogger.warn("BluetoothRouter", "Không có loa Bluetooth kết nối — phát qua loa mặc định của máy")
            return null
        }
        if (preferredAddress.isNotBlank() && devices.none { it.address == preferredAddress }) {
            AppLogger.warn(
                "BluetoothRouter",
                "Loa ưu tiên ($preferredAddress) đã ngắt kết nối — chuyển sang ${target.name}"
            )
        }
        val ok = audioTrack.setPreferredDevice(target.deviceInfo)
        if (!ok) {
            AppLogger.warn("BluetoothRouter", "setPreferredDevice(${target.name}) trả về false")
        }
        return target
    }

    fun findBuiltInMic(): AudioDeviceInfo? {
        val inputs = audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)
        return inputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
    }

    fun release() {
        if (callbackRegistered) {
            runCatching { audioManager.unregisterAudioDeviceCallback(deviceCallback) }
            callbackRegistered = false
        }
    }
}
