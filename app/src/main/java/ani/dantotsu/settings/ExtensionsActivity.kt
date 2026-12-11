package ani.dantotsu.settings

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.AutoCompleteTextView
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.doOnAttach
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.core.widget.doOnTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.dismissKeyboard
import ani.dantotsu.initActivity
import ani.dantotsu.media.MediaPanes
import ani.dantotsu.media.MediaType
import ani.dantotsu.navBarHeight
import ani.dantotsu.others.AndroidBug5497Workaround
import ani.dantotsu.others.LanguageMapper
import ani.dantotsu.parsers.ParserTestActivity
import ani.dantotsu.parsers.novel.lnreader.LNReaderPluginManager
import ani.dantotsu.settings.extensionprefs.AnimeSourcePreferencesFragment
import ani.dantotsu.settings.extensionprefs.MangaSourcePreferencesFragment
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.statusBarHeight
import ani.dantotsu.stripSpansOnPaste
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.SharedAxisPager
import ani.dantotsu.ui.compose.SharedAxisTabStrip
import ani.dantotsu.ui.compose.TabStripStyle
import ani.dantotsu.ui.compose.ViewTheme
import ani.dantotsu.ui.compose.rememberSharedAxisTabsState
import ani.dantotsu.ui.compose.viewText
import ani.dantotsu.util.choiceBottomSheet
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.util.Locale

/**
 * The extensions screen: a header, the tabs (updates, then installed and available sources of
 * each kind) and the search field under them. Drawn by Compose; the search field and a source's
 * preferences, opened over the tabs, are still Views.
 */
class ExtensionsActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_OPEN_SOURCE_ID = "open_source_id"
        const val EXTRA_OPEN_SOURCE_TYPE = "open_source_type"
    }

    /**
     * The pages, Updates only while there are updates. Each is kept by what it is, not where it
     * sits, so dropping the Updates tab never hands one page's list to another.
     */
    private enum class Page(val label: String) {
        UPDATES("Updates"),
        INSTALLED_ANIME("Installed Anime"),
        ANIME("Available Anime"),
        INSTALLED_MANGA("Installed Manga"),
        MANGA("Available Manga"),
        INSTALLED_NOVELS("Installed Novels"),
        NOVELS("Available Novels");

        /** Language and repository apply to browsing an available list; checking for updates doesn't. */
        val browsing get() = this == ANIME || this == MANGA || this == NOVELS

        val type
            get() = when (this) {
                UPDATES, INSTALLED_ANIME, ANIME -> MediaType.ANIME
                INSTALLED_MANGA, MANGA -> MediaType.MANGA
                INSTALLED_NOVELS, NOVELS -> MediaType.NOVEL
            }
    }

    private var hasUpdates by mutableStateOf(false)

    private val pages: List<Page>
        get() = if (hasUpdates) Page.entries else Page.entries - Page.UPDATES

    private val pager = PagerState(0) { pages.size }

    /** The pages made so far: one is made when the pager first lays it out. */
    private val made = mutableStateMapOf<Page, ExtensionsPage>()

    /** Whether a source's preferences are open over the tabs. */
    private var preferencesOpen by mutableStateOf(false)
    private var checkingUpdates by mutableStateOf(false)
    private var keyboardShown by mutableStateOf(false)

    private var searchField: AutoCompleteTextView? = null
    private lateinit var preferences: FrameLayout

    private fun page(page: Page): ExtensionsPage = made.getOrPut(page) {
        when (page) {
            Page.UPDATES -> ExtensionUpdatesPage()
            Page.INSTALLED_ANIME -> InstalledAnimeExtensionsPage()
            Page.ANIME -> AnimeExtensionsPage()
            Page.INSTALLED_MANGA -> InstalledMangaExtensionsPage()
            Page.MANGA -> MangaExtensionsPage()
            Page.INSTALLED_NOVELS -> InstalledNovelExtensionsPage()
            Page.NOVELS -> NovelExtensionsPage()
        }.also { it.attach(this) }
    }

    private val currentPage: Page?
        get() = pages.getOrNull(pager.currentPage)

    private fun currentHandler() = currentPage?.let { made[it] } as? SearchQueryHandler

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()

        // From the list the Updates tab itself shows, not the stored counts: those could be stale,
        // and counted light-novel plugin updates the tab has no place for, so it opened empty.
        hasUpdates = ExtensionUpdateRunner.pendingUpdates().isNotEmpty()

        // Positions as callers know them, counting the Updates tab.
        val initialTab = intent.getIntExtra("tab", -1)
        if (initialTab in 0..Page.entries.lastIndex) {
            pager.requestScrollToPage(pages.indexOf(Page.entries[initialTab]).coerceAtLeast(0))
        }

        // A View for the source preferences' fragments, there from the start so the fragment
        // manager always finds it; over the tabs, under the header, while one is open.
        preferences = FrameLayout(this).apply {
            id = R.id.fragmentExtensionsContainer
            isVisible = false
            // The tabs are only faded out under it: they mustn't get its touches.
            isClickable = true
        }
        val root = FrameLayout(this).apply {
            addView(ComposeView(context).apply { setContent { ViewTheme { Screen() } } })
            addView(
                preferences,
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    .apply { topMargin = (48 * resources.displayMetrics.density).toInt() },
            )
        }
        setContentView(
            root,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT).apply {
                topMargin = statusBarHeight
                bottomMargin = navBarHeight
            },
        )
        initActivity(this)
        AndroidBug5497Workaround.assistActivity(this) { keyboardShown = it }

        watchForUpdates()

        // If requested, open a source's preferences straight away.
        val openId = intent.getLongExtra(EXTRA_OPEN_SOURCE_ID, -1L)
        val openType = intent.getStringExtra(EXTRA_OPEN_SOURCE_TYPE)
        if (savedInstanceState == null && openId != -1L && (openType == "manga" || openType == "anime")) {
            val anime = openType == "anime"
            pager.requestScrollToPage(pages.indexOf(if (anime) Page.INSTALLED_ANIME else Page.INSTALLED_MANGA))
            preferences.updatePadding(top = statusBarHeight)
            showSourcePreferences(anime, openId, null)
        }
    }

    override fun onResume() {
        super.onResume()
        made.values.forEach { it.onResume() }
    }

    override fun onDestroy() {
        super.onDestroy()
        made.values.forEach { it.dispose() }
    }

    /**
     * Opens a source's preferences over the tabs, the header blanked; closing them ([onClose] runs
     * first) brings the tabs back as they were.
     */
    fun showSourcePreferences(anime: Boolean, sourceId: Long, onClose: (() -> Unit)?) {
        val close = {
            onClose?.invoke()
            showPreferences(false)
        }
        val fragment: Fragment =
            if (anime) AnimeSourcePreferencesFragment().getInstance(sourceId, close)
            else MangaSourcePreferencesFragment().getInstance(sourceId, close)
        showPreferences(true)
        preferences.doOnAttach {
            supportFragmentManager.beginTransaction()
                .setCustomAnimations(R.anim.slide_up, R.anim.slide_down, R.anim.slide_up, R.anim.slide_down)
                .replace(R.id.fragmentExtensionsContainer, fragment)
                .addToBackStack(null)
                .commit()
        }
    }

    private fun showPreferences(show: Boolean) {
        // Hiding the field behind the preferences has to take the query and the keyboard with it,
        // or the list stays filtered by a search field that isn't on screen any more.
        if (show) searchField?.let {
            it.setText("")
            it.dismissKeyboard()
        }
        preferencesOpen = show
        preferences.isVisible = show
    }

    @Composable
    private fun Screen() {
        val tabs = rememberSharedAxisTabsState(pager)
        val capped = if (MediaPanes.isTwoPane(LocalConfiguration.current)) Modifier.widthIn(max = 840.dp) else Modifier
        val density = LocalDensity.current
        val selected = tabs.selected
        // A change of tab starts the new one unfiltered.
        LaunchedEffect(selected) {
            searchField?.let {
                it.setText("")
                it.clearFocus()
            }
        }
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Header(capped, pages.getOrNull(selected))
            // Hidden rather than left out while preferences are open, so the pages keep their place.
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .alpha(if (preferencesOpen) 0f else 1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                SharedAxisTabStrip(
                    tabs, pages.map { it.label }, capped,
                    TabStripStyle(contentStart = 32.dp, tabPadding = 16.dp),
                )
                SharedAxisPager(tabs, Modifier.fillMaxWidth().weight(1f), key = { pages[it] }) { index ->
                    pages.getOrNull(index)?.let { page(it).Content() }
                }
                SearchField(
                    capped
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = with(density) { (statusBarHeight + if (keyboardShown) 0 else navBarHeight).toDp() }),
                )
            }
        }
    }

    /** The back button, the title and the buttons the tab showing wants. */
    @Composable
    private fun Header(modifier: Modifier, page: Page?) {
        val colors = LocalViewColors.current
        val browsing = page?.browsing == true
        Row(modifier.fillMaxWidth().height(48.dp)) {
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
            Text(
                if (preferencesOpen) "" else stringResource(R.string.extensions),
                style = viewText(Fonts.poppinsBold, 16.sp, colors.primary),
                maxLines = 2,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 32.dp)
                    .align(ViewCenter),
            )
            Row(Modifier.padding(horizontal = 16.dp)) {
                // Updates are about what's installed; on a browsing tab the button only crowds the title.
                if (!browsing) HeaderIcon(
                    R.drawable.ic_round_refresh_24, stringResource(R.string.check_extension_updates),
                    enabled = !checkingUpdates, onClick = ::checkForUpdates,
                )
                HeaderIcon(R.drawable.ic_round_blind_24, stringResource(R.string.sort_by)) {
                    startActivity(Intent(this@ExtensionsActivity, ParserTestActivity::class.java))
                }
                if (browsing) HeaderIcon(R.drawable.ic_github, stringResource(R.string.sort_by)) {
                    openRepositories(page!!.type)
                }
                if (browsing && !preferencesOpen) HeaderIcon(R.drawable.ic_round_translate_24, stringResource(R.string.sort_by)) {
                    pickLanguage()
                }
            }
        }
    }

    /** An ImageButton with ?selectableItemBackground: 48dp, the icon in the middle. */
    @Composable
    private fun HeaderIcon(icon: Int, description: String, enabled: Boolean = true, onClick: () -> Unit) {
        Box(
            Modifier
                .size(48.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(color = LocalViewColors.current.controlHighlight),
                    enabled = enabled,
                    onClick = onClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painterResource(icon),
                contentDescription = description,
                colorFilter = ColorFilter.tint(LocalViewColors.current.onBackground),
            )
        }
    }

    /** The search field: a View, the outlined Material field the screen always had. */
    @Composable
    private fun SearchField(modifier: Modifier) {
        AndroidView(
            factory = { context ->
                FrameLayout(context).also { frame ->
                    LayoutInflater.from(context).inflate(R.layout.extensions_search_field, frame, true)
                    searchField = frame.findViewById<AutoCompleteTextView>(R.id.searchViewText).apply {
                        stripSpansOnPaste()
                        doOnTextChanged { text, _, _, _ ->
                            currentHandler()?.updateContentBasedOnQuery(text?.toString()?.trim())
                        }
                    }
                }
            },
            onRelease = { searchField = null },
            modifier = modifier,
        )
    }

    private fun pickLanguage() {
        val languageOptions = LanguageMapper.Companion.Language.entries.map { entry ->
            entry.name.lowercase().replace("_", " ")
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
        }
        val listOrder: String = PrefManager.getVal(PrefName.LangSort)
        val index = LanguageMapper.Companion.Language.entries.indexOfFirst { it.code == listOrder }
        choiceBottomSheet(getString(R.string.language), languageOptions, index) { which ->
            PrefManager.setVal(PrefName.LangSort, LanguageMapper.Companion.Language.entries[which].code)
            currentHandler()?.notifyDataChanged()
        }
    }

    /**
     * Asks every repository again for what's new, rather than waiting for the next scheduled
     * check, and says what it found. The Updates tab follows by itself ([watchForUpdates]).
     */
    private fun checkForUpdates() {
        checkingUpdates = true
        snackString(getString(R.string.checking_extension_updates))
        lifecycleScope.launch {
            val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { coroutineScope {
                listOf(
                    async { runCatching { Injekt.get<eu.kanade.tachiyomi.extension.anime.AnimeExtensionManager>().findAvailableExtensions() }.isSuccess },
                    async { runCatching { Injekt.get<eu.kanade.tachiyomi.extension.manga.MangaExtensionManager>().findAvailableExtensions() }.isSuccess },
                    async { runCatching { Injekt.get<ani.dantotsu.parsers.novel.NovelExtensionManager>().findAvailableExtensions() }.isSuccess },
                    async { runCatching { Injekt.get<LNReaderPluginManager>().findAvailablePlugins() }.isSuccess },
                ).map { it.await() }.all { it }
            } }
            checkingUpdates = false
            val count = ExtensionUpdateRunner.pendingUpdates().size
            snackString(
                when {
                    count > 0 -> resources.getQuantityString(R.plurals.extension_updates_found, count, count)
                    ok -> getString(R.string.extensions_up_to_date)
                    else -> getString(R.string.update_check_failed)
                }
            )
        }
    }

    /**
     * The Updates tab comes and goes as updates do — a repository check finishing while the screen
     * is open, or the last update installed — following the very list it shows.
     */
    private fun watchForUpdates() {
        val flows = listOf(
            Injekt.get<eu.kanade.tachiyomi.extension.anime.AnimeExtensionManager>().installedExtensionsFlow,
            Injekt.get<eu.kanade.tachiyomi.extension.manga.MangaExtensionManager>().installedExtensionsFlow,
            Injekt.get<ani.dantotsu.parsers.novel.NovelExtensionManager>().installedExtensionsFlow,
        )
        lifecycleScope.launch {
            kotlinx.coroutines.flow.combine(flows) { ExtensionUpdateRunner.pendingUpdates().isNotEmpty() }
                .collect { now -> if (now != hasUpdates) showUpdatesTab(now, stay = true) }
        }
    }

    /**
     * Adds or drops the Updates tab, staying on the page that was showing ([stay]) or going to
     * Installed Anime. A dropped Updates page is let go: shown again, it starts afresh.
     */
    private fun showUpdatesTab(show: Boolean, stay: Boolean) {
        val showing = currentPage
        hasUpdates = show
        if (!show) made.remove(Page.UPDATES)?.dispose()
        val at = showing?.takeIf { stay }?.let { pages.indexOf(it) }?.takeIf { it >= 0 }
            ?: pages.indexOf(Page.INSTALLED_ANIME)
        pager.requestScrollToPage(at)
    }

    fun onExtensionUpdatesFinished() =
        showUpdatesTab(ExtensionUpdateRunner.pendingUpdates().isNotEmpty(), stay = false)

    private fun openRepositories(type: MediaType) {
        val repos: Set<String> = when (type) {
            MediaType.ANIME -> PrefManager.getVal(PrefName.AnimeExtensionRepos)
            MediaType.MANGA -> PrefManager.getVal(PrefName.MangaExtensionRepos)
            // Novel sources come in two kinds and the user should not have to know which a URL
            // is, so both lists are shown together and [addNovelRepo] sorts it out.
            MediaType.NOVEL -> PrefManager.getVal<Set<String>>(PrefName.NovelExtensionRepos) +
                PrefManager.getVal<Set<String>>(PrefName.LNReaderRepos)
        }
        val onAdd: (String, MediaType) -> Unit =
            if (type == MediaType.NOVEL) { url, _ -> addNovelRepo(url) }
            else AddRepositoryBottomSheet::addRepo
        val onRemove: (String, MediaType) -> Unit =
            if (type == MediaType.NOVEL) { url, _ -> removeNovelRepo(url) }
            else AddRepositoryBottomSheet::removeRepo
        AddRepositoryBottomSheet.newInstance(type, repos.toList(), onAdd, onRemove)
            .show(supportFragmentManager, "add_repo")
    }

    /**
     * Files a novel repository under whichever kind it turns out to be.
     *
     * An LNReader index is a JSON array of plugin records; an extension repository index is an
     * object. Probing is worth the request: the two are indistinguishable by URL, and filing one
     * under the wrong list means it silently lists nothing.
     */
    private fun addNovelRepo(url: String) {
        lifecycleScope.launch {
            val manager = Injekt.get<LNReaderPluginManager>()
            if (manager.looksLikePluginIndex(url)) {
                val repos: Set<String> = PrefManager.getVal(PrefName.LNReaderRepos)
                PrefManager.setVal(PrefName.LNReaderRepos, repos + url)
                manager.findAvailablePlugins()
            } else {
                AddRepositoryBottomSheet.addRepo(url, MediaType.NOVEL)
            }
        }
    }

    private fun removeNovelRepo(url: String) {
        val plugins: Set<String> = PrefManager.getVal(PrefName.LNReaderRepos)
        if (url in plugins) {
            PrefManager.setVal(PrefName.LNReaderRepos, plugins - url)
            lifecycleScope.launch { Injekt.get<LNReaderPluginManager>().findAvailablePlugins() }
        } else {
            AddRepositoryBottomSheet.removeRepo(url, MediaType.NOVEL)
        }
    }
}

interface SearchQueryHandler {
    fun updateContentBasedOnQuery(query: String?)
    fun notifyDataChanged()
}
