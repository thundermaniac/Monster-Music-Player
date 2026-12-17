/**
 * @file dsp-engine.h
 * @brief Public interface and aggregate state for the Felicity native DSP processing engine.
 *
 * Defines [DspContext], which owns all biquad filter state, effect parameters, and the
 * mono downmix scratch buffer that feeds the visualizer FFT.
 *
 * The full DSP chain applied by [nativeProcessAudio] is, in order:
 *   1. 10-band peaking EQ (ISO standard center frequencies, RBJ biquad) — gated by [eqEnabled]
 *   2. Bass low-shelf filter (250 Hz, S = 1) — always active, independent of [eqEnabled]
 *   3. Treble high-shelf filter (4000 Hz, S = 1) — always active, independent of [eqEnabled]
 *   4. Stereo widening via M/S matrix
 *   5. Constant-power pan / balance
 *   6. Tape-style soft saturation via algebraic sigmoid
 *   6a. Sound effects, each bypassed when off: Bass Enhance -> Loudness -> Clarity ->
 *       Spatial Audio -> Volume Leveler
 *   7. Freeverb-style stereo reverb (parallel combs + series allpasses) — gated by [reverbEnabled]
 *   8. Optional mono mix
 *   9. Optional output peak limiter (keeps preamp / EQ boosts from clipping)
 *  10. Optional TPDF dither for 16-bit or 24-bit integer output
 *  11. Mono downmix → output-latency pre-delay ring buffer → visualizer FFT trigger
 *
 * The visualizer stage (#8) routes the mono downmix through a circular pre-delay buffer
 * before it reaches the FFT accumulator. The read cursor lags the write cursor by exactly
 * [DspContext::outputLatencySamples] frames, which equals the hardware audio output latency
 * converted to samples. This guarantees that each FFT frame is computed from the audio that
 * the listener is hearing at that instant rather than audio that is still queued in the
 * hardware buffer, eliminating the visible-before-audible artifact on bass and treble
 * transients that would otherwise appear in the visualizer bands.
 *
 * @author Hamza417
 */

#pragma once

#include <cstddef>
#include "fft-context.h"

/** Number of ISO 10-band graphic equalizer bands. */
static constexpr int kDspEqBandCount = 10;

/**
 * Maximum number of EQ filter bands the engine can run at once. The graphic EQ uses the
 * first [kDspEqBandCount]; parametric presets (for example AutoEq imports) may use up to this many.
 */
static constexpr int kDspMaxEqBands = 64;

/**
 * Parametric band "type" values sent from Kotlin. The low 8 bits pick the filter shape and
 * bits 8-9 pick the channel, so presets keep both in one int.
 */
static constexpr int kPeqTypePeaking = 0;
static constexpr int kPeqTypeLowShelf = 1;
static constexpr int kPeqTypeHighShelf = 2;
static constexpr int kPeqTypeLowPass = 3;
static constexpr int kPeqTypeHighPass = 4;
static constexpr int kPeqTypeBandPass = 5;
static constexpr int kPeqTypeNotch = 6;
static constexpr int kPeqTypeMask = 0xFF;
static constexpr int kPeqChannelShift = 8;
static constexpr int kPeqChannelBoth = 0;
static constexpr int kPeqChannelLeft = 1;
static constexpr int kPeqChannelRight = 2;

/** Crossfeed delay ring size in samples (power of two); covers 0.3 ms even at 768 kHz. */
static constexpr int kCrossfeedDelaySize = 512;

/**
 * Spatial Audio ring-buffer size in samples (power of two). The longest early-reflection tap
 * is about 26 ms, which is ~20000 samples at 768 kHz, so 32768 covers every supported rate.
 */
static constexpr int kSpatialBufSize = 32768;

/** Bitmask equal to (kSpatialBufSize - 1) for fast wrap-around. */
static constexpr int kSpatialBufMask = kSpatialBufSize - 1;

