package ani.dantotsu.settings

import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import ani.dantotsu.R
import ani.dantotsu.settings.saving.PrefManager

/**
 * A list of settings rows that is rebuilt whole when a row changes what its neighbours show (a
 * choice that rewrites its own description, a switch that greys out the row under it): [build] is
 * handed [refresh] for that.
 */
class SettingsRowsState(private val build: (refresh: () -> Unit) -> List<Settings>) {
    var rows by mutableStateOf<List<Settings>>(emptyList())
        private set

    fun refresh() {
        rows = build(::refresh)
    }

    init {
        refresh()
    }

    companion object {
        /** Rows that never change shape. */
        fun of(rows: List<Settings>) = SettingsRowsState { rows }
    }
}

/** Part of what a [SettingsGroup] holds. */
sealed interface GroupPart

/**
 * Settings rows.
 *
 * @param inset the rows' inset from the card's sides.
 * @param bottom space under the rows.
 */
class RowsPart(
    val rows: SettingsRowsState,
    val tiled: Boolean = false,
    val inset: Dp = 16.dp,
    val bottom: Dp = 0.dp,
) : GroupPart

/** Plain Views: the controls that never became rows, already bound. */
class ViewPart(val view: View) : GroupPart

/**
 * One collapsible group on the Player, Reader and AniList screens: a card of its own at the top
 * level, a sub-section without chrome inside another group. It holds its [parts] in order, then
 * its [subGroups].
 *
 * @param key stable id; for a [persist]ed group also the "settings_expanded_<key>" preference.
 */
class SettingsGroup(
    val key: String,
    val title: String,
    val icon: Int,
    val summary: String? = null,
    val parts: List<GroupPart> = emptyList(),
    val subGroups: List<SettingsGroup> = emptyList(),
    val persist: Boolean = true,
    val accordion: Boolean = true,
) {
    internal val rowLists get() = parts.filterIsInstance<RowsPart>()
}

/**
 * Which of a screen's [groups] are open.
 *
 * Kept as the View groups (Xpandable) kept it: a persisted group remembers whether it is open under
 * "settings_expanded_<key>", but that is only read back when this launch should restore it — a
 * launch aimed at a setting ([restore], a search result) or a restart the screen set off itself
 * ([markRelaunch], as [ani.dantotsu.restartApp] starts a fresh Intent with no extras). Any other
 * entry starts with everything shut.
 */
class SettingsGroupsState(
    val groups: List<SettingsGroup>,
    private val scope: String,
    restore: Boolean,
    /** Groups open from the start whatever was saved: a sheet's first. */
    initiallyOpen: Set<String> = emptySet(),
) {
    private val open = mutableStateMapOf<String, Boolean>()

    init {
        initiallyOpen.forEach { open[it] = true }
        // Consumed on read: one relaunch, one restore.
        val relaunched = PrefManager.getCustomVal(relaunchKey(scope), false)
        if (relaunched) PrefManager.setCustomVal(relaunchKey(scope), false)
        walk { group, _ ->
            if (!group.persist) return@walk
            if (relaunched || restore) {
                if (PrefManager.getCustomVal(prefKey(group.key), false)) open[group.key] = true
            } else {
                PrefManager.setCustomVal(prefKey(group.key), false)
            }
        }
    }

    private fun walk(
        groups: List<SettingsGroup> = this.groups,
        parent: SettingsGroup? = null,
        visit: (SettingsGroup, SettingsGroup?) -> Unit,
    ) {
        groups.forEach {
            visit(it, parent)
            walk(it.subGroups, it, visit)
        }
    }

    fun isOpen(group: SettingsGroup) = open[group.key] == true

    private fun set(group: SettingsGroup, value: Boolean) {
        if (value) open[group.key] = true else open.remove(group.key)
        if (group.persist) PrefManager.setCustomVal(prefKey(group.key), value)
    }

    /** Opens or shuts [group]; opening an accordion group shuts its open accordion [siblings]. */
    internal fun toggle(group: SettingsGroup, siblings: List<SettingsGroup>) {
        if (isOpen(group)) {
            set(group, false)
            return
        }
        set(group, true)
        if (group.accordion) siblings.forEach {
            if (it !== group && it.accordion && isOpen(it)) set(it, false)
        }
    }

    /** Opens [group] and every group it sits in, shutting the accordion siblings on the way. */
    private fun reveal(group: SettingsGroup) {
        val parents = HashMap<SettingsGroup, SettingsGroup?>()
        walk { g, parent -> parents[g] = parent }
        val chain = generateSequence(group) { parents[it] }.toList().asReversed()
        chain.forEach { g ->
            if (!isOpen(g)) toggle(g, parents[g]?.subGroups ?: groups)
        }
    }

    /**
     * Opens the first group holding a row titled one of [titles] (exactly, or failing that as a
     * prefix: some rows put their current value in their title), so the search can land on it.
     */
    fun revealRowTitled(titles: List<String>): Boolean {
        val all = ArrayList<SettingsGroup>()
        walk { g, _ -> all += g }
        val match = titles.map { t -> { name: String -> name == t } } +
                titles.map { t -> { name: String -> name.startsWith(t) } }
        for (test in match) {
            val group = all.firstOrNull { g ->
                g.rowLists.any { part -> part.rows.rows.any { it.isVisible && test(it.name) } }
            }
            if (group != null) {
                reveal(group)
                return true
            }
        }
        return false
    }

    /** Opens the group whose [body] holds the View [id]; the View, or null if none does. */
    fun revealView(id: Int): View? {
        var found: View? = null
        walk { g, _ ->
            if (found == null) g.parts.firstNotNullOfOrNull { (it as? ViewPart)?.view?.findViewById<View>(id) }?.let {
                reveal(g)
                found = it
            }
        }
        return found
    }

    /** Call immediately before a restart this screen triggers, so the open groups survive it. */
    fun markRelaunch() = PrefManager.setCustomVal(relaunchKey(scope), true)

    companion object {
        private fun prefKey(key: String) = "settings_expanded_$key"
        private fun relaunchKey(scope: String) = "settings_relaunch_$scope"

        const val SCOPE_PLAYER = "player"
        const val SCOPE_READER = "reader"
        const val SCOPE_ANILIST = "anilist"
    }
}

