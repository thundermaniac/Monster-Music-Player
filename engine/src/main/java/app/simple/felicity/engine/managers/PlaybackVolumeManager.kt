package app.simple.felicity.engine.managers

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.DeviceInfo
import androidx.media3.common.util.UnstableApi
import app.simple.felicity.engine.processors.VolumeFadeProcessor
import app.simple.felicity.preferences.OutputProfilePreferences
import app.simple.felicity.preferences.PlaybackPreferences
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Owns the global [VolumeFadeProcessor] and drives it for Direct Volume Control (DVC),
 * play/pause/seek fades and manual ducking.
 *
 * DVC: while active, the system STREAM_MUSIC volume is pinned to its maximum (the previous index
 * is saved and restored when DVC turns off) and the app volume (0..100 steps, -60 dB .. +boost dB)
 * is applied as digital gain. The media session reports itself as a remote playback device with a
 * 0..100 volume range (see `CrossfadePlayerManager.SessionPlayer`), so the hardware volume keys
 * and the system volume panel drive [setVolumeStep] / [adjustVolumeStep] even in the background.
 *
 * All public functions are main-thread unless noted otherwise.
 */
@OptIn(UnstableApi::class)
object PlaybackVolumeManager {

    private const val TAG = "PlaybackVolumeManager"

    /** Gain at volume step 1; step 0 is a hard mute. */
    private const val MIN_DB = -60.0

    /** Volume steps per hardware key press. */
    const val KEY_STEP = 5

    /**
     * Wait between the two halves of a DVC switch (gain and system volume). Longer than the
     * deepest output buffer, so audio already queued never plays at unity gain at full volume.
     */
    private const val DVC_SWITCH_DELAY_MS = 1000L

    /**
     * Silence kept after a fade-out has reached zero before the player is actually paused, so
     * the audio still queued in the output buffer (already faded) plays out.
     */
    private const val PAUSE_TAIL_MS = 250L

    /** Extra wait after the nominal fade length in case the processor never reports back. */
    private const val PAUSE_SAFETY_MS = 1000L

    /** Remote device info reported to the media session while DVC is active. */
    val dvcDeviceInfo: DeviceInfo = DeviceInfo.Builder(DeviceInfo.PLAYBACK_TYPE_REMOTE)
        .setMinVolume(0)
        .setMaxVolume(100)
        .build()

    /** Inserted by [AudioProcessorManager.getPostMixProcessors] right before the native DSP. */
    val processor = VolumeFadeProcessor()

    private val mainHandler = Handler(Looper.getMainLooper())
    private var audioManager: AudioManager? = null
    private var outputCategory: String = OutputProfilePreferences.CATEGORY_SPEAKER

    /** Whether DVC is currently applied (enabled and not bypassed for the current output). */
    @Volatile
    var isDvcActive: Boolean = false
        private set

    /** Step to go back to when the session un-mutes. */
    private var preMuteStep = PlaybackPreferences.DEFAULT_DVC_VOLUME

    /**
     * Called on the main thread whenever the DVC state or volume changed, so the session can
     * tell its controllers (and the system volume UI) about the new device info/volume.
     */
    var onDeviceVolumeStateChanged: (() -> Unit)? = null

    // ---- fade-out bookkeeping ----------------------------------------------------------------- //

    private var pendingAction: (() -> Unit)? = null
    private var pendingFadeId = -1

    private val runPendingAction: Runnable = Runnable {
        val action = pendingAction
        pendingAction = null
        pendingFadeId = -1
        mainHandler.removeCallbacks(safetyRunnable)
        action?.invoke()
    }

    private val safetyRunnable: Runnable = Runnable {
        if (pendingAction != null) {
            Log.w(TAG, "Fade-out did not report completion, running the pending action anyway")
            runPendingAction.run()
        }
    }

    // ------------------------------------------------------------------------------------------ //
    // Lifecycle
    // ------------------------------------------------------------------------------------------ //

    fun attach(context: Context) {
        audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        processor.onFadeFinished = { id -> mainHandler.post { onFadeFinished(id) } }
        processor.setDuckGain(1.0)
        refreshDvc(seedFromSystem = false)
    }

    /** Restores the system volume if DVC had pinned it and drops every pending action. */
    fun detach() {
        cancelPendingFadeOut()
        mainHandler.removeCallbacks(pinSystemVolume)
        mainHandler.removeCallbacks(releaseVolumeGain)
        if (isDvcActive) {
            isDvcActive = false
            restoreSystemVolume()
        }
        processor.setVolumeGain(1.0)
        processor.setDuckGain(1.0)
        processor.requestFade(1.0, 0, PlaybackPreferences.CURVE_LINEAR)
        processor.onFadeFinished = null
        onDeviceVolumeStateChanged = null
        audioManager = null
    }