/** Number of early-reflection taps per side in the Spatial Audio stage. */
static constexpr int kSpatialTapCount = 4;

/** Default limiter ceiling (linear), about -0.3 dBFS. */
static constexpr float kDspLimiterDefaultCeiling = 0.966f;

/** Maximum number of audio channels supported by the engine. */
static constexpr int kDspMaxChannels = 2;

/** Q factor (1-octave bandwidth, sqrt(2)) used for all peaking EQ bands. */
static constexpr float kDspBandQ = 1.4142135f;

/** Threshold below which a gain value is treated as 0 dB flat, skipping the biquad math. */
static constexpr float kDspFlatThresholdDb = 0.001f;

/**
 * How much of the gap between the current (active) and desired (target) biquad coefficients
 * is closed on each audio buffer callback. A value of 0.3 means 30% of the remaining
 * distance is covered per callback, so the coefficients settle smoothly over a handful
 * of buffers (~30–60 ms at typical buffer sizes) instead of jumping instantly.
 *
 * Keeping this below 1.0 is what prevents the faint crackling sound you'd otherwise
 * hear when dragging an EQ node quickly across the screen.
 */
static constexpr float kCoeffSmoothAlpha = 0.3f;

/** Shelf frequency for the bass low-shelf filter in Hz. */
static constexpr float kDspBassShelfHz = 250.0f;

/** Shelf frequency for the treble high-shelf filter in Hz. */
static constexpr float kDspTrebleShelfHz = 4000.0f;

/** Noise-shaping limits: longest error-feedback filter and most channels with their own history. */
static constexpr int kDspNsMaxTaps = 9;
static constexpr int kDspNsMaxChannels = 8;

/** Dither flavours understood by nativeDspSetDitherType. */
static constexpr int kDitherTypeOff = 0;
static constexpr int kDitherTypeRectangular = 1;
static constexpr int kDitherTypeTriangular = 2;
static constexpr int kDitherTypeTriangularHp = 3;
static constexpr int kDitherTypeShapedLipshitz = 4;
static constexpr int kDitherTypeShapedFWeighted = 5;
static constexpr int kDitherTypeShapedModifiedE = 6;
static constexpr int kDitherTypeShapedImprovedE = 7;

/**
 * ISO 10-band graphic EQ center frequencies in Hz (1-octave spacing,
 * 31 Hz through 16 kHz).
 */
static constexpr float kDspEqCenterHz[kDspEqBandCount] = {
        31.f, 62.f, 125.f, 250.f, 500.f,
        1000.f, 2000.f, 4000.f, 8000.f, 16000.f
};

/** Maximum number of samples in a single reverb delay line (~85 ms at 384 kHz). */
static constexpr int kReverbMaxDelayLen = 32768;

/**
 * Capacity of the visualizer pre-delay ring buffer in samples (power of two).
 * At 48 kHz this covers approximately 5.4 seconds, comfortably exceeding the worst-case
 * Bluetooth A2DP output latency on any shipping Android device, even at 384 kHz (680 ms).
 */
static constexpr int kVizDelayBufSamples = 262144;

/** Bitmask equivalent to (kVizDelayBufSamples - 1) for fast power-of-two modulo. */
static constexpr int kVizDelayBufMask = kVizDelayBufSamples - 1;

/** Number of parallel comb filters per reverb channel. */
static constexpr int kReverbCombCount = 4;

/** Number of series all-pass diffusors per reverb channel. */
static constexpr int kReverbAllpassCount = 2;

/** Wet-mix level below which the reverb stage is bypassed entirely. */
static constexpr float kReverbWetEpsilon = 0.001f;

/** All-pass feedback coefficient (classic Schroeder constant). */
static constexpr float kReverbAllpassG = 0.5f;

/**
 * A single ring-buffer delay line used by a comb or all-pass reverb filter.
 *
 * The buffer is heap-allocated in nativeDspCreate with length kReverbMaxDelayLen and
 * freed in nativeDspDestroy. The active length [len] may be less than the allocated
 * size and is recomputed when the sample rate or room-size parameter changes.
 */
