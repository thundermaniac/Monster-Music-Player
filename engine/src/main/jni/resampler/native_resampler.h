#pragma once

#include <vector>
#include <cstdint>
#include <cmath>
#include <memory>

/**
 * Streaming windowed-sinc (Kaiser) resampler for interleaved float audio.
 *
 * The design follows the same idea as SoX's high-quality resampler: the user picks a passband
 * edge ("cutoff", e.g. 0.97 = 97% of the lower Nyquist frequency) and a quality level that sets
 * the stopband attenuation (80 / 100 / 120 / 150 dB). The filter length and Kaiser beta are then
 * derived from those, and taps are accumulated in 64-bit double so the very-high setting is not
 * limited by float rounding.
 *
 * The filter needs [filterLen / 2] frames of lookahead, so output lags the input by that many
 * input frames; the unconsumed tail of each block is carried over in an internal history buffer.
 */
class NativeResampler {
public:
    /**
     * @param quality One of 16 (fast, 80 dB), 32 (standard, 100 dB), 64 (high, 120 dB) or
     *                128 (very high, 150 dB). Other values fall back to standard.
     * @param cutoff  Passband edge as a fraction of the lower Nyquist frequency, 0.80..0.995.
     */
    NativeResampler(int srcRate, int dstRate, int channels, int quality, float cutoff);

    ~NativeResampler() = default;

    int process(const float *input, int inFrames, float *output, int maxOutFrames, float gain);

    void reset();

    /** Upper bound on the frames a single process() call can produce for [inFrames] of input. */
    int maxOutputFrames(int inFrames) const;

    int channelCount() const { return channels; }

private:
    int srcRate;
    int dstRate;
    int channels;
    int quality;
    double cutoff;
    double attenuationDb;

    int filterLen;
    int oversample;
    std::vector<float> filterCoeffs;

    std::vector<float> history;
    std::vector<double> sumA;
    std::vector<double> sumB;

    double timePos;
    double timeStep;

    void buildFilter();
};