/**
 * A screen's groups, one card each, as the View cards were laid out: 10dp apart on the
 * settings pages; a sheet spaces them its own way ([firstGap] above the first, [gap] between).
 */
@Composable
fun SettingsGroupCards(
    state: SettingsGroupsState,
    anchors: SettingsAnchors?,
    modifier: Modifier = Modifier,
    firstGap: Dp = 10.dp,
    gap: Dp = 10.dp,
) {
    Column(modifier) {
        state.groups.forEachIndexed { i, group ->
            key(group.key) {
                Spacer(Modifier.height(if (i == 0) firstGap else gap))
                GroupCard(group, state.groups, state, anchors, nested = false)
            }
        }
    }
}

@Composable
private fun GroupCard(
    group: SettingsGroup,
    siblings: List<SettingsGroup>,
    state: SettingsGroupsState,
    anchors: SettingsAnchors?,
    nested: Boolean,
) {
    CollapsibleCard(
        open = state.isOpen(group),
        onToggle = { state.toggle(group, siblings) },
        anchors = anchors,
        anchorKey = group.key,
        headerModifier = SectionHeaderPadding,
        chevronGap = 8.dp,
        nested = nested,
        header = { tint -> SectionHeader(group.icon, group.title, group.summary, tint) },
    ) {
        // A card's own padding under its contents; a sub-section has none of its own.
        Column(Modifier.fillMaxWidth().padding(bottom = if (nested) 0.dp else 10.dp)) {
            group.parts.forEach { part ->
                when (part) {
                    is RowsPart -> SettingsRowList(
                        part.rows.rows,
                        Modifier.padding(horizontal = part.inset).padding(bottom = part.bottom),
                        tiled = part.tiled,
                        anchors = anchors,
                        // Highlighted across the card's whole width, as a row in a card always was.
                        anchorBleed = part.inset,
                    )
                    is ViewPart -> GroupViews(part.view, group, anchors)
                }
            }
            group.subGroups.forEach { sub ->
                key(sub.key) { GroupCard(sub, group.subGroups, state, anchors, nested = true) }
            }
        }
    }
}

@Composable
private fun GroupViews(body: View, group: SettingsGroup, anchors: SettingsAnchors?) {
    AndroidView(
        factory = {
            // The same View every time the group opens, its listeners already bound.
            (body.parent as? ViewGroup)?.removeView(body)
            body
        },
        modifier = Modifier.fillMaxWidth(),
    )
    // Once the card's anchor exists, for a search highlight inside the body.
    SideEffect { body.setTag(R.id.settings_group_card, anchors?.cards?.get(group.key)) }
}
