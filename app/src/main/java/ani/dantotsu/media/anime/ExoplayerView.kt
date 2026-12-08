package ani.dantotsu.media.anime

import android.animation.ObjectAnimator
import ani.dantotsu.media.history.WatchHistory
import android.annotation.SuppressLint
import android.app.Dialog
import android.app.PictureInPictureParams
import android.app.PictureInPictureUiState
import android.app.PendingIntent
import android.app.RemoteAction
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.BroadcastReceiver
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Icon
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.drawable.Animatable
import android.hardware.SensorManager
import android.media.AudioManager.STREAM_MUSIC
import android.os.Build
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.provider.Settings.System
import android.util.AttributeSet
import android.util.Rational
import android.util.TypedValue
import android.view.GestureDetector
import android.view.KeyEvent
import android.view.KeyEvent.ACTION_UP
import android.view.KeyEvent.KEYCODE_B
import android.view.KeyEvent.KEYCODE_DPAD_LEFT
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import android.view.KeyEvent.KEYCODE_N
import android.view.KeyEvent.KEYCODE_SPACE
import android.view.MotionEvent
import android.view.OrientationEventListener
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.widget.AdapterView
import android.widget.ImageButton
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.addCallback
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.math.MathUtils.clamp
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.lifecycleScope
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.SessionAvailabilityListener
import androidx.media3.common.C
import androidx.media3.common.C.AUDIO_CONTENT_TYPE_MOVIE
import androidx.media3.common.C.TRACK_TYPE_AUDIO
import androidx.media3.common.C.TRACK_TYPE_TEXT
import androidx.media3.common.C.TRACK_TYPE_VIDEO
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.cache.CacheDataSink
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.util.EventLogger
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_DEPRESSED
import androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW
import androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_NONE
import androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_OUTLINE
import androidx.media3.ui.DefaultTimeBar
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import androidx.mediarouter.app.MediaRouteButton
import ani.dantotsu.GesturesListener
import ani.dantotsu.NoPaddingArrayAdapter
import ani.dantotsu.R
import ani.dantotsu.addons.download.DownloadAddonManager
import ani.dantotsu.connections.handoff.HandoffBottomSheet
import ani.dantotsu.connections.handoff.HandoffManager
import ani.dantotsu.connections.handoff.HandoffPayload
import ani.dantotsu.media.screenshot.ClipDialogFragment
import ani.dantotsu.media.screenshot.ClipOutput
import ani.dantotsu.media.screenshot.ClipSubtitleOverlay
import ani.dantotsu.media.screenshot.ScreenshotDialogFragment
import ani.dantotsu.media.screenshot.ScreenshotUtil
import ani.dantotsu.media.screenshot.SubtitleCueBuffer
import ani.dantotsu.brightnessConverter
import ani.dantotsu.circularReveal
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.crashlytics.CrashlyticsInterface
import ani.dantotsu.connections.discord.Discord
import ani.dantotsu.connections.discord.PresenceSources
import ani.dantotsu.connections.discord.RPCManager
import ani.dantotsu.connections.discord.RPC
import ani.dantotsu.connections.updateProgress
import ani.dantotsu.databinding.ActivityExoplayerBinding
import ani.dantotsu.defaultHeaders
import ani.dantotsu.download.DownloadsManager.Companion.getSubDirectory
import ani.dantotsu.download.video.Helper
import ani.dantotsu.dp
import ani.dantotsu.getCurrentBrightnessValue
import ani.dantotsu.getLanguageCode
import ani.dantotsu.hideSystemBars
import ani.dantotsu.hideSystemBarsExtendView
import ani.dantotsu.isOnline
import ani.dantotsu.logError
import ani.dantotsu.media.Media
import ani.dantotsu.media.comments.UnitComments
import ani.dantotsu.media.comments.UnitCommentsSheet
import ani.dantotsu.media.MediaDetailsViewModel
import ani.dantotsu.media.MediaNameAdapter
import ani.dantotsu.media.MediaType
import ani.dantotsu.media.SubtitleDownloader
import ani.dantotsu.okHttpClient
import ani.dantotsu.others.AniSkip
import ani.dantotsu.others.AniSkip.getType
import ani.dantotsu.others.LanguageMapper
import ani.dantotsu.others.Xubtitle
import ani.dantotsu.others.getSerialized
import ani.dantotsu.parsers.AnimeSources
import ani.dantotsu.parsers.HAnimeSources
import ani.dantotsu.parsers.Subtitle
import ani.dantotsu.parsers.SubtitleType
import ani.dantotsu.parsers.Video
import ani.dantotsu.parsers.VideoExtractor
import ani.dantotsu.parsers.VideoType
import ani.dantotsu.settings.PlayerSettingsActivity
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.startMainActivity
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.toPx
import ani.dantotsu.px
import ani.dantotsu.toast
import ani.dantotsu.tryWithSuspend
import ani.dantotsu.util.LeakDetection
import ani.dantotsu.util.Logger
import ani.dantotsu.util.customAlertDialog
import com.anggrayudi.storage.file.extension
import com.bumptech.glide.Glide
import com.google.android.gms.cast.framework.CastButtonFactory
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.material.color.MaterialColors
import com.google.android.material.slider.Slider
import com.lagradost.nicehttp.ignoreAllSSLErrors
import io.github.peerless2012.ass.media.AssHandler
import io.github.peerless2012.ass.media.AssHandlerConfig
import io.github.peerless2012.ass.media.kt.withAssMkvSupport
import io.github.peerless2012.ass.media.kt.withAssSupport
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.NextRenderersFactory
import io.github.peerless2012.ass.media.parser.AssSubtitleParserFactory
import io.github.peerless2012.ass.media.type.AssRenderType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import android.graphics.Bitmap
import android.os.SystemClock
import okhttp3.Dns
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.net.InetAddress
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import androidx.core.net.toUri