struct ReverbLine {
    float *buf;       ///< Heap-allocated ring buffer; capacity = kReverbMaxDelayLen floats.
    int len;       ///< Active delay length in samples; always <= kReverbMaxDelayLen.
    int pos;       ///< Current write cursor within [0, len).
    float feedback;  ///< Feedback gain: controls decay time in comb filters; 0.5 in allpasses.
    float damp1;     ///< One-pole LP damping coefficient; 0 = bright, 1 = very dark.
    float dampState; ///< Single-pole LP filter state for high-frequency roll-off.
};

/**
 * All comb and all-pass delay lines for one stereo channel of the reverb unit.
 *
 * Left and right channels hold slightly different delay lengths (offset by ~23 samples
 * at 44100 Hz) to create natural stereo decorrelation without a separate stereo matrix.
 */
struct ReverbChannel {
    ReverbLine comb[kReverbCombCount];       ///< kReverbCombCount parallel comb filters.
    ReverbLine allpass[kReverbAllpassCount]; ///< kReverbAllpassCount series all-pass diffusors.
};

/**
 * Normalized second-order IIR biquad coefficients (a0 = 1).
 * Layout: b0, b1, b2, a1, a2 (Direct Form II Transposed convention).
 *
 * Stored in 64-bit double precision. Low-frequency filters at high sample rates have poles
 * very close to the unit circle, where 32-bit float coefficients and state add audible noise
 * and can shift the filter's frequency. 64-bit keeps them accurate.
 */
struct BiquadCoeffs {
    double b0 = 1.0; ///< Feed-forward coefficient for x[n].
    double b1 = 0.0; ///< Feed-forward coefficient for x[n-1].
    double b2 = 0.0; ///< Feed-forward coefficient for x[n-2].
    double a1 = 0.0; ///< Feedback coefficient for y[n-1] (sign-positive convention).
    double a2 = 0.0; ///< Feedback coefficient for y[n-2].
};

/**
 * Direct Form II Transposed biquad state for a single channel, in 64-bit double precision.
 * Holds the two delay-line values {w1, w2}.
 */
struct BiquadState {
    double w1 = 0.0; ///< First delay register.
    double w2 = 0.0; ///< Second delay register.
};

/**
 * Aggregate state for the unified native DSP processing chain.
 *
 * One [DspContext] is allocated per [nativeDspCreate] call and freed by [nativeDspDestroy].
 * All mutable effect parameters are plain floats intended to be written from the Kotlin
 * control thread via dedicated JNI setters and read from the audio thread in
 * [nativeProcessAudio]. The caller is responsible for ensuring that setter calls are
 * not concurrent with the audio callback (the Media3 / AudioTrack pipeline guarantees
 * this implicitly through its threading model).
 *
 * [fftCtx] is a non-owning pointer to the [FFTContext] that was created by
 * [VisualizerProcessor.nativeCreate]. The DSP engine accumulates a mono downmix of the
 * fully processed audio into [vizMono]; once [vizBufPos] reaches [FFTContext::size] the
 * engine applies the pre-computed Hann window, runs the PFFFT forward transform, computes
 * per-band RMS magnitudes, and stores them in [bandMagnitudes]. Kotlin can then call
 * [nativeDspReadBandMagnitudes] to atomically copy those magnitudes into its own buffer.
 *
 * @author Hamza417
 */
struct DspContext {

    /**
     * Active (currently used) biquad coefficients for each of the 10 peaking EQ bands.
     * These are what the sample-processing loop actually reads. They are smoothly nudged
     * toward [eqTargetCoeffs] at the start of every audio callback so changes from the
     * UI land gradually rather than as a hard jump.
     */
    BiquadCoeffs eqCoeffs[kDspMaxEqBands];

