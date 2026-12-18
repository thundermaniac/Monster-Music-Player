package app.simple.felicity.ui.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Outline
import android.media.AudioManager
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import app.simple.felicity.R
import app.simple.felicity.databinding.FragmentPlayerAuraBinding
import app.simple.felicity.decorations.highlight.HighlightTextView
import app.simple.felicity.decorations.lrc.view.LrcLineView
import app.simple.felicity.decorations.pager.FelicityPager
import app.simple.felicity.decorations.ripple.DynamicRippleImageButton
import app.simple.felicity.decorations.seekbars.WaveformSeekbar
import app.simple.felicity.decorations.theme.ThemeImageButton
import app.simple.felicity.decorations.views.FavoriteButton
import app.simple.felicity.decorations.views.FelicityMediaControls
import app.simple.felicity.decorations.views.FelicityVisualizer
import app.simple.felicity.decorations.views.FlexStackLayout
import app.simple.felicity.dialogs.songs.ShuffleDialog.Companion.showShuffleDialog
import app.simple.felicity.engine.managers.MediaPlaybackManager
import app.simple.felicity.engine.managers.PlaybackVolumeManager
import app.simple.felicity.extensions.fragments.BasePlayerFragment
import app.simple.felicity.preferences.AppearancePreferences
import app.simple.felicity.preferences.PlaybackPreferences
import app.simple.felicity.preferences.PlayerPreferences
import app.simple.felicity.preferences.ShufflePreferences
import app.simple.felicity.repository.constants.MediaConstants
import app.simple.felicity.theme.interfaces.ThemeChangedListener
import app.simple.felicity.theme.managers.ThemeManager
import app.simple.felicity.theme.managers.ThemeUtils
import app.simple.felicity.theme.models.Theme
import dagger.hilt.android.AndroidEntryPoint
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Aura player interface: large album art on a dark background tinted by the blurred cover, a
 * plain line seekbar, centered song details, bare transport glyphs and a volume slider.
 *
 * The screen is dark on every app theme, so all its text and icons use fixed light colors.
 * The art is drawn slightly smaller while paused and eases up to full size when playback
 * starts. All playback, seekbar, visualizer and pager logic comes from [BasePlayerFragment].
 */
@AndroidEntryPoint
class AuraPlayer : BasePlayerFragment() {

    private lateinit var binding: FragmentPlayerAuraBinding

    private val audioManager by lazy {
        requireContext().applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }

    /** True while the finger is on the volume slider, so outside updates don't fight it. */
    private var isDraggingVolume = false

    override val pager: FelicityPager
        get() = binding.pager

    override val count: TextView
        get() = binding.controls.count

    override val mediaControls: FelicityMediaControls
        get() = binding.controls.mediaControls

    override val search: View
        get() = binding.controls.search

    override val sleepTimer: DynamicRippleImageButton
        get() = binding.controls.sleepTimer

    override val menu: View
        get() = binding.controls.menu

    override val repeat: ImageView
        get() = binding.controls.repeat

    override val pcmInfo: TextView
        get() = binding.controls.pcmInfo

    override val waveformSeekbar: WaveformSeekbar
        get() = binding.controls.seekbar

    override val lyrics: View
        get() = binding.controls.lyrics

    override val favorite: FavoriteButton
        get() = binding.controls.favorite

    override val equalizer: View
        get() = binding.controls.equalizer

    override val visualizerButton: View
        get() = binding.controls.visualizerButton

    override val visualizer: FelicityVisualizer
        get() = binding.visualizer

    override val title: TextView
        get() = binding.controls.title

    override val artist: TextView
        get() = binding.controls.artist

    override val album: TextView
        get() = binding.controls.album

    /** Aura uses a plain icon for shuffle, see [setupShuffle]. */
    override val shuffle: HighlightTextView? = null

    override val idleIconTint: Int = ThemeImageButton.GRAY

    override val idleTimerIcon: Int = R.drawable.ic_timer

    override val lrc: LrcLineView
        get() = binding.lrc

    override val seekbarContainer: FlexStackLayout
        get() = binding.controls.seekbarContainer

