package app.simple.felicity.engine.managers

import android.content.SharedPreferences.OnSharedPreferenceChangeListener
import app.simple.felicity.engine.processors.NativeDspAudioProcessor
import app.simple.felicity.manager.SharedPreferences
import app.simple.felicity.preferences.EqualizerPreferences
import app.simple.felicity.shared.models.GraphicEqLayout
import app.simple.felicity.shared.models.ParsedBand
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Singleton manager for the Felicity 10-band graphic equalizer.
 *
 * Bridges the UI/preference layer and the real-time [NativeDspAudioProcessor] that lives
 * inside the ExoPlayer audio-processor chain. All EQ math runs inline on ExoPlayer's audio
 * thread inside the native DSP engine, so no Android hardware
 * [android.media.audiofx.Equalizer] effect or audio-session ID is required.
 *
 * Responsibilities:
 *  - Restores all 10-band gains and preamp from [EqualizerPreferences] at cold-boot by
 *    calling [attachProcessor] once from the player service.
 *  - Exposes [bandGainsFlow] as a [StateFlow] so the UI can observe live updates
 *    regardless of whether a change came from the UI, a preset loader, or [resetAllBands].
 *  - Delegates every gain/enable/preamp mutation to the live [NativeDspAudioProcessor]
 *    reference supplied by the player service via [attachProcessor].
 *
 * Usage:
 * ```kotlin
 * // In FelicityPlayerService.onCreate, after AudioProcessorManager is ready:
 * EqualizerManager.attachProcessor(audioProcessorManager.nativeDspProcessor)
 *
 * // In the equalizer UI fragment:
 * lifecycleScope.launch {
 *     EqualizerManager.bandGainsFlow.collect { gains -> sliders.setAllGains(gains) }
 * }
 * ```
 *
 * @author Hamza417
 */
object EqualizerManager {

    /**
     * The live [NativeDspAudioProcessor] registered by the player service.
     * All public methods are safe no-ops when this is null.
     */
    private var processor: NativeDspAudioProcessor? = null

    /**
     * Backing mutable flow holding the latest 10-element band-gain array in dB.
     * Initialized from [EqualizerPreferences] so UI collectors see the persisted state
     * immediately, even before any user interaction.
     */
    private val _bandGainsFlow = MutableStateFlow(EqualizerPreferences.getActiveGraphicBandGains())

    /**
     * Backing flow for the graphic EQ band count (5, 10, 15 or 31).
     */
    private val _graphicBandCountFlow = MutableStateFlow(EqualizerPreferences.getGraphicBandCount())

    /**
     * Read-only [StateFlow] of the graphic EQ band count. [bandGainsFlow] always holds
     * exactly this many gains.
     */
    val graphicBandCountFlow: StateFlow<Int> = _graphicBandCountFlow.asStateFlow()

    /**
     * Read-only [StateFlow] of the current graphic EQ gain array (dB, [-15..+15]), one value
     * per band of the active layout (see [graphicBandCountFlow]).
     * The equalizer UI should collect this to stay in sync with any externally
     * driven changes such as preset loading or [resetAllBands].
     */
    val bandGainsFlow: StateFlow<FloatArray> = _bandGainsFlow.asStateFlow()

    /**
     * Backing mutable flow for the pre-amplifier gain in dB.
     * Initialized from [EqualizerPreferences] so the UI sees the persisted value immediately.
     */
    private val _preampFlow = MutableStateFlow(EqualizerPreferences.getPreampDb())

    /**
     * Read-only [StateFlow] of the current pre-amplifier gain in dB ([-15..+15]).
     * The equalizer UI should collect this to keep the preamp slider in sync with any
     * externally driven change.
     */
    val preampFlow: StateFlow<Float> = _preampFlow.asStateFlow()

