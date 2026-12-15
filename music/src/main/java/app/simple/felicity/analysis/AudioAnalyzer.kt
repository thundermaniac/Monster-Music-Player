package app.simple.felicity.analysis

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Decodes a whole audio file with [MediaExtractor] + [MediaCodec] and measures it, a bit
 * like the "audio analysis" screen found in some audiophile players.
 *
 * Measured in a single pass over the decoded PCM:
 *  - sample peak, RMS and DC offset per channel
 *  - clipped samples (runs of 2+ consecutive samples at full scale)
 *  - the DR value using the common DR meter method: the track is split into 3 second
 *    blocks, each block gets an RMS (scaled by sqrt(2) so a full scale sine reads 0 dB)
 *    and a peak, then `DR = 20 * log10(second highest peak / RMS of the loudest 20% blocks)`
 *  - an averaged power spectrum (4096 point FFT, Hann window) used to estimate the real
 *    bandwidth and to spot lossy transcodes or upsampled "fake hi-res" files.
 *
 * This is CPU heavy and must be called from a background dispatcher. It checks for
 * cancellation on every decoder iteration, so cancelling the calling coroutine stops
 * decoding promptly and releases the codec.
 */
object AudioAnalyzer {

    const val FFT_SIZE = 4096

    private const val TIMEOUT_US = 10_000L
    private const val DR_BLOCK_SECONDS = 3
    private const val DR_LOUDEST_FRACTION = 0.2
    private const val CLIP_THRESHOLD = 0.9999f

    /** Upper bound of FFT frames per song, longer songs are sampled with a stride. */
    private const val MAX_FFT_FRAMES = 3000

    /** How far below the in-band level the spectrum may drop and still count as content. */
    private const val BANDWIDTH_THRESHOLD_DB = 60f

    /** Minimum level difference across a cutoff for it to be considered "sharp". */
    private const val SHARP_CUTOFF_DB = 25f

    private const val MIN_DB = -200f

    /** Codecs that are lossless, anything else is treated as a lossy source format. */
    private val LOSSLESS_MIMES = setOf(
            MediaFormat.MIMETYPE_AUDIO_FLAC,
            MediaFormat.MIMETYPE_AUDIO_RAW,
            "audio/alac",
            "audio/x-flac",
            "audio/wav",
            "audio/x-wav",
            "audio/ape",
            "audio/x-ape",
            "audio/wavpack"
    )

    enum class Reason {
        NO_AUDIO_TRACK,
        UNSUPPORTED_FORMAT,
        DECODE_ERROR
    }

    /**
     * Thrown when the file cannot be analyzed. [reason] tells the UI which message to show.
     */
    class AnalysisException(val reason: Reason, cause: Throwable? = null) : Exception(reason.name, cause)

    /**
     * Decodes and analyzes the audio at [uri].
     *
     * @param onProgress invoked from the calling thread with a value in [0, 1], only when
     *                   the whole percent changes.
     * @throws AnalysisException if the file has no audio track or can't be decoded.
     */
    suspend fun analyze(context: Context, uri: Uri, onProgress: (Float) -> Unit): AudioAnalysisResult {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null

        try {
            try {
                extractor.setDataSource(context, uri, null)
            } catch (e: IOException) {
                throw AnalysisException(Reason.DECODE_ERROR, e)
            }

            val trackIndex = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: throw AnalysisException(Reason.NO_AUDIO_TRACK)

            extractor.selectTrack(trackIndex)
            val inputFormat = extractor.getTrackFormat(trackIndex)
            val mime = inputFormat.getString(MediaFormat.KEY_MIME)!!
            val durationUs = if (inputFormat.containsKey(MediaFormat.KEY_DURATION)) {
                inputFormat.getLong(MediaFormat.KEY_DURATION)
            } else {
                0L
            }

            val decoder = try {
                MediaCodec.createDecoderByType(mime)
            } catch (e: IOException) {
                throw AnalysisException(Reason.UNSUPPORTED_FORMAT, e)
            } catch (e: IllegalArgumentException) {
                throw AnalysisException(Reason.UNSUPPORTED_FORMAT, e)
            }

            codec = decoder

            try {
                decoder.configure(inputFormat, null, null, 0)
                decoder.start()
            } catch (e: IllegalStateException) {
                throw AnalysisException(Reason.UNSUPPORTED_FORMAT, e)
            } catch (e: IllegalArgumentException) {
                throw AnalysisException(Reason.UNSUPPORTED_FORMAT, e)
            }

            val accumulator = try {
                decode(extractor, decoder, durationUs, onProgress)
            } catch (e: CancellationException) {
                throw e
            } catch (e: AnalysisException) {
                throw e
            } catch (e: IllegalStateException) {
                // MediaCodec.CodecException is an IllegalStateException too
                throw AnalysisException(Reason.DECODE_ERROR, e)
            } catch (e: IllegalArgumentException) {
                throw AnalysisException(Reason.DECODE_ERROR, e)
            }

            if (accumulator == null) {
                // The decoder accepted the stream but never produced a single sample
                throw AnalysisException(Reason.DECODE_ERROR)
            }

            return accumulator.finish(mime)
        } finally {
            try {
                codec?.stop()
            } catch (_: IllegalStateException) {
            }
            codec?.release()
            extractor.release()
        }
    }

