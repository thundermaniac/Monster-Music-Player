package app.simple.felicity.extensions.fragments

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.text.format.DateUtils
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import app.simple.felicity.BuildConfig
import app.simple.felicity.R
import app.simple.felicity.adapters.preference.GenericPreferencesAdapter
import app.simple.felicity.databinding.FragmentPreferenceAppearanceBinding
import app.simple.felicity.databinding.HeaderPreferencesGenericBinding
import app.simple.felicity.decorations.popups.PopupMenuItem
import app.simple.felicity.decorations.popups.SharedScrollViewPopup
import app.simple.felicity.decorations.seekbars.FelicitySeekbar
import app.simple.felicity.decorations.toggles.FelicitySwitch
import app.simple.felicity.decorations.views.AppHeader
import app.simple.felicity.engine.managers.SystemAudioEffectsManager
import app.simple.felicity.enums.PreferenceType
import app.simple.felicity.models.KnobState
import app.simple.felicity.models.Preference
import app.simple.felicity.models.SeekbarState
import app.simple.felicity.preferences.AccessibilityPreferences
import app.simple.felicity.preferences.AlbumArtPreferences
import app.simple.felicity.preferences.AppearancePreferences
import app.simple.felicity.preferences.AudioPreferences
import app.simple.felicity.preferences.BehaviourPreferences
import app.simple.felicity.preferences.ConfigurationPreferences
import app.simple.felicity.preferences.EqualizerPreferences
import app.simple.felicity.preferences.OutputProfilePreferences
import app.simple.felicity.preferences.LibraryPreferences
import app.simple.felicity.preferences.PlaybackPreferences
import app.simple.felicity.preferences.PlayerPreferences
import app.simple.felicity.preferences.UserInterfacePreferences
import app.simple.felicity.repository.repositories.SongStatRepository
import app.simple.felicity.repository.services.AudioDatabaseService
import app.simple.felicity.theme.accents.AlbumArt
import app.simple.felicity.ui.preferences.sub.AccentColors
import app.simple.felicity.ui.preferences.sub.ArtistWhitelist
import app.simple.felicity.ui.preferences.sub.Language
import app.simple.felicity.ui.preferences.sub.MusicFolders
import app.simple.felicity.ui.preferences.sub.PanelVisibility
import app.simple.felicity.ui.preferences.sub.Themes
import app.simple.felicity.ui.preferences.sub.TypeFaces
import com.bumptech.glide.Glide
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import java.util.function.Supplier

@Suppress("unused")
abstract class BasePreferenceFragment : MediaFragment() {

    private var _binding: FragmentPreferenceAppearanceBinding? = null
    protected val binding: FragmentPreferenceAppearanceBinding
        get() = _binding!!

    private var _headerBinding: HeaderPreferencesGenericBinding? = null
    protected val headerBinding: HeaderPreferencesGenericBinding
        get() = _headerBinding!!

    protected open val titleRes: Int = 0
    protected open val iconRes: Int = 0

    override val wantsMiniPlayerVisible: Boolean
        get() = false

    protected open fun getPreferencesList(): List<Preference> = emptyList()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        if (titleRes != 0) {
            _binding = FragmentPreferenceAppearanceBinding.inflate(inflater, container, false)
            _headerBinding = HeaderPreferencesGenericBinding.inflate(inflater, container, false)
            return _binding!!.root
        }
        return super.onCreateView(inflater, container, savedInstanceState)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        requireHiddenMiniPlayer()

        if (titleRes != 0) {
            _headerBinding?.title?.text = getString(titleRes)
            _headerBinding?.icon?.setImageResource(iconRes)
            _binding?.header?.setContentView(_headerBinding!!.root)
            _binding?.recyclerView?.setHasFixedSize(false)
            _binding?.recyclerView?.adapter = GenericPreferencesAdapter(getPreferencesList())
            _binding?.header?.attachTo(_binding!!.recyclerView, AppHeader.ScrollMode.HIDE_ON_SCROLL)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
        _headerBinding = null
    }

    /**
     * Bookmarks:
     * Appearance Preferences: [createAppearancePanel]
     * User Interface Preferences: [createUserInterfacePanel]
     * Configuration Preferences: [createConfigurationPreferences]
     * Behavior Preferences: [createBehaviorPanel]
     * Engine Preferences: [createEnginePanel]
     * Library Preferences: [createLibraryPanel]
     * Accessibility Preferences: [createAccessibilityPanel]
     * About Preferences: [createAboutPanel]
     */

