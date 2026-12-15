package app.simple.felicity.dialogs.player

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.FragmentManager
import app.simple.felicity.R
import app.simple.felicity.databinding.DialogEqInputBinding
import app.simple.felicity.decorations.equalizer.FelicityEqualizer
import app.simple.felicity.decorations.toggles.FelicityChipGroup
import app.simple.felicity.extensions.dialogs.ScopedDialogFragment
import app.simple.felicity.shared.models.ParsedBand
import app.simple.felicity.shared.utils.ViewUtils.shakeView

class EqualizerBandInputDialog : ScopedDialogFragment() {

    private lateinit var binding: DialogEqInputBinding

    private var isPeqMode: Boolean = false
    private var currentGain: Float = 0f
    private var currentFreq: Float = 0f
    private var currentQ: Float = 0f
    private var currentType: Int = 0
    private var currentEnabled: Boolean = true

    var onGainSave: ((Float) -> Unit)? = null

    /**
     * Called with the new gain, frequency, Q, packed type (shape and channel, see
     * [ParsedBand.packType]) and enabled flag of a parametric band.
     */
    var onPeqSave: ((gain: Float, freq: Float, q: Float, type: Int, enabled: Boolean) -> Unit)? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = DialogEqInputBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        requireArguments().let {
            isPeqMode = it.getBoolean(ARG_IS_PEQ_MODE, false)
            currentGain = it.getFloat(ARG_GAIN, 0f)
            currentFreq = it.getFloat(ARG_FREQ, 0f)
            currentQ = it.getFloat(ARG_Q, 0f)
            currentType = it.getInt(ARG_TYPE, 0)
            currentEnabled = it.getBoolean(ARG_ENABLED, true)
        }

        if (isPeqMode) {
            binding.inputFreq.visibility = View.VISIBLE
            binding.inputQ.visibility = View.VISIBLE
            binding.peqOptions.visibility = View.VISIBLE
            binding.inputFreq.setText(currentFreq.toString())
            binding.inputQ.setText(currentQ.toString())
            setupPeqOptions()
        } else {
            binding.inputFreq.visibility = View.GONE
            binding.inputQ.visibility = View.GONE
            binding.peqOptions.visibility = View.GONE
        }

        binding.inputGain.setText(currentGain.toString())
        binding.inputGain.setSelection(binding.inputGain.text?.length ?: 0)
        binding.inputGain.requestFocus()
        binding.inputGain.showInput()

        binding.cancel.setOnClickListener {
            dismissAllowingStateLoss()
        }

