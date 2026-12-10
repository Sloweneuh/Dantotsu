package ani.dantotsu.settings

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.comick.Comick
import ani.dantotsu.connections.kitsu.Kitsu
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.connections.mangabaka.MangaBaka
import ani.dantotsu.connections.mangaupdates.MangaUpdates
import ani.dantotsu.connections.simkl.Simkl
import ani.dantotsu.initActivity
import ani.dantotsu.media.MediaEquivalentsActivity
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.themeColor
import ani.dantotsu.ui.compose.viewText
import kotlinx.coroutines.launch
/**
 * Tools that work over the whole library rather than one title: the checks for titles AniList
 * relates to the user's but that aren't on a list yet ([LibraryCheck]), the MangaUpdates → AniList
 * equivalents search, and the cross-tracker fixers that also live in the account settings (Comick
 * matches, list comparison) — gathered here so there is one place to tidy a library up from.
 *
 * A grid of cards rather than settings rows: these are things to run, not options to set. A check
 * that can be told to stop suggesting titles carries how many it has been told on its card, which
 * opens the list to take some back.
 *
 * The sequel and equivalents checks used to be buttons on the list screen, shown only on the tab
 * they read (Completed, MangaUpdates), which hid them unless that tab happened to be open. They
 * read the lists themselves now. Opened from the settings sheet's header.
 */
class ToolboxActivity : AppCompatActivity() {
    private sealed interface Item {
        data class Header(val titleRes: Int) : Item

        /** [ignored]: the list this tool's "don't suggest" choices live in, if it has one. */
        data class Tool(
            val titleRes: Int,
            val descRes: Int,
            val iconRes: Int,
            val ignored: PrefName? = null,
            val ignoredTitleRes: Int = 0,
            val open: (icon: View) -> Unit,
        ) : Item
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        setSettingsPage(
            PageHeader(
                getString(R.string.toolbox), R.drawable.ic_round_handyman_24,
                sidePadding = 26.dp, backInset = (-10).dp,
                titleMargin = PaddingValues(start = 6.dp, top = 32.dp, bottom = 32.dp),
                iconMargin = PaddingValues(start = 24.dp, top = 24.dp, end = 24.dp, bottom = 44.dp),
                topInset = false, search = false,
            )
        ) {
            ToolGrid(items, Modifier.padding(bottom = 16.dp))
        }
    }

    // Rebuilt on every return, and when an ignored list's sheet closes: the counts change.
    override fun onResume() {
        super.onResume()
        render()
        if (LibraryCheck.sequelIgnoresNeedSplit()) lifecycleScope.launch {
            if (LibraryCheck.splitSequelIgnores() && !isFinishing) render()
        }
    }

    private var items by mutableStateOf<List<Item>>(emptyList())

    private fun render() {
        val anilist = Anilist.token != null
        val library = buildList {
            if (anilist) {
                add(check(LibraryCheck.ANIME_SEQUELS, R.string.missed_anime_sequels_desc, R.string.ignored_anime_sequels))
                add(check(LibraryCheck.MANGA_SEQUELS, R.string.missed_manga_sequels_desc, R.string.ignored_manga_sequels))
                add(check(LibraryCheck.ANIME_ADAPTATIONS, R.string.anime_adaptations_desc, R.string.ignored_adaptations))
            }
            if (MangaUpdates.token != null) add(
                Item.Tool(R.string.search_equivalents, R.string.search_equivalents_desc, R.drawable.ic_anilist_search) {
                    startActivity(Intent(this@ToolboxActivity, MediaEquivalentsActivity::class.java))
                }
            )
        }
        val matching = buildList {
            if (Comick.token != null) add(
                Item.Tool(R.string.comick_matches_title, R.string.toolbox_comick_desc, R.drawable.ic_comick) {
                    SettingsPageTransitions.open(this@ToolboxActivity, it, Intent(this@ToolboxActivity, ComickMatchesActivity::class.java))
                }
            )
            if (MAL.token != null || Kitsu.token != null || Simkl.token != null || MangaBaka.token != null) add(
                Item.Tool(R.string.compare_lists, R.string.toolbox_compare_desc, R.drawable.ic_round_compare_arrows_24) {
                    SettingsPageTransitions.open(this@ToolboxActivity, it, Intent(this@ToolboxActivity, ListSyncCompareActivity::class.java))
                }
            )
        }
        // A section with nothing in it (signed out of everything it needs) goes, title and all.
        items = buildList {
            if (library.isNotEmpty()) add(Item.Header(R.string.toolbox_library)).also { addAll(library) }
            if (matching.isNotEmpty()) add(Item.Header(R.string.toolbox_matching)).also { addAll(matching) }
        }
    }

