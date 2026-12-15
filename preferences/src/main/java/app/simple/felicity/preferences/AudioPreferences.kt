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

    fun getAudioDecoder(): Int {
        return SharedPreferences.getSharedPreferences().getInt(AUDIO_DECODER, LOCAL_DECODER)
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
}
