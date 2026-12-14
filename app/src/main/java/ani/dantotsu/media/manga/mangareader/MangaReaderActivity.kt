package ani.dantotsu.media.manga.mangareader

import android.animation.ObjectAnimator
import ani.dantotsu.media.MediaType
import ani.dantotsu.media.history.WatchHistory
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.appcompat.app.AlertDialog
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import androidx.core.content.ContextCompat
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.KeyEvent.ACTION_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_UP
import android.view.KeyEvent.KEYCODE_PAGE_DOWN
import android.view.KeyEvent.KEYCODE_PAGE_UP
import android.view.KeyEvent.KEYCODE_VOLUME_DOWN
import android.view.KeyEvent.KEYCODE_VOLUME_UP
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.widget.AdapterView
import android.widget.CheckBox
import android.widget.PopupMenu
import androidx.activity.addCallback
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.math.MathUtils.clamp
import androidx.core.view.GestureDetectorCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import ani.dantotsu.GesturesListener
import ani.dantotsu.NoPaddingArrayAdapter
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.crashlytics.CrashlyticsInterface
import ani.dantotsu.connections.handoff.HandoffBottomSheet
import ani.dantotsu.connections.handoff.HandoffPayload
import ani.dantotsu.media.screenshot.ScreenshotDialogFragment
import ani.dantotsu.media.screenshot.ScreenshotUtil
import ani.dantotsu.connections.discord.Discord
import ani.dantotsu.connections.discord.PresenceSources
import ani.dantotsu.connections.discord.RPCManager
import ani.dantotsu.connections.discord.RPC
import ani.dantotsu.connections.updateProgress
import ani.dantotsu.currContext
import ani.dantotsu.databinding.ActivityMangaReaderBinding
import ani.dantotsu.dp
import ani.dantotsu.hideSystemBarsExtendView
import ani.dantotsu.hideSystemBars
import ani.dantotsu.showSystemBars
import ani.dantotsu.isOnline
import ani.dantotsu.logError
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaDetailsViewModel
import ani.dantotsu.media.MediaNameAdapter
import ani.dantotsu.media.comments.UnitComments
import ani.dantotsu.media.MediaSingleton
import ani.dantotsu.media.manga.MangaCache
import ani.dantotsu.media.manga.mangareader.BaseImageAdapter.Companion.loadBitmap
import ani.dantotsu.util.Logger
import ani.dantotsu.media.manga.translation.AutoTranslator
import ani.dantotsu.media.manga.translation.BlockEditorView
import ani.dantotsu.media.manga.translation.BlockScorer
import ani.dantotsu.media.manga.translation.DetectionThresholds
import ani.dantotsu.media.manga.translation.DrawnRegion
import ani.dantotsu.media.manga.translation.DrawnRegions
import ani.dantotsu.media.manga.translation.MtlSettings
import ani.dantotsu.media.manga.translation.PageTextDetector
import ani.dantotsu.media.manga.translation.ScoredBlock
import ani.dantotsu.media.manga.translation.BlockVerdict
import ani.dantotsu.databinding.DialogDrawBoxesBinding
import ani.dantotsu.media.manga.translation.PageTranslationPipeline
import ani.dantotsu.media.manga.translation.SourceScript
import ani.dantotsu.media.manga.translation.TextScript
import ani.dantotsu.media.manga.translation.TranslatedPage
import ani.dantotsu.media.manga.translation.TranslatedPages
import ani.dantotsu.media.manga.translation.TranslationOverlayView
import ani.dantotsu.parsers.DynamicMangaParser
import ani.dantotsu.parsers.OfflineMangaParser
import ani.dantotsu.util.choiceBottomSheet
import ani.dantotsu.media.manga.MangaChapter
import ani.dantotsu.others.ImageViewDialog
import ani.dantotsu.parsers.HMangaSources
import ani.dantotsu.parsers.MangaImage
import ani.dantotsu.parsers.MangaSources
import ani.dantotsu.px
import ani.dantotsu.setSafeOnClickListener
import ani.dantotsu.settings.CurrentReaderSettings
import ani.dantotsu.settings.CurrentReaderSettings.Companion.applyWebtoon
import ani.dantotsu.settings.CurrentReaderSettings.Directions.BOTTOM_TO_TOP
import ani.dantotsu.settings.CurrentReaderSettings.Directions.LEFT_TO_RIGHT
import ani.dantotsu.settings.CurrentReaderSettings.Directions.RIGHT_TO_LEFT
import ani.dantotsu.settings.CurrentReaderSettings.Directions.TOP_TO_BOTTOM
import ani.dantotsu.settings.CurrentReaderSettings.DualPageModes.Automatic
import ani.dantotsu.settings.CurrentReaderSettings.DualPageModes.Force
import ani.dantotsu.settings.CurrentReaderSettings.DualPageModes.No
import ani.dantotsu.settings.CurrentReaderSettings.Layouts.CONTINUOUS_PAGED
import ani.dantotsu.settings.CurrentReaderSettings.Layouts.PAGED
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.showSystemBarsRetractView
import ani.dantotsu.snackString
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.tryWith
import ani.dantotsu.util.customAlertDialog
import com.alexvasilkov.gestures.views.GestureFrameLayout
import com.bumptech.glide.load.resource.bitmap.BitmapTransformation
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView
import eu.kanade.tachiyomi.extension.manga.MangaExtensionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.FileInputStream
import java.io.InvalidClassException
import java.io.FileOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.properties.Delegates
import ani.dantotsu.settings.ReaderSettingsStore




class MangaReaderActivity : AppCompatActivity() {
    private val mangaCache = Injekt.get<MangaCache>()

    internal lateinit var binding: ActivityMangaReaderBinding
    internal val model: MediaDetailsViewModel by viewModels()
    private val scope = lifecycleScope

    var defaultSettings = CurrentReaderSettings()

    /** Spacing is on and the gaps are judged page by page rather than put everywhere. */
    val smartSpacing: Boolean
        get() = defaultSettings.padding && PrefManager.getVal<Boolean>(PrefName.SmartPadding)

    /**
     * Re-judges the gaps of the pages on screen shortly after a page is profiled — stitched page
     * breaks are found across neighbouring images, and those are often prefetched after the page
     * itself is shown. Coalesced, since the prefetcher profiles several in a row.
     */
    private val reconsiderGaps = Runnable {
        continuousAdapter?.reconsiderGaps() ?: imageAdapter?.reconsiderGaps()
    }

    private fun watchProfiles() {
        PageEdges.onProfiled = {
            binding.root.removeCallbacks(reconsiderGaps)
            binding.root.postDelayed(reconsiderGaps, 250)
        }
    }

    /**
     * A series likely published as a long strip, where a blank cut between two images is a gutter
     * between panels rather than the margins of two pages. See [PageEdges.shouldSpace].
     */
    val preferJoinedPages: Boolean
        get() = knownLongStrip || media.countryOfOrigin.let { it == "KR" || it == "CN" || it == "TW" }

    /**
     * The series is a long strip, so its images are all one strip whatever size the source cut
     * them to: smart spacing joins every one of them straight away, with nothing to profile or
     * scan first. Tags are user-added and missing on lesser-known webtoons, so origin and age
     * count too: Korean series from the webtoon era on, Chinese ones from when manhua went
     * vertical. Older ones were printed in pages (Priest, The Breaker, Hong Kong manhua), as are
     * many Taiwanese ones, and those are left to [PageEdges] to judge. An unknown start date is
     * taken as recent.
     *
     * Tags are AniList's (plain or "Name : rank%"), MangaUpdates categories, or an extension's
     * genres. "Long Strip" means it everywhere, as does an extension's "Webtoon". MangaUpdates'
     * "Webtoon/Webcomic" also covers Japanese web manga, which are paged, so it only counts for
     * a series from Korea, China or Taiwan — where it rescues web-born ones older than the cutoff.
     */
    val knownLongStrip: Boolean
        get() {
            if (!::media.isInitialized) return false
            val tags = media.tags.map { it.substringBefore(" : ").trim() } +
                media.tagsInfo?.map { it.name }.orEmpty()
            if (tags.any { t -> LONG_STRIP_TAGS.any { it.equals(t, ignoreCase = true) } }) return true
            val origin = media.countryOfOrigin
            if ((origin == "KR" || origin == "CN" || origin == "TW") &&
                tags.any { t -> WEBTOON_TAGS.any { it.equals(t, ignoreCase = true) } }
            ) return true
            val year = media.startDate?.year ?: Int.MAX_VALUE
            return when (origin) {
                "KR" -> year >= 2011
                "CN" -> year >= 2015
                else -> false
            }
        }

    private val LONG_STRIP_TAGS = listOf("Long Strip", "Webtoon", "Webtoons")
    private val WEBTOON_TAGS = listOf(
        "Webtoon/Webcomic", "Black and White Webtoon/Webcomic", "Partially Colored Webtoon"
    )

    /**
     * Pages are what the reader goes by, rather than images: a chapter's images are analysed
     * ([ChapterPages]) and, where a source stitched or cut its pages, read as the real ones.
     */
    private val smartPages: Boolean
        get() = PrefManager.getVal<Boolean>(PrefName.SmartPadding) && !knownLongStrip

    /** Real pages of the chapters scanned so far, by [chapterKey]. */
    private val pageMaps = HashMap<String, ChapterPageMap>()
    /** Scans in flight, by [chapterKey]. */
    private val pageScans = HashMap<String, kotlinx.coroutines.Job>()

    /** What the scans were made under; a change to it (crop borders) changes every image's edges. */
    private var analysisKey: String? = null

    private fun chapterKey(c: MangaChapter) = "${media.selected?.sourceIndex}|${c.uniqueNumber()}"

    /** The current chapter's real pages, while the reader goes by them. */
    private val activePageMap: ChapterPageMap?
        get() = pageMapOf(chapter)

    /** [c]'s real pages, while the reader goes by them. */
    private fun pageMapOf(c: MangaChapter): ChapterPageMap? =
        if (smartPages) pageMaps[chapterKey(c)]?.takeIf { !it.isIdentity } else null

    /**
     * The page (1-based, as shown) saved progress points at. Progress is kept as an image and how
     * far down it, so it means the same thing whatever the analysis concludes — and to everything
     * else that reads it, which only knows images.
     */
    private fun savedPage(): Long {
        if (media.id < 0) return 1L
        val image = PrefManager.getCustomVal("${media.id}_${chapter.number}", 1L)
        val map = activePageMap ?: return image
        val offset = PrefManager.getCustomVal("${media.id}_${chapter.number}_offset", 0f)
        return map.pageOf((image - 1).toInt(), offset) + 1L
    }

    /** Saves [page] (1-based, as shown) as the image it starts in and how far down. */
    private fun savePage(page: Long) {
        if (media.id < 0) return
        val start = activePageMap?.startOf((page - 1).toInt())
        PrefManager.setCustomVal("${media.id}_${chapter.number}", start?.let { it.image + 1L } ?: page)
        PrefManager.setCustomVal("${media.id}_${chapter.number}_offset", start?.from ?: 0f)
    }

    /** The image (1-based) [page] (1-based, as shown) starts in. */
    private fun imageNumberOf(page: Long): Long =
        activePageMap?.startOf((page - 1).toInt())?.let { it.image + 1L } ?: page

    /**
     * Works out the current chapter's real pages in the background, unless already known. When
     * they turn out to differ from its images, the reader is rebuilt on them — once — keeping the
     * place being read.
     */
    private fun startPageScan(target: MangaChapter = chapter) {
        val key = chapterKey(target)
        android.util.Log.d("SmartPages", "startPageScan smart=$smartPages multi=$isContinuousMultiChapter images=${target.images().size} known=${pageMaps.containsKey(key)} scanning=${pageScans.containsKey(key)}")
        if (!smartPages) return
        val images = target.images()
        if (images.isEmpty()) return
        if (pageMaps.containsKey(key) || pageScans.containsKey(key)) return
        // Single-chapter mode only ever needs the chapter on screen.
        if (!isContinuousMultiChapter) {
            pageScans.values.forEach { it.cancel() }
            pageScans.clear()
        }
        pageScans[key] = ChapterPages.scan(this, images, preferJoinedPages) { map ->
            pageMaps[key] = map
            pageScans.remove(key)
            android.util.Log.d("SmartPages", "map ready: current=${key == chapterKey(chapter)} identity=${map.isIdentity} pages=${map.pages.size}/${map.imageCount}")
            if (map.isIdentity || !smartPages) return@scan
            if (isContinuousMultiChapter) {
                applyPageMapInContinuous(target, map)
            } else if (key == chapterKey(chapter)) {
                rememberScrollOffset()
                applySettings()
            }
        }
    }

