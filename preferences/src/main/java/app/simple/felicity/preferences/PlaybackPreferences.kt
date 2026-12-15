package app.simple.felicity.preferences

import androidx.core.content.edit
import app.simple.felicity.manager.SharedPreferences

/**
 * Preferences for playback behavior that sits on top of the decoding/DSP chain:
 * Direct Volume Control (DVC), play/pause/seek fades and audio focus handling.
 *
 * All values are consumed by the engine module (`PlaybackVolumeManager`,
 * `AudioFocusController`, `FelicityPlayerService`), which listens for changes on the
 * shared preferences instance and applies them live.
 */
object PlaybackPreferences {

    // --------------------------------------------------------------------------------------------- //
    // Direct Volume Control

    /** Boolean, default false. Applies the app volume as digital gain and pins the system volume to max. */
    const val DVC_ENABLED = "dvc_enabled"

    /**
     * Boolean, default false. When false DVC is bypassed while the output is Bluetooth so the
     * headset keeps using its own (absolute) volume.
     */
    const val DVC_BLUETOOTH = "dvc_bluetooth"

    /** Int 0..100, default 70. The DVC volume step; 0 = mute. */
    const val DVC_VOLUME = "dvc_volume"

    /** Float 0..6 dB, default 0. Gain reached at volume step 100 (above 0 dB relies on the limiter). */
    const val DVC_MAX_BOOST_DB = "dvc_max_boost_db"

    /** Int, internal. System STREAM_MUSIC index saved when DVC took over; -1 when nothing is saved. */
    const val DVC_SAVED_SYSTEM_VOLUME = "dvc_saved_system_volume"

    // --------------------------------------------------------------------------------------------- //
    // Fades

    /** Int milliseconds 0..2000, default 0 (off). Fade-in when playback starts or resumes. */
    const val FADE_IN_DURATION = "fade_in_duration_ms"

    /** Int milliseconds 0..2000, default 0 (off). Fade-out before pause/stop takes effect. */
    const val FADE_OUT_DURATION = "fade_out_duration_ms"

    /** Int milliseconds 0..2000, default 0 (off). Fade-in after a seek. */
    const val SEEK_FADE_DURATION = "seek_fade_duration_ms"

    /** Int, one of [CURVE_LINEAR], [CURVE_EQUAL_POWER], [CURVE_S_CURVE]. Default [CURVE_EQUAL_POWER]. */
    const val FADE_CURVE = "fade_curve"

    /**
     * Int, one of [CURVE_LINEAR], [CURVE_EQUAL_POWER], [CURVE_S_CURVE]. Default [CURVE_EQUAL_POWER],
     * which is what the crossfade has always used.
     */
    const val CROSSFADE_CURVE = "crossfade_curve"

    // --------------------------------------------------------------------------------------------- //
    // Audio focus

    /** Boolean, default false. Pause on transient "may duck" focus loss (notification sounds) instead of ducking. */
    const val PAUSE_ON_DUCK = "pause_on_duck"

    /** Int percent 20..50, default 20. Volume while ducked. */
    const val DUCK_LEVEL = "duck_level_percent"

    /** Boolean, default true. Resume after a phone/VoIP call ended. */
    const val RESUME_AFTER_CALL = "resume_after_call"

    /** Boolean, default true. Resume after another app's transient focus (navigation prompt, voice note...). */
    const val RESUME_AFTER_TRANSIENT_LOSS = "resume_after_transient_loss"

    /** Boolean, default false. Keep playing whatever other apps do with audio focus. */
    const val IGNORE_AUDIO_FOCUS = "ignore_audio_focus"

    // --------------------------------------------------------------------------------------------- //

    const val CURVE_LINEAR = 0

    /** Quarter sine/cosine; perceived as a logarithmic fade. */
    const val CURVE_EQUAL_POWER = 1

    /** Smoothstep: slow start, fast middle, slow end. */
    const val CURVE_S_CURVE = 2

    const val DEFAULT_DVC_VOLUME = 70
    const val MAX_DVC_BOOST_DB = 6f
    const val MAX_FADE_DURATION_MS = 2000
    const val MIN_DUCK_LEVEL = 20
    const val MAX_DUCK_LEVEL = 50

    // --------------------------------------------------------------------------------------------- //

