package app.simple.felicity.preferences

import androidx.core.content.edit
import app.simple.felicity.manager.SharedPreferences

/**
 * Saved settings for the native sound effects: Spatial Audio, Bass Enhance, Clarity,
 * Loudness and Volume Leveler. Every strength-like value is stored as an Int so it maps
 * straight onto a slider; the engine side converts to its own ranges.
 */
object EffectsPreferences {

    const val SPATIAL_ENABLED = "effects_spatial_enabled"
    const val SPATIAL_AMOUNT = "effects_spatial_amount"
    const val SPATIAL_ROOM_SIZE = "effects_spatial_room_size"

    const val BASS_ENHANCE_ENABLED = "effects_bass_enhance_enabled"
    const val BASS_ENHANCE_AMOUNT = "effects_bass_enhance_amount"
    const val BASS_ENHANCE_CUTOFF = "effects_bass_enhance_cutoff"

    const val CLARITY_ENABLED = "effects_clarity_enabled"
    const val CLARITY_AMOUNT = "effects_clarity_amount"

    const val LOUDNESS_ENABLED = "effects_loudness_enabled"
    const val LOUDNESS_LEVEL = "effects_loudness_level"

    const val LEVELER_ENABLED = "effects_leveler_enabled"
    const val LEVELER_AMOUNT = "effects_leveler_amount"
    const val LEVELER_TARGET = "effects_leveler_target"

    // --------------------------------------------------------------------------------------------- //

    /** Percent sliders: 0..100. */
    const val AMOUNT_MIN = 0
    const val AMOUNT_MAX = 100

    /** Bass Enhance cutoff in Hz. */
    const val BASS_CUTOFF_MIN = 60
    const val BASS_CUTOFF_MAX = 150

    /** Volume Leveler target RMS level in dBFS. */
    const val LEVELER_TARGET_MIN = -30
    const val LEVELER_TARGET_MAX = -10

    const val DEFAULT_SPATIAL_AMOUNT = 50
    const val DEFAULT_SPATIAL_ROOM_SIZE = 40
    const val DEFAULT_BASS_ENHANCE_AMOUNT = 50
    const val DEFAULT_BASS_ENHANCE_CUTOFF = 100
    const val DEFAULT_CLARITY_AMOUNT = 40
    const val DEFAULT_LOUDNESS_LEVEL = 60
    const val DEFAULT_LEVELER_AMOUNT = 50
    const val DEFAULT_LEVELER_TARGET = -18

    /** Every key in this object, so listeners can cheaply ignore unrelated changes. */
    val ALL_KEYS: Set<String> = setOf(
            SPATIAL_ENABLED, SPATIAL_AMOUNT, SPATIAL_ROOM_SIZE,
            BASS_ENHANCE_ENABLED, BASS_ENHANCE_AMOUNT, BASS_ENHANCE_CUTOFF,
            CLARITY_ENABLED, CLARITY_AMOUNT,
            LOUDNESS_ENABLED, LOUDNESS_LEVEL,
            LEVELER_ENABLED, LEVELER_AMOUNT, LEVELER_TARGET
    )

    // --------------------------------------------------------------------------------------------- //

