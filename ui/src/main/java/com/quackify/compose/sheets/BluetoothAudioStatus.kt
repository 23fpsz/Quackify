package com.quackify.compose.sheets

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.os.Build

data class BluetoothAudioStatus(
    val name: String,
    val address: String,
    val transport: String,
    val sampleRates: List<Int>,
    val channelCounts: List<Int>,
    val formats: List<String>,
)

object BluetoothAudio {

    fun connectedStatus(context: Context): BluetoothAudioStatus? {
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return null
        val device = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .filter { isBluetoothAudio(it.type) }
            .maxByOrNull { if (it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) 1 else 0 }
            ?: return null
        // AudioDeviceInfo.getProductName() and getAddress() only exist from
        // API 28; a call bound to either crashes with NoSuchMethodError on
        // Android 8 and older, so the row stays nameless there instead.
        val hasIdentity = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
        return BluetoothAudioStatus(
            name = if (hasIdentity) device.productName?.toString().orEmpty() else "",
            address = if (hasIdentity) device.address.orEmpty() else "",
            transport = transportLabel(device.type),
            sampleRates = device.sampleRates.toList(),
            channelCounts = device.channelCounts.toList(),
            formats = device.encodings.toList().mapNotNull { formatLabel(it) },
        )
    }

    fun isBluetoothAudio(type: Int): Boolean = type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
        type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
        type == AudioDeviceInfo.TYPE_BLE_SPEAKER

    private fun transportLabel(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth A2DP"
        AudioDeviceInfo.TYPE_BLE_HEADSET -> "Bluetooth LE Audio"
        AudioDeviceInfo.TYPE_BLE_SPEAKER -> "Bluetooth LE Audio"
        else -> "Bluetooth"
    }

    private fun formatLabel(encoding: Int): String? = when (encoding) {
        AudioFormat.ENCODING_PCM_16BIT -> "16-bit PCM"
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> "24-bit PCM"
        AudioFormat.ENCODING_PCM_32BIT -> "32-bit PCM"
        AudioFormat.ENCODING_PCM_FLOAT -> "32-bit float PCM"
        else -> null
    }
}