    /**
     * Desired biquad coefficients written by the Kotlin layer via JNI setters.
     * The audio callback interpolates [eqCoeffs] toward these values each frame using
     * [kCoeffSmoothAlpha], which is what prevents the zipper crackling on rapid drags.
     */
    BiquadCoeffs eqTargetCoeffs[kDspMaxEqBands];

    /**
     * Per-channel per-band biquad state.
     * Indexing: eqState[channel][band] — channel 0 = left/mono, channel 1 = right.
     */
    BiquadState eqState[kDspMaxChannels][kDspMaxEqBands];

    /** Which channel each EQ band filters: kPeqChannelBoth, kPeqChannelLeft or kPeqChannelRight. */
    int eqChannel[kDspMaxEqBands];

    /** Number of EQ bands the user has configured (10 for graphic mode, 1..64 for parametric). */
    int eqActiveBands;

    /**
     * Number of EQ bands the audio loop actually runs. It can be larger than [eqActiveBands]
     * for a few buffers after bands are removed, so removed bands fade out smoothly instead
     * of clicking. It shrinks back once those bands have settled to identity.
     */
    int eqProcessBands;

    /** When false only the 10-band peaking EQ stage is skipped; bass and treble remain active. */
    bool eqEnabled;

    /** True when every EQ band gain is within +/-[kDspFlatThresholdDb] of 0 dB. */
    bool eqFlat;

    /** Active biquad coefficients for the bass low-shelf filter (250 Hz). */
    BiquadCoeffs bassCoeffs;

    /** Desired bass coefficients; the audio callback smoothly moves [bassCoeffs] toward these. */
    BiquadCoeffs bassTargetCoeffs;

    /** Per-channel biquad state for the bass filter. */
    BiquadState bassState[kDspMaxChannels];

    /** True when the bass gain is effectively 0 dB. */
    bool bassFlat;

    /** Active biquad coefficients for the treble high-shelf filter (4000 Hz). */
    BiquadCoeffs trebleCoeffs;

    /** Desired treble coefficients; the audio callback smoothly moves [trebleCoeffs] toward these. */
    BiquadCoeffs trebleTargetCoeffs;

    /** Per-channel biquad state for the treble filter. */
    BiquadState trebleState[kDspMaxChannels];

    /** True when the treble gain is effectively 0 dB. */
    bool trebleFlat;

    /**
     * Direct gain component of the M/S stereo-widening matrix: 0.5 + 0.5 * width.
     * Range [0.5, 1.5]; default 1.0 (neutral / passthrough).
     */
    float directGain;

    /**
     * Cross gain component of the M/S stereo-widening matrix: 0.5 - 0.5 * width.
     * Range [-0.5, 0.5]; negative values widen beyond natural stereo.
     * Default 0.0 (neutral / passthrough).
     */
    float crossGain;

    /** Left-channel linear gain from the constant-power pan law. Default 1.0 (center). */
    float leftGain;

    /** Right-channel linear gain from the constant-power pan law. Default 1.0 (center). */
    float rightGain;

    /**
     * Tape saturation drive in [0.0, 4.0].
     * 0.0 = bypass (no processing); 4.0 = heavy saturation.
     */
    float satDrive;

    /**
     * Pre-computed gain-compensation factor for saturation: (1 + drive) / drive.
     * Keeps the perceived loudness roughly constant across all drive settings.
     */
    float satCompensation;

    /** Left-channel reverb filter state (4 combs + 2 allpasses). */
    ReverbChannel reverbL;

    /** Right-channel reverb filter state (4 combs + 2 allpasses). */
    ReverbChannel reverbR;

    /**
     * Wet signal linear gain in [0, 1]. 0 = fully dry (reverb bypassed); 1 = fully wet.
     * The dry signal gain is (1 - reverbWet) so total perceived loudness is preserved.
     */
    float reverbWet;

    /** Dry signal gain = 1 - reverbWet, cached to avoid per-frame subtraction. */
    float reverbDry;

