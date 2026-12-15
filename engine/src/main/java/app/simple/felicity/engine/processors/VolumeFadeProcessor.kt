package app.simple.felicity.engine.processors

import androidx.annotation.OptIn
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import app.simple.felicity.engine.utils.PcmUtils
import app.simple.felicity.preferences.PlaybackPreferences
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * Post-mix gain stage for Direct Volume Control, play/pause/seek fades and manual ducking.
 *
 * The output gain is the product of three independent parts, all computed in double precision:
 *  - **volume**: the DVC gain. Changes are smoothed per sample with a one-pole filter so moving
 *    the volume never produces zipper noise.
 *  - **duck**: the audio focus ducking gain, smoothed the same way.
 *  - **fade**: a ramp with a selectable curve (linear, equal-power, S-curve) used for fades.
 *    A finished fade holds its target level, so a fade-out keeps the output silent until the
 *    next fade request (see [requestFade]).
 *
 * Placed directly before [NativeDspAudioProcessor] so the native output limiter still sees (and
 * catches) any DVC boost above 0 dB. Note that a boost on integer PCM is clamped by
 * [PcmUtils.writeFloat] before the limiter can see it; only float output keeps the headroom.
 *
 * Parameters are written from any thread (volatile/atomic); audio is processed on the single
 * thread that drives the sink, through either [queueInput] (AudioTrack path) or
 * [processInPlace] (direct USB/AAudio/Oboe paths, where Media3's processor chain is not run).
 */
@OptIn(UnstableApi::class)
class VolumeFadeProcessor : BaseAudioProcessor() {

    /**
     * A fade requested by the application thread and picked up by the audio thread.
     *
     * @param startGain    Gain to start from, or NaN to start from the current fade gain.
     * @param waitForSignal Hold [startGain] until the first non-silent frame arrives, so a fade-in
     *                     is not consumed by silence while the pipeline is still starting up.
     */
    private class FadeRequest(
            val id: Int,
            val startGain: Double,
            val targetGain: Double,
            val durationMs: Int,
            val curve: Int,
            val waitForSignal: Boolean
    )

    // ---- written by any thread ---------------------------------------------------------------- //

    @Volatile
    private var targetVolume = 1.0

    @Volatile
    private var targetDuck = 1.0

    private val pendingFade = AtomicReference<FadeRequest?>(null)
    private val fadeIds = AtomicInteger(0)

    /**
     * Called on the audio thread with the id returned by [requestFade] when that fade reached its
     * target. Must not block; post to another thread for any real work.
     */
    @Volatile
    var onFadeFinished: ((Int) -> Unit)? = null

    // ---- audio thread only -------------------------------------------------------------------- //

    private var sampleRate = 48_000
    private var smoothCoef = smoothingCoefficient(48_000)

    private var currentVolume = 1.0
    private var currentDuck = 1.0
    private var fadeGain = 1.0

    private var fadeActive = false
    private var fadeWaiting = false
    private var fadeId = 0
    private var fadeStart = 1.0
    private var fadeTarget = 1.0
    private var fadeCurve = PlaybackPreferences.CURVE_EQUAL_POWER
    private var fadeTotalFrames = 1L
    private var fadeDoneFrames = 0L

    private var frameScratch = DoubleArray(8)

    // ------------------------------------------------------------------------------------------ //
    // Control API (any thread)
    // ------------------------------------------------------------------------------------------ //

    /** Sets the DVC gain (linear, 0 = mute). Smoothed on the audio thread. */
    fun setVolumeGain(linear: Double) {
        targetVolume = linear.coerceIn(0.0, MAX_LINEAR_GAIN)
    }

    /** Sets the ducking gain (linear, 1 = not ducked). Smoothed on the audio thread. */
    fun setDuckGain(linear: Double) {
        targetDuck = linear.coerceIn(0.0, 1.0)
    }

    /**
     * Starts a new fade, replacing any running one. A [durationMs] of 0 jumps to [targetGain].
     *
     * @return The id passed to [onFadeFinished] when this fade completes.
     */
    fun requestFade(
            targetGain: Double,
            durationMs: Int,
            curve: Int,
            startGain: Double = Double.NaN,
            waitForSignal: Boolean = false
    ): Int {
        val id = fadeIds.incrementAndGet()
        pendingFade.set(FadeRequest(id, startGain, targetGain.coerceIn(0.0, 1.0),
                                    durationMs.coerceAtLeast(0), curve, waitForSignal))
        return id
    }

    // ------------------------------------------------------------------------------------------ //
    // AudioProcessor
    // ------------------------------------------------------------------------------------------ //

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (!PcmUtils.isEncodingSupported(inputAudioFormat.encoding)) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        updateSampleRate(inputAudioFormat.sampleRate)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val buffer = replaceOutputBuffer(remaining)
        pickUpPendingFade()

        if (isUnity()) {
            buffer.put(inputBuffer)
            buffer.flip()
            return
        }

        val encoding = inputAudioFormat.encoding
        val channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        val frameSize = PcmUtils.bytesPerSample(encoding) * channels
        if (frameScratch.size < channels) frameScratch = DoubleArray(channels)
        val frame = frameScratch

        while (inputBuffer.remaining() >= frameSize) {
            var peak = 0.0
            for (c in 0 until channels) {
                val s = PcmUtils.readFloat(inputBuffer, encoding).toDouble()
                frame[c] = s
                val a = abs(s)
                if (a > peak) peak = a
            }
            val gain = nextFrameGain(peak)
            for (c in 0 until channels) {
                PcmUtils.writeFloat(buffer, (frame[c] * gain).toFloat(), encoding)
            }
        }
        // Copy any trailing partial frame untouched (should not happen with well-formed input).
        while (inputBuffer.hasRemaining()) buffer.put(inputBuffer.get())

        buffer.flip()
    }

    /**
     * Applies the gain in place to interleaved float samples for the direct output paths of
     * [app.simple.felicity.engine.audio.FelicityAudioSink], which bypass Media3's processor chain.
     * Must be called right before `NativeDspAudioProcessor.processInPlace` so the limiter runs after it.
     *
     * @param samples      Interleaved float PCM, modified in place.
     * @param length       Number of valid samples at the start of [samples].
     * @param channelCount Channels per frame.
     * @param sampleRate   Stream sample rate, used for the smoothing and fade timing.
     */
    fun processInPlace(samples: FloatArray, length: Int, channelCount: Int, sampleRate: Int) {
        if (sampleRate > 0 && sampleRate != this.sampleRate) updateSampleRate(sampleRate)
        pickUpPendingFade()
        if (isUnity()) return

        val channels = channelCount.coerceAtLeast(1)
        var i = 0
        val end = length - (length % channels)
        while (i < end) {
            var peak = 0.0
            for (c in 0 until channels) {
                val a = abs(samples[i + c].toDouble())
                if (a > peak) peak = a
            }
            val gain = nextFrameGain(peak)
            for (c in 0 until channels) {
                samples[i + c] = (samples[i + c] * gain).toFloat()
            }
            i += channels
        }
    }

    // ------------------------------------------------------------------------------------------ //
    // Internals (audio thread)
    // ------------------------------------------------------------------------------------------ //

    private fun updateSampleRate(rate: Int) {
        if (rate <= 0) return
        sampleRate = rate
        smoothCoef = smoothingCoefficient(rate)
    }

    private fun pickUpPendingFade() {
        val req = pendingFade.getAndSet(null) ?: return
        fadeId = req.id
        fadeStart = if (req.startGain.isNaN()) fadeGain else req.startGain.coerceIn(0.0, 1.0)
        fadeTarget = req.targetGain
        fadeCurve = req.curve
        fadeTotalFrames = (req.durationMs.toLong() * sampleRate / 1000L).coerceAtLeast(1L)
        fadeDoneFrames = 0L
        fadeGain = fadeStart

        if (req.durationMs == 0) {
            fadeGain = fadeTarget
            fadeActive = false
            fadeWaiting = false
            onFadeFinished?.invoke(fadeId)
        } else {
            fadeActive = true
            fadeWaiting = req.waitForSignal
        }
    }

    /** True when every gain stage is settled at exactly 1.0, so the audio can be copied untouched. */
    private fun isUnity(): Boolean {
        return !fadeActive && fadeGain == 1.0 &&
                currentVolume == 1.0 && targetVolume == 1.0 &&
                currentDuck == 1.0 && targetDuck == 1.0
    }

    private fun nextFrameGain(framePeak: Double): Double {
        if (fadeActive) {
            if (fadeWaiting && framePeak > SIGNAL_THRESHOLD) fadeWaiting = false
            if (!fadeWaiting) {
                fadeDoneFrames++
                if (fadeDoneFrames >= fadeTotalFrames) {
                    fadeGain = fadeTarget
                    fadeActive = false
                    onFadeFinished?.invoke(fadeId)
                } else {
                    val t = fadeDoneFrames.toDouble() / fadeTotalFrames.toDouble()
                    fadeGain = fadeStart + (fadeTarget - fadeStart) * shape(t, fadeTarget >= fadeStart)
                }
            }
        }

        val tv = targetVolume
        currentVolume = tv + (currentVolume - tv) * smoothCoef
        if (abs(currentVolume - tv) < SETTLE_EPSILON) currentVolume = tv

        val td = targetDuck
        currentDuck = td + (currentDuck - td) * smoothCoef
        if (abs(currentDuck - td) < SETTLE_EPSILON) currentDuck = td

        return currentVolume * currentDuck * fadeGain
    }

    private fun shape(t: Double, rising: Boolean): Double = when (fadeCurve) {
        PlaybackPreferences.CURVE_LINEAR -> t
        PlaybackPreferences.CURVE_S_CURVE -> t * t * (3.0 - 2.0 * t)
        else -> if (rising) sin(t * PI / 2.0) else 1.0 - cos(t * PI / 2.0)
    }

    companion object {
        /** +6 dB plus a little slack; the DVC boost never exceeds this. */
        private const val MAX_LINEAR_GAIN = 2.1

        /** Time constant of the volume/duck smoothing. */
        private const val SMOOTHING_SECONDS = 0.025

        private const val SETTLE_EPSILON = 1e-6

        /** About -90 dBFS: anything above counts as signal for [FadeRequest.waitForSignal]. */
        private const val SIGNAL_THRESHOLD = 3e-5

        private fun smoothingCoefficient(sampleRate: Int): Double =
            exp(-1.0 / (SMOOTHING_SECONDS * sampleRate.coerceAtLeast(1)))
    }
}
