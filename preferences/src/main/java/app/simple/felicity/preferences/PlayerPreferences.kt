package app.simple.felicity.preferences

import androidx.core.content.edit
import app.simple.felicity.manager.SharedPreferences

/**
 * Persisted preferences that control the music player's runtime behavior,
 * including repeat mode, visualizer visibility, and visualizer rendering mode.
 *
 * @author Hamza417
 */
object PlayerPreferences {

    private const val SHOW_LYRICS = "show_lyrics"

    const val REPEAT_MODE = "repeat_mode"

    /** SharedPreferences key for the visualizer enabled/disabled toggle. */
    const val VISUALIZER_ENABLED = "visualizer_enabled"

    /** SharedPreferences key for the waveform seekbar display mode (int, maps to WaveformSeekbar mode constants). */
    const val WAVEFORM_MODE = "waveform_mode_int"

    const val PCM_INFO_MODE = "pcm_info_mode"

    const val PCM_INFO_MODE_SAMPLING_RATE = 0
    const val PCM_INFO_MODE_BITRATE = 1
    const val PCM_INFO_MODE_QUALITY = 2

    const val SLEEP_TIMER_ACTION = "sleep_timer_action"

    const val SLEEP_TIMER_ACTION_PAUSE = 0
    const val SLEEP_TIMER_ACTION_SHUTDOWN = 1

    private const val FINISH_LAST_SONG = "finish_last_song"

    /** SharedPreferences key for what fills the player screen behind the album art. */
    const val PLAYER_BACKGROUND = "player_background_style"

    const val PLAYER_BACKGROUND_BLUR = 0
    const val PLAYER_BACKGROUND_GRADIENT = 1
    const val PLAYER_BACKGROUND_RADIAL = 2
    const val PLAYER_BACKGROUND_PLAIN = 3

    /** SharedPreferences key for how soft the blurred album-art background is. */
    const val PLAYER_BLUR_STRENGTH = "player_blur_strength"

    const val BLUR_STRENGTH_LIGHT = 0
    const val BLUR_STRENGTH_MEDIUM = 1
    const val BLUR_STRENGTH_STRONG = 2

    /** SharedPreferences key for the animation used when swiping between album covers. */
    const val ALBUM_ART_TRANSITION = "album_art_transition"

    const val TRANSITION_SLIDE = 0
    const val TRANSITION_FADE = 1
    const val TRANSITION_CUBE = 2
    const val TRANSITION_DEPTH = 3
    const val TRANSITION_FLIP = 4

    fun getPlayerBackground(): Int {
        return SharedPreferences.getSharedPreferences().getInt(PLAYER_BACKGROUND, PLAYER_BACKGROUND_BLUR)
    }

    fun setPlayerBackground(value: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(PLAYER_BACKGROUND, value) }
    }

    fun getBlurStrength(): Int {
        return SharedPreferences.getSharedPreferences().getInt(PLAYER_BLUR_STRENGTH, BLUR_STRENGTH_STRONG)
    }

    fun setBlurStrength(value: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(PLAYER_BLUR_STRENGTH, value) }
    }

    /** Stack-blur radius for the current [getBlurStrength]; strong matches the original look. */
    fun getBlurRadius(): Int {
        return when (getBlurStrength()) {
            BLUR_STRENGTH_LIGHT -> 14
            BLUR_STRENGTH_MEDIUM -> 32
            else -> 64
        }
    }

    fun getAlbumArtTransition(): Int {
        return SharedPreferences.getSharedPreferences().getInt(ALBUM_ART_TRANSITION, TRANSITION_SLIDE)
    }

    fun setAlbumArtTransition(value: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(ALBUM_ART_TRANSITION, value) }
    }

    fun setFinishLastSong(value: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(FINISH_LAST_SONG, value) }
    }

    fun isFinishLastSong(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(FINISH_LAST_SONG, false)
    }

    fun setRepeatMode(value: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(REPEAT_MODE, value) }
    }

    fun getRepeatMode(): Int {
        return SharedPreferences.getSharedPreferences().getInt(REPEAT_MODE, 0)
    }

    /**
     * Persists whether the visualizer overlay should be shown in the player.
     *
     * @param value `true` to show the visualizer, `false` to hide it.
     */
    fun setVisualizerEnabled(value: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(VISUALIZER_ENABLED, value) }
    }

    /**
     * Returns whether the visualizer overlay is currently enabled.
     * Defaults to `true` if the preference has not been set yet.
     */
    fun isVisualizerEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(VISUALIZER_ENABLED, true)
    }

    /**
     * Persists the waveform seekbar display mode.
     * Use the mode constants defined in [app.simple.felicity.decorations.seekbars.WaveformSeekbar].
     *
     * @param value one of `WAVEFORM_MODE_HALF`, `WAVEFORM_MODE_FULL`, or `WAVEFORM_MODE_REFLECTION`
     */
    fun setWaveformMode(value: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(WAVEFORM_MODE, value) }
    }

    /**
     * Returns the persisted waveform seekbar display mode.
     * Defaults to `WAVEFORM_MODE_HALF` (0) if the preference has not been set yet.
     */
    fun getWaveformMode(): Int {
        return SharedPreferences.getSharedPreferences().getInt(WAVEFORM_MODE, 0)
    }

    fun setPcmInfoMode(value: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(PCM_INFO_MODE, value) }
    }

    fun getPcmInfoMode(): Int {
        return SharedPreferences.getSharedPreferences().getInt(PCM_INFO_MODE, PCM_INFO_MODE_QUALITY)
    }

    fun setShowLyrics(value: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(SHOW_LYRICS, value) }
    }

    fun isShowLyrics(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(SHOW_LYRICS, true)
    }

    fun setSleepTimerAction(value: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(SLEEP_TIMER_ACTION, value) }
    }

    fun getSleepTimerAction(): Int {
        return SharedPreferences.getSharedPreferences().getInt(SLEEP_TIMER_ACTION, SLEEP_TIMER_ACTION_PAUSE)
    }

    fun isQueueLocked(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean("queue_locked", false)
    }

    fun setQueueLocked(value: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean("queue_locked", value) }
    }
}