    /** True when reverbWet exceeds kReverbWetEpsilon and the reverb stage is active. */
    bool reverbEnabled;

    /** User decay parameter [0, 1] cached so reconfigure() can rebuild coefficients. */
    float reverbDecayParam;

    /**
     * User high-frequency damping parameter [0, 1], independent of [reverbDecayParam].
     * 0.0 = brightest tail (minimal high-freq absorption); 1.0 = darkest tail (heavy damping).
     * Decoupled from decay so the user can independently control room length and tone.
     */
    float reverbDampParam;

    /** User room-size parameter [0, 1] cached so reconfigure() can resize delay lines. */
    float reverbSizeParam;

    /**
     * Non-owning pointer to the [FFTContext] shared with [VisualizerProcessor].
     * The DSP engine writes windowed mono samples to [FFTContext::input] and
     * calls [pffft_transform_ordered] directly — no additional copies needed.
     */
    FFTContext *fftCtx;

    /**
     * Scratch buffer for the mono downmix accumulation, length = [FFTContext::size].
     * Allocated on the heap by [nativeDspCreate].
     */
    float *vizMono;

    /** Current write position in [vizMono]. Resets to 0 after each completed FFT frame. */
    int vizBufPos;

    /**
     * Heap buffer of length [FFTContext::bandCount] for per-band RMS magnitudes.
     * Written by the DSP engine after each completed FFT frame; read by Kotlin via
     * [nativeDspReadBandMagnitudes].
     */
    float *bandMagnitudes;

    /** Set to true after each completed FFT frame; cleared by [nativeDspReadBandMagnitudes]. */
    bool fftFrameReady;

    /**
     * Circular pre-delay ring buffer used for output-latency compensation.
     *
     * Mono-downmixed audio is written at [vizDelayWritePos] and read back from a position
     * [outputLatencySamples] frames behind the write cursor before being fed into [vizMono].
     * This offsets the visualizer timeline by the hardware output latency so the spectrum
     * peaks coincide with the moment the listener actually hears the corresponding audio.
     *
     * Allocated with capacity [kVizDelayBufSamples] in [nativeDspCreate].
     */
    float *vizDelayBuf;

    /** Current write position within [vizDelayBuf], always in [0, kVizDelayBufSamples). */
    int vizDelayWritePos;

    /**
     * Number of samples by which the visualizer input is delayed, derived from
     * [outputLatencyMs] and [sampleRate]. Updated by [nativeDspSetOutputLatency] and
     * recalculated in [nativeDspConfigure] whenever the sample rate changes.
     * 0 = no delay (default, disables the pre-delay ring buffer entirely).
     */
    int outputLatencySamples;

    /**
     * Cached output latency in milliseconds supplied by the Kotlin layer.
     * Stored so that [nativeDspConfigure] can recompute [outputLatencySamples]
     * correctly when the sample rate changes without requiring a redundant JNI call.
     */
    int outputLatencyMs;

    /**
     * Headphone crossfeed: each ear also gets a quieter, low-passed and slightly delayed copy
     * of the other channel, like listening to speakers. Reduces fatigue from hard-panned mixes.
     */
    bool crossfeedEnabled;

    /** Level of the crossed signal (linear, 0..0.5) and the matching loudness compensation. */
    float crossfeedGain;
    float crossfeedNorm;

    /** One-pole low-pass coefficient (~700 Hz) and its per-channel state. */
    double crossfeedLpCoeff;
    double crossfeedLpL;
    double crossfeedLpR;

    /** Delay lines for the crossed signal and their shared write position and length. */
    float crossfeedDelayL[kCrossfeedDelaySize];
    float crossfeedDelayR[kCrossfeedDelaySize];
    int crossfeedDelayPos;
    int crossfeedDelaySamples;

    /** When true the stereo output is summed to mono (L = R = (L + R) / 2). */
    bool monoOutput;

    /** When true the output peak limiter runs; it stops boosted audio from clipping. */
    bool limiterEnabled;