    override val backdropBack: ImageView
        get() = binding.backdropBack

    override val backdropFront: ImageView
        get() = binding.backdropFront

    override val backButton: View
        get() = binding.controls.backButton

    private val auraThemeListener = object : ThemeChangedListener {
        override fun onThemeChanged(theme: Theme, animate: Boolean) {
            // The activity matches the bar icons to the theme; this screen stays dark.
            view?.post { whitenBarIcons() }
        }
    }

    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            updateVolumeBar()
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentPlayerAuraBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        lrc.setShowBackground(true)
        waveformSeekbar.setLineColors(
                progress = color(R.color.aura_line_progress),
                track = color(R.color.aura_line_track),
                label = color(R.color.aura_label)
        )

        setupArtCard()
        setupShuffle()
        setupVolumeBar()
        updateVisualizerIcon()
        setArtScale(MediaPlaybackManager.isPlaying(), animate = false)
        ThemeManager.addListener(auraThemeListener)
    }

    override fun onStart() {
        super.onStart()
        ContextCompat.registerReceiver(
                requireContext(),
                volumeReceiver,
                IntentFilter(VOLUME_CHANGED_ACTION),
                ContextCompat.RECEIVER_NOT_EXPORTED
        )
        updateVolumeBar()
        whitenBarIcons()
    }

    override fun onStop() {
        requireContext().unregisterReceiver(volumeReceiver)
        super.onStop()
    }

    override fun onDestroyView() {
        ThemeManager.removeListener(auraThemeListener)
        ThemeUtils.setBarColors(resources, requireActivity().window)
        binding.artCard.animate().cancel()
        super.onDestroyView()
    }

    override fun onPlaybackStateChanged(state: Int) {
        super.onPlaybackStateChanged(state)
        when (state) {
            MediaConstants.PLAYBACK_PLAYING -> setArtScale(playing = true, animate = true)
            MediaConstants.PLAYBACK_PAUSED,
            MediaConstants.PLAYBACK_STOPPED,
            MediaConstants.PLAYBACK_ENDED -> setArtScale(playing = false, animate = true)
        }
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        super.onSharedPreferenceChanged(sharedPreferences, key)
        if (view == null) return
        when (key) {
            ShufflePreferences.SHUFFLE -> updateShuffleIcon()
            PlayerPreferences.VISUALIZER_ENABLED -> updateVisualizerIcon()
            PlaybackPreferences.DVC_VOLUME,
            PlaybackPreferences.DVC_ENABLED,
            PlaybackPreferences.DVC_BLUETOOTH -> {
                // Posted so the engine has applied the change before it is read back
                binding.root.post { updateVolumeBar() }
            }
        }
    }

    override fun fadeImmersiveViews(show: Boolean, animate: Boolean) {
        super.fadeImmersiveViews(show, animate)
        fadeView(binding.controls.volumeRow, show, 1f, animate)
        fadeView(binding.controls.shuffleButton, show, shuffleAlpha(), animate)
    }

    private fun fadeView(target: View, show: Boolean, shownAlpha: Float, animate: Boolean) {
        val alpha = if (show) shownAlpha else 0f
        target.animate().cancel()
        if (show) target.visibility = View.VISIBLE
        if (animate) {
            target.animate()
                .alpha(alpha)
                .setDuration(IMMERSIVE_FADE_MS)
                .withEndAction { if (!show) target.visibility = View.INVISIBLE }
                .start()
        } else {
            target.alpha = alpha
            target.visibility = if (show) View.VISIBLE else View.INVISIBLE
        }
    }

    /** Rounds and lifts the album art so it floats above the blurred backdrop. */
    private fun setupArtCard() {
        val density = resources.displayMetrics.density
        val radius = max(AppearancePreferences.getCornerRadius(), MIN_ART_RADIUS_DP * density)
        binding.artCard.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, radius)
            }
        }
        binding.artCard.clipToOutline = true
        binding.artCard.elevation = resources.getDimension(R.dimen.aura_art_elevation)
    }

    /** Same behavior as the shuffle chip on the other players: tap shuffles, hold for options. */
    private fun setupShuffle() {
        binding.controls.shuffleButton.setOnClickListener { onShuffleClicked() }
        binding.controls.shuffleButton.setOnLongClickListener {
            childFragmentManager.showShuffleDialog()
            true
        }
        updateShuffleIcon()
    }

    private fun shuffleAlpha() = if (ShufflePreferences.isShuffleEnabled()) 1f else INACTIVE_ALPHA

    private fun updateShuffleIcon() {
        binding.controls.shuffleButton.alpha = shuffleAlpha()
    }

    private fun updateVisualizerIcon() {
        binding.controls.visualizerButton.setTintMode(
                if (PlayerPreferences.isVisualizerEnabled()) ThemeImageButton.WHITE else ThemeImageButton.GRAY
        )
    }

    // == Volume ================================================================

    /**
     * The slider drives the app's own volume while Direct Volume Control is active, because
     * the system volume is pinned to its maximum then, and the system media volume otherwise.
     */
    private fun setupVolumeBar() {
        binding.controls.volumeBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser) applyVolume(progress.toFloat() / seekBar.max)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) {
                isDraggingVolume = true
            }

            override fun onStopTrackingTouch(seekBar: SeekBar) {
                isDraggingVolume = false
                updateVolumeBar()
            }
        })
    }

    private fun applyVolume(fraction: Float) {
        if (PlaybackVolumeManager.isDvcActive) {
            val step = (fraction * 100f).roundToInt()
            if (step != PlaybackVolumeManager.getVolumeStep()) PlaybackVolumeManager.setVolumeStep(step)
            return
        }
        val index = (fraction * audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)).roundToInt()
        if (index == audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)) return
        try {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, index, 0)
        } catch (e: SecurityException) {
            // Do Not Disturb can forbid volume changes
            Log.w(TAG, "The system refused the volume change", e)
        }
    }

    private fun updateVolumeBar() {
        if (view == null || isDraggingVolume) return
        val bar = binding.controls.volumeBar
        val fraction = if (PlaybackVolumeManager.isDvcActive) {
            PlaybackVolumeManager.getVolumeStep() / 100f
        } else {
            audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() /
                    audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        }
        bar.progress = (fraction * bar.max).roundToInt()
        bar.isEnabled = PlaybackVolumeManager.isDvcActive || !audioManager.isVolumeFixed
    }

    // ==========================================================================

    private fun whitenBarIcons() {
        activity?.let { ThemeUtils.makeBarIconsWhite(it.window) }
    }

    private fun color(id: Int) = ContextCompat.getColor(requireContext(), id)

    /** Full-size art while playing, slightly smaller while paused. */
    private fun setArtScale(playing: Boolean, animate: Boolean) {
        val card = binding.artCard
        val target = if (playing) 1f else PAUSED_ART_SCALE
        card.animate().cancel()
        if (animate) {
            card.animate()
                .scaleX(target)
                .scaleY(target)
                .setDuration(ART_SCALE_DURATION_MS)
                .setInterpolator(DecelerateInterpolator(1.6f))
                .start()
        } else {
            card.scaleX = target
            card.scaleY = target
        }
    }

    companion object {
        /**
         * Creates a new instance of [AuraPlayer] with an empty argument bundle.
         *
         * @return a fresh [AuraPlayer] fragment instance
         */
        fun newInstance(): AuraPlayer {
            val args = Bundle()
            val fragment = AuraPlayer()
            fragment.arguments = args
            return fragment
        }

        const val TAG = "AuraPlayer"

        /** Sent by the system on every stream volume change; the SDK has no constant for it. */
        private const val VOLUME_CHANGED_ACTION = "android.media.VOLUME_CHANGED_ACTION"

        private const val PAUSED_ART_SCALE = 0.95f
        private const val ART_SCALE_DURATION_MS = 450L
        private const val MIN_ART_RADIUS_DP = 6f
        private const val INACTIVE_ALPHA = 0.4f
        private const val IMMERSIVE_FADE_MS = 500L
    }
}