    /**
     * Swaps a chapter of the multi-chapter reader over to its real pages. When it is the chapter
     * being read, the reader stays on the page showing the same part of the same image.
     */
    private fun applyPageMapInContinuous(target: MangaChapter, map: ChapterPageMap) {
        val adapter = continuousAdapter ?: return
        val reading = target.uniqueNumber() == chapter.uniqueNumber()
        // Where in the chapter's images the reader is, before the items change under it.
        val place: Pair<Int, Float>? = if (!reading) null else {
            val position = if (usingPager) binding.mangaReaderPager.currentItem else {
                val manager = binding.mangaReaderRecycler.layoutManager as? PreloadLinearLayoutManager
                manager?.let { mostVisibleItemPosition(binding.mangaReaderRecycler, it) } ?: -1
            }
            val item = adapter.items.getOrNull(position) as? ContinuousChapterAdapter.ReaderItem.Image
            if (item == null || item.page != null) null else {
                var offset = 0f
                if (!usingPager) {
                    binding.mangaReaderRecycler.layoutManager?.findViewByPosition(position)?.let { child ->
                        val vertical = defaultSettings.direction == TOP_TO_BOTTOM ||
                                defaultSettings.direction == BOTTOM_TO_TOP
                        val past = if (vertical) binding.mangaReaderRecycler.paddingTop - child.top
                        else binding.mangaReaderRecycler.paddingLeft - child.left
                        val length = if (vertical) child.height else child.width
                        if (length > 0) offset = (past.toFloat() / length).coerceIn(0f, 0.999f)
                    }
                }
                item.pageIndex to offset
            }
        }
        val start = adapter.applyPageMap(target) ?: return
        if (place == null) return
        val target = start + map.pageOf(place.first, place.second)
        if (usingPager) binding.mangaReaderPager.setCurrentItem(target, false)
        else (binding.mangaReaderRecycler.layoutManager as? PreloadLinearLayoutManager)
            ?.scrollToPositionWithOffset(target, 0)
        savePage(map.pageOf(place.first, place.second) + 1L)
    }

    /**
     * Saves how far down its image the reader is, for a switch to real pages to land on the page
     * being read rather than the top of the image — which may hold several.
     */
    private fun rememberScrollOffset() {
        if (media.id < 0 || defaultSettings.layout == PAGED) return
        val recycler = binding.mangaReaderRecycler
        val manager = recycler.layoutManager as? PreloadLinearLayoutManager ?: return
        val position = mostVisibleItemPosition(recycler, manager).takeIf { it >= 0 } ?: return
        val child = manager.findViewByPosition(position) ?: return
        val vertical = manager.orientation == RecyclerView.VERTICAL
        val past = if (vertical) recycler.paddingTop - child.top else recycler.paddingLeft - child.left
        val length = if (vertical) child.height else child.width
        if (length <= 0) return
        val offset = (past.toFloat() / length).coerceIn(0f, 0.999f)
        PrefManager.setCustomVal("${media.id}_${chapter.number}", position + 1L)
        PrefManager.setCustomVal("${media.id}_${chapter.number}_offset", offset)
    }

    internal lateinit var media: Media
    private lateinit var chapter: MangaChapter
    private lateinit var chapters: MutableMap<String, MangaChapter>
    private lateinit var chaptersArr: List<String>
    private lateinit var chaptersTitleArr: ArrayList<String>
    private var currentChapterIndex = 0

    private var isContVisible = false
    internal var showProgressDialog = true

    internal var maxChapterPage = 0L
    internal var currentChapterPage = 0L


    private var imageAdapter: BaseImageAdapter? = null
    private var continuousAdapter: ContinuousChapterAdapter? = null

    /**
     * Loads pages ahead of the viewport for the scrolling reader; see [PagePrefetcher] for why the
     * layout manager's own prefetch isn't enough. Null in paged mode, where ViewPager2 does it.
     */
    private var prefetcher: PagePrefetcher? = null

    /**
     * Completed once the page the reader opened on is on screen. The background work — the smart
     * pages scan, the prefetcher — waits for it ([awaitOpeningPage]): started alongside, it fetched
     * four pages at once and the one being looked at came in last.
     */
    private var openingPage = kotlinx.coroutines.CompletableDeferred<Unit>()

    /**
     * The image(s) the reader opens on. Sources can allow as little as one download a second
     * (MangaFire's image servers), so whichever page asks first gets the first slot: the page
     * below the opening one did, and the opening one came a second or two after it.
     */
    @Volatile
    private var openingUrls: Set<String> = emptySet()

    /** Whether [url] is (one of) the image(s) the reader opens on; anything, when unknown. */
    fun isOpening(url: String): Boolean = openingUrls.isEmpty() || url in openingUrls

    /** [url] was decoded: the opening image lets everything else download. */
    fun noteDecoded(url: String) {
        if (isOpening(url)) openingPage.complete(Unit)
    }

    /** Waits for the opening page to show — but not for ever, should it fail to load. */
    suspend fun awaitOpeningPage() {
        kotlinx.coroutines.withTimeoutOrNull(OPENING_PAGE_HEAD_START_MS) { openingPage.await() }
    }

    /** Paged mode's stand-in for [prefetcher], made only when "retry all" has pages to fetch. */
    private var pagedWarmer: PagePrefetcher? = null

    /**
     * Downloads the pages at [positions] into the cache now: failed pages "retry all" can't reload
     * in place because they aren't on screen. Through a [PagePrefetcher] either way, as that builds
     * the cache key exactly as the real load will read it.
     */
    internal fun warmFailedPages(positions: List<Int>) {
        val warmer = prefetcher ?: pagedWarmer ?: PagePrefetcher(this, null) { position ->
            imageAdapter?.pagesAt(position).orEmpty()
        }.also { pagedWarmer = it }
        warmer.warm(positions)
    }

    private fun cancelPagedWarmer() {
        pagedWarmer?.cancel()
        pagedWarmer = null
    }

    private val isContinuousMultiChapter: Boolean
        get() = PrefManager.getVal(PrefName.ContinuousMultiChapter)

    var sliding = false
    var isAnimating = false
    private val autoscroll = ReaderAutoscroll(this)
    val autoscrollOn: Boolean get() = autoscroll.isOn

