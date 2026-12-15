package app.simple.felicity.engine.utils

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log

/**
 * Best-effort reader for the active Bluetooth A2DP codec.
 *
 * `BluetoothA2dp.getCodecStatus` is hidden (or system-only) on most Android versions, so it is
 * called through reflection and every step is wrapped in [runCatching]. When the platform
 * blocks the call, or `BLUETOOTH_CONNECT` is not granted on Android 12+, [readCodec] returns
 * `null` and callers fall back to a plain "Bluetooth" label.
 */
object BluetoothCodecReader {

    private const val TAG = "BluetoothCodecReader"

    data class CodecInfo(val codec: String, val sampleRateHz: Int, val bitsPerSample: Int)

    @Volatile
    private var a2dpProxy: BluetoothProfile? = null
    private var adapter: BluetoothAdapter? = null
    private var onProxyReady: (() -> Unit)? = null

    private val serviceListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (profile == BluetoothProfile.A2DP) {
                a2dpProxy = proxy
                onProxyReady?.invoke()
            }
        }

        override fun onServiceDisconnected(profile: Int) {
            if (profile == BluetoothProfile.A2DP) a2dpProxy = null
        }
    }

    fun hasPermission(context: Context): Boolean {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Manifest.permission.BLUETOOTH_CONNECT
        } else {
            Manifest.permission.BLUETOOTH
        }
        return context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Binds the A2DP profile proxy if possible. Safe to call repeatedly; [onReady] is invoked
     * (on the main thread) once the proxy connects so the caller can refresh its display.
     */
    fun start(context: Context, onReady: (() -> Unit)? = null) {
        // Remember the callback even if we cannot bind yet, so a later retry (after the
        // permission is granted) still refreshes the caller once the proxy connects.
        if (onReady != null) onProxyReady = onReady
        if (a2dpProxy != null || adapter != null) return
        if (!hasPermission(context)) return
        runCatching {
            val manager = context.getSystemService(BluetoothManager::class.java)
            val btAdapter = manager?.adapter ?: return
            adapter = btAdapter
            btAdapter.getProfileProxy(context.applicationContext, serviceListener, BluetoothProfile.A2DP)
        }.onFailure {
            adapter = null
            Log.w(TAG, "Unable to bind A2DP proxy: ${it.message}")
        }
    }

    fun stop() {
        runCatching {
            a2dpProxy?.let { adapter?.closeProfileProxy(BluetoothProfile.A2DP, it) }
        }
        a2dpProxy = null
        adapter = null
        onProxyReady = null
    }

    /**
     * Returns the codec of the active A2DP device, or `null` when it cannot be determined.
     * [start] must have been called first; this retries binding if it was not.
     */
    @SuppressLint("MissingPermission")
    fun readCodec(context: Context): CodecInfo? {
        if (!hasPermission(context)) return null
        val proxy = a2dpProxy ?: run {
            start(context, onProxyReady)
            return null
        }

        return runCatching {
            val device = activeDevice(proxy) ?: proxy.connectedDevices.firstOrNull() ?: return null
            val status = proxy.javaClass
                .getMethod("getCodecStatus", BluetoothDevice::class.java)
                .invoke(proxy, device) ?: return null
            val config = status.javaClass.getMethod("getCodecConfig").invoke(status) ?: return null
            val type = config.javaClass.getMethod("getCodecType").invoke(config) as Int
            val sampleRate = config.javaClass.getMethod("getSampleRate").invoke(config) as Int
            val bits = config.javaClass.getMethod("getBitsPerSample").invoke(config) as Int
            CodecInfo(codecName(type), sampleRateFromMask(sampleRate), bitsFromMask(bits))
        }.onFailure {
            Log.d(TAG, "Codec status unavailable: ${it.javaClass.simpleName}: ${it.message}")
        }.getOrNull()
    }

    private fun activeDevice(proxy: BluetoothProfile): BluetoothDevice? {
        return runCatching {
            proxy.javaClass.getMethod("getActiveDevice").invoke(proxy) as? BluetoothDevice
        }.getOrNull()
    }

    /** Values of BluetoothCodecConfig.SOURCE_CODEC_TYPE_*. */
    private fun codecName(type: Int): String = when (type) {
        0 -> "SBC"
        1 -> "AAC"
        2 -> "aptX"
        3 -> "aptX HD"
        4 -> "LDAC"
        5 -> "LC3"
        6 -> "Opus"
        else -> "Unknown ($type)"
    }

    /** BluetoothCodecConfig.SAMPLE_RATE_* bit flags. */
    private fun sampleRateFromMask(mask: Int): Int = when {
        (mask and 0x20) != 0 -> 192000
        (mask and 0x10) != 0 -> 176400
        (mask and 0x08) != 0 -> 96000
        (mask and 0x04) != 0 -> 88200
        (mask and 0x02) != 0 -> 48000
        (mask and 0x01) != 0 -> 44100
        else -> 0
    }

    /** BluetoothCodecConfig.BITS_PER_SAMPLE_* bit flags. */
    private fun bitsFromMask(mask: Int): Int = when {
        (mask and 0x04) != 0 -> 32
        (mask and 0x02) != 0 -> 24
        (mask and 0x01) != 0 -> 16
        else -> 0
    }
}
