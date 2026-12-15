package ani.dantotsu.media.user

import ani.dantotsu.util.hideEmptyState
import ani.dantotsu.util.Logger
import ani.dantotsu.util.showNoResults
import android.os.Bundle
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.inputmethod.InputMethodManager
import android.widget.TextView
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import androidx.core.view.isVisible
import ani.dantotsu.media.awaitListForReturn
import androidx.core.view.updateLayoutParams
import androidx.core.widget.addTextChangedListener
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.connections.mangaupdates.MangaUpdates
import ani.dantotsu.databinding.ActivityListBinding
import ani.dantotsu.dismissKeyboard
import ani.dantotsu.getThemeColor
import ani.dantotsu.hideSystemBarsExtendView
import ani.dantotsu.initActivity
import ani.dantotsu.media.ActiveFilterChip
import ani.dantotsu.media.ManageFiltersDialog
import ani.dantotsu.settings.enableSettingsLongPress
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.statusBarHeight
import ani.dantotsu.stripSpansOnPaste
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private const val KEY_SEARCH_OPEN = "searchOpen"

class ListActivity : AppCompatActivity() {
    /**
     * Coming back into view — from a media page, among others. The list may have rebuilt its rows
     * while it was hidden (the MangaUpdates entries landing swap it to the merged adapter), so a
     * cover flying back waits until the new rows exist, or it finds none and doesn't play.
     *
     * Here rather than in onActivityReenter: that is only called when the returning page sets a
     * result, which the media pages don't, so it never ran. A restart always happens, and before
     * the return transition picks its target.
     */
    override fun onRestart() {
        super.onRestart()
        awaitListForReturn()
    }

    private lateinit var binding: ActivityListBinding
    private val scope = lifecycleScope
    private var selectedTabIdx = 0
    // Base label of the selected tab without the count suffix, e.g. "Reading" or "MangaUpdates"
    private var selectedTabBase: String? = null
    // When the user is actively searching, preserve the tab base so rebuilds don't
    // jump away while results update asynchronously.
    // Prefer preserving a stable tab tag key when possible (set on tabs during build).
    private var preservedTabKeyDuringSearch: String? = null
    private val model: ListViewModel by viewModels()
    /** Position of the dedicated MangaUpdates aggregate tab in the ViewPager, or -1 if absent. */
    private var muTabPosition: Int = -1
    /** Position where the first "Separate" custom MU tab is inserted (before the aggregate tab). */
    private var muSeparateTabsStart: Int = -1
    /** Keys of "Separate" custom MU lists that get their own tabs before [muTabPosition]. */
    private var muSeparateTabs: List<String> = emptyList()
    private val muStandardKeys = setOf("Reading", "Planning", "Completed", "Dropped", "Paused")
    private var anime: Boolean = true
    private var offline: Boolean = false
    private var lastTabSignature: String = ""
    private lateinit var frame: UserListFrame

    override fun onDestroy() {
        // Refresh.activity holds an entry per open screen; without this every visit leaves one.
        Refresh.activity.remove(this.hashCode())
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        ThemeManager(this).applyTheme()
        // Before initActivity: it attaches the rate-limit badge and download pill to the window,
        // which installs its content, and a window feature can't be requested after that.
        val immersive = PrefManager.getVal<Boolean>(PrefName.ImmersiveMode)
        if (immersive) requestWindowFeature(Window.FEATURE_NO_TITLE)
        binding = ActivityListBinding.inflate(layoutInflater)
        // Every other list screen calls this; this one never did, which is why it was the one
        // place the AniList rate-limit badge and the download pill never appeared — both are
        // attached from here. It also brings the language preference and the navigation-bar theme,
        // which this screen had likewise been inheriting from whatever activity ran last.
        initActivity(this)

        val primaryColor = getThemeColor(com.google.android.material.R.attr.colorSurface)
        val primaryTextColor = getThemeColor(androidx.appcompat.R.attr.colorPrimary)

        window.statusBarColor = primaryColor
        window.navigationBarColor = primaryColor
        binding.listed.visibility = View.GONE
        binding.listAppBar.setBackgroundColor(primaryColor)
        binding.listTitle.setTextColor(primaryTextColor)
        if (!immersive) {
            this.window.statusBarColor =
                ContextCompat.getColor(this, R.color.nav_bg_inv)
        } else {
            hideSystemBarsExtendView()
            binding.settingsContainer.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                topMargin = statusBarHeight
            }
        }
        frame = UserListFrame(this, binding)
        frame.view.fitsSystemWindows = !immersive

