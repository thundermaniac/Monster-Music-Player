package app.simple.felicity.dialogs.playlists

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.lifecycleScope
import app.simple.felicity.databinding.AdapterRadioStationBinding
import app.simple.felicity.databinding.DialogRadioStationsBinding
import app.simple.felicity.engine.managers.MediaPlaybackManager
import app.simple.felicity.extensions.dialogs.ScopedBottomSheetFragment
import app.simple.felicity.repository.radio.RadioStation
import app.simple.felicity.repository.radio.RadioStationStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Lists the internet radio streams that were found inside imported M3U/M3U8/PLS
 * playlists (see [RadioStationStore]) and starts playing one when tapped.
 *
 * Streams are queued as transient, non-library [app.simple.felicity.repository.models.Audio]
 * objects; ExoPlayer handles the HTTP/ICY side on its own.
 *
 * @author Hamza417
 */
class RadioStationsDialog : ScopedBottomSheetFragment() {

    private lateinit var binding: DialogRadioStationsBinding

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = DialogRadioStationsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        viewLifecycleOwner.lifecycleScope.launch {
            val appContext = requireContext().applicationContext
            val stations = withContext(Dispatchers.IO) {
                RadioStationStore.getAll(appContext).distinctBy { it.url }
            }
            showStations(stations)
        }
    }

    private fun showStations(stations: List<RadioStation>) {
        binding.empty.visibility = if (stations.isEmpty()) View.VISIBLE else View.GONE
        binding.stations.removeAllViews()

        val inflater = LayoutInflater.from(requireContext())
        stations.forEach { station ->
            val row = AdapterRadioStationBinding.inflate(inflater, binding.stations, false)
            row.name.text = station.name
            row.url.text = station.url
            row.container.setOnClickListener {
                MediaPlaybackManager.setSongs(listOf(station.toAudio()), position = 0, autoPlay = true)
                dismiss()
            }
            binding.stations.addView(row.root)
        }
    }

    companion object {
        const val TAG = "RadioStationsDialog"

        fun newInstance(): RadioStationsDialog {
            val fragment = RadioStationsDialog()
            fragment.arguments = Bundle()
            return fragment
        }

        fun FragmentManager.showRadioStationsDialog(): RadioStationsDialog {
            val dialog = newInstance()
            dialog.show(this, TAG)
            return dialog
        }
    }
}
