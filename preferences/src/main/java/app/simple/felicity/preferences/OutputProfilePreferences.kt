package app.simple.felicity.preferences

import androidx.core.content.edit
import app.simple.felicity.manager.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * Per-output equalizer profiles (speaker, wired, Bluetooth, USB DAC).
 *
 * When [PER_OUTPUT_PROFILES] is on, the engine saves the current equalizer state into the
 * profile of the output that is being left and loads the profile of the output that became
 * active. Each profile is one JSON string stored under [PROFILE_KEY_PREFIX] + category.
 */
object OutputProfilePreferences {

    const val PER_OUTPUT_PROFILES = "per_output_profiles"

    /** The output category the live equalizer state currently belongs to. */
    const val LAST_OUTPUT_CATEGORY = "output_profile_last_category"

    const val PROFILE_KEY_PREFIX = "output_profile_"

    const val CATEGORY_SPEAKER = "SPEAKER"
    const val CATEGORY_WIRED = "WIRED"
    const val CATEGORY_BLUETOOTH = "BLUETOOTH"
    const val CATEGORY_USB_DAC = "USB_DAC"

    private const val GRAPHIC_BAND_COUNT = 10

    private const val JSON_ENABLED = "enabled"
    private const val JSON_MODE = "mode"
    private const val JSON_PREAMP = "preamp"
    private const val JSON_BASS = "bass"
    private const val JSON_TREBLE = "treble"
    private const val JSON_BANDS = "bands"
    private const val JSON_PEQ = "peq"

    fun setPerOutputProfilesEnabled(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit {
            putBoolean(PER_OUTPUT_PROFILES, enabled)
            // Forget which output owned the live EQ so a later re-enable never swaps on stale state.
            if (!enabled) remove(LAST_OUTPUT_CATEGORY)
        }
    }

    fun isPerOutputProfilesEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(PER_OUTPUT_PROFILES, false)
    }

    fun setLastCategory(category: String?) {
        SharedPreferences.getSharedPreferences().edit { putString(LAST_OUTPUT_CATEGORY, category) }
    }

    fun getLastCategory(): String? {
        return SharedPreferences.getSharedPreferences().getString(LAST_OUTPUT_CATEGORY, null)
    }

    fun getProfile(category: String): String? {
        return SharedPreferences.getSharedPreferences().getString(PROFILE_KEY_PREFIX + category, null)
    }

    fun setProfile(category: String, json: String) {
        SharedPreferences.getSharedPreferences().edit { putString(PROFILE_KEY_PREFIX + category, json) }
    }

    /**
     * Saves the current equalizer state from [EqualizerPreferences] into [category]'s profile.
     */
    fun saveCurrentInto(category: String) {
        val json = JSONObject()
        json.put(JSON_ENABLED, EqualizerPreferences.isEqEnabled())
        json.put(JSON_MODE, EqualizerPreferences.getEqMode())
        json.put(JSON_PREAMP, EqualizerPreferences.getPreampDb().toDouble())
        json.put(JSON_BASS, EqualizerPreferences.getBassDb().toDouble())
        json.put(JSON_TREBLE, EqualizerPreferences.getTrebleDb().toDouble())
        val bands = JSONArray()
        EqualizerPreferences.getAllBandGains().forEach { bands.put(it.toDouble()) }
        json.put(JSON_BANDS, bands)
        EqualizerPreferences.getPeqBandsRaw()?.let { json.put(JSON_PEQ, it) }
        setProfile(category, json.toString())
    }

    /**
     * Writes [category]'s saved profile into [EqualizerPreferences] in a single batch so the
     * existing preference listeners re-apply it. Only keys whose value actually changes fire
     * listeners, and none of those listeners write equalizer preferences back, so this cannot
     * recurse.
     *
     * @return false when [category] has no saved profile yet (the current values are kept).
     */
    fun restoreInto(category: String): Boolean {
        val raw = getProfile(category) ?: return false
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return false

        SharedPreferences.getSharedPreferences().edit {
            putBoolean(EqualizerPreferences.EQ_ENABLED, json.optBoolean(JSON_ENABLED, true))
            putString(EqualizerPreferences.EQ_MODE,
                      json.optString(JSON_MODE, EqualizerPreferences.EQ_MODE_GRAPHIC))
            putFloat(EqualizerPreferences.PREAMP_DB,
                     json.optDouble(JSON_PREAMP, 0.0).toFloat().coerceIn(-15f, 15f))
            putFloat(EqualizerPreferences.BASS_DB,
                     json.optDouble(JSON_BASS, 0.0).toFloat().coerceIn(-12f, 12f))
            putFloat(EqualizerPreferences.TREBLE_DB,
                     json.optDouble(JSON_TREBLE, 0.0).toFloat().coerceIn(-12f, 12f))

            val bands = json.optJSONArray(JSON_BANDS)
            for (i in 0 until GRAPHIC_BAND_COUNT) {
                val gain = bands?.optDouble(i, 0.0)?.toFloat() ?: 0f
                putFloat(EqualizerPreferences.EQ_BAND_KEY_PREFIX + i,
                         (if (gain.isNaN()) 0f else gain).coerceIn(-15f, 15f))
            }

            if (json.has(JSON_PEQ)) {
                putString(EqualizerPreferences.PEQ_BANDS_RAW, json.optString(JSON_PEQ))
            } else {
                remove(EqualizerPreferences.PEQ_BANDS_RAW)
            }
        }
        return true
    }
}