        val anime = intent.getBooleanExtra("anime", true)
        this.anime = anime
        this.offline = intent.getBooleanExtra("offline", false)
        binding.listTitle.text = if (offline) {
            getString(if (anime) R.string.downloaded_anime else R.string.downloaded_manga)
        } else {
            getString(
                R.string.user_list, intent.getStringExtra("username"),
                if (anime) getString(R.string.anime) else getString(R.string.manga)
            )
        }

        binding.listBack.enableSettingsLongPress()
        binding.listBack.setOnClickListener {
            finish()
        }
        frame.onSettled = { index ->
            selectedTabIdx = index
            selectedTabBase = frame.labelAt(index)?.replace(Regex(" \\(.+\\)$"), "")
            // Keep preservedTabKeyDuringSearch in sync when the user explicitly navigates
            // to a different tab while the search view is open.
            if (binding.searchViewText.text.isNotEmpty()) {
                preservedTabKeyDuringSearch = frame.tagAt(index)
                    ?: selectedTabBase?.let { "TEXT:$it" }
            }
        }

        model.getLists().observe(this) {
            if (it != null) {
                binding.listProgressBar.visibility = View.GONE
                buildTabs(it, model.getFilteredMuLists().value)
            }
        }

        // Observe current filters to update chips when filters are reapplied
        model.currentFilters.observe(this) { filters ->
            if (filters != null) {
                updateFilterChips(filters)
            }
        }

        // Update tab counts once MU lists finish loading (or when search filters them)
        model.getFilteredMuLists().observe(this) { muMap ->
            if (muMap == null) return@observe
            val aniMap = model.getLists().value ?: return@observe
            buildTabs(aniMap, muMap)
        }

        // Default to false (not "needs load") — this activity is recreated on every rotation, so a
        // key of this.hashCode() never matches its pre-rotation entry, and defaulting to true would
        // refetch from AniList on every orientation change even though the ViewModel (which does
        // survive rotation) already has the data. Only kick off a load when the ViewModel doesn't.
        val live = Refresh.activity.getOrPut(this.hashCode()) { MutableLiveData(false) }
        live.observe(this) {
            if (it) {
                scope.launch {
                    withContext(Dispatchers.IO) {
                        if (offline) {
                            model.loadDownloadedLists(anime, applicationContext)
                        } else {
                            model.loadLists(
                                anime,
                                intent.getIntExtra("userId", 0)
                            )
                        }
                    }
                    model.loaded = true
                    live.postValue(false)
                }
            }
        }
        if (!model.loaded) live.postValue(true)

        updateSortIcon(anime)

