package app.simple.felicity.engine.managers

import android.content.SharedPreferences
import app.simple.felicity.engine.processors.NativeDspAudioProcessor
import app.simple.felicity.preferences.EffectsPreferences
import app.simple.felicity.manager.SharedPreferences as AppSharedPreferences

/**
 * Keeps the native sound effects (Spatial Audio, Bass Enhance, Clarity, Loudness and
 * Volume Leveler) in sync with [EffectsPreferences].
 *
 * Call [attach] once the player service has its [NativeDspAudioProcessor]; it pushes every
 * saved value and then listens for preference changes so moving a slider in settings is
 * heard right away. Call [detach] when the service goes away.
 *
 * The preference listener is held in a field on purpose: [SharedPreferences] only keeps
 * weak references to its listeners, so a lambda without a strong reference would be
 * garbage collected and silently stop working.
 */
object EffectsManager {

    private var processor: NativeDspAudioProcessor? = null

    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key in EffectsPreferences.ALL_KEYS) {
            applyKey(key)
        }
    }

    private var listenerRegistered = false

    /** Binds to [processor], pushes all saved effect settings and starts listening for changes. */
    fun attach(processor: NativeDspAudioProcessor) {
        this.processor = processor
        pushAll()
        if (!listenerRegistered) {
            AppSharedPreferences.registerListener(listener)
            listenerRegistered = true
        }
    }

    /** Stops listening for preference changes and drops the processor reference. */
    fun detach() {
        if (listenerRegistered) {
            runCatching { AppSharedPreferences.unregisterListener(listener) }
            listenerRegistered = false
        }
        processor = null
    }

    /** Re-sends every saved effect setting to the attached processor. */
    fun pushAll() {
        pushSpatial()
        pushBassEnhance()
        pushClarity()
        pushLoudness()
        pushLeveler()
    }

    private fun applyKey(key: String?) {
        when (key) {
            EffectsPreferences.SPATIAL_ENABLED,
            EffectsPreferences.SPATIAL_AMOUNT,
            EffectsPreferences.SPATIAL_ROOM_SIZE -> pushSpatial()

            EffectsPreferences.BASS_ENHANCE_ENABLED,
            EffectsPreferences.BASS_ENHANCE_AMOUNT,
            EffectsPreferences.BASS_ENHANCE_CUTOFF -> pushBassEnhance()

            EffectsPreferences.CLARITY_ENABLED,
            EffectsPreferences.CLARITY_AMOUNT -> pushClarity()

            EffectsPreferences.LOUDNESS_ENABLED,
            EffectsPreferences.LOUDNESS_LEVEL -> pushLoudness()

            EffectsPreferences.LEVELER_ENABLED,
            EffectsPreferences.LEVELER_AMOUNT,
            EffectsPreferences.LEVELER_TARGET -> pushLeveler()

            // A null key means the preferences were cleared; reload everything.
            null -> pushAll()
        }
    }

    private fun pushSpatial() {
        processor?.setSpatial(
                EffectsPreferences.isSpatialEnabled(),
                EffectsPreferences.getSpatialAmount() / 100f,
                EffectsPreferences.getSpatialRoomSize() / 100f
        )
    }

    private fun pushBassEnhance() {
        processor?.setBassEnhance(
                EffectsPreferences.isBassEnhanceEnabled(),
                EffectsPreferences.getBassEnhanceAmount() / 100f,
                EffectsPreferences.getBassEnhanceCutoff().toFloat()
        )
    }

    private fun pushClarity() {
        processor?.setClarity(
                EffectsPreferences.isClarityEnabled(),
                EffectsPreferences.getClarityAmount() / 100f
        )
    }

    private fun pushLoudness() {
        processor?.setLoudness(
                EffectsPreferences.isLoudnessEnabled(),
                EffectsPreferences.getLoudnessLevel().toFloat()
        )
    }

    private fun pushLeveler() {
        processor?.setLeveler(
                EffectsPreferences.isLevelerEnabled(),
                EffectsPreferences.getLevelerAmount() / 100f,
                EffectsPreferences.getLevelerTarget().toFloat()
        )
    }
}