    fun setSpatialEnabled(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(SPATIAL_ENABLED, enabled) }
    }

    fun isSpatialEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(SPATIAL_ENABLED, false)
    }

    fun setSpatialAmount(amount: Int) {
        SharedPreferences.getSharedPreferences().edit {
            putInt(SPATIAL_AMOUNT, amount.coerceIn(AMOUNT_MIN, AMOUNT_MAX))
        }
    }

    fun getSpatialAmount(): Int {
        return SharedPreferences.getSharedPreferences().getInt(SPATIAL_AMOUNT, DEFAULT_SPATIAL_AMOUNT)
            .coerceIn(AMOUNT_MIN, AMOUNT_MAX)
    }

    fun setSpatialRoomSize(size: Int) {
        SharedPreferences.getSharedPreferences().edit {
            putInt(SPATIAL_ROOM_SIZE, size.coerceIn(AMOUNT_MIN, AMOUNT_MAX))
        }
    }

    fun getSpatialRoomSize(): Int {
        return SharedPreferences.getSharedPreferences().getInt(SPATIAL_ROOM_SIZE, DEFAULT_SPATIAL_ROOM_SIZE)
            .coerceIn(AMOUNT_MIN, AMOUNT_MAX)
    }

    // --------------------------------------------------------------------------------------------- //

    fun setBassEnhanceEnabled(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(BASS_ENHANCE_ENABLED, enabled) }
    }

    fun isBassEnhanceEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(BASS_ENHANCE_ENABLED, false)
    }

    fun setBassEnhanceAmount(amount: Int) {
        SharedPreferences.getSharedPreferences().edit {
            putInt(BASS_ENHANCE_AMOUNT, amount.coerceIn(AMOUNT_MIN, AMOUNT_MAX))
        }
    }

    fun getBassEnhanceAmount(): Int {
        return SharedPreferences.getSharedPreferences().getInt(BASS_ENHANCE_AMOUNT, DEFAULT_BASS_ENHANCE_AMOUNT)
            .coerceIn(AMOUNT_MIN, AMOUNT_MAX)
    }

    fun setBassEnhanceCutoff(hz: Int) {
        SharedPreferences.getSharedPreferences().edit {
            putInt(BASS_ENHANCE_CUTOFF, hz.coerceIn(BASS_CUTOFF_MIN, BASS_CUTOFF_MAX))
        }
    }

    fun getBassEnhanceCutoff(): Int {
        return SharedPreferences.getSharedPreferences().getInt(BASS_ENHANCE_CUTOFF, DEFAULT_BASS_ENHANCE_CUTOFF)
            .coerceIn(BASS_CUTOFF_MIN, BASS_CUTOFF_MAX)
    }

    // --------------------------------------------------------------------------------------------- //

    fun setClarityEnabled(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(CLARITY_ENABLED, enabled) }
    }

    fun isClarityEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(CLARITY_ENABLED, false)
    }

    fun setClarityAmount(amount: Int) {
        SharedPreferences.getSharedPreferences().edit {
            putInt(CLARITY_AMOUNT, amount.coerceIn(AMOUNT_MIN, AMOUNT_MAX))
        }
    }

    fun getClarityAmount(): Int {
        return SharedPreferences.getSharedPreferences().getInt(CLARITY_AMOUNT, DEFAULT_CLARITY_AMOUNT)
            .coerceIn(AMOUNT_MIN, AMOUNT_MAX)
    }

    // --------------------------------------------------------------------------------------------- //

    fun setLoudnessEnabled(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(LOUDNESS_ENABLED, enabled) }
    }

    fun isLoudnessEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(LOUDNESS_ENABLED, false)
    }

    /** Listening level 0..100: lower means quieter listening and more compensation. */
    fun setLoudnessLevel(level: Int) {
        SharedPreferences.getSharedPreferences().edit {
            putInt(LOUDNESS_LEVEL, level.coerceIn(AMOUNT_MIN, AMOUNT_MAX))
        }
    }

    fun getLoudnessLevel(): Int {
        return SharedPreferences.getSharedPreferences().getInt(LOUDNESS_LEVEL, DEFAULT_LOUDNESS_LEVEL)
            .coerceIn(AMOUNT_MIN, AMOUNT_MAX)
    }

    // --------------------------------------------------------------------------------------------- //

    fun setLevelerEnabled(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(LEVELER_ENABLED, enabled) }
    }

    fun isLevelerEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(LEVELER_ENABLED, false)
    }

    fun setLevelerAmount(amount: Int) {
        SharedPreferences.getSharedPreferences().edit {
            putInt(LEVELER_AMOUNT, amount.coerceIn(AMOUNT_MIN, AMOUNT_MAX))
        }
    }

    fun getLevelerAmount(): Int {
        return SharedPreferences.getSharedPreferences().getInt(LEVELER_AMOUNT, DEFAULT_LEVELER_AMOUNT)
            .coerceIn(AMOUNT_MIN, AMOUNT_MAX)
    }

    /** Target RMS level in dBFS, -30..-10. */
    fun setLevelerTarget(db: Int) {
        SharedPreferences.getSharedPreferences().edit {
            putInt(LEVELER_TARGET, db.coerceIn(LEVELER_TARGET_MIN, LEVELER_TARGET_MAX))
        }
    }

    fun getLevelerTarget(): Int {
        return SharedPreferences.getSharedPreferences().getInt(LEVELER_TARGET, DEFAULT_LEVELER_TARGET)
            .coerceIn(LEVELER_TARGET_MIN, LEVELER_TARGET_MAX)
    }
}