@UnstableApi
@SuppressLint("ClickableViewAccessibility")
class ExoplayerView :
    AppCompatActivity(),
    Player.Listener {
    private val resumeWindow = "resumeWindow"
    private val resumePosition = "resumePosition"
    private val playerFullscreen = "playerFullscreen"
    private val playerOnPlay = "playerOnPlay"

    private lateinit var exoPlayer: ExoPlayer
    private lateinit var trackSelector: DefaultTrackSelector
    private lateinit var cacheFactory: CacheDataSource.Factory
    private lateinit var playbackParameters: PlaybackParameters
    private lateinit var mediaItem: MediaItem
    private lateinit var mediaSource: MergingMediaSource
    private var mediaSession: MediaSession? = null

    private lateinit var binding: ActivityExoplayerBinding
    private lateinit var playerView: PlayerView
    private lateinit var exoPlay: ImageButton
    private lateinit var exoSource: ImageButton
    private lateinit var exoSettings: ImageButton
    private lateinit var exoSubtitle: ImageButton
    private lateinit var exoSubtitleView: SubtitleView
    private lateinit var exoAudioTrack: ImageButton
    private lateinit var exoRotate: ImageButton
    private lateinit var exoSpeed: ImageButton
    private lateinit var exoScreen: ImageButton
    private lateinit var exoNext: ImageButton
    private lateinit var exoPrev: ImageButton
    private lateinit var exoPip: ImageButton
    private lateinit var exoBrightness: Slider
    private lateinit var exoVolume: Slider
    private lateinit var exoBrightnessCont: View
    private lateinit var exoVolumeCont: View
    private lateinit var animeTitle: TextView
    private lateinit var videoInfo: TextView
    private lateinit var episodeTitle: Spinner
    private lateinit var customSubtitleView: Xubtitle
    private var assHandler: AssHandler? = null
    private var assSubtitleView: io.github.peerless2012.ass.media.widget.AssSubtitleView? = null
    private lateinit var assMediaSourceFactory: DefaultMediaSourceFactory

    /**
     * Text subtitles seen recently, so a clip taken after the fact can still burn them in. libass
     * tracks don't need this — they can be re-rendered at any timestamp. See [SubtitleCueBuffer].
     */
    private val subtitleCues = SubtitleCueBuffer(CLIP_CUE_WINDOW_MS)

    private var orientationListener: OrientationEventListener? = null

    private var hasExtSubtitles = false

    // region Portrait layout and fullscreen

    private lateinit var portraitPanel: PlayerPortraitPanel

    /** Plays the episode at an index the way the episode dropdown does; set in onCreate. */
    private var changeEpisode: ((Int) -> Unit)? = null

    /** Upright, the video in its band at the top and [PlayerPortraitPanel] below it. */
    private var portraitLayout = false

    /** The video alone while upright: fullscreen where the window can't be turned (a tablet). */
    private var videoOnly = false

    /** Landscape came from the fullscreen button, so back returns to the upright layout. */
    private var enteredFullscreen = false

    /** Hands rotation back to the phone once it is held the way the button turned the picture. */
    private var fullscreenReleaser: OrientationEventListener? = null

    /** When one of the panel's sheets last closed; see [panelSheetOwnsFocus]. */
    private var panelSheetClosedAt = 0L

    /** For a download started from the panel, when the downloads folder needs picking first. */
    private val downloadLauncher by lazy {
        ani.dantotsu.util.LauncherWrapper(this, ActivityResultContracts.OpenDocumentTree())
    }

    /** A phone, which turns between portrait and landscape; a larger screen may refuse to. */
    private val canTurn get() = resources.configuration.smallestScreenWidthDp < 600

    private fun setUpPortraitPanel() {
        // Registered now, before the activity starts, as an activity result launcher must be.
        downloadLauncher
        val host = object : PlayerPortraitPanel.Host {
            override val media: Media get() = ExoplayerView.media
            override val episodeNumbers: List<String> get() = episodeArr
            override val currentIndex: Int get() = currentEpisodeIndex
            override val playingDownload: Boolean get() = extractor?.server?.offline == true
            override val sourceName: String?
                get() = model.watchSources?.names?.getOrNull(ExoplayerView.media.selected?.sourceIndex ?: 0)

            override fun playEpisode(index: Int) {
                if (isInitialized) changeEpisode?.invoke(index)
            }

            override fun download() = downloadCurrentEpisode()
            override fun clip() { playerView.findViewById<View>(R.id.exo_clip).performClick() }
            override fun screenshot() { playerView.findViewById<View>(R.id.exo_screenshot).performClick() }
            override fun handoff() { playerView.findViewById<View>(R.id.exo_handoff).performClick() }
            override fun sheetHeight(): Int = binding.playerPortraitList.height
        }
        episodeListHost = host
        portraitPanel = PlayerPortraitPanel(this, binding.playerPortraitList, host)

        // The episode title over the video opens the episodes as a sheet, the panel's list, rather
        // than a plain dropdown of names. The dropdown stays for keys and the TV's own menu.
        episodeTitle.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_UP) openEpisodesSheet()
            true
        }

        // The list editor and the comments sheet: the panel's status chip again once the editor
        // closes, and either one closing is the player's own focus change (see panelSheetOwnsFocus).
        supportFragmentManager.registerFragmentLifecycleCallbacks(
            object : androidx.fragment.app.FragmentManager.FragmentLifecycleCallbacks() {
                override fun onFragmentDestroyed(fm: androidx.fragment.app.FragmentManager, f: androidx.fragment.app.Fragment) {
                    if (f.tag == PlayerPortraitPanel.TAG_LIST || f.tag == UnitCommentsSheet.TAG) {
                        panelSheetClosedAt = SystemClock.elapsedRealtime()
                        if (f.tag == PlayerPortraitPanel.TAG_LIST) portraitPanel.refreshListStatus()
                    }
                }
            },
            false,
        )

        playerView.findViewById<ImageButton>(R.id.exo_fullscreen).setOnClickListener {
            if (portraitLayout) enterFullscreen() else exitFullscreen()
        }
        applyPlayerLayout()
    }

    /** What the panel and the episode sheet list; set once the panel is. */
    var episodeListHost: PlayerPortraitPanel.Host? = null
        private set

    private fun openEpisodesSheet() {
        if (supportFragmentManager.findFragmentByTag(PlayerEpisodesSheet.TAG) != null) return
        // The player's own, like the settings sheet: focus going to it isn't the user leaving.
        settingsSheetOpen = true
        PlayerEpisodesSheet().show(supportFragmentManager, PlayerEpisodesSheet.TAG)
    }

    /** Whether focus going or coming back is one of the panel's sheets, not the user leaving. */
    private fun panelSheetOwnsFocus(): Boolean =
        supportFragmentManager.findFragmentByTag(PlayerPortraitPanel.TAG_LIST) != null ||
            supportFragmentManager.findFragmentByTag(UnitCommentsSheet.TAG) != null ||
            SystemClock.elapsedRealtime() - panelSheetClosedAt < 500

    /**
     * Lays the screen out for how it is held: upright on anything but a TV or a PiP window, the
     * video is the 16:9 band at the top and the panel has the rest; on a tablet held sideways, the
     * panel is a column beside the video. Where the panel shows, the actions it offers leave the
     * video's controls. Otherwise the video has the whole screen.
     */
    private fun applyPlayerLayout() {
        if (!::portraitPanel.isInitialized) return
        val pip = isInPictureInPictureMode
        val tv = ani.dantotsu.tv.TvMode.isOn(this)
        val upright = resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
        // A tablet held sideways has room for both: the video, and the panel as a column beside it.
        val beside = !upright && !canTurn && !videoOnly && !pip && !tv
        val panel = (upright && !videoOnly && !pip && !tv) || beside
        val wasShowing = binding.playerPortraitList.isVisible
        portraitLayout = panel

        val frame = binding.playerVideoFrame
        val list = binding.playerPortraitList
        val density = resources.displayMetrics.density
        val screenWidth = (resources.configuration.screenWidthDp * density).roundToInt()
        when {
            beside -> {
                val panelWidth = minOf((SIDE_PANEL_WIDTH_DP * density).roundToInt(), (screenWidth * 0.4f).roundToInt())
                frame.updateLayoutParams<android.widget.FrameLayout.LayoutParams> {
                    width = screenWidth - panelWidth
                    height = ViewGroup.LayoutParams.MATCH_PARENT
                    topMargin = 0
                }
                list.updateLayoutParams<android.widget.FrameLayout.LayoutParams> {
                    width = panelWidth
                    topMargin = 0
                    marginStart = screenWidth - panelWidth
                }
            }
            panel -> {
                val top = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    window.decorView.rootWindowInsets?.displayCutout?.safeInsetTop ?: 0
                } else 0
                val videoHeight = screenWidth * 9 / 16
                frame.updateLayoutParams<android.widget.FrameLayout.LayoutParams> {
                    width = ViewGroup.LayoutParams.MATCH_PARENT
                    height = videoHeight
                    topMargin = top
                }
                list.updateLayoutParams<android.widget.FrameLayout.LayoutParams> {
                    width = ViewGroup.LayoutParams.MATCH_PARENT
                    topMargin = top + videoHeight
                    marginStart = 0
                }
            }
            else -> frame.updateLayoutParams<android.widget.FrameLayout.LayoutParams> {
                width = ViewGroup.LayoutParams.MATCH_PARENT
                height = ViewGroup.LayoutParams.MATCH_PARENT
                topMargin = 0
            }
        }
        list.isVisible = panel
        // Coming into view, it shows the episode playing.
        if (panel) portraitPanel.refresh(reveal = !wasShowing)
        val portrait = panel

        // What the panel offers leaves the video's controls while it shows; the episode dropdown
        // and the title too, which the panel shows in full.
        playerView.findViewById<View>(R.id.exo_clip).isVisible = !portrait
        playerView.findViewById<View>(R.id.exo_screenshot).isVisible = !portrait
        playerView.findViewById<View>(R.id.exo_handoff).isVisible = !portrait && media.id >= 0
        episodeTitle.isVisible = !portrait
        animeTitle.isVisible = !portrait

        playerView.findViewById<ImageButton>(R.id.exo_fullscreen).apply {
            // Landscape on a large screen can't be turned back from here: no button there.
            isVisible = !tv && !pip && (portrait || videoOnly || canTurn)
            setImageResource(
                if (portrait) R.drawable.ic_round_fullscreen_24 else R.drawable.ic_round_fullscreen_exit_24
            )
            contentDescription = getString(
                if (portrait) R.string.player_fullscreen else R.string.player_exit_fullscreen
            )
        }
        checkNotch()
    }

    private fun enterFullscreen() {
        if (canTurn) {
            enteredFullscreen = true
            turnTo(landscape = true)
        } else {
            videoOnly = true
            applyPlayerLayout()
        }
    }

    private fun exitFullscreen() {
        if (videoOnly) {
            videoOnly = false
            applyPlayerLayout()
        } else if (canTurn) {
            enteredFullscreen = false
            turnTo(landscape = false)
        }
    }

    private fun exitFullscreenOnBack(): Boolean {
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        if (videoOnly || (enteredFullscreen && landscape && canTurn)) {
            exitFullscreen()
            return true
        }
        return false
    }

    /**
     * Turns the picture as the fullscreen button asks, whichever way the phone is held. With
     * auto-rotate on, rotation goes back to following the phone once it is held that way, so
     * turning it back afterwards turns the player back too, as on a video site.
     */
    private fun turnTo(landscape: Boolean) {
        requestedOrientation = if (landscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        fullscreenReleaser?.disable()
        fullscreenReleaser = null
        if (System.getInt(contentResolver, System.ACCELEROMETER_ROTATION, 0) != 1) return
        fullscreenReleaser = object : OrientationEventListener(this, SensorManager.SENSOR_DELAY_UI) {
            override fun onOrientationChanged(degrees: Int) {
                if (degrees == ORIENTATION_UNKNOWN) return
                val heldLandscape = degrees in 60..120 || degrees in 240..300
                val heldUpright = degrees <= 30 || degrees >= 330
                if (if (landscape) heldLandscape else heldUpright) {
                    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    disable()
                    fullscreenReleaser = null
                }
            }
        }.also { it.enable() }
    }

    /** The episode playing, downloaded through the server picker as the episode list does it. */
    private fun downloadCurrentEpisode() {
        val number = media.anime?.selectedEpisode ?: return
        with(ani.dantotsu.util.StoragePermissions) {
            accessAlertDialog(downloadLauncher) { granted ->
                if (granted) {
                    model.onEpisodeClick(
                        media = media,
                        manager = supportFragmentManager,
                        launch = false,
                        isDownload = true,
                        episodes = arrayListOf(number),
                    )
                } else {
                    snackString(getString(R.string.download_permission_required))
                }
            }
        }
    }

    // endregion

    /**
     * The play button's play/pause morph. Set straight on the button: it used to go through a
     * Glide request on every state change, a request queue and a cache for a local vector.
     */
    private fun showPlayPause(@androidx.annotation.DrawableRes animation: Int) {
        if (isDestroyed) return
        val drawable = androidx.vectordrawable.graphics.drawable.AnimatedVectorDrawableCompat
            .create(this, animation) ?: return
        exoPlay.setImageDrawable(drawable)
        drawable.start()
    }

    /**
     * Dragging the timeline shows the frames it passes, not just the time: the controller seeks
     * as the thumb moves, in ExoPlayer's scrubbing mode, which it switches on for the drag. Not while
     * casting, where every step of a drag would be a seek sent to the TV.
     */
    private fun updateTimeBarScrubbing() {
        if (!::playerView.isInitialized) return
        playerView.setTimeBarScrubbingEnabled(playerView.player == null || playerView.player is ExoPlayer)
    }

    /**
     * Starts the episode again after the app was killed in the background, from what
     * [onSaveInstanceState] kept: the player's own state (the episode list, the stream) went with
     * the process, so it can't simply carry on. The series is fetched again and its page opened
     * with the episode set to play, the way a hand-off from another device opens one; it resumes
     * where it was, the position having been saved as the player went. The main screen goes under
     * it, so back leads where it always did.
     *
     * False when there is nothing to reopen — extension-only media can't be fetched again — and
     * the caller goes to the main screen as before.
     */
    private fun reopenAfterRestore(state: Bundle?): Boolean {
        val id = state?.getInt(STATE_MEDIA_ID, -1)?.takeIf { it >= 0 } ?: return false
        val number = state.getString(STATE_EPISODE) ?: return false
        lifecycleScope.launch {
            val restored = withContext(Dispatchers.IO) {
                runCatching {
                    // A process brought back cold hasn't restored the session yet.
                    if (Anilist.token == null) Anilist.getSavedToken()
                    Anilist.query.getMedia(id, false, "ANIME")
                }.getOrNull()
            }
            if (restored == null || isFinishing) {
                if (!isFinishing) startMainActivity(this@ExoplayerView)
                return@launch
            }
            PrefManager.setCustomVal("${id}_current_ep", number)
            restored.cameFromContinue = true
            val page = if (ani.dantotsu.tv.TvMode.isOn(this@ExoplayerView))
                ani.dantotsu.tv.TvMediaActivity::class.java else ani.dantotsu.media.MediaDetailsActivity::class.java
            val handoff = ani.dantotsu.connections.handoff.HandoffNavigator
            val details = Intent(this@ExoplayerView, page)
                .putExtra("media", restored as java.io.Serializable)
                .putExtra(handoff.EXTRA_AUTO_START, true)
                .putExtra(handoff.EXTRA_IS_ANIME, true)
                .putExtra(handoff.EXTRA_NUMBER, number)
                .putExtra(handoff.EXTRA_TITLE, state.getString(STATE_TITLE))
                .putExtra(handoff.EXTRA_COVER, state.getString(STATE_COVER))
                .apply {
                    state.getString(STATE_SOURCE)?.let { putExtra(handoff.EXTRA_SOURCE, it) }
                    state.getString(STATE_SERVER)?.let { putExtra(handoff.EXTRA_SERVER, it) }
                }
            val main = Intent(this@ExoplayerView, ani.dantotsu.MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            finishAffinity()
            startActivities(arrayOf(main, details))
        }
        return true
    }

    // region Resume notice

    private val hideResumedLater = Runnable { hideResumed() }

    /** "Resumed from 12:34 · Start over", for [RESUME_NOTICE_MS]; see initPlayer. */
    private fun showResumed(positionMs: Long) {
        binding.resumeText.text = getString(R.string.player_resumed_from, formatClock(positionMs))
        binding.resumeStartOver.setOnClickListener {
            playbackPosition = 0L
            if (isInitialized) exoPlayer.seekTo(0)
            hideResumed()
        }
        binding.resumeCard.isVisible = true
        handler.removeCallbacks(hideResumedLater)
        handler.postDelayed(hideResumedLater, RESUME_NOTICE_MS)
    }

    private fun hideResumed() {
        handler.removeCallbacks(hideResumedLater)
        binding.resumeCard.isVisible = false
    }

    /** Raises the notice over the controls' bottom bar while it is up, as the up-next card is. */
    private fun liftResumeCard(controls: View?) {
        val card = binding.resumeCard
        if (!card.isVisible) return
        val parent = card.parent as? View ?: return
        val at = IntArray(2)
        parent.getLocationInWindow(at)
        val parentBottom = at[1] + parent.height
        val lift = if (controls != null && controls.isShown && controls.height > 0 && controls.alpha > 0f) {
            controls.getLocationInWindow(at)
            (parentBottom - at[1]).coerceAtLeast(0)
        } else 0
        val target = -lift.toFloat()
        if (card.translationY != target) card.animate().translationY(target).setDuration(200).start()
    }

    /** 12:34, or 1:02:03 past the hour. */
    private fun formatClock(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60)
        else "%d:%02d".format(s / 60, s % 60)
    }

    // endregion

    /** Where TV mode's skip prompt jumps to: the end of the segment playing, in seconds. */
    private var tvSkipTo: Double? = null

    private fun tvSkip() {
        tvSkipTo?.let { exoPlayer.seekTo((it * 1000).toLong()) }
    }

    /** The audio and embedded subtitle tracks as last reported, for TV mode's choice lists. */
    private var tvAudioTracks: List<Tracks.Group> = emptyList()
    private var tvSubTracks: List<Tracks.Group> = emptyList()

    /**
     * TV mode is dark, the player's sheets included: they followed the app's dark mode setting (the
     * phone's, under cloud sync), light on a dark screen. Set before AppCompat sets the screen up,
     * as TV mode's own screens do (see [ani.dantotsu.tv.TvMode.attach]).
     */
    override fun attachBaseContext(newBase: Context?) {
        if (newBase != null && ani.dantotsu.tv.TvMode.isOn(newBase)) {
            delegate.localNightMode = androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES
        }
        super.attachBaseContext(newBase)
    }
    private var audioLanguages = mutableListOf<Pair<String, String>>()

    companion object {
        /** How long before the end an episode with no ending marker brings up the next-episode card. */
        private const val LAST_SECONDS_MS = 10_000L
        var initialized = false
        lateinit var media: Media

        /** The next start resumes without asking; set by restartForSettings, which recreates. */
        private var resumeSilently = false

        private const val DEFAULT_MIN_BUFFER_MS = 900000
        private const val DEFAULT_MAX_BUFFER_MS = 900000

        /**
         * Memory the buffer may fill, which is what actually bounds it: ExoPlayer stops loading at
         * whichever of the duration and this comes first, and its own default (~138 MB, back
         * buffer included) is only about four minutes of a 1080p stream. Half the heap — buffered
         * media lives in the Java heap, and largeHeap makes that 512 MB on most devices — leaves
         * the rest of the app plenty, the pixels of cached images being native memory.
         */
        private val TARGET_BUFFER_BYTES: Int
            get() = (Runtime.getRuntime().maxMemory() / 2)
                .coerceIn(64L * 1024 * 1024, 384L * 1024 * 1024).toInt()
        private const val BACK_BUFFER_MS = 60_000
        private const val BUFFER_FOR_PLAYBACK_MS = 2500
        private const val BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS = 5000
        private const val PIP_SEEK_INCREMENT_MS = 10_000L

        /** The panel's width beside the video on a tablet held sideways, at most. */
        private const val SIDE_PANEL_WIDTH_DP = 380

        // What onSaveInstanceState keeps for reopenAfterRestore.
        private const val STATE_MEDIA_ID = "restoreMediaId"
        private const val STATE_EPISODE = "restoreEpisode"
        private const val STATE_TITLE = "restoreTitle"
        private const val STATE_COVER = "restoreCover"
        private const val STATE_SERVER = "restoreServer"
        private const val STATE_SOURCE = "restoreSource"

        /** How long the "Resumed from …" notice stays up. */
        private const val RESUME_NOTICE_MS = 8_000L

        /** Autoplay moves on only if the screen has been touched within this long. */
        private const val AUTOPLAY_IDLE_MS = 60 * 60 * 1000L

        /** How far back the subtitle cue buffer keeps history — the longest clip anyone can ask for. */
        private const val CLIP_CUE_WINDOW_MS = 5 * 60 * 1000L

        /** Width the clip sheet's end thumbnail is scaled down to before being handed over. */
        private const val CLIP_THUMBNAIL_WIDTH = 320

        /** Marks the background playback notification's intent; see onNewIntent. */
        private const val EXTRA_FROM_NOTIFICATION = "ani.dantotsu.player.FROM_NOTIFICATION"

        /** How long a chooser hand-off keeps picture-in-picture suppressed. */
        private const val PIP_SUPPRESS_MS = 2000L

    }

    private lateinit var episode: Episode
    private lateinit var episodes: MutableMap<String, Episode>
    private lateinit var episodeArr: List<String>
    private lateinit var episodeTitleArr: ArrayList<String>
    private var currentEpisodeIndex = 0
    private var epChanging = false

    private var extractor: VideoExtractor? = null
    private var video: Video? = null
    private var subtitle: Subtitle? = null

    private var currentWindow = 0
    private var playbackPosition: Long = 0
    private var episodeLength: Float = 0f

    /**
     * Whether the episode on screen has actually played, here or on a cast device. Progress is only
     * sent for one that has: a stream that never starts still reports a position — the saved one
     * it was asked to resume at — and the first episode counts as "started" on opening alone.
     */
    private var playedThisEpisode = false
    private var isFullscreen: Int = 0
    private var isInitialized = false
    private var isPlayerPlaying = true
    private var changingServer = false
    /** When the screen was last touched; autoplay stops after an hour without one. */
    private var lastTouchAt = -1L
    private val interacted: Boolean
        get() = lastTouchAt >= 0 && SystemClock.elapsedRealtime() - lastTouchAt < AUTOPLAY_IDLE_MS

    private var pipEnabled = false

    /** Deadline until which [onUserLeaveHint] won't start PiP; see [suppressPipForChooser]. */
    private var suppressPipUntil = 0L
    private var isEnteringPip = false
    private val pip = PlayerPip(this) { if (isInitialized) exoPlayer else null }
    private var pipExitTimestamp: Long = 0
    private var pendingPiPExit: Boolean = false

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var cast: PlayerCast
    private lateinit var bottomBar: PlayerBottomBar
    private lateinit var gestures: PlayerGestures
    val model: MediaDetailsViewModel by viewModels()

    private lateinit var skipStamps: PlayerSkipStamps
    private var seekPreview: PlayerSeekPreview? = null
    private lateinit var nextCountdown: PlayerNextCountdown
    private var locked = false

    var rotation = 0

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // The cutout is only known once attached; the video band sits below it.
        checkNotch()
        applyPlayerLayout()
    }

    /**
     * Keeps the controls clear of the camera cutout: from its safe insets, read afresh each time,
     * rather than the size of its bounding box measured once. In landscape both sides get the same
     * margin, so the controls stay centred whichever way round the phone is.
     */
    private fun checkNotch() {
        if (!::playerView.isInitialized) return
        val cutout = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.decorView.rootWindowInsets?.displayCutout
        } else null
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        // Upright with the panel, the video band already starts below the cutout (applyPlayerLayout).
        val top = if (landscape || portraitLayout) 0 else cutout?.safeInsetTop ?: 0
        val side = if (landscape) maxOf(cutout?.safeInsetLeft ?: 0, cutout?.safeInsetRight ?: 0) else 0
        playerView.findViewById<View>(R.id.exo_controller_margin)
            .updateLayoutParams<ViewGroup.MarginLayoutParams> {
                marginStart = side
                marginEnd = side
                topMargin = top
            }
        playerView.findViewById<View>(androidx.media3.ui.R.id.exo_buffering).translationY =
            if (top > 0) (top + 8f.px).toFloat() else 0f
        exoBrightnessCont.updateLayoutParams<ViewGroup.MarginLayoutParams> { marginEnd = side }
        exoVolumeCont.updateLayoutParams<ViewGroup.MarginLayoutParams> { marginStart = side }
    }

    /** Shrinks a captured frame to thumbnail size; a full 1080p bitmap is a lot to hand around. */
    private fun clipThumbnail(frame: Bitmap?): Bitmap? {
        if (frame == null || frame.width <= 0) return null
        if (frame.width <= CLIP_THUMBNAIL_WIDTH) return frame
        val height = (frame.height.toLong() * CLIP_THUMBNAIL_WIDTH / frame.width)
            .toInt().coerceAtLeast(1)
        return runCatching {
            Bitmap.createScaledBitmap(frame, CLIP_THUMBNAIL_WIDTH, height, true)
                .also { if (it !== frame) frame.recycle() }
        }.getOrDefault(frame)
    }

    /**
     * Bundles up what a clip export needs from the live player: the stream itself, the data source
     * that can re-read it (headers and warm cache included), and whichever subtitle track is on.
     */
    private fun buildClipPayload(endFrame: Bitmap?): ClipDialogFragment.Payload? {
        // Both are set up together with the player; if the episode hasn't loaded there is nothing
        // to re-cut, so the caller reports the failure rather than crashing on the lateinit.
        if (!::mediaItem.isInitialized || !::cacheFactory.isInitialized) return null
        val handler = assHandler
        val subtitles = when {
            handler?.hasTracks() == true && handler.track != null ->
                ClipDialogFragment.Subtitles.Ass {
                    // A renderer of its own: the player's is sized for the screen, and an export
                    // would have to fight it over the frame size for every frame.
                    runCatching {
                        handler.ass.createRender().apply {
                            setCacheLimit(2048, 256)
                            setTrack(handler.track)
                        }
                    }.getOrNull()
                }

            !subtitleCues.isEmpty() ->
                ClipDialogFragment.Subtitles.Text(subtitleCues, PlayerSubtitleStyle.forClip(this))

            else -> null
        }
        return ClipDialogFragment.Payload(
            mediaItem = mediaItem,
            dataSourceFactory = cacheFactory,
            subtitles = subtitles,
            endFrame = endFrame,
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        ThemeManager(this).applyTheme()
        binding = ActivityExoplayerBinding.inflate(layoutInflater)
        setContentView(binding.root)
        nextCountdown = PlayerNextCountdown(
            binding.nextCountdownCard,
            binding.nextCountdownContent,
            binding.nextCountdownText,
            binding.nextCountdownEpisode,
            binding.nextCountdownThumb,
            binding.nextCountdownScrim,
            binding.nextCountdownCancel,
            binding.nextCountdownPlay,
        )

        pip.register()

        // Renders from a previous session are done being shared by now; a new playback session is
        // the safe point to drop them, rather than on dismiss while a share may still be reading.
        ClipOutput.clearWorkDir(this)


        hideSystemBarsExtendView()

        onBackPressedDispatcher.addCallback(this) {
            // Made fullscreen with the button: back goes back to the upright layout first.
            if (exitFullscreenOnBack()) return@addCallback
            // On the TV, back first puts the controls away, as a remote's back does everywhere else.
            // (Back arrives here, not through dispatchKeyEvent: the app opts into predictive back.)
            if (ani.dantotsu.tv.TvMode.isOn(this@ExoplayerView) && controlsShown) {
                hideControls()
                return@addCallback
            }
            // TV mode's up-next card: back turns the offer down, as its hint says.
            if (tvOverlay?.upNext != null) {
                nextCountdown.cancelNow()
                return@addCallback
            }
            finishAndRemoveTask()
        }

        playerView = findViewById(R.id.player_view)
        bottomBar = PlayerBottomBar(playerView)
        // The episode playing's comments, Dantotsu's and Comick's in one sheet; always in "more".
        bottomBar.extras = {
            val current = runCatching { media }.getOrNull()
            if (current == null || !UnitComments.available(current)) emptyList() else listOf(
                PlayerBottomBar.Extra(
                    R.string.comments,
                    R.drawable.ic_round_forum_outline_24,
                    listOf(R.string.comments to {
                        // Upright, the sheet keeps to the room under the video.
                        val height = binding.playerPortraitList.takeIf { it.isVisible }?.height ?: 0
                        UnitComments.show(this, current, current.anime?.selectedEpisode, isAnime = true, height = height)
                    })
                )
            )
        }
        cast = PlayerCast(this, playerView, object : PlayerCast.Host {
            override val exoPlayer: ExoPlayer get() = this@ExoplayerView.exoPlayer
            override val isInitialized: Boolean get() = this@ExoplayerView.isInitialized
            override val mediaItem: MediaItem?
                get() = if (this@ExoplayerView::mediaItem.isInitialized) this@ExoplayerView.mediaItem else null
            override fun withMetadata(item: MediaItem) = item.withEpisodeMetadata()
            override fun savePosition(position: Long) =
                PrefManager.setCustomVal("${media.id}_${media.anime!!.selectedEpisode}", position)
            override fun onActivePlayerChanged() {
                discordRPC()
                updateTimeBarScrubbing()
            }
            override fun onCastPlaying() {
                playedThisEpisode = true
            }
            override fun onCastPlayWhenReadyChanged(playWhenReady: Boolean) {
                showPlayPause(if (playWhenReady) R.drawable.anim_play_to_pause else R.drawable.anim_pause_to_play)
            }
        }).also { it.setUp() }
        exoPlay = playerView.findViewById(androidx.media3.ui.R.id.exo_play)
        exoSource = playerView.findViewById(R.id.exo_source)
        exoSettings = playerView.findViewById(R.id.exo_settings)
        exoSubtitle = playerView.findViewById(R.id.exo_sub)
        exoAudioTrack = playerView.findViewById(R.id.exo_audio)
        exoSubtitleView = playerView.findViewById(androidx.media3.ui.R.id.exo_subtitles)
        exoRotate = playerView.findViewById(R.id.exo_rotate)
        exoSpeed = playerView.findViewById(androidx.media3.ui.R.id.exo_playback_speed)
        exoScreen = playerView.findViewById(R.id.exo_screen)
        exoBrightness = playerView.findViewById(R.id.exo_brightness)
        exoVolume = playerView.findViewById(R.id.exo_volume)
        exoBrightnessCont = playerView.findViewById(R.id.exo_brightness_cont)
        exoVolumeCont = playerView.findViewById(R.id.exo_volume_cont)
        exoPip = playerView.findViewById(R.id.exo_pip)
        customSubtitleView = playerView.findViewById(R.id.customSubtitleView)

        animeTitle = playerView.findViewById(R.id.exo_anime_title)
        episodeTitle = playerView.findViewById(R.id.exo_ep_sel)

        playerView.controllerShowTimeoutMs = 5000
        updateTimeBarScrubbing()

        if (System.getInt(contentResolver, System.ACCELEROMETER_ROTATION, 0) != 1) {
            if (PrefManager.getVal(PrefName.RotationPlayer)) {
                orientationListener =
                    object : OrientationEventListener(this, SensorManager.SENSOR_DELAY_UI) {
                        override fun onOrientationChanged(orientation: Int) {
                            when (orientation) {
                                in 45..135 -> {
                                    if (rotation != ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE) {
                                        exoRotate.visibility = View.VISIBLE
                                    }
                                    rotation = ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
                                }

                                in 225..315 -> {
                                    if (rotation != ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE) {
                                        exoRotate.visibility = View.VISIBLE
                                    }
                                    rotation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                                }

                                in 315..360, in 0..45 -> {
                                    if (rotation != ActivityInfo.SCREEN_ORIENTATION_PORTRAIT) {
                                        exoRotate.visibility = View.VISIBLE
                                    }
                                    rotation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                }
                            }
                        }
                    }
                orientationListener?.enable()
            }

            // No forced landscape any more: the player opens the way the phone is held, upright
            // with the episode list under the video, and the fullscreen button turns it.
            exoRotate.setOnClickListener {
                requestedOrientation = rotation
                it.visibility = View.GONE
            }
        }

        if (savedInstanceState != null) {
            currentWindow = savedInstanceState.getInt(resumeWindow)
            playbackPosition = savedInstanceState.getLong(resumePosition)
            isFullscreen = savedInstanceState.getInt(playerFullscreen)
            isPlayerPlaying = savedInstanceState.getBoolean(playerOnPlay)
        }

        // BackButton
        playerView.findViewById<ImageButton>(R.id.exo_back).setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }

        // Play Pause
        exoPlay.setOnClickListener {
            if (isInitialized) {
                isPlayerPlaying = exoPlayer.isPlaying
                val remote = cast.player?.takeIf { cast.isCasting }
                if (remote?.playWhenReady ?: isPlayerPlaying) {
                    showPlayPause(R.drawable.anim_play_to_pause)
                    exoPlayer.pause()
                    remote?.pause()
                } else {
                    if (remote != null) {
                        showPlayPause(R.drawable.anim_pause_to_play)
                        remote.play()
                    } else if (!isPlayerPlaying) {
                        showPlayPause(R.drawable.anim_pause_to_play)
                        exoPlayer.play()
                    }
                }
            }
        }

        // Picture-in-picture: the button is the choice, so it is there wherever PiP is supported;
        // going there on Home is PlayerHomeAction's to decide.
        pipEnabled = packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        if (pipEnabled) {
            exoPip.visibility = View.VISIBLE
            exoPip.setOnClickListener {
                enterPipMode()
            }
        } else {
            exoPip.visibility = View.GONE
        }

        // Lock Button
        val container = playerView.findViewById<View>(R.id.exo_controller_cont)
        val screen = playerView.findViewById<View>(R.id.exo_black_screen)
        val lockButton = playerView.findViewById<ImageButton>(R.id.exo_unlock)
        val timeline =
            playerView.findViewById<ExtendedTimeBar>(androidx.media3.ui.R.id.exo_progress)
        playerView.findViewById<ImageButton>(R.id.exo_lock).setOnClickListener {
            it.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
            locked = true
            screen.visibility = View.GONE
            container.visibility = View.GONE
            lockButton.visibility = View.VISIBLE
            timeline.setForceDisabled(true)
        }
        lockButton.setOnClickListener {
            it.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
            locked = false
            screen.visibility = View.VISIBLE
            container.visibility = View.VISIBLE
            it.visibility = View.GONE
            timeline.setForceDisabled(false)
        }

        seekPreview = PlayerSeekPreview(
            this,
            playerView.findViewById(R.id.exo_controller),
            timeline,
        ) { if (isInitialized) exoPlayer.duration else 0L }

        // The next-episode card moves up out of the way of the controls and the skip button.
        val countdownObstacles = listOf(
            playerView.findViewById<View>(R.id.exo_bottom_cont),
            playerView.findViewById<View>(R.id.exo_skip_timestamp),
        )
        binding.root.viewTreeObserver.addOnGlobalLayoutListener {
            nextCountdown.avoid(countdownObstacles)
            liftResumeCard(countdownObstacles.first())
        }

        skipStamps = PlayerSkipStamps(this, playerView, model, object : PlayerSkipStamps.Host {
            override val exoPlayer: ExoPlayer get() = this@ExoplayerView.exoPlayer
            override val isInitialized: Boolean get() = this@ExoplayerView.isInitialized
            override fun onEndingReached(): Boolean = skipOutroToNext()
            override fun onPosition(positionMs: Long) = offerInLastSeconds(positionMs)
        })

        gestures = PlayerGestures(this, playerView, keyMap, object : PlayerGestures.Host {
            override val exoPlayer: ExoPlayer get() = this@ExoplayerView.exoPlayer
            override val isInitialized: Boolean get() = this@ExoplayerView.isInitialized
            override val locked: Boolean get() = this@ExoplayerView.locked
            override fun checkNotch() = this@ExoplayerView.checkNotch()
        }).also { it.setUp() }

        // Handle Media
        if (!initialized) {
            // Nothing in memory: the app was killed in the background and this is the system
            // bringing the player back. Open the episode again rather than leaving for the start.
            if (!reopenAfterRestore(savedInstanceState)) startMainActivity(this)
            return
        }
        model.setMedia(media)
        title = media.userPreferredName
        episodes = media.anime?.episodes ?: return startMainActivity(this)

        videoInfo = playerView.findViewById(R.id.exo_video_info)

        model.watchSources = if (media.isAdult) HAnimeSources else AnimeSources

        model.epChanged.observe(this) {
            epChanging = !it
        }

        // Anime Title
        animeTitle.text = media.userPreferredName

        episodeArr = episodes.keys.toList()
        currentEpisodeIndex = episodeArr.indexOf(media.anime!!.selectedEpisode!!)

        episodeTitleArr = arrayListOf()
        episodes.forEach {
            val episode = it.value
            val cleanedTitle = MediaNameAdapter.removeEpisodeNumberCompletely(episode.title ?: "")
            episodeTitleArr.add(
                getString(R.string.episode_num, episode.number) +
                    (if (episode.filler) " [${getString(R.string.filler)}]" else "") +
                    (if (cleanedTitle.isNotBlank() && cleanedTitle != "null") ": $cleanedTitle" else ""),
            )
        }

        // Episode Change
        fun change(index: Int) {
            if (isInitialized) {
                changingServer = false
                PrefManager.setCustomVal(
                    "${media.id}_${episodeArr[currentEpisodeIndex]}",
                    exoPlayer.currentPosition,
                )
                val prev = episodeArr[currentEpisodeIndex]
                skipStamps.loaded = false
                episodeLength = 0f
                playedThisEpisode = false
                media.anime!!.selectedEpisode = episodeArr[index]
                model.setMedia(media)
                model.epChanged.postValue(false)
                model.setEpisode(episodes[media.anime!!.selectedEpisode!!]!!, "change")
                model.onEpisodeClick(
                    media,
                    media.anime!!.selectedEpisode!!,
                    this.supportFragmentManager,
                    false,
                    prev,
                )
            }
        }

        changeEpisode = { index ->
            skipStamps.resetHint()
            change(index)
        }

        // EpisodeSelector
        // White: this spinner floats over the video, not the app's own themed background.
        episodeTitle.adapter =
            NoPaddingArrayAdapter(this, R.layout.item_dropdown, episodeTitleArr, Color.WHITE)
        episodeTitle.setSelection(currentEpisodeIndex)
        episodeTitle.onItemSelectedListener =
            object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(
                    p0: AdapterView<*>?,
                    p1: View?,
                    position: Int,
                    p3: Long,
                ) {
                    if (position != currentEpisodeIndex) {
                        skipStamps.resetHint()
                        change(position)
                    }
                }

                override fun onNothingSelected(parent: AdapterView<*>) {}
            }

        // Next Episode
        exoNext = playerView.findViewById(R.id.exo_next_ep)
        exoNext.setOnClickListener {
            if (isInitialized) {
                nextEpisode { i ->
                    updateAniProgress()
                    skipStamps.resetHint()
                    change(currentEpisodeIndex + i)
                }
            }
        }
        // Prev Episode
        exoPrev = playerView.findViewById(R.id.exo_prev_ep)
        exoPrev.setOnClickListener {
            if (currentEpisodeIndex > 0) {
                skipStamps.resetHint()
                change(currentEpisodeIndex - 1)
            } else {
                snackString(getString(R.string.first_episode))
            }
        }

        if (ani.dantotsu.tv.TvMode.isOn(this)) setUpTvOverlay()

        model.getEpisode().observe(this) { ep ->
            hideSystemBars()
            if (ep != null && !epChanging) {
                episode = ep
                media.selected = model.loadSelected(media)
                model.setMedia(media)
                currentEpisodeIndex = episodeArr.indexOf(ep.number)
                episodeTitle.setSelection(currentEpisodeIndex)
                if (::portraitPanel.isInitialized) portraitPanel.refresh(reveal = true)
                if (isInitialized) releasePlayer()
                nextCountdown.hide()
                hideResumed()
                lastSecondsOffered = false
                playbackPosition =
                    PrefManager.getCustomVal(
                        "${media.id}_${ep.number}",
                        0,
                    )
                initPlayer()
                WatchHistory.record(media, MediaType.ANIME, ep.number, ep.title)
                preloading = false
                updateProgress()
            }
        }

        // FullScreen
        // The series' own choice, else the default from settings.
        isFullscreen = PrefManager.getCustomVal(
            "${media.id}_fullscreenInt",
            PrefManager.getVal<Int>(PrefName.Resize),
        )
        playerView.resizeMode =
            when (isFullscreen) {
                0 -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                1 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                2 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
            }

        exoScreen.setOnClickListener {
            if (isFullscreen < 2) isFullscreen += 1 else isFullscreen = 0
            playerView.resizeMode =
                when (isFullscreen) {
                    0 -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                    1 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    2 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                    else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                }
            snackString(
                getString(
                    when (isFullscreen) {
                        1 -> R.string.tv_resize_zoom
                        2 -> R.string.tv_resize_stretch
                        else -> R.string.tv_resize_fit
                    }
                ),
            )
            PrefManager.setCustomVal("${media.id}_fullscreenInt", isFullscreen)
        }

        // Cast. TV mode's overlay always has its button (it presses this one), whatever the
        // phone's setting for showing it; so does an episode opened to be cast.
        if (PlayerCast.castOnOpen) {
            PlayerCast.castOnOpen = false
            castWhenReady = true
        }
        if (PrefManager.getVal(PrefName.Cast) || ani.dantotsu.tv.TvMode.isOn(this) || castWhenReady) {
            playerView.findViewById<CustomCastButton>(R.id.exo_cast).also { button ->
                button.visibility = View.VISIBLE
                cast.setUpButton(button) { castExternally() }
            }
        }

        // Settings: the sheet, as in the readers; the full page is a row inside it.
        exoSettings.setOnClickListener {
            if (supportFragmentManager.findFragmentByTag(PlayerSettingsSheet.TAG) != null) return@setOnClickListener
            settingsSheetOpen = true
            PlayerSettingsSheet().show(supportFragmentManager, PlayerSettingsSheet.TAG)
        }

        // Continue on another device. Extension-only media (id < 0) can't be re-fetched
        // elsewhere, so hide the button for it.
        playerView.findViewById<ImageButton>(R.id.exo_handoff).apply {
            isVisible = media.id >= 0
            setOnClickListener {
                withHandoffPayload { HandoffBottomSheet.send(it).show(supportFragmentManager, "handoff") }
            }
        }

        // Screenshot the current frame. Uses PixelCopy so the video SurfaceView (and subtitles)
        // are captured, which requires API 24+.
        playerView.findViewById<ImageButton>(R.id.exo_screenshot).apply {
            setImageResource(ScreenshotUtil.screenshotIcon(this@ExoplayerView))
            setOnClickListener {
                val episode = media.anime?.selectedEpisode
                val position = exoPlayer.currentPosition
                // Freeze on the exact frame the user tapped, then hide the controls before the grab.
                val wasPlaying = exoPlayer.isPlaying
                if (wasPlaying) exoPlayer.pause()
                playerView.hideController()
                playerView.postDelayed({
                    ScreenshotUtil.captureVideoFrame(
                        playerView.videoSurfaceView,
                        listOfNotNull(assSubtitleView, exoSubtitleView, customSubtitleView),
                    ) { bitmap ->
                        if (bitmap == null) {
                            if (wasPlaying) exoPlayer.play()
                            snackString(getString(R.string.screenshot_failed))
                            return@captureVideoFrame
                        }
                        ScreenshotDialogFragment.newInstance(
                            screenshot = bitmap,
                            title = media.userPreferredName,
                            titleOptions = media.mainTitleOptions(),
                            coverUrl = media.cover,
                            numberLabel = episode ?: "",
                            progressLabel = ScreenshotUtil.formatTimestamp(position),
                            sourceLabel = model.watchSources?.names
                                ?.getOrNull(media.selected!!.sourceIndex),
                            isAnime = true,
                            mediaUrl = ScreenshotUtil.mediaUrl(media),
                        ).apply {
                            // Resume where we left off once the user closes the review sheet.
                            onDismissed = {
                                if (wasPlaying && !isDestroyed && !isFinishing) exoPlayer.play()
                            }
                        }.show(supportFragmentManager, "screenshot")
                    }
                }, 100)
            }
        }

        // Clip the seconds leading up to now. Unlike the screenshot button this doesn't capture the
        // screen at all — the range is re-cut from the source stream, which is what keeps the
        // original resolution and frame rate. See ClipExporter.
        playerView.findViewById<ImageButton>(R.id.exo_clip).setOnClickListener {
            val position = exoPlayer.currentPosition
            val window = PrefManager.getVal<Int>(PrefName.ClipDurationSeconds) * 1000L
            val start = (position - window).coerceAtLeast(0L)
            if (position - start < 1000L) {
                snackString(getString(R.string.clip_too_short))
                return@setOnClickListener
            }

            val wasPlaying = exoPlayer.isPlaying
            if (wasPlaying) exoPlayer.pause()
            playerView.hideController()

            // The clip's window ends here, on this frame, so grab it now: it's the sheet's end
            // thumbnail, exact and immediate, where making the preview seek forward to find it
            // again is neither.
            ScreenshotUtil.captureVideoFrame(playerView.videoSurfaceView, emptyList()) { frame ->
                val payload = buildClipPayload(clipThumbnail(frame))
                if (payload == null) {
                    if (wasPlaying) exoPlayer.play()
                    snackString(getString(R.string.clip_failed))
                    return@captureVideoFrame
                }
                ClipDialogFragment.newInstance(
                    payload = payload,
                    title = media.userPreferredName,
                    titleOptions = media.mainTitleOptions(),
                    coverUrl = media.cover,
                    numberLabel = media.anime?.selectedEpisode ?: "",
                    sourceLabel = model.watchSources?.names?.getOrNull(media.selected!!.sourceIndex),
                    windowStartMs = start,
                    windowEndMs = position,
                    mediaUrl = ScreenshotUtil.mediaUrl(media),
                ).apply {
                    onDismissed = {
                        if (wasPlaying && !isDestroyed && !isFinishing) exoPlayer.play()
                    }
                }.show(supportFragmentManager, "clip")
            }
        }

        setUpPortraitPanel()

        // Speed
        val speeds =
            if (PrefManager.getVal(PrefName.CursedSpeeds)) {
                arrayOf(1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f, 4f, 5f, 10f, 25f, 50f)
            } else {
                arrayOf(
                    0.25f,
                    0.33f,
                    0.5f,
                    0.66f,
                    0.75f,
                    1f,
                    1.15f,
                    1.25f,
                    1.33f,
                    1.5f,
                    1.66f,
                    1.75f,
                    2f,
                )
            }

        val savedIndex = PrefManager.getCustomVal(
            "${media.id}_speed",
            PrefManager.getVal<Int>(PrefName.DefaultSpeed),
        )
        speedOptions = speeds
        speedIndex = savedIndex.coerceIn(0, speeds.size - 1)
        playbackParameters = PlaybackParameters(speeds[speedIndex])
        exoSpeed.setOnClickListener {
            if (supportFragmentManager.findFragmentByTag(PlayerSpeedSheet.TAG) != null) return@setOnClickListener
            // The player's own, like the settings sheet: focus going to it isn't the user leaving.
            settingsSheetOpen = true
            PlayerSpeedSheet().show(supportFragmentManager, PlayerSpeedSheet.TAG)
        }

        // Sleep timer: a set time, or the end of the episode playing. The button shows in the
        // accent colour while one is set.
        val sleepButton = playerView.findViewById<ImageButton>(R.id.exo_sleep_timer)
        sleepTimer = PlayerSleepTimer(
            onExpire = {
                exoPlayer.pause()
                showControls()
                snackString(getString(R.string.player_sleep_paused))
            },
            onChange = {
                sleepButton.imageTintList = ColorStateList.valueOf(
                    if (sleepTimer?.isActive == true) {
                        MaterialColors.getColor(sleepButton, androidx.appcompat.R.attr.colorPrimary)
                    } else {
                        Color.WHITE
                    }
                )
            },
        )
        sleepButton.setOnClickListener {
            val timer = sleepTimer ?: return@setOnClickListener
            val minutes = listOf(15, 30, 45, 60, 90)
            val names = (listOf(getString(R.string.novel_tts_sleep_off),
                getString(R.string.player_sleep_end_of_episode)) +
                minutes.map { getString(R.string.novel_tts_sleep_minutes, it) }).toTypedArray()
            // A countdown shows as the first choice at least as long as what is left.
            val current = when {
                timer.endOfEpisode -> 1
                timer.minutesLeft > 0 -> 2 + minutes.indexOfFirst { it >= timer.minutesLeft }
                    .let { if (it < 0) minutes.lastIndex else it }
                else -> 0
            }
            customAlertDialog().apply {
                if (timer.minutesLeft > 0) setTitle(getString(R.string.player_sleep_left, timer.minutesLeft))
                else setTitle(R.string.novel_tts_sleep_timer)
                singleChoiceItems(names, current) { i ->
                    when (i) {
                        0 -> timer.cancel()
                        1 -> timer.setEndOfEpisode()
                        else -> timer.setMinutes(minutes[i - 2])
                    }
                    hideSystemBars()
                }
                setOnCancelListener { hideSystemBars() }
                show()
            }
        }

        // Always tracked, not only with autoplay on at the start: it can be switched on from the
        // settings sheet mid-episode, and would then find nobody had ever touched the screen.
        playerView.findViewById<View>(R.id.exo_touch_view).setOnTouchListener { _, _ ->
            lastTouchAt = SystemClock.elapsedRealtime()
            false
        }

        preloading = false
        val incognito: Boolean = PrefManager.getVal(PrefName.Incognito)
        val showProgressDialog =
            if (PrefManager.getVal(PrefName.AskIndividualPlayer)) {
                PrefManager.getCustomVal(
                    "${media.id}_progressDialog",
                    true,
                )
            } else {
                false
            }
        if (!incognito &&
            showProgressDialog &&
            Anilist.userid != null &&
            if (media.isAdult) {
                PrefManager.getVal(
                    PrefName.UpdateForHPlayer,
                )
            } else {
                true
            }
        ) {
            customAlertDialog().apply {
                setTitle(getString(R.string.auto_update, media.userPreferredName))
                setCancelable(false)
                setPosButton(R.string.yes) {
                    PrefManager.setCustomVal(
                        "${media.id}_progressDialog",
                        false,
                    )
                    PrefManager.setCustomVal(
                        "${media.id}_save_progress",
                        true,
                    )
                    model.setEpisode(episodes[media.anime!!.selectedEpisode!!]!!, "invoke")
                }
                setNegButton(R.string.no) {
                    PrefManager.setCustomVal(
                        "${media.id}_progressDialog",
                        false,
                    )
                    PrefManager.setCustomVal(
                        "${media.id}_save_progress",
                        false,
                    )
                    toast(getString(R.string.reset_auto_update))
                    model.setEpisode(episodes[media.anime!!.selectedEpisode!!]!!, "invoke")
                }
                setOnCancelListener { hideSystemBars() }
                show()
            }
        } else {
            model.setEpisode(episodes[media.anime!!.selectedEpisode!!]!!, "invoke")
        }

        // Start the recursive Fun
        if (PrefManager.getVal(PrefName.TimeStampsEnabled)) {
            skipStamps.start()
        }
    }

    private fun discordRPC() {
        if (!this::episode.isInitialized) return
        val context = this
        val ep = episode
        if (RPCManager.isAllowed(context)) {
            lifecycleScope.launch {
                val source = PresenceSources.forMedia(media, model.watchSources)

                // Whichever player is actually playing: while casting, the phone's own player is
                // stopped, and reading it would report the episode paused — and auto-clear it —
                // for as long as it plays on the TV.
                val active: Player = cast.player?.takeIf { playerView.player === it } ?: exoPlayer
                val now = java.lang.System.currentTimeMillis()
                val currentPosMs = active.currentPosition.coerceAtLeast(0L)
                val safeDurationMs = if (active.duration > 0 && active.duration != C.TIME_UNSET) active.duration else 1440000L // default 24 mins

                // If paused, we don't send timestamps so the timer stops
                val isPaused = if (active === exoPlayer) !isPlayerPlaying else !active.isPlaying
                val startTimestamp = if (isPaused) null else now - currentPosMs
                val endTimestamp = if (isPaused) null else (now - currentPosMs) + safeDurationMs

                val stateText = "Episode ${ep.number}/${media.anime?.totalEpisodes ?: "??"}"
                val finalState = if (isPaused) "Paused - $stateText" else stateText

                val rpcData = RPC.Companion.RPCData(
                    applicationId = Discord.application_Id,
                    kind = RPC.Kind.ANIME,
                    isPaused = isPaused,
                    type = RPC.Type.WATCHING,
                    activityName = media.userPreferredName,
                    details = ep.title?.takeIf { it.isNotEmpty() } ?: getString(R.string.episode_num, ep.number),
                    startTimestamp = startTimestamp,
                    stopTimestamp = endTimestamp,
                    state = finalState,
                    largeImage = media.cover?.let { RPC.Link(media.userPreferredName, it) },
                    smallImage = null,
                    source = source,
                )
                RPCManager.setPresence(context, rpcData)
            }
        }
    }

    private fun initPlayer() {
        checkNotch()

        PrefManager.setCustomVal(
            "${media.id}_current_ep",
            media.anime!!.selectedEpisode!!,
        )
        // TV mode's Continue Watching shows the episode being watched, not the series cover; the
        // thumbnail is only known here, with the episode list loaded.
        episodes[media.anime!!.selectedEpisode!!]?.thumb?.url?.let {
            PrefManager.setCustomVal("${media.id}_current_thumb", it)
        }

        @Suppress("UNCHECKED_CAST")
        val list =
            (
                    PrefManager.getNullableCustomVal(
                        "continueAnimeList",
                        listOf<Int>(),
                        List::class.java,
                    ) as List<Int>
                    ).toMutableList()
        if (list.contains(media.id)) list.remove(media.id)
        list.add(media.id)
        PrefManager.setCustomVal("continueAnimeList", list)
        // Same event, recorded once more where anime and manga share an ordering — see ContinueHistory.
        ani.dantotsu.widgets.ContinueHistory.record(media.id, isAnime = true)
        ani.dantotsu.widgets.WidgetRefresh.onContinueChanged(this)

        lifecycleScope.launch(Dispatchers.IO) {
            extractor?.onVideoStopped(video)
        }

        val ext = episode.extractors?.find { it.server.name == episode.selectedExtractor } ?: return
        extractor = ext
        video = ext.videos.getOrNull(episode.selectedVideo) ?: return
        seekPreview?.load(ext, video)
        val lang = PlayerSources.SUB_LANGUAGES[PrefManager.getVal(PrefName.SubLanguage)]
        subtitle = intent.getSerialized("subtitle")
            ?: when (
                val subLang: String? =
                    PrefManager.getNullableCustomVal(
                        "subLang_${media.id}",
                        null,
                        String::class.java
                    )
            ) {
                null -> {
                    when (episode.selectedSubtitle) {
                        null -> null
                        -1 ->
                            ext.subtitles.find {
                                it.language.contains(lang, ignoreCase = true) ||
                                        it.language.contains(
                                            getLanguageCode(lang),
                                            ignoreCase = true
                                        )
                            }

                        else -> ext.subtitles.getOrNull(episode.selectedSubtitle!!)
                    }
                }

                "None" -> ext.subtitles.let { null }
                else -> ext.subtitles.find { it.language == subLang }
            }

        // Subtitles
        hasExtSubtitles = ext.subtitles.isNotEmpty()
        if (hasExtSubtitles) {
            exoSubtitle.isVisible = hasExtSubtitles
            exoSubtitle.setOnClickListener {
                subClick()
            }
        }
        val sub = PlayerSources.subtitleConfigurations(ext, video!!, hasExtSubtitles)

        lifecycleScope.launch(Dispatchers.IO) {
            ext.onVideoPlayed(video)
        }

        cacheFactory = PlayerSources.cacheFactory(this, video)

        // Set up libass for ASS/SSA subtitle rendering.
        // We use OVERLAY_OPEN_GL to render subtitles in a dedicated hardware-accelerated
        // TextureView via a background HandlerThread.
        if (assHandler == null) {
            Logger.log("Libass: Creating AssHandler with OVERLAY_OPEN_GL")
            assHandler = AssHandler(
                AssRenderType.OVERLAY_OPEN_GL,
                AssHandlerConfig(glyphSize = 2048, cacheSize = 256)
            )
            // Inject the dedicated AssSubtitleTextureView into the video frame hierarchy.
            Logger.log("Libass: Injecting AssSubtitleView into exo_content_frame")
            val contentFrame = playerView.findViewById<androidx.media3.ui.AspectRatioFrameLayout>(androidx.media3.ui.R.id.exo_content_frame)
            val assView = io.github.peerless2012.ass.media.widget.AssSubtitleView(this, assHandler!!)
            assView.layoutParams = android.widget.FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT
            )
            contentFrame?.addView(assView)
            assSubtitleView = assView
        }
        val handler = assHandler!!
        val assSubtitleParserFactory = AssSubtitleParserFactory(handler)
        val extractorsFactory = DefaultExtractorsFactory()
            .withAssMkvSupport(assSubtitleParserFactory, handler)
        assMediaSourceFactory = DefaultMediaSourceFactory(cacheFactory, extractorsFactory)
        assMediaSourceFactory.setSubtitleParserFactory(assSubtitleParserFactory)

        val mimeType =
            when (video?.format) {
                VideoType.M3U8 -> MimeTypes.APPLICATION_M3U8
                VideoType.DASH -> MimeTypes.APPLICATION_MPD
                else -> MimeTypes.APPLICATION_MP4
            }

        val downloadedMediaItem = if (ext.server.offline) PlayerSources.downloadedItem(this, ext) else null

        mediaItem =
            if (downloadedMediaItem == null) {
                val builder = MediaItem.Builder().setUri(video!!.file.url).setMimeType(mimeType)
                Logger.log("url: ${video!!.file.url}")
                Logger.log("mimeType: $mimeType")
                builder.setSubtitleConfigurations(sub)
                builder.build()
            } else {
                if (sub.isNotEmpty()) {
                    val addedSubsDownloadedMediaItem = downloadedMediaItem.buildUpon()
                    val addLanguage = sub[0].buildUpon().setLanguage("en").build()
                    addedSubsDownloadedMediaItem.setSubtitleConfigurations(listOf(addLanguage))
                    episode.selectedSubtitle = 0
                    addedSubsDownloadedMediaItem.build()
                } else {
                    downloadedMediaItem
                }
            }.withEpisodeMetadata()

        val audioSources = PlayerSources.audioSources(ext, cacheFactory, audioLanguages)
        val videoMediaSource =
            assMediaSourceFactory
                .createMediaSource(mediaItem)
        mediaSource = MergingMediaSource(videoMediaSource, *audioSources)

        // Source
        exoSource.setOnClickListener {
            sourceClick()
        }

        // Quality Track
        trackSelector = DefaultTrackSelector(this)
        val parameters =
            trackSelector
                .buildUponParameters()
                .setAllowVideoMixedMimeTypeAdaptiveness(true)
                .setAllowVideoNonSeamlessAdaptiveness(true)
                .setSelectUndeterminedTextLanguage(true)
                .setAllowAudioMixedMimeTypeAdaptiveness(true)
                .setAllowMultipleAdaptiveSelections(true)
                .setPreferredTextLanguage(subtitle?.language ?: Locale.getDefault().language)
                .setPreferredTextRoleFlags(C.ROLE_FLAG_SUBTITLE)
                .setRendererDisabled(TRACK_TYPE_VIDEO, false)
                .setRendererDisabled(TRACK_TYPE_AUDIO, false)
                .setRendererDisabled(TRACK_TYPE_TEXT, false)
                .setMaxVideoSize(1, 1)
        // .setOverrideForType(TrackSelectionOverride(trackSelector, TRACK_TYPE_VIDEO))
        // The audio track last picked for this series wins over the global dub preference, so a
        // show watched in Japanese doesn't come back dubbed next episode, or the other way round.
        val seriesAudio = PrefManager.getNullableCustomVal(
            "audioLang_${media.id}", null, String::class.java
        )
        if (seriesAudio != null) {
            parameters.setPreferredAudioLanguage(seriesAudio)
        } else if (PrefManager.getVal(PrefName.SettingsPreferDub)) {
            parameters.setPreferredAudioLanguage(Locale.getDefault().language)
        }
        trackSelector.setParameters(parameters)

        // A restart for settings picks up where it was without asking; see restartForSettings.
        val silent = resumeSilently
        resumeSilently = false
        val resuming = playbackPosition != 0L && !changingServer && !silent &&
            !PrefManager.getVal<Boolean>(PrefName.AlwaysContinue)
        if (resuming && ani.dantotsu.tv.TvMode.isOn(this)) {
            // A remote answers a dialog more easily than it reaches a button over the picture.
            customAlertDialog().apply {
                setTitle(getString(R.string.continue_from, formatClock(playbackPosition)))
                setCancelable(false)
                setPosButton(getString(R.string.yes)) {
                    buildExoplayer()
                }
                setNegButton(getString(R.string.no)) {
                    playbackPosition = 0L
                    buildExoplayer()
                }
                show()
            }
        } else {
            // Straight on from where it was left, with the way back to the start on screen for a
            // moment, instead of a question before anything plays.
            buildExoplayer()
            if (resuming && playbackPosition > 0) showResumed(playbackPosition)
        }
    }

    private fun buildExoplayer() {
        // Player
        val loadControl =
            DefaultLoadControl
                .Builder()
                // A minute behind is plenty for the usual skip back; further than that comes
                // from the disk cache, and every byte kept here is one less buffered ahead.
                .setBackBuffer(BACK_BUFFER_MS, true)
                .setBufferDurationsMs(
                    DEFAULT_MIN_BUFFER_MS,
                    DEFAULT_MAX_BUFFER_MS,
                    BUFFER_FOR_PLAYBACK_MS,
                    BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS,
                )
                .setTargetBufferBytes(TARGET_BUFFER_BYTES)
                .build()

        hideSystemBars()

        val useExtensionDecoder = PrefManager.getVal<Boolean>(PrefName.UseAdditionalCodec)
        val decoder =
            if (useExtensionDecoder) {
                DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
            } else {
                DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF
            }
        // We use NextRenderersFactory to provide FFmpeg video/audio rendering when
        // Additional Codec Support is enabled. Since we now use OVERLAY_OPEN_GL,
        // it doesn't matter that FfmpegVideoRenderer bypasses the video effects pipeline.
        val baseRenderersFactory =
            NextRenderersFactory(this).apply {
                setEnableDecoderFallback(true)
                setExtensionRendererMode(decoder)
            }

        val handler = assHandler!!
        Logger.log("Libass: Calling baseRenderersFactory.withAssSupport()")
        val renderersFactory = baseRenderersFactory.withAssSupport(handler).let {
            if (ani.dantotsu.tv.TvMode.isOn(this)) {
                subtitleDelay.delayMs = PrefManager.getCustomVal("${media.id}_subtitleDelay", 0L)
                subtitleDelay.wrap(it)
            } else it
        }

        exoPlayer =
            ExoPlayer
                .Builder(this, renderersFactory)
                .setMediaSourceFactory(assMediaSourceFactory)
                .setTrackSelector(trackSelector)
                .setLoadControl(loadControl)
                .setSeekBackIncrementMs(PIP_SEEK_INCREMENT_MS)
                .setSeekForwardIncrementMs(PIP_SEEK_INCREMENT_MS)
                // Held only while playing: with the screen off (background playback) the CPU and
                // Wi-Fi would otherwise sleep under a stream mid-episode.
                .setWakeMode(C.WAKE_MODE_NETWORK)
                // Unplugged headphones pause rather than switch to the speaker.
                .setHandleAudioBecomingNoisy(true)
                // Audio focus is the player's own to manage: it pauses for a call and plays on
                // after it, ducks under a notification, and gives focus back when released.
                .setAudioAttributes(
                    androidx.media3.common.AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(AUDIO_CONTENT_TYPE_MOVIE)
                        .build(),
                    true,
                )
                .build()
        playerView.player = exoPlayer
        updateTimeBarScrubbing()

        // init() must be called before prepare() so it receives onTracksChanged.
        Logger.log("Libass: Calling handler.init(exoPlayer)")
        handler.init(exoPlayer)

        exoPlayer.apply {
            playWhenReady = true
            this.playbackParameters = this@ExoplayerView.playbackParameters
            setMediaSource(mediaSource)
            prepare()
            // Back off from a position at or past the end, which would otherwise resume at EOF.
            // Guard against junk written by older builds: a stored C.TIME_UNSET is negative and
            // would compare as "before" every position, zeroing the resume point.
            PrefManager
                .getCustomVal(
                    "${media.id}_${media.anime!!.selectedEpisode}_max",
                    Long.MAX_VALUE,
                ).takeIf { it != Long.MAX_VALUE && it > 0 }
                ?.let { if (it <= playbackPosition) playbackPosition = max(0, it - 5000) }
            seekTo(playbackPosition)
        }

        exoPlayer.addListener(
            object : Player.Listener {
                var activeSubtitles = ArrayDeque<String>(3)
                var lastSubtitle: String? = null
                var lastPosition: Long = 0

                override fun onCues(cueGroup: CueGroup) {
                    val libassActive = assHandler?.hasTracks() == true || subtitle?.type == SubtitleType.ASS
                    if (libassActive) {
                        exoSubtitleView.visibility = View.GONE
                        customSubtitleView.visibility = View.GONE
                        customSubtitleView.text = ""
                        return
                    }

                    // Text cues exist only while they play, so remember them for a while: a clip
                    // is always taken after the moment it wants, and burning subtitles back in is
                    // the only way to get them into the export. libass tracks returned above are
                    // exempt — those can be re-rendered from the track at any timestamp.
                    subtitleCues.record(
                        exoPlayer.currentPosition,
                        cueGroup.cues.mapNotNull { it.text?.toString() }
                    )

                    if (PrefManager.getVal<Boolean>(PrefName.TextviewSubtitles)) {
                        exoSubtitleView.visibility = View.GONE
                        customSubtitleView.visibility = View.VISIBLE
                        val newCues = cueGroup.cues.map { it.text.toString() ?: "" }

                        if (newCues.isEmpty()) {
                            customSubtitleView.text = ""
                            activeSubtitles.clear()
                            lastSubtitle = null
                            lastPosition = 0
                            return
                        }

                        val currentPosition = exoPlayer.currentPosition

                        if ((lastSubtitle?.length
                                ?: 0) < 20 || (lastPosition != 0L && currentPosition - lastPosition > 1500)
                        ) {
                            activeSubtitles.clear()
                        }

                        for (newCue in newCues) {
                            if (newCue !in activeSubtitles) {
                                if (activeSubtitles.size >= 2) {
                                    activeSubtitles.removeLast()
                                }
                                activeSubtitles.addFirst(newCue)
                                lastSubtitle = newCue
                                lastPosition = currentPosition
                            }
                        }

                        customSubtitleView.text = activeSubtitles.joinToString("\n")
                    } else {
                        customSubtitleView.text = ""
                        customSubtitleView.visibility = View.GONE
                        exoSubtitleView.visibility = View.VISIBLE
                    }
                }
            },
        )

        PlayerSubtitleStyle.applyTo(this, customSubtitleView)
        PlayerSubtitleStyle.applyTo(this, playerView)

        try {
            val rightNow = Calendar.getInstance()
            mediaSession =
                MediaSession
                    .Builder(this, exoPlayer)
                    .setId(rightNow.timeInMillis.toString())
                    // Tapping the background playback notification comes back to this player.
                    .setSessionActivity(
                        PendingIntent.getActivity(
                            this,
                            0,
                            Intent(this, ExoplayerView::class.java)
                                .putExtra(EXTRA_FROM_NOTIFICATION, true)
                                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                        ),
                    )
                    .setMediaButtonPreferences(
                        listOf(
                            CommandButton
                                .Builder(CommandButton.ICON_SKIP_BACK)
                                .setPlayerCommand(Player.COMMAND_SEEK_BACK)
                                .setCustomIconResId(R.drawable.ic_round_replay_10_24)
                                .build(),
                            CommandButton
                                .Builder(CommandButton.ICON_SKIP_FORWARD)
                                .setPlayerCommand(Player.COMMAND_SEEK_FORWARD)
                                .setCustomIconResId(R.drawable.ic_round_forward_10_24)
                                .build(),
                        ),
                    )
                    .build()
        } catch (e: Exception) {
            toast(e.toString())
        }

        exoPlayer.addListener(this)
        if (ani.dantotsu.BuildConfig.DEBUG || ani.dantotsu.BuildConfig.BUILD_TYPE == "debug") {
            exoPlayer.addAnalyticsListener(EventLogger())
        }
        isInitialized = true

        // A new episode or server while casting goes to the TV, not to the phone: the session
        // only announces itself when it starts, so nothing else would send it there.
        if (cast.player?.isCastSessionAvailable == true) cast.startCasting()

        if (!hasExtSubtitles && !PrefManager.getVal<Boolean>(PrefName.Subtitles)) {
            onSetTrackGroupOverride(dummyTrack, TRACK_TYPE_TEXT)
        }

        val isDisabled = (subtitle == null && hasExtSubtitles)
        exoPlayer.trackSelectionParameters =
            exoPlayer.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(TRACK_TYPE_TEXT, isDisabled)
                .build()
    }

    private fun releasePlayer() {
        isPlayerPlaying = exoPlayer.playWhenReady
        playbackPosition = exoPlayer.currentPosition
        skipStamps.resetHint()
        exoSubtitleView.removeAllViews()
        exoPlayer.release()
        VideoCache.release()
        mediaSession?.release()
        // The single biggest object this app holds: a retained ExoPlayer keeps its buffers,
        // renderers and the Activity that built it alive. LeakCanary watches Activities on its
        // own but knows nothing about a player released by hand, so say so explicitly.
        LeakDetection.watch(exoPlayer, "ExoPlayer released by ExoplayerView.releasePlayer")
        mediaSession?.let { LeakDetection.watch(it, "MediaSession released by ExoplayerView.releasePlayer") }
        RPCManager.clearPresence(this, RPC.Kind.ANIME)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        if (isInitialized) {
            outState.putInt(resumeWindow, exoPlayer.currentMediaItemIndex)
            outState.putLong(resumePosition, exoPlayer.currentPosition)
        }
        outState.putInt(playerFullscreen, isFullscreen)
        outState.putBoolean(playerOnPlay, isPlayerPlaying)
        // What reopenAfterRestore needs to start the episode again should the process go.
        if (initialized && media.id >= 0) {
            val number = media.anime?.selectedEpisode
            if (number != null) {
                outState.putInt(STATE_MEDIA_ID, media.id)
                outState.putString(STATE_EPISODE, number)
                outState.putString(STATE_TITLE, media.userPreferredName)
                outState.putString(STATE_COVER, media.cover)
                outState.putString(STATE_SERVER, media.anime?.episodes?.get(number)?.selectedExtractor)
                outState.putString(
                    STATE_SOURCE, model.watchSources?.names?.getOrNull(media.selected?.sourceIndex ?: 0)
                )
                if (isInitialized) PrefManager.setCustomVal("${media.id}_$number", exoPlayer.currentPosition)
            }
        }
        super.onSaveInstanceState(outState)
    }

    private fun sourceClick() {
        changingServer = true

        media.selected!!.server = null
        // Don't clobber a saved/handoff-seeded resume position with 0 when the current stream
        // never got far enough to report a real position (e.g. it failed during preparation).
        if (exoPlayer.currentPosition > 0) {
            PrefManager.setCustomVal(
                "${media.id}_${media.anime!!.selectedEpisode}",
                exoPlayer.currentPosition,
            )
        }
        model.saveSelected(media.id, media.selected!!)
        model.onEpisodeClick(
            media,
            episode.number,
            this.supportFragmentManager,
            launch = false,
        )
    }

    private fun subClick() {
        PrefManager.setCustomVal(
            "${media.id}_${media.anime!!.selectedEpisode}",
            exoPlayer.currentPosition,
        )
        model.saveSelected(media.id, media.selected!!)
        SubtitleDialogFragment().show(supportFragmentManager, "dialog")
    }

    // Background playback (PlayerBackgroundPlay): while the player is out of sight and still
    // playing, its media session is hosted by PlayerBackgroundService. The video track stays
    // selected — switching it off and on re-prepares the stream there, an audible gap — and its
    // frames are simply dropped with no surface to draw on.

    /** Playing out of sight right now, the session hosted by [PlayerBackgroundService]. */
    private var inBackground = false

    /** When [onWindowFocusChanged] last paused for lost focus, which can come just before onPause. */
    private var focusPausedAt = 0L

    /**
     * The focus pause, held back a moment while background playback is on: focus can go just
     * before the screen turns off, and pausing then only to play again in onPause was a hiccup in
     * the audio. Cancelled by going to the background or getting focus back.
     */
    private val focusPause = Runnable {
        if (isInitialized && !inBackground) {
            exoPlayer.pause()
            focusPausedAt = SystemClock.elapsedRealtime()
        }
    }

    /**
     * Whether leaving now should keep the audio going: the setting is on, something is playing
     * (or was until focus went a moment ago), and it isn't going to a TV or a PiP window instead.
     */
    private fun shouldPlayInBackground(): Boolean {
        // Home follows its own setting; the screen going off (or anything else covering the
        // player) follows background playback's.
        val wanted = if (leftByHome) PlayerHomeAction.current() == PlayerHomeAction.BACKGROUND
        else PrefManager.getVal<Boolean>(PrefName.PlayerBackgroundPlay)
        if (!wanted) return false
        if (!isInitialized || mediaSession == null || isFinishing) return false
        if (cast.isCasting || isEnteringPip || isInPictureInPictureMode) return false
        val justFocusPaused = wasPlaying && SystemClock.elapsedRealtime() - focusPausedAt < 1000
        return exoPlayer.isPlaying || justFocusPaused
    }

    private fun enterBackground() {
        handler.removeCallbacks(focusPause)
        inBackground = true
        if (!exoPlayer.isPlaying) exoPlayer.play()
        PlayerBackgroundService.start(this, mediaSession ?: return)
    }

    private fun leaveBackground() {
        if (!inBackground) return
        inBackground = false
        PlayerBackgroundService.stop(this)
    }

    override fun onPause() {
        super.onPause()
        orientationListener?.disable()
        if (isInitialized) {
            if (shouldPlayInBackground()) {
                enterBackground()
            } else if (!cast.isCasting && !isEnteringPip) {
                // Leaving the app pauses the phone, never the TV. This used to ask whether the
                // cast player was stopped, which is null — so never true — on a device without
                // Play Services, and there the episode went on playing in the background.
                playerView.player?.pause()
            }
            if (exoPlayer.currentPosition > 5000) {
                PrefManager.setCustomVal(
                    "${media.id}_${media.anime!!.selectedEpisode}",
                    exoPlayer.currentPosition,
                )
            }
            // The TV home screen's "Continue watching" picks up from here.
            if (tvOverlay != null) {
                val number = media.anime?.selectedEpisode
                val position = exoPlayer.currentPosition
                val duration = exoPlayer.duration.takeIf { it > 0 } ?: 0L
                if (number != null) lifecycleScope.launch(Dispatchers.IO) {
                    ani.dantotsu.tv.TvWatchNext.watched(applicationContext, media, number, position, duration)
                }
            }
        }
    }

    /**
     * Keeps the next [onUserLeaveHint] from starting picture-in-picture.
     *
     * Opening a share sheet is not the user leaving the player, but some platforms deliver
     * `onUserLeaveHint` when the chooser appears, so the player would shrink into PiP behind it.
     * Handing off to a chooser is always something this activity initiated, so it says so
     * beforehand and the hint is ignored for a moment.
     *
     * Emulated devices are exempt. On WSA the chooser is only surfaced by the window state
     * actually changing — suppressing PiP there stops the share sheet appearing at all, which is a
     * far worse outcome than the player briefly shrinking behind it.
     */
    fun suppressPipForChooser() {
        if (HandoffManager.isVirtualDevice(this)) return
        suppressPipUntil = SystemClock.elapsedRealtime() + PIP_SUPPRESS_MS
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // The activity handles rotation itself (see configChanges in the manifest), so nothing is
        // re-inflated and anything orientation-dependent has to be refreshed by hand. The
        // screenshot glyph is a portrait or landscape frame, so it would otherwise keep showing
        // the shape of whichever way up the player happened to start.
        if (!::playerView.isInitialized) return
        playerView.findViewById<ImageButton>(R.id.exo_screenshot)
            ?.setImageResource(ScreenshotUtil.screenshotIcon(this))
        if (newConfig.orientation == Configuration.ORIENTATION_PORTRAIT) {
            enteredFullscreen = false
        } else {
            videoOnly = false
        }
        applyPlayerLayout()
    }

    /** Left by the Home button or the recents gesture, as opposed to the screen going off. */
    private var leftByHome = false

    override fun onUserLeaveHint() {
        // A share sheet this player opened is not the user leaving; see suppressPipForChooser.
        if (SystemClock.elapsedRealtime() < suppressPipUntil) return super.onUserLeaveHint()
        // A TV's Home goes to its launcher, not to a window over another app: it pauses there.
        if (pipEnabled && PlayerHomeAction.current() == PlayerHomeAction.PIP && !ani.dantotsu.tv.TvMode.isOn(this)) {
            enterPipMode()
        } else {
            leftByHome = true
            super.onUserLeaveHint()
        }
    }

    override fun onResume() {
        super.onResume()
        leftByHome = false
        leaveBackground()
        orientationListener?.enable()
        hideSystemBars()
        if (isInitialized) {
            playerView.onResume()
            playerView.useController = true
        }
    }

    override fun onStop() {
        // Always pause playback when the activity stops unless we're currently in PiP mode — or
        // casting: the episode is on the TV, and leaving the app shouldn't stop it there.
        if (!inBackground && !isInPictureInPictureMode() && isInitialized && !cast.isCasting) {
            playerView.player?.pause()
        }
        super.onStop()
    }

    private var wasPlaying = false

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        // If we're in the process of entering PiP, skip focus-based pause/resume handling
        if (isEnteringPip) {
            super.onWindowFocusChanged(hasFocus)
            return
        }

        if (pendingPiPExit) {
            // If activity regained focus shortly after exiting PiP, user returned to the app.
            val elapsed = java.lang.System.currentTimeMillis() - pipExitTimestamp
            pendingPiPExit = false
            if (hasFocus && elapsed < 2000L && isInitialized && wasPlaying) {
                exoPlayer.play()
            }
        }
        // Playing out of sight is the point of background playback; losing focus to the lock
        // screen or another app must not pause it.
        // Nor the player's own "more" menu, which takes focus while it is open.
        val ownMenu = (::bottomBar.isInitialized && bottomBar.ownsFocusChange) || settingsSheetOpen ||
            SystemClock.elapsedRealtime() - settingsSheetClosedAt < 500 || panelSheetOwnsFocus()
        if (PrefManager.getVal(PrefName.FocusPause) && !epChanging && !inBackground && !ownMenu) {
            if (isInitialized && !hasFocus) wasPlaying = exoPlayer.isPlaying
            if (hasFocus) {
                handler.removeCallbacks(focusPause)
                if (isInitialized && wasPlaying) exoPlayer.play()
            } else if (isInitialized) {
                if (PrefManager.getVal(PrefName.PlayerBackgroundPlay) ||
                    PlayerHomeAction.current() == PlayerHomeAction.BACKGROUND
                ) {
                    handler.postDelayed(focusPause, 500)
                } else {
                    focusPause.run()
                }
            }
        }
        super.onWindowFocusChanged(hasFocus)
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (isPlaying) playedThisEpisode = true
        if (!isBuffering) {
            isPlayerPlaying = isPlaying
            playerView.keepScreenOn = isPlaying
            pip.refresh()
            if (!this.isDestroyed) {
                showPlayPause(if (isPlaying) R.drawable.anim_play_to_pause else R.drawable.anim_pause_to_play)
            }
            discordRPC()
        }
    }

    override fun onPositionDiscontinuity(
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int
    ) {
        super.onPositionDiscontinuity(oldPosition, newPosition, reason)
        // Mid-scrub: every step of the drag is a seek. The exact one when it ends is the one to
        // act on, rather than updating Discord and the up-next card dozens of times on the way.
        if (isInitialized && exoPlayer.isScrubbingModeEnabled) return
        if (reason == Player.DISCONTINUITY_REASON_SEEK || reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT) {
            discordRPC()
            // Back before where the next-episode card came up: it goes, countdown and all, and
            // reaching the ending again brings it back. Forward seeks (auto-skip's own) leave it.
            val pos = newPosition.positionMs
            if (nextCountdown.isShowing && pos < nextCardFromMs - 1500) {
                // With no ending marker, its last seconds stand in for one.
                val endingStart = skipStamps.endingStartMs()
                    ?: exoPlayer.duration.takeIf { it > 0 }?.minus(LAST_SECONDS_MS)
                if (nextCountdown.isCentered && endingStart != null && pos >= endingStart) {
                    // From the end back into the ending: the card goes back to its corner, as the
                    // ending would have shown it.
                    backToEndingCard(endingStart)
                } else {
                    nextCountdown.hide()
                    skipStamps.rearmEndings(pos)
                }
            }
            // Back before the last seconds: they offer the card again when reached.
            val duration = exoPlayer.duration
            if (duration > 0 && pos < duration - LAST_SECONDS_MS) lastSecondsOffered = false
        }
    }

    /** The card as the ending shows it — counting down only when the ending is being skipped. */
    private fun backToEndingCard(endingStart: Long) {
        val counting = PrefManager.getVal<Boolean>(PrefName.AutoPlay) &&
            PrefManager.getVal<Boolean>(PrefName.SkipOutroToNext)
        if (startNextCountdown(counting = counting, cancelled = if (counting) ({}) else null, force = true)) {
            nextCardFromMs = endingStart
        }
    }

    /** Whether this episode's last seconds have brought up the card yet; see [offerInLastSeconds]. */
    private var lastSecondsOffered = false

    /**
     * For an episode with no ending marker — AniSkip has none for it, and the source gave none —
     * the card comes up in its last [LAST_SECONDS_MS] instead, the same as at an ending: a
     * countdown when skipping endings, else the "Up next" offer. Once per pass; a seek back before
     * them offers it again.
     */
    private fun offerInLastSeconds(positionMs: Long) {
        if (lastSecondsOffered || nextCountdown.isShowing) return
        // Wait for the markers when they are being fetched, so an episode that has one isn't
        // offered early; with timestamps off there are none to wait for.
        if (!skipStamps.loaded && PrefManager.getVal<Boolean>(PrefName.TimeStampsEnabled)) return
        if (skipStamps.endingStartMs() != null) return
        val duration = exoPlayer.duration.takeIf { it > 0 && it != C.TIME_UNSET } ?: return
        if (positionMs < duration - LAST_SECONDS_MS || positionMs >= duration) return
        lastSecondsOffered = true
        skipOutroToNext()
    }

    /** Where the next-episode card came up, for [onPositionDiscontinuity] to tell a seek back. */
    private var nextCardFromMs = 0L

    override fun onRenderedFirstFrame() {
        super.onRenderedFirstFrame()
        // An HLS playlist without #EXT-X-ENDLIST has no duration at all, so this can be
        // C.TIME_UNSET — which is hugely *negative*. Comparing against it raw makes every check
        // below true, which is what silently threw resumed playback back to 0.
        val duration = exoPlayer.duration.takeIf { it != C.TIME_UNSET && it > 0 }
        if (duration != null) {
            PrefManager.setCustomVal(
                "${media.id}_${media.anime!!.selectedEpisode}_max",
                duration,
            )
        }
        val height = (exoPlayer.videoFormat ?: return).height
        val width = (exoPlayer.videoFormat ?: return).width

        pip.aspectRatio = Rational(width, height)

        videoInfo.text = getString(R.string.video_quality, height)

        if (duration != null) {
            if (duration < playbackPosition) {
                exoPlayer.seekTo(0)
                hideResumed()
            }

            // Watched to the end: start over, as the list's full bar says.
            if (watchedToEnd(playbackPosition, duration)) {
                playbackPosition = 0
                exoPlayer.seekTo(0)
                hideResumed()
            }
        }

        if (duration != null && !skipStamps.loaded && PrefManager.getVal(PrefName.TimeStampsEnabled)) {
            lifecycleScope.launch(Dispatchers.IO) {
                model.loadTimeStamps(
                    media.idMAL,
                    media.anime
                        ?.selectedEpisode
                        ?.trim()
                        ?.toIntOrNull(),
                    duration / 1000,
                    PrefManager.getVal(PrefName.UseProxyForTimeStamps),
                    extractor?.timestamps.orEmpty(),
                )
            }
        }
    }

    // Link Preloading
    private var preloading = false

    private fun updateProgress() {
        if (isInitialized) {
            if (exoPlayer.currentPosition.toFloat() / exoPlayer.duration >
                PrefManager.getVal<Float>(
                    PrefName.WatchPercentage,
                )
            ) {
                preloading = true
                nextEpisode(false) { i ->
                    val ep = episodes[episodeArr[currentEpisodeIndex + i]] ?: return@nextEpisode
                    val selected = media.selected ?: return@nextEpisode
                    lifecycleScope.launch(Dispatchers.IO) {
                        // The next episode is downloaded: it is already the one that will play,
                        // so there is no stream worth warming up for it.
                        if (model.loadDownloadedEpisode(ep, media)) return@launch
                        if (media.selected!!.server != null) {
                            model.loadEpisodeSingleVideo(ep, selected, false)
                        } else {
                            model.loadEpisodeVideos(ep, selected.sourceIndex, false)
                        }
                    }
                }
            }
        }
        if (!preloading) {
            handler.postDelayed({
                updateProgress()
            }, 2500)
        }
    }

    fun onSetTrackGroupOverride(
        trackGroup: Tracks.Group,
        type: @C.TrackType Int,
        index: Int = 0,
    ) {
        val isDisabled = trackGroup.getTrackFormat(0).language == "none"
        exoPlayer.trackSelectionParameters =
            exoPlayer.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(TRACK_TYPE_TEXT, isDisabled)
                .setOverrideForType(
                    TrackSelectionOverride(trackGroup.mediaTrackGroup, index),
                ).build()
        if (type == TRACK_TYPE_TEXT) {
            PlayerSubtitleStyle.applyTo(this, playerView)
            PlayerSubtitleStyle.applyTo(this, customSubtitleView)
        }
        if (type == TRACK_TYPE_AUDIO) {
            trackGroup.getTrackFormat(index).language
                ?.takeIf { it.isNotBlank() && it != C.LANGUAGE_UNDETERMINED && it != "none" }
                ?.let { PrefManager.setCustomVal("audioLang_${media.id}", it) }
        }
        playerView.subtitleView?.alpha =
            when (isDisabled) {
                false -> PrefManager.getVal(PrefName.SubAlpha)
                true -> 0f
            }
    }

    private val dummyTrack =
        Tracks.Group(
            TrackGroup("Dummy Track", Format.Builder().apply { setLanguage("none") }.build()),
            true,
            intArrayOf(1),
            booleanArrayOf(false),
        )

    override fun onTracksChanged(tracks: Tracks) {
        val audioTracks: ArrayList<Tracks.Group> = arrayListOf()
        val subTracks: ArrayList<Tracks.Group> = arrayListOf(dummyTrack)
        tracks.groups.forEach {
            when (it.type) {
                TRACK_TYPE_AUDIO -> {
                    if (it.isSupported(true)) audioTracks.add(it)
                }

                TRACK_TYPE_TEXT -> {
                    if (!hasExtSubtitles) {
                        if (it.isSupported(true)) subTracks.add(it)
                        return@forEach
                    }
                }
            }
        }
        tvAudioTracks = audioTracks
        tvSubTracks = subTracks
        exoAudioTrack.isVisible = audioTracks.size > 1
        exoAudioTrack.setOnClickListener {
            TrackGroupDialogFragment(this, audioTracks, TRACK_TYPE_AUDIO, audioLanguages)
                .show(supportFragmentManager, "dialog")
        }
        if (!hasExtSubtitles) {
            exoSubtitle.isVisible = subTracks.size > 1
            exoSubtitle.setOnClickListener {
                TrackGroupDialogFragment(this, subTracks, TRACK_TYPE_TEXT)
                    .show(supportFragmentManager, "dialog")
            }
        }
    }

    /**
     * Settings the player only reads as it starts — the buttons it sets up, the decoder, the track
     * preferences — which a change on the full page would otherwise leave waiting for the next
     * time the player is opened. Noted before the page opens; if any differ on the way back, the
     * player restarts itself where it was (see [restartForSettings]).
     */
    private val restartPrefs = listOf(
        PrefName.Cast, PrefName.UseInternalCast, PrefName.SkipTime, PrefName.RotationPlayer,
        PrefName.Resize, PrefName.CursedSpeeds, PrefName.DefaultSpeed, PrefName.UseAdditionalCodec,
        PrefName.TimeStampsEnabled, PrefName.UseProxyForTimeStamps, PrefName.SettingsPreferDub,
        PrefName.SubLanguage,
    )

    private fun restartPrefValues(): Map<PrefName, Any?> =
        restartPrefs.associateWith { PrefManager.getVal<Any?>(it) }

    private var settingsBefore: Map<PrefName, Any?>? = null

    /**
     * Starts the player afresh on the same episode and position, so settings read at start take
     * effect — without the "continue from" question, which the user didn't ask for here.
     */
    private fun restartForSettings() {
        if (isInitialized) {
            PrefManager.setCustomVal("${media.id}_${media.anime!!.selectedEpisode}", exoPlayer.currentPosition)
        }
        resumeSilently = true
        toast(getString(R.string.player_restarted_for_settings))
        recreate()
    }

    /** The full Player settings page, from the settings sheet; the episode waits for it. */
    fun openFullPlayerSettings() {
        settingsBefore = restartPrefValues()
        if (isInitialized) {
            PrefManager.setCustomVal("${media.id}_${media.anime!!.selectedEpisode}", exoPlayer.currentPosition)
            exoPlayer.pause()
        }
        onChangeSettings.launch(
            Intent(this, PlayerSettingsActivity::class.java).apply { putExtra("subtitle", subtitle) }
        )
    }

    // The settings sheet takes window focus while it is open, which "pause when not in focus"
    // would otherwise take for the user leaving; it is the player's own, as the "more" menu is.
    private var settingsSheetOpen = false
    private var settingsSheetClosedAt = 0L

    fun onSettingsSheetClosed() {
        settingsSheetOpen = false
        settingsSheetClosedAt = SystemClock.elapsedRealtime()
    }

    /** Sets up the gesture areas if gestures were switched on; for the sheet's switches. */
    fun refreshGestures() {
        if (::gestures.isInitialized) gestures.refresh()
    }

    /** The OP/ED skip button shows whether auto-skip is on; for the sheet's switch of it. */
    fun refreshSkipButton() = skipStamps.refreshAutoSkip()

    /**
     * Puts the subtitle settings back on the screen after a change: the track switched on or off
     * as "show subtitles" says, and the style redrawn. For the settings sheet, live, and on the
     * way back from the full page.
     */
    fun applySubtitlePrefs() {
        if (!isInitialized) return
        if (!hasExtSubtitles) {
            exoPlayer.currentTracks.groups.forEach { trackGroup ->
                if (trackGroup.type == TRACK_TYPE_TEXT) {
                    onSetTrackGroupOverride(
                        if (PrefManager.getVal(PrefName.Subtitles)) trackGroup else dummyTrack,
                        TRACK_TYPE_TEXT,
                    )
                }
            }
        }
        applySubtitleStyle()
    }

    /** Redraws the subtitles in the current style, leaving the track alone; for the sheet's sliders. */
    fun applySubtitleStyle() {
        if (!::playerView.isInitialized) return
        PlayerSubtitleStyle.applyTo(this, playerView)
        PlayerSubtitleStyle.applyTo(this, customSubtitleView)
    }

    private val onChangeSettings =
        registerForActivityResult(
            ActivityResultContracts.StartActivityForResult(),
        ) { _: ActivityResult ->
            applySubtitlePrefs()
            refreshGestures()
            val before = settingsBefore
            settingsBefore = null
            if (before != null && before != restartPrefValues()) {
                restartForSettings()
            } else if (isInitialized) {
                exoPlayer.play()
            }
        }

    override fun onPlayerError(error: PlaybackException) {
        when (error.errorCode) {
            // Source/content problems where a different server is likely to work: reopen the
            // server picker instead of dead-ending on a frozen player. This also recovers a
            // handoff that auto-selected the sender's server but got a malformed/empty stream
            // when it was re-extracted on this device (e.g. ERROR_CODE_PARSING_CONTAINER_MALFORMED).
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE,
            PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
                -> {
                toast(ani.dantotsu.getAppString(R.string.source_exception, error.message))
                isPlayerPlaying = true
                sourceClick()
            }

            // The platform's own software decoder chokes on some codec profiles (e.g. AAC
            // "Main") that the FFmpeg-based fallback decoder handles fine. Only worth the
            // specific hint when that fallback isn't already on - if it is, this is a
            // different failure and the raw error is more useful than a wrong suggestion.
            PlaybackException.ERROR_CODE_DECODING_FAILED
                -> {
                if (!PrefManager.getVal<Boolean>(PrefName.UseAdditionalCodec)) {
                    toast(
                        getString(
                            R.string.decoding_failed_enable_additional_codec,
                            getString(R.string.use_additional_codec)
                        ),
                        Toast.LENGTH_LONG
                    )
                } else {
                    toast(
                        "Player Error ${error.errorCode} (${error.errorCodeName}) : ${error.message}",
                        Toast.LENGTH_LONG
                    )
                }
                Injekt.get<CrashlyticsInterface>().logException(error)
            }

            else -> {
                toast(ani.dantotsu.getAppString(R.string.player_error, error.errorCode, error.errorCodeName, error.message))
                Injekt.get<CrashlyticsInterface>().logException(error)
            }
        }
    }

    private var isBuffering = true
    private var sleepTimer: PlayerSleepTimer? = null

    /** The speeds on offer and the one picked, for TV mode's settings menu; see the speed button. */
    private var speedOptions: Array<Float> = arrayOf(1f)

    /** The speeds on offer, for the speed sheet and the settings sheet. */
    val speeds: Array<Float> get() = speedOptions

    /** The speed playing, as an index into [speeds]. */
    var speedIndex = 0
        private set

    /** Plays at [speeds]`[index]` from now on, and keeps it for the series. */
    fun setSpeedIndex(index: Int) {
        val value = speedOptions.getOrNull(index) ?: return
        PrefManager.setCustomVal("${media.id}_speed", index)
        speedIndex = index
        playbackParameters = PlaybackParameters(value)
        if (isInitialized) exoPlayer.playbackParameters = playbackParameters
    }

    /** Subtitles against the picture, in TV mode; see [PlayerSubtitleDelay]. */
    private val subtitleDelay = PlayerSubtitleDelay()

    /** Opened to be cast: the cast picker comes up once the episode is ready to hand over. */
    private var castWhenReady = false

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == ExoPlayer.STATE_READY) {
            // No play() here: playWhenReady starts the episode, and READY also follows every seek
            // and rebuffer — calling it here undid a pause the moment a scrub finished loading.
            if (castWhenReady) {
                castWhenReady = false
                if (!cast.isCasting) playerView.findViewById<View>(R.id.exo_cast)?.performClick()
            }
            if (episodeLength == 0f) {
                episodeLength = exoPlayer.duration.toFloat()
                discordRPC()
            }
        }
        isBuffering = playbackState == Player.STATE_BUFFERING
        // A sleep timer set for the end of this episode stops here, before autoplay moves on.
        if (playbackState == Player.STATE_ENDED && sleepTimer?.onEpisodeEnded() == true) {
            super.onPlaybackStateChanged(playbackState)
            return
        }
        // Autoplay off: the same card, centred, but it waits for Play now.
        if (playbackState == Player.STATE_ENDED && !PrefManager.getVal<Boolean>(PrefName.AutoPlay) &&
            !inBackground && !cast.isCasting
        ) {
            startNextCountdown(centered = true, counting = false)
        }
        if (playbackState == Player.STATE_ENDED && PrefManager.getVal(PrefName.AutoPlay)) {
            if (inBackground) {
                // Loading the next episode can need the server picker, which can't show out of
                // sight; the episode just ends, and the notification stays to start it again.
            } else if (interacted) {
                val countdown = PrefManager.getVal<Boolean>(PrefName.NextEpisodeCountdown)
                Logger.log("NextCountdown: episode ended, countdown=$countdown")
                if (countdown) startNextCountdown(centered = true)
                else exoNext.performClick()
            } else {
                toast(getString(R.string.autoplay_cancelled))
            }
        }
        super.onPlaybackStateChanged(playbackState)
    }

    private fun updateAniProgress() {
        if (!playedThisEpisode) return
        val incognito: Boolean = PrefManager.getVal(PrefName.Incognito)
        // Whichever player has the episode: watched on the TV counts as watched.
        val position = (cast.player?.takeIf { cast.isCasting } ?: exoPlayer).currentPosition
        val episodeEnd =
            episodeLength > 0f &&
            position / episodeLength >
                    PrefManager.getVal<Float>(
                        PrefName.WatchPercentage,
                    )
        val episode0 = currentEpisodeIndex == 0 && PrefManager.getVal(PrefName.ChapterZeroPlayer)
        if (!incognito && (episodeEnd || episode0) && Anilist.userid != null
        ) {
            if (PrefManager.getCustomVal(
                    "${media.id}_save_progress",
                    true,
                ) &&
                (if (media.isAdult) PrefManager.getVal(PrefName.UpdateForHPlayer) else true)
            ) {
                if (episode0 && !episodeEnd) {
                    updateProgress(media, "0")
                } else {
                    media.anime!!.selectedEpisode?.apply {
                        updateProgress(media, this)
                    }
                }
            }
        }
    }

    /**
     * Shows the countdown to the next episode, then moves on through [exoNext] — the same path a tap
     * on it takes. With no next episode, it says so the way that tap would.
     */
    private fun startNextCountdown(
        centered: Boolean = false,
        counting: Boolean = true,
        cancelled: (() -> Unit)? = null,
        /** Re-show it as asked even when it is up already: a seek moving it back to the corner. */
        force: Boolean = false,
    ): Boolean {
        // An "Up next" offer still showing when the episode ends gives way to the countdown, or —
        // with autoplay off — moves to the middle as it is.
        if (!force) {
            if (nextCountdown.isCounting) return true
            if (nextCountdown.isShowing && !counting && (!centered || nextCountdown.isCentered)) return true
        }
        var started = false
        // "No next episode" only where autoplay itself was going to move on; the "Up next" offers
        // just don't appear on the last episode.
        nextEpisode(toast = counting && cancelled == null) { i ->
            started = true
            // Every time it is shown or moved — an outro card turned into the end card included —
            // so a seek back is measured from where it is now, not from where it first came up.
            nextCardFromMs = exoPlayer.currentPosition
            val next = episodes[episodeArr[currentEpisodeIndex + i]]
            val number = getString(R.string.episode_num, next?.number ?: episodeArr[currentEpisodeIndex + i])
            val label = next?.title?.takeIf { it.isNotBlank() }?.let { "$number · $it" } ?: number
            nextCountdown.start(
                label, nextThumb = next?.thumb, centered = centered,
                seconds = if (counting) PlayerNextCountdown.SECONDS else null, cancelled = cancelled,
            ) {
                // Out of sight the server picker can't show, the same reason autoplay stops there.
                if (!inBackground && !isFinishing) exoNext.performClick()
            }
        }
        return started
    }

    /**
     * Called as an episode's ending starts: the next episode's card comes up over it. With outro
     * skipping and autoplay on, it counts down and takes over the ending (true); otherwise it is a
     * plain "Up next" offer and the ending is left to the usual skip handling (false). No card for
     * the last episode, or with a sleep timer set to stop at the end of this one.
     */
    private fun skipOutroToNext(): Boolean {
        val autoPlay = PrefManager.getVal<Boolean>(PrefName.AutoPlay)
        val skipOutro = PrefManager.getVal<Boolean>(PrefName.SkipOutroToNext)
        if (sleepTimer?.endOfEpisode == true || inBackground || cast.isCasting) return false
        if (!autoPlay || !skipOutro) {
            val offered = startNextCountdown(counting = false)
            Logger.log("NextCountdown: ending reached, up-next offer shown=$offered (autoPlay=$autoPlay skipOutro=$skipOutro)")
            return false
        }
        val started = startNextCountdown(cancelled = {})
        Logger.log("NextCountdown: ending reached, countdown started=$started")
        return started
    }

    private fun nextEpisode(
        toast: Boolean = true,
        runnable: ((Int) -> Unit),
    ) {
        var isFiller = true
        var i = 1
        while (isFiller) {
            if (episodeArr.size > currentEpisodeIndex + i) {
                isFiller =
                    if (PrefManager.getVal(PrefName.AutoSkipFiller)) {
                        episodes[episodeArr[currentEpisodeIndex + i]]?.filler
                            ?: false
                    } else {
                        false
                    }
                if (!isFiller) runnable.invoke(i)
                i++
            } else {
                if (toast) {
                    toast(getString(R.string.no_next_episode))
                }
                isFiller = false
            }
        }
    }

    @SuppressLint("UnsafeIntentLaunch")
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // The background playback notification: back to the player as it is.
        if (intent.getBooleanExtra(EXTRA_FROM_NOTIFICATION, false)) return
        finishAndRemoveTask()
        startActivity(intent)
    }

    override fun onDestroy() {
        if (inBackground) {
            inBackground = false
            PlayerBackgroundService.stop(this)
        }
        sleepTimer?.cancel()
        sleepTimer = null
        fullscreenReleaser?.disable()
        fullscreenReleaser = null
        pip.unregister()
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED

        CoroutineScope(Dispatchers.IO).launch {
            tryWithSuspend(true) {
                extractor?.onVideoStopped(video)
            }
        }

        if (isInitialized) {
            updateAniProgress()
            skipStamps.resetHint()
            releasePlayer()
        }
        if (::cast.isInitialized) cast.release()

        super.onDestroy()
        // Not when this is a restart (restartForSettings recreates the activity): removing the
        // task would take the new player with it.
        if (!isChangingConfigurations) finishAndRemoveTask()
    }

    /** Hands the episode to Web Video Caster, with the selected external subtitle. */
    /**
     * Where this is up to, for another device to carry on from: the episode and position, the
     * server, and the matched extension entry (so the receiver loads the episode list directly
     * instead of re-searching the source by title). The position is saved here first, too.
     */
    private fun withHandoffPayload(onReady: (HandoffPayload) -> Unit) {
        val episode = media.anime?.selectedEpisode
        PrefManager.setCustomVal("${media.id}_$episode", exoPlayer.currentPosition)
        lifecycleScope.launch {
            val sourceMedia = withContext(Dispatchers.IO) {
                runCatching {
                    model.watchSources?.get(media.selected!!.sourceIndex)
                        ?.loadSavedShowResponse(media.id)
                }.getOrNull()
            }
            onReady(
                HandoffPayload(
                    mediaId = media.id,
                    isMAL = false,
                    isAnime = true,
                    mediaType = "ANIME",
                    title = media.userPreferredName,
                    cover = media.cover,
                    sourceName = model.watchSources?.names?.getOrNull(media.selected!!.sourceIndex),
                    number = episode,
                    positionMs = exoPlayer.currentPosition,
                    server = media.anime?.episodes?.get(episode)?.selectedExtractor,
                    sourceMedia = HandoffPayload.encodeShowResponse(sourceMedia),
                )
            )
        }
    }

    private fun castExternally() {
        val video = video ?: return
        PlayerCast.openInWebVideoCaster(
            this,
            video,
            // This used to send the video's own url as the subtitle whenever the episode had no
            // external ones but a subtitle was still set.
            subtitle?.file?.url?.takeIf { hasExtSubtitles },
            media.userPreferredName + " : Ep " + episodeTitleArr[currentEpisodeIndex],
            episode.thumb?.url ?: media.cover,
        )
    }

    // Enter PiP Mode
    private fun enterPipMode() {
        wasPlaying = isPlayerPlaying
        if (!pipEnabled) return
        isEnteringPip = true
        pip.enter()
    }

    private fun onPiPChanged(isInPictureInPictureMode: Boolean) {
        isEnteringPip = false
        playerView.useController = !isInPictureInPictureMode
        applyPlayerLayout()
        nextCountdown.inPip = isInPictureInPictureMode
        if (isInPictureInPictureMode) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            orientationListener?.disable()
        } else {
            orientationListener?.enable()
        }
        if (isInitialized) {
            PrefManager.setCustomVal(
                "${media.id}_${episode.number}",
                exoPlayer.currentPosition,
            )
            // If we're exiting PiP, mark timestamp and wait to see if activity regains focus.
            // Resume playback only when the user explicitly returns to the activity (regains focus).
            if (!isInPictureInPictureMode()) {
                pipExitTimestamp = java.lang.System.currentTimeMillis()
                pendingPiPExit = true
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean) {
        onPiPChanged(isInPictureInPictureMode)
        super.onPictureInPictureModeChanged(isInPictureInPictureMode)
    }

    @RequiresApi(Build.VERSION_CODES.N)
    override fun onPictureInPictureUiStateChanged(pipState: PictureInPictureUiState) {
        onPiPChanged(isInPictureInPictureMode())
        super.onPictureInPictureUiStateChanged(pipState)
    }

    @RequiresApi(Build.VERSION_CODES.O)
    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        onPiPChanged(isInPictureInPictureMode)
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
    }

    private val keyMap: MutableMap<Int, (() -> Unit)?> =
        mutableMapOf(
            KEYCODE_DPAD_RIGHT to null,
            KEYCODE_DPAD_LEFT to null,
            KEYCODE_SPACE to { exoPlay.performClick() },
            KEYCODE_N to { exoNext.performClick() },
            KEYCODE_B to { exoPrev.performClick() },
        )

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        remoteKey(event)?.let { return it }
        return if (keyMap.containsKey(event.keyCode)) {
            (event.action == ACTION_UP).also {
                if (isInitialized && it) keyMap[event.keyCode]?.invoke()
            }
        } else {
            super.dispatchKeyEvent(event)
        }
    }

    /** TV mode's own controls, drawn over the video in place of the phone ones; null elsewhere. */
    private var tvOverlay: ani.dantotsu.tv.TvPlayerController? = null

    private val controlsShown get() = tvOverlay?.visible ?: playerView.isControllerFullyVisible

    private fun showControls() {
        tvOverlay?.show() ?: playerView.showController()
    }

    private fun hideControls() {
        tvOverlay?.hide() ?: playerView.hideController()
    }

    /**
     * TV mode: the phone controls (some fifteen small icons) give way to [ani.dantotsu.tv.TvPlayerOverlay].
     * Its buttons do what the phone ones do — the same views are clicked — so the player's logic stays
     * the one it has; only what's drawn, and how a remote moves through it, is new.
     */
    /** A track's name for TV mode's lists: the extension's own, else its language in words. */
    private fun tvTrackName(group: Tracks.Group, position: Int, overrides: List<Pair<String, String>>?, total: Int): String {
        overrides?.getOrNull(position - (total - overrides.size))?.let { (name, lang) -> return "$name ($lang)" }
        val format = group.getTrackFormat(0)
        val language = format.language?.lowercase()
        return when (language) {
            null -> format.label ?: getString(R.string.unknown_track, "Track $position")
            "none" -> getString(R.string.disabled_track)
            else -> {
                val name = java.util.Locale.forLanguageTag(language).getDisplayName(java.util.Locale.getDefault())
                    .takeIf { it.isNotBlank() && !it.equals(language, ignoreCase = true) }
                    ?.replaceFirstChar { it.titlecase() } ?: language
                format.label?.takeIf { it.isNotBlank() && !it.equals(name, ignoreCase = true) }?.let { "$name · $it" } ?: name
            }
        }
    }

    private fun tvChooseAudio() {
        val tracks = tvAudioTracks
        if (tracks.size < 2) return
        tvOverlay?.choose(
            ani.dantotsu.tv.TvPlayerController.Choice(
                getString(R.string.audio_tracks),
                tracks.mapIndexed { i, group ->
                    ani.dantotsu.tv.TvPlayerController.Option(
                        tvTrackName(group, i, audioLanguages, tracks.size), group.isSelected,
                    ) { onSetTrackGroupOverride(group, TRACK_TYPE_AUDIO) }
                },
            )
        )
    }

    /**
     * The subtitles to pick from: the extension's own files when it sent any (as the phone's
     * subtitle sheet picks them), otherwise the stream's embedded tracks (as its track sheet does).
     */
    private fun tvChooseSubtitles() {
        if (hasExtSubtitles) {
            val ep = media.anime?.episodes?.get(media.anime?.selectedEpisode) ?: return
            val subtitles = ep.extractors?.find { it.server.name == ep.selectedExtractor }?.subtitles ?: return
            fun pick(index: Int?) {
                PrefManager.setCustomVal("${media.id}_${media.anime!!.selectedEpisode}", exoPlayer.currentPosition)
                model.saveSelected(media.id, media.selected!!)
                ep.selectedSubtitle = index
                model.setEpisode(ep, "Subtitle")
                PrefManager.setCustomVal("subLang_${media.id}", index?.let { subtitles[it].language } ?: "None")
            }
            // -1 is "chosen for you": the language saved for this title, as the player picks it.
            val savedLang = PrefManager.getNullableCustomVal("subLang_${media.id}", null, String::class.java)
            val current = when (val selected = ep.selectedSubtitle) {
                null -> null
                -1 -> subtitles.indexOfFirst { it.language == savedLang }.takeIf { it >= 0 }
                else -> selected
            }
            val options = listOf(
                ani.dantotsu.tv.TvPlayerController.Option(getString(R.string.none), current == null) { pick(null) }
            ) + subtitles.mapIndexed { i, sub ->
                val name = java.util.Locale.forLanguageTag(sub.language).getDisplayName(java.util.Locale.getDefault())
                    .takeIf { it.isNotBlank() && !it.equals(sub.language, ignoreCase = true) }
                    ?.replaceFirstChar { it.titlecase() } ?: sub.language
                ani.dantotsu.tv.TvPlayerController.Option(name, current == i) { pick(i) }
            }
            tvOverlay?.choose(ani.dantotsu.tv.TvPlayerController.Choice(getString(R.string.subtitles), options))
            return
        }
        val tracks = tvSubTracks
        if (tracks.size < 2) return
        tvOverlay?.choose(
            ani.dantotsu.tv.TvPlayerController.Choice(
                getString(R.string.subtitles),
                tracks.mapIndexed { i, group ->
                    ani.dantotsu.tv.TvPlayerController.Option(tvTrackName(group, i, null, tracks.size), group.isSelected) {
                        onSetTrackGroupOverride(group, TRACK_TYPE_TEXT)
                    }
                },
            )
        )
    }

    /** Every episode, the one playing chosen; picking one plays it, as the phone's dropdown does. */
    private fun tvChooseEpisode() {
        if (!::episodes.isInitialized) return
        val options = episodeArr.mapIndexed { i, number ->
            val episode = episodes[number]
            val title = MediaNameAdapter.removeEpisodeNumberCompletely(episode?.title ?: "")
                .takeIf { it.isNotBlank() && it != "null" }
            val label = listOfNotNull(
                getString(R.string.tv_episode_n, number),
                title,
                getString(R.string.filler).takeIf { episode?.filler == true },
            ).joinToString(" · ")
            ani.dantotsu.tv.TvPlayerController.Option(label, i == currentEpisodeIndex) {
                if (i != currentEpisodeIndex) episodeTitle.setSelection(i)
            }
        }
        tvOverlay?.choose(ani.dantotsu.tv.TvPlayerController.Choice(getString(R.string.tv_episodes), options))
    }

    /** The player's settings for a remote: speed, sleep timer, subtitle delay, server. */
    private fun tvSettings() {
        val overlay = tvOverlay ?: return
        val timer = sleepTimer
        val sleep = when {
            timer == null -> getString(R.string.novel_tts_sleep_off)
            timer.endOfEpisode -> getString(R.string.player_sleep_end_of_episode)
            timer.minutesLeft > 0 -> getString(R.string.novel_tts_sleep_minutes, timer.minutesLeft)
            else -> getString(R.string.novel_tts_sleep_off)
        }
        val items = listOfNotNull(
            ani.dantotsu.tv.TvPlayerController.Option(
                getString(R.string.speed), false, detail = "${speedOptions.getOrNull(speedIndex) ?: 1f}x",
                icon = R.drawable.ic_round_slow_motion_video_24,
            ) { tvChooseSpeed() },
            ani.dantotsu.tv.TvPlayerController.Option(
                getString(R.string.novel_tts_sleep_timer), false, detail = sleep, icon = R.drawable.ic_round_alarm_outline_24,
            ) { tvChooseSleep() },
            ani.dantotsu.tv.TvPlayerController.Option(
                getString(R.string.tv_subtitle_delay), false, detail = tvDelayLabel(subtitleDelay.delayMs),
                icon = R.drawable.ic_round_subtitles_24,
            ) { overlay.subtitleDelay = subtitleDelay.delayMs }.takeIf { overlay.hasSubtitles || hasExtSubtitles },
            ani.dantotsu.tv.TvPlayerController.Option(
                getString(R.string.tv_server), false, icon = R.drawable.ic_round_dns_24,
            ) { exoSource.performClick() },
        )
        overlay.choose(ani.dantotsu.tv.TvPlayerController.Choice(getString(R.string.settings), items, menu = true))
    }

    private fun tvChooseSpeed() {
        val options = speedOptions.mapIndexed { i, value ->
            ani.dantotsu.tv.TvPlayerController.Option("${value}x", i == speedIndex) {
                setSpeedIndex(i)
            }
        }
        tvOverlay?.choose(ani.dantotsu.tv.TvPlayerController.Choice(getString(R.string.speed), options))
    }

    /** Off, the end of this episode, or a number of minutes: the phone's choices. */
    private fun tvChooseSleep() {
        val timer = sleepTimer ?: return
        val minutes = listOf(15, 30, 45, 60, 90)
        val current = when {
            timer.endOfEpisode -> 1
            timer.minutesLeft > 0 -> 2 + minutes.indexOfFirst { it >= timer.minutesLeft }
                .let { if (it < 0) minutes.lastIndex else it }
            else -> 0
        }
        val options = listOf(
            ani.dantotsu.tv.TvPlayerController.Option(getString(R.string.novel_tts_sleep_off), current == 0) { timer.cancel() },
            ani.dantotsu.tv.TvPlayerController.Option(getString(R.string.player_sleep_end_of_episode), current == 1) {
                timer.setEndOfEpisode()
            },
        ) + minutes.mapIndexed { i, m ->
            ani.dantotsu.tv.TvPlayerController.Option(getString(R.string.novel_tts_sleep_minutes, m), current == i + 2) {
                timer.setMinutes(m)
            }
        }
        val title = if (timer.minutesLeft > 0) getString(R.string.player_sleep_left, timer.minutesLeft)
        else getString(R.string.novel_tts_sleep_timer)
        tvOverlay?.choose(ani.dantotsu.tv.TvPlayerController.Choice(title, options))
    }

    private fun tvDelayLabel(ms: Long): String = ani.dantotsu.tv.subtitleDelayLabel(ms)

    private fun setUpTvOverlay() {
        playerView.useController = false
        val controller = ani.dantotsu.tv.TvPlayerController(object : ani.dantotsu.tv.TvPlayerController.Actions {
            override fun playPause() { exoPlay.performClick() }
            override fun seekBy(deltaMs: Long) {
                if (!isInitialized) return
                val end = exoPlayer.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
                exoPlayer.seekTo((exoPlayer.currentPosition + deltaMs).coerceIn(0, end))
            }
            override fun seekTo(positionMs: Long) {
                if (isInitialized) exoPlayer.seekTo(positionMs.coerceAtLeast(0))
            }
            override fun previous() { exoPrev.performClick() }
            override fun next() { exoNext.performClick() }
            override fun audio() = tvChooseAudio()
            override fun subtitles() = tvChooseSubtitles()
            override fun skip() { tvSkip() }
            override fun playNext() { nextCountdown.playNow() }
            override fun cancelNext() { nextCountdown.cancelNow() }
            override fun server() { exoSource.performClick() }
            override fun episodes() = tvChooseEpisode()
            override fun settings() = tvSettings()
            override fun setSubtitleDelay(ms: Long) {
                subtitleDelay.delayMs = ms
                tvOverlay?.subtitleDelay = ms
                PrefManager.setCustomVal("${media.id}_subtitleDelay", ms)
            }
            override fun subtitleDelayDone() {
                tvOverlay?.subtitleDelay = null
                // The cues the old delay had already passed by are read again.
                if (isInitialized) exoPlayer.seekTo(exoPlayer.currentPosition)
            }
            // The phone controls' cast button, set up in TV mode too: Google Cast's device picker,
            // or Web Video Caster with the internal caster off.
            override fun cast() { playerView.findViewById<View>(R.id.exo_cast)?.performClick() }
            override fun handoff() {
                if (media.id < 0) return
                withHandoffPayload { tvOverlay?.handoff = it }
            }
        })
        tvOverlay = controller
        binding.root.addView(
            androidx.compose.ui.platform.ComposeView(this).apply {
                setContent { ani.dantotsu.tv.TvTheme(rateLimit = false) { ani.dantotsu.tv.TvPlayerOverlay(controller) } }
            },
            android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        // The skip button and the up-next card keep doing their work, out of sight: the overlay
        // draws them for a remote (below), from what they show.
        nextCountdown.suppressed = true
        binding.nextCountdownCard.isVisible = false
        val skipButton = playerView.findViewById<View>(R.id.exo_skip_timestamp)
        // What the overlay shows, from the player, twice a second.
        lifecycleScope.launch {
            while (true) {
                skipButton?.alpha = 0f
                // The segment playing now, if any: with the controls up, its skip stays for as long
                // as it lasts; with them hidden, only while the phone's button would show (it hides
                // itself after a few seconds, so as not to sit over the picture).
                val stamp = if (isInitialized && PrefManager.getVal<Boolean>(PrefName.ShowTimeStampButton)) {
                    val at = exoPlayer.currentPosition / 1000
                    model.timeStamps.value?.find { at > it.interval.startTime && at < it.interval.endTime - 1 }
                } else null
                tvSkipTo = stamp?.interval?.endTime
                // "Skip Opening", as the phone's button reads.
                controller.skipLabel = stamp?.skipType?.getType()
                    ?.takeIf { controller.visible || skipButton?.isVisible == true }
                    ?.let { "${getString(R.string.skip)} $it" }
                controller.upNext = if (nextCountdown.isShowing) {
                    ani.dantotsu.tv.TvPlayerController.UpNext(
                        nextCountdown.label.toString(), nextCountdown.countdownLabel?.toString(),
                        nextCountdown.thumbUrl,
                    )
                } else null
                controller.sleepLabel = sleepTimer?.let { timer ->
                    when {
                        timer.endOfEpisode -> "${getString(R.string.novel_tts_sleep_timer)} · ${getString(R.string.player_sleep_end_of_episode)}"
                        timer.minutesLeft > 0 -> getString(R.string.player_sleep_left, timer.minutesLeft)
                        else -> null
                    }
                }
                if (isInitialized) {
                    controller.playing = exoPlayer.isPlaying
                    controller.position = exoPlayer.currentPosition
                    controller.duration = exoPlayer.duration.takeIf { it > 0 } ?: 0L
                    controller.buffered = exoPlayer.bufferedPercentage / 100f
                    controller.title = media.userPreferredName
                    // "Episode 1 · Steel Ball Run": a title that restates the number loses it.
                    controller.episodeLine = getString(R.string.tv_episode_n, episode.number) +
                        (episode.title?.let { ani.dantotsu.media.MediaNameAdapter.removeEpisodeNumberCompletely(it).trim() }
                            ?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "")
                    controller.hasPrevious = currentEpisodeIndex > 0
                    controller.hasNext = this@ExoplayerView::episodeArr.isInitialized &&
                        currentEpisodeIndex < episodeArr.size - 1
                    controller.hasAudio = exoAudioTrack.isVisible
                    controller.hasSubtitles = exoSubtitle.isVisible
                }
                kotlinx.coroutines.delay(500)
            }
        }
    }

    /**
     * A mouse in TV mode: moving it, or clicking the picture, brings the controls up — with them
     * hidden there is nothing else for a pointer to reach. Once up, clicks go to their buttons.
     */
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        val overlay = tvOverlay
        // The skip button and the next-episode card sit over the picture on their own: theirs.
        if (overlay != null && !overlay.visible && !isOver(ev, R.id.exo_skip_timestamp) &&
            !isOver(ev, R.id.nextCountdownCard)
        ) {
            if (ev.actionMasked == android.view.MotionEvent.ACTION_UP) overlay.show()
            return true
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun isOver(ev: android.view.MotionEvent, id: Int): Boolean {
        val view = findViewById<View>(id)?.takeIf { it.isShown } ?: return false
        val at = IntArray(2).also { view.getLocationOnScreen(it) }
        return ev.rawX >= at[0] && ev.rawX < at[0] + view.width && ev.rawY >= at[1] && ev.rawY < at[1] + view.height
    }

    override fun dispatchGenericMotionEvent(ev: android.view.MotionEvent): Boolean {
        tvOverlay?.let { overlay ->
            if (ev.actionMasked == android.view.MotionEvent.ACTION_HOVER_MOVE) {
                if (overlay.visible) overlay.poke() else overlay.show()
            }
        }
        return super.dispatchGenericMotionEvent(ev)
    }

    /** The D-pad over shown controls: focus moves between their buttons, and they stay up for it. */
    private fun moveFocus(event: KeyEvent): Boolean {
        showControls()
        return super.dispatchKeyEvent(event)
    }

    /** Set when a held right press skipped the intro or outro, so letting go doesn't also seek. */
    private var skippedOnHold = false

    /**
     * A remote or controller (the TV interface's, or one paired with a phone). With the controls
     * hidden, left/right seek, up/down bring the controls up, select pauses, and holding right skips
     * the intro or outro; with them shown, the D-pad moves between their buttons and back hides them.
     * The shoulder buttons step episodes, X and Y open the audio and subtitle tracks, and the media
     * keys do what they say. Null when the key isn't one of these, for the keyboard map to handle.
     */
    private fun remoteKey(event: KeyEvent): Boolean? {
        if (!isInitialized || locked) return null
        val down = event.action == KeyEvent.ACTION_DOWN
        val up = event.action == ACTION_UP
        val controls = controlsShown
        tvOverlay?.poke()
        fun press(view: View?) = true.also { if (up && view?.isVisible == true && view.isEnabled) view.performClick() }
        return when (event.keyCode) {
            KEYCODE_DPAD_RIGHT -> when {
                controls -> moveFocus(event)
                down && event.repeatCount == 1 -> true.also {
                    val skip = playerView.findViewById<View>(R.id.exo_skip_timestamp)
                    if (skip?.isVisible == true) {
                        skippedOnHold = true
                        skip.performClick()
                    }
                }
                up && skippedOnHold -> true.also { skippedOnHold = false }
                else -> null
            }
            KEYCODE_DPAD_LEFT -> if (controls) moveFocus(event) else null
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> if (controls) {
                moveFocus(event)
            } else true.also {
                if (up) {
                    showControls()
                    if (tvOverlay == null) exoPlay.requestFocus()
                }
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BUTTON_A ->
                if (controls) null else true.also {
                    val overlay = tvOverlay
                    if (up && overlay?.upNext != null) {
                        nextCountdown.playNow()
                    } else if (up && overlay?.skipLabel != null) {
                        tvSkip()
                    } else if (up) {
                        exoPlay.performClick()
                        showControls()
                        if (tvOverlay == null) exoPlay.requestFocus()
                    }
                }
            KeyEvent.KEYCODE_BUTTON_B ->
                if (controls) true.also { if (up) hideControls() } else null
            // A keyboard's Escape is its back key.
            KeyEvent.KEYCODE_ESCAPE -> true.also { if (up) onBackPressedDispatcher.onBackPressed() }
            KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_MEDIA_PREVIOUS -> press(exoPrev)
            KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_MEDIA_NEXT -> press(exoNext)
            KeyEvent.KEYCODE_BUTTON_X -> press(exoAudioTrack)
            KeyEvent.KEYCODE_BUTTON_Y -> press(exoSubtitle)
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE ->
                true.also {
                    if (up) {
                        val playing = exoPlayer.isPlaying
                        val wanted = when (event.keyCode) {
                            KeyEvent.KEYCODE_MEDIA_PLAY -> !playing
                            KeyEvent.KEYCODE_MEDIA_PAUSE -> playing
                            else -> true
                        }
                        if (wanted) exoPlay.performClick()
                    }
                }
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> true.also { if (up) keyMap[KEYCODE_DPAD_RIGHT]?.invoke() }
            KeyEvent.KEYCODE_MEDIA_REWIND -> true.also { if (up) keyMap[KEYCODE_DPAD_LEFT]?.invoke() }
            else -> null
        }
    }

    /** Title and artwork, for the cast device's screen and the playback notification. */
    private fun MediaItem.withEpisodeMetadata(): MediaItem {
        val episodeLine = getString(R.string.episode_num, episode.number) +
            (episode.title?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "")
        return buildUpon().setMediaMetadata(
            androidx.media3.common.MediaMetadata.Builder()
                .setTitle(media.userPreferredName)
                // The system's media controls read the second line from the artist, and showed
                // "null" with only the subtitle set.
                .setArtist(episodeLine)
                .setSubtitle(episodeLine)
                .setArtworkUri((episode.thumb?.url ?: media.cover)?.toUri())
                .build()
        ).build()
    }

    @SuppressLint("ViewConstructor")
    class ExtendedTimeBar(
        context: Context,
        attrs: AttributeSet?,
    ) : DefaultTimeBar(context, attrs) {
        private var enabled = false
        private var forceDisabled = false

        override fun setEnabled(enabled: Boolean) {
            this.enabled = enabled
            super.setEnabled(!forceDisabled && this.enabled)
        }

        fun setForceDisabled(forceDisabled: Boolean) {
            this.forceDisabled = forceDisabled
            isEnabled = enabled
        }
    }
}

class CustomCastButton : MediaRouteButton {
    private var castCallback: (() -> Unit)? = null

    fun setCastCallback(castCallback: () -> Unit) {
        this.castCallback = castCallback
    }

    constructor(context: Context) : super(context)

    constructor(context: Context, attrs: AttributeSet) : super(context, attrs)

    constructor(context: Context, attrs: AttributeSet, defStyleAttr: Int) : super(
        context,
        attrs,
        defStyleAttr,
    )

    override fun performClick(): Boolean =
        if (PrefManager.getVal(PrefName.UseInternalCast)) {
            super.performClick()
        } else {
            castCallback?.let { it() }
            true
        }
}
