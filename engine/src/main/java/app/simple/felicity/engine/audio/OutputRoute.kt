package app.simple.felicity.engine.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.util.Log
import app.simple.felicity.engine.usb.UsbDacManager

/**
 * Answers "where is the audio going right now": the output device Android routes media to,
 * the sample rate that device runs at, and a name a person recognizes.
 *
 * Felicity used to guess the device by ranking every connected output (USB above Bluetooth
 * above wired above the speaker). That names the wrong device whenever something is plugged in
 * but not playing, and it says nothing about the rate the output really runs at, which is what
 * decides whether Android (or Oboe) resamples after Felicity.
 */
object OutputRoute {

    private const val TAG = "OutputRoute"

    private val mediaAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    /**
     * The device media is routed to. Asks Android directly on 13+; on older versions, or if
     * the query fails, falls back to the highest-ranked connected output.
     */
    fun routedDevice(context: Context): AudioDeviceInfo? {
        val audioManager = context.getSystemService(AudioManager::class.java) ?: return null
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                for (routed in audioManager.getAudioDevicesForAttributes(mediaAttributes)) {
                    val match = outputs.firstOrNull {
                        it.type == routed.type && (routed.address.isNullOrEmpty() || it.address == routed.address)
                    } ?: outputs.firstOrNull { it.type == routed.type }
                    if (match != null) return match
                }
            } catch (e: Exception) {
                Log.w(TAG, "Routed device query failed, ranking outputs instead", e)
            }
        }
        return outputs.maxByOrNull { rank(it.type) }
    }

    /**
     * The rate Android runs the current media output at (for example 48000 for a phone speaker,
     * or the codec rate for Bluetooth). Anything sent at another rate is resampled by Android,
     * or by Oboe before it reaches Android. 0 when unknown.
     */
    fun nativeRate(context: Context): Int {
        val rate = try {
            AudioTrack.getNativeOutputSampleRate(AudioManager.STREAM_MUSIC)
        } catch (e: Exception) {
            0
        }
        if (rate > 0) return rate
        val audioManager = context.getSystemService(AudioManager::class.java) ?: return 0
        return audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull() ?: 0
    }

    /**
     * The rate to open the output at for a track of [trackRate] Hz under Follow Track.
     *
     * - Felicity's own USB DAC driver sets the DAC to the track's rate, so it follows exactly.
     * - When the output runs at the track's rate, it follows exactly and nothing resamples.
     * - A USB device reached through Android follows when it lists the track's rate.
     * - Anything else (phone speaker, wired, Bluetooth) runs at its own fixed rate. Opening at
     *   the track's rate there only makes Oboe or Android resample after Felicity, so the
     *   output opens at the device's rate and Felicity's resampler converts the song once.
     */
    fun followRate(context: Context, trackRate: Int): Int {
        if (trackRate <= 0 || UsbDacManager.isActive) return trackRate
        val native = nativeRate(context)
        if (native <= 0 || native == trackRate) return trackRate
        val device = routedDevice(context)
        if (device != null && isUsb(device.type) && trackRate in device.sampleRates) return trackRate
        return native
    }

    /** A name a person recognizes: "Phone speaker", the headphones' own name, "Wired headphones". */
    fun displayName(device: AudioDeviceInfo?): String {
        if (device == null) return "Unknown"
        return when (device.type) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE -> "Phone speaker"
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Phone earpiece"
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Wired headphones"
            AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired headset"
            AudioDeviceInfo.TYPE_LINE_ANALOG,
            AudioDeviceInfo.TYPE_LINE_DIGITAL -> "Line out"
            AudioDeviceInfo.TYPE_HDMI,
            AudioDeviceInfo.TYPE_HDMI_ARC,
            AudioDeviceInfo.TYPE_HDMI_EARC -> "HDMI"
            else -> device.productName?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: "Audio output"
        }
    }

    private fun isUsb(type: Int): Boolean = type == AudioDeviceInfo.TYPE_USB_DEVICE ||
            type == AudioDeviceInfo.TYPE_USB_HEADSET ||
            type == AudioDeviceInfo.TYPE_USB_ACCESSORY

    private fun rank(type: Int): Int = when (type) {
        AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_USB_HEADSET -> 100
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER -> 80
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> 60
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> 55
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> 10
        else -> 0
    }
}