    /**
     * Runs the extractor -> decoder loop until end of stream and feeds every decoded
     * buffer into an [Accumulator]. Returns null if the decoder never produced audio.
     */
    private suspend fun decode(
            extractor: MediaExtractor,
            decoder: MediaCodec,
            durationUs: Long,
            onProgress: (Float) -> Unit
    ): Accumulator? {
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var outputDone = false
        var encoding = AudioFormat.ENCODING_PCM_16BIT
        var accumulator: Accumulator? = null
        var scratch = FloatArray(0)
        var lastPercent = -1

        fun readOutputFormat() {
            val format = decoder.outputFormat
            encoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                format.getInteger(MediaFormat.KEY_PCM_ENCODING)
            } else {
                AudioFormat.ENCODING_PCM_16BIT
            }

            if (accumulator == null) {
                accumulator = Accumulator(
                        sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE),
                        channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT),
                        encoding = encoding,
                        expectedDurationUs = durationUs)
            }
        }

        while (!outputDone) {
            currentCoroutineContext().ensureActive()

            if (!inputDone) {
                val inIndex = decoder.dequeueInputBuffer(TIMEOUT_US)
                if (inIndex >= 0) {
                    val buffer = decoder.getInputBuffer(inIndex)
                    val size = if (buffer != null) extractor.readSampleData(buffer, 0) else -1
                    if (size < 0) {
                        decoder.queueInputBuffer(inIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        decoder.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }

            val outIndex = decoder.dequeueOutputBuffer(info, TIMEOUT_US)
            when {
                outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    readOutputFormat()
                }
                outIndex >= 0 -> {
                    if (info.size > 0) {
                        if (accumulator == null) {
                            // Some decoders never signal a format change, read it on first output
                            readOutputFormat()
                        }

                        val buffer = decoder.getOutputBuffer(outIndex)
                        if (buffer != null) {
                            buffer.position(info.offset)
                            buffer.limit(info.offset + info.size)
                            val maxSamples = info.size / bytesPerSample(encoding)
                            if (scratch.size < maxSamples) scratch = FloatArray(maxSamples)
                            val count = toFloats(buffer, encoding, scratch)
                            accumulator?.process(scratch, count)
                        }
                    }

                    decoder.releaseOutputBuffer(outIndex, false)

                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                        outputDone = true
                    }

                    if (durationUs > 0) {
                        val percent = (info.presentationTimeUs * 100 / durationUs).toInt().coerceIn(0, 100)
                        if (percent != lastPercent) {
                            lastPercent = percent
                            onProgress(percent / 100f)
                        }
                    }
                }
            }
        }

        return accumulator
    }

    private fun bytesPerSample(encoding: Int): Int {
        return when (encoding) {
            AudioFormat.ENCODING_PCM_8BIT -> 1
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
            AudioFormat.ENCODING_PCM_FLOAT, AudioFormat.ENCODING_PCM_32BIT -> 4
            else -> 2
        }
    }

    /**
     * Converts the remaining bytes of [buffer] into normalized floats in [-1, 1].
     *
     * @return number of samples written to [out].
     */
    private fun toFloats(buffer: ByteBuffer, encoding: Int, out: FloatArray): Int {
        buffer.order(ByteOrder.nativeOrder())

        when (encoding) {
            AudioFormat.ENCODING_PCM_FLOAT -> {
                val fb = buffer.asFloatBuffer()
                val n = fb.remaining()
                fb.get(out, 0, n)
                return n
            }
            AudioFormat.ENCODING_PCM_32BIT -> {
                val ib = buffer.asIntBuffer()
                val n = ib.remaining()
                for (i in 0 until n) out[i] = ib.get(i) / 2147483648f
                return n
            }
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> {
                val start = buffer.position()
                val n = buffer.remaining() / 3
                for (i in 0 until n) {
                    val p = start + i * 3
                    val v = (buffer.get(p).toInt() and 0xFF) or
                            ((buffer.get(p + 1).toInt() and 0xFF) shl 8) or
                            (buffer.get(p + 2).toInt() shl 16) // sign extends from the top byte
                    out[i] = v / 8388608f
                }
                return n
            }
            AudioFormat.ENCODING_PCM_8BIT -> {
                val start = buffer.position()
                val n = buffer.remaining()
                for (i in 0 until n) out[i] = ((buffer.get(start + i).toInt() and 0xFF) - 128) / 128f
                return n
            }
            else -> {
                val sb = buffer.asShortBuffer()
                val n = sb.remaining()
                for (i in 0 until n) out[i] = sb.get(i) / 32768f
                return n
            }
        }
    }

    /**
     * Holds all running sums for a single pass over interleaved PCM.
     */
    private class Accumulator(
            val sampleRate: Int,
            val channels: Int,
            val encoding: Int,
            expectedDurationUs: Long
    ) {
        private val peak = FloatArray(channels)
        private val sumSquares = DoubleArray(channels)
        private val sum = DoubleArray(channels)
        private val clipRun = IntArray(channels)
        private var clippedSamples = 0L
        private var totalFrames = 0L

        // DR meter state
        private val blockSize = sampleRate * DR_BLOCK_SECONDS
        private var blockFrames = 0
        private val blockSumSquares = DoubleArray(channels)
        private val blockPeak = FloatArray(channels)
        private val blockRms = Array(channels) { ArrayList<Float>() }
        private val blockPeaks = Array(channels) { ArrayList<Float>() }

        // Spectrum state
        private val fft = Fft(FFT_SIZE)
        private val fftInput = FloatArray(FFT_SIZE)
        private val re = FloatArray(FFT_SIZE)
        private val im = FloatArray(FFT_SIZE)
        private val powerSum = DoubleArray(FFT_SIZE / 2 + 1)
        private var fftFill = 0
        private var fftFrameIndex = 0L
        private var fftFramesAnalyzed = 0
        private val fftStride: Long = run {
            val estimatedFrames = expectedDurationUs / 1_000_000.0 * sampleRate / FFT_SIZE
            max(1L, ceil(estimatedFrames / MAX_FFT_FRAMES).toLong())
        }

        /** Squared magnitude of a full scale sine through a Hann window, used to normalize to dBFS. */
        private val powerNorm = (FFT_SIZE / 4.0) * (FFT_SIZE / 4.0)

        fun process(samples: FloatArray, count: Int) {
            val frames = count / channels
            var i = 0

            for (f in 0 until frames) {
                var mono = 0f

                for (c in 0 until channels) {
                    val x = samples[i++]
                    val ax = abs(x)
                    val sq = (x * x).toDouble()

                    if (ax > peak[c]) peak[c] = ax
                    sumSquares[c] += sq
                    sum[c] += x
                    blockSumSquares[c] += sq
                    if (ax > blockPeak[c]) blockPeak[c] = ax

                    if (ax >= CLIP_THRESHOLD) {
                        clipRun[c]++
                    } else {
                        if (clipRun[c] >= 2) clippedSamples += clipRun[c]
                        clipRun[c] = 0
                    }

                    mono += x
                }

                fftInput[fftFill++] = mono / channels
                if (fftFill == FFT_SIZE) {
                    if (fftFrameIndex % fftStride == 0L) analyzeFftFrame()
                    fftFrameIndex++
                    fftFill = 0
                }

                if (++blockFrames == blockSize) closeBlock()
                totalFrames++
            }
        }

        private fun analyzeFftFrame() {
            val window = fft.hannWindow
            for (k in 0 until FFT_SIZE) {
                re[k] = fftInput[k] * window[k]
                im[k] = 0f
            }

            fft.transform(re, im)

            for (k in powerSum.indices) {
                powerSum[k] += (re[k] * re[k] + im[k] * im[k]) / powerNorm
            }

            fftFramesAnalyzed++
        }

        private fun closeBlock() {
            for (c in 0 until channels) {
                blockRms[c].add(sqrt(2.0 * blockSumSquares[c] / blockFrames).toFloat())
                blockPeaks[c].add(blockPeak[c])
                blockSumSquares[c] = 0.0
                blockPeak[c] = 0f
            }
            blockFrames = 0
        }

        fun finish(mime: String): AudioAnalysisResult {
            // Flush trailing clip runs and the last partial DR block (if it's at least a second long)
            for (c in 0 until channels) {
                if (clipRun[c] >= 2) clippedSamples += clipRun[c]
            }

            if (blockFrames >= sampleRate) closeBlock()

            // A short song might not fill one FFT frame; zero pad what we have
            if (fftFramesAnalyzed == 0 && fftFill > 0) {
                for (k in fftFill until FFT_SIZE) fftInput[k] = 0f
                analyzeFftFrame()
            }

            val frames = max(totalFrames, 1L)
            val rms = FloatArray(channels) { sqrt(sumSquares[it] / frames).toFloat() }
            val overallRms = sqrt(sumSquares.sum() / (frames * channels)).toFloat()
            val dc = FloatArray(channels) { (sum[it] / frames).toFloat() }

            val spectrumDb = FloatArray(powerSum.size) {
                val avg = if (fftFramesAnalyzed > 0) powerSum[it] / fftFramesAnalyzed else 0.0
                if (avg > 0.0) max(MIN_DB, (10.0 * log10(avg)).toFloat()) else MIN_DB
            }

            val (bandwidthHz, sharpCutoff) = estimateBandwidth(spectrumDb)
            val isSilent = (peak.maxOrNull() ?: 0f) == 0f

            val verdict = when {
                isSilent -> AudioAnalysisResult.Verdict.SILENT
                mime.lowercase() !in LOSSLESS_MIMES -> AudioAnalysisResult.Verdict.LOSSY_FORMAT
                sharpCutoff && bandwidthHz in 15_000f..20_500f -> AudioAnalysisResult.Verdict.LIKELY_TRANSCODE
                sampleRate >= 88_200 && bandwidthHz < 22_500f -> AudioAnalysisResult.Verdict.LIKELY_UPSAMPLED
                else -> AudioAnalysisResult.Verdict.CLEAN
            }

            return AudioAnalysisResult(
                    mime = mime,
                    sampleRate = sampleRate,
                    channelCount = channels,
                    decodedEncoding = encoding,
                    durationUs = totalFrames * 1_000_000L / sampleRate,
                    peak = peak.copyOf(),
                    rms = rms,
                    overallRms = overallRms,
                    dcOffset = dc,
                    drPerChannel = computeDr(),
                    clippedSamples = clippedSamples,
                    spectrumDb = spectrumDb,
                    bandwidthHz = bandwidthHz,
                    sharpCutoff = sharpCutoff,
                    verdict = verdict)
        }

        /**
         * DR per channel, or null if not a single block could be measured.
         */
        private fun computeDr(): FloatArray? {
            if (blockRms[0].isEmpty()) return null

            return FloatArray(channels) { c ->
                val rmsSorted = blockRms[c].sortedDescending()
                val peaksSorted = blockPeaks[c].sortedDescending()

                val loudest = max(1, (rmsSorted.size * DR_LOUDEST_FRACTION).toInt())
                var meanSquares = 0.0
                for (i in 0 until loudest) meanSquares += rmsSorted[i].toDouble() * rmsSorted[i]
                val loudRms = sqrt(meanSquares / loudest)

                val secondPeak = if (peaksSorted.size >= 2) peaksSorted[1] else peaksSorted[0]

                if (loudRms > 0.0 && secondPeak > 0f) {
                    (20.0 * log10(secondPeak / loudRms)).toFloat()
                } else {
                    0f
                }
            }
        }

        /**
         * Finds the highest frequency whose (smoothed) level is within [BANDWIDTH_THRESHOLD_DB]
         * of the in-band level, and checks whether the spectrum drops sharply right above it.
         *
         * @return pair of bandwidth in Hz and whether the cutoff is sharp.
         */
        private fun estimateBandwidth(spectrumDb: FloatArray): Pair<Float, Boolean> {
            val binHz = sampleRate.toFloat() / FFT_SIZE
            val lastBin = spectrumDb.size - 1
            val nyquist = sampleRate / 2f

            // Smooth over a few bins so a single spurious tone doesn't decide the bandwidth
            val smoothed = FloatArray(spectrumDb.size)
            val radius = 4
            for (k in spectrumDb.indices) {
                var acc = 0f
                var n = 0
                for (j in max(0, k - radius)..min(lastBin, k + radius)) {
                    acc += spectrumDb[j]
                    n++
                }
                smoothed[k] = acc / n
            }

            val refStart = max(1, (200f / binHz).toInt())
            val refEnd = min(lastBin, (5_000f / binHz).toInt())
            var reference = 0f
            for (k in refStart..refEnd) reference += smoothed[k]
            reference /= (refEnd - refStart + 1)

            val threshold = reference - BANDWIDTH_THRESHOLD_DB

            var cutoffBin = refEnd
            for (k in lastBin downTo refEnd) {
                if (smoothed[k] >= threshold) {
                    cutoffBin = k
                    break
                }
            }

            val cutoffHz = cutoffBin * binHz

            // Content runs (almost) all the way to Nyquist, nothing was cut off
            if (cutoffHz > nyquist - 500f) return nyquist to false

            fun meanDb(fromHz: Float, toHz: Float): Float? {
                val from = max(0, (fromHz / binHz).toInt())
                val to = min(lastBin, (toHz / binHz).toInt())
                if (to < from) return null
                var acc = 0f
                for (k in from..to) acc += spectrumDb[k]
                return acc / (to - from + 1)
            }

            val below = meanDb(cutoffHz - 1_500f, cutoffHz - 300f)
            val above = meanDb(cutoffHz + 300f, min(nyquist, cutoffHz + 1_500f))
            val sharp = below != null && above != null && below - above >= SHARP_CUTOFF_DB

            return cutoffHz to sharp
        }
    }
}
