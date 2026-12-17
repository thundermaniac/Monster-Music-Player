package app.simple.felicity.preferences

import androidx.core.content.edit
import app.simple.felicity.manager.SharedPreferences

object AudioPreferences {

    const val AUDIO_DECODER = "audio_decoder"
    const val GAPLESS_PLAYBACK = "gapless_playback"
    const val HIRES_OUTPUT = "hires_output"
    const val SKIP_SILENCE = "skip_silence"
    const val CROSSFADE_DURATION = "crossfade_duration"
    const val CROSSFADE_ENABLED = "crossfade_enabled"
    const val CROSSFADE_MANUAL_SKIP = "crossfade_manual_skip"
    const val IS_STEREO_DOWNMIX_FORCED = "is_stereo_downmix_forced"
    const val MONO_OUTPUT = "mono_output"
    const val CROSSFEED = "crossfeed"
    const val OUTPUT_LIMITER = "output_limiter"
    const val DITHER = "dither"
    const val RESAMPLER_QUALITY = "resampler_quality"
    const val RESAMPLER_CUTOFF = "resampler_cutoff"

    /**
     * Int. Dither flavour, one of the DITHER_TYPE_* values. Replaces the older [DITHER] on/off
     * switch, which is still written so older code paths keep a consistent answer.
     */
    const val DITHER_TYPE = "dither_type"
    const val DITHER_TYPE_OFF = 0
    const val DITHER_TYPE_RECTANGULAR = 1
    const val DITHER_TYPE_TRIANGULAR = 2
    const val DITHER_TYPE_TRIANGULAR_HP = 3
    const val DITHER_TYPE_SHAPED_LIPSHITZ = 4
    const val DITHER_TYPE_SHAPED_F_WEIGHTED = 5
    const val DITHER_TYPE_SHAPED_MODIFIED_E = 6
    const val DITHER_TYPE_SHAPED_IMPROVED_E = 7

    /**
     * Int, Hz. The rate the output runs at; 0 follows each track's own sample rate. Any other
     * value resamples every track to that rate with Felicity's sinc resampler.
     */
    const val OUTPUT_SAMPLE_RATE = "output_sample_rate"
    const val OUTPUT_SAMPLE_RATE_FOLLOW = 0
    val OUTPUT_SAMPLE_RATES = intArrayOf(OUTPUT_SAMPLE_RATE_FOLLOW, 44100, 48000, 88200, 96000, 176400, 192000)

    /**
     * Int. When automatic track changes crossfade: always, only while shuffle is on, or never
     * between consecutive songs of the same album (so gapless albums stay seamless).
     */
    const val CROSSFADE_MODE = "crossfade_mode"
    const val CROSSFADE_MODE_ALWAYS = 0
    const val CROSSFADE_MODE_SHUFFLE_ONLY = 1
    const val CROSSFADE_MODE_SKIP_SAME_ALBUM = 2

    /** Default resampler passband edge: 95% of the lower Nyquist frequency. */
    const val DEFAULT_RESAMPLER_CUTOFF = 0.95f

    /**
     * Resampler quality levels. The native resampler maps them to stopband attenuation:
     * FAST 80 dB, STANDARD 100 dB, HIGH 120 dB, ULTRA 150 dB (SoX "very high"-class).
     */
    const val RESAMPLER_QUALITY_FAST = 16
    const val RESAMPLER_QUALITY_STANDARD = 32
    const val RESAMPLER_QUALITY_HIGH = 64
    const val RESAMPLER_QUALITY_ULTRA = 128
    const val IS_USB_DAC = "is_usb_dac1"

    /**
     * The key used to store the user's chosen audio output sink.
     * The value is one of [SINK_AUDIO_TRACK], [SINK_AAUDIO], or [SINK_OBOE].
     */
    const val OUTPUT_SINK = "output_sink"

    private const val FALLBACK_TO_SW_DECODER = "fallback_to_sw_decoder"

    const val FFT_RESOLUTION = "fft_resolution"

    /**
     * Boolean, default false. When true the output stream asks Android's spatializer to process
     * it (spatialization behavior AUTO). On phones with Dolby Atmos for headphones, or any other
     * system spatial-audio engine, that engine then renders Felicity's output.
     */
    const val SPATIAL_AUDIO = "system_spatial_audio"

    /**
     * Boolean, default true. Announces Felicity's audio session to the system so session-based
     * effects (the phone's Dolby Atmos panel, MiSound, system or third-party equalizers) can
     * attach to it, the same way other players expose their session.
     */
    const val SYSTEM_EFFECTS_SESSION = "system_effects_session"

    // --------------------------------------------------------------------------------------------- //

    const val LOCAL_DECODER = 0
    const val FFMPEG = 1

    /** Standard Android AudioTrack pipeline — the safest and most compatible option. */
    const val SINK_AUDIO_TRACK = 0