    /** Limiter ceiling as a linear peak value in (0, 1]. */
    float limiterCeiling;

    /** Current limiter gain (1.0 = no reduction). Moves down instantly, recovers with [limiterReleaseCoeff]. */
    float limiterGain;

    /** One-pole release coefficient for the limiter, derived from the sample rate (~80 ms). */
    float limiterReleaseCoeff;

    /** Target bit depth for TPDF dither: 0 = off, 16 or 24. */
    int ditherBits;

    /** xorshift32 random state for the dither noise generator. Never zero. */
    unsigned int ditherSeed;

    /**
     * Dither flavour, one of the kDitherType* values: plain noise (rectangular, triangular,
     * high-pass triangular) or error-feedback noise shaping that moves the noise floor away
     * from the frequencies the ear is most sensitive to.
     */
    int ditherType;

    /** Per-channel quantization error history for the noise-shaping filters (newest first). */
    double nsErr[kDspNsMaxChannels][kDspNsMaxTaps];

    /** Previous uniform noise value per channel, for high-pass triangular dither. */
    float hpDitherPrev[kDspNsMaxChannels];

    /** Bass low-shelf corner frequency in Hz (user adjustable, default [kDspBassShelfHz]). */
    float bassShelfHz;

    /** Treble high-shelf corner frequency in Hz (user adjustable, default [kDspTrebleShelfHz]). */
    float trebleShelfHz;

    /** Last bass/treble shelf gains in dB, kept so a corner change can rebuild the shelves. */
    float bassShelfDb;
    float trebleShelfDb;

    /**
     * Signal meters for the Audio Info screen, held as maximums since the last read
     * (nativeDspReadMeters resets them). Peaks are linear; 1.0 = 0 dBFS.
     */
    float meterPeakIn;        ///< Highest sample entering the DSP chain (after preamp).
    float meterPeakPreLimit;  ///< Highest sample after all effects, before the limiter.
    float meterPeakOut;       ///< Highest sample leaving the DSP chain.
    float meterClipped;       ///< Samples above full scale before the limiter (would clip).
    float meterLimiterMin;    ///< Lowest limiter gain (1.0 = never reduced).

    /* ------------------------------------------------------------------------------------
     * Sound effects (Bass Enhance, Loudness, Clarity, Spatial Audio, Volume Leveler).
     * They run after saturation and before reverb. "Cur" values are touched only by the
     * audio thread and ramp toward the targets written by the JNI setters.
     * ------------------------------------------------------------------------------------ */

    /* ---- Bass Enhance (psychoacoustic harmonics + low shelf) ---- */
    bool bassEnhEnabled;
    float bassEnhAmount;        ///< Target strength [0, 1].
    float bassEnhAmountCur;     ///< Ramped strength (audio thread).
    float bassEnhCutoffHz;      ///< Bass isolation cutoff [60, 150] Hz.
    double bassEnhEnv;          ///< Peak envelope of the isolated bass (audio thread).
    double bassEnhEnvRelease;   ///< Envelope release coefficient (~50 ms).
    BiquadCoeffs bassEnhLpCoeffs, bassEnhLpTarget;       ///< Isolation low-pass at cutoff.
    BiquadCoeffs bassEnhHpCoeffs, bassEnhHpTarget;       ///< Harmonic band-pass, high-pass at cutoff.
    BiquadCoeffs bassEnhBpLpCoeffs, bassEnhBpLpTarget;   ///< Harmonic band-pass, low-pass at 4x cutoff.
    BiquadCoeffs bassEnhShelfCoeffs, bassEnhShelfTarget; ///< Optional low shelf at cutoff.
    BiquadState bassEnhLpState;   ///< Runs on the mid (L+R)/2 signal.
    BiquadState bassEnhHpState;
    BiquadState bassEnhBpLpState;
    BiquadState bassEnhShelfState[kDspMaxChannels];

