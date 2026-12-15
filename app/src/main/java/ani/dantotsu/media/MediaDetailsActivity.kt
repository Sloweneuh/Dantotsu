package ani.dantotsu.media

import androidx.core.view.updatePadding
import android.view.Gravity
import ani.dantotsu.connections.discord.PresenceSources
import android.animation.ObjectAnimator
import android.annotation.SuppressLint
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.ImageView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.content.ContextCompat
import androidx.core.text.bold
import androidx.core.text.color
import androidx.core.view.isVisible
import androidx.core.view.marginBottom
import androidx.core.view.setPadding
import androidx.core.view.updateLayoutParams
import androidx.core.view.updateMargins
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.GesturesListener
import ani.dantotsu.R
import ani.dantotsu.connections.discord.BrowsingPresence
import ani.dantotsu.Refresh
import ani.dantotsu.blurImage
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.handoff.HandoffBottomSheet
import ani.dantotsu.connections.handoff.HandoffLoadingOverlay
import ani.dantotsu.connections.handoff.HandoffNavigator
import ani.dantotsu.connections.handoff.HandoffPayload
import ani.dantotsu.copyToClipboard
import ani.dantotsu.databinding.ActivityMediaBinding
import ani.dantotsu.getThemeColor
import ani.dantotsu.initActivity
import ani.dantotsu.hideSystemBars
import ani.dantotsu.showSystemBars
import ani.dantotsu.isOnline
import ani.dantotsu.loadCoverImage
import ani.dantotsu.loadImage
import ani.dantotsu.media.anime.AnimeWatchFragment
import ani.dantotsu.media.discover.DiscoverQueueSheet
import ani.dantotsu.media.discover.DiscoveryQueue
import ani.dantotsu.media.discover.DiscoverySource
import com.google.android.material.bottomsheet.BottomSheetBehavior
import ani.dantotsu.media.comments.CommentsFragment
import ani.dantotsu.media.manga.MangaReadFragment
import ani.dantotsu.media.novel.NovelReadFragment
import ani.dantotsu.navBarHeight
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.others.AndroidBug5497Workaround
import ani.dantotsu.others.ImageViewDialog
import ani.dantotsu.others.getSerialized
import ani.dantotsu.settings.bindQuickSettings
import ani.dantotsu.util.jumpTo
import ani.dantotsu.util.useSharedAxisTransitions
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.statusBarHeight
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.util.LauncherWrapper
import com.flaviofaria.kenburnsview.RandomTransitionGenerator
import com.google.android.material.appbar.AppBarLayout
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nl.joery.animatedbottombar.AnimatedBottomBar

