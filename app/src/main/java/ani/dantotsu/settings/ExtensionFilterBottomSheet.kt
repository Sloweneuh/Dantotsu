package ani.dantotsu.settings

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.core.content.res.ResourcesCompat
import androidx.core.widget.TextViewCompat
import android.widget.ArrayAdapter
import android.widget.FrameLayout
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.widget.doAfterTextChanged
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.ViewTheme
import ani.dantotsu.ui.compose.themeColor
import ani.dantotsu.ui.compose.viewText
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.databinding.BottomSheetExtensionFilterBinding
import com.google.android.material.bottomsheet.BottomSheetBehavior
import ani.dantotsu.databinding.ItemExtensionFilterCheckboxBinding
import ani.dantotsu.databinding.ItemExtensionFilterSelectBinding
import ani.dantotsu.databinding.ItemExtensionFilterSeparatorBinding
import ani.dantotsu.databinding.ItemExtensionFilterSortBinding
import ani.dantotsu.databinding.ItemExtensionFilterTextBinding
import ani.dantotsu.databinding.ItemExtensionFilterTristateBinding
import ani.dantotsu.media.FilterSummary
import ani.dantotsu.media.savedfilters.SavedExtensionFilter
import ani.dantotsu.media.savedfilters.SavedFilterEntry
import ani.dantotsu.media.savedfilters.SavedFiltersDialog
import ani.dantotsu.media.savedfilters.SavedFiltersStore
import ani.dantotsu.px
import ani.dantotsu.snackString
import com.google.android.material.color.MaterialColors
import eu.kanade.tachiyomi.animesource.model.AnimeFilter
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList

class ExtensionFilterBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetExtensionFilterBinding? = null
    private val binding get() = _binding!!

    companion object {
        private const val SEARCH_THRESHOLD = 8
        private var pendingFilters: Any? = null
        private var pendingCallback: ((Any) -> Unit)? = null
        private var pendingSourceId: Long = 0L

        fun newInstance(
            filters: Any,
            sourceId: Long,
            onApply: (Any) -> Unit,
        ): ExtensionFilterBottomSheet {
            pendingFilters = filters
            pendingCallback = onApply
            pendingSourceId = sourceId
            return ExtensionFilterBottomSheet()
        }
    }

    private var filters: Any? = null
    private var onApply: ((Any) -> Unit)? = null
    private var sourceId: Long = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        filters = pendingFilters
        onApply = pendingCallback
        sourceId = pendingSourceId
        pendingFilters = null
        pendingCallback = null
        pendingSourceId = 0L
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetExtensionFilterBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onStart() {
        super.onStart()
        // Force the sheet open so the sticky Apply footer is always reachable.
        (view?.parent as? View)?.let {
            BottomSheetBehavior.from(it).apply {
                state = BottomSheetBehavior.STATE_EXPANDED
                skipCollapsed = true
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val fl = filters
        if (fl == null) {
            dismiss()
            return
        }
        render(fl)
        activeCount = (requireActivity() as ExtensionBrowseActivity).activeFilterCount()
        binding.extensionFilterContent.setContent { ViewTheme { Sheet() } }

        binding.extensionFilterApply.setOnClickListener {
            val applied = filters
            if (applied != null) onApply?.invoke(applied)
            dismiss()
        }
    }

    private fun reset() {
        // Built anew from the source, as Mihon resets: some only load their lists then.
        val fresh = (activity as? ExtensionBrowseActivity)?.freshFilters()
        if (fresh != null) {
            filters = fresh
            render(fresh)
        } else filters?.let { resetAndRender(it) }
    }

    private fun manageFilters() {
        // The popup outlives this sheet, whose controls still show the values it was rendered
        // with — anything cleared in the popup would read as still set here, and go back the
        // moment the sheet was applied. So the sheet goes first.
        val browseActivity = requireActivity() as ExtensionBrowseActivity
        dismiss()
        browseActivity.openManageFilters()
    }

    private fun showSavedFiltersDialog(fl: Any) {
        SavedFiltersDialog.show(
            context = requireContext(),
            loadPresets = {
                val defaults = (activity as? ExtensionBrowseActivity)?.defaultFilterStates()
                SavedFiltersStore.loadExtension(sourceId).map {
                    SavedFilterEntry(it.name, SavedFiltersStore.chipsForExtension(it.states, fl, defaults))
                }
            },
            onSaveCurrent = { name ->
                val states = when (fl) {
                    is FilterList -> SavedFiltersStore.snapshotMangaFilters(fl)
                    is AnimeFilterList -> SavedFiltersStore.snapshotAnimeFilters(fl)
                    else -> emptyList()
                }
                SavedFiltersStore.saveExtension(sourceId, SavedExtensionFilter(name, states))
            },
            onApply = { name ->
                val preset = SavedFiltersStore.loadExtension(sourceId)
                    .firstOrNull { it.name == name } ?: return@show
                val ok = when (fl) {
                    is FilterList -> SavedFiltersStore.applyMangaFilters(fl, preset.states)
                    is AnimeFilterList -> SavedFiltersStore.applyAnimeFilters(fl, preset.states)
                    else -> false
                }
                if (!ok) {
                    snackString(getString(ani.dantotsu.R.string.saved_filters_apply_failed))
                    return@show
                }
                render(fl)
                onApply?.invoke(fl)
                dismiss()
            },
            onDelete = { name -> SavedFiltersStore.deleteExtension(sourceId, name) },
            onRename = { oldName, newName ->
                SavedFiltersStore.renameExtension(sourceId, oldName, newName)
            },
        )
    }

    private fun resetAndRender(fl: Any) {
        when (fl) {
            is FilterList -> fl.forEach { resetFilter(it) }
            is AnimeFilterList -> fl.forEach { resetAnimeFilter(it) }
        }
        render(fl)
    }

    @Suppress("UNCHECKED_CAST")
    private fun resetFilter(f: Filter<*>) {
        when (f) {
            is Filter.Select<*> -> (f as Filter<Int>).state = 0
            is Filter.Text -> (f as Filter<String>).state = ""
            is Filter.CheckBox -> (f as Filter<Boolean>).state = false
            is Filter.TriState -> (f as Filter<Int>).state = Filter.TriState.STATE_IGNORE
            is Filter.Sort -> (f as Filter<Filter.Sort.Selection?>).state = null
            is Filter.Group<*> -> (f.state as? List<Filter<*>>)?.forEach { resetFilter(it) }
            else -> Unit
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun resetAnimeFilter(f: AnimeFilter<*>) {
        when (f) {
            is AnimeFilter.Select<*> -> (f as AnimeFilter<Int>).state = 0
            is AnimeFilter.Text -> (f as AnimeFilter<String>).state = ""
            is AnimeFilter.CheckBox -> (f as AnimeFilter<Boolean>).state = false
            is AnimeFilter.TriState -> (f as AnimeFilter<Int>).state = AnimeFilter.TriState.STATE_IGNORE
            is AnimeFilter.Sort -> (f as AnimeFilter<AnimeFilter.Sort.Selection?>).state = null
            is AnimeFilter.Group<*> -> (f.state as? List<AnimeFilter<*>>)?.forEach { resetAnimeFilter(it) }
            else -> Unit
        }
    }

    /**
     * Each filter's counterpart in the source's own defaults. A source can start some away from
     * "any" (MangaDot excludes content ratings its settings hide): those aren't a choice made here,
     * and the active chips don't count them either.
     */
    private val defaultsOf = java.util.IdentityHashMap<Any, Any>()

    private fun pairDefaults(fl: Any) {
        defaultsOf.clear()
        val defaults = (activity as? ExtensionBrowseActivity)?.defaultFilterList()
        fun pair(current: List<*>, default: List<*>?) {
            current.forEachIndexed { i, f ->
                val d = default?.getOrNull(i)
                // Matched by position, kept only where it's plainly the same filter.
                if (f == null || d == null || f.javaClass != d.javaClass) return@forEachIndexed
                if ((f as? Filter<*>)?.name != (d as? Filter<*>)?.name ||
                    (f as? AnimeFilter<*>)?.name != (d as? AnimeFilter<*>)?.name
                ) return@forEachIndexed
                defaultsOf[f] = d
                when (f) {
                    is Filter.Group<*> -> pair(f.state as? List<*> ?: emptyList<Any>(), (d as Filter.Group<*>).state as? List<*>)
                    is AnimeFilter.Group<*> -> pair(f.state as? List<*> ?: emptyList<Any>(), (d as AnimeFilter.Group<*>).state as? List<*>)
                }
            }
        }
        when {
            fl is FilterList && defaults is FilterList -> pair(fl.list, defaults.list)
            fl is AnimeFilterList && defaults is AnimeFilterList -> pair(fl.list, defaults.list)
        }
    }

    /**
     * Whether a filter is away from its default — the source's own where known ([defaultsOf]);
     * sorting is not counted, being an order not a filter.
     */
    private fun isSet(f: Any?): Boolean {
        val d = f?.let { defaultsOf[it] }
        return when {
            f is Filter.Group<*> -> (f.state as? List<*>)?.any { isSet(it) } == true
            f is AnimeFilter.Group<*> -> (f.state as? List<*>)?.any { isSet(it) } == true
            f is Filter.Sort || f is AnimeFilter.Sort -> false
            f is Filter<*> && d is Filter<*> -> f.state != d.state
            f is AnimeFilter<*> && d is AnimeFilter<*> -> f.state != d.state
            else -> isSetFromEmpty(f)
        }
    }

    /** [isSet] for a filter with no known default: away from "any". */
    private fun isSetFromEmpty(f: Any?): Boolean = when (f) {
        is Filter.Select<*> -> f.state != 0
        is Filter.Text -> f.state.isNotBlank()
        is Filter.CheckBox -> f.state
        is Filter.TriState -> f.state != Filter.TriState.STATE_IGNORE
        is Filter.Group<*> -> (f.state as? List<*>)?.any { isSet(it) } == true
        is AnimeFilter.Select<*> -> f.state != 0
        is AnimeFilter.Text -> f.state.isNotBlank()
        is AnimeFilter.CheckBox -> f.state
        is AnimeFilter.TriState -> f.state != AnimeFilter.TriState.STATE_IGNORE
        is AnimeFilter.Group<*> -> (f.state as? List<*>)?.any { isSet(it) } == true
        else -> false
    }

    /**
     * A card of filters: a Header's, a Group's, or the untitled one for those before any Header.
     * [nodes] are its rows in order, a filter each, or a [FilterSection] for a Group or Header
     * inside it (a card of its own in its body).
     */
    private class FilterSection(val title: String, val gap: Dp, val searchable: Boolean = false) {
        val nodes = mutableListOf<Any>()

        /** Every filter in it, for the line its card shows while closed. */
        val tracked = mutableListOf<Any>()
        var open by mutableStateOf(false)
        var query by mutableStateOf("")
    }

    private var sections by mutableStateOf(emptyList<FilterSection>())
    private var activeCount by mutableIntStateOf(0)

    private fun render(fl: Any) {
        pairDefaults(fl)
        sections = buildSections(
            when (fl) {
                is FilterList -> fl.list
                is AnimeFilterList -> fl.list
                else -> emptyList()
            }
        )
    }

    /**
     * Every filter that isn't a Header or Group goes in a card: a Header starts a new one, a Group
     * is one; those before the first Header go in an untitled one, dropped if nothing lands in it.
     */
    private fun buildSections(filters: List<Any>): List<FilterSection> {
        val top = mutableListOf<FilterSection>()
        fun gap() = if (top.isEmpty()) 8.dp else 12.dp
        var current = FilterSection(getString(ani.dantotsu.R.string.filter), gap()).also { top += it }
        fun dropIfEmpty() {
            if (current.tracked.isEmpty()) top -= current
        }
        filters.forEach { f ->
            when {
                isHeader(f) -> {
                    dropIfEmpty()
                    current = FilterSection(nameOf(f), gap()).also { top += it }
                }
                isGroup(f) -> top += groupSection(f, gap())
                else -> current.add(f)
            }
        }
        dropIfEmpty()
        return top
    }

    /** A Group's card; a long one gets a search box at the top of its body, matching by name. */
    private fun groupSection(f: Any, gap: Dp): FilterSection {
        val children = childrenOf(f)
        return FilterSection(nameOf(f), gap, searchable = children.size > SEARCH_THRESHOLD)
            .also { section -> children.forEach { section.add(it) } }
    }

    private fun FilterSection.add(f: Any) {
        val gap = if (nodes.isEmpty()) 8.dp else 12.dp
        tracked += f
        nodes += when {
            // A Header inside a Group is a sub-card of its own, as it always was: an empty one.
            isHeader(f) -> FilterSection(nameOf(f), gap)
            isGroup(f) -> groupSection(f, gap)
            else -> f
        }
    }

    private fun isHeader(f: Any) = f is Filter.Header || f is AnimeFilter.Header
    private fun isGroup(f: Any) = f is Filter.Group<*> || f is AnimeFilter.Group<*>
    private fun nameOf(f: Any) = (f as? Filter<*>)?.name ?: (f as? AnimeFilter<*>)?.name ?: ""
    private fun childrenOf(f: Any): List<Any> = when (f) {
        is Filter.Group<*> -> (f.state as? List<*>).orEmpty().filterIsInstance<Filter<*>>()
        is AnimeFilter.Group<*> -> (f.state as? List<*>).orEmpty().filterIsInstance<AnimeFilter<*>>()
        else -> emptyList()
    }

    /** Opening a card closes the others at its level, the sheet's or its parent card's. */
    private fun toggle(section: FilterSection, siblings: List<FilterSection>) {
        section.open = !section.open
        if (section.open) siblings.forEach { if (it !== section) it.open = false }
    }

    @Composable
    private fun Sheet() {
        val colors = LocalViewColors.current
        Column(
            Modifier
                .nestedScroll(rememberNestedScrollInteropConnection())
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        ) {
            Box(
                Modifier
                    .align(ViewCenterHorizontally)
                    .padding(top = 14.dp)
                    .size(32.dp, 4.dp)
                    .alpha(0.4f)
                    .background(colors.onSurfaceVariant, RoundedCornerShape(2.dp)),
            )
            Header()
            val top = sections
            top.forEach { section ->
                key(section) { SectionCard(section, top, nested = false) }
            }
        }
    }

    /** Reset, the active filters (with their count) and saved filters, around the title. */
    @Composable
    private fun Header() {
        val colors = LocalViewColors.current
        Box(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = ViewCenter) {
                SheetButton(ani.dantotsu.R.drawable.ic_reset_star, stringResource(ani.dantotsu.R.string.reset), turned = true) { reset() }
                Spacer(Modifier.weight(1f))
                Box(Modifier.padding(end = 8.dp).size(40.dp)) {
                    if (activeCount > 0) {
                        SheetButton(
                            ani.dantotsu.R.drawable.ic_round_format_list_bulleted_24,
                            stringResource(ani.dantotsu.R.string.manage_filters),
                        ) { manageFilters() }
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .size(14.dp)
                                .background(themeColor(androidx.appcompat.R.attr.colorError), CircleShape),
                            contentAlignment = ViewCentered,
                        ) {
                            Text(
                                activeCount.toString(),
                                style = viewText(Fonts.poppinsSemiBold, 8.sp, themeColor(com.google.android.material.R.attr.colorOnError)),
                            )
                        }
                    }
                }
                SheetButton(ani.dantotsu.R.drawable.ic_round_bookmarks_outline_24, stringResource(ani.dantotsu.R.string.saved_filters)) {
                    filters?.let { showSavedFiltersDialog(it) }
                }
            }
            Text(
                stringResource(ani.dantotsu.R.string.filter),
                style = viewText(Fonts.poppinsBold, 20.sp, colors.onSurface)
                    .copy(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                modifier = Modifier.align(ViewCentered),
            )
        }
    }

    /** A 40dp ImageButton, ?selectableItemBackgroundBorderless, its 24dp icon in ?colorPrimary. */
    @Composable
    private fun SheetButton(icon: Int, description: String, turned: Boolean = false, onClick: () -> Unit) {
        val colors = LocalViewColors.current
        Box(
            Modifier
                .size(40.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(bounded = false, color = colors.controlHighlight),
                    onClick = onClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painterResource(icon),
                contentDescription = description,
                colorFilter = ColorFilter.tint(colors.primary),
                modifier = Modifier.rotate(if (turned) 180f else 0f),
            )
        }
    }

    /** A card of filters, as [SheetSection] drew them; a sub-card sits flush, without fill. */
    @Composable
    private fun SectionCard(section: FilterSection, siblings: List<FilterSection>, nested: Boolean) {
        val context = LocalContext.current
        // Open, the controls say it themselves; closed, the card sums them up.
        val summary = if (section.open) null else FilterSummary.choices(context, section.tracked.count { isSet(it) })
        Box(Modifier.padding(top = section.gap)) {
            CollapsibleCard(
                open = section.open,
                onToggle = { toggle(section, siblings) },
                anchors = null,
                anchorKey = "",
                headerModifier = SectionHeaderPadding,
                chevronGap = 8.dp,
                nested = nested,
                header = { tint -> SectionHeader(ani.dantotsu.R.drawable.ic_round_filter_alt_24, section.title, summary, tint) },
            ) {
                // Built while open only: a source with hundreds of genres and tags (MangaDot) held
                // the sheet back for over a second when every card's controls came up front.
                Column(Modifier.fillMaxWidth().padding(bottom = if (nested) 0.dp else 10.dp)) {
                    if (section.searchable) SearchBox(section)
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        val query = section.query.trim().lowercase()
                        val subs = section.nodes.filterIsInstance<FilterSection>()
                        section.nodes.forEach { node ->
                            val label = if (node is FilterSection) node.title else nameOf(node)
                            if (query.isEmpty() || label.lowercase().contains(query)) key(node) {
                                if (node is FilterSection) SectionCard(node, subs, nested = true)
                                else AndroidView(
                                    factory = { FrameLayout(it).also { frame -> renderControl(node, frame) } },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    /** A long card's search box, matching its entries by name. */
    @Composable
    private fun SearchBox(section: FilterSection) {
        AndroidView(
            factory = { ctx ->
                EditText(ctx).apply {
                    setBackgroundResource(ani.dantotsu.R.drawable.bg_filter_number_field)
                    setPadding(12f.px, 0, 12f.px, 0)
                    setCompoundDrawablesRelativeWithIntrinsicBounds(ani.dantotsu.R.drawable.ic_round_search_24, 0, 0, 0)
                    compoundDrawablePadding = 8f.px
                    TextViewCompat.setCompoundDrawableTintList(
                        this,
                        ColorStateList.valueOf(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant))
                    )
                    hint = getString(ani.dantotsu.R.string.search)
                    typeface = ResourcesCompat.getFont(ctx, ani.dantotsu.R.font.poppins_bold)
                    textSize = 14f
                    isSingleLine = true
                    imeOptions = EditorInfo.IME_ACTION_DONE
                    importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
                    setText(section.query)
                    doAfterTextChanged { section.query = it?.toString().orEmpty() }
                }
            },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).height(40.dp),
        )
    }

    /** One filter's controls, as Views, into [frame]. */
    private fun renderControl(f: Any, frame: FrameLayout) {
        when (f) {
            is Filter<*> -> renderFilter(f, frame)
            is AnimeFilter<*> -> renderAnimeFilter(f, frame)
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun renderFilter(f: Filter<*>, parent: ViewGroup) {
        when (f) {
            is Filter.Separator -> addSeparator(parent)
            is Filter.Select<*> -> addSelect(
                parent, f.name,
                values = f.values.map { it?.toString() ?: "" },
                current = (f as Filter<Int>).state,
                onChange = { (f as Filter<Int>).state = it }
            )
            is Filter.Text -> addText(
                parent, f.name,
                current = (f as Filter<String>).state,
                onChange = { (f as Filter<String>).state = it }
            )
            is Filter.CheckBox -> addCheckbox(
                parent, f.name,
                current = (f as Filter<Boolean>).state,
                onChange = { (f as Filter<Boolean>).state = it }
            )
            is Filter.TriState -> addTriState(
                parent, f.name,
                get = { (f as Filter<Int>).state },
                set = { (f as Filter<Int>).state = it }
            )
            is Filter.Sort -> {
                val state = (f as Filter<Filter.Sort.Selection?>).state
                addSort(
                    parent, f.name,
                    values = f.values.toList(),
                    currentIndex = state?.index ?: 0,
                    currentAscending = state?.ascending ?: false,
                    onChange = { idx, asc ->
                        (f as Filter<Filter.Sort.Selection?>).state = Filter.Sort.Selection(idx, asc)
                    }
                )
            }
            else -> Unit
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun renderAnimeFilter(f: AnimeFilter<*>, parent: ViewGroup) {
        when (f) {
            is AnimeFilter.Separator -> addSeparator(parent)
            is AnimeFilter.Select<*> -> addSelect(
                parent, f.name,
                values = f.values.map { it?.toString() ?: "" },
                current = (f as AnimeFilter<Int>).state,
                onChange = { (f as AnimeFilter<Int>).state = it }
            )
            is AnimeFilter.Text -> addText(
                parent, f.name,
                current = (f as AnimeFilter<String>).state,
                onChange = { (f as AnimeFilter<String>).state = it }
            )
            is AnimeFilter.CheckBox -> addCheckbox(
                parent, f.name,
                current = (f as AnimeFilter<Boolean>).state,
                onChange = { (f as AnimeFilter<Boolean>).state = it }
            )
            is AnimeFilter.TriState -> addTriState(
                parent, f.name,
                get = { (f as AnimeFilter<Int>).state },
                set = { (f as AnimeFilter<Int>).state = it }
            )
            is AnimeFilter.Sort -> {
                val state = (f as AnimeFilter<AnimeFilter.Sort.Selection?>).state
                addSort(
                    parent, f.name,
                    values = f.values.toList(),
                    currentIndex = state?.index ?: 0,
                    currentAscending = state?.ascending ?: false,
                    onChange = { idx, asc ->
                        (f as AnimeFilter<AnimeFilter.Sort.Selection?>).state =
                            AnimeFilter.Sort.Selection(idx, asc)
                    }
                )
            }
            else -> Unit
        }
    }

    private fun addSeparator(parent: ViewGroup) {
        val b = ItemExtensionFilterSeparatorBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        parent.addView(b.root)
    }

    private fun addSelect(
        parent: ViewGroup,
        name: String,
        values: List<String>,
        current: Int,
        onChange: (Int) -> Unit
    ) {
        val b = ItemExtensionFilterSelectBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        b.filterSelectLayout.hint = name
        val adapter = ArrayAdapter(parent.context, android.R.layout.simple_list_item_1, values)
        b.filterSelectDropdown.setAdapter(adapter)
        if (values.isNotEmpty()) {
            val safe = current.coerceIn(0, values.size - 1)
            b.filterSelectDropdown.setText(values[safe], false)
        }
        b.filterSelectDropdown.setOnItemClickListener { _, _, pos, _ -> onChange(pos) }
        parent.addView(b.root)
    }

    private fun addText(
        parent: ViewGroup,
        name: String,
        current: String,
        onChange: (String) -> Unit
    ) {
        val b = ItemExtensionFilterTextBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        b.filterTextLayout.hint = name
        b.filterTextEdit.setText(current)
        b.filterTextEdit.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) { onChange(s?.toString() ?: "") }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })
        parent.addView(b.root)
    }

    private fun addCheckbox(
        parent: ViewGroup,
        name: String,
        current: Boolean,
        onChange: (Boolean) -> Unit
    ) {
        val b = ItemExtensionFilterCheckboxBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        b.filterCheckbox.text = name
        b.filterCheckbox.isChecked = current
        b.filterCheckbox.setOnCheckedChangeListener { _, v -> onChange(v) }
        parent.addView(b.root)
    }

    private fun addTriState(
        parent: ViewGroup,
        name: String,
        get: () -> Int,
        set: (Int) -> Unit
    ) {
        val b = ItemExtensionFilterTristateBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        b.filterTriStateLabel.text = name

        fun refresh() {
            when (get()) {
                Filter.TriState.STATE_INCLUDE -> {
                    b.filterTriStateBox.setImageResource(
                        ani.dantotsu.R.drawable.ic_round_check_box_24
                    )
                    b.filterTriStateBox.imageTintList =
                        android.content.res.ColorStateList.valueOf(
                            com.google.android.material.color.MaterialColors.getColor(
                                b.filterTriStateBox,
                                androidx.appcompat.R.attr.colorPrimary
                            )
                        )
                }
                Filter.TriState.STATE_EXCLUDE -> {
                    b.filterTriStateBox.setImageResource(
                        ani.dantotsu.R.drawable.ic_round_disabled_by_default_24
                    )
                    b.filterTriStateBox.imageTintList =
                        android.content.res.ColorStateList.valueOf(
                            com.google.android.material.color.MaterialColors.getColor(
                                b.filterTriStateBox,
                                androidx.appcompat.R.attr.colorError
                            )
                        )
                }
                else -> {
                    b.filterTriStateBox.setImageResource(
                        ani.dantotsu.R.drawable.ic_round_check_box_outline_blank_24
                    )
                    b.filterTriStateBox.imageTintList =
                        android.content.res.ColorStateList.valueOf(
                            com.google.android.material.color.MaterialColors.getColor(
                                b.filterTriStateBox,
                                com.google.android.material.R.attr.colorOnSurfaceVariant
                            )
                        )
                }
            }
        }
        refresh()
        b.root.setOnClickListener {
            val next = when (get()) {
                Filter.TriState.STATE_IGNORE -> Filter.TriState.STATE_INCLUDE
                Filter.TriState.STATE_INCLUDE -> Filter.TriState.STATE_EXCLUDE
                else -> Filter.TriState.STATE_IGNORE
            }
            set(next)
            refresh()
        }
        parent.addView(b.root)
    }

    private fun addSort(
        parent: ViewGroup,
        name: String,
        values: List<String>,
        currentIndex: Int,
        currentAscending: Boolean,
        onChange: (index: Int, ascending: Boolean) -> Unit
    ) {
        if (values.isEmpty()) return
        val b = ItemExtensionFilterSortBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        b.filterSortLayout.hint = name
        var index = currentIndex.coerceIn(0, values.size - 1)
        var ascending = currentAscending

        fun entryLabel(i: Int): String {
            val base = values[i]
            return if (i == index) "$base  ${if (ascending) "↑" else "↓"}" else base
        }

        // A non-filtering ArrayAdapter so that repeatedly showing the dropdown keeps
        // the full option list visible regardless of the editor's current text.
        val adapter = object : ArrayAdapter<String>(
            parent.context,
            android.R.layout.simple_list_item_1,
            MutableList(values.size) { entryLabel(it) }
        ) {
            private val noFilter = object : android.widget.Filter() {
                override fun performFiltering(constraint: CharSequence?): FilterResults {
                    val items = MutableList(values.size) { entryLabel(it) }
                    val r = FilterResults()
                    r.values = items
                    r.count = items.size
                    return r
                }

                @Suppress("UNCHECKED_CAST")
                override fun publishResults(constraint: CharSequence?, results: FilterResults?) {
                    clear()
                    addAll((results?.values as? List<String>) ?: emptyList())
                    notifyDataSetChanged()
                }
            }

            override fun getFilter(): android.widget.Filter = noFilter
        }
        b.filterSortDropdown.setAdapter(adapter)

        fun refresh() {
            b.filterSortDropdown.setText(entryLabel(index), false)
            adapter.clear()
            adapter.addAll(MutableList(values.size) { entryLabel(it) })
            adapter.notifyDataSetChanged()
        }
        refresh()

        b.filterSortDropdown.setOnItemClickListener { _, _, pos, _ ->
            if (pos == index) {
                ascending = !ascending
            } else {
                index = pos
            }
            refresh()
            onChange(index, ascending)
            // Keep the dropdown open so the user can toggle direction with another tap.
            b.filterSortDropdown.post {
                if (isAdded) b.filterSortDropdown.showDropDown()
            }
        }
        parent.addView(b.root)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

/** Centred as a FrameLayout centres: the odd pixel left over goes after, not rounded either way. */
private val ViewCentered = Alignment { size, space, _ ->
    IntOffset((space.width - size.width) / 2, (space.height - size.height) / 2)
}
