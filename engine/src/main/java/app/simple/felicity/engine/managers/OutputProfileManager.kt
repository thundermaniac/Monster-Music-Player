package app.simple.felicity.engine.managers

import android.media.AudioDeviceInfo
import android.util.Log
import app.simple.felicity.preferences.OutputProfilePreferences

/**
 * Swaps equalizer state between per-output profiles when the active output device changes.
 *
 * Driven by [app.simple.felicity.engine.services.FelicityPlayerService] from its existing
 * output-device detection hooks. All work happens on the main thread.
 */
object OutputProfileManager {

    private const val TAG = "OutputProfileManager"

    /** Maps an output device to one of the [OutputProfilePreferences] categories. */
    fun categoryOf(device: AudioDeviceInfo?): String {
        return when (device?.type) {
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_BLE_BROADCAST -> OutputProfilePreferences.CATEGORY_BLUETOOTH
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_ACCESSORY -> OutputProfilePreferences.CATEGORY_USB_DAC
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_LINE_ANALOG,
            AudioDeviceInfo.TYPE_LINE_DIGITAL,
            AudioDeviceInfo.TYPE_AUX_LINE -> OutputProfilePreferences.CATEGORY_WIRED
            else -> OutputProfilePreferences.CATEGORY_SPEAKER
        }
    }

    /**
     * Called whenever the active output device may have changed. If the category differs from
     * the one the live EQ belongs to, the live EQ is saved into the old category and the new
     * category's profile (if any) is loaded.
     */
    fun onOutputDeviceChanged(device: AudioDeviceInfo?) {
        if (!OutputProfilePreferences.isPerOutputProfilesEnabled()) return

        val newCategory = categoryOf(device)
        val oldCategory = OutputProfilePreferences.getLastCategory()
        if (oldCategory == newCategory) return

        // Record the new owner first so any re-entrant call sees no change and returns early.
        OutputProfilePreferences.setLastCategory(newCategory)

        if (oldCategory != null) {
            OutputProfilePreferences.saveCurrentInto(oldCategory)
        }

        val restored = OutputProfilePreferences.restoreInto(newCategory)
        Log.i(TAG, "Output changed $oldCategory -> $newCategory (profile restored: $restored)")
    }

    /**
     * Called when the per-output switch is flipped. Enabling it makes the current EQ the
     * profile of the current output; nothing is swapped.
     */
    fun onFeatureToggled(device: AudioDeviceInfo?) {
        if (OutputProfilePreferences.isPerOutputProfilesEnabled()) {
            val category = categoryOf(device)
            OutputProfilePreferences.setLastCategory(category)
            OutputProfilePreferences.saveCurrentInto(category)
        } else {
            OutputProfilePreferences.setLastCategory(null)
        }
    }
}
