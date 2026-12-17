package app.simple.felicity.engine.managers

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import app.simple.felicity.preferences.PlaybackPreferences

/**
 * The engine's single audio focus owner. Both crossfade player slots are built with
 * `handleAudioFocus = false`, so focus is requested once when playback starts and kept across
 * track changes and crossfades, no matter which slot is playing.
 *
 * It also implements the focus options Media3 cannot express: pausing instead of ducking, a
 * custom duck level, choosing whether to resume after a call or after another app's transient
 * focus, or ignoring focus losses altogether. Ducking is applied as a smoothed post-mix gain
 * through [PlaybackVolumeManager.setDuck], so it covers both slots during a crossfade and every
 * output route, including the USB DAC that Android's own ducking cannot reach.
 *
 * Main thread only.
 */
class AudioFocusController(context: Context, private val callbacks: Callbacks) {

    interface Callbacks {
        /** Whether the active player currently wants to play. */
        fun isPlaybackRequested(): Boolean

        /** Pause immediately (no fade); used on focus loss. */
        fun pauseForFocusLoss()

        /** Resume after focus came back. */
        fun resumeAfterFocusGain()
    }

    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val handler = Handler(Looper.getMainLooper())

    private val focusRequest: AudioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                .build())
        // Without this the system ducks us on its own (API 26+) and we never hear about
        // "may duck" losses, so neither pause-on-duck nor a custom duck level would work.
        .setWillPauseWhenDucked(true)
        .setAcceptsDelayedFocusGain(false)
        .setOnAudioFocusChangeListener({ onFocusChange(it) }, handler)
        .build()

    /** Whether this class handles focus. The service switches it on at start-up. */
    var isEnabled = false
        private set

    private var hasFocus = false
    private var resumeOnGain = false
    private var ducked = false

    /** Switches manual handling on or off; abandons any focus held when switching off. */
    fun setEnabled(enabled: Boolean) {
        if (isEnabled == enabled) return
        isEnabled = enabled
        if (!enabled) {
            abandonFocus()
        } else if (callbacks.isPlaybackRequested()) {
            requestFocus()
        }
    }

    /**
     * Requests focus for playback. Called whenever the active player starts playing.
     *
     * @return false when focus was denied (e.g. during a call) and playback should not start.
     */
    fun requestFocus(): Boolean {
        if (!isEnabled) return true
        // The user (or something else) started playback, so any pending auto-resume is moot.
        resumeOnGain = false
        if (hasFocus) return true

        val result = audioManager.requestAudioFocus(focusRequest)
        hasFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        if (!hasFocus) Log.i(TAG, "Audio focus request denied ($result)")
        return hasFocus || PlaybackPreferences.isIgnoreAudioFocusEnabled()
    }

    /** Gives focus back (playback stopped, service going away, or manual mode switched off). */
    fun abandonFocus() {
        resumeOnGain = false
        unduck()
        if (hasFocus) {
            audioManager.abandonAudioFocusRequest(focusRequest)
            hasFocus = false
        }
    }

    private fun onFocusChange(change: Int) {
        if (!isEnabled) return
        val ignore = PlaybackPreferences.isIgnoreAudioFocusEnabled()
        Log.d(TAG, "Focus change $change (ignore=$ignore)")

        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasFocus = true
                unduck()
                if (resumeOnGain) {
                    resumeOnGain = false
                    callbacks.resumeAfterFocusGain()
                }
            }

            AudioManager.AUDIOFOCUS_LOSS -> {
                if (ignore) return
                resumeOnGain = false
                unduck()
                if (callbacks.isPlaybackRequested()) callbacks.pauseForFocusLoss()
                abandonFocus()
            }

            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                if (ignore) return
                // Still in the focus stack, but not allowed to play: pressing play during the
                // interruption must ask again, and a call refuses that request.
                hasFocus = false
                if (callbacks.isPlaybackRequested()) {
                    val resume = if (isInCall()) {
                        PlaybackPreferences.isResumeAfterCallEnabled()
                    } else {
                        PlaybackPreferences.isResumeAfterTransientLossEnabled()
                    }
                    callbacks.pauseForFocusLoss()
                    resumeOnGain = resume
                }
            }

            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                if (ignore) return
                if (PlaybackPreferences.isPauseOnDuckEnabled()) {
                    if (callbacks.isPlaybackRequested()) {
                        callbacks.pauseForFocusLoss()
                        // A notification sound is short; coming back is the whole point.
                        resumeOnGain = true
                    }
                } else {
                    ducked = true
                    PlaybackVolumeManager.setDuck(PlaybackPreferences.getDuckLevel() / 100.0)
                }
            }
        }
    }

    private fun unduck() {
        if (ducked) {
            ducked = false
            PlaybackVolumeManager.setDuck(1.0)
        }
    }

    private fun isInCall(): Boolean {
        val mode = audioManager.mode
        if (mode == AudioManager.MODE_IN_CALL ||
                mode == AudioManager.MODE_IN_COMMUNICATION ||
                mode == AudioManager.MODE_RINGTONE) {
            return true
        }
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && mode == AudioManager.MODE_CALL_SCREENING
    }

    private companion object {
        const val TAG = "AudioFocusController"
    }
}