    fun onOutputDeviceChanged(device: AudioDeviceInfo?) {
        outputCategory = OutputProfileManager.categoryOf(device)
        refreshDvc(seedFromSystem = false)
    }

    /** Forwarded from the service's preference listener for every [PlaybackPreferences.isDvcKey]. */
    fun onPreferenceChanged(key: String?) {
        when (key) {
            PlaybackPreferences.DVC_ENABLED -> refreshDvc(seedFromSystem = PlaybackPreferences.isDvcEnabled())
            PlaybackPreferences.DVC_BLUETOOTH -> refreshDvc(seedFromSystem = false)
            PlaybackPreferences.DVC_VOLUME,
            PlaybackPreferences.DVC_MAX_BOOST_DB -> {
                applyVolumeGain()
                notifyStateChanged()
            }
        }
    }

    // ------------------------------------------------------------------------------------------ //
    // DVC
    // ------------------------------------------------------------------------------------------ //

    /** Current DVC step, 0..100. */
    fun getVolumeStep(): Int = PlaybackPreferences.getDvcVolume()

    /** Sets the DVC step. Safe to call from any thread. */
    fun setVolumeStep(step: Int) {
        val clamped = step.coerceIn(0, 100)
        if (clamped > 0) preMuteStep = clamped
        PlaybackPreferences.setDvcVolume(clamped)
        applyVolumeGain(clamped)
        mainHandler.post { notifyStateChanged() }
    }

    /** Moves the DVC step by [delta]. Safe to call from any thread. */
    fun adjustVolumeStep(delta: Int) {
        setVolumeStep(getVolumeStep() + delta)
    }

    fun setMuted(muted: Boolean) {
        if (muted) {
            val current = getVolumeStep()
            if (current > 0) preMuteStep = current
            setVolumeStep(0)
        } else if (getVolumeStep() == 0) {
            setVolumeStep(preMuteStep.coerceAtLeast(1))
        }
    }

    /** Maps a 0..100 step to linear gain: 0 = mute, 1..100 = -60 dB .. +boost dB, linear in dB. */
    fun stepToLinear(step: Int, boostDb: Float = PlaybackPreferences.getDvcMaxBoostDb()): Double {
        if (step <= 0) return 0.0
        val db = MIN_DB + (boostDb.toDouble() - MIN_DB) * (step.coerceAtMost(100) / 100.0)
        return 10.0.pow(db / 20.0)
    }

    private fun shouldDvcBeActive(): Boolean {
        if (!PlaybackPreferences.isDvcEnabled()) return false
        if (outputCategory == OutputProfilePreferences.CATEGORY_BLUETOOTH &&
                !PlaybackPreferences.isDvcBluetoothEnabled()) return false
        return true
    }

