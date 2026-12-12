package com.hospital.patientcaller.audio

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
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
 * Quét & khóa AudioDeviceInfo Bluetooth A2DP / BLE Headset riêng cho app.
 * Ép AudioTrack phát ra loa Bluetooth đã chọn, tách biệt với âm thanh hệ thống.
 */
class BluetoothRouter(context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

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
        refreshDevices()
        audioManager.registerAudioDeviceCallback(deviceCallback, null)
    }

    fun refreshDevices() {
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val btDevices = outputs.filter { info ->
            info.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    info.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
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
        val target = resolvePreferredDevice(preferredAddress) ?: return null
        audioTrack.setPreferredDevice(target.deviceInfo)
        return target
    }

    fun release() {
        runCatching { audioManager.unregisterAudioDeviceCallback(deviceCallback) }
    }
}
