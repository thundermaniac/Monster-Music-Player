package app.simple.felicity.dialogs.app

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.GridLayoutManager
import app.simple.felicity.R
import app.simple.felicity.adapters.dialogs.AdapterAudioInformation
import app.simple.felicity.analysis.AudioAnalysisResult
import app.simple.felicity.databinding.DialogAudioAnalysisBinding
import app.simple.felicity.extensions.dialogs.ScopedBottomSheetFragment
import app.simple.felicity.repository.constants.BundleConstants
import app.simple.felicity.repository.models.Audio
import app.simple.felicity.repository.utils.AudioUtils.getProperTitle
import app.simple.felicity.utils.ParcelUtils.parcelable
import app.simple.felicity.viewmodels.dialogs.AudioAnalysisViewModel
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.withCreationCallback
import kotlinx.coroutines.launch

/**
 * A bottom-sheet dialog that decodes a whole song and shows what's actually inside it:
 * peak and RMS levels, the DR value, clipping, DC offset, an averaged spectrum and an
 * estimate of the real bandwidth, along with a hint when the file looks like a lossy
 * transcode or an upsampled "hi-res" release.
 *
 * Decoding runs in [AudioAnalysisViewModel] and is cancelled when the dialog is closed.
 */
@AndroidEntryPoint
class AudioAnalysis : ScopedBottomSheetFragment() {

    private lateinit var binding: DialogAudioAnalysisBinding

    private val audio: Audio by lazy {
        requireArguments().parcelable(BundleConstants.AUDIO)
            ?: throw IllegalArgumentException("Audio is required")
    }

    private val viewModel by viewModels<AudioAnalysisViewModel>(
            extrasProducer = {
                defaultViewModelCreationExtras.withCreationCallback<AudioAnalysisViewModel.Factory> {
                    it.create(audio = audio)
                }
            }
    )

    companion object {
        private const val TAG = "AudioAnalysis"
        private const val SPAN_COUNT = 2

        fun newInstance(audio: Audio): AudioAnalysis {
            val args = Bundle()
            args.putParcelable(BundleConstants.AUDIO, audio)
            val fragment = AudioAnalysis()
            fragment.arguments = args
            return fragment
        }

        fun FragmentManager.showAudioAnalysis(audio: Audio) {
            val dialog = newInstance(audio)
            dialog.show(this, TAG)
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = DialogAudioAnalysisBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.title.text = audio.getProperTitle()

        val gridLayoutManager = GridLayoutManager(requireContext(), SPAN_COUNT)
        binding.recyclerView.layoutManager = gridLayoutManager

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { state ->
                    when (state) {
                        is AudioAnalysisViewModel.State.Progress -> {
                            binding.progressContainer.visibility = View.VISIBLE
                            binding.resultContainer.visibility = View.GONE
                            binding.progressText.text = getString(R.string.analysis_in_progress, state.percent)
                        }
                        is AudioAnalysisViewModel.State.Done -> {
                            showResult(state.result, state.rows, gridLayoutManager)
                        }
                        is AudioAnalysisViewModel.State.Failed -> {
                            binding.progressContainer.visibility = View.VISIBLE
                            binding.resultContainer.visibility = View.GONE
                            binding.loader.error()
                            binding.progressText.text = state.message
                        }
                    }
                }
            }
        }
    }

    private fun showResult(
            result: AudioAnalysisResult,
            rows: List<AdapterAudioInformation.Data>,
            gridLayoutManager: GridLayoutManager
    ) {
        binding.progressContainer.visibility = View.GONE
        binding.resultContainer.visibility = View.VISIBLE

        // Only mark the bandwidth on the graph when the content actually stops short of Nyquist
        val marker = if (result.bandwidthHz < result.sampleRate / 2f) result.bandwidthHz else -1f
        binding.spectrum.setSpectrum(result.spectrumDb, result.sampleRate, marker)

        // The same two-column grid used by the audio information dialog
        if (binding.recyclerView.adapter == null) {
            val adapter = AdapterAudioInformation(rows)
            gridLayoutManager.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                override fun getSpanSize(position: Int): Int {
                    return adapter.getSpanSize(position, SPAN_COUNT)
                }
            }
            binding.recyclerView.adapter = adapter
        }
    }
}
