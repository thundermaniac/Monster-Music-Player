package app.simple.felicity.viewmodels.dialogs

import android.app.Application
import android.media.AudioFormat
import android.util.Log
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.simple.felicity.R
import app.simple.felicity.adapters.dialogs.AdapterAudioInformation.Data
import app.simple.felicity.analysis.AudioAnalysisResult
import app.simple.felicity.analysis.AudioAnalyzer
import app.simple.felicity.repository.models.Audio
import app.simple.felicity.shared.utils.TimeUtils.toDynamicTimeString
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.log10

/**
 * Runs [AudioAnalyzer] on a single song and exposes the progress and the formatted
 * result to the [app.simple.felicity.dialogs.app.AudioAnalysis] dialog.
 *
 * The analysis lives in [viewModelScope], so it survives configuration changes and is
 * cancelled (stopping the decoder) as soon as the dialog goes away for good.
 */
@HiltViewModel(assistedFactory = AudioAnalysisViewModel.Factory::class)
class AudioAnalysisViewModel @AssistedInject constructor(
        application: Application,
        @Assisted private val audio: Audio
) : AndroidViewModel(application) {

    sealed interface State {
        /** Decoding is underway, [percent] is in 0..100. */
        data class Progress(val percent: Int) : State

        /** Analysis finished, [rows] are ready for [app.simple.felicity.adapters.dialogs.AdapterAudioInformation]. */
        data class Done(val result: AudioAnalysisResult, val rows: List<Data>) : State

        /** Analysis could not be completed, [message] is user facing. */
        data class Failed(val message: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Progress(0))
    val state: StateFlow<State> = _state.asStateFlow()

    init {
        analyze()
    }

    private fun analyze() {
        viewModelScope.launch(Dispatchers.Default) {
            try {
                val result = AudioAnalyzer.analyze(getApplication(), audio.uri.toUri()) { progress ->
                    _state.value = State.Progress((progress * 100).toInt())
                }

                _state.value = State.Done(result, buildRows(result))
            } catch (e: CancellationException) {
                throw e
            } catch (e: AudioAnalyzer.AnalysisException) {
                Log.e(TAG, "Analysis failed for ${audio.uri}", e)
                _state.value = State.Failed(getString(
                        when (e.reason) {
                            AudioAnalyzer.Reason.NO_AUDIO_TRACK -> R.string.analysis_error_no_track
                            AudioAnalyzer.Reason.UNSUPPORTED_FORMAT -> R.string.analysis_error_unsupported
                            AudioAnalyzer.Reason.DECODE_ERROR -> R.string.analysis_error_failed
                        }))
            } catch (e: Exception) {
                Log.e(TAG, "Analysis failed for ${audio.uri}", e)
                _state.value = State.Failed(getString(R.string.analysis_error_failed))
            }
        }
    }

    private fun buildRows(result: AudioAnalysisResult): List<Data> {
        val channels = channelLabels(result.channelCount)

        return buildList {
            add(data(R.string.analysis_verdict, verdictText(result), fullSpan = true))

            add(data(R.string.mime_type, result.mime))
            add(data(R.string.duration, (result.durationUs / 1000L).toDynamicTimeString()))
            add(data(R.string.sample_rate, "${result.sampleRate} Hz"))
            add(data(R.string.channels, result.channelCount.toString()))
            add(data(R.string.bit_depth, if (audio.bitPerSample > 0) "${audio.bitPerSample}-bit" else "–"))
            add(data(R.string.analysis_decoded_as, decodedAsText(result.decodedEncoding)))

            add(data(R.string.analysis_dynamic_range, result.dynamicRange?.let { "DR$it" }
                ?: getString(R.string.analysis_dr_too_short)))
            add(data(R.string.analysis_crest_factor, formatDb(ratioToDb(result.overallPeak, result.overallRms), "dB")))

            add(data(R.string.analysis_clipped_samples, result.clippedSamples.toString()))
            add(data(R.string.analysis_bandwidth, bandwidthText(result)))

            add(data(R.string.analysis_sample_peak, perChannel(channels, result.peak) { formatDb(toDb(it), "dBFS") }
                    + "\n" + "All".padEnd(PAD) + formatDb(toDb(result.overallPeak), "dBFS"), fullSpan = true))

            add(data(R.string.analysis_rms_level, perChannel(channels, result.rms) { formatDb(toDb(it), "dBFS") }
                    + "\n" + "All".padEnd(PAD) + formatDb(toDb(result.overallRms), "dBFS"), fullSpan = true))

            add(data(R.string.analysis_dc_offset, perChannel(channels, result.dcOffset) {
                String.format(Locale.getDefault(), "%+.4f %%", it * 100f)
            }, fullSpan = true))
        }
    }

    private fun verdictText(result: AudioAnalysisResult): String {
        return when (result.verdict) {
            AudioAnalysisResult.Verdict.CLEAN -> getString(R.string.analysis_verdict_clean)
            AudioAnalysisResult.Verdict.LOSSY_FORMAT -> getString(R.string.analysis_verdict_lossy_format)
            AudioAnalysisResult.Verdict.LIKELY_TRANSCODE ->
                getString(R.string.analysis_verdict_transcode, formatHz(result.bandwidthHz))
            AudioAnalysisResult.Verdict.LIKELY_UPSAMPLED ->
                getString(R.string.analysis_verdict_upsampled, formatHz(result.bandwidthHz))
            AudioAnalysisResult.Verdict.SILENT -> getString(R.string.analysis_verdict_silent)
        }
    }

    private fun bandwidthText(result: AudioAnalysisResult): String {
        val hz = formatHz(result.bandwidthHz)
        return if (result.sharpCutoff) getString(R.string.analysis_sharp_cutoff, hz) else hz
    }

    private fun decodedAsText(encoding: Int): String {
        return when (encoding) {
            AudioFormat.ENCODING_PCM_FLOAT -> getString(R.string.analysis_bit_depth_float)
            AudioFormat.ENCODING_PCM_8BIT -> getString(R.string.analysis_bit_depth_integer, 8)
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> getString(R.string.analysis_bit_depth_integer, 24)
            AudioFormat.ENCODING_PCM_32BIT -> getString(R.string.analysis_bit_depth_integer, 32)
            else -> getString(R.string.analysis_bit_depth_integer, 16)
        }
    }

    /**
     * Builds a multi-line "label  value" block, one line per channel, in the same
     * padded style the audio information dialog uses for replay gain.
     */
    private inline fun perChannel(labels: List<String>, values: FloatArray, crossinline format: (Float) -> String): String {
        return values.indices.joinToString("\n") { labels[it].padEnd(PAD) + format(values[it]) }
    }

    private fun channelLabels(count: Int): List<String> {
        return when (count) {
            1 -> listOf("Mono")
            2 -> listOf("Left", "Right")
            else -> List(count) { "Ch ${it + 1}" }
        }
    }

    private fun toDb(linear: Float): Float {
        return if (linear > 0f) (20.0 * log10(linear.toDouble())).toFloat() else Float.NEGATIVE_INFINITY
    }

    private fun ratioToDb(numerator: Float, denominator: Float): Float {
        return if (numerator > 0f && denominator > 0f) toDb(numerator / denominator) else Float.NEGATIVE_INFINITY
    }

    private fun formatDb(db: Float, unit: String): String {
        return if (db.isInfinite()) "-∞ $unit" else String.format(Locale.getDefault(), "%.2f %s", db, unit)
    }

    private fun formatHz(hz: Float): String {
        return if (abs(hz) >= 1000f) {
            String.format(Locale.getDefault(), "%.1f kHz", hz / 1000f)
        } else {
            String.format(Locale.getDefault(), "%.0f Hz", hz)
        }
    }

    private fun getString(resId: Int, vararg args: Any): String {
        return getApplication<Application>().getString(resId, *args)
    }

    private fun data(type: Int, value: String, fullSpan: Boolean = false) =
        Data(type = type, value = value, isFullSpan = fullSpan)

    @AssistedFactory
    interface Factory {
        fun create(audio: Audio): AudioAnalysisViewModel
    }

    companion object {
        private const val TAG = "AudioAnalysisViewModel"
        private const val PAD = 8
    }
}