    /**
     * Backing mutable flow that always holds the current parametric EQ band list.
     * Initialized from [EqualizerPreferences] at startup so any UI that collects this
     * immediately sees the last saved PEQ curve without having to wait for a user action.
     */
    private val _peqBandsFlow = MutableStateFlow(loadPeqBandsFromPreferences())

    /**
     * Read-only [StateFlow] exposing the active parametric EQ configuration.
     * Each entry is a (gainDb, qFactor, centerFreqHz) triple representing one biquad filter.
     * The equalizer UI should collect this to keep all three PEQ knobs per band in sync.
     */
    val peqBandsFlow: StateFlow<List<ParsedBand>> = _peqBandsFlow.asStateFlow()

    /**
     * Backing mutable flow that tracks the currently active EQ mode string.
     * Initialized from [EqualizerPreferences] so the UI sees the correct mode immediately
     * on first launch, and automatically switches when a preset changes it.
     */
    private val _eqModeFlow = MutableStateFlow(EqualizerPreferences.getEqMode())

    /**
     * Read-only [StateFlow] of the current EQ mode string — either
     * [EqualizerPreferences.EQ_MODE_GRAPHIC] or [EqualizerPreferences.EQ_MODE_PARAMETRIC].
     * The equalizer UI should collect this to switch between the graphic sliders and
     * the parametric knobs whenever a preset or the user changes the mode.
     */
    val eqModeFlow: StateFlow<String> = _eqModeFlow.asStateFlow()

    // -------------------------------------------------------------------------
    // Lifecycle
    // -------------------------------------------------------------------------

    /**
     * Registers the [NativeDspAudioProcessor] that lives inside the ExoPlayer pipeline
     * and immediately applies all persisted band gains, preamp, and the enabled state to it.
     *
     * Call this once in [app.simple.felicity.engine.services.FelicityPlayerService.onCreate]
     * after [AudioProcessorManager] is constructed.
     *
     * @param nativeDspProcessor The processor instance owned by [AudioProcessorManager].
     */
    fun attachProcessor(nativeDspProcessor: NativeDspAudioProcessor) {
        processor = nativeDspProcessor

        val bandCount = EqualizerPreferences.getGraphicBandCount()
        val savedGains = EqualizerPreferences.getGraphicBandGains(bandCount)
        if (EqualizerPreferences.isParametricEqMode()) {
            val peqBands = loadPeqBandsFromPreferences()
            if (peqBands.isNotEmpty()) {
                pushPeqBands(nativeDspProcessor, peqBands)
            }
        } else {
            /** Bass and treble are handled separately. */
            pushGraphicBands(nativeDspProcessor, bandCount, savedGains)
        }

        nativeDspProcessor.eqEnabled = EqualizerPreferences.isEqEnabled()
        val savedPreamp = EqualizerPreferences.getPreampDb()
        nativeDspProcessor.setPreamp(savedPreamp)
        _graphicBandCountFlow.value = bandCount
        _bandGainsFlow.value = savedGains
        _preampFlow.value = savedPreamp
        _eqEnabledFlow.value = nativeDspProcessor.eqEnabled

        // The player service only listens for the 10-band keys, so the band-count and
        // per-layout gain keys are watched here (for example when settings change the layout).
        SharedPreferences.registerListener(layoutPreferenceListener)
    }

    /**
     * Removes the processor reference. Call from
     * [app.simple.felicity.engine.services.FelicityPlayerService.onDestroy] so the
     * manager does not hold a stale reference after the player is torn down.
     */
    fun detachProcessor() {
        SharedPreferences.unregisterListener(layoutPreferenceListener)
        processor = null
    }

