package app.simple.felicity.engine.managers

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.MediaCodecList
import android.media.Spatializer
import android.media.audiofx.AudioEffect
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.media3.common.C
import app.simple.felicity.preferences.AudioPreferences

/**
 * Bridges Felicity's output to the audio processing the phone itself provides: Dolby Atmos,
 * Android's spatializer and any session-based system equalizer.
 *
 * Felicity renders everything through one hardware sink, so it owns a single audio session for
 * the whole process. That session is handed to the hardware sink (see [getSessionId]) and is
 * announced to the system with [AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION] so effects
 * that work per session (Dolby's control panel, MiSound, system or third-party equalizers) can
 * attach to it. Global effects such as most built-in Dolby Atmos implementations apply to the
 * whole output mix and need nothing more than the AudioTrack output.
 *
 * Nothing here decodes or renders Dolby audio itself: that is licensed technology that only the
 * phone's own firmware can provide. This class only detects it and connects Felicity to it.
 */
object SystemAudioEffectsManager {

    private const val TAG = "SystemAudioEffects"

    /** Request code used when the system effects panel is started for a result. */
    private const val PANEL_REQUEST_CODE = 0x5E5

    /**
     * Packages that host a Dolby or sound-effects control screen on common phones, tried in order
     * when no app answers the standard effects-panel intent.
     */
    private val SOUND_PANEL_PACKAGES = listOf(
            "com.dolby.daxappui",
            "com.dolby.ds1appUI",
            "com.dolby.daxservice",
            "com.motorola.dolby.dolbyui",
            "com.miui.misound",
            "com.sec.android.app.soundalive",
    )

    /** Dolby decoder MIME types (as Media3 names them) and the label shown for each. */
    private val DOLBY_MIME_TYPES = linkedMapOf(
            "audio/ac3" to "Dolby Digital (AC-3)",
            "audio/eac3" to "Dolby Digital Plus (E-AC-3)",
            "audio/eac3-joc" to "Dolby Atmos (E-AC-3 JOC)",
            "audio/ac4" to "Dolby AC-4",
            "audio/true-hd" to "Dolby TrueHD",
    )

    @Volatile
    private var sessionId = C.AUDIO_SESSION_ID_UNSET

    private var sessionAnnounced = false

    // ------------------------------------------------------------------------------------------ //
    // Audio session
    // ------------------------------------------------------------------------------------------ //

    /**
     * Felicity's output session, generated once per process. Returns [C.AUDIO_SESSION_ID_UNSET]
     * if the system could not hand one out, in which case the sink keeps choosing its own.
     */
    fun getSessionId(context: Context): Int {
        if (sessionId == C.AUDIO_SESSION_ID_UNSET) {
            synchronized(this) {
                if (sessionId == C.AUDIO_SESSION_ID_UNSET) {
                    val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    val generated = audioManager.generateAudioSessionId()
                    sessionId = if (generated > 0) generated else C.AUDIO_SESSION_ID_UNSET
                    Log.i(TAG, "Output audio session: $sessionId")
                }
            }
        }
        return sessionId
    }

