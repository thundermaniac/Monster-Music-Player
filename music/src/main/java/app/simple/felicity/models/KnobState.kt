package app.simple.felicity.models

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * State for a knob row in the settings list: a value between [min] and [max] shown on a round
 * knob, with its formatted value drawn in the middle of the knob.
 *
 * The knob itself always travels 0..100; this class maps that travel to the real value. With
 * [logarithmic] the travel is spread evenly over octaves, which suits frequencies. [step] snaps
 * the value (0 = no snapping). [centerSnap] makes the knob click into its middle position,
 * which is useful for ranges centred on a neutral value such as 0 dB.
 *
 * @property value       Current value.
 * @property default     Value restored by a long press on the row.
 * @property startLabel  Small label at the minimum end of the arc.
 * @property endLabel    Small label at the maximum end of the arc.
 * @property label       Formats a value for display inside the knob.
 * @property onChange    Called with the snapped value whenever the user moves the knob to a new value.
 */
data class KnobState(
        val value: Float,
        val min: Float,
        val max: Float,
        val default: Float,
        val step: Float = 0f,
        val logarithmic: Boolean = false,
        val centerSnap: Boolean = false,
        val startLabel: String = "",
        val endLabel: String = "",
        val label: (Float) -> String,
        val onChange: (Float) -> Unit,
) {

    /** Maps a value to the knob's 0..100 travel. */
    fun toKnob(v: Float): Float {
        val c = v.coerceIn(min, max)
        val t = if (logarithmic && min > 0f) {
            ln(c / min) / ln(max / min)
        } else {
            (c - min) / (max - min)
        }
        return (t * 100f).coerceIn(0f, 100f)
    }

    /** Maps the knob's 0..100 travel back to a value, snapped to [step]. */
    fun fromKnob(k: Float): Float {
        val t = (k / 100f).coerceIn(0f, 1f)
        val raw = if (logarithmic && min > 0f) {
            min * exp(t * ln(max / min))
        } else {
            min + t * (max - min)
        }
        return snap(raw)
    }

    private fun snap(v: Float): Float {
        if (step <= 0f) return v.coerceIn(min, max)
        val snapped = min + ((v - min) / step).roundToInt() * step
        return snapped.coerceIn(min, max)
    }
}