    /* ---- Loudness compensation (equal-loudness shelves) ---- */
    bool loudnessEnabled;
    float loudnessLevel;        ///< Listening level [0, 100]; 100 = no compensation.
    BiquadCoeffs loudLowCoeffs, loudLowTarget;
    BiquadCoeffs loudHighCoeffs, loudHighTarget;
    BiquadState loudLowState[kDspMaxChannels];
    BiquadState loudHighState[kDspMaxChannels];

    /* ---- Clarity (high-band exciter + dynamic presence) ---- */
    bool clarityEnabled;
    float clarityAmount;        ///< Target strength [0, 1].
    float clarityAmountCur;     ///< Ramped strength (audio thread).
    BiquadCoeffs clarityHpCoeffs;     ///< 2nd-order high-pass isolating the presence band.
    BiquadCoeffs clarityHarmHpCoeffs; ///< High-pass cleaning up the generated harmonics.
    BiquadState clarityHpState[kDspMaxChannels];
    BiquadState clarityHarmHpState[kDspMaxChannels];
    float clarityEnvHi;         ///< Envelope of the high band (linked stereo).
    float clarityEnvFull;       ///< Envelope of the full band (linked stereo).
    float clarityEnvCoeff;      ///< One-pole envelope coefficient (~30 ms).

    /* ---- Spatial Audio (speaker virtualization for headphones, stereo only) ---- */
    bool spatialEnabled;
    float spatialAmount;        ///< Target strength [0, 1].
    float spatialAmountCur;     ///< Ramped strength (audio thread).
    float spatialRoomParam;     ///< Room size [0, 1]; scales the early-reflection taps.
    bool spatialRunning;        ///< Audio thread: true while the stage is processing.
    float *spatialBufL;         ///< Input history, left (kSpatialBufSize, heap).
    float *spatialBufR;         ///< Input history, right (kSpatialBufSize, heap).
    float *spatialSurL;         ///< Virtual surround-left feed history (heap).
    float *spatialSurR;         ///< Virtual surround-right feed history (heap).
    int spatialPos;             ///< Shared write cursor in [0, kSpatialBufSize).
    int spatialFrontItd;        ///< Interaural delay for the +/-30 deg speakers, samples.
    int spatialRearItd;         ///< Interaural delay for the +/-110 deg speakers, samples.
    int spatialTapL[kSpatialTapCount]; ///< Early-reflection tap delays, samples.
    int spatialTapR[kSpatialTapCount];
    double spatialFrontLpK;     ///< Head-shadow one-pole for the front far ear (~2.5 kHz).
    double spatialRearIpsiLpK;  ///< Pinna/back shadow for the rear near ear (~6 kHz).
    double spatialRearContraLpK;///< Head-shadow for the rear far ear (~1.2 kHz).
    double spatialFrontLpL, spatialFrontLpR;
    double spatialRearIpsiL, spatialRearIpsiR;
    double spatialRearContraL, spatialRearContraR;
    BiquadCoeffs spatialAmbHpCoeffs; ///< High-pass on the side (ambience) signal.
    BiquadState spatialAmbHpState;

    /* ---- Volume Leveler (slow RMS AGC) ---- */
    bool levelerEnabled;
    float levelerAmount;        ///< Strength [0, 1].
    float levelerTargetDb;      ///< Target RMS level in dBFS [-30, -10].
    double levelerMs;           ///< Mean-square detector state.
    double levelerMsCoeff;      ///< Per-sample detector coefficient (~400 ms).
    float levelerAttackCoeff;   ///< Per-block coefficient for gain going down (~300 ms).
    float levelerReleaseCoeff;  ///< Per-block coefficient for gain going up (~2.5 s).
    float levelerGainDb;        ///< Current applied gain in dB.
    float levelerGainLin;       ///< Current applied gain, linear.

    /** Sample rate of the current audio format in Hz. */
    int sampleRate;

    /** Number of interleaved audio channels (1 or 2). */
    int channelCount;
};