    private fun check(check: LibraryCheck, descRes: Int, ignoredTitleRes: Int) = Item.Tool(
        titleRes = check.titleRes,
        descRes = descRes,
        iconRes = check.iconRes,
        ignored = check.ignorePref,
        ignoredTitleRes = ignoredTitleRes,
    ) { icon ->
        SettingsPageTransitions.open(
            this, icon,
            Intent(this, ToolResultsActivity::class.java).putExtra(ToolResultsActivity.EXTRA_CHECK, check.name),
        )
    }

    /**
     * The tools two to a row, a section's title across both; the cards of a row are as tall as
     * its tallest, as the grid they were in made them.
     */
    @Composable
    private fun ToolGrid(items: List<Item>, modifier: Modifier) {
        val rows = buildList<List<Item>> {
            var pending = ArrayList<Item>()
            fun flush() {
                if (pending.isNotEmpty()) add(pending)
                pending = ArrayList()
            }
            items.forEach { item ->
                if (item is Item.Header) {
                    flush()
                    add(listOf(item))
                } else {
                    pending += item
                    if (pending.size == COLUMNS) flush()
                }
            }
            flush()
        }
        Column(modifier) {
            rows.forEach { row ->
                val header = row.singleOrNull() as? Item.Header
                if (header != null) {
                    Text(
                        stringResource(header.titleRes),
                        style = viewText(Fonts.poppinsBold, 13.sp, LocalViewColors.current.primary),
                        modifier = Modifier.fillMaxWidth().padding(start = 9.dp, end = 9.dp, top = 18.dp, bottom = 6.dp),
                    )
                } else Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    row.forEach { ToolCard(it as Item.Tool, Modifier.weight(1f).fillMaxHeight()) }
                    repeat(COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }

    /**
     * One tool: its icon on a tinted tile, its name, what it finds, and — for the checks that can
     * be told to stop suggesting things — how many they have been told to.
     */
    @Composable
    private fun ToolCard(tool: Item.Tool, modifier: Modifier) {
        val colors = LocalViewColors.current
        var icon by remember { mutableStateOf<View?>(null) }
        Column(
            modifier
                .padding(5.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(themeColor(com.google.android.material.R.attr.colorSurfaceContainerHigh))
                .clickable { icon?.let(tool.open) }
                .padding(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(40.dp)
                        // The accent colour, faded to a tint of itself: the icon on top is the full colour.
                        .background(colors.primary.copy(alpha = ICON_TILE_ALPHA / 255f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    // A View, with no padding of its own: it flies into the results page's header,
                    // scaled whole, so a padded icon would land smaller than the header's.
                    val tint = colors.primary.toArgb()
                    AndroidView(
                        factory = {
                            ImageView(it).apply {
                                imageTintList = ColorStateList.valueOf(tint)
                                icon = this
                            }
                        },
                        update = { it.setImageResource(tool.iconRes) },
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                IgnoredPill(tool)
            }
            Text(
                stringResource(tool.titleRes),
                style = viewText(Fonts.poppinsBold, 14.sp, colors.textPrimary),
                modifier = Modifier.padding(top = 12.dp),
            )
            // Wrapped in full rather than cut to a line count: on a narrow screen or with larger
            // text the names and descriptions ran out of room and were cut mid-word.
            Text(
                stringResource(tool.descRes),
                style = viewText(Fonts.poppins, 12.sp, colors.textPrimary),
                modifier = Modifier.padding(top = 2.dp).alpha(0.65f),
            )
        }
    }

    /** How many titles the check has been told not to suggest, opening that list; only once there are some. */
    @Composable
    private fun IgnoredPill(tool: Item.Tool) {
        val pref = tool.ignored ?: return
        val count = PrefManager.getVal<Set<String>>(pref).size
        if (count == 0) return
        val on = themeColor(com.google.android.material.R.attr.colorOnSecondaryContainer)
        // Icon and count only; the words go to TalkBack.
        val description = pluralStringResource(R.plurals.toolbox_ignored_pill, count, count)
        Row(
            Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(themeColor(com.google.android.material.R.attr.colorSecondaryContainer))
                .clickable {
                    MediaExcludeBottomDialog.newInstance(pref, getString(tool.ignoredTitleRes))
                        .apply { onDismissed = { if (!isFinishing) render() } }
                        .show(supportFragmentManager, pref.name)
                }
                .semantics(mergeDescendants = true) { contentDescription = description }
                .padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = ViewCenter,
        ) {
            Image(
                painterResource(R.drawable.ic_round_visibility_off_outline_white_24),
                contentDescription = null,
                colorFilter = ColorFilter.tint(on),
                modifier = Modifier.size(24.dp),
            )
            Text(
                count.toString(),
                style = viewText(Fonts.poppinsBold, 11.sp, on),
                modifier = Modifier.padding(start = 4.dp).clearAndSetSemantics {},
            )
        }
    }

    private companion object {
        const val COLUMNS = 2

        /** How much of the accent colour the icon tiles keep, out of 255. */
        const val ICON_TILE_ALPHA = 46
    }
}
