package ani.dantotsu.settings

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.FrameLayout
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import ani.dantotsu.ui.compose.ViewGridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.Fragment
import ani.dantotsu.FileUrl
import ani.dantotsu.mediaCoverTransitionName
import ani.dantotsu.settings.extensionprefs.AnimeSourcePreferencesFragment
import ani.dantotsu.settings.extensionprefs.MangaSourcePreferencesFragment
import ani.dantotsu.ui.compose.Fonts
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import android.view.inputmethod.InputMethodManager
import ani.dantotsu.ui.compose.CoverImage
import ani.dantotsu.ui.compose.ResultsEmptyState
import ani.dantotsu.ui.compose.Spinner
import ani.dantotsu.ui.compose.ViewCenterAlignment
import ani.dantotsu.ui.compose.ViewCenterVertically
import ani.dantotsu.ui.compose.horizontalFadingEdges
import ani.dantotsu.util.friendlyErrorReason
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.ViewTheme
import ani.dantotsu.ui.compose.themeColor
import ani.dantotsu.ui.compose.viewText
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.dismissKeyboard
import ani.dantotsu.initActivity
import ani.dantotsu.loadImage
import ani.dantotsu.media.ActiveFilterChip
import ani.dantotsu.media.ManageFiltersDialog
import ani.dantotsu.navBarHeight
import ani.dantotsu.others.LanguageMapper
import ani.dantotsu.others.LanguageMapper.Companion.getLanguageName
import ani.dantotsu.parsers.NovelParser
import ani.dantotsu.parsers.ShowResponse
import ani.dantotsu.parsers.novel.lnreader.LNReaderFilterSet
import ani.dantotsu.parsers.novel.lnreader.LNReaderParser
import ani.dantotsu.parsers.novel.lnreader.LNReaderPluginManager
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.statusBarHeight
import ani.dantotsu.stripSpansOnPaste
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.util.Logger
import ani.dantotsu.util.choiceBottomSheet
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.model.AnimeFilter
import ani.dantotsu.media.savedfilters.SavedFiltersStore
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.animesource.model.AnimesPage
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.extension.anime.AnimeExtensionManager
import eu.kanade.tachiyomi.extension.anime.model.AnimeExtension
import eu.kanade.tachiyomi.extension.manga.MangaExtensionManager
import eu.kanade.tachiyomi.extension.manga.model.MangaExtension
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.util.lang.awaitSingle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class ExtensionBrowseActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_PKG = "pkg"
        const val EXTRA_TYPE = "type"
        const val TYPE_ANIME = "anime"
        const val TYPE_MANGA = "manga"
        const val TYPE_NOVEL = "novel"
        private const val KEY_SOURCE_INDEX = "sourceIndex"
        private const val KEY_MODE = "mode"
        private const val KEY_QUERY = "query"
        private const val KEY_SEARCH_OPEN = "searchOpen"
    }

    private lateinit var type: String
    private var animeExtension: AnimeExtension.Installed? = null
    private var mangaExtension: MangaExtension.Installed? = null
    private var novelPlugin: ani.dantotsu.parsers.novel.lnreader.InstalledLNReaderPlugin? = null
    // A plugin is one source in one language, so the browse screen keeps a parser rather than
    // indexing into a per-language source list the way the Aniyomi-backed types do.
    private var novelParser: LNReaderParser? = null
    private var sourceIndex = 0

    // Under the header: the listing chips (which is shown, which are offered) and the active filters.
    private var checkedListing by mutableStateOf<Mode?>(Mode.POPULAR)
    private var latestShown by mutableStateOf(true)
    private var filterShown by mutableStateOf(true)
    private val activeFilters = mutableStateListOf<ActiveFilterChip>()
    private var loading by mutableStateOf(false)
    // What fills the results when there are none: its icon and message.
    private var empty by mutableStateOf<Pair<Int, String>?>(null)

    // The results, and which of their titles are shown whole (long press) rather than in 3 lines.
    private val items = mutableStateListOf<BrowseItem>()
    private var expanded by mutableStateOf(emptySet<Int>())
    private var imageHeaders: Map<String, String> = emptyMap()
    private val grid = LazyGridState()
    private var refreshing by mutableStateOf(false)

    // The header: the extension's name and icon, or the search box in their place.
    private var title by mutableStateOf("")
    private var searchOpen by mutableStateOf(false)
    private var focusSearch = false
    private var showLanguage by mutableStateOf(false)
    private var onLanguage: () -> Unit = {}
    private var showMore by mutableStateOf(false)
    private var onMore: (View) -> Unit = {}
    private var preferencesOpen by mutableStateOf(false)

    // Views, made before the screen composes so the code below can fill them in at once.
    private lateinit var icon: ImageView
    // The search box's text, and what focuses it when it opens.
    private var searchText by mutableStateOf("")
    private val searchFocus = FocusRequester()
    private lateinit var preferences: FrameLayout
    private var currentMode: Mode = Mode.POPULAR
    private var currentPage = 1
    private var endReached = false
    private var loadJob: Job? = null
    private var currentFilters: Any? = null // FilterList or AnimeFilterList
    private var defaultFilters: Any? = null // Snapshot of source defaults; FilterList or AnimeFilterList

    // What the plugin can do, which only its evaluated bundle can answer — see
    // [prepareNovelCapabilities]. Until it has, both chips stay hidden rather than being guessed at.
    private var novelSupportsLatest = false
    private var novelFilterDeclaration: String? = null
    private var novelFilterSet: LNReaderFilterSet? = null
    private var currentQuery: String = ""
    // Novel plugins only report latest support after the first load, so a "Latest" default can
    // only be applied once they answer — and only if the browse still sits where it opened.
    private var awaitingNovelDefaultSort = false

    private enum class Mode { POPULAR, LATEST, FILTER, SEARCH }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        val inflater = LayoutInflater.from(this)
        icon = ImageView(this).also { FrameLayout(this).addView(it) }
        // A View for the source preferences' fragments, there from the start so the fragment
        // manager always finds it; over the results while one is open.
        preferences = FrameLayout(this).apply {
            id = R.id.fragmentExtensionsContainer
            isVisible = false
            // The results are only faded out under it: they mustn't get its touches.
            isClickable = true
            setPadding(0, statusBarHeight, 0, 0)
        }
        setContentView(FrameLayout(this).apply {
            addView(ComposeView(context).apply { setContent { ViewTheme { Screen() } } })
            addView(preferences, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        })
        initActivity(this)

        type = intent.getStringExtra(EXTRA_TYPE) ?: TYPE_MANGA
        val pkg = intent.getStringExtra(EXTRA_PKG)
        if (pkg == null) {
            finish()
            return
        }

        when (type) {
            TYPE_ANIME -> {
                val mgr: AnimeExtensionManager = Injekt.get()
                animeExtension = mgr.installedExtensionsFlow.value.find { it.pkgName == pkg }
            }
            TYPE_NOVEL -> {
                val mgr: LNReaderPluginManager = Injekt.get()
                novelPlugin = mgr.installedPluginsFlow.value.find { it.id == pkg }
                novelParser = novelPlugin?.let { LNReaderParser(applicationContext, it) }
            }
            else -> {
                val mgr: MangaExtensionManager = Injekt.get()
                mangaExtension = mgr.installedExtensionsFlow.value.find { it.pkgName == pkg }
            }
        }

        val name = animeExtension?.name ?: mangaExtension?.name ?: novelPlugin?.name
        val icon = animeExtension?.icon ?: mangaExtension?.icon
        if (name == null) {
            finish()
            return
        }
        val restoredSourceIndex = savedInstanceState?.getInt(KEY_SOURCE_INDEX, -1)?.takeIf { it != -1 }
        if (restoredSourceIndex != null) sourceIndex = restoredSourceIndex

        // An extension carries its launcher icon as a drawable; a plugin only names a URL, so its
        // icon is fetched like any other remote image rather than read off the package.
        if (icon != null) this.icon.setImageDrawable(icon)
        else novelPlugin?.plugin?.iconUrl?.let { this.icon.loadImage(it) }
        // Tapping the extension name/icon scrolls the results back to the top.
        this.icon.setOnClickListener { scrollResultsToTop() }
        title = name

        val configurableSources = when {
            animeExtension != null -> animeExtension!!.sources.filterIsInstance<eu.kanade.tachiyomi.animesource.ConfigurableAnimeSource>()
            mangaExtension != null -> mangaExtension!!.sources.filterIsInstance<eu.kanade.tachiyomi.source.ConfigurableSource>()
            else -> emptyList()
        }
        val hasSettings = configurableSources.isNotEmpty()

        val hasWebViewSupport = when {
            animeExtension != null -> animeExtension!!.sources
                .any { it is eu.kanade.tachiyomi.animesource.online.AnimeHttpSource }
            mangaExtension != null -> mangaExtension!!.sources
                .any { it is eu.kanade.tachiyomi.source.online.HttpSource }
            else -> !novelPlugin?.plugin?.site.isNullOrBlank()
        }

        // A single overflow menu instead of separate WebView/Settings buttons: with the language
        // button also visible, four 48dp icon buttons left too little room for the extension name
        // and it wrapped. Hidden entirely rather than shown-disabled when neither action applies.
        showMore = hasSettings || hasWebViewSupport
        onMore = { anchor ->
            val popup = PopupMenu(this, anchor)
            popup.menuInflater.inflate(R.menu.extension_browse_overflow_menu, popup.menu)
            popup.menu.findItem(R.id.extensionBrowseMenuWebview)?.isVisible = hasWebViewSupport
            popup.menu.findItem(R.id.extensionBrowseMenuSettings)?.isVisible = hasSettings
            popup.setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    R.id.extensionBrowseMenuWebview -> {
                        val webUrl = currentBaseUrl()
                        if (!webUrl.isNullOrBlank()) {
                            startActivity(Intent(this, ExtensionWebViewActivity::class.java).apply {
                                putExtra(ExtensionWebViewActivity.EXTRA_URL, webUrl)
                                putExtra(ExtensionWebViewActivity.EXTRA_TITLE, name)
                            })
                        }
                        true
                    }
                    R.id.extensionBrowseMenuSettings -> {
                        ExtensionSettingsOpener.openConfigurableSourcePreferences(
                            this, configurableSources, null, sourceIndex
                        )
                        true
                    }
                    else -> false
                }
            }
            popup.show()
        }

        imageHeaders = currentSourceHeaders()

        configureLanguageSwitch(applyDefaultLanguage = restoredSourceIndex == null)
        configureChips()
        prepareNovelCapabilities()

        val restoredMode = savedInstanceState?.getInt(KEY_MODE, -1)?.takeIf { it != -1 }
            ?.let { Mode.values().getOrNull(it) }
        val restoredQuery = savedInstanceState?.getString(KEY_QUERY).orEmpty()
        // Visibility isn't part of a view's saved state: without the flag, a search bar the user
        // had opened but not yet typed into vanished on rotation while the keyboard stayed up.
        if (restoredQuery.isNotEmpty() || savedInstanceState?.getBoolean(KEY_SEARCH_OPEN) == true) {
            searchOpen = true
        }
        if (restoredQuery.isNotEmpty()) {
            currentQuery = restoredQuery
            searchText = restoredQuery
        }
        awaitingNovelDefaultSort = restoredMode == null
        load(restoredMode ?: defaultMode(), null)
    }

    private val isNovel: Boolean get() = novelParser != null

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_SOURCE_INDEX, sourceIndex)
        outState.putInt(KEY_MODE, currentMode.ordinal)
        outState.putString(KEY_QUERY, currentQuery)
        outState.putBoolean(KEY_SEARCH_OPEN, searchOpen)
    }

    /** Opens a source's preferences over the results, as the extensions screen does. */
    fun showSourcePreferences(anime: Boolean, sourceId: Long, onClose: (() -> Unit)?) {
        val close = {
            onClose?.invoke()
            showPreferences(false)
        }
        val fragment: Fragment =
            if (anime) AnimeSourcePreferencesFragment().getInstance(sourceId, close)
            else MangaSourcePreferencesFragment().getInstance(sourceId, close)
        showPreferences(true)
        supportFragmentManager.beginTransaction()
            .setCustomAnimations(R.anim.slide_up, R.anim.slide_down, R.anim.slide_up, R.anim.slide_down)
            .replace(R.id.fragmentExtensionsContainer, fragment)
            .addToBackStack(null)
            .commit()
    }

    private fun showPreferences(show: Boolean) {
        if (show) dismissSearchKeyboard()
        preferencesOpen = show
        preferences.isVisible = show
    }

    private fun toggleSearch() {
        if (searchOpen) closeSearch()
        else {
            focusSearch = true
            searchOpen = true
        }
    }

    private fun scrollResultsToTop() {
        lifecycleScope.launch {
            if (grid.firstVisibleItemIndex > 10) grid.scrollToItem(10)
            grid.animateScrollToItem(0)
        }
    }

    @Composable
    private fun Screen() {
        val density = LocalDensity.current
        val navBar = with(density) { navBarHeight.toDp() }
        // Loads the next page on any scroll down that has the results' last six on screen: every
        // scroll step, not only a change of the last one showing, which a short first page already
        // has on screen before any scrolling.
        LaunchedEffect(Unit) {
            snapshotFlow { grid.firstVisibleItemIndex to grid.firstVisibleItemScrollOffset }.collect {
                val last = grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                if (grid.lastScrolledForward && !endReached && loadJob?.isActive != true && last >= items.size - 6) {
                    loadPage(currentPage + 1)
                }
            }
        }
        LaunchedEffect(searchOpen) {
            if (searchOpen && focusSearch) {
                focusSearch = false
                // Once it's laid out in the header.
                withFrameNanos { }
                searchFocus.requestFocus()
            }
        }
        Column(Modifier.fillMaxSize().alpha(if (preferencesOpen) 0f else 1f)) {
            Header()
            ListingChips()
            if (activeFilters.isNotEmpty()) ActiveFilters()
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Results(Modifier.fillMaxSize().padding(bottom = navBar))
                if (loading) Spinner(Modifier.align(ViewCenterAlignment))
                empty?.let { (icon, text) -> ResultsEmptyState(text, icon, Modifier.matchParentSize()) }
            }
        }
    }

    /** Popular, Latest and Filter: Material filter chips, 8dp apart, in 48dp touch targets. */
    @Composable
    private fun ListingChips() {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ListingChip(R.string.popular, R.drawable.ic_round_star_24, checkedListing == Mode.POPULAR) {
                if (currentMode != Mode.POPULAR) {
                    clearSearchQuery()
                    load(Mode.POPULAR, null)
                }
            }
            if (latestShown) ListingChip(R.string.latest, R.drawable.ic_round_new_releases_24, checkedListing == Mode.LATEST) {
                if (currentMode != Mode.LATEST) {
                    clearSearchQuery()
                    load(Mode.LATEST, null)
                }
            }
            if (filterShown) ListingChip(R.string.filter, R.drawable.ic_round_filter_alt_24, checkedListing == Mode.FILTER) {
                openFilterSheet()
            }
        }
    }

    /** Widget.Material3.Chip.Filter with an icon and no check mark. */
    @Composable
    private fun ListingChip(label: Int, icon: Int, checked: Boolean, onClick: () -> Unit) {
        val shape = RoundedCornerShape(8.dp)
        val text = if (checked) themeColor(com.google.android.material.R.attr.colorOnSecondaryContainer)
        else themeColor(com.google.android.material.R.attr.colorOnSurfaceVariant)
        Row(
            Modifier
                .padding(vertical = 8.dp)
                .height(32.dp)
                .clip(shape)
                .then(
                    if (checked) Modifier.background(themeColor(com.google.android.material.R.attr.colorSecondaryContainer))
                    else Modifier.border(1.dp, themeColor(com.google.android.material.R.attr.colorOutline), shape)
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(color = text),
                    role = Role.Checkbox,
                    onClick = onClick,
                )
                .padding(start = 8.dp, end = 15.dp),
            verticalAlignment = ViewCenterVertically,
        ) {
            Icon(painterResource(icon), null, Modifier.size(18.dp), tint = LocalViewColors.current.onBackground)
            Spacer(Modifier.width(6.dp))
            Text(
                stringResource(label),
                style = viewText(FontFamily.Default, 14.sp, text, 0.1.sp).copy(fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
        }
    }

    /** The filters in force, a removable chip each, scrolling sideways under fading edges. */
    @Composable
    private fun ActiveFilters() {
        val state = rememberLazyListState()
        LazyRow(
            state = state,
            contentPadding = PaddingValues(horizontal = 16.dp),
            modifier = Modifier.fillMaxWidth().horizontalFadingEdges(state),
        ) {
            items(activeFilters) { chip -> ActiveFilter(chip) }
        }
    }

    /** item_chip.xml's chip: colorSurface, a colorPrimaryContainer outline, a close icon. */
    @Composable
    private fun ActiveFilter(chip: ActiveFilterChip) {
        val shape = RoundedCornerShape(8.dp)
        val text = themeColor(com.google.android.material.R.attr.colorOnSurfaceVariant)
        val remove = {
            chip.onRemove()
            reload()
        }
        Row(
            Modifier
                .padding(horizontal = 4.dp)
                .padding(vertical = 4.dp)
                .height(32.dp)
                .clip(shape)
                .background(LocalViewColors.current.surface)
                .border(1.dp, themeColor(com.google.android.material.R.attr.colorPrimaryContainer), shape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(color = text),
                    onClick = remove,
                )
                .padding(start = 16.dp, end = 8.dp),
            verticalAlignment = ViewCenterVertically,
        ) {
            Text(chip.label, style = viewText(Fonts.poppinsBold, 14.sp, LocalViewColors.current.onSurface), maxLines = 1)
            Spacer(Modifier.width(8.dp))
            Icon(painterResource(R.drawable.ic_round_close_24), stringResource(R.string.remove), Modifier.size(18.dp), tint = text)
        }
    }

    @Composable
    private fun Header() {
        val colors = LocalViewColors.current
        val statusBar = with(LocalDensity.current) { statusBarHeight.toDp() }
        Row(
            Modifier.fillMaxWidth().padding(top = statusBar).padding(start = 8.dp, end = 16.dp),
            verticalAlignment = ViewCenter,
        ) {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(colorResource(R.color.nav_bg_inv)),
            ) {
                HeaderIcon(R.drawable.ic_round_arrow_back_ios_new_24, stringResource(R.string.back)) {
                    onBackPressedDispatcher.onBackPressed()
                }
            }
            // Always there, like the search box, only hidden while a search is open.
            AndroidView(
                factory = { icon.parent as View },
                update = { it.isVisible = !searchOpen },
                modifier = if (searchOpen) Modifier.size(0.dp) else Modifier.padding(start = 16.dp).size(32.dp),
            )
            if (!searchOpen) {
                Text(
                    title,
                    style = viewText(Fonts.poppinsSemiBold, 16.sp, colors.onBackground),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 8.dp)
                        .clickable(interactionSource = null, indication = null, onClick = ::scrollResultsToTop),
                )
            }
            if (searchOpen) SearchField(Modifier.weight(1f).padding(horizontal = 12.dp))
            HeaderIcon(
                if (searchOpen) R.drawable.ic_round_search_off_24 else R.drawable.ic_round_search_24,
                stringResource(R.string.search), bounded = false, onClick = ::toggleSearch,
            )
            if (showLanguage) HeaderIcon(
                R.drawable.ic_round_translate_24, stringResource(R.string.language),
                bounded = false, modifier = Modifier.padding(start = 4.dp),
            ) { onLanguage() }
            if (showMore) Box(Modifier.padding(start = 4.dp)) {
                // What the menu drops down from.
                val anchor = remember { arrayOfNulls<View>(1) }
                AndroidView(factory = { View(it).also { v -> anchor[0] = v } }, modifier = Modifier.matchParentSize())
                HeaderIcon(R.drawable.ic_round_more_vert_24, stringResource(R.string.more_options), bounded = false) {
                    anchor[0]?.let(onMore)
                }
            }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun Results(modifier: Modifier) {
        val span = (LocalConfiguration.current.screenWidthDp / 120).coerceAtLeast(2)
        val pull = rememberPullToRefreshState()
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = {
                // Re-run whatever is currently active (popular/latest/filter/search) as-is.
                refreshing = true
                load(currentMode, currentFilters)
            },
            state = pull,
            modifier = modifier,
            // SwipeRefreshLayout's: a light disc with a black arrow.
            indicator = {
                PullToRefreshDefaults.Indicator(
                    state = pull,
                    isRefreshing = refreshing,
                    modifier = Modifier.align(Alignment.TopCenter),
                    containerColor = Color(0xFFFAFAFA),
                    color = Color.Black,
                )
            },
        ) {
            LazyVerticalGrid(
                ViewGridCells(span),
                state = grid,
                contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(items) { index, item -> ResultCard(index, item) }
            }
        }
    }

    /** A result: its cover on a raised card, then its title, 3 lines unless long-pressed open. */
    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun ResultCard(index: Int, item: BrowseItem) {
        val colors = LocalViewColors.current
        val cover = remember { arrayOfNulls<ImageView>(1) }
        val open = { cover[0]?.let { openInfo(item, it) } }
        Column(
            Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(color = colors.controlHighlight),
                ) { open() }
                .padding(6.dp),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .shadow(2.dp, RoundedCornerShape(12.dp), clip = false)
                    .background(cardViewColor(), RoundedCornerShape(12.dp)),
            ) {
                CoverImage(
                    item.thumbnail,
                    mediaCoverTransitionName(item.uniqueId),
                    Modifier.matchParentSize(),
                    load = ::loadCover,
                ) { image ->
                    cover[0] = image
                    image.setOnClickListener { openInfo(item, image) }
                    image.setOnLongClickListener {
                        openInBrowser(item)
                        true
                    }
                }
            }
            Text(
                item.title,
                style = viewText(Fonts.poppinsSemiBold, 13.sp, colors.textPrimary),
                maxLines = if (index in expanded) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
                    .combinedClickable(
                        interactionSource = null,
                        indication = null,
                        onLongClick = { expanded = if (index in expanded) expanded - index else expanded + index },
                    ) { open() },
            )
        }
    }

    private fun loadCover(image: ImageView, thumb: String?) {
        if (!thumb.isNullOrBlank() && imageHeaders.isNotEmpty() && (thumb.startsWith("http://") || thumb.startsWith("https://"))) {
            image.loadImage(FileUrl(thumb, imageHeaders))
        } else {
            image.loadImage(thumb)
        }
    }

    /** A CardView's own fill when none is set: light or dark by the theme's background. */
    @Composable
    private fun cardViewColor(): Color {
        val background = themeColor(android.R.attr.colorBackground)
        return colorResource(
            if (maxOf(background.red, background.green, background.blue) > 0.5f) androidx.cardview.R.color.cardview_light_background
            else androidx.cardview.R.color.cardview_dark_background
        )
    }

    private fun supportsLatest(): Boolean {
        return when {
            animeExtension != null ->
                (animeExtension!!.sources.getOrNull(sourceIndex) as? AnimeCatalogueSource)?.supportsLatest == true
            mangaExtension != null ->
                (mangaExtension!!.sources.getOrNull(sourceIndex) as? CatalogueSource)?.supportsLatest == true
            else -> false
        }
    }

    private fun hasFilters(): Boolean {
        return when {
            animeExtension != null -> {
                val fl = (animeExtension!!.sources.getOrNull(sourceIndex) as? AnimeCatalogueSource)
                    ?.getFilterList()
                hasRenderableFilters(fl)
            }
            mangaExtension != null -> {
                val fl = (mangaExtension!!.sources.getOrNull(sourceIndex) as? CatalogueSource)
                    ?.getFilterList()
                hasRenderableFilters(fl)
            }
            else -> false
        }
    }

    // Return true only if the provided filter list actually contains at least one
    // renderable filter (select/text/checkbox/tristate/sort or group with children).
    private fun hasRenderableFilters(filters: Any?): Boolean {
        if (filters == null) return false
        when (filters) {
            is FilterList -> {
                fun check(list: List<eu.kanade.tachiyomi.source.model.Filter<*>>): Boolean {
                    list.forEach { f ->
                        when (f) {
                            is eu.kanade.tachiyomi.source.model.Filter.Select<*>,
                            is eu.kanade.tachiyomi.source.model.Filter.Text,
                            is eu.kanade.tachiyomi.source.model.Filter.CheckBox,
                            is eu.kanade.tachiyomi.source.model.Filter.TriState,
                            is eu.kanade.tachiyomi.source.model.Filter.Sort -> return true
                            is eu.kanade.tachiyomi.source.model.Filter.Group<*> -> {
                                val children = (f.state as? List<*>)?.filterIsInstance<eu.kanade.tachiyomi.source.model.Filter<*>>()
                                if (!children.isNullOrEmpty() && check(children)) return true
                            }
                            else -> Unit
                        }
                    }
                    return false
                }
                return check(filters.list)
            }
            is AnimeFilterList -> {
                fun check(list: List<eu.kanade.tachiyomi.animesource.model.AnimeFilter<*>>): Boolean {
                    list.forEach { f ->
                        when (f) {
                            is eu.kanade.tachiyomi.animesource.model.AnimeFilter.Select<*>,
                            is eu.kanade.tachiyomi.animesource.model.AnimeFilter.Text,
                            is eu.kanade.tachiyomi.animesource.model.AnimeFilter.CheckBox,
                            is eu.kanade.tachiyomi.animesource.model.AnimeFilter.TriState,
                            is eu.kanade.tachiyomi.animesource.model.AnimeFilter.Sort -> return true
                            is eu.kanade.tachiyomi.animesource.model.AnimeFilter.Group<*> -> {
                                val children = (f.state as? List<*>)?.filterIsInstance<eu.kanade.tachiyomi.animesource.model.AnimeFilter<*>>()
                                if (!children.isNullOrEmpty() && check(children)) return true
                            }
                            else -> Unit
                        }
                    }
                    return false
                }
                return check(filters.list)
            }
            else -> return false
        }
    }

    private fun configureChips() {
        refreshChipVisibility()
    }

    /**
     * The listing a browse opens on.
     *
     * The user's default sort, except on a source with no separate latest listing (where the chip
     * is hidden too) -- there, Popular is the only thing to show.
     */
    private fun defaultMode(): Mode {
        val prefersLatest = PrefManager.getVal<Int>(PrefName.DefaultBrowseSort) == 1
        val hasLatest = if (isNovel) novelSupportsLatest else supportsLatest()
        return if (prefersLatest && hasLatest) Mode.LATEST else Mode.POPULAR
    }

    private fun refreshChipVisibility() {
        if (isNovel) {
            latestShown = novelSupportsLatest
            filterShown = novelFilterSet != null
        } else {
            latestShown = supportsLatest()
            filterShown = hasFilters()
        }
    }

    /**
     * Asks the plugin what it supports, then brings the chips that apply on screen.
     *
     * Both answers come from the evaluated bundle — the filter declaration is a property of the
     * plugin object, and latest support can only be read off `popularNovels` itself — so this is a
     * bundle load and cannot happen inline in `onCreate`.
     */
    private fun prepareNovelCapabilities() {
        val parser = novelParser ?: return
        lifecycleScope.launch {
            val (latest, declaration) = withContext(Dispatchers.IO) {
                parser.supportsLatest() to parser.filtersJson()
            }
            novelSupportsLatest = latest
            novelFilterDeclaration = declaration
            novelFilterSet = LNReaderFilterSet.from(declaration)
            refreshChipVisibility()
            if (awaitingNovelDefaultSort) {
                awaitingNovelDefaultSort = false
                if (currentMode == Mode.POPULAR && defaultMode() == Mode.LATEST) {
                    load(Mode.LATEST, null)
                }
            }
        }
    }

    /**
     * The filter set to browse with.
     *
     * Rebuilt from the declaration whenever the active mode carries no filters, which mirrors
     * `getFilterList()` on an Aniyomi source: switching back to Popular browses at the plugin's own
     * defaults, not at whatever the sheet was last left holding.
     */
    private fun novelFilters(): LNReaderFilterSet? {
        if (currentFilters !is FilterList) {
            novelFilterSet = LNReaderFilterSet.from(novelFilterDeclaration)
        }
        return novelFilterSet
    }

    // Derive which mode should be active from the current query/filter state, so that
    // clearing text, applying filters, and removing filter chips all agree on whether
    // a text search should keep combining with active filters.
    private fun modeForState(): Mode = when {
        currentQuery.isNotEmpty() -> Mode.SEARCH
        hasActiveFilterChips() -> Mode.FILTER
        else -> defaultMode()
    }

    fun hasActiveFilterChips(): Boolean = buildActiveFilterChips().isNotEmpty()

    fun activeFilterCount(): Int = buildActiveFilterChips().size

    /** The source's untouched filters, FilterList or AnimeFilterList, for comparing against. */
    fun defaultFilterList(): Any? {
        ensureDefaultFilters()
        return defaultFilters
    }

    /** The source's untouched filters, in [SavedFiltersStore]'s snapshot form. */
    fun defaultFilterStates(): List<Any?>? {
        ensureDefaultFilters()
        return when (val d = defaultFilters) {
            is FilterList -> SavedFiltersStore.snapshotMangaFilters(d)
            is AnimeFilterList -> SavedFiltersStore.snapshotAnimeFilters(d)
            else -> null
        }
    }

    private fun reload() = load(modeForState(), currentFilters)

    // Clear the tracked query and the SearchView's own text together so a search that was
    // explicitly abandoned (e.g. by switching to Popular/Latest) can't resurface later via
    // reload() when filters are subsequently applied or removed.
    private fun clearSearchQuery() {
        currentQuery = ""
        searchText = ""
    }

    // Only the keyboard: clearing the focus too would hand it to the back button, which then
    // shows its focus highlight.
    private fun dismissSearchKeyboard() {
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(window.decorView.windowToken, 0)
    }

    // Hide the search bar and bring back the title/icon header, i.e. the pre-search display.
    private fun restoreSearchHeader() {
        // Not every caller is the user tapping the close icon — backspacing the query to empty
        // collapses the bar too — so drop the keyboard here rather than at the call sites, or it
        // would be left hovering over a search bar that is no longer on screen.
        dismissSearchKeyboard()
        searchOpen = false
    }

    // Explicitly leave search via the toggled search/close icon, whether or not anything was
    // ever typed or submitted, so an empty untouched search bar can always be dismissed.
    private fun closeSearch() {
        restoreSearchHeader()
        searchText = ""
        if (currentQuery.isNotEmpty()) {
            currentQuery = ""
            reload()
        }
    }

    /** What typing does: only a box emptied (backspaced or its clear icon) acts at once. */
    private fun onSearchTextChange(text: String) {
        val justCleared = searchText.isNotEmpty() && text.isEmpty()
        searchText = text
        if (justCleared) {
            // Restore the header even if this search was never submitted, so clearing
            // unconfirmed text still takes you back to the pre-search display.
            restoreSearchHeader()
            if (currentQuery.isNotEmpty()) {
                currentQuery = ""
                reload()
            }
        }
    }

    private fun submitSearch() {
        dismissSearchKeyboard()
        currentQuery = searchText.trim()
        reload()
    }

    /**
     * The header's search box, AppCompat's SearchView as it looked: a magnifier, the text over a
     * faint underline, and a clear icon once something is typed.
     */
    @Composable
    private fun SearchField(modifier: Modifier) {
        val colors = LocalViewColors.current
        val control = themeColor(androidx.appcompat.R.attr.colorControlNormal)
        val style = viewText(Fonts.poppinsBold, 14.sp, themeColor(android.R.attr.textColorPrimary))
        Row(modifier.height(40.dp), verticalAlignment = ViewCenterVertically) {
            Icon(
                painterResource(androidx.appcompat.R.drawable.abc_ic_search_api_material), null,
                Modifier.padding(start = 20.dp, end = 4.dp).size(24.dp), tint = control,
            )
            Row(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(end = 8.dp)
                    .drawBehind {
                        val line = 1.dp.toPx()
                        drawRect(control.copy(alpha = 0.149f), Offset(0f, size.height - line), Size(size.width, line))
                    },
                verticalAlignment = ViewCenterVertically,
            ) {
                BasicTextField(
                    searchText,
                    ::onSearchTextChange,
                    singleLine = true,
                    textStyle = style,
                    cursorBrush = SolidColor(themeColor(androidx.appcompat.R.attr.colorControlActivated)),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { submitSearch() }),
                    modifier = Modifier.weight(1f).padding(start = 8.dp).focusRequester(searchFocus),
                    decorationBox = { field ->
                        Box {
                            if (searchText.isEmpty()) Text(
                                stringResource(R.string.search),
                                style = style.copy(color = themeColor(android.R.attr.textColorHint)),
                                maxLines = 1,
                            )
                            field()
                        }
                    },
                )
                if (searchText.isNotEmpty()) Box(
                    Modifier
                        .size(40.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(bounded = false, radius = 20.dp, color = colors.controlHighlight),
                        ) { onSearchTextChange("") },
                    contentAlignment = ViewCenterAlignment,
                ) {
                    Icon(painterResource(androidx.appcompat.R.drawable.abc_ic_clear_material), stringResource(androidx.appcompat.R.string.abc_searchview_description_clear), Modifier.size(24.dp), tint = control)
                }
            }
        }
    }

    private fun configureLanguageSwitch(applyDefaultLanguage: Boolean) {
        val names: Array<String> = when {
            animeExtension != null -> animeExtension!!.sources.map { getLanguageName(it.lang) }.toTypedArray()
            mangaExtension != null -> mangaExtension!!.sources.map { getLanguageName(it.lang) }.toTypedArray()
            else -> emptyArray()
        }
        if (names.size <= 1) {
            showLanguage = false
            return
        }
        val preferredIndex = when {
            animeExtension != null -> LanguageMapper.preferredLanguageIndex(animeExtension!!.sources.map { it.lang })
            mangaExtension != null -> LanguageMapper.preferredLanguageIndex(mangaExtension!!.sources.map { it.lang })
            else -> -1
        }
        if (applyDefaultLanguage && preferredIndex != -1) sourceIndex = preferredIndex
        showLanguage = true
        onLanguage = {
            choiceBottomSheet(getString(R.string.language), names.toList(), sourceIndex) { which ->
                sourceIndex = which
                defaultFilters = null
                imageHeaders = currentSourceHeaders()
                configureChips()
                clearSearchQuery()
                load(defaultMode(), null)
            }
        }
    }

    // The site a "Open in WebView" tap should land on — the currently selected language's source
    // for anime/manga, or the plugin's own site for a novel (a plugin is already one source in one
    // language, see [novelParser]).
    private fun currentBaseUrl(): String? = when {
        animeExtension != null -> (animeExtension!!.sources.getOrNull(sourceIndex)
            as? eu.kanade.tachiyomi.animesource.online.AnimeHttpSource)?.baseUrl
        mangaExtension != null -> (mangaExtension!!.sources.getOrNull(sourceIndex)
            as? eu.kanade.tachiyomi.source.online.HttpSource)?.baseUrl
        else -> novelPlugin?.plugin?.site
    }

    private fun currentSourceHeaders(): Map<String, String> {
        val headers = when {
            animeExtension != null -> (animeExtension!!.sources.getOrNull(sourceIndex)
                as? eu.kanade.tachiyomi.animesource.online.AnimeHttpSource)?.headers
            mangaExtension != null -> (mangaExtension!!.sources.getOrNull(sourceIndex)
                as? eu.kanade.tachiyomi.source.online.HttpSource)?.headers
            else -> null
        } ?: return emptyMap()
        val map = LinkedHashMap<String, String>(headers.size)
        headers.names().forEach { name -> headers[name]?.let { map[name] = it } }
        return map
    }

    private fun openFilterSheet() {
        val filters: Any = when {
            animeExtension != null -> (currentFilters as? AnimeFilterList)
                ?: (animeExtension!!.sources.getOrNull(sourceIndex) as? AnimeCatalogueSource)
                    ?.getFilterList() ?: return
            mangaExtension != null -> (currentFilters as? FilterList)
                ?: (mangaExtension!!.sources.getOrNull(sourceIndex) as? CatalogueSource)
                    ?.getFilterList() ?: return
            isNovel -> novelFilters()?.filterList ?: return
            else -> return
        }
        val sourceId: Long = when {
            animeExtension != null ->
                animeExtension!!.sources.getOrNull(sourceIndex)?.id ?: 0L
            mangaExtension != null ->
                mangaExtension!!.sources.getOrNull(sourceIndex)?.id ?: 0L
            // A plugin has no numeric id; presets only need a key that is stable per plugin.
            else -> novelPlugin?.id?.hashCode()?.toLong() ?: 0L
        }
        val sheet = ExtensionFilterBottomSheet.newInstance(filters, sourceId) { applied ->
            currentFilters = applied
            reload()
        }
        sheet.show(supportFragmentManager, "extension_filter")
    }

    private fun load(mode: Mode, filters: Any?) {
        currentMode = mode
        currentFilters = filters
        currentPage = 1
        endReached = false
        items.clear()
        expanded = emptySet()
        empty = null
        checkedListing = mode.takeIf { it != Mode.SEARCH }
        refreshActiveFilterChips()
        loadPage(1)
    }

    private fun refreshActiveFilterChips() {
        activeFilters.clear()
        activeFilters.addAll(buildActiveFilterChips())
    }

    /**
     * The source's filters built anew, as Mihon's Reset does: a source that loads its lists later
     * (MangaDot's genres and tags: "Tap 'Reset' to load filters") only offers them on a rebuild.
     * Null for a novel plugin, whose filters reset in place.
     */
    fun freshFilters(): Any? = when {
        animeExtension != null ->
            (animeExtension!!.sources.getOrNull(sourceIndex) as? AnimeCatalogueSource)?.getFilterList()
        mangaExtension != null ->
            (mangaExtension!!.sources.getOrNull(sourceIndex) as? CatalogueSource)?.getFilterList()
        else -> null
    }?.also {
        // The defaults the chips compare against have to have the same shape as what's applied.
        defaultFilters = null
    }

    private fun ensureDefaultFilters() {
        // A list that changed shape since (filters loaded after the first build) has its defaults
        // built again: they're compared position by position.
        val stale = when (val d = defaultFilters) {
            is FilterList -> (currentFilters as? FilterList)?.let { it.list.size != d.list.size } == true
            is AnimeFilterList -> (currentFilters as? AnimeFilterList)?.let { it.list.size != d.list.size } == true
            else -> false
        }
        if (stale) defaultFilters = null
        if (defaultFilters != null) return
        defaultFilters = when {
            animeExtension != null ->
                (animeExtension!!.sources.getOrNull(sourceIndex) as? AnimeCatalogueSource)
                    ?.getFilterList()
            mangaExtension != null ->
                (mangaExtension!!.sources.getOrNull(sourceIndex) as? CatalogueSource)
                    ?.getFilterList()
            // A second set built from the same declaration, so the chips compare against the
            // plugin's own defaults rather than against zero/empty.
            isNovel -> LNReaderFilterSet.from(novelFilterDeclaration)?.filterList
            else -> null
        }
    }

    private fun buildActiveFilterChips(): List<ActiveFilterChip> {
        val out = mutableListOf<ActiveFilterChip>()
        when (val current = currentFilters) {
            is FilterList -> {
                ensureDefaultFilters()
                val defaults = (defaultFilters as? FilterList)?.list
                current.list.forEachIndexed { i, f ->
                    collectMangaChips(f, defaults?.getOrNull(i), out)
                }
            }
            is AnimeFilterList -> {
                ensureDefaultFilters()
                val defaults = (defaultFilters as? AnimeFilterList)?.list
                current.list.forEachIndexed { i, f ->
                    collectAnimeChips(f, defaults?.getOrNull(i), out)
                }
            }
        }
        return out
    }

    @Suppress("UNCHECKED_CAST")
    private fun collectMangaChips(
        f: Filter<*>,
        default: Filter<*>?,
        out: MutableList<ActiveFilterChip>,
    ) {
        when (f) {
            is Filter.Select<*> -> {
                val state = (f as Filter<Int>).state
                val defaultState = (default as? Filter<Int>)?.state ?: 0
                if (state != defaultState) {
                    val value = f.values.getOrNull(state)?.toString() ?: return
                    out.add(ActiveFilterChip("${f.name}: $value") {
                        (f as Filter<Int>).state = defaultState
                    })
                }
            }
            is Filter.Text -> {
                val state = (f as Filter<String>).state
                val defaultState = (default as? Filter<String>)?.state ?: ""
                if (state != defaultState) {
                    out.add(ActiveFilterChip("${f.name}: $state") {
                        (f as Filter<String>).state = defaultState
                    })
                }
            }
            is Filter.CheckBox -> {
                val state = (f as Filter<Boolean>).state
                val defaultState = (default as? Filter<Boolean>)?.state ?: false
                if (state != defaultState) {
                    out.add(ActiveFilterChip(f.name) {
                        (f as Filter<Boolean>).state = defaultState
                    })
                }
            }
            is Filter.TriState -> {
                val state = (f as Filter<Int>).state
                val defaultState = (default as? Filter<Int>)?.state ?: Filter.TriState.STATE_IGNORE
                if (state == defaultState) return
                val label = when (state) {
                    Filter.TriState.STATE_INCLUDE -> f.name
                    Filter.TriState.STATE_EXCLUDE -> getString(R.string.filter_exclude, f.name)
                    else -> return
                }
                out.add(ActiveFilterChip(label) {
                    (f as Filter<Int>).state = defaultState
                })
            }
            is Filter.Sort -> {
                val state = (f as Filter<Filter.Sort.Selection?>).state
                val defaultState = (default as? Filter<Filter.Sort.Selection?>)?.state
                if (sortSelectionEquals(state, defaultState)) return
                if (state == null) return
                val name = f.values.getOrNull(state.index) ?: return
                val arrow = if (state.ascending) "↑" else "↓"
                out.add(ActiveFilterChip("${f.name}: $name $arrow") {
                    (f as Filter<Filter.Sort.Selection?>).state = defaultState
                })
            }
            is Filter.Group<*> -> {
                val children = (f.state as? List<*>) ?: return
                val defaultChildren = (default as? Filter.Group<*>)?.state as? List<*>
                val allCheckBoxes = children.isNotEmpty() && children.all { it is Filter.CheckBox }
                if (allCheckBoxes) {
                    val hasChanges = children.indices.any { i ->
                        val child = children[i] as? Filter<Boolean> ?: return@any false
                        val defState = (defaultChildren?.getOrNull(i) as? Filter<Boolean>)?.state ?: false
                        child.state != defState
                    }
                    if (hasChanges) {
                        children.forEach { child ->
                            @Suppress("UNCHECKED_CAST")
                            val cb = child as Filter<Boolean>
                            if (cb.state) {
                                out.add(ActiveFilterChip((child as Filter.CheckBox).name) {
                                    cb.state = false
                                })
                            }
                        }
                    }
                } else {
                    children.forEachIndexed { i, child ->
                        if (child is Filter<*>) {
                            collectMangaChips(child, defaultChildren?.getOrNull(i) as? Filter<*>, out)
                        }
                    }
                }
            }
            else -> Unit
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun collectAnimeChips(
        f: AnimeFilter<*>,
        default: AnimeFilter<*>?,
        out: MutableList<ActiveFilterChip>,
    ) {
        when (f) {
            is AnimeFilter.Select<*> -> {
                val state = (f as AnimeFilter<Int>).state
                val defaultState = (default as? AnimeFilter<Int>)?.state ?: 0
                if (state != defaultState) {
                    val value = f.values.getOrNull(state)?.toString() ?: return
                    out.add(ActiveFilterChip("${f.name}: $value") {
                        (f as AnimeFilter<Int>).state = defaultState
                    })
                }
            }
            is AnimeFilter.Text -> {
                val state = (f as AnimeFilter<String>).state
                val defaultState = (default as? AnimeFilter<String>)?.state ?: ""
                if (state != defaultState) {
                    out.add(ActiveFilterChip("${f.name}: $state") {
                        (f as AnimeFilter<String>).state = defaultState
                    })
                }
            }
            is AnimeFilter.CheckBox -> {
                val state = (f as AnimeFilter<Boolean>).state
                val defaultState = (default as? AnimeFilter<Boolean>)?.state ?: false
                if (state != defaultState) {
                    out.add(ActiveFilterChip(f.name) {
                        (f as AnimeFilter<Boolean>).state = defaultState
                    })
                }
            }
            is AnimeFilter.TriState -> {
                val state = (f as AnimeFilter<Int>).state
                val defaultState = (default as? AnimeFilter<Int>)?.state
                    ?: AnimeFilter.TriState.STATE_IGNORE
                if (state == defaultState) return
                val label = when (state) {
                    AnimeFilter.TriState.STATE_INCLUDE -> f.name
                    AnimeFilter.TriState.STATE_EXCLUDE -> getString(R.string.filter_exclude, f.name)
                    else -> return
                }
                out.add(ActiveFilterChip(label) {
                    (f as AnimeFilter<Int>).state = defaultState
                })
            }
            is AnimeFilter.Sort -> {
                val state = (f as AnimeFilter<AnimeFilter.Sort.Selection?>).state
                val defaultState = (default as? AnimeFilter<AnimeFilter.Sort.Selection?>)?.state
                if (animeSortSelectionEquals(state, defaultState)) return
                if (state == null) return
                val name = f.values.getOrNull(state.index) ?: return
                val arrow = if (state.ascending) "↑" else "↓"
                out.add(ActiveFilterChip("${f.name}: $name $arrow") {
                    (f as AnimeFilter<AnimeFilter.Sort.Selection?>).state = defaultState
                })
            }
            is AnimeFilter.Group<*> -> {
                val children = (f.state as? List<*>) ?: return
                val defaultChildren = (default as? AnimeFilter.Group<*>)?.state as? List<*>
                val allCheckBoxes = children.isNotEmpty() && children.all { it is AnimeFilter.CheckBox }
                if (allCheckBoxes) {
                    val hasChanges = children.indices.any { i ->
                        val child = children[i] as? AnimeFilter<Boolean> ?: return@any false
                        val defState = (defaultChildren?.getOrNull(i) as? AnimeFilter<Boolean>)?.state ?: false
                        child.state != defState
                    }
                    if (hasChanges) {
                        children.forEach { child ->
                            @Suppress("UNCHECKED_CAST")
                            val cb = child as AnimeFilter<Boolean>
                            if (cb.state) {
                                out.add(ActiveFilterChip((child as AnimeFilter.CheckBox).name) {
                                    cb.state = false
                                })
                            }
                        }
                    }
                } else {
                    children.forEachIndexed { i, child ->
                        if (child is AnimeFilter<*>) {
                            collectAnimeChips(
                                child,
                                defaultChildren?.getOrNull(i) as? AnimeFilter<*>,
                                out,
                            )
                        }
                    }
                }
            }
            else -> Unit
        }
    }

    private fun sortSelectionEquals(
        a: Filter.Sort.Selection?,
        b: Filter.Sort.Selection?,
    ): Boolean {
        if (a === b) return true
        if (a == null || b == null) return false
        return a.index == b.index && a.ascending == b.ascending
    }

    private fun animeSortSelectionEquals(
        a: AnimeFilter.Sort.Selection?,
        b: AnimeFilter.Sort.Selection?,
    ): Boolean {
        if (a === b) return true
        if (a == null || b == null) return false
        return a.index == b.index && a.ascending == b.ascending
    }

    fun openManageFilters() {
        val chips = buildActiveFilterChips()
        ManageFiltersDialog.show(
            this,
            chips.map { chip -> ActiveFilterChip(chip.label) { chip.onRemove(); reload() } }
        ) {
            chips.forEach { it.onRemove() }
            reload()
        }
    }

    private fun loadPage(page: Int) {
        loadJob?.cancel()
        val showLoading = items.isEmpty()
        if (showLoading) loading = true

        loadJob = lifecycleScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) { fetch(page) }
            }
            result.exceptionOrNull()?.let { if (it is kotlinx.coroutines.CancellationException) throw it }
            loading = false
            refreshing = false
            val list = result.getOrNull()
            if (result.isFailure) {
                Logger.log(result.exceptionOrNull() ?: Exception("fetch failed"))
                snackString(getString(R.string.search_fetch_error))
                if (items.isEmpty()) {
                    val reason = friendlyErrorReason(result.exceptionOrNull())
                    val base = getString(R.string.search_fetch_error)
                    empty = R.drawable.ic_round_error_outline_24 to (if (reason != null) "$base\n$reason" else base)
                }
                return@launch
            }
            val entries = list?.first ?: emptyList()
            endReached = list?.second != true
            if (page == 1) {
                items.clear()
                expanded = emptySet()
            }
            items.addAll(entries)
            if (items.isEmpty()) {
                empty = R.drawable.ic_round_search_off_24 to getString(R.string.no_results_found)
            } else {
                empty = null
                currentPage = page
            }
        }
    }

    private suspend fun fetch(page: Int): Pair<List<BrowseItem>, Boolean> {
        return if (animeExtension != null) {
            val source = animeExtension!!.sources.getOrNull(sourceIndex) as? AnimeCatalogueSource
                ?: return emptyList<BrowseItem>() to false
            val res: AnimesPage = when (currentMode) {
                Mode.POPULAR -> source.getPopularAnime(page)
                Mode.LATEST -> source.getLatestUpdates(page)
                Mode.FILTER -> {
                    val fl = currentFilters as? AnimeFilterList ?: source.getFilterList()
                    source.getSearchAnime(page, "", fl)
                }
                Mode.SEARCH -> {
                    val fl = currentFilters as? AnimeFilterList ?: source.getFilterList()
                    source.getSearchAnime(page, currentQuery, fl)
                }
            }
            res.animes.map { BrowseItem.fromAnime(it) } to res.hasNextPage
        } else if (mangaExtension != null) {
            val source = mangaExtension!!.sources.getOrNull(sourceIndex) as? CatalogueSource
                ?: return emptyList<BrowseItem>() to false
            // The suspend API, not the Observable one: extensions on lib 1.6 implement only these
            // and leave `popularMangaRequest` and friends as throwing stubs, while older ones
            // inherit a bridge that forwards to their Observable implementations.
            val res: MangasPage = when (currentMode) {
                Mode.POPULAR -> source.getPopularManga(page)
                Mode.LATEST -> source.getLatestUpdates(page)
                Mode.FILTER -> {
                    val fl = currentFilters as? FilterList ?: source.getFilterList()
                    source.getSearchManga(page, "", fl)
                }
                Mode.SEARCH -> {
                    val fl = currentFilters as? FilterList ?: source.getFilterList()
                    source.getSearchManga(page, currentQuery, fl)
                }
            }
            res.mangas.map { BrowseItem.fromManga(it) } to res.hasNextPage
        } else if (novelParser != null) {
            val parser = novelParser!!
            // `searchNovels` takes no filters, which is the plugin API's own limitation — a text
            // search ignores them the same way it does in LNReader.
            val filters = novelFilters()?.valuesJson()
            val results = when (currentMode) {
                Mode.SEARCH -> parser.searchPage(currentQuery, page)
                Mode.LATEST -> parser.popular(page, showLatest = true, filtersJson = filters)
                Mode.POPULAR, Mode.FILTER ->
                    parser.popular(page, showLatest = false, filtersJson = filters)
            }
            // Plugins report no total and no "has more"; an empty page is the end of the listing.
            results.map { BrowseItem.fromNovel(it) } to results.isNotEmpty()
        } else {
            emptyList<BrowseItem>() to false
        }
    }

    private fun openInfo(item: BrowseItem, coverImage: ImageView) {
        val transitionName = ViewCompat.getTransitionName(coverImage)!!
        val intent = Intent(this, ExtensionMediaInfoActivity::class.java).apply {
            putExtra(ExtensionMediaInfoActivity.EXTRA_PKG,
                animeExtension?.pkgName ?: mangaExtension?.pkgName ?: novelPlugin?.id)
            putExtra(ExtensionMediaInfoActivity.EXTRA_TYPE, type)
            putExtra(ExtensionMediaInfoActivity.EXTRA_LANG_INDEX, sourceIndex)
            if (item.anime != null) putExtra(ExtensionMediaInfoActivity.EXTRA_ANIME, item.anime)
            if (item.manga != null) putExtra(ExtensionMediaInfoActivity.EXTRA_MANGA, item.manga)
            if (item.novel != null) putExtra(ExtensionMediaInfoActivity.EXTRA_NOVEL, item.novel)
            putExtra("transitionName", transitionName)
        }
        val options = ActivityOptionsCompat.makeSceneTransitionAnimation(
            this,
            coverImage,
            transitionName
        ).toBundle()
        startActivity(intent, options)
    }

    private fun openInBrowser(item: BrowseItem) {
        try {
            val url = when {
                item.anime != null -> (animeExtension?.sources?.getOrNull(sourceIndex)
                    as? eu.kanade.tachiyomi.animesource.online.AnimeHttpSource)
                    ?.getAnimeUrl(item.anime)
                item.manga != null -> (mangaExtension?.sources?.getOrNull(sourceIndex)
                    as? eu.kanade.tachiyomi.source.online.HttpSource)
                    ?.getMangaUrl(item.manga)
                // Novel sources have no base url to resolve against, so only an already-absolute
                // link is worth handing to a browser.
                item.novel != null -> item.novel.link.takeIf {
                    it.startsWith("http://") || it.startsWith("https://")
                }
                else -> null
            }
            if (url.isNullOrBlank()) {
                snackString(getString(R.string.no_results_found))
                return
            }
            startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
        } catch (e: Exception) {
            snackString(ani.dantotsu.getAppString(R.string.failed_open_link, e.message))
        }
    }
}

data class BrowseItem(
    val title: String,
    val thumbnail: String?,
    val anime: SAnime? = null,
    val manga: SManga? = null,
    val novel: ShowResponse? = null,
) {
    /** A stable per-item identifier for the shared-element transition name — see [mediaCoverTransitionName]. */
    val uniqueId: String get() = anime?.url ?: manga?.url ?: novel?.link ?: title

    companion object {
        fun fromAnime(a: SAnime) = BrowseItem(a.title, a.thumbnail_url, anime = a)
        fun fromManga(m: SManga) = BrowseItem(m.title, m.thumbnail_url, manga = m)
        fun fromNovel(n: ShowResponse) = BrowseItem(n.name, n.coverUrl.url, novel = n)
    }
}
