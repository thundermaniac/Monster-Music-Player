package app.simple.felicity.shared.models

import java.util.Locale
import kotlin.math.ln

/**
 * Band layouts for the graphic equalizer.
 *
 * The 10-band layout runs on the native fixed ISO octave EQ. The other layouts are
 * sent to the engine as peaking filters at fixed frequencies (see [toPeakingBands]),
 * with a Q that matches the spacing between neighboring bands.
 *
 * @author Hamza417
 */
object GraphicEqLayout {

    const val BANDS_5 = 5
    const val BANDS_10 = 10
    const val BANDS_15 = 15
    const val BANDS_31 = 31

    /** Layout used on new installs and when a saved value is not supported. */
    const val DEFAULT_BAND_COUNT = BANDS_10

    /** Every band count the graphic equalizer supports, smallest first. */
    val SUPPORTED_BAND_COUNTS: IntArray = intArrayOf(BANDS_5, BANDS_10, BANDS_15, BANDS_31)

    private val FREQUENCIES_5 = floatArrayOf(60f, 230f, 910f, 3600f, 14000f)

    /** Must stay in the same order as the native ISO octave bands (31 Hz to 16 kHz). */
    private val FREQUENCIES_10 = floatArrayOf(
            31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f
    )

    /** ISO 2/3-octave centers. */
    private val FREQUENCIES_15 = floatArrayOf(
            25f, 40f, 63f, 100f, 160f, 250f, 400f, 630f,
            1000f, 1600f, 2500f, 4000f, 6300f, 10000f, 16000f
    )

    /** ISO 1/3-octave centers. */
    private val FREQUENCIES_31 = floatArrayOf(
            20f, 25f, 31.5f, 40f, 50f, 63f, 80f, 100f, 125f, 160f, 200f,
            250f, 315f, 400f, 500f, 630f, 800f, 1000f, 1250f, 1600f, 2000f,
            2500f, 3150f, 4000f, 5000f, 6300f, 8000f, 10000f, 12500f, 16000f, 20000f
    )

    /** Returns true when [count] is one of [SUPPORTED_BAND_COUNTS]. */
    fun isSupported(count: Int): Boolean = SUPPORTED_BAND_COUNTS.contains(count)

    /** Returns [count] when it is supported, otherwise [DEFAULT_BAND_COUNT]. */
    fun sanitize(count: Int): Int = if (isSupported(count)) count else DEFAULT_BAND_COUNT

    /** Center frequencies in Hz for the [count]-band layout, lowest first. */
    fun frequenciesFor(count: Int): FloatArray = when (sanitize(count)) {
        BANDS_5 -> FREQUENCIES_5.copyOf()
        BANDS_15 -> FREQUENCIES_15.copyOf()
        BANDS_31 -> FREQUENCIES_31.copyOf()
        else -> FREQUENCIES_10.copyOf()
    }

    /**
     * Q of every peaking filter in the [count]-band layout. Each value matches the
     * bandwidth between neighboring bands: about 1.41 for octave spacing, 2.15 for
     * 2/3-octave and 4.32 for 1/3-octave spacing. The 5-band layout is two octaves apart.
     */
    fun qFor(count: Int): Float = when (sanitize(count)) {
        BANDS_5 -> 0.9f
        BANDS_15 -> 2.15f
        BANDS_31 -> 4.32f
        else -> 1.41f
    }

    /**
     * Maps [gains] measured at [sourceFrequencies] onto [targetFrequencies] with linear
     * interpolation on a log-frequency axis. Targets outside the source range take the
     * nearest edge value.
     */
    fun interpolate(sourceFrequencies: FloatArray, gains: FloatArray, targetFrequencies: FloatArray): FloatArray {
        val n = minOf(sourceFrequencies.size, gains.size)
        if (n == 0) return FloatArray(targetFrequencies.size)
        if (n == 1) return FloatArray(targetFrequencies.size) { gains[0] }

        return FloatArray(targetFrequencies.size) { t ->
            val f = targetFrequencies[t]
            when {
                f <= sourceFrequencies[0] -> gains[0]
                f >= sourceFrequencies[n - 1] -> gains[n - 1]
                else -> {
                    var i = 0
                    while (i < n - 2 && f > sourceFrequencies[i + 1]) i++
                    val x0 = ln(sourceFrequencies[i].toDouble())
                    val x1 = ln(sourceFrequencies[i + 1].toDouble())
                    val frac = ((ln(f.toDouble()) - x0) / (x1 - x0)).toFloat()
                    gains[i] + (gains[i + 1] - gains[i]) * frac
                }
            }
        }
    }

    /**
     * Converts gains from the [fromCount]-band layout to the [toCount]-band layout. Returns a
     * copy (padded or trimmed to [toCount]) when both layouts are the same.
     */
    fun resample(gains: FloatArray, fromCount: Int, toCount: Int): FloatArray {
        val from = sanitize(fromCount)
        val to = sanitize(toCount)
        if (from == to) return FloatArray(to) { gains.getOrElse(it) { 0f } }
        return interpolate(frequenciesFor(from), gains, frequenciesFor(to))
    }

    /**
     * Builds the peaking filters the engine runs for the [count]-band layout, one per
     * entry of [gains].
     */
    fun toPeakingBands(count: Int, gains: FloatArray): List<ParsedBand> {
        val frequencies = frequenciesFor(count)
        val q = qFor(count)
        return frequencies.indices.map { i ->
            ParsedBand(
                    gain = gains.getOrElse(i) { 0f },
                    q = q,
                    frequencyHz = frequencies[i],
                    type = ParsedBand.TYPE_PEAKING
            )
        }
    }

    /**
     * Short frequency label such as "31", "1k" or "12.5k". When [withUnit] is true the
     * unit is appended ("31 Hz", "1 kHz").
     */
    fun formatFrequency(hz: Float, withUnit: Boolean): String {
        return if (hz >= 1000f) {
            val k = hz / 1000f
            val text = if (k % 1f == 0f) k.toInt().toString() else String.format(Locale.US, "%.1f", k)
            if (withUnit) "$text kHz" else "${text}k"
        } else {
            val text = if (hz % 1f == 0f) hz.toInt().toString() else String.format(Locale.US, "%.1f", hz)
            if (withUnit) "$text Hz" else text
        }
    }
}