    fun setDvcEnabled(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(DVC_ENABLED, enabled) }
    }

    fun isDvcEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(DVC_ENABLED, false)
    }

    fun setDvcBluetooth(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(DVC_BLUETOOTH, enabled) }
    }

    fun isDvcBluetoothEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(DVC_BLUETOOTH, false)
    }

    fun setDvcVolume(step: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(DVC_VOLUME, step.coerceIn(0, 100)) }
    }

    fun getDvcVolume(): Int {
        return SharedPreferences.getSharedPreferences().getInt(DVC_VOLUME, DEFAULT_DVC_VOLUME).coerceIn(0, 100)
    }

    fun setDvcMaxBoostDb(db: Float) {
        SharedPreferences.getSharedPreferences().edit { putFloat(DVC_MAX_BOOST_DB, db.coerceIn(0f, MAX_DVC_BOOST_DB)) }
    }

    fun getDvcMaxBoostDb(): Float {
        return SharedPreferences.getSharedPreferences().getFloat(DVC_MAX_BOOST_DB, 0f).coerceIn(0f, MAX_DVC_BOOST_DB)
    }

    fun setDvcSavedSystemVolume(index: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(DVC_SAVED_SYSTEM_VOLUME, index) }
    }

    fun getDvcSavedSystemVolume(): Int {
        return SharedPreferences.getSharedPreferences().getInt(DVC_SAVED_SYSTEM_VOLUME, -1)
    }

    // --------------------------------------------------------------------------------------------- //

    fun setFadeInDuration(ms: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(FADE_IN_DURATION, ms.coerceIn(0, MAX_FADE_DURATION_MS)) }
    }

    fun getFadeInDuration(): Int {
        return SharedPreferences.getSharedPreferences().getInt(FADE_IN_DURATION, 0).coerceIn(0, MAX_FADE_DURATION_MS)
    }

    fun setFadeOutDuration(ms: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(FADE_OUT_DURATION, ms.coerceIn(0, MAX_FADE_DURATION_MS)) }
    }

    fun getFadeOutDuration(): Int {
        return SharedPreferences.getSharedPreferences().getInt(FADE_OUT_DURATION, 0).coerceIn(0, MAX_FADE_DURATION_MS)
    }

    fun setSeekFadeDuration(ms: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(SEEK_FADE_DURATION, ms.coerceIn(0, MAX_FADE_DURATION_MS)) }
    }

    fun getSeekFadeDuration(): Int {
        return SharedPreferences.getSharedPreferences().getInt(SEEK_FADE_DURATION, 0).coerceIn(0, MAX_FADE_DURATION_MS)
    }

    fun setFadeCurve(curve: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(FADE_CURVE, curve) }
    }

    fun getFadeCurve(): Int {
        return SharedPreferences.getSharedPreferences().getInt(FADE_CURVE, CURVE_EQUAL_POWER)
            .coerceIn(CURVE_LINEAR, CURVE_S_CURVE)
    }

    fun setCrossfadeCurve(curve: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(CROSSFADE_CURVE, curve) }
    }

    fun getCrossfadeCurve(): Int {
        return SharedPreferences.getSharedPreferences().getInt(CROSSFADE_CURVE, CURVE_EQUAL_POWER)
            .coerceIn(CURVE_LINEAR, CURVE_S_CURVE)
    }

    // --------------------------------------------------------------------------------------------- //

    fun setPauseOnDuck(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(PAUSE_ON_DUCK, enabled) }
    }

    fun isPauseOnDuckEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(PAUSE_ON_DUCK, false)
    }

    fun setDuckLevel(percent: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(DUCK_LEVEL, percent.coerceIn(MIN_DUCK_LEVEL, MAX_DUCK_LEVEL)) }
    }

    fun getDuckLevel(): Int {
        return SharedPreferences.getSharedPreferences().getInt(DUCK_LEVEL, MIN_DUCK_LEVEL)
            .coerceIn(MIN_DUCK_LEVEL, MAX_DUCK_LEVEL)
    }

    fun setResumeAfterCall(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(RESUME_AFTER_CALL, enabled) }
    }

    fun isResumeAfterCallEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(RESUME_AFTER_CALL, true)
    }

    fun setResumeAfterTransientLoss(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(RESUME_AFTER_TRANSIENT_LOSS, enabled) }
    }

    fun isResumeAfterTransientLossEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(RESUME_AFTER_TRANSIENT_LOSS, true)
    }

    fun setIgnoreAudioFocus(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(IGNORE_AUDIO_FOCUS, enabled) }
    }

    fun isIgnoreAudioFocusEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(IGNORE_AUDIO_FOCUS, false)
    }

    /**
     * True when the audio focus settings differ from what Media3's built-in focus handling does
     * (duck to 20 %, resume after any transient loss), so the app has to manage focus itself.
     */
    fun needsManualAudioFocus(): Boolean {
        return isPauseOnDuckEnabled() ||
                getDuckLevel() != MIN_DUCK_LEVEL ||
                !isResumeAfterCallEnabled() ||
                !isResumeAfterTransientLossEnabled() ||
                isIgnoreAudioFocusEnabled()
    }

    /** True for every key whose change can switch between built-in and manual focus handling. */
    fun isAudioFocusKey(key: String?): Boolean {
        return key == PAUSE_ON_DUCK || key == DUCK_LEVEL || key == RESUME_AFTER_CALL ||
                key == RESUME_AFTER_TRANSIENT_LOSS || key == IGNORE_AUDIO_FOCUS
    }

    /** True for every key that changes the DVC state or gain. */
    fun isDvcKey(key: String?): Boolean {
        return key == DVC_ENABLED || key == DVC_BLUETOOTH || key == DVC_VOLUME || key == DVC_MAX_BOOST_DB
    }
}