    /** Raises STREAM_MUSIC to its maximum once the DVC gain is already in the output buffer. */
    private val pinSystemVolume = Runnable {
        val am = audioManager ?: return@Runnable
        if (isDvcActive) setStreamVolumeSafely(am, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC))
    }

    /** Drops the DVC gain once the restored system volume is already in effect. */
    private val releaseVolumeGain = Runnable {
        if (!isDvcActive) processor.setVolumeGain(1.0)
    }

    /**
     * The order of the two volume changes matters. Audio already queued in the output buffer was
     * rendered with the old gain, so switching both at once could play up to a buffer's worth at
     * unity gain with the system volume already at maximum. Turning DVC on therefore applies the
     * digital gain first and pins the system volume [DVC_SWITCH_DELAY_MS] later; turning it off
     * restores the system volume first and removes the gain later. Either way the transition is
     * briefly quieter, never louder.
     */
    private fun refreshDvc(seedFromSystem: Boolean) {
        val shouldBeActive = shouldDvcBeActive()
        val am = audioManager

        if (shouldBeActive) {
            val wasActive = isDvcActive
            if (!wasActive && am != null) {
                val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                val current = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                if (PlaybackPreferences.getDvcSavedSystemVolume() < 0) {
                    PlaybackPreferences.setDvcSavedSystemVolume(current)
                }
                if (seedFromSystem && max > 0) {
                    // Start roughly where the user was, instead of blasting at the old DVC level.
                    PlaybackPreferences.setDvcVolume((current * 100f / max).roundToInt())
                }
            }
            isDvcActive = true
            mainHandler.removeCallbacks(releaseVolumeGain)
            applyVolumeGain()
            mainHandler.removeCallbacks(pinSystemVolume)
            if (wasActive) {
                // Output change: the gain is already applied, re-pin right away since Android
                // keeps one volume index per device.
                pinSystemVolume.run()
            } else {
                mainHandler.postDelayed(pinSystemVolume, DVC_SWITCH_DELAY_MS)
            }
        } else if (isDvcActive) {
            isDvcActive = false
            mainHandler.removeCallbacks(pinSystemVolume)
            restoreSystemVolume()
            mainHandler.removeCallbacks(releaseVolumeGain)
            mainHandler.postDelayed(releaseVolumeGain, DVC_SWITCH_DELAY_MS)
        }

        notifyStateChanged()
    }

    /** Applies the DVC gain for [step]. Never raises the gain while DVC is inactive. */
    private fun applyVolumeGain(step: Int = getVolumeStep()) {
        if (isDvcActive) processor.setVolumeGain(stepToLinear(step))
    }

    private fun restoreSystemVolume() {
        val saved = PlaybackPreferences.getDvcSavedSystemVolume()
        val am = audioManager
        if (saved >= 0 && am != null) {
            setStreamVolumeSafely(am, saved)
        }
        PlaybackPreferences.setDvcSavedSystemVolume(-1)
    }

    private fun setStreamVolumeSafely(am: AudioManager, index: Int) {
        try {
            am.setStreamVolume(AudioManager.STREAM_MUSIC, index, 0)
        } catch (e: SecurityException) {
            // Do Not Disturb or a fixed-volume device can refuse the change.
            Log.w(TAG, "Could not set STREAM_MUSIC volume", e)
        }
    }

    private fun notifyStateChanged() {
        onDeviceVolumeStateChanged?.invoke()
    }

    // ------------------------------------------------------------------------------------------ //
    // Ducking
    // ------------------------------------------------------------------------------------------ //

    /** Sets the manual ducking level (1.0 = not ducked). */
    fun setDuck(linear: Double) {
        processor.setDuckGain(linear)
    }

    // ------------------------------------------------------------------------------------------ //
    // Fades
    // ------------------------------------------------------------------------------------------ //

    /**
     * Fades in with the play/resume length. With [fromSilence] the ramp starts at zero and only
     * begins with the first audible frame; otherwise it continues from the current level (used
     * when a pending fade-out is cancelled). A zero length jumps straight to full level, which also
     * recovers from a finished fade-out.
     */
    fun fadeIn(fromSilence: Boolean) {
        val ms = PlaybackPreferences.getFadeInDuration()
        if (ms <= 0) {
            processor.requestFade(1.0, 0, PlaybackPreferences.CURVE_LINEAR)
        } else if (fromSilence) {
            processor.requestFade(1.0, ms, PlaybackPreferences.getFadeCurve(), startGain = 0.0, waitForSignal = true)
        } else {
            processor.requestFade(1.0, ms, PlaybackPreferences.getFadeCurve())
        }
    }

    /** Fade-in after a seek, if enabled and no faded pause is in progress. */
    fun onSeek() {
        if (pendingAction != null) return
        val ms = PlaybackPreferences.getSeekFadeDuration()
        if (ms <= 0) return
        processor.requestFade(1.0, ms, PlaybackPreferences.getFadeCurve(), startGain = 0.0, waitForSignal = true)
    }

    /**
     * Called whenever the active player starts (or resumes) playing, whoever asked for it.
     * Cancels a pending faded pause and fades in.
     */
    fun onPlaybackStarted() {
        cancelPendingFadeOut()
        fadeIn(fromSilence = true)
    }

    /**
     * Fades out with the pause/stop length, then runs [action] (the real pause or stop).
     * Runs [action] immediately when fades are off. A second call while one is pending only
     * replaces the action.
     */
    fun fadeOutThen(action: () -> Unit) {
        val ms = PlaybackPreferences.getFadeOutDuration()
        if (ms <= 0) {
            cancelPendingFadeOut()
            action()
            return
        }
        val alreadyFading = pendingAction != null
        pendingAction = action
        if (alreadyFading) return

        pendingFadeId = processor.requestFade(0.0, ms, PlaybackPreferences.getFadeCurve())
        mainHandler.removeCallbacks(safetyRunnable)
        mainHandler.postDelayed(safetyRunnable, ms + PAUSE_TAIL_MS + PAUSE_SAFETY_MS)
    }

    /** True while a fade-out is running before a pause/stop. */
    fun isFadeOutPending(): Boolean = pendingAction != null

    /**
     * Drops a pending faded pause/stop without running it.
     *
     * @return true if one was pending. The output may be partially faded; call [fadeIn] to recover.
     */
    fun cancelPendingFadeOut(): Boolean {
        val wasPending = pendingAction != null
        pendingAction = null
        pendingFadeId = -1
        mainHandler.removeCallbacks(runPendingAction)
        mainHandler.removeCallbacks(safetyRunnable)
        return wasPending
    }

    private fun onFadeFinished(id: Int) {
        if (pendingAction != null && id == pendingFadeId) {
            mainHandler.removeCallbacks(runPendingAction)
            mainHandler.postDelayed(runPendingAction, PAUSE_TAIL_MS)
        }
    }
}