    protected fun createAppearancePanel(): List<Preference> {
        val preferences = mutableListOf<Preference>()

        val colors = Preference(type = PreferenceType.SUB_HEADER, title = R.string.colors)

        val themes = Preference(
                title = R.string.theme,
                summary = R.string.theme_summary,
                icon = R.drawable.ic_invert,
                type = PreferenceType.PANEL,
                onPreferenceAction = { view, callback ->
                    openFragment(Themes.newInstance(), Themes.TAG)
                }
        )

        val accentColor = Preference(
                title = R.string.accent_color,
                summary = R.string.accent_color_summary,
                icon = R.drawable.ic_palette,
                type = PreferenceType.PANEL,
                onPreferenceAction = { view, callback ->
                    openFragment(AccentColors.newInstance(), AccentColors.TAG)
                }
        )

        val albumArtPaletteStyle = Preference(
                title = R.string.album_art_palette_style,
                summary = R.string.album_art_palette_style_summary,
                icon = R.drawable.ic_tonality,
                type = PreferenceType.POPUP,
                valueProvider = {
                    when (AlbumArtPreferences.getPaletteStyle()) {
                        AlbumArtPreferences.PALETTE_STYLE_PASTEL -> getString(R.string.album_art_palette_style_pastel)
                        AlbumArtPreferences.PALETTE_STYLE_CHIC -> getString(R.string.album_art_palette_style_chic)
                        else -> getString(R.string.album_art_palette_style_retro)
                    }
                },
                onPreferenceAction = { view, callback ->
                    SharedScrollViewPopup(
                            container = requireContainerView(),
                            anchorView = view,
                            menuItems = listOf(
                                    PopupMenuItem(title = R.string.album_art_palette_style_pastel),
                                    PopupMenuItem(title = R.string.album_art_palette_style_chic),
                                    PopupMenuItem(title = R.string.album_art_palette_style_retro)
                            ),
                            onMenuItemClick = {
                                when (it) {
                                    R.string.album_art_palette_style_pastel -> {
                                        AlbumArtPreferences.setPaletteStyle(AlbumArtPreferences.PALETTE_STYLE_PASTEL)
                                        (view as TextView).text = getString(R.string.album_art_palette_style_pastel)
                                    }
                                    R.string.album_art_palette_style_chic -> {
                                        AlbumArtPreferences.setPaletteStyle(AlbumArtPreferences.PALETTE_STYLE_CHIC)
                                        (view as TextView).text = getString(R.string.album_art_palette_style_chic)
                                    }
                                    R.string.album_art_palette_style_retro -> {
                                        AlbumArtPreferences.setPaletteStyle(AlbumArtPreferences.PALETTE_STYLE_RETRO)
                                        (view as TextView).text = getString(R.string.album_art_palette_style_retro)
                                    }
                                }
                            }
                    ).show()
                }
        )

        val font = Preference(
                title = R.string.font,
                type = PreferenceType.SUB_HEADER,
        )

        val typeface = Preference(
                title = R.string.typeface,
                summary = R.string.typeface_summary,
                icon = R.drawable.ic_text_fields,
                type = PreferenceType.PANEL,
                onPreferenceAction = { view, callback ->
                    openFragment(TypeFaces.newInstance(), TypeFaces.TAG)
                }
        )

        val header = Preference(type = PreferenceType.SUB_HEADER, title = R.string.appearance)

        val cornerRadius = Preference(
                title = R.string.corner_radius,
                summary = R.string.corner_radius_summary,
                icon = R.drawable.ic_corner,
                type = PreferenceType.SLIDER,
                onPreferenceAction = { view, callback ->
                    AppearancePreferences.setCornerRadius((view as FelicitySeekbar).getProgress())
                },
                valueProvider = Supplier {
                    SeekbarState(
                            position = AppearancePreferences.getCornerRadius(),
                            max = AppearancePreferences.MAX_CORNER_RADIUS,
                            min = 0F,
                            default = AppearancePreferences.DEFAULT_CORNER_RADIUS,
                            leftLabel = false,
                            rightLabel = true,
                            rightLabelProvider = { progress, _, _ ->
                                String.format(Locale.getDefault(), "%.1f px", progress)
                            },
                    )
                }
        )

        val spacing = Preference(
                title = R.string.vertical_spacing,
                summary = R.string.spacing_summary,
                icon = R.drawable.ic_spacing,
                type = PreferenceType.SLIDER,
                onPreferenceAction = { view, callback ->
                    AppearancePreferences.setListSpacing((view as FelicitySeekbar).getProgress())
                },
                valueProvider = Supplier {
                    SeekbarState(
                            position = AppearancePreferences.getListSpacing(),
                            max = AppearancePreferences.MAX_SPACING,
                            min = 0F,
                            default = AppearancePreferences.DEFAULT_SPACING,
                            leftLabel = false,
                            rightLabel = true,
                            rightLabelProvider = { progress, _, _ ->
                                String.format(Locale.getDefault(), "%.1f px", progress)
                            },
                    )
                }
        )

        val effects = Preference(type = PreferenceType.SUB_HEADER, title = R.string.effects)

        val shadowEffectToggle = Preference(
                title = R.string.shadow_effect,
                summary = R.string.shadow_effect_summary,
                icon = R.drawable.ic_shadow,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, callback ->
                    AppearancePreferences.setShadowEffect((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    AppearancePreferences.isShadowEffectOn()
                }
        )

        val albumArt = Preference(type = PreferenceType.SUB_HEADER, title = R.string.album_art)

        val albumArtShadows = Preference(
                title = R.string.shadows,
                summary = R.string.album_art_shadows_summary,
                icon = R.drawable.ic_shadow,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, callback ->
                    AlbumArtPreferences.setShadowEnabled((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    AlbumArtPreferences.isShadowEnabled()
                }
        )

        val albumArtCorners = Preference(
                title = R.string.rounded_corners,
                summary = R.string.album_art_rounded_corners_summary,
                icon = R.drawable.ic_corner,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, callback ->
                    AlbumArtPreferences.setRoundedCornersEnabled((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    AlbumArtPreferences.isRoundedCornersEnabled()
                }
        )

        val albumArtCrop = Preference(
                title = R.string.crop,
                summary = R.string.album_art_crop_summary,
                icon = R.drawable.ic_crop,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, callback ->
                    AlbumArtPreferences.setCropEnabled((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    AlbumArtPreferences.isCropEnabled()
                }
        )

        val albumArtGreyscale = Preference(
                title = R.string.greyscale,
                summary = R.string.album_art_greyscale_summary,
                icon = R.drawable.ic_invert,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, callback ->
                    AlbumArtPreferences.setGreyscaleEnabled((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    AlbumArtPreferences.isGreyscaleEnabled()
                }
        )

        preferences.add(colors)
        preferences.add(themes)
        preferences.add(accentColor)
        if (AppearancePreferences.getAccentColorName() == AlbumArt.IDENTIFIER) {
            preferences.add(albumArtPaletteStyle)
        }
        preferences.add(font)
        preferences.add(typeface)
        preferences.add(header)
        preferences.add(cornerRadius)
        preferences.add(spacing)
        preferences.add(effects)
        preferences.add(shadowEffectToggle)
        preferences.add(albumArt)
        preferences.add(albumArtShadows)
        preferences.add(albumArtCorners)
        preferences.add(albumArtCrop)
        preferences.add(albumArtGreyscale)

        return preferences
    }

    protected fun createUserInterfacePanel(): List<Preference> {
        val preferences = mutableListOf<Preference>()

        val homeHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.home)

        val panelVisibility = Preference(
                title = R.string.panel_visibility,
                summary = R.string.panel_visibility_summary,
                icon = R.drawable.ic_carousel,
                type = PreferenceType.PANEL,
                onPreferenceAction = { _, _ ->
                    openFragment(PanelVisibility.newInstance(), PanelVisibility.TAG)
                }
        )

        val homeInterface = Preference(
                title = R.string.change_home_interface,
                summary = R.string.change_home_interface_summary,
                icon = R.drawable.ic_home,
                type = PreferenceType.POPUP,
                valueProvider = {
                    when (UserInterfacePreferences.getHomeInterface()) {
                        UserInterfacePreferences.HOME_INTERFACE_DASHBOARD -> getString(R.string.dashboard)
                        UserInterfacePreferences.HOME_INTERFACE_ARTFLOW -> getString(R.string.artflow)
                        UserInterfacePreferences.HOME_INTERFACE_TILED -> getString(R.string.tiled)
                        UserInterfacePreferences.HOME_INTERFACE_SIMPLE -> getString(R.string.simple)
                        else -> getString(R.string.simple)
                    }
                },
                onPreferenceAction = { view, callback ->
                    SharedScrollViewPopup(
                            container = requireContainerView(),
                            anchorView = view,
                            menuItems = listOf(
                                    PopupMenuItem(title = R.string.dashboard, summary = getString(R.string.dashboard_desc), isExperimental = true),
                                    PopupMenuItem(title = R.string.tiled, summary = getString(R.string.tiled_desc)),
                                    PopupMenuItem(title = R.string.artflow, summary = getString(R.string.artflow_desc), isExperimental = true),
                                    PopupMenuItem(title = R.string.simple, summary = getString(R.string.simple_desc))
                            ),
                            onMenuItemClick = {
                                when (it) {
                                    R.string.dashboard -> {
                                        UserInterfacePreferences.setHomeInterface(UserInterfacePreferences.HOME_INTERFACE_DASHBOARD)
                                        (view as TextView).text = getString(R.string.dashboard)
                                    }
                                    R.string.tiled -> {
                                        UserInterfacePreferences.setHomeInterface(UserInterfacePreferences.HOME_INTERFACE_TILED)
                                        (view as TextView).text = getString(R.string.tiled)
                                    }
                                    R.string.artflow -> {
                                        UserInterfacePreferences.setHomeInterface(UserInterfacePreferences.HOME_INTERFACE_ARTFLOW)
                                        (view as TextView).text = getString(R.string.artflow)
                                    }
                                    R.string.simple -> {
                                        UserInterfacePreferences.setHomeInterface(UserInterfacePreferences.HOME_INTERFACE_SIMPLE)
                                        (view as TextView).text = getString(R.string.simple)
                                    }
                                }
                            },
                            onDismiss = {

                            }
                    ).show()
                }
        )

        val miniPlayerHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.miniplayer)

        val miniplayerWidth = Preference(
                title = R.string.miniplayer_width,
                summary = R.string.miniplayer_width_summary,
                icon = -1,
                type = PreferenceType.SLIDER,
                onPreferenceAction = { view, callback ->
                    UserInterfacePreferences.setMiniplayerWidth((view as FelicitySeekbar).getProgress())
                },
                valueProvider = Supplier {
                    SeekbarState(
                            position = UserInterfacePreferences.getMiniplayerWidth(),
                            max = UserInterfacePreferences.MAX_LANDSCAPE_MINIPLAYER_WIDTH,
                            min = UserInterfacePreferences.MIN_LANDSCAPE_MINIPLAYER_WIDTH,
                            default = UserInterfacePreferences.DEFAULT_LANDSCAPE_MINIPLAYER_WIDTH,
                            leftLabel = false,
                            rightLabel = false,
                    )
                }
        )

        val marginAroundMiniplayerToggle = Preference(
                title = R.string.margin_around_miniplayer,
                summary = R.string.margin_around_miniplayer_summary,
                icon = R.drawable.ic_border_outer,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, callback ->
                    UserInterfacePreferences.setMarginAroundMiniplayer((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    UserInterfacePreferences.isMarginAroundMiniplayer()
                }
        )

        val playerHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.player)

        val playerInterface = Preference(
                title = R.string.change_player_interface,
                summary = R.string.change_player_interface_summary,
                icon = R.drawable.ic_radio,
                type = PreferenceType.POPUP,
                valueProvider = {
                    when (UserInterfacePreferences.getPlayerInterface()) {
                        UserInterfacePreferences.PLAYER_INTERFACE_FADED -> getString(R.string.faded)
                        UserInterfacePreferences.PLAYER_INTERFACE_SIMPLE -> getString(R.string.simple)
                        UserInterfacePreferences.PLAYER_INTERFACE_CAROUSEL -> getString(R.string.carousel)
                        UserInterfacePreferences.PLAYER_INTERFACE_AURA -> getString(R.string.aura)
                        else -> getString(R.string.simple)
                    }
                },
                onPreferenceAction = { view, callback ->
                    SharedScrollViewPopup(
                            container = requireContainerView(),
                            anchorView = view,
                            menuItems = listOf(
                                    PopupMenuItem(title = R.string.simple, summary = getString(R.string.simple_ui_desc)),
                                    PopupMenuItem(title = R.string.faded, summary = getString(R.string.faded_ui_desc)),
                                    PopupMenuItem(title = R.string.carousel, summary = getString(R.string.carousel_ui_desc)),
                                    PopupMenuItem(title = R.string.aura, summary = getString(R.string.aura_ui_desc))
                            ),
                            onMenuItemClick = {
                                when (it) {
                                    R.string.simple -> {
                                        UserInterfacePreferences.setPlayerInterface(UserInterfacePreferences.PLAYER_INTERFACE_SIMPLE)
                                        (view as TextView).text = getString(R.string.simple)
                                    }
                                    R.string.faded -> {
                                        UserInterfacePreferences.setPlayerInterface(UserInterfacePreferences.PLAYER_INTERFACE_FADED)
                                        (view as TextView).text = getString(R.string.faded)
                                    }
                                    R.string.carousel -> {
                                        UserInterfacePreferences.setPlayerInterface(UserInterfacePreferences.PLAYER_INTERFACE_CAROUSEL)
                                        (view as TextView).text = getString(R.string.carousel)
                                    }
                                    R.string.aura -> {
                                        UserInterfacePreferences.setPlayerInterface(UserInterfacePreferences.PLAYER_INTERFACE_AURA)
                                        (view as TextView).text = getString(R.string.aura)
                                    }
                                }
                            },
                            onDismiss = {}
                    ).show()
                }
        )

        val playerBackground = Preference(
                title = R.string.player_background,
                summary = R.string.player_background_summary,
                icon = R.drawable.ic_image,
                type = PreferenceType.POPUP,
                valueProvider = {
                    when (PlayerPreferences.getPlayerBackground()) {
                        PlayerPreferences.PLAYER_BACKGROUND_BLUR -> getString(R.string.background_blurred_art)
                        PlayerPreferences.PLAYER_BACKGROUND_GRADIENT -> getString(R.string.background_gradient)
                        PlayerPreferences.PLAYER_BACKGROUND_RADIAL -> getString(R.string.background_radial_glow)
                        PlayerPreferences.PLAYER_BACKGROUND_PLAIN -> getString(R.string.background_plain)
                        else -> getString(R.string.background_blurred_art)
                    }
                },
                onPreferenceAction = { view, callback ->
                    SharedScrollViewPopup(
                            container = requireContainerView(),
                            anchorView = view,
                            menuItems = listOf(
                                    PopupMenuItem(title = R.string.background_blurred_art, summary = getString(R.string.background_blurred_art_desc)),
                                    PopupMenuItem(title = R.string.background_gradient, summary = getString(R.string.background_gradient_desc)),
                                    PopupMenuItem(title = R.string.background_radial_glow, summary = getString(R.string.background_radial_glow_desc)),
                                    PopupMenuItem(title = R.string.background_plain, summary = getString(R.string.background_plain_desc))
                            ),
                            onMenuItemClick = {
                                val value = when (it) {
                                    R.string.background_blurred_art -> PlayerPreferences.PLAYER_BACKGROUND_BLUR
                                    R.string.background_gradient -> PlayerPreferences.PLAYER_BACKGROUND_GRADIENT
                                    R.string.background_radial_glow -> PlayerPreferences.PLAYER_BACKGROUND_RADIAL
                                    R.string.background_plain -> PlayerPreferences.PLAYER_BACKGROUND_PLAIN
                                    else -> null
                                }
                                if (value != null) {
                                    PlayerPreferences.setPlayerBackground(value)
                                    (view as TextView).text = getString(it)
                                }
                            },
                            onDismiss = {}
                    ).show()
                }
        )

        val backgroundBlur = Preference(
                title = R.string.background_blur,
                summary = R.string.background_blur_summary,
                icon = R.drawable.ic_water_drop,
                type = PreferenceType.POPUP,
                valueProvider = {
                    when (PlayerPreferences.getBlurStrength()) {
                        PlayerPreferences.BLUR_STRENGTH_LIGHT -> getString(R.string.light)
                        PlayerPreferences.BLUR_STRENGTH_MEDIUM -> getString(R.string.medium)
                        PlayerPreferences.BLUR_STRENGTH_STRONG -> getString(R.string.strong)
                        else -> getString(R.string.light)
                    }
                },
                onPreferenceAction = { view, callback ->
                    SharedScrollViewPopup(
                            container = requireContainerView(),
                            anchorView = view,
                            menuItems = listOf(
                                    PopupMenuItem(title = R.string.light),
                                    PopupMenuItem(title = R.string.medium),
                                    PopupMenuItem(title = R.string.strong)
                            ),
                            onMenuItemClick = {
                                val value = when (it) {
                                    R.string.light -> PlayerPreferences.BLUR_STRENGTH_LIGHT
                                    R.string.medium -> PlayerPreferences.BLUR_STRENGTH_MEDIUM
                                    R.string.strong -> PlayerPreferences.BLUR_STRENGTH_STRONG
                                    else -> null
                                }
                                if (value != null) {
                                    PlayerPreferences.setBlurStrength(value)
                                    (view as TextView).text = getString(it)
                                }
                            },
                            onDismiss = {}
                    ).show()
                }
        )

        val albumArtTransition = Preference(
                title = R.string.album_art_transition,
                summary = R.string.album_art_transition_summary,
                icon = R.drawable.ic_swipe,
                type = PreferenceType.POPUP,
                valueProvider = {
                    when (PlayerPreferences.getAlbumArtTransition()) {
                        PlayerPreferences.TRANSITION_SLIDE -> getString(R.string.slide)
                        PlayerPreferences.TRANSITION_FADE -> getString(R.string.fade)
                        PlayerPreferences.TRANSITION_CUBE -> getString(R.string.cube)
                        PlayerPreferences.TRANSITION_DEPTH -> getString(R.string.depth)
                        PlayerPreferences.TRANSITION_FLIP -> getString(R.string.flip)
                        else -> getString(R.string.slide)
                    }
                },
                onPreferenceAction = { view, callback ->
                    SharedScrollViewPopup(
                            container = requireContainerView(),
                            anchorView = view,
                            menuItems = listOf(
                                    PopupMenuItem(title = R.string.slide),
                                    PopupMenuItem(title = R.string.fade),
                                    PopupMenuItem(title = R.string.cube),
                                    PopupMenuItem(title = R.string.depth),
                                    PopupMenuItem(title = R.string.flip)
                            ),
                            onMenuItemClick = {
                                val value = when (it) {
                                    R.string.slide -> PlayerPreferences.TRANSITION_SLIDE
                                    R.string.fade -> PlayerPreferences.TRANSITION_FADE
                                    R.string.cube -> PlayerPreferences.TRANSITION_CUBE
                                    R.string.depth -> PlayerPreferences.TRANSITION_DEPTH
                                    R.string.flip -> PlayerPreferences.TRANSITION_FLIP
                                    else -> null
                                }
                                if (value != null) {
                                    PlayerPreferences.setAlbumArtTransition(value)
                                    (view as TextView).text = getString(it)
                                }
                            },
                            onDismiss = {}
                    ).show()
                }
        )

        val lyricsToggle = Preference(
                title = R.string.lyrics,
                summary = R.string.show_lyrics_summary,
                icon = R.drawable.ic_lyrics,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, callback ->
                    PlayerPreferences.setShowLyrics((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    PlayerPreferences.isShowLyrics()
                }
        )

        val stackMediaControlsToggle = Preference(
                title = R.string.stack_media_controls,
                summary = R.string.stack_media_controls_summary,
                icon = R.drawable.ic_play,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, callback ->
                    UserInterfacePreferences.setStackMediaControls((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    UserInterfacePreferences.isStackMediaControls()
                }
        )

        val showForwardAndRewindButtons = Preference(
                title = R.string.show_forward_rewind_buttons,
                summary = R.string.show_forward_rewind_buttons_summary,
                icon = R.drawable.ic_fast_forward,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, callback ->
                    UserInterfacePreferences.setForwardRewindButtons((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    UserInterfacePreferences.isForwardRewindButtons()
                }
        )

        val immersiveMode = Preference(
                title = R.string.immersive_mode,
                summary = R.string.immersive_mode_summary,
                icon = R.drawable.ic_fullscreen,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, callback ->
                    UserInterfacePreferences.setImmersiveMode((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    UserInterfacePreferences.isImmersiveMode()
                }
        )

        val pagesHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.pages)

        val songsFirstToggle = Preference(
                title = R.string.show_songs_first,
                summary = R.string.show_songs_first_summary,
                icon = R.drawable.ic_sort,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, _ ->
                    UserInterfacePreferences.setSongsFirstInPages((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    UserInterfacePreferences.isSongsFirstInPages()
                }
        )

        val applicationHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.application)

        val likeButton = Preference(
                title = R.string.like_icon,
                summary = R.string.like_icon_summary,
                icon = R.drawable.ic_thumb_up,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, callback ->
                    UserInterfacePreferences.setLikeIconInsteadOfThumb((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    UserInterfacePreferences.isLikeIconInsteadOfThumb()
                }
        )

        val weatherEffect = Preference(
                title = R.string.weather_effect,
                summary = R.string.weather_effect_summary,
                icon = R.drawable.ic_cloud,
                type = PreferenceType.POPUP,
                valueProvider = {
                    when (UserInterfacePreferences.getWeatherEffect()) {
                        UserInterfacePreferences.WEATHER_EFFECT_OFF -> getString(R.string.off)
                        UserInterfacePreferences.WEATHER_EFFECT_AUTO -> getString(R.string.auto)
                        UserInterfacePreferences.WEATHER_EFFECT_WINTER -> getString(R.string.winter)
                        UserInterfacePreferences.WEATHER_EFFECT_AUTUMN -> getString(R.string.autumn)
                        UserInterfacePreferences.WEATHER_EFFECT_SUMMER -> getString(R.string.summer)
                        else -> getString(R.string.auto)
                    }
                },
                onPreferenceAction = { view, _ ->
                    SharedScrollViewPopup(
                            container = requireContainerView(),
                            anchorView = view,
                            menuItems = listOf(
                                    PopupMenuItem(title = R.string.off),
                                    PopupMenuItem(title = R.string.auto),
                                    PopupMenuItem(title = R.string.winter),
                                    PopupMenuItem(title = R.string.autumn),
                                    PopupMenuItem(title = R.string.summer)
                            ),
                            onMenuItemClick = {
                                when (it) {
                                    R.string.off -> {
                                        UserInterfacePreferences.setWeatherEffect(UserInterfacePreferences.WEATHER_EFFECT_OFF)
                                        (view as TextView).text = getString(R.string.off)
                                    }
                                    R.string.auto -> {
                                        UserInterfacePreferences.setWeatherEffect(UserInterfacePreferences.WEATHER_EFFECT_AUTO)
                                        (view as TextView).text = getString(R.string.auto)
                                    }
                                    R.string.winter -> {
                                        UserInterfacePreferences.setWeatherEffect(UserInterfacePreferences.WEATHER_EFFECT_WINTER)
                                        (view as TextView).text = getString(R.string.winter)
                                    }
                                    R.string.autumn -> {
                                        UserInterfacePreferences.setWeatherEffect(UserInterfacePreferences.WEATHER_EFFECT_AUTUMN)
                                        (view as TextView).text = getString(R.string.autumn)
                                    }
                                    R.string.summer -> {
                                        UserInterfacePreferences.setWeatherEffect(UserInterfacePreferences.WEATHER_EFFECT_SUMMER)
                                        (view as TextView).text = getString(R.string.summer)
                                    }
                                }
                            },
                            onDismiss = {}
                    ).show()
                }
        )

        preferences.add(homeHeader)
        preferences.add(panelVisibility)
        preferences.add(homeInterface)
        preferences.add(playerHeader)
        preferences.add(playerInterface)
        preferences.add(playerBackground)
        preferences.add(backgroundBlur)
        preferences.add(albumArtTransition)
        preferences.add(lyricsToggle)
        preferences.add(stackMediaControlsToggle)
        preferences.add(showForwardAndRewindButtons)
        preferences.add(immersiveMode)
        preferences.add(pagesHeader)
        preferences.add(songsFirstToggle)
        preferences.add(miniPlayerHeader)
        preferences.add(miniplayerWidth)
        preferences.add(marginAroundMiniplayerToggle)
        preferences.add(applicationHeader)
        preferences.add(likeButton)
        preferences.add(weatherEffect)

        return preferences
    }

    protected fun createConfigurationPreferences(): List<Preference> {
        val preferences = mutableListOf<Preference>()

        val applicationHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.application)

        val keepScreenOn = Preference(
                title = R.string.keep_screen_on,
                summary = R.string.keep_screen_on_summary,
                icon = R.drawable.ic_keep_screen_on,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, callback ->
                    ConfigurationPreferences.setKeepScreenOn((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    ConfigurationPreferences.isKeepScreenOn()
                }
        )

        val language = Preference(
                title = R.string.language,
                summary = R.string.language_summary,
                icon = R.drawable.ic_translate,
                type = PreferenceType.PANEL,
                onPreferenceAction = { view, callback ->
                    openFragment(Language.newInstance(), Language.TAG)
                },
        )

        preferences.add(applicationHeader)
        preferences.add(keepScreenOn)
        preferences.add(language)

        return preferences
    }

    protected fun createBehaviorPanel(): List<Preference> {
        val preferences = mutableListOf<Preference>()

        // List Preference
        val listHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.list)

        val fastScrollBehavior = Preference(
                title = R.string.fast_scroll_behavior,
                summary = R.string.fast_scroll_behavior_summary,
                icon = R.drawable.ic_swipe_vertical,
                type = PreferenceType.POPUP,
                valueProvider = {
                    when (BehaviourPreferences.getFastScrollBehavior()) {
                        BehaviourPreferences.HIDE_FAST_SCROLLBAR -> getString(R.string.hide)
                        BehaviourPreferences.FADE_FAST_SCROLLBAR -> getString(R.string.fade)
                        else -> getString(R.string.fade)
                    }
                },
                onPreferenceAction = { view, _ ->
                    SharedScrollViewPopup(
                            container = requireContainerView(),
                            anchorView = view,
                            menuItems = listOf(
                                    PopupMenuItem(title = R.string.hide),
                                    PopupMenuItem(title = R.string.fade)
                            ),
                            onMenuItemClick = {
                                when (it) {
                                    R.string.hide -> {
                                        BehaviourPreferences.setFastScrollBehavior(BehaviourPreferences.HIDE_FAST_SCROLLBAR)
                                        (view as TextView).text = getString(R.string.hide)
                                    }
                                    R.string.fade -> {
                                        BehaviourPreferences.setFastScrollBehavior(BehaviourPreferences.FADE_FAST_SCROLLBAR)
                                        (view as TextView).text = getString(R.string.fade)
                                    }
                                }
                            },
                            onDismiss = {}
                    ).show()
                }
        )

        val applicationHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.application)

        val predictiveBackToggle = Preference(
                title = R.string.predictive_back,
                summary = R.string.predictive_back_summary,
                icon = R.drawable.ic_back_gesture,
                type = PreferenceType.SWITCH,
                valueProvider = {
                    BehaviourPreferences.isPredictiveBackEnabled()
                },
                onPreferenceAction = { view, callback ->
                    val isChecked = (view as FelicitySwitch).isChecked
                    BehaviourPreferences.setPredictiveBack(isChecked)
                }
        )

        val hapticToggle = Preference(
                title = R.string.haptic_feedback,
                summary = R.string.haptic_feedback_summary,
                icon = R.drawable.ic_vibration,
                type = PreferenceType.SWITCH,
                valueProvider = {
                    BehaviourPreferences.isHapticFeedbackEnabled()
                },
                onPreferenceAction = { view, callback ->
                    val isChecked = (view as FelicitySwitch).isChecked
                    BehaviourPreferences.setHapticFeedback(isChecked)
                }
        )

        val fragmentTransition = Preference(
                title = R.string.transition,
                summary = R.string.transition_summary,
                icon = -1,
                type = PreferenceType.POPUP,
                valueProvider = {
                    when (BehaviourPreferences.getFragmentTransition()) {
                        BehaviourPreferences.TRANSITION_Z -> getString(R.string.depth)
                        BehaviourPreferences.TRANSITION_X -> getString(R.string.drift)
                        else -> getString(R.string.fade)
                    }
                },
                onPreferenceAction = { view, _ ->
                    SharedScrollViewPopup(
                            container = requireContainerView(),
                            anchorView = view,
                            menuItems = listOf(
                                    PopupMenuItem(title = R.string.fade),
                                    PopupMenuItem(title = R.string.depth),
                                    PopupMenuItem(title = R.string.drift)
                            ),
                            onMenuItemClick = {
                                when (it) {
                                    R.string.fade -> {
                                        BehaviourPreferences.setFragmentTransition(BehaviourPreferences.TRANSITION_FADE)
                                        (view as TextView).text = getString(R.string.fade)
                                    }
                                    R.string.depth -> {
                                        BehaviourPreferences.setFragmentTransition(BehaviourPreferences.TRANSITION_Z)
                                        (view as TextView).text = getString(R.string.depth)
                                    }
                                    R.string.drift -> {
                                        BehaviourPreferences.setFragmentTransition(BehaviourPreferences.TRANSITION_X)
                                        (view as TextView).text = getString(R.string.drift)
                                    }
                                }
                            },
                            onDismiss = {}
                    ).show()
                }
        )

        val miniplayerHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.miniplayer)

        val miniPlayerVisibilityToggle = Preference(
                title = R.string.keep_mini_player_visible,
                summary = R.string.keep_mini_player_visible_summary,
                icon = -1,
                type = PreferenceType.SWITCH,
                valueProvider = {
                    BehaviourPreferences.isMiniplayerAlwaysVisible()
                },
                onPreferenceAction = { view, callback ->
                    val isChecked = (view as FelicitySwitch).isChecked
                    BehaviourPreferences.setMiniplayerAlwaysVisible(isChecked)
                }
        )

        val playerHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.player)

        val textChangeEffect = Preference(
                title = R.string.text_change_effect,
                summary = R.string.text_change_effect_summary,
                icon = -1,
                type = PreferenceType.POPUP,
                valueProvider = {
                    when (BehaviourPreferences.getTextChangeEffect()) {
                        BehaviourPreferences.TEXT_EFFECT_NONE -> getString(R.string.no_effect)
                        BehaviourPreferences.TEXT_EFFECT_FADE -> getString(R.string.fade)
                        BehaviourPreferences.TEXT_EFFECT_SLIDE -> getString(R.string.slide)
                        BehaviourPreferences.TEXT_EFFECT_TYPEWRITING -> getString(R.string.typewriting)
                        else -> getString(R.string.typewriting)
                    }
                },
                onPreferenceAction = { view, callback ->
                    SharedScrollViewPopup(
                            container = requireContainerView(),
                            anchorView = view,
                            menuItems = listOf(
                                    PopupMenuItem(title = R.string.no_effect),
                                    PopupMenuItem(title = R.string.fade),
                                    PopupMenuItem(title = R.string.slide),
                                    PopupMenuItem(title = R.string.typewriting)
                            ),
                            onMenuItemClick = {
                                val effect = when (it) {
                                    R.string.no_effect -> BehaviourPreferences.TEXT_EFFECT_NONE
                                    R.string.fade -> BehaviourPreferences.TEXT_EFFECT_FADE
                                    R.string.slide -> BehaviourPreferences.TEXT_EFFECT_SLIDE
                                    else -> BehaviourPreferences.TEXT_EFFECT_TYPEWRITING
                                }
                                BehaviourPreferences.setTextChangeEffect(effect)
                                (view as TextView).text = getString(it)
                            },
                            onDismiss = {}
                    ).show()
                }
        )

        preferences.add(listHeader)
        preferences.add(fastScrollBehavior)
        preferences.add(applicationHeader)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            preferences.add(predictiveBackToggle)
        }
        preferences.add(hapticToggle)
        preferences.add(fragmentTransition)
        preferences.add(miniplayerHeader)
        preferences.add(miniPlayerVisibilityToggle)
        preferences.add(playerHeader)
        preferences.add(textChangeEffect)

        return preferences
    }

    protected fun createEnginePanel(): List<Preference> {
        val preferences = mutableListOf<Preference>()

        val decoderHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.decoder)

        val currentDecoder = Preference(
                title = R.string.decoder,
                summary = R.string.decoder_choice_summary,
                icon = R.drawable.ic_memory,
                type = PreferenceType.POPUP,
                valueProvider = {
                    when (AudioPreferences.getAudioDecoder()) {
                        AudioPreferences.LOCAL_DECODER -> getString(R.string.decoder_android)
                        else -> getString(R.string.decoder_felicity)
                    }
                },
                onPreferenceAction = { view, callback ->
                    SharedScrollViewPopup(
                            container = requireContainerView(),
                            anchorView = view,
                            menuItems = listOf(
                                    PopupMenuItem(title = R.string.decoder_felicity, summary = getString(R.string.decoder_felicity_summary)),
                                    PopupMenuItem(title = R.string.decoder_android, summary = getString(R.string.decoder_android_summary))
                            ),
                            onMenuItemClick = {
                                when (it) {
                                    R.string.decoder_android -> {
                                        AudioPreferences.setAudioDecoder(AudioPreferences.LOCAL_DECODER)
                                        (view as TextView).text = getString(R.string.decoder_android)
                                    }
                                    R.string.decoder_felicity -> {
                                        AudioPreferences.setAudioDecoder(AudioPreferences.FFMPEG)
                                        (view as TextView).text = getString(R.string.decoder_felicity)
                                    }
                                }
                            },
                            onDismiss = {

                            }
                    ).show()
                }
        )

        val fallbackToSWToggle = Preference(
                title = R.string.fallback_to_software_decoder,
                summary = R.string.fallback_to_software_decoder_summary,
                icon = R.drawable.ic_warning_12dp,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, callback ->
                    AudioPreferences.setFallbackToSoftwareDecoder((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    AudioPreferences.isFallbackToSoftwareDecoderEnabled()
                }
        )

        val outputHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.output)

        /**
         * Popup that lets the user choose which low-level audio API writes the final PCM
         * to the hardware. AudioTrack is the safe default; AAudio bypasses the mixer for
         * lower latency; Oboe picks the best available API automatically at runtime.
         */
        val sinkPopup = Preference(
                title = R.string.output_sink,
                summary = R.string.output_sink_summary,
                icon = R.drawable.ic_speaker,
                type = PreferenceType.POPUP,
                valueProvider = {
                    when (AudioPreferences.getOutputSink()) {
                        AudioPreferences.SINK_AAUDIO -> getString(R.string.aaudio_enabled)
                        AudioPreferences.SINK_OBOE -> getString(R.string.oboe)
                        else -> getString(R.string.audiotrack)
                    }
                },
                onPreferenceAction = { view, _ ->
                    SharedScrollViewPopup(
                            container = requireContainerView(),
                            anchorView = view,
                            menuItems = listOf(
                                    PopupMenuItem(title = R.string.audiotrack, summary = getString(R.string.audiotrack_desc)),
                                    PopupMenuItem(title = R.string.aaudio_enabled, summary = getString(R.string.aaudio_desc)),
                                    PopupMenuItem(title = R.string.oboe, summary = getString(R.string.oboe_desc))
                            ),
                            onMenuItemClick = {
                                when (it) {
                                    R.string.aaudio_enabled -> {
                                        AudioPreferences.setOutputSink(AudioPreferences.SINK_AAUDIO)
                                        (view as TextView).text = getString(R.string.aaudio_enabled)
                                    }
                                    R.string.oboe -> {
                                        AudioPreferences.setOutputSink(AudioPreferences.SINK_OBOE)
                                        (view as TextView).text = getString(R.string.oboe)
                                    }
                                    else -> {
                                        AudioPreferences.setOutputSink(AudioPreferences.SINK_AUDIO_TRACK)
                                        (view as TextView).text = getString(R.string.audiotrack)
                                    }
                                }
                            },
                            onDismiss = {}
                    ).show()
                }
        )

        val usbDacControl = Preference(
                title = R.string.usb_dac,
                summary = R.string.usb_dac_control_summary,
                icon = R.drawable.ic_usb,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, callback ->
                    AudioPreferences.setUsbDac((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    AudioPreferences.isUsbDacEnabled()
                }
        )

        val hiresToggle = Preference(
                title = R.string.high_resolution_output,
                summary = R.string.high_resolution_output_summary,
                icon = R.drawable.ic_hires_12dp,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, callback ->
                    AudioPreferences.setHiresOutput((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    AudioPreferences.isHiresOutputEnabled()
                }
        )

        val crossfadeHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.crossfade)

        val crossfadeToggle = Preference(
                title = R.string.crossfade,
                summary = R.string.crossfade_summary,
                icon = R.drawable.ic_join_right,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, callback ->
                    AudioPreferences.setCrossfadeEnabled((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    AudioPreferences.isCrossfadeEnabled()
                }
        )

        val crossfadeManualSkipToggle = Preference(
                title = R.string.crossfade_manual_skips,
                summary = R.string.crossfade_manual_skips_summary,
                icon = -1,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, callback ->
                    AudioPreferences.setCrossfadeManualSkip((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    AudioPreferences.isCrossfadeManualSkipEnabled()
                }
        )

        val crossfadeDurationSlider = Preference(
                title = R.string.crossfade_duration,
                summary = R.string.crossfade_duration_summary,
                icon = R.drawable.ic_timelapse,
                type = PreferenceType.SLIDER,
                valueProvider = {
                    Log.d(TAG, AudioPreferences.getCrossfadeDuration().toString())
                    SeekbarState(
                            position = AudioPreferences.getCrossfadeDuration().toFloat(),
                            max = 10000F,
                            min = 1000F,
                            stepSize = 500F,
                            default = AudioPreferences.DEFAULT_CROSSFADE_DURATION.toFloat(),
                            leftLabel = false,
                            rightLabel = true,
                            rightLabelProvider = { progress, _, _ ->
                                String.format(Locale.getDefault(), "%.1f s", progress / 1000f)
                            },
                    )
                },
                onPreferenceAction = { view, _ ->
                    AudioPreferences.setCrossfadeDuration((view as FelicitySeekbar).getProgress().toLong())
                }
        )

        val visualizerHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.visualizer)

        val fftResolutionPopup = Preference(
                title = R.string.fft_resolution,
                summary = R.string.fft_resolution_summary,
                icon = R.drawable.ic_graphic_eq,
                type = PreferenceType.POPUP,
                valueProvider = {
                    when (AudioPreferences.getFftResolution()) {
                        AudioPreferences.FFT_RESOLUTION_VERY_LOW -> getString(R.string.fft_resolution_very_low)
                        AudioPreferences.FFT_RESOLUTION_LOW -> getString(R.string.fft_resolution_low)
                        AudioPreferences.FFT_RESOLUTION_HIGH -> getString(R.string.fft_resolution_high)
                        AudioPreferences.FFT_RESOLUTION_ULTRA -> getString(R.string.fft_resolution_ultra)
                        else -> getString(R.string.fft_resolution_normal)
                    }
                },
                onPreferenceAction = { view, _ ->
                    SharedScrollViewPopup(
                            container = requireContainerView(),
                            anchorView = view,
                            menuItems = listOf(
                                    PopupMenuItem(title = R.string.fft_resolution_very_low),
                                    PopupMenuItem(title = R.string.fft_resolution_low),
                                    PopupMenuItem(title = R.string.fft_resolution_normal),
                                    PopupMenuItem(title = R.string.fft_resolution_high),
                                    PopupMenuItem(title = R.string.fft_resolution_ultra)
                            ),
                            onMenuItemClick = {
                                when (it) {
                                    R.string.fft_resolution_very_low -> {
                                        AudioPreferences.setFftResolution(AudioPreferences.FFT_RESOLUTION_VERY_LOW)
                                        (view as TextView).text = getString(R.string.fft_resolution_very_low)
                                    }
                                    R.string.fft_resolution_low -> {
                                        AudioPreferences.setFftResolution(AudioPreferences.FFT_RESOLUTION_LOW)
                                        (view as TextView).text = getString(R.string.fft_resolution_low)
                                    }
                                    R.string.fft_resolution_high -> {
                                        AudioPreferences.setFftResolution(AudioPreferences.FFT_RESOLUTION_HIGH)
                                        (view as TextView).text = getString(R.string.fft_resolution_high)
                                    }
                                    R.string.fft_resolution_ultra -> {
                                        AudioPreferences.setFftResolution(AudioPreferences.FFT_RESOLUTION_ULTRA)
                                        (view as TextView).text = getString(R.string.fft_resolution_ultra)
                                    }
                                    else -> {
                                        AudioPreferences.setFftResolution(AudioPreferences.FFT_RESOLUTION_NORMAL)
                                        (view as TextView).text = getString(R.string.fft_resolution_normal)
                                    }
                                }
                            },
                            onDismiss = {}
                    ).show()
                }
        )

        val audioQualityHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.audio_quality)

        val resamplerQualityPopup = Preference(
                title = R.string.resampler_quality,
                summary = R.string.resampler_quality_summary,
                icon = R.drawable.ic_memory,
                type = PreferenceType.POPUP,
                valueProvider = {
                    when (AudioPreferences.getResamplerQuality()) {
                        AudioPreferences.RESAMPLER_QUALITY_FAST -> getString(R.string.resampler_quality_fast)
                        AudioPreferences.RESAMPLER_QUALITY_HIGH -> getString(R.string.resampler_quality_high)
                        AudioPreferences.RESAMPLER_QUALITY_ULTRA -> getString(R.string.resampler_quality_ultra)
                        else -> getString(R.string.resampler_quality_standard)
                    }
                },
                onPreferenceAction = { view, _ ->
                    SharedScrollViewPopup(
                            container = requireContainerView(),
                            anchorView = view,
                            menuItems = listOf(
                                    PopupMenuItem(title = R.string.resampler_quality_fast),
                                    PopupMenuItem(title = R.string.resampler_quality_standard),
                                    PopupMenuItem(title = R.string.resampler_quality_high),
                                    PopupMenuItem(title = R.string.resampler_quality_ultra)
                            ),
                            onMenuItemClick = {
                                val quality = when (it) {
                                    R.string.resampler_quality_fast -> AudioPreferences.RESAMPLER_QUALITY_FAST
                                    R.string.resampler_quality_high -> AudioPreferences.RESAMPLER_QUALITY_HIGH
                                    R.string.resampler_quality_ultra -> AudioPreferences.RESAMPLER_QUALITY_ULTRA
                                    else -> AudioPreferences.RESAMPLER_QUALITY_STANDARD
                                }
                                AudioPreferences.setResamplerQuality(quality)
                                (view as TextView).text = getString(it)
                            },
                            onDismiss = {}
                    ).show()
                }
        )

        /** A row with a round knob for a numeric value; the state is rebuilt on every bind. */
        fun knobRow(title: Int, summary: Int, icon: Int, state: () -> KnobState) = Preference(
                title = title,
                summary = summary,
                icon = icon,
                type = PreferenceType.KNOB,
                valueProvider = Supplier { state() },
                onPreferenceAction = null
        )

        fun dbKnobLabel(db: Float): String =
            if (abs(db) < 0.05f) "0 dB" else String.format(Locale.US, "%+.1f dB", db)

        fun hzKnobLabel(hz: Float): String = if (hz >= 1000f) {
            String.format(Locale.US, "%.1f kHz", hz / 1000f)
        } else {
            String.format(Locale.US, "%.0f Hz", hz)
        }

        val resamplerCutoffPopup = knobRow(
                title = R.string.resampler_cutoff_title,
                summary = R.string.resampler_cutoff_summary,
                icon = R.drawable.ic_graphic_eq
        ) {
            KnobState(
                    value = AudioPreferences.getResamplerCutoff(),
                    min = 0.80f,
                    max = 0.995f,
                    default = AudioPreferences.DEFAULT_RESAMPLER_CUTOFF,
                    step = 0.005f,
                    startLabel = "80%",
                    endLabel = "99.5%",
                    label = { String.format(Locale.US, "%.1f%%", it * 100f) },
                    onChange = { AudioPreferences.setResamplerCutoff(it) }
            )
        }

        /** A popup row whose choices are plain labels; [onPick] gets the chosen position. */
        fun choicePopup(title: Int, summary: Int, icon: Int, labels: () -> List<String>,
                        current: () -> Int, onPick: (Int) -> Unit) = Preference(
                title = title,
                summary = summary,
                icon = icon,
                type = PreferenceType.POPUP,
                valueProvider = {
                    val l = labels()
                    l.getOrElse(current()) { l.first() }
                },
                onPreferenceAction = { view, _ ->
                    val l = labels()
                    SharedScrollViewPopup(
                            container = requireContainerView(),
                            anchorView = view,
                            menuItems = l.map { PopupMenuItem(title = it) },
                            onMenuItemClick = { index ->
                                if (index in l.indices) {
                                    onPick(index)
                                    (view as TextView).text = l[index]
                                }
                            },
                            onDismiss = {}
                    ).show()
                }
        )

        fun hzLabel(hz: Float): String = if (hz >= 1000f) {
            String.format(Locale.US, if (hz % 1000f == 0f) "%.0f kHz" else "%.1f kHz", hz / 1000f)
        } else {
            String.format(Locale.US, "%.0f Hz", hz)
        }

        val ditherTypes = intArrayOf(
                AudioPreferences.DITHER_TYPE_OFF,
                AudioPreferences.DITHER_TYPE_RECTANGULAR,
                AudioPreferences.DITHER_TYPE_TRIANGULAR,
                AudioPreferences.DITHER_TYPE_TRIANGULAR_HP,
                AudioPreferences.DITHER_TYPE_SHAPED_LIPSHITZ,
                AudioPreferences.DITHER_TYPE_SHAPED_F_WEIGHTED,
                AudioPreferences.DITHER_TYPE_SHAPED_MODIFIED_E,
                AudioPreferences.DITHER_TYPE_SHAPED_IMPROVED_E
        )
        val ditherLabels = intArrayOf(
                R.string.off,
                R.string.dither_rectangular,
                R.string.dither_triangular,
                R.string.dither_triangular_hp,
                R.string.dither_shaped_lipshitz,
                R.string.dither_shaped_f_weighted,
                R.string.dither_shaped_modified_e,
                R.string.dither_shaped_improved_e
        )

        val ditherToggle = choicePopup(
                title = R.string.dither,
                summary = R.string.dither_summary,
                icon = R.drawable.ic_tonality,
                labels = { ditherLabels.map { getString(it) } },
                current = { ditherTypes.indexOf(AudioPreferences.getDitherType()).coerceAtLeast(0) },
                onPick = { AudioPreferences.setDitherType(ditherTypes[it]) }
        )

        val outputSampleRatePopup = choicePopup(
                title = R.string.output_sample_rate,
                summary = R.string.output_sample_rate_summary,
                icon = R.drawable.ic_waves,
                labels = {
                    AudioPreferences.OUTPUT_SAMPLE_RATES.map {
                        if (it == AudioPreferences.OUTPUT_SAMPLE_RATE_FOLLOW) getString(R.string.follow_track)
                        else hzLabel(it.toFloat())
                    }
                },
                current = { AudioPreferences.OUTPUT_SAMPLE_RATES.indexOf(AudioPreferences.getOutputSampleRate()).coerceAtLeast(0) },
                onPick = { AudioPreferences.setOutputSampleRate(AudioPreferences.OUTPUT_SAMPLE_RATES[it]) }
        )

        val toneHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.tone_controls)

        val bassFrequencyPopup = knobRow(
                title = R.string.bass_frequency,
                summary = R.string.bass_frequency_summary,
                icon = R.drawable.ic_tune
        ) {
            KnobState(
                    value = EqualizerPreferences.getBassFrequency(),
                    min = 30f,
                    max = 500f,
                    default = EqualizerPreferences.DEFAULT_BASS_FREQUENCY,
                    step = 5f,
                    logarithmic = true,
                    startLabel = "30",
                    endLabel = "500",
                    label = { hzKnobLabel(it) },
                    onChange = { EqualizerPreferences.setBassFrequency(it) }
            )
        }

        val trebleFrequencyPopup = knobRow(
                title = R.string.treble_frequency,
                summary = R.string.treble_frequency_summary,
                icon = -1
        ) {
            KnobState(
                    value = EqualizerPreferences.getTrebleFrequency(),
                    min = 1000f,
                    max = 16000f,
                    default = EqualizerPreferences.DEFAULT_TREBLE_FREQUENCY,
                    step = 100f,
                    logarithmic = true,
                    startLabel = "1k",
                    endLabel = "16k",
                    label = { hzKnobLabel(it) },
                    onChange = { EqualizerPreferences.setTrebleFrequency(it) }
            )
        }

        val crossfadeModes = intArrayOf(
                AudioPreferences.CROSSFADE_MODE_ALWAYS,
                AudioPreferences.CROSSFADE_MODE_SHUFFLE_ONLY,
                AudioPreferences.CROSSFADE_MODE_SKIP_SAME_ALBUM
        )
        val crossfadeModePopup = choicePopup(
                title = R.string.crossfade_mode,
                summary = R.string.crossfade_mode_summary,
                icon = -1,
                labels = {
                    listOf(getString(R.string.crossfade_mode_always),
                           getString(R.string.crossfade_mode_shuffle),
                           getString(R.string.crossfade_mode_skip_album))
                },
                current = { crossfadeModes.indexOf(AudioPreferences.getCrossfadeMode()).coerceAtLeast(0) },
                onPick = { AudioPreferences.setCrossfadeMode(crossfadeModes[it]) }
        )

        fun gainKnob(value: () -> Float, set: (Float) -> Unit) = KnobState(
                value = value(),
                min = -15f,
                max = 15f,
                default = 0f,
                step = 0.5f,
                centerSnap = true,
                startLabel = "-15",
                endLabel = "+15",
                label = { dbKnobLabel(it) },
                onChange = set
        )

        val replayGainPreampPopup = knobRow(
                title = R.string.replay_gain_preamp,
                summary = R.string.replay_gain_preamp_summary,
                icon = -1
        ) { gainKnob(EqualizerPreferences::getReplayGainPreampDb, EqualizerPreferences::setReplayGainPreampDb) }

        val replayGainUntaggedPopup = knobRow(
                title = R.string.replay_gain_untagged,
                summary = R.string.replay_gain_untagged_summary,
                icon = -1
        ) { gainKnob(EqualizerPreferences::getReplayGainUntaggedDb, EqualizerPreferences::setReplayGainUntaggedDb) }

        val replayGainClippingToggle = Preference(
                title = R.string.replay_gain_prevent_clipping,
                summary = R.string.replay_gain_prevent_clipping_summary,
                icon = -1,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, _ ->
                    EqualizerPreferences.setReplayGainPreventClipping((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    EqualizerPreferences.isReplayGainPreventClipping()
                }
        )

        val limiterToggle = Preference(
                title = R.string.output_limiter,
                summary = R.string.output_limiter_summary,
                icon = R.drawable.ic_volume_up,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, _ ->
                    AudioPreferences.setOutputLimiter((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    AudioPreferences.isOutputLimiterEnabled()
                }
        )

        val crossfeedToggle = Preference(
                title = R.string.crossfeed,
                summary = R.string.crossfeed_summary,
                icon = R.drawable.ic_headset,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, _ ->
                    AudioPreferences.setCrossfeed((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    AudioPreferences.isCrossfeedEnabled()
                }
        )

        val monoToggle = Preference(
                title = R.string.mono_output,
                summary = R.string.mono_output_summary,
                icon = R.drawable.ic_headset,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, _ ->
                    AudioPreferences.setMonoOutput((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    AudioPreferences.isMonoOutputEnabled()
                }
        )

        val perOutputProfilesToggle = Preference(
                title = R.string.per_output_profiles,
                summary = R.string.per_output_profiles_summary,
                icon = R.drawable.ic_speaker,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, _ ->
                    OutputProfilePreferences.setPerOutputProfilesEnabled((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    OutputProfilePreferences.isPerOutputProfilesEnabled()
                }
        )

        // ---- Volume: Direct Volume Control ------------------------------------------------------ //

        val volumeHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.volume)

        val dvcToggle = Preference(
                title = R.string.direct_volume_control,
                summary = R.string.direct_volume_control_summary,
                icon = R.drawable.ic_volume_up,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, _ ->
                    PlaybackPreferences.setDvcEnabled((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    PlaybackPreferences.isDvcEnabled()
                }
        )

        val dvcBluetoothToggle = Preference(
                title = R.string.dvc_bluetooth,
                summary = R.string.dvc_bluetooth_summary,
                icon = R.drawable.ic_headset,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, _ ->
                    PlaybackPreferences.setDvcBluetooth((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    PlaybackPreferences.isDvcBluetoothEnabled()
                }
        )

        // ---- Dolby Atmos & spatial audio ---------------------------------------------------- //

        val dolbyHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.dolby_atmos_and_spatial_audio)

        val dolbyEffects = SystemAudioEffectsManager.findDolbyEffects()

        /**
         * Opens the phone's own Dolby Atmos (or system sound effects) screen bound to Felicity's
         * audio session. The summary says whether the firmware ships a Dolby effect at all.
         */
        val dolbyAtmos = Preference(
                title = R.string.dolby_atmos,
                summary = if (dolbyEffects.isNotEmpty()) {
                    getString(R.string.dolby_atmos_found,
                              dolbyEffects.joinToString { effect -> effect.name.ifBlank { effect.implementor } })
                } else {
                    getString(R.string.dolby_atmos_not_found)
                },
                icon = R.drawable.ic_surround_sound,
                type = PreferenceType.NORMAL,
                onPreferenceAction = { _, _ ->
                    val result = SystemAudioEffectsManager.openSystemEffectsPanel(requireActivity())
                    if (result == SystemAudioEffectsManager.PanelResult.NONE) {
                        Toast.makeText(requireContext(), R.string.dolby_panel_failed, Toast.LENGTH_SHORT).show()
                    }
                }
        )

        val spatialStatus = SystemAudioEffectsManager.getSpatializerStatus(requireContext())
        val spatialStatusText = buildString {
            append(when {
                       !spatialStatus.supported -> getString(R.string.spatial_status_unsupported)
                       !spatialStatus.enabled -> getString(R.string.spatial_status_off_in_system)
                       !spatialStatus.available -> getString(R.string.spatial_status_unavailable)
                       else -> getString(R.string.spatial_status_ready)
                   })
            if (spatialStatus.headTrackerAvailable) {
                append(' ')
                append(getString(R.string.spatial_status_head_tracking))
            }
        }

        val spatialAudioToggle = Preference(
                title = R.string.spatial_audio_system,
                summary = getString(R.string.spatial_audio_system_summary) + "\n" + spatialStatusText,
                icon = R.drawable.ic_waves,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, _ ->
                    AudioPreferences.setSpatialAudio((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    AudioPreferences.isSpatialAudioEnabled()
                }
        )

        val systemEffectsSessionToggle = Preference(
                title = R.string.system_effects_session,
                summary = R.string.system_effects_session_summary,
                icon = R.drawable.ic_equalizer,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, _ ->
                    AudioPreferences.setSystemEffectsSession((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    AudioPreferences.isSystemEffectsSessionEnabled()
                }
        )

        val dolbyDecoders = SystemAudioEffectsManager.findDolbyDecoders()
        val dolbyDecodersInfo = Preference(
                title = R.string.dolby_decoders,
                summary = if (dolbyDecoders.isNotEmpty()) {
                    getString(R.string.dolby_decoders_found, dolbyDecoders.joinToString { it.format })
                } else {
                    getString(R.string.dolby_decoders_none)
                },
                icon = R.drawable.ic_info,
                type = PreferenceType.INFO
        )

        val playbackHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.playback)

        val stereoDownmixing = Preference(
                title = R.string.force_stereo_downmixing,
                summary = R.string.force_stereo_downmixing_summary,
                icon = R.drawable.ic_headset,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, callback ->
                    AudioPreferences.setIsStereoDownmixForced((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    AudioPreferences.isStereoDownmixForced()
                }
        )

        val gaplessToggle = Preference(
                title = R.string.gapless_playback,
                summary = R.string.gapless_playback_summary,
                icon = R.drawable.ic_join,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, callback ->
                    AudioPreferences.setGaplessPlayback((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    AudioPreferences.isGaplessPlaybackEnabled()
                }
        )

        val skipSilenceToggle = Preference(
                title = R.string.skip_silence,
                summary = R.string.skip_silence_summary,
                icon = R.drawable.ic_skip,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, callback ->
                    AudioPreferences.setSkipSilence((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    AudioPreferences.isSkipSilenceEnabled()
                }
        )

        // ---- Audio focus: what happens when a call, a notification or another app needs sound -- //

        val audioFocusHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.audio_focus)

        val pauseOnDuckToggle = Preference(
                title = R.string.audio_focus_pause_on_duck,
                summary = R.string.audio_focus_pause_on_duck_summary,
                icon = R.drawable.ic_pause,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, _ ->
                    PlaybackPreferences.setPauseOnDuck((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    PlaybackPreferences.isPauseOnDuckEnabled()
                }
        )

        val duckLevelKnob = knobRow(
                title = R.string.audio_focus_duck_level,
                summary = R.string.audio_focus_duck_level_summary,
                icon = R.drawable.ic_volume
        ) {
            KnobState(
                    value = PlaybackPreferences.getDuckLevel().toFloat(),
                    min = PlaybackPreferences.MIN_DUCK_LEVEL.toFloat(),
                    max = PlaybackPreferences.MAX_DUCK_LEVEL.toFloat(),
                    default = PlaybackPreferences.MIN_DUCK_LEVEL.toFloat(),
                    step = 1f,
                    startLabel = "${PlaybackPreferences.MIN_DUCK_LEVEL}%",
                    endLabel = "${PlaybackPreferences.MAX_DUCK_LEVEL}%",
                    label = { "${it.roundToInt()}%" },
                    onChange = { PlaybackPreferences.setDuckLevel(it.roundToInt()) }
            )
        }

        val resumeAfterCallToggle = Preference(
                title = R.string.audio_focus_resume_after_call,
                summary = R.string.audio_focus_resume_after_call_summary,
                icon = -1,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, _ ->
                    PlaybackPreferences.setResumeAfterCall((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    PlaybackPreferences.isResumeAfterCallEnabled()
                }
        )

        val resumeAfterInterruptionToggle = Preference(
                title = R.string.audio_focus_resume_after_interruption,
                summary = R.string.audio_focus_resume_after_interruption_summary,
                icon = -1,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, _ ->
                    PlaybackPreferences.setResumeAfterTransientLoss((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    PlaybackPreferences.isResumeAfterTransientLossEnabled()
                }
        )

        val ignoreAudioFocusToggle = Preference(
                title = R.string.audio_focus_ignore,
                summary = R.string.audio_focus_ignore_summary,
                icon = -1,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, _ ->
                    PlaybackPreferences.setIgnoreAudioFocus((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    PlaybackPreferences.isIgnoreAudioFocusEnabled()
                }
        )

        val replayGainHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.replay_gain)

        /**
         * Master switch for tag-based ReplayGain. When turned on, the player reads the
         * REPLAYGAIN_TRACK_GAIN or REPLAYGAIN_ALBUM_GAIN tag from each file and applies
         * the encoded gain automatically every time a new track starts. The manual preamp
         * knob on the equalizer screen still works on top of this.
         */
        val autoReplayGainToggle = Preference(
                title = R.string.auto_replay_gain,
                summary = R.string.auto_replay_gain_summary,
                icon = R.drawable.ic_volume_up,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, _ ->
                    EqualizerPreferences.setAutoReplayGainEnabled((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    EqualizerPreferences.isAutoReplayGainEnabled()
                }
        )

        /**
         * Selects which embedded tag to read when auto ReplayGain is active.
         * Track mode is the safer default for shuffle playlists because each
         * song was analyzed independently. Album mode keeps the loudness relationship
         * between tracks intact when you listen to a full album in order.
         */
        val replayGainMode = Preference(
                title = R.string.replay_gain_mode,
                summary = R.string.replay_gain_mode_summary,
                icon = -1,
                type = PreferenceType.POPUP,
                valueProvider = {
                    when (EqualizerPreferences.getReplayGainMode()) {
                        EqualizerPreferences.REPLAY_GAIN_MODE_ALBUM -> getString(R.string.replay_gain_album)
                        else -> getString(R.string.replay_gain_track)
                    }
                },
                onPreferenceAction = { view, _ ->
                    SharedScrollViewPopup(
                            container = requireContainerView(),
                            anchorView = view,
                            menuItems = listOf(
                                    PopupMenuItem(title = R.string.replay_gain_track, summary = getString(R.string.replay_gain_track_summary)),
                                    PopupMenuItem(title = R.string.replay_gain_album, summary = getString(R.string.replay_gain_album_summary))
                            ),
                            onMenuItemClick = {
                                when (it) {
                                    R.string.replay_gain_track -> {
                                        EqualizerPreferences.setReplayGainMode(EqualizerPreferences.REPLAY_GAIN_MODE_TRACK)
                                        (view as TextView).text = getString(R.string.replay_gain_track)
                                    }
                                    R.string.replay_gain_album -> {
                                        EqualizerPreferences.setReplayGainMode(EqualizerPreferences.REPLAY_GAIN_MODE_ALBUM)
                                        (view as TextView).text = getString(R.string.replay_gain_album)
                                    }
                                }
                            },
                            onDismiss = {}
                    ).show()
                }
        )

        preferences.add(decoderHeader)
        preferences.add(currentDecoder)
        preferences.add(fallbackToSWToggle)
        preferences.add(outputHeader)
        preferences.add(sinkPopup)
        preferences.add(usbDacControl)
        preferences.add(hiresToggle)
        preferences.add(outputSampleRatePopup)
        preferences.add(volumeHeader)
        preferences.add(dvcToggle)
        preferences.add(dvcBluetoothToggle)
        preferences.add(dolbyHeader)
        preferences.add(dolbyAtmos)
        preferences.add(spatialAudioToggle)
        preferences.add(systemEffectsSessionToggle)
        preferences.add(dolbyDecodersInfo)
        preferences.add(audioQualityHeader)
        preferences.add(resamplerQualityPopup)
        preferences.add(resamplerCutoffPopup)
        preferences.add(ditherToggle)
        preferences.add(limiterToggle)
        preferences.add(crossfeedToggle)
        preferences.add(monoToggle)
        preferences.add(perOutputProfilesToggle)
        preferences.add(toneHeader)
        preferences.add(bassFrequencyPopup)
        preferences.add(trebleFrequencyPopup)
        preferences.add(crossfadeHeader)
        preferences.add(crossfadeToggle)
        preferences.add(crossfadeDurationSlider)
        preferences.add(crossfadeModePopup)
        preferences.add(crossfadeManualSkipToggle)
        preferences.add(visualizerHeader)
        preferences.add(fftResolutionPopup)
        preferences.add(playbackHeader)
        preferences.add(stereoDownmixing)
        preferences.add(gaplessToggle)
        preferences.add(skipSilenceToggle)
        preferences.add(audioFocusHeader)
        preferences.add(pauseOnDuckToggle)
        preferences.add(duckLevelKnob)
        preferences.add(resumeAfterCallToggle)
        preferences.add(resumeAfterInterruptionToggle)
        preferences.add(ignoreAudioFocusToggle)
        preferences.add(replayGainHeader)
        preferences.add(autoReplayGainToggle)
        preferences.add(replayGainMode)
        preferences.add(replayGainPreampPopup)
        preferences.add(replayGainUntaggedPopup)
        preferences.add(replayGainClippingToggle)

        return preferences
    }

    protected fun createLibraryPanel(): List<Preference> {
        val preferences = mutableListOf<Preference>()

        val folders = Preference(
                title = R.string.manage_music_folders,
                summary = R.string.manage_music_folders_desc,
                icon = R.drawable.ic_folder_open_outline,
                type = PreferenceType.PANEL,
                onPreferenceAction = { view, callback ->
                    openFragment(MusicFolders.newInstance(), MusicFolders.TAG)
                }
        )

        val scanLibrary = Preference(
                title = R.string.scan_library,
                summary = R.string.scan_library_summary,
                icon = R.drawable.ic_search,
                type = PreferenceType.NORMAL,
                onPreferenceAction = { view, callback ->
                    withSureDialog {
                        if (it) {
                            AudioDatabaseService.refreshScan(requireContext())
                        }
                    }
                }
        )

        val refreshLibrary = Preference(
                title = R.string.refresh_library,
                summary = R.string.refresh_library_summary,
                icon = R.drawable.ic_refresh,
                type = PreferenceType.NORMAL,
                onPreferenceAction = { view, callback ->
                    withSureDialog {
                        if (it) {
                            AudioDatabaseService.wipeScan(requireContext())
                        }
                    }
                }
        )

        val scannerOnResumeToggle = Preference(
                title = R.string.scan_on_resume,
                summary = R.string.scan_on_resume_summary,
                icon = -1,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, callback ->
                    LibraryPreferences.setScannerOnResumeEnabled((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    LibraryPreferences.isScannerOnResumeEnabled()
                }
        )

        val activityHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.activity)

        val pauseActivityToggle = Preference(
                title = R.string.pause_activity,
                summary = R.string.pause_activity_summary,
                icon = R.drawable.ic_pause,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, callback ->
                    LibraryPreferences.setActivityPaused((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    LibraryPreferences.isActivityPaused()
                }
        )

        val clearPlaybackStats = Preference(
                title = R.string.clear_playback_stats,
                summary = R.string.clear_playback_stats_summary,
                icon = -1,
                type = PreferenceType.NORMAL,
                onPreferenceAction = { view, callback ->
                    withSureDialog {
                        if (it) {
                            viewLifecycleOwner.lifecycleScope.launch(Dispatchers.Default) {
                                SongStatRepository(requireContext()).wipeStats()

                                withContext(Dispatchers.Main) {
                                    showWarning(R.string.done)
                                }
                            }
                        }
                    }
                }
        )

        val queueManagementHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.queue_management)

        val confirmQueueReplacementToggle = Preference(
                title = R.string.confirm_queue_replacement,
                summary = R.string.confirm_queue_replacement_summary,
                icon = R.drawable.ic_queue,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, callback ->
                    LibraryPreferences.setConfirmQueueReplacementEnabled((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    LibraryPreferences.isConfirmQueueReplacementEnabled()
                }
        )

        val metadataHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.metadata)

        val albumArtistsInsteadOfArtists = Preference(
                title = R.string.show_album_artists,
                summary = R.string.show_album_artists_summary,
                icon = R.drawable.ic_artist,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, callback ->
                    LibraryPreferences.setAlbumArtistOverArtist((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    LibraryPreferences.isAlbumArtistOverArtist()
                }
        )

        val artistWhitelist = Preference(
                title = R.string.artist_whitelist,
                summary = R.string.artist_whitelist_desc,
                icon = R.drawable.ic_artist,
                type = PreferenceType.PANEL,
                onPreferenceAction = { view, callback ->
                    openFragment(ArtistWhitelist.newInstance(), ArtistWhitelist.TAG)
                }
        )

        val musicBrainz = Preference(
                title = R.string.musicbrainz_enabled,
                summary = R.string.musicbrainz_enabled_summary,
                icon = R.drawable.ic_file_info,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, callback ->
                    LibraryPreferences.setMusicBrainzEnabled((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    LibraryPreferences.isMusicBrainzEnabled()
                }
        )

        val albumArtHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.album_art)

        val mediaStoreArt = Preference(
                title = R.string.prefer_media_store_art,
                summary = R.string.prefer_media_store_art_summary,
                icon = R.drawable.ic_image,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, callback ->
                    LibraryPreferences.setUseMediaStoreArtwork((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    LibraryPreferences.isUseMediaStoreArtwork()
                }
        )

        val scannerHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.scanner)

        val minimumAudioLength = Preference(
                title = R.string.minimum_audio_length,
                summary = R.string.minimum_audio_length_summary,
                icon = R.drawable.ic_hourglass,
                type = PreferenceType.SLIDER,
                onPreferenceAction = { view, callback ->
                    LibraryPreferences.setMinimumAudioLength((view as FelicitySeekbar).getProgress().toInt())
                },
                valueProvider = Supplier {
                    SeekbarState(
                            position = LibraryPreferences.getMinimumAudioLength().toFloat(),
                            max = 600F, // 10 minutes max
                            min = 0F,
                            default = 0F,
                            leftLabel = false,
                            rightLabel = true,
                            rightLabelProvider = { progress, _, _ ->
                                DateUtils.formatElapsedTime(progress.toLong())
                            },
                    )
                }
        )

        val minimumAudioSize = Preference(
                title = R.string.minimum_audio_size,
                summary = R.string.minimum_audio_size_summary,
                icon = R.drawable.ic_filter,
                type = PreferenceType.SLIDER,
                onPreferenceAction = { view, callback ->
                    LibraryPreferences.setMinimumAudioSize((view as FelicitySeekbar).getProgress().toInt())
                },
                valueProvider = Supplier {
                    SeekbarState(
                            position = LibraryPreferences.getMinimumAudioSize().toFloat(),
                            max = 1024 * 20F, // 20 MB max
                            min = 0F,
                            default = 0F,
                            leftLabel = false,
                            rightLabel = true,
                            rightLabelProvider = { progress, _, _ ->
                                String.format(Locale.getDefault(), "%d MB", (progress / 1024).toInt())
                            },
                    )
                }
        )

        val filtersHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.filters)

        val skipHiddenFilesToggle = Preference(
                title = R.string.skip_hidden_files,
                summary = R.string.skip_hidden_files_summary,
                icon = R.drawable.ic_dot_16dp,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, callback ->
                    LibraryPreferences.setSkipHiddenFiles((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    LibraryPreferences.isSkipHiddenFiles()
                }
        )

        val skipHiddenFoldersToggle = Preference(
                title = R.string.skip_hidden_folders,
                summary = R.string.skip_hidden_folders_summary,
                icon = R.drawable.ic_folder,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, callback ->
                    LibraryPreferences.setSkipHiddenFolders((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    LibraryPreferences.isSkipHiddenFolders()
                }
        )

        val cacheHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.cache)

        val clearImageCache = Preference(
                title = R.string.clear_image_cache,
                summary = R.string.clear_image_cache_summary,
                icon = R.drawable.ic_image,
                type = PreferenceType.NORMAL,
                onPreferenceAction = { view, callback ->
                    withSureDialog {
                        if (it) {
                            viewLifecycleOwner.lifecycleScope.launch(Dispatchers.Default) {
                                Glide.get(requireContext()).clearDiskCache() // Requires bg thread

                                withContext(Dispatchers.Main) {
                                    Glide.get(requireContext()).clearMemory() // Requires main thread
                                    showWarning(R.string.done) // Obviously main thread as well
                                }
                            }
                        }
                    }
                }
        )

        preferences.add(folders)
        preferences.add(scanLibrary)
        preferences.add(refreshLibrary)
        preferences.add(scannerOnResumeToggle)
        preferences.add(activityHeader)
        preferences.add(pauseActivityToggle)
        preferences.add(clearPlaybackStats)
        preferences.add(queueManagementHeader)
        preferences.add(confirmQueueReplacementToggle)
        preferences.add(metadataHeader)
        preferences.add(albumArtistsInsteadOfArtists)
        preferences.add(artistWhitelist)
        preferences.add(musicBrainz)
        preferences.add(albumArtHeader)
        preferences.add(mediaStoreArt)
        preferences.add(scannerHeader)
        preferences.add(minimumAudioLength)
        preferences.add(minimumAudioSize)
        preferences.add(filtersHeader)
        preferences.add(skipHiddenFilesToggle)
        preferences.add(skipHiddenFoldersToggle)
        preferences.add(cacheHeader)
        preferences.add(clearImageCache)

        return preferences
    }

    protected fun createAccessibilityPanel(): List<Preference> {
        val preferences = mutableListOf<Preference>()

        val userInterfaceHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.user_interface)

        val divider = Preference(
                title = R.string.dividers,
                summary = R.string.dividers_summary,
                icon = R.drawable.ic_divider,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, callback ->
                    AccessibilityPreferences.setDivider((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    AccessibilityPreferences.isDividerEnabled()
                }
        )

        val highlightClickedElement = Preference(
                title = R.string.highlight_clicked_element,
                summary = R.string.highlight_clicked_element_summary,
                icon = R.drawable.ic_highlight,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, callback ->
                    AccessibilityPreferences.setHighlightMode((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    AccessibilityPreferences.isHighlightMode()
                }
        )

        val outlineClickableElements = Preference(
                title = R.string.outline_clickable_elements,
                summary = R.string.outline_clickable_elements_summary,
                icon = R.drawable.ic_border_outer,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, callback ->
                    AccessibilityPreferences.setHighlightStroke((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    AccessibilityPreferences.isHighlightStroke()
                }
        )

        val miniPlayerHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.miniplayer)

        val strokeAroundMiniplayer = Preference(
                title = R.string.stroke_around_miniplayer,
                summary = R.string.stroke_around_miniplayer_summary,
                icon = R.drawable.ic_border_outer,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, callback ->
                    AccessibilityPreferences.setStrokeAroundMiniplayer((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    AccessibilityPreferences.isStrokeAroundMiniplayerOn()
                }
        )

        val darkerMiniplayerShadow = Preference(
                title = R.string.darker_miniplayer_shadow,
                summary = R.string.darker_miniplayer_shadow_summary,
                icon = R.drawable.ic_opacity,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, _ ->
                    AccessibilityPreferences.setDarkerMiniplayerShadow((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    AccessibilityPreferences.isDarkerMiniplayerShadow()
                }
        )

        val animationsHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.animations)

        val reduceAnimations = Preference(
                title = R.string.reduce_animations,
                summary = R.string.reduce_animations_summary,
                icon = R.drawable.ic_animation,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, callback ->
                    AccessibilityPreferences.setReduceAnimations((view as FelicitySwitch).isChecked)
                },
                valueProvider = Supplier {
                    AccessibilityPreferences.isAnimationReduced()
                }
        )

        preferences.add(userInterfaceHeader)
        preferences.add(divider)
        preferences.add(highlightClickedElement)
        preferences.add(outlineClickableElements)
        preferences.add(miniPlayerHeader)
        preferences.add(strokeAroundMiniplayer)
        preferences.add(darkerMiniplayerShadow)
        preferences.add(animationsHeader)
        preferences.add(reduceAnimations)

        return preferences
    }

    protected fun createAboutPanel(): List<Preference> {
        val preferences = mutableListOf<Preference>()

        val appHeader = Preference(
                title = R.string.application,
                type = PreferenceType.SUB_HEADER
        )

        val appVersion = Preference(
                title = R.string.version,
                summary = BuildConfig.VERSION_NAME,
                icon = -1,
                type = PreferenceType.INFO
        )

        val socials = Preference(
                title = R.string.socials,
                type = PreferenceType.SUB_HEADER
        )

        val telegram = Preference(
                title = R.string.telegram_channel,
                summary = R.string.telegram_channel_summary,
                icon = R.drawable.ic_telegram,
                type = PreferenceType.LINK,
                onPreferenceAction = { view, callback ->
                    val intent = Intent(Intent.ACTION_VIEW, "https://t.me/felicity_music_player".toUri())
                    startActivity(intent)
                }
        )

        preferences.add(appHeader)
        preferences.add(appVersion)
        preferences.add(socials)
        preferences.add(telegram)

        return preferences
    }

    companion object {
        private const val TAG = "BasePreferenceFragment"
    }
}