class MediaDetailsActivity : AppCompatActivity(), AppBarLayout.OnOffsetChangedListener,
    ani.dantotsu.media.comments.CommentsHost {
    /** MALSync's newest chapter or episode for this media and its source, once fetched. */
    private var liveMalSync: Pair<Int, String?>? = null

    /** Comick's newest chapter for this manga, once its Comick entry is found and asked. */
    private var liveComick: Pair<Int, String?>? = null
    private var comickAsked = false
    /** The series' Comick entry, once found: its groups are listed in the sources sheet. */
    private var liveComickHid: String? = null
    /** Comick's newest chapter exactly, when it's part of a split one ("45.2"). */
    private var liveComickLatestSplit: String? = null
    /** The account's Comick progress exactly, when it's part of a split chapter ("45.1"). */
    private var liveComickProgressSplit: String? = null
    private var malSyncAsking = false

    lateinit var launcher: LauncherWrapper
    lateinit var binding: ActivityMediaBinding
    private val scope = lifecycleScope
    private val model: MediaDetailsViewModel by viewModels()
    var selected = 0
    lateinit var navBar: AnimatedBottomBar

    /** False when onCreate bailed out early (e.g. no media), leaving restored fragments without a bar. */
    val isNavBarReady: Boolean get() = ::navBar.isInitialized

    override val commentBox get() = binding.commentBox
    override val commentsNavBar get() = navBar
    override val commentsReady get() = isNavBarReady
    var anime = true
    private var adult = false
    private var enterTransitionStarted = false

    // The shared-element cover animation must not run until this activity's layout has
    // settled (inset-driven height/margin corrections happen after the first frame), otherwise
    // the cover flies to a stale position. Call once layout/insets are ready.
    private fun maybeStartEnterTransition() {
        android.util.Log.d(
            "TransitionDebug",
            "AniList maybeStartEnterTransition called, alreadyStarted=$enterTransitionStarted, " +
                "sharedElementNames=${window.sharedElementEnterTransition}, " +
                "hasFeature=${window.hasFeature(android.view.Window.FEATURE_ACTIVITY_TRANSITIONS)}, " +
                "t=${System.currentTimeMillis()}"
        )
        if (enterTransitionStarted) return
        enterTransitionStarted = true
        startPostponedEnterTransition()
    }

    override fun onDestroy() {
        // Refresh.activity holds an entry per open screen; without this every visit leaves one.
        Refresh.activity.remove(this.hashCode())
        Refresh.selfUpdating.remove(this.hashCode())
        super.onDestroy()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Must be registered synchronously, here, before the activity reaches STARTED —
        // registerForActivityResult() throws once past that point. The async branch below defers
        // the rest of setup past a network round-trip, which is well past STARTED by the time it
        // resumes, so this can't move into setUpWithMedia() with the rest.
        launcher = LauncherWrapper(this, ActivityResultContracts.OpenDocumentTree())
        // Same reasoning as the launcher: the system creates this window's decor view — and locks
        // in its background, corner-radius shape and light/dark resource resolution — as soon as
        // the activity reaches onResume, which the framework drives on its own regardless of
        // whether setContentView() has been called yet. That used to always be after applyTheme()
        // had already run, because runBlocking kept onCreate (and so onResume) from proceeding
        // until setup was done. Now the async branch below lets onResume happen first, so an
        // applyTheme() left in setUpWithMedia() is too late: the decor view is already built from
        // the default manifest theme, which is what a notification/deep-link launch was showing —
        // wrong background and corners — for as long as its network fetch was in flight.
        ThemeManager(this).applyTheme(MediaSingleton.bitmap)
        initActivity(this)
        MediaSingleton.bitmap = null
        val id = intent.getIntExtra("mediaId", -1)
        if (id != -1) {
            // Notification/deep-link/widget launches carry only the id, so the AniList lookup used
            // to run in a runBlocking right here — on the main thread, in onCreate. A slow reply
            // held the thread long enough to ANR (confirmed via a Sentry Background ANR whose
            // culprit traced back to this call), and a background-thread ANR gets the process
            // killed with nothing left in the task's back stack. Fetch off the main thread instead
            // and continue setup once it lands.
            // Something on screen while it's fetched: under AniList's rate limit the lookup can
            // queue for most of a minute, which was a blank window. setUpWithMedia's
            // setContentView replaces it.
            setContentView(
                android.widget.FrameLayout(this).apply {
                    addView(
                        ani.dantotsu.others.MaterialProgressBar(context).apply { isIndeterminate = true },
                        android.widget.FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            Gravity.CENTER
                        )
                    )
                }
            )
            lifecycleScope.launch {
                var media = withContext(Dispatchers.IO) { Anilist.query.getMedia(id, false) }
                // Refused for a rate limit rather than not found: wait it out and ask again,
                // instead of closing the page on a "No media found" that isn't true.
                var retries = 2
                while (media == null && retries-- > 0 && ani.dantotsu.connections.anilist.AnilistRateLimit.isLimited()) {
                    delay(ani.dantotsu.connections.anilist.AnilistRateLimit.remainingMillis() + 500)
                    media = withContext(Dispatchers.IO) { Anilist.query.getMedia(id, false) }
                }
                if (media == null && isOnline(this@MediaDetailsActivity)) {
                    // A failed request, not a missing entry: say so, and close like before.
                    snackString(getString(R.string.error_getting_data))
                    onBackPressedDispatcher.onBackPressed()
                    return@launch
                }
                setUpWithMedia(media ?: emptyMedia())
                // setContentView dropped the rate-limit badge initActivity had attached.
                ani.dantotsu.connections.anilist.attachAnilistRateLimitBadge(this@MediaDetailsActivity)
            }
        } else {
            val media: Media = intent.getSerialized("media") ?: mediaSingleton ?: emptyMedia()
            setUpWithMedia(media)
        }
    }

    private fun setUpWithMedia(initialMedia: Media) {
        var media = initialMedia
        model.previewMedia = initialMedia
        if (media.name == "No media found") {
            snackString(media.name)
            onBackPressedDispatcher.onBackPressed()
            return
        }

        mediaSingleton = null
        browsingPresence.update(browsingPage(media))
        android.util.Log.d(
            "TransitionDebug",
            "AniList onCreate: postponeEnterTransition, hasFeature=${window.hasFeature(android.view.Window.FEATURE_ACTIVITY_TRANSITIONS)}, t=${System.currentTimeMillis()}"
        )
        postponeEnterTransition()
        // Otherwise the rest of the content (banner, app bar, buttons) has no enter transition of
        // its own so it appears fully opaque immediately, on top of the still-animating shared
        // element cover — the cover only becomes visible once it lands exactly on top of it.
        window.allowEnterTransitionOverlap = false

        binding = ActivityMediaBinding.inflate(layoutInflater)
        setContentView(binding.root)
        // Match the transition name to the exact list row that was tapped. RecyclerView rows all
        // carry the same static XML transitionName, so without this, every entry into this screen
        // would resolve to whichever same-named row the departing window's transition machinery
        // happens to find first (in practice, always the first list item) instead of the one
        // actually clicked.
        android.util.Log.d(
            "TransitionDebug",
            "AniList setContentView done, extra transitionName=${intent.getStringExtra("transitionName")}, " +
                "coverTransitionNameBefore=${ViewCompat.getTransitionName(binding.mediaCoverImage)}, t=${System.currentTimeMillis()}"
        )
        useCoverTransition()
        intent.getStringExtra("transitionName")?.let {
            ViewCompat.setTransitionName(binding.mediaCoverImage, it)
        }
        android.util.Log.d(
            "TransitionDebug",
            "AniList coverTransitionNameAfter=${ViewCompat.getTransitionName(binding.mediaCoverImage)}"
        )
        // Block interaction while a received handoff resolves and auto-opens, showing what's
        // being opened so the user can see it's progressing rather than a blank spinner.
        if (intent.getBooleanExtra(HandoffNavigator.EXTRA_AUTO_START, false)) {
            HandoffLoadingOverlay.show(
                this,
                title = intent.getStringExtra(HandoffNavigator.EXTRA_TITLE),
                cover = intent.getStringExtra(HandoffNavigator.EXTRA_COVER),
                subtitle = handoffSubtitle(),
                status = intent.getStringExtra(HandoffNavigator.EXTRA_SENDER)
                    ?.let { getString(R.string.handoff_loading_from, it) },
            )
        }
        screenWidth = resources.displayMetrics.widthPixels.toFloat()
        navBar = binding.mediaBottomBar

        // Capture the height actually used so the insets listener can apply corrections if
        // the real status bar height arrives later (e.g. cold-start directly into this activity).
        var appliedStatusBarHeight = statusBarHeight

        binding.fragmentExtensionsContainer.setPadding(
            binding.fragmentExtensionsContainer.paddingLeft,
            statusBarHeight,
            binding.fragmentExtensionsContainer.paddingRight,
            binding.fragmentExtensionsContainer.paddingBottom,
        )

        // Ensure the side rail is offset from system navigation insets and brought to front
        val rootView = window.decorView.findViewById(android.R.id.content) as View
        ViewCompat.setOnApplyWindowInsetsListener(rootView) { _, insets ->
            val statusInsets = insets.getInsets(WindowInsetsCompat.Type.statusBars())
            val realStatusBarHeight = statusInsets.top
            if (realStatusBarHeight > 0 && realStatusBarHeight != appliedStatusBarHeight) {
                val delta = realStatusBarHeight - appliedStatusBarHeight
                appliedStatusBarHeight = realStatusBarHeight
                statusBarHeight = realStatusBarHeight
                binding.fragmentExtensionsContainer.setPadding(
                    binding.fragmentExtensionsContainer.paddingLeft,
                    realStatusBarHeight,
                    binding.fragmentExtensionsContainer.paddingRight,
                    binding.fragmentExtensionsContainer.paddingBottom,
                )
                binding.mediaBanner.updateLayoutParams { height += delta }
                binding.mediaBannerNoKen.updateLayoutParams { height += delta }
                binding.mediaClose.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                    topMargin += delta
                }
                binding.incognito.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                    topMargin += delta
                }
                // Same correction as the close chip: on a cold start straight into this screen the
                // real status bar height only arrives here, after the initial margin was applied.
                binding.quickSettings.root.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                    topMargin += delta
                }
                binding.mediaCollapsing.minimumHeight = realStatusBarHeight
            }
            val navInsets = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            navBar.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                rightMargin = 0
                if (!isLandscape) bottomMargin = 0
            }
            // Ensure nav bar is visually above other views
            val navZ = 8f * resources.displayMetrics.density
            navBar.translationZ = navZ

            if (!isLandscape) {
                // In portrait: expand the nav bar's own background to cover the system navigation inset
                val baseDp = 72f
                val basePx = (baseDp * resources.displayMetrics.density).toInt()
                val extra = navInsets.bottom
                navBar.updateLayoutParams {
                    height = basePx + extra
                }
                navBar.setPadding(0, 0, 0, extra)
                if (extra > 0) {
                    // Nav bar already covers system inset; don't show spacer above it
                    binding.mediaBottomInset.updateLayoutParams<ViewGroup.LayoutParams> {
                        height = 0
                    }
                    binding.mediaBottomInset.visibility = View.GONE
                } else {
                    binding.mediaBottomInset.updateLayoutParams<ViewGroup.LayoutParams> {
                        height = navBarHeight
                    }
                    binding.mediaBottomInset.visibility = View.VISIBLE
                }
            } else {
                // In landscape restore full height and padding
                // widen the rail so tabs have room
                val wideDp = 56
                val widePx = (wideDp * resources.displayMetrics.density).toInt()
                navBar.updateLayoutParams {
                    width = widePx
                    height = ViewGroup.LayoutParams.MATCH_PARENT
                }
                navBar.setPadding(0, 0, 0, 0)
                binding.mediaBottomInset.updateLayoutParams<ViewGroup.LayoutParams> {
                    height = 0
                }
                binding.mediaBottomInset.visibility = View.GONE

                // Rotate tab text to read bottom->top
                fun rotateTextIn(view: View) {
                    if (view is android.widget.TextView) {
                        view.rotation = -90f
                        view.pivotX = (view.width / 2).toFloat()
                        view.pivotY = (view.height / 2).toFloat()
                    } else if (view is ViewGroup) {
                        for (i in 0 until view.childCount) rotateTextIn(view.getChildAt(i))
                    }
                }
                for (i in 0 until navBar.childCount) {
                    rotateTextIn(navBar.getChildAt(i))
                }
            }
            maybeStartEnterTransition()
            insets
        }
        // Safety net: if insets never dispatch (some OEMs/launch paths), don't hang the
        // shared-element transition forever.
        binding.root.postDelayed({ maybeStartEnterTransition() }, 300)

        // Ui init

        binding.mediaViewPager.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            bottomMargin = navBarHeight
        }
        val oldMargin = binding.mediaViewPager.marginBottom
        AndroidBug5497Workaround.assistActivity(this) {
            if (it) {
                binding.mediaViewPager.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                    bottomMargin = 0
                }
                navBar.visibility = View.GONE
            } else {
                binding.mediaViewPager.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                    bottomMargin = oldMargin
                }
                navBar.isVisible = navBar.tabCount > 1
            }
        }
        val showBottomInset = resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        navBar.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            // initActivity insets the whole screen from the sides.
            rightMargin = 0
            bottomMargin = 0
        }
        val rootInsetsNowInitial = ViewCompat.getRootWindowInsets(rootView)
        val bottomNowInitial = rootInsetsNowInitial?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
        if (showBottomInset) {
            if (bottomNowInitial > 0) {
                binding.mediaBottomInset.updateLayoutParams<ViewGroup.LayoutParams> { height = 0 }
                binding.mediaBottomInset.visibility = View.GONE
            } else {
                binding.mediaBottomInset.updateLayoutParams<ViewGroup.LayoutParams> { height = navBarHeight }
                binding.mediaBottomInset.visibility = View.VISIBLE
            }
        } else {
            binding.mediaBottomInset.updateLayoutParams<ViewGroup.LayoutParams> { height = 0 }
            binding.mediaBottomInset.visibility = View.GONE
        }
        binding.mediaBanner.updateLayoutParams { height += statusBarHeight }
        binding.mediaBannerNoKen.updateLayoutParams { height += statusBarHeight }
        binding.mediaClose.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            topMargin += statusBarHeight
        }
        binding.incognito.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            topMargin += statusBarHeight
        }
        binding.mediaCollapsing.minimumHeight = statusBarHeight

        binding.mediaTitle.isSelected = true
        // Same status bar inset as the close chip it sits next to (stacking comes from the shared
        // layout's translationZ).
        binding.quickSettings.root.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            topMargin += statusBarHeight
        }
        binding.quickSettings.bindQuickSettings(this)

        mMaxScrollSize = binding.mediaAppBar.totalScrollRange
        binding.mediaAppBar.addOnOffsetChangedListener(this)

        binding.mediaClose.setOnClickListener { onBackPressedDispatcher.onBackPressed() }

        val bannerAnimations: Boolean = PrefManager.getVal(PrefName.BannerAnimations)
        if (bannerAnimations) {
            val adi = AccelerateDecelerateInterpolator()
            val generator =
                    RandomTransitionGenerator(
                            (10000 +
                                            15000 *
                                                    ((PrefManager.getVal(PrefName.AnimationSpeed) as
                                                            Float)))
                                    .toLong(),
                            adi
                    )
            binding.mediaBanner.setTransitionGenerator(generator)
        }
        val banner = if (bannerAnimations) binding.mediaBanner else binding.mediaBannerNoKen
        val viewPager = binding.mediaViewPager
        viewPager.isUserInputEnabled = false
        viewPager.useSharedAxisTransitions()

        val isDownload = intent.getBooleanExtra("download", false)
        media.selected = model.loadSelected(media, isDownload)

        // Gate the postponed transition on the cover actually having pixels: releasing it while
        // Glide is still mid-fetch (even a cache hit resolves on a later frame, never instantly)
        // animates an empty view, which reads as "the cover never flies in".
        binding.mediaCoverImage.loadCoverImage(media.cover) { maybeStartEnterTransition() }
        binding.mediaCoverImage.setOnLongClickListener {
            val coverTitle = getString(R.string.cover, media.userPreferredName)
            ImageViewDialog.newInstance(this, coverTitle, media.cover)
        }

        blurImage(banner, media.banner ?: media.cover)
        val gestureDetector =
                GestureDetector(
                        this,
                        object : GesturesListener() {
                            override fun onDoubleClick(event: MotionEvent) {
                                if (!(PrefManager.getVal(PrefName.BannerAnimations) as Boolean))
                                        snackString(getString(R.string.enable_banner_animations))
                                else {
                                    binding.mediaBanner.restart()
                                    binding.mediaBanner.performClick()
                                }
                            }
                            override fun onLongClick(event: MotionEvent) {
                                val bannerTitle =
                                        getString(R.string.banner, media.userPreferredName)
                                ImageViewDialog.newInstance(
                                        this@MediaDetailsActivity,
                                        bannerTitle,
                                        media.banner ?: media.cover
                                )
                                banner.performClick()
                            }
                        }
                )
        banner.setOnTouchListener { _, motionEvent ->
            gestureDetector.onTouchEvent(motionEvent)
            true
        }
        if (PrefManager.getVal(PrefName.Incognito)) {
            val mediaTitle = "    ${media.userPreferredName}"
            binding.mediaTitle.text = mediaTitle
            binding.incognito.visibility = View.VISIBLE
        } else {
            binding.mediaTitle.text = media.userPreferredName
        }
        binding.mediaTitle.setOnLongClickListener {
            copyToClipboard(media.userPreferredName)
            true
        }
        binding.mediaTitleCollapse.text = media.userPreferredName
        binding.mediaTitleCollapse.setOnLongClickListener {
            copyToClipboard(media.userPreferredName)
            true
        }
        binding.mediaStatus.text = media.status ?: ""

        // Fav Button
        val favButton =
                if (Anilist.userid != null) {
                    if (media.isFav)
                            binding.mediaFav.setImageDrawable(
                                    AppCompatResources.getDrawable(
                                            this,
                                            R.drawable.ic_round_favorite_24
                                    )
                            )

                    PopImageButton(
                            scope,
                            binding.mediaFav,
                            R.drawable.ic_round_favorite_24,
                            R.drawable.ic_round_favorite_outline_24,
                            R.color.bg_opp,
                            R.color.violet_400,
                            media.isFav
                    ) {
                        media.isFav = it
                        Anilist.mutation.toggleFav(media.anime != null, media.id)
                        Refresh.all()
                    }
                } else {
                    binding.mediaFav.visibility = View.GONE
                    null
                }

        // Share Button
        binding.mediaShare.setOnClickListener { shareMediaLinks(media) }

        // Continue on another device (media only, no progress). Hidden for extension-only
        // media (id < 0) that can't be re-fetched elsewhere.
        binding.mediaHandoff.isVisible = media.id >= 0
        binding.mediaHandoff.setOnClickListener {
            lifecycleScope.launch {
                // Attach the matched extension entry (if the source tab has loaded one) so the
                // receiver loads the chapter/episode list directly instead of re-searching.
                val sourceMedia = withContext(Dispatchers.IO) {
                    runCatching {
                        val sources = if (media.anime != null) model.watchSources
                        else model.mangaReadSources
                        sources?.get(media.selected?.sourceIndex ?: 0)
                            ?.loadSavedShowResponse(media.id)
                    }.getOrNull()
                }
                HandoffBottomSheet.send(
                    HandoffPayload.mediaOnly(media, model.loadSelectedSourceName(media.id), sourceMedia)
                ).show(supportFragmentManager, "handoff")
            }
        }

        // Extension function to convert dp to px
        fun Int.dpToPx(): Int {
            return (this * resources.displayMetrics.density).toInt()
        }

        fun showLanguageDropdown(media: Media) {
            lifecycleScope.launch(Dispatchers.IO) {
                try {
                    val malMode = PrefManager.getVal<String>(PrefName.MalSyncCheckMode) ?: "both"
                    if (!PrefManager.getVal<Boolean>(PrefName.MalSyncInfoEnabled) || malMode == "manga") {
                        return@launch
                    }

                    val availableLanguagesWithEpisodes =
                            ani.dantotsu.connections.malsync.MalSyncApi
                                    .getAvailableLanguagesWithEpisodes(media.idMAL!!)

                    withContext(Dispatchers.Main) {
                        if (availableLanguagesWithEpisodes.isNotEmpty()) {
                            val languageOptions =
                                    ani.dantotsu.connections.malsync.LanguageMapper
                                            .mapLanguagesWithEpisodes(
                                                    availableLanguagesWithEpisodes
                                            )

                            // Sort languages: English (Dub) first, then English (Sub), then the
                            // rest
                            val sortedLanguageOptions =
                                    languageOptions.sortedWith(
                                            compareBy { option ->
                                                when (option.id) {
                                                    "en/dub" -> 0 // English (Dub) first
                                                    "en/sub" -> 1 // English (Sub) second
                                                    else -> 2 // Everything else
                                                }
                                            }
                                    )

                            // Create ListPopupWindow with custom adapter to show icons
                            val listPopup =
                                    androidx.appcompat.widget.ListPopupWindow(
                                            this@MediaDetailsActivity
                                    )
                            listPopup.anchorView = binding.mediaLanguageButton

                            // Use the existing LanguageAdapter which already supports icons
                            val adapter =
                                    ani.dantotsu.connections.malsync.LanguageAdapter(
                                            this@MediaDetailsActivity,
                                            sortedLanguageOptions,
                                            isForListPopup = true // Show episode counts in popup
                                    )
                            listPopup.setAdapter(adapter)

                            // Set proper width to show content
                            listPopup.width =
                                    (300 * resources.displayMetrics.density).toInt() // 300dp

                            // Force dropdown to always appear below the button
                            listPopup.isModal = true

                            // CRITICAL: Set inputMethodMode to NOT_NEEDED to prevent automatic
                            // repositioning
                            listPopup.inputMethodMode =
                                    androidx.appcompat.widget.ListPopupWindow
                                            .INPUT_METHOD_NOT_NEEDED

                            // Wait for anchor to be measured, then show dropdown
                            binding.mediaLanguageButton.post {
                                // Get anchor location on screen after it's been measured
                                val location = IntArray(2)
                                binding.mediaLanguageButton.getLocationOnScreen(location)
                                val anchorY = location[1]
                                val anchorHeight = binding.mediaLanguageButton.height

                                // Calculate available space below the anchor
                                val displayMetrics = resources.displayMetrics
                                val screenHeight = displayMetrics.heightPixels
                                val spaceBelow = screenHeight - (anchorY + anchorHeight)

                                // Add small margin for visual spacing
                                val margin = 4.dpToPx()

                                // Set height based on available space
                                if (spaceBelow < 400.dpToPx()) {
                                    listPopup.height = spaceBelow - margin * 2
                                } else {
                                    listPopup.height = ViewGroup.LayoutParams.WRAP_CONTENT
                                }

                                // Set vertical offset to appear just below the button
                                listPopup.verticalOffset = margin

                                // Use NO flags for gravity - this prevents automatic positioning
                                // and forces it to use our explicit offset
                                listPopup.setDropDownGravity(android.view.Gravity.NO_GRAVITY)

                                // Show the popup - it will now appear below the anchor
                                try {
                                    listPopup.show()
                                } catch (e: Exception) {
                                    // Handle case where show fails
                                    e.printStackTrace()
                                }
                            }

                            listPopup.setOnItemClickListener { _, _, position, _ ->
                                val selectedOption = sortedLanguageOptions[position]
                                ani.dantotsu.connections.malsync.MalSyncLanguageHelper
                                        .setPreferredLanguage(media.id, selectedOption.id)
                                listPopup.dismiss()

                                // Refresh MALSync data with new language
                                lifecycleScope.launch(Dispatchers.IO) {
                                    try {
                                        val malSyncResult =
                                                ani.dantotsu.connections.malsync.MalSyncApi
                                                        .getLastEpisode(
                                                                media.id,
                                                                media.idMAL,
                                                                selectedOption.id
                                                        )
                                        if (malSyncResult != null && malSyncResult.lastEp != null) {
                                            val lastEpisode = malSyncResult.lastEp.total
                                            val userProgress = media.userProgress ?: 0
                                            val anilistTotal = media.anime!!.totalEpisodes
                                            val languageOption =
                                                    ani.dantotsu.connections.malsync.LanguageMapper
                                                            .mapLanguage(malSyncResult.id)

                                            val shouldShowLastEp =
                                                    when {
                                                        lastEpisode < userProgress -> false
                                                        anilistTotal != null &&
                                                                lastEpisode == anilistTotal -> false
                                                        anilistTotal != null &&
                                                                lastEpisode < anilistTotal -> true
                                                        else -> anilistTotal == null
                                                    }

                                            withContext(Dispatchers.Main) {
                                                val updatedText =
                                                        SpannableStringBuilder().apply {
                                                            val white =
                                                                    this@MediaDetailsActivity
                                                                            .getThemeColor(
                                                                                    com.google
                                                                                            .android
                                                                                            .material
                                                                                            .R
                                                                                            .attr
                                                                                            .colorOnBackground
                                                                            )
                                                            if (media.userStatus != null) {
                                                                append(
                                                                        getString(
                                                                                R.string.watched_num
                                                                        )
                                                                )
                                                                val colorSecondary =
                                                                        getThemeColor(
                                                                                com.google
                                                                                        .android
                                                                                        .material
                                                                                        .R
                                                                                        .attr
                                                                                        .colorSecondary
                                                                        )
                                                                bold {
                                                                    color(colorSecondary) {
                                                                        append(
                                                                                "${media.userProgress}"
                                                                        )
                                                                    }
                                                                }
                                                                append(
                                                                        getString(
                                                                                R.string
                                                                                        .episodes_out_of
                                                                        )
                                                                )
                                                            } else {
                                                                append(
                                                                        getString(
                                                                                R.string
                                                                                        .episodes_total_of
                                                                        )
                                                                )
                                                            }

                                                            if (shouldShowLastEp) {
                                                                bold {
                                                                    color(white) {
                                                                        append("$lastEpisode")
                                                                    }
                                                                }
                                                                append(" / ")
                                                            }

                                                            bold {
                                                                color(white) {
                                                                    append(
                                                                            "${anilistTotal ?: "??"}"
                                                                    )
                                                                }
                                                            }
                                                        }
                                                binding.mediaTotal.text = updatedText
                                                binding.mediaTotal.addProgressChevron()

                                                // Update button with new language directly
                                                val newLangCodeUpper =
                                                        if (malSyncResult.lang.isNotBlank()) {
                                                            malSyncResult.lang.uppercase()
                                                        } else {
                                                            languageOption
                                                                    .id
                                                                    .split("/")
                                                                    .firstOrNull()
                                                                    ?.uppercase()
                                                                    ?: "EN"
                                                        }
                                                binding.mediaLanguageButton.text = newLangCodeUpper
                                                val newIconDrawable =
                                                        ContextCompat.getDrawable(
                                                                this@MediaDetailsActivity,
                                                                languageOption.iconRes
                                                        )
                                                newIconDrawable?.setTint(
                                                        getThemeColor(
                                                                com.google
                                                                        .android
                                                                        .material
                                                                        .R
                                                                        .attr
                                                                        .colorOnSurface
                                                        )
                                                )
                                                binding.mediaLanguageButton
                                                        .setCompoundDrawablesWithIntrinsicBounds(
                                                                newIconDrawable,
                                                                null,
                                                                null,
                                                                null
                                                        )
                                            }
                                        }
                                    } catch (e: Exception) {
                                        ani.dantotsu.util.Logger.log(
                                                "Error refreshing MALSync data: ${e.message}"
                                        )
                                    }
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    ani.dantotsu.util.Logger.log("Error fetching available languages: ${e.message}")
                }
            }
        }

        @SuppressLint("ResourceType")
        fun setupLanguageButton(
                media: Media,
                currentLanguageOption: ani.dantotsu.connections.malsync.LanguageOption,
                langCode: String
        ) {
            val langCodeUpper =
                    if (langCode.isNotBlank()) {
                        langCode.uppercase()
                    } else {
                        currentLanguageOption.id.split("/").firstOrNull()?.uppercase() ?: "EN"
                    }

            // Set button text (just the language code)
            binding.mediaLanguageButton.text = langCodeUpper

            // Set icon as compound drawable (left side)
            val iconDrawable =
                    ContextCompat.getDrawable(
                            this@MediaDetailsActivity,
                            currentLanguageOption.iconRes
                    )
            iconDrawable?.setTint(getThemeColor(com.google.android.material.R.attr.colorOnSurface))
            binding.mediaLanguageButton.setCompoundDrawablesWithIntrinsicBounds(
                    iconDrawable, // left
                    null, // top
                    null, // right
                    null // bottom
            )

            // Set padding between icon and text
            binding.mediaLanguageButton.compoundDrawablePadding = 4.dpToPx()

            binding.mediaLanguageButton.visibility = View.VISIBLE

            // Setup dropdown on click
            binding.mediaLanguageButton.setOnClickListener {
                if (media.idMAL != null) {
                    showLanguageDropdown(media)
                }
            }
        }

        @SuppressLint("ResourceType")
        fun total() {
            val text =
                    SpannableStringBuilder().apply {
                        val white =
                                this@MediaDetailsActivity.getThemeColor(
                                        com.google.android.material.R.attr.colorOnBackground
                                )
                        if (media.userStatus != null) {
                            append(
                                    if (media.anime != null) getString(R.string.watched_num)
                                    else getString(R.string.read_num)
                            )
                            val colorSecondary =
                                    getThemeColor(com.google.android.material.R.attr.colorSecondary)
                            bold { color(colorSecondary) { append("${media.userProgress}") } }
                            append(
                                    if (media.anime != null) getString(R.string.episodes_out_of)
                                    else getString(R.string.chapters_out_of)
                            )
                        } else {
                            append(
                                    if (media.anime != null) getString(R.string.episodes_total_of)
                                    else getString(R.string.chapters_total_of)
                            )
                        }
                        if (media.anime != null) {
                            if (media.anime!!.displayReleaseProgress != null) {
                                bold {
                                    color(white) { append("${media.anime!!.displayReleaseProgress}") }
                                }
                                append(" / ")
                            }
                            bold {
                                color(white) { append("${media.anime!!.totalEpisodes ?: "??"}") }
                            }
                        } else {
                            // For manga, initially show just total chapters
                            bold {
                                color(white) { append("${media.manga!!.totalChapters ?: "??"}") }
                            }
                        }
                    }
            binding.mediaTotal.text = text
            binding.mediaTotal.addProgressChevron()

            // Fetch MALSync data for anime to show latest available episode (replaces
            // nextAiringEpisode display)
            // Only show for anime with MAL ID and not COMPLETED status
                val malModeForAnime = PrefManager.getVal<String>(PrefName.MalSyncCheckMode) ?: "both"
                if (media.anime != null &&
                    media.idMAL != null &&
                    isOnline(this) &&
                    media.userStatus != "COMPLETED" &&
                    PrefManager.getVal<Boolean>(PrefName.MalSyncInfoEnabled) &&
                    malModeForAnime != "manga"
                ) {
                lifecycleScope.launch(Dispatchers.IO) {
                    try {
                        val preferredLanguage =
                                ani.dantotsu.connections.malsync.MalSyncLanguageHelper
                                        .getPreferredLanguage(media.id)
                        val malSyncResult =
                                ani.dantotsu.connections.malsync.MalSyncApi.getLastEpisode(
                                        media.id,
                                        media.idMAL,
                                        preferredLanguage
                                )

                        if (malSyncResult != null && malSyncResult.lastEp != null) {
                            // Kept for the sources sheet, which shows it even when it is ignored.
                            liveMalSync = malSyncResult.lastEp.total to malSyncResult.source
                            ani.dantotsu.connections.ReleaseSourceAnswers.record(
                                ani.dantotsu.connections.ReleaseSourceIgnores.Provider.MALSYNC,
                                ani.dantotsu.connections.ReleaseSourceIgnores.anilist(media.id),
                                malSyncResult.lastEp.total, malSyncResult.source,
                            )
                            if (ani.dantotsu.connections.ReleaseSourceIgnores.isIgnored(
                                    ani.dantotsu.connections.ReleaseSourceIgnores.Provider.MALSYNC, ani.dantotsu.connections.ReleaseSourceIgnores.anilist(media.id))
                            ) return@launch
                            val lastEpisode = malSyncResult.lastEp.total
                            val userProgress = media.userProgress ?: 0
                            val anilistTotal = media.anime!!.totalEpisodes
                            val languageOption =
                                    ani.dantotsu.connections.malsync.LanguageMapper.mapLanguage(
                                            malSyncResult.id
                                    )

                            // Determine if we should show lastEp number
                            val shouldShowLastEp =
                                    when {
                                        lastEpisode < userProgress -> false
                                        anilistTotal != null && lastEpisode == anilistTotal -> false
                                        anilistTotal != null && lastEpisode < anilistTotal -> true
                                        else -> anilistTotal == null // Show if no AniList total
                                    }


                            withContext(Dispatchers.Main) {
                                // Update episode count display to show MALSync data
                                // Language info shown in button, not inline
                                val updatedText =
                                        SpannableStringBuilder().apply {
                                            val white =
                                                    this@MediaDetailsActivity.getThemeColor(
                                                            com.google
                                                                    .android
                                                                    .material
                                                                    .R
                                                                    .attr
                                                                    .colorOnBackground
                                                    )
                                            if (media.userStatus != null) {
                                                append(getString(R.string.watched_num))
                                                val colorSecondary =
                                                        getThemeColor(
                                                                com.google
                                                                        .android
                                                                        .material
                                                                        .R
                                                                        .attr
                                                                        .colorSecondary
                                                        )
                                                bold {
                                                    color(colorSecondary) {
                                                        append("${media.userProgress}")
                                                    }
                                                }
                                                append(getString(R.string.episodes_out_of))
                                            } else {
                                                append(getString(R.string.episodes_total_of))
                                            }

                                            // Show lastEp only if conditions are met
                                            if (shouldShowLastEp) {
                                                bold { color(white) { append("$lastEpisode") } }
                                                append(" / ")
                                            }

                                            bold {
                                                color(white) { append("${anilistTotal ?: "??"}") }
                                            }
                                        }
                                binding.mediaTotal.text = updatedText
                                binding.mediaTotal.addProgressChevron()

                                // Show language button with icon and lang code
                                setupLanguageButton(media, languageOption, malSyncResult.lang)
                            }
                        }
                    } catch (e: Exception) {
                        ani.dantotsu.util.Logger.log(
                                "Error fetching MalSync anime data: ${e.message}"
                        )
                    }
                }
            }

            // Manga: the newest chapter is the highest any believed source reports — the unread
            // row or notification that opened the page (else the last checks' caches), then
            // MALSync and Comick asked live. On a tie the one already known keeps its source, so a
            // site mirroring the same chapter doesn't relabel it. Ignored sources
            // ([ReleaseSourceIgnores]) are left out throughout.
            if (media.manga != null) {
                val ignores = ani.dantotsu.connections.ReleaseSourceIgnores
                val target = ignores.anilist(media.id)
                // What the opener passed doesn't say which source it came from, so with one ignored
                // it can't be believed. The caches below hold the same answers, without the ignored.
                val anyIgnored = ignores.isIgnored(ani.dantotsu.connections.ReleaseSourceIgnores.Provider.MALSYNC, target) ||
                    ignores.isIgnored(ani.dantotsu.connections.ReleaseSourceIgnores.Provider.COMICK, target)
                val passedSource = intent.getStringExtra("source")?.takeIf { it.isNotBlank() && !anyIgnored }
                val passedLastChapter = if (anyIgnored) -1 else intent.getIntExtra("lastChapter", -1)
                val candidates = mutableListOf<Pair<Int, String?>>()
                // MALSync passing on what it read on Comick gives way to Comick's own answer, when
                // there is one: asked directly, it has the chapter as Comick numbers it now and the
                // group that uploaded it, where MALSync's copy can lag behind.
                val comickProvider = ani.dantotsu.connections.ReleaseSourceIgnores.Provider.COMICK
                val comickAnswer: Pair<Int, String?>? = if (ignores.isIgnored(comickProvider, target)) null
                else liveComick ?: ani.dantotsu.connections.ReleaseSourceAnswers.get(comickProvider, target)
                    ?.let { it.latest to (it.source ?: "Comick") }
                // What the unread cache said for each, dropped once that provider answers live on
                // this visit: the sources sheet shows the live answers, and the line must name the
                // same source as the sheet (a stale cached 48 · MangaDex beat a live 48 · Alpha Manga).
                var cachedMalSync: Pair<Int, String?>? = null
                var cachedComickCandidate: Pair<Int, String?>? = null
                fun addMalSync(answer: Pair<Int, String?>): Pair<Int, String?> {
                    val viaComick = answer.second?.trim()?.equals("comick", ignoreCase = true) == true
                    val added = if (viaComick && comickAnswer != null) comickAnswer else answer
                    if (added !in candidates) candidates += added
                    return added
                }
                if (passedLastChapter > 0) {
                    candidates += passedLastChapter to passedSource
                } else if (passedSource == null) {
                    val cache = ani.dantotsu.notifications.unread.UnreadCache
                    cachedMalSync = cache.cachedInfo()[media.id]
                        ?.let { addMalSync(it.lastChapter to it.source.takeIf { s -> s.isNotBlank() }) }
                    cachedComickCandidate = cache.cachedComick()
                        .filter { (it.anilistMedia?.id ?: it.anilistId) == media.id }
                        .maxByOrNull { it.latestChapter }
                        ?.let { (it.latestChapter to it.source).also { c -> candidates += c } }
                }
                liveComick?.takeUnless { ignores.isIgnored(ani.dantotsu.connections.ReleaseSourceIgnores.Provider.COMICK, target) }
                    ?.let { live ->
                        cachedComickCandidate?.let { candidates.remove(it) }
                        if (live !in candidates) candidates += live
                    }

                fun renderLatest() {
                    val userProgress = media.userProgress ?: 0
                    // On a tie, the later candidate: live answers are added after cached ones.
                    var best: Pair<Int, String?>? = null
                    candidates.forEach { if (best == null || it.first >= best!!.first) best = it }
                    // Split chapters, Comick's: where the account is in one (45.1 while AniList
                    // counts 45) and a newer part out at the newest whole number (45.2). Live from
                    // this visit, else the last unread check's.
                    fun wholeOf(label: String?) = label?.toDoubleOrNull()?.let { kotlin.math.floor(it).toInt() }
                    val comickIgnored = ignores.isIgnored(comickProvider, target)
                    val cachedComick = if (comickIgnored) null
                    else ani.dantotsu.notifications.unread.UnreadCache.cachedComick()
                        .filter { (it.anilistMedia?.id ?: it.anilistId) == media.id }
                        .maxByOrNull { it.latestChapter }
                    // Also what was read here since, which Comick's answers can lag behind.
                    val progressSplit = ani.dantotsu.notifications.unread.SplitProgress
                        .label(media.id, userProgress, liveComickProgressSplit)
                        ?.takeIf { media.userStatus != null }
                    // Comick's newest as it numbers it: live, else the unread check's split, else its
                    // last answer. Past another source's whole number of the same chapter (37.1 over
                    // MALSync's 37), so Comick is the newest then, and the source named below.
                    val comickAnswered = if (comickIgnored) null
                    else ani.dantotsu.connections.ReleaseSourceAnswers.get(comickProvider, target)
                    val latestSplit = (if (liveComick != null) liveComickLatestSplit else
                        cachedComick?.latestLabel ?: comickAnswered?.exact)
                        ?.takeIf { !comickIgnored && wholeOf(it) == best?.first }
                    val splitSource = latestSplit?.let {
                        liveComick?.second ?: cachedComick?.source?.takeIf { cachedComick.latestChapter == best?.first }
                            ?: comickAnswered?.source ?: getString(R.string.release_source_comick)
                    }
                    val latest = best?.first?.takeIf {
                        it > userProgress || (latestSplit != null && it == userProgress &&
                            latestSplit.toDouble() > (progressSplit?.toDouble() ?: userProgress.toDouble()))
                    }
                    val white = getThemeColor(com.google.android.material.R.attr.colorOnBackground)
                    val colorSecondary = getThemeColor(com.google.android.material.R.attr.colorSecondary)
                    binding.mediaTotal.text = SpannableStringBuilder().apply {
                        if (media.userStatus != null) {
                            append(getString(R.string.read_num))
                            bold { color(colorSecondary) { append("${media.userProgress}") } }
                            // "Read 45 (45.1)": AniList's count, then the part Comick has read to.
                            progressSplit?.let { bold { color(colorSecondary) { append(" ($it)") } } }
                            append(getString(R.string.chapters_out_of))
                        } else {
                            append(getString(R.string.chapters_total_of))
                        }
                        // The latest released chapter, like nextAiringEpisode for anime — only while
                        // there is something left to read.
                        if (latest != null) {
                            bold { color(white) { append(latestSplit ?: "$latest") } }
                            append(" / ")
                        }
                        bold { color(white) { append("${media.manga!!.totalChapters ?: "??"}") } }
                    }
                    binding.mediaTotal.addProgressChevron()
                    // Where to read it, while there is something unread; otherwise only the source
                    // the page was explicitly opened for.
                    val source = if (latest != null) {
                        splitSource ?: best?.second ?: getString(R.string.notification_unknown_source)
                    } else passedSource
                    binding.mediaUnreadSource?.isVisible = source != null
                    if (source != null) {
                        binding.mediaUnreadSource?.text =
                            getString(R.string.notification_source_subtext, source)
                    }
                }
                renderLatest()

                val malMode = PrefManager.getVal<String>(PrefName.MalSyncCheckMode) ?: "both"
                val known = liveMalSync
                if (known != null) {
                    // Already asked on this visit: a redraw (a list edit, a source toggled in the
                    // sheet) doesn't ask again.
                    if (!ignores.isIgnored(ani.dantotsu.connections.ReleaseSourceIgnores.Provider.MALSYNC, target)) {
                        cachedMalSync?.let { candidates.remove(it) }
                        addMalSync(known)
                        renderLatest()
                    }
                } else if (!malSyncAsking && isOnline(this) && media.userStatus != "COMPLETED" &&
                    PrefManager.getVal<Boolean>(PrefName.MalSyncInfoEnabled) && malMode != "anime"
                ) {
                    malSyncAsking = true
                    lifecycleScope.launch(Dispatchers.IO) {
                        try {
                            val result = ani.dantotsu.connections.malsync.MalSyncApi
                                .getLastChapter(media.id, media.idMAL)
                            val lastEp = result?.lastEp ?: return@launch
                            liveMalSync = lastEp.total to result.source.takeIf { it.isNotBlank() }
                            ani.dantotsu.connections.ReleaseSourceAnswers.record(
                                ani.dantotsu.connections.ReleaseSourceIgnores.Provider.MALSYNC, target, lastEp.total, result.source,
                            )
                            if (ignores.isIgnored(ani.dantotsu.connections.ReleaseSourceIgnores.Provider.MALSYNC, target)) return@launch
                            // Redrawn from scratch, not from this call's candidates: a source may
                            // have been ignored while MALSync was being asked.
                            withContext(Dispatchers.Main) {
                                if (!isDestroyed) total()
                            }
                        } catch (e: Exception) {
                            ani.dantotsu.util.Logger.log("MediaDetails: MalSync API error: ${e.message}")
                        } finally {
                            malSyncAsking = false
                        }
                    }
                }
            }
        }

        // Comick's newest chapter, asked as soon as the series' Comick entry is known, for the
        // progress line (unless ignored) and the sources sheet — and again when a group is
        // ignored or believed again there, as the newest may then be another upload.
        fun askComick(slug: String) {
            comickAsked = true
            lifecycleScope.launch(Dispatchers.IO) {
                val comic = runCatching {
                    ani.dantotsu.connections.comick.ComickApi.getComicDetails(slug)?.comic
                }.getOrNull() ?: return@launch
                liveComickHid = comic.hid
                // A hand pick Comick now links to this media itself is an automatic match.
                ani.dantotsu.connections.comick.ComickMatches.retireIfLinked(slug, comic.links)
                val target = ani.dantotsu.connections.ReleaseSourceIgnores.anilist(media.id)
                // Where the account is in a split chapter ("45.1" where AniList counts 45), for the
                // progress line. Only Comick knows; the trackers keep whole numbers.
                val progressSplit = if (!ani.dantotsu.connections.comick.Comick.getSavedToken()) null else runCatching {
                    (comic.hid?.let { ani.dantotsu.connections.comick.Comick.getEntry(it) }
                        as? ani.dantotsu.connections.comick.Comick.EntryLookup.Followed)
                        ?.entry?.progress?.number?.trim()
                        ?.takeIf { n -> n.toDoubleOrNull()?.let { it % 1.0 != 0.0 } == true }
                }.getOrNull()
                // Kept for the chapter list too, which reads where a split chapter is at from there.
                ani.dantotsu.notifications.unread.SplitProgress.record(media.id, progressSplit)
                // With its uploader, as the Comick tab shows it.
                val latest = comickLatestExactFor(comic.hid, comic.last_chapter, target)
                if (latest == null) {
                    if (progressSplit != null) withContext(Dispatchers.Main) {
                        if (isDestroyed) return@withContext
                        liveComickProgressSplit = progressSplit
                        total()
                    }
                    return@launch
                }
                val last = latest.whole
                val group = latest.group
                ani.dantotsu.connections.ReleaseSourceAnswers.record(
                    ani.dantotsu.connections.ReleaseSourceIgnores.Provider.COMICK, target, last, group, latest.exact,
                )
                withContext(Dispatchers.Main) {
                    if (isDestroyed) return@withContext
                    liveComickProgressSplit = progressSplit
                    liveComickLatestSplit = latest.splitLabel
                    liveComick = last to (group ?: getString(R.string.release_source_no_group))
                    if (!ani.dantotsu.connections.ReleaseSourceIgnores.isIgnored(ani.dantotsu.connections.ReleaseSourceIgnores.Provider.COMICK, target)) {
                        total()
                    }
                }
            }
        }
        if (media.manga != null) {
            model.comickSlug.observe(this) { slug ->
                if (slug.isNullOrBlank() || comickAsked || !isOnline(this)) return@observe
                askComick(slug)
            }
        }

        // Tapping the progress line lists where its newest chapter comes from, to ignore one
        // that is wrong for this series.
        binding.mediaProgressTap.setOnClickListener {
            val target = ani.dantotsu.connections.ReleaseSourceIgnores.anilist(media.id)
            val anime = media.anime != null
            // Live from this visit, else the last check's answer (caught up or not), else the
            // unread cache from before answers were kept.
            val malSync = liveMalSync
                ?: ani.dantotsu.connections.ReleaseSourceAnswers.get(ani.dantotsu.connections.ReleaseSourceIgnores.Provider.MALSYNC, target)
                    ?.let { it.latest to it.source }
                ?: ani.dantotsu.notifications.unread.UnreadCache.rawInfo()[media.id]
                    ?.let { it.lastChapter to it.source }
            val rows = mutableListOf(
                ReleaseSourcesSheet.Row(ani.dantotsu.connections.ReleaseSourceIgnores.Provider.MALSYNC, malSync?.first, malSync?.second)
            )
            if (!anime) {
                // What a group ignored here uploaded isn't Comick's answer any more.
                val ignores = ani.dantotsu.connections.ReleaseSourceIgnores
                val groups = ignores.comickGroups(target)
                val comick = ani.dantotsu.notifications.unread.UnreadCache.rawComick()
                    .filter { (it.anilistMedia?.id ?: it.anilistId) == media.id }
                    .filterNot { ignores.isChapterIgnored(ignores.groupsOf(it.source), groups) }
                    .maxByOrNull { it.latestChapter }
                val answer = ani.dantotsu.connections.ReleaseSourceAnswers.get(ani.dantotsu.connections.ReleaseSourceIgnores.Provider.COMICK, target)
                    ?.takeUnless { ignores.isChapterIgnored(ignores.groupsOf(it.source), groups) }
                val live = liveComick
                rows += if (live != null && live.first >= maxOf(comick?.latestChapter ?: 0, answer?.latest ?: 0)) {
                    ReleaseSourcesSheet.Row(ani.dantotsu.connections.ReleaseSourceIgnores.Provider.COMICK, live.first, live.second, liveComickLatestSplit)
                } else if (comick != null && comick.latestChapter >= (answer?.latest ?: 0)) {
                    // A split newest part (37.1) as Comick numbers it: the cached entry keeps it only
                    // for one the account is reading in parts, the last answer otherwise.
                    val label = comick.latestLabel
                        ?: answer?.exact?.takeIf { answer.latest == comick.latestChapter }
                    ReleaseSourcesSheet.Row(ani.dantotsu.connections.ReleaseSourceIgnores.Provider.COMICK, comick.latestChapter, comick.source, label)
                } else {
                    ReleaseSourcesSheet.Row(ani.dantotsu.connections.ReleaseSourceIgnores.Provider.COMICK, answer?.latest, answer?.source, answer?.exact)
                }
            }
            val series = ani.dantotsu.connections.ReleaseSourceIgnores.Series(target, media.userPreferredName, media.cover)
            var groupsBefore = ani.dantotsu.connections.ReleaseSourceIgnores.comickGroups(target)
            val comickHid = liveComickHid ?: ani.dantotsu.notifications.unread.UnreadCache.rawComick()
                .firstOrNull { (it.anilistMedia?.id ?: it.anilistId) == media.id }?.hid
            ReleaseSourcesSheet.show(this, series, anime, rows, comickHid.takeIf { !anime }) {
                // What the unread row passed in may have come from the source just changed.
                intent.removeExtra("lastChapter")
                intent.removeExtra("source")
                binding.mediaUnreadSource?.visibility = View.GONE
                val groupsNow = ani.dantotsu.connections.ReleaseSourceIgnores.comickGroups(target)
                if (groupsNow != groupsBefore) {
                    groupsBefore = groupsNow
                    liveComick = null
                    model.comickSlug.value?.takeIf { it.isNotBlank() }?.let(::askComick)
                }
                total()
            }
        }

        fun progress() {
            val statuses: Array<String> = resources.getStringArray(R.array.status)
            val statusStrings =
                    if (media.manga == null) resources.getStringArray(R.array.status_anime)
                    else resources.getStringArray(R.array.status_manga)
            val userStatus =
                    if (media.userStatus != null) statusStrings[statuses.indexOf(media.userStatus)]
                    else statusStrings[0]

            if (media.userStatus != null) {
                binding.mediaTotal.visibility = View.VISIBLE
                binding.mediaAddToList.text = userStatus
            } else {
                binding.mediaAddToList.setText(R.string.add_list)
            }
            total()
            binding.mediaAddToList.setOnClickListener {
                if (Anilist.userid != null) {
                    if (supportFragmentManager.findFragmentByTag("dialog") == null)
                            MediaListDialogFragment().show(supportFragmentManager, "dialog")
                } else snackString(getString(R.string.please_login_anilist))
            }
            binding.mediaAddToList.setOnLongClickListener {
                PrefManager.setCustomVal(
                        "${media.id}_progressDialog",
                        true,
                )
                snackString(getString(R.string.auto_update_reset))
                true
            }
        }
        progress()

        supportFragmentManager.addFragmentOnAttachListener { _, fragment ->
            if (fragment != null) {
                media = fragment as? Media ?: media
                scope.launch { if (media.isFav != favButton?.clicked) favButton?.clicked() }

                binding.mediaCover.setOnClickListener { openLinkInBrowser(media.shareLink) }
                // Fragment attach can fire from inside the ViewPager2 RecyclerView's layout
                // pass, and progress() mutates mediaAddToList's text — triggering a
                // "requestLayout() improperly called ... during layout" warning. Defer to
                // the next frame so the mutation happens outside that pass.
                binding.mediaAddToList.post { progress() }
            }
        }
        adult = media.isAdult
        val mediaType = when {
            media.anime != null -> SupportedMedia.ANIME
            media.format == "NOVEL" -> SupportedMedia.NOVEL
            else -> SupportedMedia.MANGA
        }
        if (media.anime != null || media.manga != null) {
            val commentId = intent.getIntExtra("commentId", -1)
            viewPager.adapter = MediaPagerAdapter(this, pageWindows) {
                pageFragment(it, mediaType, media, commentId)
            }
            if (media.anime == null) anime = false
            panes.setUp { listFragment(mediaType) }
        }
        val comment = PrefManager.getVal<Int>(PrefName.CommentsEnabled) == 2
        selected = media.selected!!.window.coerceIn(0, if (comment) 2 else 3)
        binding.mediaTitle.translationX = -screenWidth

        val infoTab = navBar.createTab(R.drawable.ic_round_info_24, R.string.info, R.id.info)
        val watchTab =
                if (anime) {
                    navBar.createTab(
                            R.drawable.ic_round_movie_filter_24,
                            R.string.watch,
                            R.id.watch
                    )
                } else if (media.format == "NOVEL") {
                    navBar.createTab(R.drawable.ic_round_book_24, R.string.read, R.id.read)
                } else {
                    navBar.createTab(
                            R.drawable.ic_round_import_contacts_24,
                            R.string.read,
                            R.id.read
                    )
                }
        val commentTab =
                navBar.createTab(R.drawable.ic_round_forum_outline_24, R.string.comments, R.id.comment)
        navBar.addTab(infoTab)
        tabWindows.add(0)
        // Two panes keep the list on screen, so it needs no tab.
        if (!panes.twoPane) {
            navBar.addTab(watchTab)
            tabWindows.add(1)
        }
        // Comments need the network, so drop the tab entirely when offline.
        val offlineMode = isDownload || !isOnline(this)
        if (PrefManager.getVal<Int>(PrefName.CommentsEnabled) == 1 && !offlineMode) {
            navBar.addTab(commentTab)
            tabWindows.add(2)
        }
        if (offlineMode) selected = selected.coerceIn(0, 1)
        if (model.continueMedia == null && media.cameFromContinue) {
            model.continueMedia = PrefManager.getVal(PrefName.ContinueMedia)
            selected = 1
        }
        if (intent.getStringExtra("FRAGMENT_TO_LOAD") != null) selected = 2
        // A queue pick always opens on Info, where its "why" is — whatever tab the last one was on.
        if (discoverSource != null) selected = 0
        // A preview is of an info tab, wherever this title was last left.
        if (intent.hasExtra(InfoTabPreview.EXTRA_TAB)) selected = 0
        if (panes.twoPane && selected == MediaWindow.LIST) selected = MediaWindow.INFO
        val page = pageWindows.indexOf(selected).coerceAtLeast(0)
        if (viewPager.currentItem != page)
                viewPager.post { viewPager.jumpTo(page) }
        binding.commentBox.commentInputLayout.isVisible = selected == 2
        navBar.selectTabAt(tabWindows.indexOf(selected).coerceAtLeast(0))
        // Info alone: a bar with one tab is just noise.
        if (navBar.tabCount < 2) hideNavBar()
        navBar.setOnTabSelectListener(
                object : AnimatedBottomBar.OnTabSelectListener {
                    override fun onTabSelected(
                            lastIndex: Int,
                            lastTab: AnimatedBottomBar.Tab?,
                            newIndex: Int,
                            newTab: AnimatedBottomBar.Tab
                    ) {
                        selected = tabWindows[newIndex]
                        binding.commentBox.commentInputLayout.isVisible = selected == 2
                        viewPager.setCurrentItem(pageWindows.indexOf(selected), false)
                        queueSheet?.let {
                            it.setPageMode(queuePageMode(selected))
                            applyQueuePadding()
                        }
                        // Queue picks aren't the user's to remember a tab for.
                        if (discoverSource != null) return
                        val sel = model.loadSelected(media, isDownload)
                        sel.window = selected
                        model.saveSelected(media.id, sel)
                    }
                }
        )
        discoverSource?.let { setUpQueue(it, media) }

        // A progress write doesn't reload the page (a full details query per chapter): it hands over
        // the new values, AniList having accepted them, and the page redraws from those.
        Refresh.selfUpdating.add(this.hashCode())
        val alreadyPosted = Refresh.progressChanged.value?.seq
        Refresh.progressChanged.observe(this) { change ->
            // LiveData replays the last write on observe; that one predates this page.
            val changed = change.media
            if (change.seq == alreadyPosted || changed.id != media.id) return@observe
            if (changed !== media) {
                media.userProgress = changed.userProgress
                media.userVolume = changed.userVolume
                media.userStatus = changed.userStatus
                media.userStartedAt = changed.userStartedAt
            }
            model.setMedia(media)
        }

        val live = Refresh.activity.getOrPut(this.hashCode()) { MutableLiveData(true) }
        live.observe(this) {
            if (it) {
                scope.launch(Dispatchers.IO) {
                    model.loadMedia(media)
                    live.postValue(false)
                }
            }
        }

        // Observe media updates to refresh the progress display
        model.getMedia().observe(this) { updatedMedia ->
            if (updatedMedia != null) {
                media = updatedMedia
                progress()
                // Added from this page's list editor, or started from the Watch tab: the queue
                // takes that as the pick's verdict.
                if (updatedMedia.userStatus != null) queueSheet?.markOnList(updatedMedia.id.toLong())
            }
        }
    }

    // ---- Discovery queue mode ----

    /** Set when this page shows a discovery queue pick (see [DiscoverySource.queuePageIntent]). */
    private val discoverSource: DiscoverySource? by lazy {
        DiscoverySource.byId(intent.getStringExtra(DiscoverySource.EXTRA_SOURCE))
    }
    private var queueSheet: DiscoverQueueSheet? = null
    /** The pager container's own bottom padding (room for the tab bar), before the sheet adds to it. */
    private var basePagerPadding = -1
    private var sheetPagerPadding = 0

    private fun queuePageMode(tab: Int) = when (tab) {
        0 -> DiscoverQueueSheet.PageMode.INFO
        2 -> DiscoverQueueSheet.PageMode.HIDDEN
        else -> DiscoverQueueSheet.PageMode.BROWSE
    }

    private fun setUpQueue(source: DiscoverySource, media: Media) {
        val container = binding.mediaViewPagerContainer
        if (basePagerPadding < 0) basePagerPadding = container.paddingBottom
        val sheet = DiscoverQueueSheet(
            activity = this,
            source = source,
            container = binding.discoverSheetContainer,
            sheet = binding.discoverSheet,
            // Measured from where the tab bar actually sits rather than its height: the insets
            // listener grows the bar over the system navigation inset some time after layout, so
            // a height read too early leaves the sheet's last lines under it. In landscape the bar
            // is a side rail outside the sheet's layout.
            bottomChrome = {
                if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) 0
                else {
                    val bar = IntArray(2).also { navBar.getLocationInWindow(it) }[1]
                    val sheetParent = IntArray(2).also { binding.discoverSheetContainer.rootView.getLocationInWindow(it) }[1]
                    (sheetParent + binding.discoverSheetContainer.rootView.height - bar).coerceAtLeast(0)
                }
            },
            onPeekHeight = { peek ->
                sheetPagerPadding = peek
                applyQueuePadding()
            },
            showItem = { next -> replaceWithQueuePick(source, next) },
            finish = { completed ->
                setResult(if (completed) RESULT_OK else RESULT_CANCELED)
                finish()
            },
        )
        queueSheet = sheet
        // Insets and rotation resize the tab bar after this runs; the sheet follows.
        navBar.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (top != oldTop || bottom != oldBottom) sheet.applyInsets()
        }
        lifecycleScope.launch {
            val queue = source.accountId()?.let { source.load(it) } ?: return@launch
            sheet.start(
                queue,
                shownId = media.id.toLong(),
                initialState = intent.getIntExtra(EXTRA_SHEET_STATE, BottomSheetBehavior.STATE_COLLAPSED),
            )
            if (media.userStatus != null) sheet.markOnList(media.id.toLong())
        }
    }

    /** Keeps the bottom of the pages clear of the collapsed sheet, except where the sheet is hidden. */
    private fun applyQueuePadding() {
        val container = binding.mediaViewPagerContainer
        val extra = if (selected == 2) 0 else sheetPagerPadding
        container.setPadding(container.paddingLeft, container.paddingTop, container.paddingRight, basePagerPadding + extra)
    }

    /**
     * The next pick replaces this page rather than stacking on it, without an animation, keeping
     * the sheet as the user had it. The queue's result is forwarded to [DiscoverActivity], which
     * started the first page for it.
     */
    private fun replaceWithQueuePick(source: DiscoverySource, next: DiscoveryQueue.Item) {
        startActivity(
            source.queuePageIntent(this, next)
                .putExtra(EXTRA_SHEET_STATE, queueSheet?.state ?: BottomSheetBehavior.STATE_COLLAPSED)
                .addFlags(Intent.FLAG_ACTIVITY_FORWARD_RESULT)
        )
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    override fun onStop() {
        super.onStop()
        // The reader/player launched on top (or the user left): drop the handoff block.
        HandoffLoadingOverlay.hide(this)
    }

    /**
     * The chapter/episode line for the handoff loading overlay, if a number was sent. Shown
     * verbatim — the source already labels it (e.g. "Vol. 4 Ch. 20"), so we don't prefix our own.
     */
    private fun handoffSubtitle(): String? =
        intent.getStringExtra(HandoffNavigator.EXTRA_NUMBER)

    private val browsingPresence = BrowsingPresence(this)

    /** What the opt-in browsing presence shows for [media]. */
    private fun browsingPage(media: Media): BrowsingPresence.Page {
        val isAnime = media.anime != null
        // A negative id is an extension-only entry, with no AniList page to point at.
        val source = media.id.takeIf { it >= 0 }?.let {
            PresenceSources.anilist(it, isAnime, PresenceSources.noun(isAnime, media.format == "NOVEL"))
        }
        return BrowsingPresence.Page(media.userPreferredName, media.cover, source)
    }

    override fun onResume() {
        super.onResume()
        // setUpWithMedia() hasn't run yet if onResume lands while the id-only fetch in onCreate
        // is still in flight — nothing here is needed before then, since setUpWithMedia() applies
        // this same insets/immersive setup itself once it does run.
        if (!::navBar.isInitialized) return
        tabWindows.indexOf(selected).takeIf { it >= 0 }?.let { navBar.selectTabAt(it) }
        // Re-apply activity-level UI settings (immersive, insets)
        initActivity(this)

        val rootView = window.decorView.findViewById(android.R.id.content) as View
        ViewCompat.requestApplyInsets(rootView)

        // Recompute nav inset-dependent layout
        val windowInsets = ViewCompat.getRootWindowInsets(rootView)
        val navInsets = windowInsets?.getInsets(WindowInsetsCompat.Type.navigationBars())
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

        navBar.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            rightMargin = 0
            if (!isLandscape) bottomMargin = 0
        }

        // Show/hide bottom inset spacer and set viewpager bottom margin
        val showBottomInset = resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        val bottomNow = navInsets?.bottom ?: 0
        if (showBottomInset) {
            if (bottomNow > 0) {
                // System nav inset is present and navBar already expands into it,
                // so don't add an extra spacer view (avoids double background band).
                binding.mediaBottomInset.updateLayoutParams<ViewGroup.LayoutParams> {
                    height = 0
                }
                binding.mediaBottomInset.visibility = View.GONE
            } else {
                binding.mediaBottomInset.updateLayoutParams<ViewGroup.LayoutParams> {
                    height = navBarHeight
                }
                binding.mediaBottomInset.visibility = View.VISIBLE
            }
            binding.mediaViewPager.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                bottomMargin = navBarHeight
            }
        } else {
            binding.mediaBottomInset.updateLayoutParams<ViewGroup.LayoutParams> {
                height = 0
            }
            binding.mediaBottomInset.visibility = View.GONE
            binding.mediaViewPager.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                bottomMargin = 0
            }
        }

        // Re-apply immersive toggles (UI-scoped setting)
        if (!PrefManager.getVal<Boolean>(PrefName.ShowSystemBarsUI)) {
            this.hideSystemBars()
        } else {
            this.showSystemBars()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            val rootView = window.decorView.findViewById(android.R.id.content) as View
            ViewCompat.requestApplyInsets(rootView)
            if (!PrefManager.getVal<Boolean>(PrefName.ShowSystemBarsUI)) this.hideSystemBars() else this.showSystemBars()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // Same race as onResume(): nothing to reconfigure before setUpWithMedia() has run.
        if (!::navBar.isInitialized) return
        val params: ViewGroup.MarginLayoutParams =
                navBar.layoutParams as ViewGroup.MarginLayoutParams
        val showBottomInset = newConfig.orientation != Configuration.ORIENTATION_LANDSCAPE
        val rootView = window.decorView.findViewById(android.R.id.content) as View
        params.updateMargins(right = 0, bottom = 0)
        val rootInsetsNow = ViewCompat.getRootWindowInsets(rootView)
        val bottomNow = rootInsetsNow?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
        if (showBottomInset) {
            if (bottomNow > 0) {
                binding.mediaBottomInset.updateLayoutParams<ViewGroup.LayoutParams> {
                    height = 0
                }
                binding.mediaBottomInset.visibility = View.GONE
            } else {
                binding.mediaBottomInset.updateLayoutParams<ViewGroup.LayoutParams> {
                    height = navBarHeight
                }
                binding.mediaBottomInset.visibility = View.VISIBLE
            }
        } else {
            binding.mediaBottomInset.updateLayoutParams<ViewGroup.LayoutParams> {
                height = 0
            }
            binding.mediaBottomInset.visibility = View.GONE
        }
        // mediaBottomInset already set above according to current insets
    }

    

    private enum class SupportedMedia {
        ANIME,
        MANGA,
        NOVEL
    }

    // ViewPager
    private val panes by lazy { MediaPanes(this, binding) }
    private val pageWindows by lazy {
        panes.pageWindows(listOf(MediaWindow.INFO, MediaWindow.LIST, MediaWindow.COMMENTS))
    }
    /** The window each tab of [navBar] opens, in tab order. */
    private val tabWindows = mutableListOf<Int>()

    private fun hideNavBar() {
        navBar.isVisible = false
        binding.mediaViewPagerContainer.updatePadding(bottom = 0)
    }

    private fun listFragment(mediaType: SupportedMedia): Fragment = when (mediaType) {
        SupportedMedia.ANIME -> AnimeWatchFragment()
        SupportedMedia.MANGA -> MangaReadFragment()
        SupportedMedia.NOVEL -> NovelReadFragment()
    }

    private fun pageFragment(window: Int, mediaType: SupportedMedia, media: Media, commentId: Int): Fragment =
            when (window) {
                MediaWindow.LIST -> listFragment(mediaType)
                MediaWindow.COMMENTS -> {
                    val fragment = CommentsFragment()
                    val bundle = Bundle()
                    bundle.putInt("mediaId", media.id)
                    bundle.putString("mediaName", media.mainName())
                    if (commentId != -1) bundle.putInt("commentId", commentId)
                    fragment.arguments = bundle
                    fragment
                }
                else -> MediaInfoFragment()
            }

    // Collapsing UI Stuff
    private var isCollapsed = false
    private val percent = 45
    private var mMaxScrollSize = 0
    private var screenWidth: Float = 0f

    override fun onOffsetChanged(appBar: AppBarLayout, i: Int) {
        if (mMaxScrollSize == 0) mMaxScrollSize = appBar.totalScrollRange
        val percentage = abs(i) * 100 / mMaxScrollSize

        binding.mediaCover.visibility =
                if (binding.mediaCover.scaleX == 0f) View.GONE else View.VISIBLE
        val duration = (200 * (PrefManager.getVal(PrefName.AnimationSpeed) as Float)).toLong()
        if (percentage >= percent && !isCollapsed) {
            isCollapsed = true
            ObjectAnimator.ofFloat(binding.mediaTitle, "translationX", 0f)
                    .setDuration(duration)
                    .start()
            ObjectAnimator.ofFloat(binding.mediaAccessContainer, "translationX", screenWidth)
                    .setDuration(duration)
                    .start()
            ObjectAnimator.ofFloat(binding.mediaCover, "translationX", screenWidth)
                    .setDuration(duration)
                    .start()
            ObjectAnimator.ofFloat(binding.mediaCollapseContainer, "translationX", screenWidth)
                    .setDuration(duration)
                    .start()
            binding.mediaBanner.pause()
        }
        if (percentage <= percent && isCollapsed) {
            isCollapsed = false
            ObjectAnimator.ofFloat(binding.mediaTitle, "translationX", -screenWidth)
                    .setDuration(duration)
                    .start()
            ObjectAnimator.ofFloat(binding.mediaAccessContainer, "translationX", 0f)
                    .setDuration(duration)
                    .start()
            ObjectAnimator.ofFloat(binding.mediaCover, "translationX", 0f)
                    .setDuration(duration)
                    .start()
            ObjectAnimator.ofFloat(binding.mediaCollapseContainer, "translationX", 0f)
                    .setDuration(duration)
                    .start()
            if (PrefManager.getVal(PrefName.BannerAnimations)) binding.mediaBanner.resume()
        }
        if (percentage == 1 && model.scrolledToTop.value != false)
                model.scrolledToTop.postValue(false)
        if (percentage == 0 && model.scrolledToTop.value != true)
                model.scrolledToTop.postValue(true)
    }

    class PopImageButton(
            private val scope: CoroutineScope,
            private val image: ImageView,
            private val d1: Int,
            private val d2: Int,
            private val c1: Int,
            private val c2: Int,
            var clicked: Boolean,
            needsInitialClick: Boolean = false,
            callback: suspend (Boolean) -> (Unit)
    ) {
        private var disabled = false
        private val context = image.context
        private var pressable = true

        init {
            enabled(true)
            if (needsInitialClick) {
                scope.launch { clicked() }
            }
            image.setOnClickListener {
                if (pressable && !disabled) {
                    pressable = false
                    clicked = !clicked
                    scope.launch {
                        launch(Dispatchers.IO) { callback.invoke(clicked) }
                        clicked()
                        pressable = true
                    }
                }
            }
        }

        suspend fun clicked() {
            ObjectAnimator.ofFloat(image, "scaleX", 1f, 0f).setDuration(69).start()
            ObjectAnimator.ofFloat(image, "scaleY", 1f, 0f).setDuration(100).start()
            delay(100)

            if (clicked) {
                ObjectAnimator.ofArgb(
                                image,
                                "ColorFilter",
                                ContextCompat.getColor(context, c1),
                                ContextCompat.getColor(context, c2)
                        )
                        .setDuration(120)
                        .start()
                image.setImageDrawable(AppCompatResources.getDrawable(context, d1))
            } else image.setImageDrawable(AppCompatResources.getDrawable(context, d2))
            ObjectAnimator.ofFloat(image, "scaleX", 0f, 1.5f).setDuration(120).start()
            ObjectAnimator.ofFloat(image, "scaleY", 0f, 1.5f).setDuration(100).start()
            delay(120)
            ObjectAnimator.ofFloat(image, "scaleX", 1.5f, 1f).setDuration(100).start()
            ObjectAnimator.ofFloat(image, "scaleY", 1.5f, 1f).setDuration(100).start()
            delay(200)
            if (clicked) {
                ObjectAnimator.ofArgb(
                                image,
                                "ColorFilter",
                                ContextCompat.getColor(context, c2),
                                ContextCompat.getColor(context, c1)
                        )
                        .setDuration(200)
                        .start()
            }
        }

        fun enabled(enabled: Boolean) {
            disabled = !enabled
            image.alpha = if (disabled) 0.33f else 1f
        }
    }

    private fun shareMediaLinks(media: Media) {
        // MangaUpdates: the resolved link, else one from AniList's external links.
        val muLink = model.mangaUpdatesLink.value ?: media.externalLinks.firstNotNullOfOrNull { entry ->
            (entry.getOrNull(1) ?: entry.getOrNull(0))
                ?.takeIf { it.isNotBlank() && it.contains("mangaupdates", ignoreCase = true) }
        }
        showShareDialog(
            media.userPreferredName,
            mediaShareLinks(
                order = InfoTabContext.forAniList(media),
                isAnime = media.anime != null,
                aniListId = media.id,
                malId = media.idMAL,
                comickSlug = model.comickSlug.value,
                mangaUpdatesUrl = muLink,
                mangaBakaId = model.mangaBakaId.value
            )
        )
    }

    companion object {
        var mediaSingleton: Media? = null
        /** Queue mode: the sheet's expanded/collapsed state carried over from the previous pick. */
        const val EXTRA_SHEET_STATE = "discover_sheet_state"
    }
}
