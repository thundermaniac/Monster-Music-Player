package app.simple.felicity.shared.models

data class ParsedBand(
        val gain: Float,
        val q: Float,
        val frequencyHz: Float,
        val color: Int = 0,
        val type: Int = 0,
        /** Disabled bands stay in the band list but are never sent to the engine. */
        val enabled: Boolean = true
) {
    companion object {
        /** Most parametric bands the native DSP engine runs (kDspMaxEqBands in dsp-engine.h). */
        const val MAX_PEQ_BANDS = 64

        // Filter shapes, stored in the low 8 bits of [type]. Must match kPeqType* in dsp-engine.h.
        const val TYPE_PEAKING = 0
        const val TYPE_LOW_SHELF = 1
        const val TYPE_HIGH_SHELF = 2
        const val TYPE_LOW_PASS = 3
        const val TYPE_HIGH_PASS = 4
        const val TYPE_BAND_PASS = 5
        const val TYPE_NOTCH = 6

        // Channel, stored in bits 8-9 of [type]. Must match kPeqChannel* in dsp-engine.h.
        const val CHANNEL_BOTH = 0
        const val CHANNEL_LEFT = 1
        const val CHANNEL_RIGHT = 2
        private const val CHANNEL_SHIFT = 8

        /** Packs a filter shape and a channel into one [type] value. */
        fun packType(shape: Int, channel: Int): Int = (shape and 0xFF) or ((channel and 0x3) shl CHANNEL_SHIFT)

        /** Filter shape part of a packed [type]. */
        fun shapeOf(type: Int): Int = type and 0xFF

        /** Channel part of a packed [type]. */
        fun channelOf(type: Int): Int = (type shr CHANNEL_SHIFT) and 0x3
    }
}
