package app.simple.felicity.analysis

/**
 * Everything [AudioAnalyzer] learned about a single song after decoding it end to end.
 *
 * Levels are linear amplitudes relative to digital full scale (1.0 == 0 dBFS) unless the
 * property name says otherwise; the UI layer is responsible for turning them into dB.
 */
data class AudioAnalysisResult(
        /** MIME type of the compressed audio track, e.g. `audio/flac`. */
        val mime: String,
        /** Sample rate of the decoded PCM in Hz. */
        val sampleRate: Int,
        /** Number of decoded channels. */
        val channelCount: Int,
        /** PCM encoding the decoder produced, one of the `AudioFormat.ENCODING_PCM_*` constants. */
        val decodedEncoding: Int,
        /** Duration of the decoded audio in microseconds, derived from the frame count. */
        val durationUs: Long,
        /** Absolute sample peak per channel. */
        val peak: FloatArray,
        /** RMS level per channel. */
        val rms: FloatArray,
        /** RMS level over all channels combined. */
        val overallRms: Float,
        /** Mean sample value per channel (DC offset). */
        val dcOffset: FloatArray,
        /** DR value per channel, null when the track is too short to measure. */
        val drPerChannel: FloatArray?,
        /** Number of samples that belong to runs of 2+ consecutive full-scale samples. */
        val clippedSamples: Long,
        /** Averaged power spectrum in dB, [AudioAnalyzer.FFT_SIZE] / 2 + 1 bins from 0 Hz to Nyquist. */
        val spectrumDb: FloatArray,
        /** Estimated highest frequency carrying real content, in Hz. */
        val bandwidthHz: Float,
        /** True when the spectrum falls off a cliff right above [bandwidthHz]. */
        val sharpCutoff: Boolean,
        /** Heuristic conclusion about the source quality. */
        val verdict: Verdict
) {

    /** Highest sample peak across all channels. */
    val overallPeak: Float
        get() = peak.maxOrNull() ?: 0f

    /** Official-style DR value: the rounded mean of the per channel values. */
    val dynamicRange: Int?
        get() = drPerChannel?.takeIf { it.isNotEmpty() }?.let { Math.round(it.average()).toInt() }

    enum class Verdict {
        /** Nothing suspicious found. */
        CLEAN,

        /** The file is a lossy format, so a high frequency cutoff is expected and fine. */
        LOSSY_FORMAT,

        /** A lossless container with a lossy-encoder style cutoff, likely a transcode. */
        LIKELY_TRANSCODE,

        /** A high sample rate file with nothing above ~22 kHz, likely upsampled. */
        LIKELY_UPSAMPLED,

        /** The track is digital silence, nothing to judge. */
        SILENT
    }

    // FloatArray properties don't play well with the generated data class equality,
    // but nothing compares results, so identity semantics are fine here.
    override fun equals(other: Any?): Boolean = this === other
    override fun hashCode(): Int = System.identityHashCode(this)
}