    internal val directionRLBT
        get() = defaultSettings.direction == RIGHT_TO_LEFT
                || defaultSettings.direction == BOTTOM_TO_TOP
    private val directionPagedBT
        get() = defaultSettings.layout == CurrentReaderSettings.Layouts.PAGED
                && defaultSettings.direction == CurrentReaderSettings.Directions.BOTTOM_TO_TOP

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        checkNotch()
    }
    
    override fun onResume() {
        super.onResume()
        // Re-apply immersive mode and notch padding when returning to foreground
        if (!PrefManager.getVal<Boolean>(PrefName.ShowSystemBars)) this.hideSystemBars() else this.showSystemBars()
        checkNotch()
        // Force a layout pass on pager/recycler to recover from blank/damaged rendering
        tryWith {
            binding.mangaReaderPager.post { binding.mangaReaderPager.requestLayout(); binding.mangaReaderPager.invalidate() }
            binding.mangaReaderRecycler.post { binding.mangaReaderRecycler.requestLayout(); binding.mangaReaderRecycler.invalidate() }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            if (!PrefManager.getVal<Boolean>(PrefName.ShowSystemBars)) this.hideSystemBars() else this.showSystemBars()
            checkNotch()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // These config changes (uiMode/density/etc.) are now handled in-place via the
        // manifest's android:configChanges instead of recreating the activity. Recreation on
        // resume was leaving the reader blank with broken status/navigation-bar insets, so we
        // simply re-assert the immersive/inset state here rather than tearing everything down.
        if (!PrefManager.getVal<Boolean>(PrefName.ShowSystemBars)) this.hideSystemBars() else this.showSystemBars()
        checkNotch()
        tryWith {
            binding.mangaReaderPager.post { binding.mangaReaderPager.requestLayout(); binding.mangaReaderPager.invalidate() }
            binding.mangaReaderRecycler.post { binding.mangaReaderRecycler.requestLayout(); binding.mangaReaderRecycler.invalidate() }
        }
    }

    /**
     * Keeps the controls clear of the camera cutout, on whichever edge it is: the top held
     * upright, a side in landscape. This used to take the cutout's size as a top margin whatever
     * the orientation, which in landscape left a gap above the top bar and the side controls (the
     * vertical page slider among them) under the cutout. With the system bars showing, the window
     * already keeps clear of it.
     */
    private fun checkNotch() {
        val cutout = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            !PrefManager.getVal<Boolean>(PrefName.ShowSystemBars)
        ) window.decorView.rootWindowInsets?.displayCutout else null
        binding.mangaReaderTopLayout.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            topMargin = cutout?.safeInsetTop ?: 0
        }
        binding.mangaReaderCont.updatePadding(
            left = cutout?.safeInsetLeft ?: 0,
            right = cutout?.safeInsetRight ?: 0,
        )
    }

    private fun hideSystemBars() {
        if (PrefManager.getVal(PrefName.ShowSystemBars))
            showSystemBarsRetractView()
        else
            hideSystemBarsExtendView()
    }

    fun startAutoscroll() = autoscroll.start()
    fun stopAutoscroll() = autoscroll.stop()
    fun updateAutoscrollSpeed(newSpeed: Float) = autoscroll.updateSpeed(newSpeed)

    override fun onDestroy() {
        // Diagnostic: isChangingConfigurations=true => torn down for a config change (will be
        // recreated); isFinishing=true => we (or back) closed it. Neither => process is going away.
        ani.dantotsu.util.Logger.log("MangaReaderActivity.onDestroy (isChangingConfigurations=$isChangingConfigurations, isFinishing=$isFinishing, cacheSize=${mangaCache.size()})")
        autoscroll.release()
        prefetcher?.cancel()
        prefetcher = null
        cancelPagedWarmer()
        PageEdges.onProfiled = null
        PageEdges.clear()
        // The reader is the only thing that fills MangaCache, but the cache outlives it: it is an
        // application-scoped singleton budgeted at a quarter of the heap, so left alone it holds that
        // quarter until the process dies and the OOM lands on whatever the user browses next.
        // Pixels only, and only on a real finish - on a config change the activity is coming straight
        // back and would only redecode, and the ImageData half is what the reload path the old
        // mangaCache.clear() here was removed to protect actually reads.
        if (isFinishing) mangaCache.evictBitmaps()
        RPCManager.clearPresence(this, RPC.Kind.MANGA)
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Diagnostic: reveals whether the activity is being recreated (savedInstanceState != null
        // means the system tore it down and is rebuilding it) vs a fresh open. Pair with the
        // onDestroy log below to tell config-change recreation from process death / finish.
        ani.dantotsu.util.Logger.log("MangaReaderActivity.onCreate (recreated=${savedInstanceState != null})")
        ThemeManager(this).applyTheme()
        binding = ActivityMangaReaderBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.mangaReaderBack.setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }



        defaultSettings = loadReaderSettings("reader_settings") ?: defaultSettings

        onBackPressedDispatcher.addCallback(this) {
            if (!::media.isInitialized) {
                finish()
                return@addCallback
            }
            val chapter =
                (MediaNameAdapter.findChapterNumber(media.manga!!.selectedChapter!!.number)
                    ?.minus(1L) ?: 0).toString()
            if (chapter == "0.0" && PrefManager.getVal(PrefName.ChapterZeroReader)
                // Not asking individually or incognito
                && !showProgressDialog && !PrefManager.getVal<Boolean>(PrefName.Incognito)
                // A tracking choice is actually on record (or "ask individually" is off)
                && progress.maySaveSilently()
                // Not ...opted out ...already? Somehow?
                && PrefManager.getCustomVal("${media.id}_save_progress", true)
                //  Allowing adult (Hentai) updates, or not an adult title
                && if (media.isAdult) PrefManager.getVal(PrefName.UpdateForHReader) else true
            ) {
                updateProgress(
                    media,
                    chapter,
                    MediaNameAdapter.findVolumeNumber(media.manga!!.selectedChapter!!.number)
                )
                finish()
            } else {
                progress.beforeLeaving { finish() }
            }
        }

        controllerDuration = (PrefManager.getVal<Float>(PrefName.AnimationSpeed) * 200).toLong()

        hideSystemBars()

        val endSliding = Runnable {
            sliding = false
            handleController(false)
        }
        fun pageSliderHide() {
            binding.mangaReaderCont.removeCallbacks(endSliding)
            binding.mangaReaderCont.postDelayed(endSliding, 3000)
        }

        binding.mangaReaderSlider.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                sliding = true
                val pageOffset = if (defaultSettings.direction == CurrentReaderSettings.Directions.BOTTOM_TO_TOP) {
                    (maxChapterPage.toInt() - value.toInt()) / (dualPage { 2 } ?: 1)
                } else {
                    (value.toInt() - 1) / (dualPage { 2 } ?: 1)
                }
                
                val startPos = if (isContinuousMultiChapter) {
                    continuousAdapter?.getChapterStartPosition(currentChapterIndex) ?: 0
                } else 0
                val targetPos = startPos + pageOffset

                if (defaultSettings.layout != PAGED) {
                    binding.mangaReaderRecycler.scrollToPosition(targetPos)
                } else {
                    binding.mangaReaderPager.currentItem = targetPos
                }
                pageSliderHide()
            }
        }

        // The reader's media lives only in volatile in-memory state (the ViewModel and
        // MediaSingleton). After the OS kills the app process (common on WSA / occasional
        // background kill on phones) Android recreates this activity with both of them empty.
        // Rather than leaving a half-inflated, content-less, inset-less "zombie" reader that
        // the user can only escape with the back button, close cleanly and let the restored
        // MediaDetailsActivity below us take over. The per-chapter page position is already
        // persisted to PrefManager, so reopening the chapter resumes where they left off.
        fun bailStaleReader(reason: String) {
            ani.dantotsu.util.Logger.log(
                "MangaReaderActivity: $reason — closing reader (likely process death / state loss)"
            )
            finish()
        }

        media = if (model.getMedia().value == null)
            try {
                //(intent.getSerialized("media")) ?: return
                MediaSingleton.media ?: return bailStaleReader("no media in singleton")
            } catch (e: Exception) {
                logError(e)
                return bailStaleReader("exception resolving media")
            } finally {
                MediaSingleton.media = null
            }
        else model.getMedia().value ?: return bailStaleReader("viewModel media is null")
        model.setMedia(media)
        @Suppress("UNCHECKED_CAST")
        val list = (PrefManager.getNullableCustomVal(
            "continueMangaList",
            listOf<Int>(),
            List::class.java
        ) as List<Int>).toMutableList()
        if (list.contains(media.id)) list.remove(media.id)
        list.add(media.id)

        PrefManager.setCustomVal("continueMangaList", list)
        // Same event, recorded once more where anime and manga share an ordering — see ContinueHistory.
        // muSeriesId matters: for a MangaUpdates series media.id is only a truncated key, not an
        // AniList id, and anything that looks it up on AniList would resolve the wrong series or none.
        ani.dantotsu.widgets.ContinueHistory.record(
            media.id, isAnime = false, muSeriesId = media.muSeriesId
        )
        ani.dantotsu.widgets.WidgetRefresh.onContinueChanged(this)
        if (PrefManager.getVal(PrefName.AutoDetectWebtoon) && media.countryOfOrigin != "JP") applyWebtoon(
            defaultSettings
        )
        defaultSettings = loadReaderSettings("${media.id}_current_settings") ?: defaultSettings

        chapters = media.manga?.chapters ?: return bailStaleReader("media has no chapters")
        chapter = media.manga?.selectedChapter?.uniqueNumber()?.let { chapters[it] }
            ?: return bailStaleReader("selected chapter missing after restore")

        val extParser = if (media.id < 0) MediaSingleton.extensionParser else null
        if (extParser != null) {
            model.mangaReadSources = object : ani.dantotsu.parsers.MangaReadSources() {
                override val list: List<ani.dantotsu.Lazier<ani.dantotsu.parsers.BaseParser>> =
                    listOf(ani.dantotsu.Lazier({ extParser }, extParser.name))
            }
            media.selected!!.sourceIndex = 0
        } else {
            model.mangaReadSources = if (media.isAdult) HMangaSources else MangaSources
            if (model.mangaReadSources!!.names.isEmpty()) {
                //try to reload sources
                try {
                    val mangaSources = MangaSources
                    val scope = lifecycleScope
                    scope.launch(Dispatchers.IO) {
                        mangaSources.init(
                            Injekt.get<MangaExtensionManager>().installedExtensionsFlow
                        )
                    }
                    model.mangaReadSources = mangaSources
                } catch (e: Exception) {
                    Injekt.get<CrashlyticsInterface>().logException(e)
                    logError(e)
                }
            }
            //check that index is not out of bounds (crash fix)
            if (media.selected!!.sourceIndex >= model.mangaReadSources!!.names.size) {
                media.selected!!.sourceIndex = 0
            }
        }
        binding.mangaReaderSource.isVisible = PrefManager.getVal(PrefName.ShowSource)
        binding.mangaReaderSource.text =
            model.mangaReadSources!!.names[media.selected!!.sourceIndex]
        updateGroupText()

        binding.mangaReaderTitle.text = media.userPreferredName

        chaptersArr = chapters.keys.toList()
        currentChapterIndex = chaptersArr.indexOf(media.manga!!.selectedChapter!!.uniqueNumber())

        chaptersTitleArr = arrayListOf()
        chapters.forEach {
            val chapter = it.value
            chaptersTitleArr.add("${chapter.number}${if (!chapter.title.isNullOrEmpty() && chapter.title != "null") " : " + chapter.title else ""}")
        }

        showProgressDialog =
            if (PrefManager.getVal(PrefName.AskIndividualReader)) PrefManager.getCustomVal(
                "${media.id}_progressDialog",
                true
            ) else false

        //Chapter Change

    
        fun change(index: Int) {
            ani.dantotsu.util.Logger.log("Chapter change to index $index (cache size: ${mangaCache.size()})")
            // Don't clear cache - let LRU manage memory and allow extension client to work on reloads
            // mangaCache.clear()
            if (media.id >= 0) PrefManager.setCustomVal(
                "${media.id}_${chaptersArr[currentChapterIndex]}",
                imageNumberOf(currentChapterPage)
            )
            loadChapter(chapters[chaptersArr[index]]!!)
        }

        //ChapterSelector
        binding.mangaReaderChapterSelect.adapter =
            // White: this spinner floats over the manga page, not the app's own themed background.
            NoPaddingArrayAdapter(this, R.layout.item_dropdown, chaptersTitleArr, Color.WHITE)
        binding.mangaReaderChapterSelect.setSelection(currentChapterIndex)
        binding.mangaReaderChapterSelect.onItemSelectedListener =
            object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(
                    p0: AdapterView<*>?,
                    p1: View?,
                    position: Int,
                    p3: Long
                ) {
                    if (position != currentChapterIndex) change(position)
                }

                override fun onNothingSelected(parent: AdapterView<*>) {}
            }

        fun openReaderSettings() {
            ReaderSettingsDialogFragment.newInstance().show(supportFragmentManager, "settings")
        }

        fun openTranslationSettings() {
            ReaderMtlSettingsDialogFragment.newInstance().show(supportFragmentManager, "mtl_settings")
        }

        // Screenshot of the current page(s). The reader chrome is a sibling overlay, so drawing
        // the page container captures the pages (at their current zoom/pan) without any buttons.
        fun takeScreenshot() {
            val bitmap = ScreenshotUtil.captureView(binding.mangaReaderSwipy)
            if (bitmap == null) {
                snackString(getString(R.string.screenshot_failed))
                return
            }
            val sourceName = model.mangaReadSources?.names?.getOrNull(media.selected!!.sourceIndex)
            val sourceLabel = listOfNotNull(
                sourceName,
                chapter.scanlator?.takeIf { it.isNotBlank() }
            ).joinToString(" · ").ifBlank { null }
            ScreenshotDialogFragment.newInstance(
                screenshot = bitmap,
                title = media.userPreferredName,
                titleOptions = media.mainTitleOptions(),
                coverUrl = media.cover,
                numberLabel = chapter.number,
                progressLabel = getString(R.string.handoff_page_label, "$currentChapterPage/$maxChapterPage"),
                sourceLabel = sourceLabel,
                isAnime = false,
                mediaUrl = ani.dantotsu.media.screenshot.ScreenshotUtil.mediaUrl(media),
            ).show(supportFragmentManager, "screenshot")
        }

        // "Continue on another device" — extension-only media (id < 0) isn't linked to AniList/
        // MangaUpdates, so it can't be re-fetched elsewhere; the menu item is hidden for it.
        fun sendHandoff() {
            scope.launch {
                // The matched extension entry rides along so the receiver loads the chapter list
                // directly instead of re-searching the source by title (which can come back empty).
                val sourceMedia = withContext(Dispatchers.IO) {
                    runCatching {
                        model.mangaReadSources?.get(media.selected!!.sourceIndex)
                            ?.loadSavedShowResponse(media.id)
                    }.getOrNull()
                }
                HandoffBottomSheet.send(
                    HandoffPayload(
                        mediaId = media.id,
                        isMAL = false,
                        isAnime = false,
                        mediaType = "MANGA",
                        title = media.userPreferredName,
                        cover = media.cover,
                        sourceName = model.mangaReadSources?.names?.getOrNull(media.selected!!.sourceIndex),
                        number = chapter.number,
                        page = imageNumberOf(currentChapterPage),
                        trackProgress = PrefManager.getCustomVal("${media.id}_save_progress", true),
                        muSeriesId = media.muSeriesId,
                        sourceMedia = HandoffPayload.encodeShowResponse(sourceMedia),
                    )
                ).show(supportFragmentManager, "handoff")
            }
        }

        // Portrait has no room for a separate screenshot button, so both actions live in a "more"
        // dropdown that replaces the old cast button.
        binding.mangaReaderMore.setSafeOnClickListener {
            val popup = PopupMenu(this, binding.mangaReaderMore)
            popup.menuInflater.inflate(R.menu.manga_reader_more, popup.menu)
            popup.menu.findItem(R.id.action_screenshot)
                .setIcon(ScreenshotUtil.screenshotIcon(this))
            popup.menu.findItem(R.id.action_handoff).isVisible = media.id >= 0
            popup.menu.findItem(R.id.action_comments).isVisible = UnitComments.available(media)
            val trackProgressItem = popup.menu.findItem(R.id.action_track_progress)
            trackProgressItem.isVisible = media.id >= 0
            trackProgressItem.isChecked =
                PrefManager.getCustomVal("${media.id}_save_progress", true)
            // The novel reader's; this menu is shared.
            popup.menu.findItem(R.id.action_search).isVisible = false
            popup.menu.findItem(R.id.action_bookmarks).isVisible = false
            popup.menu.findItem(R.id.action_translation_settings).apply {
                isVisible = PageTranslationPipeline.enabled()
                // The icon's own fill is transparent (it's stroke-drawn), unlike the other items'
                // solid icons — the XML android:iconTint should cover this already, but a
                // PopupMenu's icon tinting is inconsistent enough across OEMs to also set it here.
                // bg_opp (not a fixed white): the popup follows the day/night theme, not a fixed
                // dark surface, so the icon needs to invert with it too.
                icon?.mutate()?.setTint(ContextCompat.getColor(this@MangaReaderActivity, R.color.bg_opp))
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) popup.setForceShowIcon(true)
            popup.setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    R.id.action_screenshot -> { takeScreenshot(); true }
                    R.id.action_handoff -> { sendHandoff(); true }
                    R.id.action_track_progress -> {
                        val enabled = !PrefManager.getCustomVal("${media.id}_save_progress", true)
                        PrefManager.setCustomVal("${media.id}_save_progress", enabled)
                        snackString(
                            getString(
                                if (enabled) R.string.track_progress_enabled
                                else R.string.track_progress_disabled
                            )
                        )
                        true
                    }
                    R.id.action_comments -> {
                        UnitComments.show(
                            this, media, media.manga?.selectedChapter?.number, isAnime = false
                        )
                        true
                    }
                    R.id.action_reader_settings -> { openReaderSettings(); true }
                    R.id.action_translation_settings -> { openTranslationSettings(); true }
                    else -> false
                }
            }
            popup.show()
        }

        binding.mangaReaderAutoscroll.setOnClickListener {
            autoscroll.toggle()
        }

        // Start autoscroll if enabled in preferences and layout allows it
        if (PrefManager.getVal(PrefName.AutoScrollEnabled)) {
            if (defaultSettings.layout == CurrentReaderSettings.Layouts.CONTINUOUS) {
                startAutoscroll()
            } else {
                // disable the stored preference if layout doesn't support autoscroll
                PrefManager.setVal(PrefName.AutoScrollEnabled, false)
            }
        }

        //Next Chapter
        binding.mangaReaderNextChap.setOnClickListener {
            binding.mangaReaderNextChapter.performClick()
        }
        fun showGapWarningThenRun(targetIndex: Int, action: () -> Unit) {
            // From the end-of-chapter page, which shows any gap already, it would be asked twice.
            if (onChapterEndPage()) return action()
            val missing = countMissingChapters(currentChapterIndex, targetIndex)
            val isNext = targetIndex > currentChapterIndex
            if (missing > 0 && isNext) {
                val title = if (missing == 1) getString(R.string.chapter_gap_warning_title)
                            else getString(R.string.chapter_gap_warning_title_plural)
                val message = if (missing == 1) getString(R.string.chapter_gap_warning_message_single)
                              else getString(R.string.chapter_gap_warning_message, missing)
                customAlertDialog().apply {
                    setTitle(title)
                    setMessage(message)
                    setPosButton(R.string.ok) { action() }
                    setNegButton(R.string.cancel)
                    show()
                }
            } else {
                action()
            }
        }

        // On to the next chapter in reading order, from the end-of-chapter page: its button, its
        // forward tap zone. Whatever the direction the toolbar's buttons point.
        openNextChapter = {
            if (chaptersArr.size > currentChapterIndex + 1) showGapWarningThenRun(currentChapterIndex + 1) {
                progress.beforeLeaving { change(currentChapterIndex + 1) }
            }
            else snackString(getString(R.string.next_chapter_not_found))
        }

        binding.mangaReaderNextChapter.setOnClickListener {
            if (directionRLBT) {
                if (currentChapterIndex > 0) showGapWarningThenRun(currentChapterIndex - 1) {
                    change(currentChapterIndex - 1)
                }
                else snackString(getString(R.string.first_chapter))
            } else {
                if (chaptersArr.size > currentChapterIndex + 1) showGapWarningThenRun(currentChapterIndex + 1) {
                    progress.beforeLeaving { change(currentChapterIndex + 1) }
                }
                else snackString(getString(R.string.next_chapter_not_found))
            }
        }
        //Prev Chapter
        binding.mangaReaderPrevChap.setOnClickListener {
            binding.mangaReaderPreviousChapter.performClick()
        }
        binding.mangaReaderPreviousChapter.setOnClickListener {
            if (directionRLBT) {
                if (chaptersArr.size > currentChapterIndex + 1) showGapWarningThenRun(currentChapterIndex + 1) {
                    progress.beforeLeaving { change(currentChapterIndex + 1) }
                }
                else snackString(getString(R.string.next_chapter_not_found))
            } else {
                if (currentChapterIndex > 0) showGapWarningThenRun(currentChapterIndex - 1) {
                    change(currentChapterIndex - 1)
                }
                else snackString(getString(R.string.first_chapter))
            }
        }

        model.getMangaChapter().observe(this) { chap ->
            if (chap != null) {
                chapter = chap
                media.manga!!.selectedChapter = chapter
                media.selected = model.loadSelected(media)
                PrefManager.setCustomVal("${media.id}_current_chp", chap.number)
                currentChapterIndex = chaptersArr.indexOf(chap.uniqueNumber())
                // getMangaChapter() is sticky: if it already holds a value when this observer is
                // registered (activity recreation, or a later update landing while a previous
                // layout pass is still in flight), LiveData delivers it synchronously right here —
                // and applySettings() toggles visibility on the whole reader chrome (top bar,
                // slider, chapter selector) in one go, which is exactly what fired a
                // "requestLayout() improperly called ... during layout" warning across all of
                // them at once. Deferring to next frame keeps the mutation out of an active pass.
                binding.mangaReaderCont.post {
                    binding.mangaReaderChapterSelect.setSelection(currentChapterIndex)
                    updateChapterNavigationText()
                    applySettings()
                }
                updateDiscordRPC(chap)
            }
        }



        scope.launch(Dispatchers.IO) {
            model.loadMangaChapterImages(
                chapter,
                media.selected!!
            )
        }
    }

    private val snapHelper = PagerSnapHelper()

    /**
     * Moves the paged layout's current page within itself, when it is a fit-width page taller than
     * the screen (see [ImageAdapter.scrollWithinPage]); true if it moved, and the tap or key that
     * asked shouldn't also turn the page.
     */
    private fun scrollCurrentPage(forward: Boolean): Boolean {
        if (!fitsPageWidth) return false
        val pager = binding.mangaReaderPager
        val holder = (pager.getChildAt(0) as? RecyclerView)
            ?.findViewHolderForAdapterPosition(pager.currentItem) ?: return false
        return (imageAdapter as? ImageAdapter)?.scrollWithinPage(holder.itemView, forward) == true
    }

    /** Goes on to the next chapter in reading order; set in onCreate, where chapters change. */
    private var openNextChapter: (() -> Unit)? = null

    /** Whether the end-of-chapter page is the one being looked at. */
    fun onChapterEndPage(): Boolean {
        val adapter = imageAdapter as? ImageAdapter ?: return false
        if (isContinuousMultiChapter || !adapter.hasChapterEnd) return false
        val last = adapter.itemCount - 1
        return if (defaultSettings.layout == PAGED) binding.mangaReaderPager.currentItem == last
        else (binding.mangaReaderRecycler.layoutManager as? LinearLayoutManager)
            ?.findLastVisibleItemPosition() == last
    }

    /**
     * The end-of-chapter page: the chapter just read, the next one and who scanlated it, how many
     * are missing between them, and a button on. The last chapter there is says so instead.
     */
    fun bindChapterEnd(b: ani.dantotsu.databinding.ItemChapterEndBinding) {
        b.chapterEndCurrent.text = getString(
            R.string.chapter_transition_end, chaptersTitleArr.getOrNull(currentChapterIndex) ?: chapter.number
        )
        val nextIndex = currentChapterIndex + 1
        val next = chaptersArr.getOrNull(nextIndex)?.let { chapters[it] }
        b.chapterEndGroup.isVisible = next?.scanlator?.isNotBlank() == true
        b.chapterEndGroup.text = next?.scanlator
        b.chapterEndNextButton.isVisible = next != null
        if (next == null) {
            b.chapterEndNext.text = getString(R.string.chapter_end_last)
            b.chapterEndGap.isVisible = false
            return
        }
        b.chapterEndNext.text = getString(R.string.chapter_transition_next, chaptersTitleArr[nextIndex])
        val missing = countMissingChapters(currentChapterIndex, nextIndex)
        b.chapterEndGap.isVisible = missing > 0
        b.chapterEndGap.text = if (missing == 1) getString(R.string.chapter_end_missing_one)
        else getString(R.string.chapter_end_missing, missing)
        b.chapterEndNextButton.setOnClickListener { openNextChapter?.invoke() }
    }

    private var chapterLoad: kotlinx.coroutines.Job? = null

    /**
     * Loads [next] where the reader is, a small card over it saying so, rather than in the loader
     * sheet: the reader picks the chapter up once its images are in (getMangaChapter). A premium
     * chapter is offered on the source's site instead.
     */
    private fun loadChapter(next: MangaChapter) {
        if (ChapterLoaderDialog.isLocked(next)) {
            ChapterLoaderDialog.showLocked(this, model, media, next)
            return
        }
        chapterLoad?.cancel()
        val card = binding.mangaReaderChapterLoading
        val number = MediaNameAdapter.withoutChapterWord(next.number)
        binding.mangaReaderChapterLoadingText.text = getString(R.string.loading_chap_number, number)
        binding.mangaReaderChapterLoadingCancel.setOnClickListener {
            chapterLoad?.cancel()
            card.isVisible = false
        }
        card.isVisible = true
        chapterLoad = lifecycleScope.launch {
            val loaded = try {
                withContext(Dispatchers.IO) { model.loadMangaChapterImages(next, media.selected!!) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                logError(e)
                false
            }
            card.isVisible = false
            if (!loaded) snackString(getString(R.string.chapter_load_failed, number))
        }
    }

    /**
     * Whether a paged page may be drawn wider than "the whole page on screen" allows: a fit-width
     * page fit, in the paged layout read sideways (read up and down, panning within a page would
     * fight the page turns). Pages are then decoded for the full width of the screen.
     */
    val fitsPageWidth: Boolean
        get() = defaultSettings.layout == PAGED &&
            (defaultSettings.direction == LEFT_TO_RIGHT || defaultSettings.direction == RIGHT_TO_LEFT) &&
            defaultSettings.pageFit != CurrentReaderSettings.PageFits.SCREEN.ordinal

    /** How much of the screen a volume or arrow key scrolls a scrolling layout by. */
    private val KEY_SCROLL_FRACTION = 0.8f

    fun <T> dualPage(callback: () -> T): T? {
        return when (defaultSettings.dualPageMode) {
            No -> null
            Automatic -> {
                val orientation = resources.configuration.orientation
                if (orientation == Configuration.ORIENTATION_LANDSCAPE) callback.invoke()
                else null
            }

            Force -> callback.invoke()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun applySettings() {
        // A chapter opening (or the reader rebuilt): its first page goes ahead of the rest again.
        if (openingPage.isCompleted) openingPage = kotlinx.coroutines.CompletableDeferred()

        saveReaderSettings("${media.id}_current_settings", defaultSettings)
        applyPageFilters()
        hideSystemBars()
        // Crop borders changes what every image's edges look like, and so everything worked out
        // from them; nothing else here does.
        val analysis = "${defaultSettings.cropBorders}|${defaultSettings.cropBorderThreshold}"
        if (analysis != analysisKey) {
            analysisKey = analysis
            PageEdges.clear()
            pageMaps.clear()
            pageScans.values.forEach { it.cancel() }
            pageScans.clear()
        }
        watchProfiles()

        // handleController only lays the slider out when the controls come up; a settings change
        // made with them up has to reach it too. Posted: its size comes from the container's.
        binding.mangaReaderSliderContainer.post { layoutSlider() }

        // Reset multi-chapter tracking state
        lastTrackedChapterIndex = -1
        multiChapterLoading = false

        // Show autoscroll control only for Continuous layout
        binding.mangaReaderAutoscroll.visibility = if (defaultSettings.layout == CurrentReaderSettings.Layouts.CONTINUOUS) View.VISIBLE else View.GONE
        if (autoscrollOn && defaultSettings.layout != CurrentReaderSettings.Layouts.CONTINUOUS) {
            // stop and clear preference when switching away from continuous
            stopAutoscroll()
            PrefManager.setVal(PrefName.AutoScrollEnabled, false)
        }

        // Every page reaches its view already decoded, in full 32-bit colour; there is no bitmap
        // format left to choose (the old "True colours" switch only ever set one for decodes
        // SubsamplingScaleImageView did itself, and it does none).

        //keep screen On
        if (defaultSettings.keepScreenOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        //lock screen rotation
        requestedOrientation = if (defaultSettings.lockRotation)
            ActivityInfo.SCREEN_ORIENTATION_LOCKED
        else
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED

        binding.mangaReaderPager.unregisterOnPageChangeCallback(pageChangeCallback)

        currentChapterPage = savedPage()
        // The image the saved page starts in, and its pair in a two-page spread.
        openingUrls = (0 until (dualPage { 2 } ?: 1)).mapNotNull { i ->
            chapter.images().getOrNull((currentChapterPage - 1 + i).toInt())?.url?.url?.takeIf { it.isNotEmpty() }
        }.toSet()
        val pageMap = activePageMap

        val chapImages = if (directionPagedBT) {
            chapter.images().reversed()
        } else {
            chapter.images()
        }

        maxChapterPage = 0
        if (chapImages.isNotEmpty()) {
            maxChapterPage = pageMap?.pages?.size?.toLong() ?: chapImages.size.toLong()
            // Images, like the saved page itself; see savedPage.
            if (media.id >= 0) PrefManager.setCustomVal("${media.id}_${chapter.number}_max", chapImages.size.toLong())

            imageAdapter = dualPage { DualPageAdapter(this, chapter, pageMap) }
                ?: ImageAdapter(this, chapter, pageMap)

            if (maxChapterPage > 1) {
                binding.mangaReaderSlider.apply {
                    visibility = View.VISIBLE
                    valueTo = maxChapterPage.toFloat()
                    value = clamp(currentChapterPage.toFloat(), 1f, valueTo)
                }
            } else {
                binding.mangaReaderSlider.visibility = View.GONE
            }
            binding.mangaReaderPageNumber.text =
                if (defaultSettings.hidePageNumbers) "" else "${currentChapterPage}/$maxChapterPage"

        }

        val currentPage = if (directionPagedBT) {
            maxChapterPage - currentChapterPage + 1
        } else {
            currentChapterPage
        }.toInt()

        if ((defaultSettings.direction == TOP_TO_BOTTOM || defaultSettings.direction == BOTTOM_TO_TOP)) {
            binding.mangaReaderSwipy.vertical = true
            if (defaultSettings.direction == TOP_TO_BOTTOM) {
                binding.mangaReaderNextChap.text =
                    chaptersTitleArr.getOrNull(currentChapterIndex + 1) ?: ""
                binding.mangaReaderPrevChap.text =
                    chaptersTitleArr.getOrNull(currentChapterIndex - 1) ?: ""
                binding.BottomSwipeText.text = chaptersTitleArr.getOrNull(currentChapterIndex + 1)
                    ?: getString(R.string.no_chapter)
                binding.TopSwipeText.text = chaptersTitleArr.getOrNull(currentChapterIndex - 1)
                    ?: getString(R.string.no_chapter)
                binding.mangaReaderSwipy.onTopSwiped = {
                    binding.mangaReaderPreviousChapter.performClick()
                }
                binding.mangaReaderSwipy.onBottomSwiped = {
                    binding.mangaReaderNextChapter.performClick()
                }
            } else {
                binding.mangaReaderNextChap.text =
                    chaptersTitleArr.getOrNull(currentChapterIndex - 1) ?: ""
                binding.mangaReaderPrevChap.text =
                    chaptersTitleArr.getOrNull(currentChapterIndex + 1) ?: ""
                binding.BottomSwipeText.text = chaptersTitleArr.getOrNull(currentChapterIndex - 1)
                    ?: getString(R.string.no_chapter)
                binding.TopSwipeText.text = chaptersTitleArr.getOrNull(currentChapterIndex + 1)
                    ?: getString(R.string.no_chapter)
                binding.mangaReaderSwipy.onTopSwiped = {
                    binding.mangaReaderPreviousChapter.performClick()
                }
                binding.mangaReaderSwipy.onBottomSwiped = {
                    binding.mangaReaderNextChapter.performClick()
                }
            }
            binding.mangaReaderSwipy.topBeingSwiped = { value ->
                binding.TopSwipeContainer.apply {
                    alpha = value
                    translationY = -height.dp * (1 - min(value, 1f))
                }
            }
            binding.mangaReaderSwipy.bottomBeingSwiped = { value ->
                binding.BottomSwipeContainer.apply {
                    alpha = value
                    translationY = height.dp * (1 - min(value, 1f))
                }
            }
        } else {
            binding.mangaReaderSwipy.vertical = false
            if (defaultSettings.direction == RIGHT_TO_LEFT) {
                binding.mangaReaderNextChap.text =
                    chaptersTitleArr.getOrNull(currentChapterIndex - 1) ?: ""
                binding.mangaReaderPrevChap.text =
                    chaptersTitleArr.getOrNull(currentChapterIndex + 1) ?: ""
                binding.LeftSwipeText.text = chaptersTitleArr.getOrNull(currentChapterIndex + 1)
                    ?: getString(R.string.no_chapter)
                binding.RightSwipeText.text = chaptersTitleArr.getOrNull(currentChapterIndex - 1)
                    ?: getString(R.string.no_chapter)
            } else {
                binding.mangaReaderNextChap.text =
                    chaptersTitleArr.getOrNull(currentChapterIndex + 1) ?: ""
                binding.mangaReaderPrevChap.text =
                    chaptersTitleArr.getOrNull(currentChapterIndex - 1) ?: ""
                binding.LeftSwipeText.text = chaptersTitleArr.getOrNull(currentChapterIndex - 1)
                    ?: getString(R.string.no_chapter)
                binding.RightSwipeText.text = chaptersTitleArr.getOrNull(currentChapterIndex + 1)
                    ?: getString(R.string.no_chapter)
            }
            binding.mangaReaderSwipy.onLeftSwiped = {
                binding.mangaReaderPreviousChapter.performClick()
            }
            binding.mangaReaderSwipy.leftBeingSwiped = { value ->
                binding.LeftSwipeContainer.apply {
                    alpha = value
                    translationX = -width.dp * (1 - min(value, 1f))
                }
            }
            binding.mangaReaderSwipy.onRightSwiped = {
                binding.mangaReaderNextChapter.performClick()
            }
            binding.mangaReaderSwipy.rightBeingSwiped = { value ->
                binding.RightSwipeContainer.apply {
                    alpha = value
                    translationX = width.dp * (1 - min(value, 1f))
                }
            }
        }

        // In continuous multi-chapter mode, disable swipy chapter changing — chapters are loaded by scrolling
        binding.mangaReaderSwipy.isEnabled = !isContinuousMultiChapter

        if (defaultSettings.layout != PAGED) {

            binding.mangaReaderRecyclerContainer.visibility = View.VISIBLE
            binding.mangaReaderRecyclerContainer.controller.settings.isRotationEnabled =
                defaultSettings.rotation

            val detector = GestureDetectorCompat(this, object : GesturesListener() {
                override fun onLongPress(e: MotionEvent) {
                    if (binding.mangaReaderRecycler.findChildViewUnder(e.x, e.y).let { child ->
                            child ?: return@let false
                            val pos = binding.mangaReaderRecycler.getChildAdapterPosition(child)
                            val callback: (ImageViewDialog) -> Unit = { dialog ->
                                lifecycleScope.launch {
                                    if (isContinuousMultiChapter) {
                                        continuousAdapter?.loadImage(pos, child as GestureFrameLayout)
                                    } else {
                                        imageAdapter?.loadImage(
                                            pos,
                                            child as GestureFrameLayout
                                        )
                                    }
                                }
                                binding.mangaReaderRecycler.performHapticFeedback(
                                    HapticFeedbackConstants.LONG_PRESS
                                )
                                dialog.dismiss()
                            }
                            if (!isContinuousMultiChapter) {
                                dualPage {
                                    val page =
                                        chapter.dualPages().getOrNull(pos) ?: return@dualPage false
                                    val nextPage = page.second
                                    if (defaultSettings.direction != LEFT_TO_RIGHT && nextPage != null)
                                        onImageLongClicked(pos * 2, nextPage, page.first, pos, callback)
                                    else
                                        onImageLongClicked(pos * 2, page.first, nextPage, pos, callback)
                                } ?: onImageLongClicked(
                                    pos,
                                    imageAdapter?.pagesAt(pos)?.firstOrNull() ?: return@let false,
                                    null,
                                    callback = callback
                                )
                            } else {
                                val item = continuousAdapter?.items?.getOrNull(pos)
                                if (item is ContinuousChapterAdapter.ReaderItem.Image) {
                                    onImageLongClicked(pos, item.image, null, callback = callback)
                                } else false
                            }
                        }
                    ) binding.mangaReaderRecycler.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    super.onLongPress(e)
                }

                override fun onSingleClick(event: MotionEvent) {
                    handleController()
                }
            })

            val manager = PreloadLinearLayoutManager(
                this,
                if (defaultSettings.direction == TOP_TO_BOTTOM || defaultSettings.direction == BOTTOM_TO_TOP)
                    RecyclerView.VERTICAL
                else
                    RecyclerView.HORIZONTAL,
                directionRLBT
            )
            val preloadAmount = defaultSettings.preloadAmount.coerceIn(4, 20)
            manager.preloadItemCount = preloadAmount

            binding.mangaReaderPager.visibility = View.GONE

            binding.mangaReaderRecycler.apply {
                clearOnScrollListeners()
                binding.mangaReaderSwipy.child = this

                if (isContinuousMultiChapter) {
                    continuousAdapter = ContinuousChapterAdapter(
                        this@MangaReaderActivity,
                        chapter,
                        currentChapterIndex,
                        chaptersTitleArr,
                        ::pageMapOf,
                    )
                    adapter = continuousAdapter
                } else {
                    continuousAdapter = null
                    adapter = imageAdapter
                }

                prefetcher?.cancel()
                cancelPagedWarmer()
                prefetcher = if (isContinuousMultiChapter) {
                    PagePrefetcher(
                        this@MangaReaderActivity,
                        ContinuousChapterAdapter.MAX_PAGE_HEIGHT
                    ) { position ->
                        listOfNotNull(
                            (continuousAdapter?.items?.getOrNull(position)
                                    as? ContinuousChapterAdapter.ReaderItem.Image)?.image
                        )
                    }
                } else {
                    PagePrefetcher(this@MangaReaderActivity, null) { position ->
                        imageAdapter?.pagesAt(position).orEmpty()
                    }
                }

                layoutManager = manager
                setOnTouchListener { _, event ->
                    if (event != null)
                        tryWith { detector.onTouchEvent(event) } ?: false
                    else false
                }

                manager.setStackFromEnd(defaultSettings.direction == BOTTOM_TO_TOP)

                addOnScrollListener(object : RecyclerView.OnScrollListener() {
                    override fun onScrolled(v: RecyclerView, dx: Int, dy: Int) {
                        val visible = mostVisibleItemPosition(v, manager)
                        prefetcher?.warmAfter(visible, preloadAmount)
                        if (isContinuousMultiChapter) {
                            handleContinuousMultiChapterScroll(v, manager)
                        } else {
                            defaultSettings.apply {
                                if (
                                    ((direction == TOP_TO_BOTTOM || direction == BOTTOM_TO_TOP)
                                            && (!v.canScrollVertically(-1) || !v.canScrollVertically(1)))
                                    ||
                                    ((direction == LEFT_TO_RIGHT || direction == RIGHT_TO_LEFT)
                                            && (!v.canScrollHorizontally(-1) || !v.canScrollHorizontally(
                                        1
                                    )))
                                ) {
                                    handleController(true)
                                } else if (!autoscrollOn) handleController(false)
                            }
                            updatePageNumber(visible.toLong() * (dualPage { 2 } ?: 1) + 1)
                        }
                        scheduleAutoTranslation()
                        super.onScrolled(v, dx, dy)
                    }
                })
                if ((defaultSettings.direction == TOP_TO_BOTTOM || defaultSettings.direction == BOTTOM_TO_TOP))
                    updatePadding(0, 128f.px, 0, 128f.px)
                else
                    updatePadding(128f.px, 0, 128f.px, 0)

                snapHelper.attachToRecyclerView(
                    if (defaultSettings.layout == CONTINUOUS_PAGED) this
                    else null
                )

                // Most of a screen at a time, whatever its size: a fixed 500 px was a nudge on a
                // tablet and nearly a page on a small phone. A sliver stays in view to read on from.
                onVolumeUp = {
                    if ((defaultSettings.direction == TOP_TO_BOTTOM || defaultSettings.direction == BOTTOM_TO_TOP))
                        smoothScrollBy(0, -(height * KEY_SCROLL_FRACTION).toInt())
                    else
                        smoothScrollBy(-(width * KEY_SCROLL_FRACTION).toInt(), 0)
                }

                onVolumeDown = {
                    if ((defaultSettings.direction == TOP_TO_BOTTOM || defaultSettings.direction == BOTTOM_TO_TOP))
                        smoothScrollBy(0, (height * KEY_SCROLL_FRACTION).toInt())
                    else
                        smoothScrollBy((width * KEY_SCROLL_FRACTION).toInt(), 0)
                }

                val startPosition = if (!isContinuousMultiChapter) {
                    currentPage / (dualPage { 2 } ?: 1) - 1
                } else {
                    val startOfChapter = continuousAdapter?.getChapterStartPosition(currentChapterIndex) ?: 0
                    (startOfChapter + (currentChapterPage.toInt() - 1)).coerceAtLeast(0)
                }
                scrollToPosition(startPosition)
                // Nothing has scrolled yet, so this is the only thing that gets the pages below the
                // opening one moving; from here on the scroll listener keeps the window updated.
                prefetcher?.warmAfter(startPosition, preloadAmount)
            }
        } else {
            binding.mangaReaderRecyclerContainer.visibility = View.GONE
            // ViewPager2 keeps its neighbours bound on its own (offscreenPageLimit below), so the
            // prefetcher has no job here — and a leftover one would keep fetching for a recycler
            // that is no longer on screen.
            prefetcher?.cancel()
            prefetcher = null
            // A new chapter's positions mean other pages: an old warm in flight would fetch those.
            cancelPagedWarmer()
            binding.mangaReaderPager.apply {
                binding.mangaReaderSwipy.child = this
                visibility = View.VISIBLE

                if (isContinuousMultiChapter) {
                    continuousAdapter = ContinuousChapterAdapter(
                        this@MangaReaderActivity,
                        chapter,
                        currentChapterIndex,
                        chaptersTitleArr,
                        ::pageMapOf,
                    )
                    adapter = continuousAdapter
                } else {
                    continuousAdapter = null
                    adapter = imageAdapter
                }

                layoutDirection =
                    if (directionRLBT) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
                orientation =
                    if (defaultSettings.direction == LEFT_TO_RIGHT || defaultSettings.direction == RIGHT_TO_LEFT)
                        ViewPager2.ORIENTATION_HORIZONTAL
                    else ViewPager2.ORIENTATION_VERTICAL
                registerOnPageChangeCallback(pageChangeCallback)
                // Pages either side of the current one that ViewPager2 keeps bound, and therefore
                // decoded and held. This was 5 — eleven full-resolution pages resident at once,
                // which on a 1080p screen is up to 41 MB each and on its own enough to exhaust the
                // heap before any cache or prefetch window is counted. Two keeps the neighbours a
                // swipe can reach ready without that: a page a little further out is in MangaCache
                // or Glide's memory cache by the time it is bound, so re-binding it is a cache read
                // rather than a fetch, and the bitmap is only held for as long as it is near.
                offscreenPageLimit = 2

                if (!isContinuousMultiChapter) {
                    setCurrentItem(currentPage / (dualPage { 2 } ?: 1) - 1, false)
                } else {
                    val startOfChapter = continuousAdapter?.getChapterStartPosition(currentChapterIndex)
                        ?: continuousAdapter?.firstImagePosition() ?: 0
                    val target = (startOfChapter + (currentChapterPage.toInt() - 1)).coerceAtLeast(0)
                    setCurrentItem(target, false)
                }
            }
            onVolumeUp = {
                if (!scrollCurrentPage(forward = false)) binding.mangaReaderPager.currentItem -= 1
            }
            onVolumeDown = {
                if (!scrollCurrentPage(forward = true)) binding.mangaReaderPager.currentItem += 1
            }
        }
        startPageScan()
    }

    private var onVolumeUp: (() -> Unit)? = null
    private var onVolumeDown: (() -> Unit)? = null
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        return when (event.keyCode) {
            KEYCODE_VOLUME_UP, KEYCODE_DPAD_UP, KEYCODE_PAGE_UP -> {
                if (event.keyCode == KEYCODE_VOLUME_UP)
                    if (!defaultSettings.volumeButtons)
                        return false
                if (event.action == ACTION_DOWN) {
                    onVolumeUp?.invoke()
                    true
                } else false
            }

            KEYCODE_VOLUME_DOWN, KEYCODE_DPAD_DOWN, KEYCODE_PAGE_DOWN -> {
                if (event.keyCode == KEYCODE_VOLUME_DOWN)
                    if (!defaultSettings.volumeButtons)
                        return false
                if (event.action == ACTION_DOWN) {
                    onVolumeDown?.invoke()
                    true
                } else false
            }

            else -> {
                super.dispatchKeyEvent(event)
            }
        }
    }

    private val pageChangeCallback = object : ViewPager2.OnPageChangeCallback() {
        override fun onPageSelected(position: Int) {
            if (isContinuousMultiChapter) {
                handlePagedMultiChapterPage(position)
            } else {
                updatePageNumber(position.toLong() * (dualPage { 2 } ?: 1) + 1)
                handleController(position == 0 || position + 1 >= maxChapterPage)
            }
            // The paged layout has no scroll listener, so this is where automatic translation
            // learns that the page has changed.
            scheduleAutoTranslation()
            super.onPageSelected(position)
        }
    }

    private val overshoot = OvershootInterpolator(1.4f)

    /** How far the bars slide as they come and go: a distance, not a pixel count. */
    private val chromeSlide get() = 48f * resources.displayMetrics.density
    private var controllerDuration by Delegates.notNull<Long>()
    private val hideControls = Runnable {
        if (!isContVisible) {
            binding.mangaReaderCont.visibility = View.GONE
            isAnimating = false
        }
    }

    fun gone() {
        binding.mangaReaderCont.removeCallbacks(hideControls)
        binding.mangaReaderCont.postDelayed(hideControls, controllerDuration)
    }

    enum class PressPos {
        LEFT, RIGHT, CENTER
    }

    /** The page filters; see [ReaderPageFilters]. */
    fun applyPageFilters() = ReaderPageFilters.apply(binding)

    /** The page slider set up as the settings say: hidden, or along the bottom or the side. */
    private fun layoutSlider() {
        if (defaultSettings.horizontalScrollBar) {
            binding.mangaReaderSliderContainer.updateLayoutParams {
                height = ViewGroup.LayoutParams.WRAP_CONTENT
                width = ViewGroup.LayoutParams.WRAP_CONTENT
            }
            binding.mangaReaderSlider.apply {
                updateLayoutParams<ViewGroup.MarginLayoutParams> {
                    width = ViewGroup.LayoutParams.MATCH_PARENT
                }
                rotation = 0f
            }
        } else {
            binding.mangaReaderSliderContainer.updateLayoutParams {
                height = ViewGroup.LayoutParams.MATCH_PARENT
                width = 48f.px
            }
            binding.mangaReaderSlider.apply {
                updateLayoutParams {
                    width = binding.mangaReaderSliderContainer.height - 16f.px
                }
                rotation = 90f
            }
        }
        binding.mangaReaderSliderContainer.visibility =
            if (defaultSettings.hideScrollBar) View.GONE else View.VISIBLE
        binding.mangaReaderSlider.layoutDirection =
            if (directionRLBT) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
    }

    fun handleController(shouldShow: Boolean? = null, event: MotionEvent? = null) {
        var pressLocation = PressPos.CENTER
        if (!sliding) {
            if (event != null && defaultSettings.layout == PAGED) {
                if (event.action != MotionEvent.ACTION_UP) return
                // Measured against the reader, not the display: in a resizable window (WSA) or
                // split-screen the display is bigger than the reader and sits elsewhere, so screen
                // coordinates and the display's width put the turn zones in the wrong place.
                val origin = IntArray(2).also(binding.root::getLocationOnScreen)
                val x = event.rawX.toInt() - origin[0]
                val y = event.rawY.toInt() - origin[1]
                val side = TapZones.sideAt(x, y, binding.root.width, binding.root.height)
                // Screen sides become directions: a right-to-left book turns forward on the left.
                // Custom zones are already directions — a box marked Back always goes back.
                val rtl = defaultSettings.direction == RIGHT_TO_LEFT &&
                    PrefManager.getVal<Int>(PrefName.ReaderTapZones) != 4
                pressLocation = when (side) {
                    PressPos.LEFT -> if (rtl) PressPos.RIGHT else PressPos.LEFT
                    PressPos.RIGHT -> if (rtl) PressPos.LEFT else PressPos.RIGHT
                    PressPos.CENTER -> PressPos.CENTER
                }
            }

            // if pressLocation is left or right go to previous or next page (paged mode only)
            if (pressLocation == PressPos.LEFT) {
                // A fit-width page first shows the rest of itself, then turns.
                if (scrollCurrentPage(forward = false)) return

                if (binding.mangaReaderPager.currentItem > 0) {
                    //if  the current images zoomed in, go back to normal before going to previous page
                    if (imageAdapter?.isZoomed() == true) {
                        imageAdapter?.setZoom(1f)
                    }
                    binding.mangaReaderPager.currentItem -= 1
                    return
                }

            } else if (pressLocation == PressPos.RIGHT) {
                if (scrollCurrentPage(forward = true)) return
                val maxItems = binding.mangaReaderPager.adapter?.itemCount ?: 1
                if (onChapterEndPage()) {
                    openNextChapter?.invoke()
                    return
                }
                if (binding.mangaReaderPager.currentItem < maxItems - 1) {
                    //if  the current images zoomed in, go back to normal before going to next page
                    if (imageAdapter?.isZoomed() == true) {
                        imageAdapter?.setZoom(1f)
                    }
                    //if right to left, go to previous page
                    binding.mangaReaderPager.currentItem += 1
                    return
                }
            }

            // The scroll listener calls this on every frame; with nothing to change, it must not
            // touch the layout — every call used to lay the slider out again.
            if (shouldShow != null && shouldShow == isContVisible) return
            if (!PrefManager.getVal<Boolean>(PrefName.ShowSystemBars)) {
                hideSystemBars()
                checkNotch()
            }
            layoutSlider()
            shouldShow?.apply { isContVisible = !this }
            if (isContVisible) {
                isContVisible = false
                if (!isAnimating) {
                    isAnimating = true
                    ObjectAnimator.ofFloat(binding.mangaReaderCont, "alpha", 1f, 0f)
                        .setDuration(controllerDuration).start()
                    ObjectAnimator.ofFloat(
                        binding.mangaReaderBottomLayout,
                        "translationY",
                        0f,
                        chromeSlide
                    )
                        .apply { interpolator = overshoot;duration = controllerDuration;start() }
                    ObjectAnimator.ofFloat(binding.mangaReaderTopLayout, "translationY", 0f, -chromeSlide)
                        .apply { interpolator = overshoot;duration = controllerDuration;start() }
                }
                gone()
            } else {
                isContVisible = true
                binding.mangaReaderCont.visibility = View.VISIBLE
                ObjectAnimator.ofFloat(binding.mangaReaderCont, "alpha", 0f, 1f)
                    .setDuration(controllerDuration).start()
                ObjectAnimator.ofFloat(binding.mangaReaderTopLayout, "translationY", -chromeSlide, 0f)
                    .apply { interpolator = overshoot;duration = controllerDuration;start() }
                ObjectAnimator.ofFloat(binding.mangaReaderBottomLayout, "translationY", chromeSlide, 0f)
                    .apply { interpolator = overshoot;duration = controllerDuration;start() }
            }
        }
    }

    /**
     * The item occupying the largest visible span along the scroll axis — a better proxy for
     * "the page being read" than [PreloadLinearLayoutManager.findLastVisibleItemPosition], which
     * returns whichever item has even a single pixel peeking in at the trailing edge.
     */
    private fun mostVisibleItemPosition(
        recyclerView: RecyclerView,
        manager: PreloadLinearLayoutManager
    ): Int {
        val first = manager.findFirstVisibleItemPosition()
        val last = manager.findLastVisibleItemPosition()
        if (first < 0 || last < 0) return last
        if (first == last) return first

        val vertical = manager.orientation == RecyclerView.VERTICAL
        val viewportStart = if (vertical) recyclerView.paddingTop else recyclerView.paddingLeft
        val viewportEnd = if (vertical)
            recyclerView.height - recyclerView.paddingBottom
        else
            recyclerView.width - recyclerView.paddingRight

        var bestPosition = first
        var bestVisibleSpan = -1
        for (pos in first..last) {
            val child = manager.findViewByPosition(pos) ?: continue
            val childStart = if (vertical) child.top else child.left
            val childEnd = if (vertical) child.bottom else child.right
            val visibleSpan = min(childEnd, viewportEnd) - max(childStart, viewportStart)
            if (visibleSpan > bestVisibleSpan) {
                bestVisibleSpan = visibleSpan
                bestPosition = pos
            }
        }
        return bestPosition
    }

    private var loading = false
    fun updatePageNumber(pageNumber: Long) {
        var page = pageNumber
        if (directionPagedBT) {
            page = maxChapterPage - pageNumber + 1
        }
        // The end-of-chapter page comes after the last: it reads as the last, and is never saved
        // as a page past the end.
        if (maxChapterPage > 0) page = page.coerceIn(1, maxChapterPage)
        if (currentChapterPage != page) {
            currentChapterPage = page
            savePage(page)
            binding.mangaReaderPageNumber.text =
                if (defaultSettings.hidePageNumbers) "" else "${currentChapterPage}/$maxChapterPage"
            if (!sliding) binding.mangaReaderSlider.apply {
                value = clamp(currentChapterPage.toFloat(), 1f, valueTo)
            }
        }
        if (maxChapterPage - currentChapterPage <= 1 && !loading && !isContinuousMultiChapter)
            scope.launch(Dispatchers.IO) {
                loading = true
                val nextKey = chaptersArr.getOrNull(currentChapterIndex + 1) ?: return@launch
                val nextChapter = chapters[nextKey] ?: return@launch
                val isPremium = (nextChapter.title?.contains("🔒") == true) || nextChapter.number.contains("🔒")
                if (!isPremium) {
                    model.loadMangaChapterImages(nextChapter, media.selected!!, false)
                }
                loading = false
            }
    }

    // ---- Continuous Multi-Chapter Mode ----

    private var multiChapterLoading = false
    private var lastTrackedChapterIndex = -1


    private fun handleContinuousMultiChapterScroll(
        v: RecyclerView,
        manager: PreloadLinearLayoutManager
    ) {
        val adapter = continuousAdapter ?: return
        val lastVisible = manager.findLastVisibleItemPosition()
        val firstVisible = manager.findFirstVisibleItemPosition()
        if (lastVisible < 0) return

        // Show controller at boundaries
        defaultSettings.apply {
            if (
                ((direction == TOP_TO_BOTTOM || direction == BOTTOM_TO_TOP)
                        && (!v.canScrollVertically(-1) || !v.canScrollVertically(1)))
                ||
                ((direction == LEFT_TO_RIGHT || direction == RIGHT_TO_LEFT)
                        && (!v.canScrollHorizontally(-1) || !v.canScrollHorizontally(1)))
            ) {
                // Show boundary messages
                if (!v.canScrollVertically(-1) || !v.canScrollHorizontally(-1)) {
                    // At the very top/left — check if there's a previous chapter to load
                    val firstChapterIdx = adapter.items.filterIsInstance<ContinuousChapterAdapter.ReaderItem.Image>()
                        .firstOrNull()?.chapterIndex ?: currentChapterIndex
                    if (firstChapterIdx <= 0 || chaptersArr.getOrNull(firstChapterIdx - 1) == null) {
                        if (!multiChapterLoading) {
                            adapter.addStartBoundary(getString(R.string.no_previous_chapter))
                        }
                    } else if (!multiChapterLoading) {
                        loadPreviousChapterInContinuous(firstChapterIdx - 1)
                    }
                }
                if (!v.canScrollVertically(1) || !v.canScrollHorizontally(1)) {
                    val lastChapterIdx = adapter.items.filterIsInstance<ContinuousChapterAdapter.ReaderItem.Image>()
                        .lastOrNull()?.chapterIndex ?: currentChapterIndex
                    if (lastChapterIdx >= chaptersArr.size - 1 || chaptersArr.getOrNull(lastChapterIdx + 1) == null) {
                        if (!multiChapterLoading) {
                            adapter.addEndBoundary(getString(R.string.no_next_chapter))
                        }
                    }
                }
                handleController(true)
            } else if (!autoscrollOn) handleController(false)
        }

        // Track current chapter/page based on whichever Image occupies the most of the screen
        // (skip Transition/Boundary so progress keeps tracking the chapter when those non-image
        // items are on screen). Using the most-visible item rather than the last-visible one
        // avoids flipping the indicator onto the next page/chapter while it's still just a sliver
        // peeking in at the trailing edge.
        val mostVisible = mostVisibleItemPosition(v, manager)
        val refPos = adapter.lastImagePositionAtOrBefore(mostVisible)
        val visibleChapterIdx = if (refPos >= 0) adapter.getChapterIndexAt(refPos) else null
        if (visibleChapterIdx != null && visibleChapterIdx != lastTrackedChapterIndex) {
            // Chapter changed — update progress for the previous chapter only when moving forward
            if (lastTrackedChapterIndex >= 0 && visibleChapterIdx > lastTrackedChapterIndex) {
                val prevKey = chaptersArr.getOrNull(lastTrackedChapterIndex)
                val prevChap = if (prevKey != null) chapters[prevKey] else null
                if (prevChap != null) {
                    progress.chapterFinished(prevChap, lastTrackedChapterIndex)
                }
            }
            lastTrackedChapterIndex = visibleChapterIdx

            // Update currentChapterIndex and related UI
            currentChapterIndex = visibleChapterIdx
            val key = chaptersArr.getOrNull(visibleChapterIdx)
            val currentChap = if (key != null) chapters[key] else null
            if (currentChap != null) {
                chapter = currentChap
                media.manga!!.selectedChapter = chapter
                if (media.id >= 0) PrefManager.setCustomVal("${media.id}_current_chp", chapter.number)
                // Images, like the saved page itself; see savedPage.
                if (media.id >= 0 && chapter.images().isNotEmpty()) {
                    PrefManager.setCustomVal("${media.id}_${chapter.number}_max", chapter.images().size.toLong())
                }
                binding.mangaReaderChapterSelect.setSelection(currentChapterIndex)
                updateChapterNavigationText()
                updateDiscordRPC(currentChap)
            }
        }

        // Update page number within current chapter (use the last image, not boundary/transition)
        val pageInChapter = if (refPos >= 0) adapter.getPageInChapter(refPos) else 0
        val totalPages = adapter.getPageCountForChapter(visibleChapterIdx ?: currentChapterIndex)
        if (totalPages > 0) {
            maxChapterPage = totalPages.toLong()
            val newPage = pageInChapter.toLong()
            if (currentChapterPage != newPage && newPage > 0) {
                currentChapterPage = newPage
                savePage(currentChapterPage)
            }
            binding.mangaReaderPageNumber.text =
                if (defaultSettings.hidePageNumbers) "" else "$pageInChapter/$totalPages"
            if (!sliding && totalPages > 1) {
                binding.mangaReaderSlider.apply {
                    visibility = View.VISIBLE
                    valueTo = totalPages.toFloat()
                    value = androidx.core.math.MathUtils.clamp(pageInChapter.toFloat(), 1f, valueTo)
                }
            }
        }

        // Preload next chapter when near the end
        val itemsRemaining = adapter.itemCount - lastVisible
        if (itemsRemaining <= 5 && !multiChapterLoading) {
            val lastLoadedChapterIdx = adapter.lastLoadedChapterIdx
            val nextIdx = lastLoadedChapterIdx + 1
            val nextKey = chaptersArr.getOrNull(nextIdx)
            if (nextIdx < chaptersArr.size && nextKey != null && !adapter.isChapterLoaded(nextIdx) && !adapter.isChapterLoaded(nextKey)) {
                loadNextChapterInContinuous(nextIdx)
            } else if (nextIdx >= chaptersArr.size) {
                adapter.addEndBoundary(getString(R.string.no_next_chapter))
            }
        }

        // Preload previous chapter when near the beginning
        if (firstVisible <= 3 && !multiChapterLoading) {
            val firstLoadedChapterIdx = adapter.firstLoadedChapterIdx
            val prevIdx = firstLoadedChapterIdx - 1
            val prevKey = chaptersArr.getOrNull(prevIdx)
            if (prevIdx >= 0 && prevKey != null && !adapter.isChapterLoaded(prevIdx) && !adapter.isChapterLoaded(prevKey)) {
                loadPreviousChapterInContinuous(prevIdx)
            }
        }
    }

    /**
     * Handles multi-chapter tracking for PAGED and CONTINUOUS_PAGED layouts (ViewPager2).
     * Called from pageChangeCallback when multi-chapter mode is active.
     */
    private fun handlePagedMultiChapterPage(position: Int) {
        val adapter = continuousAdapter ?: return

        // Track current chapter based on the last image at-or-before the visible page so
        // boundary/transition pages still resolve to the active chapter.
        val refPos = adapter.lastImagePositionAtOrBefore(position)
        val visibleChapterIdx = if (refPos >= 0) adapter.getChapterIndexAt(refPos) else null
        if (visibleChapterIdx != null && visibleChapterIdx != lastTrackedChapterIndex) {
            if (lastTrackedChapterIndex >= 0 && visibleChapterIdx > lastTrackedChapterIndex) {
                val prevKey = chaptersArr.getOrNull(lastTrackedChapterIndex)
                val prevChap = if (prevKey != null) chapters[prevKey] else null
                if (prevChap != null) {
                    progress.chapterFinished(prevChap, lastTrackedChapterIndex)
                }
            }
            lastTrackedChapterIndex = visibleChapterIdx

            currentChapterIndex = visibleChapterIdx
            val key = chaptersArr.getOrNull(visibleChapterIdx)
            val currentChap = if (key != null) chapters[key] else null
            if (currentChap != null) {
                chapter = currentChap
                media.manga!!.selectedChapter = chapter
                if (media.id >= 0) PrefManager.setCustomVal("${media.id}_current_chp", chapter.number)
                // Images, like the saved page itself; see savedPage.
                if (media.id >= 0 && chapter.images().isNotEmpty()) {
                    PrefManager.setCustomVal("${media.id}_${chapter.number}_max", chapter.images().size.toLong())
                }
                binding.mangaReaderChapterSelect.setSelection(currentChapterIndex)
                updateChapterNavigationText()
                updateDiscordRPC(currentChap)
            }
        }

        // Update page number within current chapter (use the last image, not boundary/transition)
        val pageInChapter = if (refPos >= 0) adapter.getPageInChapter(refPos) else 0
        val totalPages = adapter.getPageCountForChapter(visibleChapterIdx ?: currentChapterIndex)
        if (totalPages > 0) {
            maxChapterPage = totalPages.toLong()
            val newPage = pageInChapter.toLong()
            if (currentChapterPage != newPage && newPage > 0) {
                currentChapterPage = newPage
                savePage(currentChapterPage)
            }
            binding.mangaReaderPageNumber.text =
                if (defaultSettings.hidePageNumbers) "" else "$pageInChapter/$totalPages"
            if (!sliding && totalPages > 1) {
                binding.mangaReaderSlider.apply {
                    visibility = View.VISIBLE
                    valueTo = totalPages.toFloat()
                    value = androidx.core.math.MathUtils.clamp(pageInChapter.toFloat(), 1f, valueTo)
                }
            }
        }

        // Show controller at first/last pages
        handleController(position == 0 || position + 1 >= adapter.itemCount)

        // Add boundary items at edges
        if (position == 0) {
            val firstChapterIdx = adapter.items.filterIsInstance<ContinuousChapterAdapter.ReaderItem.Image>()
                .firstOrNull()?.chapterIndex ?: currentChapterIndex
            if (firstChapterIdx <= 0 || chaptersArr.getOrNull(firstChapterIdx - 1) == null) {
                if (!multiChapterLoading) {
                    adapter.addStartBoundary(getString(R.string.no_previous_chapter))
                }
            } else if (!multiChapterLoading) {
                loadPreviousChapterInContinuous(firstChapterIdx - 1)
            }
        }

        // Preload next chapter when near the end
        val itemsRemaining = adapter.itemCount - position
        if (itemsRemaining <= 3 && !multiChapterLoading) {
            val lastLoadedChapterIdx = adapter.lastLoadedChapterIdx
            val nextIdx = lastLoadedChapterIdx + 1
            val nextKey = chaptersArr.getOrNull(nextIdx)
            if (nextIdx < chaptersArr.size && nextKey != null && !adapter.isChapterLoaded(nextIdx) && !adapter.isChapterLoaded(nextKey)) {
                loadNextChapterInContinuous(nextIdx)
            } else if (nextIdx >= chaptersArr.size) {
                adapter.addEndBoundary(getString(R.string.no_next_chapter))
            }
        }

        // Preload previous chapter when near the beginning
        if (position <= 2 && !multiChapterLoading) {
            val firstLoadedChapterIdx = adapter.firstLoadedChapterIdx
            val prevIdx = firstLoadedChapterIdx - 1
            val prevKey = chaptersArr.getOrNull(prevIdx)
            if (prevIdx >= 0 && prevKey != null && !adapter.isChapterLoaded(prevIdx) && !adapter.isChapterLoaded(prevKey)) {
                loadPreviousChapterInContinuous(prevIdx)
            }
        }
    }

    /** The chapter on Discord, and when it started showing — the elapsed time Discord counts up from. */
    private var rpcChapter: ani.dantotsu.media.manga.MangaChapter? = null
    private var rpcChapterStartedAt = 0L

    /**
     * Publishes [chap] as what's being read. Called again for the same chapter keeps its elapsed
     * time; a new chapter starts it over.
     */
    private fun updateDiscordRPC(chap: ani.dantotsu.media.manga.MangaChapter) {
        if (rpcChapter?.uniqueNumber() != chap.uniqueNumber() || rpcChapterStartedAt == 0L) {
            rpcChapterStartedAt = System.currentTimeMillis()
            // Here because this is where a chapter becomes the one being read, in every mode.
            WatchHistory.record(media, MediaType.MANGA, chap.number, chap.title)
        }
        rpcChapter = chap
        val context = this
        if (!RPCManager.isAllowed(context)) return
        lifecycleScope.launch {
            val source = PresenceSources.forMedia(media, model.mangaReadSources)
            val rpcData = RPC.Companion.RPCData(
                applicationId = Discord.application_Id,
                kind = RPC.Kind.MANGA,
                type = RPC.Type.WATCHING,
                activityName = media.userPreferredName,
                details = chap.title?.takeIf { it.isNotEmpty() }
                    ?: if (media.id < 0) "Chapter ${chap.number}" else chap.number,
                // An extension-only entry has no known total, so its chapter line would only
                // ever read "/??" — the chapter itself is already in the line above.
                state = if (media.id < 0) null
                else "Chapter ${chap.number}/${media.manga?.totalChapters ?: "??"}",
                largeImage = media.cover?.let { cover ->
                    RPC.Link(media.userPreferredName, cover)
                },
                smallImage = null,
                // No end: a chapter has no fixed length, so Discord shows time elapsed instead.
                startTimestamp = rpcChapterStartedAt,
                source = source,
            )
            RPCManager.setPresence(context, rpcData)
        }
    }

    // Out of sight is not being read: the presence goes while the reader is in the background,
    // and comes back — its elapsed time restarted — when the reader does.
    override fun onStart() {
        super.onStart()
        rpcChapter?.let {
            rpcChapterStartedAt = 0L
            updateDiscordRPC(it)
        }
    }

    override fun onStop() {
        RPCManager.clearPresence(this, RPC.Kind.MANGA)
        super.onStop()
    }

    private fun loadNextChapterInContinuous(nextIdx: Int) {
        val adapter = continuousAdapter ?: return
        val nextKey = chaptersArr.getOrNull(nextIdx) ?: return
        val nextChapter = chapters[nextKey] ?: return
        val isPremium = (nextChapter.title?.contains("🔒") == true) || nextChapter.number.contains("🔒")
        if (isPremium) return

        multiChapterLoading = true
        scope.launch(Dispatchers.IO) {
            val loaded = model.loadMangaChapterImages(nextChapter, media.selected!!, false)
            if (loaded) {
                val missing = countMissingChapters(nextIdx - 1, nextIdx)
                scope.launch(Dispatchers.Main) {
                    adapter.appendChapter(nextChapter, nextIdx, missing)
                    multiChapterLoading = false
                    startPageScan(nextChapter)
                }
            } else {
                multiChapterLoading = false
            }
        }
    }

    private fun loadPreviousChapterInContinuous(prevIdx: Int) {
        val adapter = continuousAdapter ?: return
        val prevKey = chaptersArr.getOrNull(prevIdx) ?: return
        val prevChapter = chapters[prevKey] ?: return
        val isPremium = (prevChapter.title?.contains("🔒") == true) || prevChapter.number.contains("🔒")
        if (isPremium) return

        multiChapterLoading = true
        scope.launch(Dispatchers.IO) {
            val loaded = model.loadMangaChapterImages(prevChapter, media.selected!!, false)
            if (loaded) {
                val missing = countMissingChapters(prevIdx, prevIdx + 1)
                scope.launch(Dispatchers.Main) {
                    if (defaultSettings.layout != CurrentReaderSettings.Layouts.PAGED) {
                        val layoutManager = binding.mangaReaderRecycler.layoutManager as? PreloadLinearLayoutManager
                        val firstVisiblePos = layoutManager?.findFirstVisibleItemPosition() ?: 0
                        val firstVisibleView = layoutManager?.findViewByPosition(firstVisiblePos)
                        // view.top/left are RecyclerView-relative coordinates that include padding.
                        // scrollToPositionWithOffset adds paddingStart internally, so subtract it
                        // here to avoid double-counting (which would push the image below the
                        // transition and make it appear off-centre).
                        val isVertical = defaultSettings.direction == TOP_TO_BOTTOM ||
                                         defaultSettings.direction == BOTTOM_TO_TOP
                        val rawEdge = if (isVertical) firstVisibleView?.top ?: 0
                                      else firstVisibleView?.left ?: 0
                        val paddingStart = if (isVertical) binding.mangaReaderRecycler.paddingTop
                                           else binding.mangaReaderRecycler.paddingLeft
                        val offset = rawEdge - paddingStart

                        val insertedCount = adapter.prependChapter(prevChapter, prevIdx, missing)
                        layoutManager?.scrollToPositionWithOffset(firstVisiblePos + insertedCount, offset)
                    } else {
                        // ViewPager2: integer item index, no pixel offset needed
                        val currentItem = binding.mangaReaderPager.currentItem
                        val insertedCount = adapter.prependChapter(prevChapter, prevIdx, missing)
                        binding.mangaReaderPager.setCurrentItem(currentItem + insertedCount, false)
                    }
                    // Every position just moved down by a whole chapter. Automatic translation
                    // reads its direction from how the visible position changes, and that jump
                    // looks exactly like a fast scroll *forwards* — which is the opposite of what
                    // the reader just did to cause it. Dropping the anchor keeps the direction it
                    // had and re-measures from where things now are.
                    translation.resetAnchor()
                    multiChapterLoading = false
                    startPageScan(prevChapter)
                }
            } else {
                multiChapterLoading = false
            }
        }
    }
    
    fun getChapterTitle(index: Int): String {
        val key = chaptersArr.getOrNull(index) ?: return ""
        val chap = chapters[key] ?: return ""
        return "${chap.number}${if (!chap.title.isNullOrEmpty() && chap.title != "null") " : " + chap.title else ""}"
    }

    private fun countMissingChapters(fromIndex: Int, toIndex: Int): Int {
        val fromChapter = chapters[chaptersArr.getOrNull(fromIndex)]
        val toChapter = chapters[chaptersArr.getOrNull(toIndex)]
        if (fromChapter == null || toChapter == null) return 0
        
        val fromChapterName = fromChapter.number
        val toChapterName = toChapter.number
        
        val fromNum = fromChapter.sChapter.chapter_number.takeIf { it >= 0f }
            ?: MediaNameAdapter.findChapterNumber(fromChapterName)
            ?: return 0
        val toNum = toChapter.sChapter.chapter_number.takeIf { it >= 0f }
            ?: MediaNameAdapter.findChapterNumber(toChapterName)
            ?: return 0
        
        // Skip gap warning for non-sequential chapter types (Extra Story, Omake, Special, etc.)
        val nonSequentialKeywords = listOf(
            "extra", "omake", "special", "side story", "prologue", "epilogue",
            "afterword", "author", "bonus", "cover story", "gaiden", "interlude"
        )
        val isFromNonSequential = nonSequentialKeywords.any { fromChapterName.lowercase().contains(it) }
        val isToNonSequential = nonSequentialKeywords.any { toChapterName.lowercase().contains(it) }
        
        if (isFromNonSequential || isToNonSequential) return 0

        val diff = abs(toNum - fromNum)
        // If the difference is <= 1.1 (e.g. 5 to 5.1), there's nothing missing.
        // Using 1.1 to avoid issues with 5.1, 5.2, etc.
        if (diff <= 1.1f) return 0

        // Different scanlators can cover the same chapter numbers (one with volume tags, one
        // without), so a number is only really missing if no chapter anywhere in the list -
        // not just these two neighbours - covers it.
        val lo = minOf(fromNum, toNum).toInt()
        val hi = maxOf(fromNum, toNum).toInt()
        val presentNumbers = chapters.values.mapNotNullTo(HashSet()) {
            (it.sChapter.chapter_number.takeIf { n -> n >= 0f }
                ?: MediaNameAdapter.findChapterNumber(it.number))?.toInt()
        }
        return ((lo + 1) until hi).count { it !in presentNumbers }
    }

    private val progress = ReaderProgress(this)

    private fun <T> loadReaderSettings(fileName: String, context: Context? = null, toast: Boolean = true): T? =
        ReaderSettingsStore.load(fileName, context, toast)

    internal fun saveReaderSettings(fileName: String, data: Any?, context: Context? = null) =
        ReaderSettingsStore.save(fileName, data, context)

    fun getTransformation(mangaImage: MangaImage): BitmapTransformation? {
        return model.loadTransformation(mangaImage, media.selected!!.sourceIndex)
    }

    /**
     * The transforms a page is decoded with. They form part of the key its bitmap is cached under,
     * so anything hoping to find a page already decoded — [PagePrefetcher] above all — has to build
     * the list exactly the way the on-screen load does; keeping that in one place is what stops the
     * two drifting apart into a prefetch that warms a key nothing ever looks up.
     */
    fun pageTransforms(mangaImage: MangaImage): List<BitmapTransformation> = buildList {
        getTransformation(mangaImage)?.let { add(it) }
        if (defaultSettings.cropBorders) {
            add(RemoveBordersTransformation(true, defaultSettings.cropBorderThreshold))
            add(RemoveBordersTransformation(false, defaultSettings.cropBorderThreshold))
        }
    }

    fun onImageLongClicked(
        pos: Int,
        img1: MangaImage,
        img2: MangaImage?,
        /** The adapter position pressed, where [pos] is a page number that differs from it. */
        adapterPosition: Int = pos,
        callback: ((ImageViewDialog) -> Unit)? = null,
    ): Boolean {
        if (!defaultSettings.longClickImage) return false
        // With translation on, a long press is no longer only "show me this image" — so it asks
        // rather than assuming, and only when there is a second thing worth offering.
        if (PageTranslationPipeline.enabled()) {
            translation.showPageActions(pos, adapterPosition, img1, img2, callback)
            return true
        }
        showImageDialog(pos, img1, img2, callback, adapterPosition)
        return true
    }

    /**
     * Which of the two page views is in use.
     *
     * The reader has both a RecyclerView and a ViewPager2 and shows one of them: everything but the
     * paged layout goes through the recycler, and the paged layout through the pager. Only one of
     * them carries an adapter at a time, so anything asking what is on screen has to ask the right
     * one — reading the recycler in paged mode gets a null adapter and an empty answer, which is
     * exactly what it looks like when a feature silently does nothing.
     */
    internal val usingPager
        get() = defaultSettings.layout == CurrentReaderSettings.Layouts.PAGED

    internal val pageHost: View
        get() = if (usingPager) binding.mangaReaderPager else binding.mangaReaderRecycler

    internal fun readerAdapter(): RecyclerView.Adapter<*>? =
        if (usingPager) binding.mangaReaderPager.adapter else binding.mangaReaderRecycler.adapter

    // Machine translation lives in ReaderTranslation. These are its entry points for the page
    // adapters and the translation settings sheet, which know the reader rather than it.
    internal val translation by lazy { ReaderTranslation(this) }

    fun sourceLanguageCode(): String? = translation.sourceLanguageCode()
    fun detectedScript(): TextScript = translation.detectedScript()
    fun mtlSettings(): MtlSettings = translation.mtlSettings()
    fun updateMtlSettings(settings: MtlSettings) = translation.updateMtlSettings(settings)
    fun scheduleAutoTranslation() = translation.scheduleAutoTranslation()
    fun onMtlSettingsChanged() = translation.onMtlSettingsChanged()
    fun refreshTranslationOverlays() = translation.refreshTranslationOverlays()
    fun applyTranslationOverlay(itemView: View, position: Int) =
        translation.applyTranslationOverlay(itemView, position)

    internal fun showImageDialog(
        pos: Int,
        img1: MangaImage,
        img2: MangaImage?,
        callback: ((ImageViewDialog) -> Unit)?,
        /** The adapter position pressed, where it differs from [pos]; see [ReaderTranslation.composedPage]. */
        adapterPosition: Int = pos,
    ) {
        val title = "(Page ${pos + 1}${if (img2 != null) "-${pos + 2}" else ""}) ${
            chaptersTitleArr.getOrNull(currentChapterIndex)?.replace(" : ", " - ") ?: ""
        } [${media.userPreferredName}]"

        ImageViewDialog.newInstance(title, img1.url, true, img2?.url).apply {
            val transforms1 = mutableListOf<BitmapTransformation>()
            val parserTransformation1 = getTransformation(img1)
            if (parserTransformation1 != null) transforms1.add(parserTransformation1)
            val transforms2 = mutableListOf<BitmapTransformation>()
            if (img2 != null) {
                val parserTransformation2 = getTransformation(img2)
                if (parserTransformation2 != null) transforms2.add(parserTransformation2)
            }
            val threshold = defaultSettings.cropBorderThreshold
            if (defaultSettings.cropBorders) {
                transforms1.add(RemoveBordersTransformation(true, threshold))
                transforms1.add(RemoveBordersTransformation(false, threshold))
                if (img2 != null) {
                    transforms2.add(RemoveBordersTransformation(true, threshold))
                    transforms2.add(RemoveBordersTransformation(false, threshold))
                }
            }
            trans1 = transforms1.ifEmpty { null }
            trans2 = transforms2.ifEmpty { null }
            onReloadPressed = callback
            // A page cut from a taller image, or joined from two, is shown as the reader shows
            // it: the image it starts in, whole, is a different picture (and a strip, a sliver).
            if (img2 == null && translation.isSlicedPage(adapterPosition)) {
                loadPage = { translation.composedPage(adapterPosition) }
            }
            show(supportFragmentManager, "image")
        }
    }

    fun updateMaxChapterPage(max: Long) {
        maxChapterPage = max
        binding.mangaReaderSlider.apply {
            valueTo = max.toFloat().coerceAtLeast(1f)
        }
    }

    private fun updateChapterNavigationText() {
        updateGroupText()
        if (directionRLBT) {
            binding.mangaReaderNextChap.text =
                chaptersTitleArr.getOrNull(currentChapterIndex - 1) ?: ""
            binding.mangaReaderPrevChap.text =
                chaptersTitleArr.getOrNull(currentChapterIndex + 1) ?: ""
        } else {
            binding.mangaReaderNextChap.text =
                chaptersTitleArr.getOrNull(currentChapterIndex + 1) ?: ""
            binding.mangaReaderPrevChap.text =
                chaptersTitleArr.getOrNull(currentChapterIndex - 1) ?: ""
        }
    }

    /** The current chapter's scanlation group under the source, shown with it (same setting). */
    private fun updateGroupText() {
        val group = if (::chapter.isInitialized) chapter.scanlator?.takeIf { it.isNotBlank() } else null
        binding.mangaReaderGroup.text = group
        binding.mangaReaderGroup.isVisible = group != null && binding.mangaReaderSource.isVisible
    }
}

/** How long the background page work holds back for the opening page before starting anyway. */
private const val OPENING_PAGE_HEAD_START_MS = 3_000L