        binding.listSort.setOnClickListener {
            val popup = PopupMenu(this, it)
            popup.setOnMenuItemClickListener { item ->
                if (item.itemId == R.id.view_mode) {
                    val grid = !(model.grid.value ?: true)
                    PrefManager.setVal(PrefName.ListGrid, grid)
                    model.grid.value = grid
                    return@setOnMenuItemClickListener true
                }
                val prefName = if (anime) PrefName.AnimeListSortOrder else PrefName.MangaListSortOrder
                val currentSort: String = PrefManager.getVal(prefName)
                // Default directions: score/release/updated → desc, title → asc
                // If the same base is already selected, flip the direction
                val baseKey = when (item.itemId) {
                    R.id.score -> "score"
                    R.id.title -> "title"
                    R.id.release -> "release"
                    R.id.updated -> "updatedAt"
                    else -> null
                }
                val currentBase = currentSort.removeSuffix("_asc").removeSuffix("_desc")
                val onlyDirectionChanged = baseKey != null && currentBase == baseKey
                val sort = baseKey?.let { base ->
                    if (onlyDirectionChanged) {
                        // Toggle direction only
                        if (currentSort.endsWith("_asc")) "${base}_desc" else "${base}_asc"
                    } else {
                        // New sort: title defaults to ascending (A→Z), others to descending
                        if (base == "title") "${base}_asc" else "${base}_desc"
                    }
                }
                PrefManager.setVal(
                    if (anime) PrefName.AnimeListSortOrder else PrefName.MangaListSortOrder,
                    sort ?: ""
                )
                updateSortIcon(anime)
                if (onlyDirectionChanged) {
                    model.reverseLists()
                } else {
                    binding.listProgressBar.visibility = View.VISIBLE
                    frame.clear()
                    lastTabSignature = ""
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            if (offline) {
                                model.loadDownloadedLists(anime, applicationContext, sort)
                            } else {
                                model.loadLists(
                                    anime,
                                    intent.getIntExtra("userId", 0),
                                    sort
                                )
                            }
                        }
                    }
                }
                true
            }
            popup.inflate(R.menu.list_sort_menu)
            androidx.core.view.MenuCompat.setGroupDividerEnabled(popup.menu, true)
            // The view switch names the view it switches to.
            popup.menu.findItem(R.id.view_mode)?.let { viewItem ->
                val grid = model.grid.value ?: true
                viewItem.setTitle(if (grid) R.string.cd_list_view else R.string.cd_grid_view)
                viewItem.setIcon(if (grid) R.drawable.ic_round_view_list_24 else R.drawable.ic_round_grid_view_24)
            }
            // Force icons to show in the popup menu
            try {
                val field = popup.javaClass.getDeclaredField("mPopup")
                field.isAccessible = true
                val helper = field.get(popup)
                helper.javaClass.getMethod("setForceShowIcon", Boolean::class.java)
                    .invoke(helper, true)
            } catch (e: Exception) { Logger.log(e) }
            // Highlight the currently active sort method with colorPrimary
            val prefName2 = if (anime) PrefName.AnimeListSortOrder else PrefName.MangaListSortOrder
            val activeSort: String = PrefManager.getVal(prefName2)
            val activeBase = activeSort.removeSuffix("_asc").removeSuffix("_desc")
            val activeItemId = when (activeBase) {
                "score"     -> R.id.score
                "title"     -> R.id.title
                "release"   -> R.id.release
                "updatedAt" -> R.id.updated
                else        -> null
            }
            if (activeItemId != null) {
                val primary = getThemeColor(androidx.appcompat.R.attr.colorPrimary)
                val activeItem = popup.menu.findItem(activeItemId)
                activeItem?.let { menuItem ->
                    val span = SpannableString(menuItem.title)
                    span.setSpan(ForegroundColorSpan(primary), 0, span.length, 0)
                    menuItem.title = span
                    menuItem.icon?.let { icon ->
                        val tinted = DrawableCompat.wrap(icon.mutate())
                        DrawableCompat.setTint(tinted, primary)
                        menuItem.icon = tinted
                    }
                }
            }
            popup.show()
        }

        binding.listSort.setOnLongClickListener {
            val prefName = if (anime) PrefName.AnimeListSortOrder else PrefName.MangaListSortOrder
            val currentSort: String = PrefManager.getVal(prefName)
            if (currentSort.isBlank()) return@setOnLongClickListener true
            val sort = if (currentSort.endsWith("_asc")) {
                currentSort.removeSuffix("_asc") + "_desc"
            } else {
                currentSort.removeSuffix("_desc") + "_asc"
            }
            PrefManager.setVal(prefName, sort)
            updateSortIcon(anime)
            model.reverseLists()
            true
        }

        binding.filter.setOnClickListener {
            val currentFilters = model.currentFilters.value ?: ListFilters()

            val dialog = ListFilterBottomDialog(
                anime,
                currentFilters,
                onApply = { filters ->
                    model.applyFilters(filters)
                    updateFilterChips(filters)
                },
                onManageFilters = { openManageFilters() }
            )
            dialog.show(supportFragmentManager, "list_filter")
        }

        binding.random.setOnClickListener { frame.currentPage?.randomOptionClick() }

        binding.search.setOnClickListener {
            val wasVisible = binding.searchView.isVisible
            toggleSearchView(wasVisible)
            // When closing search view, the text.clear() in toggleSearchView
            // will trigger searchLists("") which handles filter reapplication
        }

        binding.searchViewText.stripSpansOnPaste()
        binding.searchViewText.addTextChangedListener {
            val q = binding.searchViewText.text.toString()
            if (q.isNotEmpty()) {
                // Only capture on the first character of a new search; later ones keep it, and
                // the user changing tabs meanwhile updates it (see onSettled).
                if (preservedTabKeyDuringSearch == null) {
                    preservedTabKeyDuringSearch = frame.tagAt(selectedTabIdx)
                        ?: frame.labelAt(selectedTabIdx)?.replace(Regex(" \\(.+\\)$"), "")?.let { "TEXT:$it" }
                }
            } else {
                preservedTabKeyDuringSearch = null
            }
            model.searchLists(q)
        }

        // A view's visibility isn't part of its saved state, but an EditText's text is: without
        // this, a recreated activity (rotation, theme change) came back with the search bar hidden
        // while the restored query kept filtering the list from behind it. Reopen it instead.
        if (savedInstanceState?.getBoolean(KEY_SEARCH_OPEN) == true) {
            binding.searchView.visibility = View.VISIBLE
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_SEARCH_OPEN, binding.searchView.isVisible)
    }

    private fun toggleSearchView(isVisible: Boolean) {
        if (isVisible) {
            binding.searchView.visibility = View.GONE
            binding.searchViewText.text.clear()
            binding.searchViewText.dismissKeyboard()
        } else {
            binding.searchView.visibility = View.VISIBLE
            binding.searchViewText.requestFocus()
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(binding.searchViewText, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun updateFilterChips(filters: ListFilters) {
        binding.genreChipsGroup.removeAllViews()

        if (filters.isEmpty()) {
            binding.genreChipsScrollView.visibility = View.GONE
            return
        }

        binding.genreChipsScrollView.visibility = View.VISIBLE

        // Add genre chips
        filters.genres.forEach { genre ->
            addFilterChip(genre, "Genre") { removeFilter { copy(genres = genres - genre) } }
        }

        filters.excludedGenres.forEach { genre ->
            addFilterChip(getString(R.string.filter_exclude, genre), "ExcludedGenre") {
                removeFilter { copy(excludedGenres = excludedGenres - genre) }
            }
        }

        // Add tag chips
        filters.tags.forEach { tag ->
            addFilterChip(tag, "Tag") { removeFilter { copy(tags = tags - tag) } }
        }

        filters.excludedTags.forEach { tag ->
            addFilterChip(getString(R.string.filter_exclude, tag), "ExcludedTag") {
                removeFilter { copy(excludedTags = excludedTags - tag) }
            }
        }

        // Add format chips
        filters.formats.forEach { format ->
            addFilterChip(getString(R.string.filter_format, format), "Format") {
                removeFilter { copy(formats = formats - format) }
            }
        }

        // Add status chips
        filters.statuses.forEach { status ->
            addFilterChip(getString(R.string.filter_status, status.replace("_", " ")), "Status") {
                removeFilter { copy(statuses = statuses - status) }
            }
        }

        // Add source chips
        filters.sources.forEach { source ->
            addFilterChip(getString(R.string.filter_source, source.replace("_", " ")), "Source") {
                removeFilter { copy(sources = sources - source) }
            }
        }

        // Add season chip
        filters.season?.let { season ->
            addFilterChip(season, "Season") { removeFilter { copy(season = null) } }
        }

        // Add country chip
        filters.countryOfOrigin?.let { country ->
            addFilterChip(getString(R.string.filter_country, country), "Country") {
                removeFilter { copy(countryOfOrigin = null) }
            }
        }

        // Add score range chip (if not default)
        if (filters.scoreRange != Pair(0.0f, 10.0f)) {
            val minScore = if (filters.scoreRange.first % 1 == 0f) {
                filters.scoreRange.first.toInt().toString()
            } else {
                String.format(Locale.US, "%.1f", filters.scoreRange.first)
            }
            val maxScore = if (filters.scoreRange.second % 1 == 0f) {
                filters.scoreRange.second.toInt().toString()
            } else {
                String.format(Locale.US, "%.1f", filters.scoreRange.second)
            }
            addFilterChip("Score: $minScore-$maxScore", "Score") {
                removeFilter { copy(scoreRange = Pair(0.0f, 10.0f)) }
            }
        }

        // Add year range chip (if not default)
        if (filters.yearRange != Pair(1970, 2028)) {
            addFilterChip("Years: ${filters.yearRange.first}-${filters.yearRange.second}", "YearRange") {
                removeFilter { copy(yearRange = Pair(1970, 2028)) }
            }
        }

        // Add English licenced chip
        if (filters.englishLicenced) {
            addFilterChip(getString(R.string.filter_english_licenced), "EnglishLicenced") {
                removeFilter { copy(englishLicenced = false) }
            }
        }

        filters.muFormat?.let { muFormat ->
            addFilterChip(getString(R.string.filter_format, muFormat), "MuFormat") {
                removeFilter { copy(muFormat = null) }
            }
        }

        filters.muYear?.let { muYear ->
            addFilterChip(getString(R.string.filter_year, muYear), "MuYear") {
                removeFilter { copy(muYear = null) }
            }
        }

        filters.muLicensed?.let { muLicensed ->
            val label = if (muLicensed == "yes") getString(R.string.mu_filter_licensed) else getString(R.string.not_licensed)
            addFilterChip(label, "MuLicensed") {
                removeFilter { copy(muLicensed = null) }
            }
        }

        filters.muGenres.forEach { genre ->
            addFilterChip(genre, "MuGenre") { removeFilter { copy(muGenres = muGenres - genre) } }
        }

        filters.muExcludedGenres.forEach { genre ->
            addFilterChip(getString(R.string.filter_exclude, genre), "MuExcludedGenre") {
                removeFilter { copy(muExcludedGenres = muExcludedGenres - genre) }
            }
        }

        filters.muCategories.forEach { category ->
            addFilterChip(category, "MuCategory") {
                removeFilter { copy(muCategories = muCategories - category) }
            }
        }

        filters.muExcludedCategories.forEach { category ->
            addFilterChip(getString(R.string.filter_exclude, category), "MuExcludedCategory") {
                removeFilter { copy(muExcludedCategories = muExcludedCategories - category) }
            }
        }

        filters.muStatusFilters.forEach { status ->
            val label = ani.dantotsu.connections.anilist.MUSearchResults.STATUS_FILTER_LABELS[status] ?: status
            addFilterChip(label, "MuStatus") {
                removeFilter { copy(muStatusFilters = muStatusFilters - status) }
            }
        }

    }

    /**
     * Drops one filter, worked out against the set in force *now* rather than the one its chip was
     * drawn from.
     *
     * The manage-filters popup holds every chip's remove action across the redraws that follow each
     * removal, so a second removal computed from the set the chip was built with would put back
     * whatever the first one cleared.
     */
    private fun removeFilter(without: ListFilters.() -> ListFilters) {
        val newFilters = (model.currentFilters.value ?: ListFilters()).without()
        model.applyFilters(newFilters)
        updateFilterChips(newFilters)
    }

    private fun openManageFilters() {
        val chips = (0 until binding.genreChipsGroup.childCount)
            .mapNotNull { binding.genreChipsGroup.getChildAt(it) as? com.google.android.material.chip.Chip }
            .map { chip ->
                // Reuse the AniList/MU source icon addFilterChip() already set on the
                // rendered chip, rather than re-deriving it from the filter type.
                ActiveFilterChip(chip.text.toString(), chip.chipIcon, chip.chipIconTint) {
                    chip.performClick()
                }
            }
        ManageFiltersDialog.show(this, chips) {
            model.applyFilters(ListFilters())
            updateFilterChips(ListFilters())
        }
    }

    private fun buildTabs(
        aniMap: Map<String, ArrayList<ani.dantotsu.media.Media>>,
        muMap: Map<String, List<ani.dantotsu.connections.mangaupdates.MUMedia>>?
    ) {
        val defaultKeys = listOf(
            "Reading", "Watching", "Completed", "Paused", "Dropped",
            "Planning", "Favourites", "Rewatching", "Rereading", "All"
        )
        val userKeys: Array<String> = resources.getStringArray(R.array.keys)
        val aniKeysList = aniMap.keys.toList()
        val aniValuesList = aniMap.values.toList()

        val showMuTab = !anime && MangaUpdates.token != null
        val allAniIdx = aniKeysList.indexOf("All")
        val insertAt = if (allAniIdx >= 0) allAniIdx else aniKeysList.size

        // Only include non-empty MU separate tabs
        muSeparateTabs = if (showMuTab && muMap != null) {
            muMap.keys.filter { k -> k !in muStandardKeys && (muMap[k]?.isNotEmpty() == true) }
        } else emptyList()

        // Include only anilist entries that have at least one item (anilist + matching MU)
        val aniBeforeIndices = mutableListOf<Int>()
        val aniAfterIndices = mutableListOf<Int>()
        for (i in aniKeysList.indices) {
            val aniKey = aniKeysList[i]
            val aniCount = aniValuesList[i].size
            val muCount = when {
                !showMuTab || muMap == null -> 0
                aniKey == "All" -> muMap.values.sumOf { it.size }
                else -> muMap[aniKey]?.size ?: 0
            }
            if (aniCount + muCount > 0) {
                if (i < insertAt) aniBeforeIndices.add(i) else aniAfterIndices.add(i)
            }
        }
        val aniIndices = aniBeforeIndices + aniAfterIndices

        // Show MU aggregate tab only when there are any MU items
        val totalMu = if (showMuTab && muMap != null) muMap.values.sumOf { it.size } else 0
        muSeparateTabsStart = if (showMuTab) aniBeforeIndices.size else -1
        muTabPosition = if (showMuTab && (totalMu > 0 || muSeparateTabs.isNotEmpty()))
            aniBeforeIndices.size + muSeparateTabs.size else -1

        val totalSize = aniIndices.size + muSeparateTabs.size + (if (muTabPosition >= 0) 1 else 0)
        val savedTab = selectedTabIdx.coerceIn(0, (totalSize - 1).coerceAtLeast(0))

        // Nothing matched the search or filters: every tab is gone, so say so in their place.
        val narrowed = binding.searchViewText.text.isNotBlank() || binding.genreChipsGroup.childCount > 0
        if (totalSize == 0 && narrowed) binding.listEmptyState.showNoResults()
        else binding.listEmptyState.hideEmptyState()
        // Each tab's tag, label and page, in order.
        fun countOf(aniKey: String, origIdx: Int): Int {
            val muCount = when {
                !showMuTab || muMap == null -> 0
                aniKey == "All" -> muMap.values.sumOf { it.size }
                else -> muMap[aniKey]?.size ?: 0
            }
            return aniValuesList[origIdx].size + muCount
        }
        fun aniTab(aniIdxInList: Int): UserListTab {
            val origIdx = aniIndices[aniIdxInList]
            val aniKey = aniKeysList[origIdx]
            val displayKey = userKeys.getOrNull(defaultKeys.indexOf(aniKey)) ?: aniKey
            return UserListTab("ANI:$aniKey", "$displayKey (${countOf(aniKey, origIdx)})") {
                ListPage(this, origIdx, false, aniKey)
            }
        }
        val tabs = (0 until totalSize).map { position ->
            when {
                muTabPosition >= 0 && position == muTabPosition ->
                    UserListTab("MU:AGGREGATE", "MangaUpdates ($totalMu)") { MUOnlyListPage(this, null) }
                muTabPosition >= 0 && muSeparateTabsStart >= 0 &&
                        position in muSeparateTabsStart until muTabPosition -> {
                    val key = muSeparateTabs[position - muSeparateTabsStart]
                    UserListTab("MU:SEPARATE:$key", "$key (${muMap?.get(key)?.size ?: 0})") {
                        MUOnlyListPage(this, key)
                    }
                }
                muTabPosition >= 0 && position > muTabPosition -> aniTab(position - muSeparateTabs.size - 1)
                else -> aniTab(position)
            }
        }

        // When only tab counts change (not the tab structure itself), update the labels alone:
        // the pages, and where each is scrolled to, stay as they are.
        val tabSignature = "$totalSize:$muTabPosition:$muSeparateTabs:$aniIndices"
        if (tabSignature == lastTabSignature && frame.tabCount > 0) {
            frame.relabel(tabs.map { it.label })
            return
        }
        lastTabSignature = tabSignature

        // Stay on the tab showing (or the one a tap is switching to), found by its tag in the new
        // set; while searching, on the tab the search started from.
        var finalTab = savedTab
        var matchFound = false
        val matchKey = preservedTabKeyDuringSearch ?: frame.tagAt(frame.currentIndex)
        if (matchKey != null) {
            val index = if (matchKey.startsWith("TEXT:")) {
                val targetBase = matchKey.removePrefix("TEXT:")
                tabs.indexOfFirst { it.label.replace(Regex(" \\(.+\\)$"), "").equals(targetBase, ignoreCase = true) }
            } else {
                tabs.indexOfFirst { it.tag.equals(matchKey, ignoreCase = true) }
            }
            if (index >= 0) {
                finalTab = index
                matchFound = true
            }
        }
        // If a search is active but the preserved tab has no results (not in the new tab list),
        // go to the first tab rather than savedTab which clips selectedTabIdx to the last
        // available position (e.g. Dropped instead of Reading).
        if (!matchFound && preservedTabKeyDuringSearch != null) {
            finalTab = 0
        }
        // A data update isn't the user changing tabs: the new set opens on finalTab with no motion.
        frame.setTabs(tabs, finalTab)
        selectedTabIdx = finalTab
        selectedTabBase = tabs.getOrNull(finalTab)?.label?.replace(Regex(" \\(.+\\)$"), "")
    }

    private fun updateSortIcon(anime: Boolean) {
        val prefName = if (anime) PrefName.AnimeListSortOrder else PrefName.MangaListSortOrder
        val currentSort: String = PrefManager.getVal(prefName)
        val iconRes = if (currentSort.endsWith("_asc")) {
            R.drawable.ic_sort_up
        } else {
            R.drawable.ic_sort
        }
        binding.listSort.setImageResource(iconRes)
    }


    private fun addFilterChip(text: String, type: String, onRemove: () -> Unit) {
        val chip = com.google.android.material.chip.Chip(this)
        chip.text = text
        chip.isCloseIconVisible = true

        // Add provider icon based on filter type
        val isMuFilter = type.startsWith("Mu")
        
        // Check if MU tab is visible
        val showMuTab = !anime &&
            MangaUpdates.token != null &&
            PrefManager.getVal<Boolean>(PrefName.MangaUpdatesListEnabled)
        
        if (isMuFilter) {
            chip.chipIcon = ContextCompat.getDrawable(this, R.drawable.ic_mangaupdates)
            chip.chipIconTint = android.content.res.ColorStateList.valueOf(
                getThemeColor(com.google.android.material.R.attr.colorOnSurface)
            )
        } else if (showMuTab && type in listOf("Genre", "Tag", "Format", "Status", "Source", "Season", "Country", "Score", "YearRange", "EnglishLicenced")) {
            // Only show AniList icon if MU tab is visible (to differentiate sources)
            chip.chipIcon = ContextCompat.getDrawable(this, R.drawable.ic_anilist)
            chip.chipIconTint = null
        }

        // Make entire chip clickable, not just the X icon
        chip.setOnClickListener {
            onRemove()
        }
        chip.setOnCloseIconClickListener {
            onRemove()
        }

        // Apply theme colors to match the app style
        chip.chipBackgroundColor = ContextCompat.getColorStateList(this, R.color.chip_background_color)
        chip.chipStrokeColor = android.content.res.ColorStateList.valueOf(
            getThemeColor(com.google.android.material.R.attr.colorPrimaryContainer)
        )
        chip.setTextAppearance(R.style.Suffix)
        chip.textSize = 14f

        binding.genreChipsGroup.addView(chip)
    }
}