    /**
     * Announces the output session to system effects if the user allows it. Safe to call more
     * than once; it only broadcasts when the session is not announced yet.
     */
    fun openSession(context: Context) {
        if (!AudioPreferences.isSystemEffectsSessionEnabled() || sessionAnnounced) return
        val id = getSessionId(context)
        if (id == C.AUDIO_SESSION_ID_UNSET) return
        context.sendBroadcast(buildSessionIntent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION, context, id))
        sessionAnnounced = true
        Log.i(TAG, "Announced audio session $id to system effects")
    }

    /** Tells system effects that the output session is gone. */
    fun closeSession(context: Context) {
        if (!sessionAnnounced) return
        val id = sessionId
        sessionAnnounced = false
        if (id == C.AUDIO_SESSION_ID_UNSET) return
        context.sendBroadcast(buildSessionIntent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION, context, id))
        Log.i(TAG, "Closed audio session $id for system effects")
    }

    /** Re-reads [AudioPreferences.SYSTEM_EFFECTS_SESSION] and opens or closes the session to match. */
    fun onSessionPreferenceChanged(context: Context) {
        if (AudioPreferences.isSystemEffectsSessionEnabled()) openSession(context) else closeSession(context)
    }

    private fun buildSessionIntent(action: String, context: Context, id: Int): Intent {
        return Intent(action).apply {
            putExtra(AudioEffect.EXTRA_AUDIO_SESSION, id)
            putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
            putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
        }
    }

    // ------------------------------------------------------------------------------------------ //
    // Detection
    // ------------------------------------------------------------------------------------------ //

    /** One audio effect the firmware registered. */
    data class EffectInfo(val name: String, val implementor: String)

    /** Dolby audio effects built into this phone's firmware (Dolby Atmos, DAP, DAX, DS1). */
    fun findDolbyEffects(): List<EffectInfo> {
        return try {
            AudioEffect.queryEffects().orEmpty()
                .filter { d ->
                    d.name.orEmpty().contains("dolby", ignoreCase = true) ||
                            d.implementor.orEmpty().contains("dolby", ignoreCase = true)
                }
                .map { EffectInfo(it.name.orEmpty(), it.implementor.orEmpty()) }
                .distinct()
        } catch (t: Throwable) {
            Log.w(TAG, "Could not query audio effects", t)
            emptyList()
        }
    }

    /** One Dolby format this phone has a decoder for. */
    data class DolbyDecoder(val format: String, val codecName: String)

    /** Dolby formats the phone can decode in hardware or firmware, in [DOLBY_MIME_TYPES] order. */
    fun findDolbyDecoders(): List<DolbyDecoder> {
        return try {
            val decoders = MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos.filter { !it.isEncoder }
            DOLBY_MIME_TYPES.mapNotNull { (mime, label) ->
                decoders.firstOrNull { info -> info.supportedTypes.any { it.equals(mime, ignoreCase = true) } }
                    ?.let { DolbyDecoder(label, it.name) }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Could not list decoders", t)
            emptyList()
        }
    }

    /** What Android's spatializer can do on this phone right now. */
    data class SpatializerStatus(
            /** False below Android 12L or when the phone has no spatializer at all. */
            val supported: Boolean,
            /** The current output (for example the connected headphones) can be spatialized. */
            val available: Boolean,
            /** The user has spatial audio turned on in the system settings. */
            val enabled: Boolean,
            val headTrackerAvailable: Boolean
    )

    fun getSpatializerStatus(context: Context): SpatializerStatus {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S_V2) {
            return SpatializerStatus(supported = false, available = false, enabled = false, headTrackerAvailable = false)
        }
        return try {
            val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val spatializer = audioManager.spatializer
            val supported = spatializer.immersiveAudioLevel != Spatializer.SPATIALIZER_IMMERSIVE_LEVEL_NONE
            val headTracker = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && spatializer.isHeadTrackerAvailable
            SpatializerStatus(supported, spatializer.isAvailable, spatializer.isEnabled, headTracker)
        } catch (t: Throwable) {
            Log.w(TAG, "Could not read spatializer state", t)
            SpatializerStatus(supported = false, available = false, enabled = false, headTrackerAvailable = false)
        }
    }

    // ------------------------------------------------------------------------------------------ //
    // Control panel
    // ------------------------------------------------------------------------------------------ //

    /** Which screen [openSystemEffectsPanel] managed to open. */
    enum class PanelResult { EFFECTS_PANEL, SOUND_APP, SOUND_SETTINGS, NONE }

    /**
     * Opens the phone's own effects screen for Felicity's session: the standard effects panel
     * (Dolby or the system equalizer, whichever the phone provides), else a known Dolby or sound
     * app, else the system sound settings.
     */
    @Suppress("DEPRECATION")
    fun openSystemEffectsPanel(activity: Activity): PanelResult {
        val id = getSessionId(activity)
        val pm = activity.packageManager

        if (id != C.AUDIO_SESSION_ID_UNSET) {
            val panel = buildSessionIntent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL, activity, id)
            if (pm.queryIntentActivities(panel, PackageManager.MATCH_DEFAULT_ONLY).isNotEmpty()) {
                try {
                    activity.startActivityForResult(panel, PANEL_REQUEST_CODE)
                    return PanelResult.EFFECTS_PANEL
                } catch (t: Throwable) {
                    Log.w(TAG, "Effects panel failed to open", t)
                }
            }
        }

        for (pkg in SOUND_PANEL_PACKAGES) {
            val launch = pm.getLaunchIntentForPackage(pkg) ?: continue
            try {
                activity.startActivity(launch)
                return PanelResult.SOUND_APP
            } catch (t: Throwable) {
                Log.w(TAG, "Could not open $pkg", t)
            }
        }

        return try {
            activity.startActivity(Intent(Settings.ACTION_SOUND_SETTINGS))
            PanelResult.SOUND_SETTINGS
        } catch (t: Throwable) {
            Log.w(TAG, "Could not open sound settings", t)
            PanelResult.NONE
        }
    }
}