    /**
     * Re-applies the graphic layout when its band count or its saved gains are changed
     * from outside this manager. Changes this manager made itself are already applied and
     * are skipped by comparing with the current flow values.
     */
    private val layoutPreferenceListener = OnSharedPreferenceChangeListener { _, key ->
        when {
            key == EqualizerPreferences.GRAPHIC_BAND_COUNT -> {
                val count = EqualizerPreferences.getGraphicBandCount()
                if (count != _graphicBandCountFlow.value) setGraphicBandCount(count)
            }
            key != null && key.startsWith(EqualizerPreferences.GRAPHIC_GAINS_KEY_PREFIX) -> {
                val count = _graphicBandCountFlow.value
                if (key == EqualizerPreferences.GRAPHIC_GAINS_KEY_PREFIX + count) {
                    val gains = EqualizerPreferences.getGraphicBandGains(count)
                    if (!sameGains(gains, _bandGainsFlow.value)) setAllGains(gains, persist = false)
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Graphic layout
    // -------------------------------------------------------------------------

    /** Returns the active graphic EQ band count (5, 10, 15 or 31). */
    fun getGraphicBandCount(): Int = _graphicBandCountFlow.value

    /**
     * Switches the graphic EQ to the [count]-band layout. Each layout keeps its own saved
     * gains; a layout that has never been used starts from the current curve, interpolated
     * onto its frequencies. The new layout is pushed to the engine when graphic mode is active.
     *
     * @param count One of [GraphicEqLayout.SUPPORTED_BAND_COUNTS].
     */
    fun setGraphicBandCount(count: Int) {
        val newCount = GraphicEqLayout.sanitize(count)
        val oldCount = _graphicBandCountFlow.value

        // Gains are worked out and the flow updated before the count is saved: saving it
        // notifies layoutPreferenceListener synchronously, which must then see no change.
        val gains = if (EqualizerPreferences.hasGraphicBandGains(newCount)) {
            EqualizerPreferences.getGraphicBandGains(newCount)
        } else {
            GraphicEqLayout.resample(_bandGainsFlow.value, oldCount, newCount).also {
                EqualizerPreferences.setGraphicBandGains(newCount, it)
            }
        }

        _graphicBandCountFlow.value = newCount
        if (EqualizerPreferences.getGraphicBandCount() != newCount) {
            EqualizerPreferences.setGraphicBandCount(newCount)
        }

        if (!EqualizerPreferences.isParametricEqMode()) {
            processor?.let { pushGraphicBands(it, newCount, gains) }
        }
        _bandGainsFlow.value = gains
    }

    /**
     * Sets every band of the active graphic layout at once, optionally persists them, and
     * pushes them to the engine. Missing values are 0 dB; extra values are ignored.
     */
    fun setAllGains(gains: FloatArray, persist: Boolean = true) {
        val count = _graphicBandCountFlow.value
        val clamped = FloatArray(count) { gains.getOrElse(it) { 0f }.coerceIn(-15f, 15f) }
        // The flow is updated before saving so preference listeners see the new values.
        _bandGainsFlow.value = clamped
        if (persist) {
            EqualizerPreferences.setGraphicBandGains(count, clamped)
        }
        if (!EqualizerPreferences.isParametricEqMode()) {
            processor?.let { pushGraphicBands(it, count, clamped) }
        }
    }

    /** True when both arrays have the same size and every gain matches within 0.01 dB. */
    private fun sameGains(a: FloatArray, b: FloatArray): Boolean {
        if (a.size != b.size) return false
        return a.indices.all { kotlin.math.abs(a[it] - b[it]) < 0.01f }
    }

    /**
     * Applies a 10-band graphic preset to the active layout. When the layout has a
     * different band count the preset curve is interpolated across frequencies.
     */
    fun applyTenBandPreset(gains: FloatArray) {
        val count = _graphicBandCountFlow.value
        setAllGains(GraphicEqLayout.resample(gains, GraphicEqLayout.BANDS_10, count))
    }

    /**
     * Pushes the graphic layout to [target]: the native ISO path for 10 bands, otherwise
     * one peaking filter per band at the layout's fixed frequencies.
     */
    private fun pushGraphicBands(target: NativeDspAudioProcessor, count: Int, gains: FloatArray) {
        if (count == GraphicEqLayout.BANDS_10) {
            target.setEqBands(FloatArray(GraphicEqLayout.BANDS_10) { gains.getOrElse(it) { 0f } })
        } else {
            pushPeqBands(target, GraphicEqLayout.toPeakingBands(count, gains))
        }
    }

    // -------------------------------------------------------------------------
    // Band gain control
    // -------------------------------------------------------------------------

    /**
     * Sets the gain for a single EQ band, optionally persists it to [EqualizerPreferences],
     * applies it to the live [NativeDspAudioProcessor], and updates [bandGainsFlow].
     *
     * @param band    Zero-based band index in the active layout (lowest frequency first).
     * @param gainDb  Gain in dB, clamped to [-15..+15].
     * @param persist Pass false to skip the SharedPreferences write when the value was
     *                already saved by the caller (e.g., during a batch preset load).
     */
    fun setBandGain(band: Int, gainDb: Float, persist: Boolean = true) {
        val count = _graphicBandCountFlow.value
        if (band !in 0 until count) return
        val clamped = gainDb.coerceIn(-15f, 15f)

        val updated = _bandGainsFlow.value.copyOf(count)
        updated[band] = clamped
        // The flow is updated before saving so preference listeners see the new values.
        _bandGainsFlow.value = updated

        if (persist) {
            if (count == GraphicEqLayout.BANDS_10) {
                EqualizerPreferences.setBandGain(band, clamped)
            } else {
                EqualizerPreferences.setGraphicBandGains(count, updated)
            }
        }

        if (count == GraphicEqLayout.BANDS_10) {
            processor?.setBandGain(band, clamped)
        } else if (!EqualizerPreferences.isParametricEqMode()) {
            processor?.let { pushGraphicBands(it, count, updated) }
        }
    }

    /**
     * Reads the persisted gain for 10-band [band] from [EqualizerPreferences] and applies it
     * to the processor. Called by the player service's
     * [android.content.SharedPreferences.OnSharedPreferenceChangeListener] when a UI-driven
     * preference write arrives so the engine stays in sync.
     *
     * The per-band keys belong to the 10-band layout only, so this does nothing while
     * another layout is active (the saved 10-band gains are used when it is picked again).
     *
     * @param band Zero-based band index in [0..9].
     */
    fun applyBandFromPreference(band: Int) {
        if (band !in 0..9) return
        if (_graphicBandCountFlow.value != GraphicEqLayout.BANDS_10) return
        val gainDb = EqualizerPreferences.getBandGain(band)
        setBandGain(band, gainDb, persist = false)
    }

    /**
     * Returns the current gain for [band] in dB, sourced from [bandGainsFlow].
     *
     * @param band Zero-based band index in the active layout.
     */
    fun getBandGain(band: Int): Float {
        return _bandGainsFlow.value.getOrElse(band) { 0f }
    }

    /** Returns a snapshot of the active layout's band gains in dB from [bandGainsFlow]. */
    fun getAllGains(): FloatArray = _bandGainsFlow.value.copyOf()

    /**
     * Resets every band of the active graphic layout to 0 dB (flat), persists the flat
     * state, resets the processor, and updates [bandGainsFlow].
     */
    fun resetAllBands() {
        val count = _graphicBandCountFlow.value
        val flat = FloatArray(count)
        EqualizerPreferences.setGraphicBandGains(count, flat)
        if (count == GraphicEqLayout.BANDS_10) {
            processor?.resetEqBands()
        } else if (!EqualizerPreferences.isParametricEqMode()) {
            processor?.let { pushGraphicBands(it, count, flat) }
        }
        _bandGainsFlow.value = flat
    }

    /**
     * Resets the parametric EQ by removing all extra bands and leaving a single
     * default band at 1000 Hz with 0 dB gain. The updated state is persisted and
     * pushed to the DSP engine immediately.
     */
    fun resetPeqGains() {
        val resetBand = ParsedBand(gain = 0f, q = 1.0f, frequencyHz = 1000f, color = 0)
        setPeqBands(listOf(resetBand))
    }

    // -------------------------------------------------------------------------
    // Enable / disable
    // -------------------------------------------------------------------------

    private val _eqEnabledFlow = MutableStateFlow(EqualizerPreferences.isEqEnabled())

    val eqEnabledFlow: StateFlow<Boolean> = _eqEnabledFlow.asStateFlow()

    /**
     * Enables or disables the equalizer effect and persists the new state.
     * When disabled the processor uses a zero-cost bypass path; no biquad math is executed.
     *
     * @param enabled True to activate the EQ bands, false to bypass them entirely.
     */
    fun setEnabled(enabled: Boolean) {
        EqualizerPreferences.setEqEnabled(enabled)
        processor?.eqEnabled = enabled
        _eqEnabledFlow.value = enabled
    }

    /**
     * Returns whether the equalizer is currently marked as enabled in [EqualizerPreferences].
     */
    fun isEnabled(): Boolean = EqualizerPreferences.isEqEnabled()

    // -------------------------------------------------------------------------
    // Preamp
    // -------------------------------------------------------------------------

    /**
     * Sets the pre-amplifier gain, optionally persists it, applies it to the processor,
     * and updates [preampFlow].
     *
     * @param db      Gain in dB, clamped to [-15..+15]. 0 dB = unity.
     * @param persist Pass false to skip the SharedPreferences write when the caller
     *                has already saved the value.
     */
    fun setPreamp(db: Float, persist: Boolean = true) {
        val clamped = db.coerceIn(-15f, 15f)
        if (persist) {
            EqualizerPreferences.setPreampDb(clamped)
        }
        processor?.setPreamp(clamped)
        _preampFlow.value = clamped
    }

    /**
     * Reads the persisted preamp gain from [EqualizerPreferences] and applies it to the
     * processor. Called by the player service's preference listener when the UI saves a
     * new preamp value.
     */
    fun applyPreampFromPreference() {
        val db = EqualizerPreferences.getPreampDb()
        setPreamp(db, persist = false)
    }

    /** Returns the current pre-amplifier gain in dB from [preampFlow]. */
    fun getPreamp(): Float = _preampFlow.value

    // -------------------------------------------------------------------------
    // EQ mode
    // -------------------------------------------------------------------------

    /**
     * Switches the active EQ mode, persists it, and updates [eqModeFlow] so any
     * observing UI immediately switches between the graphic sliders and the PEQ knobs.
     *
     * @param mode Either [EqualizerPreferences.EQ_MODE_GRAPHIC] or [EqualizerPreferences.EQ_MODE_PARAMETRIC].
     */
    fun setEqMode(mode: String) {
        EqualizerPreferences.setEqMode(mode)
        _eqModeFlow.value = mode
    }

    // -------------------------------------------------------------------------
    // Parametric EQ
    // -------------------------------------------------------------------------

    /**
     * Applies a new set of parametric EQ bands, optionally persists them to
     * [EqualizerPreferences], pushes them to the live [NativeDspAudioProcessor], and
     * updates [peqBandsFlow] so any observing UI rebuilds itself automatically.
     *
     * @param bands   List of (gainDb, qFactor, centerFreqHz) triples, one per filter.
     * @param persist Pass false when the caller has already serialized and saved the value,
     *                to avoid a redundant SharedPreferences write.
     */
    fun setPeqBands(allBands: List<ParsedBand>, persist: Boolean = true) {
        // The native engine runs at most MAX_PEQ_BANDS filters; drop the rest so the UI,
        // the saved preset and the sound all match.
        val bands = allBands.take(ParsedBand.MAX_PEQ_BANDS)
        if (persist) {
            EqualizerPreferences.setPeqBandsRaw(serializePeqBands(bands))
        }
        processor?.let { pushPeqBands(it, bands) }
        _peqBandsFlow.value = bands
    }

    /**
     * Returns the bands the engine should run: the enabled ones, at most
     * [ParsedBand.MAX_PEQ_BANDS]. When every band is disabled a single flat (0 dB) peaking
     * band is returned so the engine stays in parametric mode and plays the signal unchanged.
     */
    fun bandsForEngine(bands: List<ParsedBand>): List<ParsedBand> {
        val active = bands.take(ParsedBand.MAX_PEQ_BANDS).filter { it.enabled }
        if (active.isEmpty() && bands.isNotEmpty()) {
            return listOf(ParsedBand(gain = 0f, q = 1f, frequencyHz = 1000f))
        }
        return active
    }

    /** Sends the enabled bands of [bands] to [target] (see [bandsForEngine]). */
    private fun pushPeqBands(target: NativeDspAudioProcessor, bands: List<ParsedBand>) {
        val active = bandsForEngine(bands)
        val gains = FloatArray(active.size) { active[it].gain }
        val qValues = FloatArray(active.size) { active[it].q }
        val frequencies = FloatArray(active.size) { active[it].frequencyHz }
        val types = IntArray(active.size) { active[it].type }
        target.setPeqBands(gains, frequencies, qValues, types)
    }

    /**
     * Reads the saved PEQ bands from [EqualizerPreferences] and applies them to the
     * processor. Called by the player service's preference listener when the UI saves a
     * new PEQ configuration.
     */
    fun applyPeqBandsFromPreference() {
        val bands = loadPeqBandsFromPreferences()
        setPeqBands(bands, persist = false)
    }

    /** Returns a snapshot of the current parametric EQ band list from [peqBandsFlow]. */
    fun getPeqBands(): List<ParsedBand> = _peqBandsFlow.value

    /**
     * Serializes a list of PEQ bands into the "gain:q:freq|..." pipe-separated format that
     * [EqualizerPreferences] and [EqualizerPreset] both use for storage.
     *
     * @param bands The bands to serialize.
     * @return The compact string representation, or null when [bands] is empty.
     */
    fun serializePeqBands(bands: List<ParsedBand>): String? {
        if (bands.isEmpty()) return null
        return bands.joinToString("|") { band ->
            "%.2f:%.2f:%.2f:%d:%d:%d".format(Locale.US, band.gain, band.q, band.frequencyHz,
                                             band.color, band.type, if (band.enabled) 1 else 0)
        }
    }

    /**
     * Parses a "gain:q:freq[:color[:type[:enabled]]]|..." string into bands. Older strings
     * without the color, type or enabled fields load with color 0, peaking type and enabled.
     * Malformed segments are silently skipped.
     */
    fun parsePeqBands(raw: String): List<ParsedBand> {
        return raw.split("|").mapNotNull { segment ->
            val parts = segment.split(":")
            if (parts.size < 3) return@mapNotNull null
            val gain = parts[0].toFloatOrNull() ?: return@mapNotNull null
            val q = parts[1].toFloatOrNull() ?: return@mapNotNull null
            val freq = parts[2].toFloatOrNull() ?: return@mapNotNull null
            val color = parts.getOrNull(3)?.toIntOrNull() ?: 0
            val type = parts.getOrNull(4)?.toIntOrNull() ?: 0
            val enabled = parts.getOrNull(5)?.toIntOrNull()?.let { it != 0 } ?: true
            ParsedBand(gain, q, freq, color, type, enabled)
        }
    }

    /** Parses the saved PEQ bands from [EqualizerPreferences] (see [parsePeqBands]). */
    private fun loadPeqBandsFromPreferences(): List<ParsedBand> {
        val raw = EqualizerPreferences.getPeqBandsRaw() ?: return emptyList()
        return parsePeqBands(raw)
    }
}