        binding.save.setOnClickListener {
            val newGain = binding.inputGain.text.toString().toFloatOrNull()

            if (isPeqMode) {
                val newFreq = binding.inputFreq.text.toString().toFloatOrNull()
                val newQ = binding.inputQ.text.toString().toFloatOrNull()

                if (newGain != null && newFreq != null && newQ != null &&
                        newGain in FelicityEqualizer.MIN_DB..FelicityEqualizer.MAX_DB &&
                        newFreq in FelicityEqualizer.PEQ_FREQ_MIN_HZ..FelicityEqualizer.PEQ_FREQ_MAX_HZ &&
                        newQ in FelicityEqualizer.PEQ_Q_MIN..FelicityEqualizer.PEQ_Q_MAX) {
                    val shape = FILTER_SHAPES.getOrElse(binding.filterType.getSelectedIndex()) {
                        ParsedBand.shapeOf(currentType)
                    }
                    val channel = CHANNELS.getOrElse(binding.channel.getSelectedIndex()) {
                        ParsedBand.channelOf(currentType)
                    }
                    onPeqSave?.invoke(newGain, newFreq, newQ,
                                      ParsedBand.packType(shape, channel),
                                      binding.bandEnabled.isChecked)
                    dismissAllowingStateLoss()
                } else {
                    binding.inputGain.shakeView()
                }
            } else {
                if (newGain != null && newGain in FelicityEqualizer.MIN_DB..FelicityEqualizer.MAX_DB) {
                    onGainSave?.invoke(newGain)
                    dismissAllowingStateLoss()
                } else {
                    binding.inputGain.shakeView()
                }
            }
        }
    }

    /** Fills the filter type and channel chips and the enabled switch from the arguments. */
    private fun setupPeqOptions() {
        binding.bandEnabled.setChecked(currentEnabled, false)

        binding.filterType.selectionMode = FelicityChipGroup.SELECTION_SINGLE
        binding.filterType.setChips(FILTER_SHAPES.indices.map {
            FelicityChipGroup.ChipButton(textResId = FILTER_SHAPE_LABELS[it], tag = FILTER_SHAPES[it])
        })
        binding.filterType.setSelectedByTag(ParsedBand.shapeOf(currentType), animate = false)

        binding.channel.selectionMode = FelicityChipGroup.SELECTION_SINGLE
        binding.channel.setChips(CHANNELS.indices.map {
            FelicityChipGroup.ChipButton(textResId = CHANNEL_LABELS[it], tag = CHANNELS[it])
        })
        binding.channel.setSelectedByTag(ParsedBand.channelOf(currentType), animate = false)
    }

    companion object {
        const val TAG = "EqualizerBandInputDialog"

        private const val ARG_IS_PEQ_MODE = "arg_is_peq_mode"
        private const val ARG_GAIN = "arg_gain"
        private const val ARG_FREQ = "arg_freq"
        private const val ARG_Q = "arg_q"
        private const val ARG_TYPE = "arg_type"
        private const val ARG_ENABLED = "arg_enabled"

        /** Filter shapes offered in the editor, in chip order. */
        private val FILTER_SHAPES = intArrayOf(
                ParsedBand.TYPE_PEAKING,
                ParsedBand.TYPE_LOW_SHELF,
                ParsedBand.TYPE_HIGH_SHELF,
                ParsedBand.TYPE_LOW_PASS,
                ParsedBand.TYPE_HIGH_PASS,
                ParsedBand.TYPE_BAND_PASS,
                ParsedBand.TYPE_NOTCH
        )

        private val FILTER_SHAPE_LABELS = intArrayOf(
                R.string.eq_filter_peak,
                R.string.eq_filter_low_shelf,
                R.string.eq_filter_high_shelf,
                R.string.eq_filter_low_pass,
                R.string.eq_filter_high_pass,
                R.string.eq_filter_band_pass,
                R.string.eq_filter_notch
        )

        /** Channels offered in the editor, in chip order. */
        private val CHANNELS = intArrayOf(
                ParsedBand.CHANNEL_BOTH,
                ParsedBand.CHANNEL_LEFT,
                ParsedBand.CHANNEL_RIGHT
        )

        private val CHANNEL_LABELS = intArrayOf(
                R.string.eq_channel_both,
                R.string.eq_channel_left,
                R.string.eq_channel_right
        )

        fun newInstance(
                isPeqMode: Boolean,
                gain: Float,
                freq: Float,
                q: Float,
                type: Int = 0,
                enabled: Boolean = true
        ): EqualizerBandInputDialog {
            return EqualizerBandInputDialog().apply {
                arguments = Bundle().apply {
                    putBoolean(ARG_IS_PEQ_MODE, isPeqMode)
                    putFloat(ARG_GAIN, gain)
                    putFloat(ARG_FREQ, freq)
                    putFloat(ARG_Q, q)
                    putInt(ARG_TYPE, type)
                    putBoolean(ARG_ENABLED, enabled)
                }
            }
        }

        fun FragmentManager.showGraphicEqInputDialog(gain: Float, onSave: (Float) -> Unit) {
            val fragment = newInstance(false, gain, 0f, 0f)
            fragment.onGainSave = onSave
            fragment.show(this, TAG)
        }

        /**
         * Shows the editor for a parametric band.
         *
         * @param type    Packed filter shape and channel (see [ParsedBand.packType]).
         * @param enabled Whether the band is currently sent to the engine.
         * @param onSave  Receives the new gain, frequency, Q, packed type and enabled flag.
         */
        fun FragmentManager.showPeqInputDialog(
                gain: Float,
                freq: Float,
                q: Float,
                type: Int,
                enabled: Boolean,
                onSave: (gain: Float, freq: Float, q: Float, type: Int, enabled: Boolean) -> Unit
        ) {
            val fragment = newInstance(true, gain, freq, q, type, enabled)
            fragment.onPeqSave = onSave
            fragment.show(this, TAG)
        }
    }
}