    /**
     * AAudio direct-to-HAL path. Bypasses the AudioFlinger mixer for lower latency.
     * Requires API 26 (Android 8.0) or higher.
     */
    const val SINK_AAUDIO = 1

    /**
     * Oboe output path. Google's C++ audio library that automatically picks
     * AAudio on supported devices and falls back to OpenSL ES on older ones.
     */
    const val SINK_OBOE = 2

    const val FFT_RESOLUTION_VERY_LOW = 256
    const val FFT_RESOLUTION_LOW = 512
    const val FFT_RESOLUTION_NORMAL = 1024
    const val FFT_RESOLUTION_HIGH = 2048
    const val FFT_RESOLUTION_ULTRA = 4096

    /**
     * Default crossfade duration in milliseconds.
     */
    const val DEFAULT_CROSSFADE_DURATION = 3000L

    // --------------------------------------------------------------------------------------------- //

    fun setAudioDecoder(decoder: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(AUDIO_DECODER, decoder) }
    }

    /**
     * Felicity's own FFmpeg decoder is the default, as in players with a built-in decoder: every
     * format decodes the same way on every phone, straight to 32-bit float. Formats FFmpeg
     * cannot open still play through the phone's own decoder automatically.
     */
    fun getAudioDecoder(): Int {
        return SharedPreferences.getSharedPreferences().getInt(AUDIO_DECODER, FFMPEG)
    }

    // --------------------------------------------------------------------------------------------- //

    fun setGaplessPlayback(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(GAPLESS_PLAYBACK, enabled) }
    }

    fun isGaplessPlaybackEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(GAPLESS_PLAYBACK, true)
    }

    // --------------------------------------------------------------------------------------------- //

    fun setCrossfadeDuration(durationMs: Long) {
        SharedPreferences.getSharedPreferences().edit {
            putLong(CROSSFADE_DURATION, durationMs)
        }
    }

    fun getCrossfadeDuration(): Long {
        return SharedPreferences.getSharedPreferences()
            .getLong(CROSSFADE_DURATION, DEFAULT_CROSSFADE_DURATION)
    }

    fun setCrossfadeEnabled(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(CROSSFADE_ENABLED, enabled) }
    }

    fun isCrossfadeEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(CROSSFADE_ENABLED, true)
    }

    fun setCrossfadeManualSkip(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(CROSSFADE_MANUAL_SKIP, enabled) }
    }

    fun isCrossfadeManualSkipEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(CROSSFADE_MANUAL_SKIP, true)
    }

    // --------------------------------------------------------------------------------------------- //

    fun setHiresOutput(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(HIRES_OUTPUT, enabled) }
    }

    fun isHiresOutputEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(HIRES_OUTPUT, false)
    }

    // --------------------------------------------------------------------------------------------- //

    fun setSkipSilence(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(SKIP_SILENCE, enabled) }
    }

    fun isSkipSilenceEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(SKIP_SILENCE, false)
    }

    // --------------------------------------------------------------------------------------------- //

    fun setFallbackToSoftwareDecoder(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(FALLBACK_TO_SW_DECODER, enabled) }
    }

    fun isFallbackToSoftwareDecoderEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(FALLBACK_TO_SW_DECODER, true)
    }

    // --------------------------------------------------------------------------------------------- //

    fun setIsStereoDownmixForced(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(IS_STEREO_DOWNMIX_FORCED, enabled) }
    }

    fun isStereoDownmixForced(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(IS_STEREO_DOWNMIX_FORCED, true)
    }

    // --------------------------------------------------------------------------------------------- //

    /** Sums stereo to mono at the end of the effects chain. */
    fun setMonoOutput(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(MONO_OUTPUT, enabled) }
    }

    fun isMonoOutputEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(MONO_OUTPUT, false)
    }

    /** Headphone crossfeed: mixes a little of each channel into the other, like speakers. */
    fun setCrossfeed(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(CROSSFEED, enabled) }
    }

    fun isCrossfeedEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(CROSSFEED, false)
    }

    /** Peak limiter that stops preamp and EQ boosts from clipping. */
    fun setOutputLimiter(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(OUTPUT_LIMITER, enabled) }
    }

    fun isOutputLimiterEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(OUTPUT_LIMITER, false)
    }

    /** TPDF dither when the output is 16-bit or 24-bit integer PCM. */
    fun setDither(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(DITHER, enabled) }
    }

    fun isDitherEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(DITHER, false)
    }

    /** One of the DITHER_TYPE_* values; also keeps the legacy [DITHER] switch in step. */
    fun setDitherType(type: Int) {
        val t = type.coerceIn(DITHER_TYPE_OFF, DITHER_TYPE_SHAPED_IMPROVED_E)
        SharedPreferences.getSharedPreferences().edit {
            putInt(DITHER_TYPE, t)
            putBoolean(DITHER, t != DITHER_TYPE_OFF)
        }
    }

    /** The saved dither flavour; before it was ever chosen, the old switch maps to triangular. */
    fun getDitherType(): Int {
        val prefs = SharedPreferences.getSharedPreferences()
        if (prefs.contains(DITHER_TYPE)) {
            return prefs.getInt(DITHER_TYPE, DITHER_TYPE_OFF).coerceIn(DITHER_TYPE_OFF, DITHER_TYPE_SHAPED_IMPROVED_E)
        }
        return if (isDitherEnabled()) DITHER_TYPE_TRIANGULAR else DITHER_TYPE_OFF
    }

    /** Output sample rate in Hz, or [OUTPUT_SAMPLE_RATE_FOLLOW] to follow each track. */
    fun setOutputSampleRate(rate: Int) {
        val r = if (OUTPUT_SAMPLE_RATES.contains(rate)) rate else OUTPUT_SAMPLE_RATE_FOLLOW
        SharedPreferences.getSharedPreferences().edit { putInt(OUTPUT_SAMPLE_RATE, r) }
    }

    fun getOutputSampleRate(): Int {
        val r = SharedPreferences.getSharedPreferences().getInt(OUTPUT_SAMPLE_RATE, OUTPUT_SAMPLE_RATE_FOLLOW)
        return if (OUTPUT_SAMPLE_RATES.contains(r)) r else OUTPUT_SAMPLE_RATE_FOLLOW
    }

    /** One of the CROSSFADE_MODE_* values. */
    fun setCrossfadeMode(mode: Int) {
        SharedPreferences.getSharedPreferences().edit {
            putInt(CROSSFADE_MODE, mode.coerceIn(CROSSFADE_MODE_ALWAYS, CROSSFADE_MODE_SKIP_SAME_ALBUM))
        }
    }

    fun getCrossfadeMode(): Int {
        return SharedPreferences.getSharedPreferences().getInt(CROSSFADE_MODE, CROSSFADE_MODE_ALWAYS)
                .coerceIn(CROSSFADE_MODE_ALWAYS, CROSSFADE_MODE_SKIP_SAME_ALBUM)
    }

    /** One of the RESAMPLER_QUALITY_* constants. */
    fun setResamplerQuality(quality: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(RESAMPLER_QUALITY, quality) }
    }

    fun getResamplerQuality(): Int {
        return SharedPreferences.getSharedPreferences().getInt(RESAMPLER_QUALITY, RESAMPLER_QUALITY_STANDARD)
    }

    /** Passband edge as a fraction of the lower Nyquist frequency, 0.80..0.995. */
    fun setResamplerCutoff(cutoff: Float) {
        SharedPreferences.getSharedPreferences().edit { putFloat(RESAMPLER_CUTOFF, cutoff.coerceIn(0.80f, 0.995f)) }
    }

    fun getResamplerCutoff(): Float {
        return SharedPreferences.getSharedPreferences().getFloat(RESAMPLER_CUTOFF, DEFAULT_RESAMPLER_CUTOFF)
    }

    /**
     * Saves the user's chosen audio output sink.
     *
     * @param sink One of [SINK_AUDIO_TRACK], [SINK_AAUDIO], or [SINK_OBOE].
     */
    fun setOutputSink(sink: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(OUTPUT_SINK, sink) }
    }

    /**
     * Returns the currently selected audio output sink.
     * Defaults to [SINK_AUDIO_TRACK] (the standard Android pipeline).
     */
    fun getOutputSink(): Int {
        return SharedPreferences.getSharedPreferences().getInt(OUTPUT_SINK, SINK_AUDIO_TRACK)
    }

    /** Convenience check — true when the user chose the AAudio output path. */
    fun isAaudioEnabled(): Boolean = getOutputSink() == SINK_AAUDIO

    /** Convenience check — true when the user chose the Oboe output path. */
    fun isOboeEnabled(): Boolean = getOutputSink() == SINK_OBOE

    // --------------------------------------------------------------------------------------------- //

    fun setFftResolution(resolution: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(FFT_RESOLUTION, resolution) }
    }

    fun getFftResolution(): Int {
        return SharedPreferences.getSharedPreferences().getInt(FFT_RESOLUTION, FFT_RESOLUTION_NORMAL)
    }

    fun shouldShowProcessors(): Boolean {
        return isHiresOutputEnabled().not()
                || isAaudioEnabled()
                || isOboeEnabled()
    }

    /**
     * Should use USB DAC for audio output.
     */
    fun setUsbDac(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(IS_USB_DAC, enabled) }
    }

    fun isUsbDacEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(IS_USB_DAC, false)
    }

    // --------------------------------------------------------------------------------------------- //

    fun setSpatialAudio(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(SPATIAL_AUDIO, enabled) }
    }

    fun isSpatialAudioEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(SPATIAL_AUDIO, false)
    }

    fun setSystemEffectsSession(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(SYSTEM_EFFECTS_SESSION, enabled) }
    }

    fun isSystemEffectsSessionEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(SYSTEM_EFFECTS_SESSION, true)
    }
}
