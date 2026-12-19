package ani.dantotsu.media

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import ani.dantotsu.R
import ani.dantotsu.connections.ReleaseSourceIgnores
import ani.dantotsu.connections.ReleaseSourceIgnores.Provider
import ani.dantotsu.others.CustomBottomDialog
import ani.dantotsu.settings.ReleaseSourceIgnoresSheet
import ani.dantotsu.ui.compose.ButtonKind
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.MaterialButton
import ani.dantotsu.ui.compose.ViewCenterVertically
import ani.dantotsu.ui.compose.viewText

/**
 * The sheet behind a media page's progress line: each provider the newest chapter (or episode) is
 * taken from, what it currently reports, and whether it is believed — see [ReleaseSourceIgnores].
 * Opened by tapping the line; each toggle applies at once, so the line behind redraws as it goes.
 */
object ReleaseSourcesSheet {

    /**
     * One provider and its current answer; [latest] null when it has said nothing yet. [label] is
     * [latest] as the provider numbers it, when that's a part of a split chapter ("37.1").
     */
    data class Row(val provider: Provider, val latest: Int?, val source: String? = null, val label: String? = null)

    fun show(
        activity: FragmentActivity,
        /** The page's series, its target as [ReleaseSourceIgnores.anilist] or [ReleaseSourceIgnores.mu] names it. */
        series: ReleaseSourceIgnores.Series,
        anime: Boolean,
        rows: List<Row>,
        /** The series' Comick entry, whose groups the Comick row opens onto; none, no chevron. */
        comickHid: String? = null,
        onChanged: () -> Unit,
    ) {
        val dialog = CustomBottomDialog.newInstance()
        dialog.setTitleText(activity.getString(R.string.release_sources))
        dialog.addContent {
            Sheet(activity, series, anime, rows, comickHid, onChanged) {
                dialog.dismiss()
                ReleaseSourceIgnoresSheet().apply { onDismissed = onChanged }
                    .show(activity.supportFragmentManager, "release_sources_manage")
            }
        }
        dialog.show(activity.supportFragmentManager, "release_sources")
    }

    @Composable
    private fun Sheet(
        activity: FragmentActivity,
        series: ReleaseSourceIgnores.Series,
        anime: Boolean,
        rows: List<Row>,
        comickHid: String?,
        onChanged: () -> Unit,
        onManage: () -> Unit,
    ) {
        val colors = LocalViewColors.current
        val target = series.target
        // Bumped by every toggle, so the rows read the ignores again.
        var version by remember { mutableIntStateOf(0) }
        Column {
            BasicText(
                stringResource(if (anime) R.string.release_sources_desc_anime else R.string.release_sources_desc),
                Modifier
                    .padding(start = 24.dp, end = 24.dp, bottom = 8.dp)
                    .alpha(0.75f),
                style = viewText(Fonts.poppins, 13.sp, colors.textPrimary),
            )
            rows.forEach { row ->
                version
                val ignored = ReleaseSourceIgnores.isIgnored(row.provider, target)
                val value = row.latest?.let {
                    val number = stringResource(
                        if (anime) R.string.episode_num else R.string.chapter_num, row.label ?: it.toString()
                    )
                    row.source?.takeIf { s -> s.isNotBlank() }?.let { s -> "$number · $s" } ?: number
                } ?: stringResource(R.string.release_source_none)
                val groups = if (row.provider == Provider.COMICK && !comickHid.isNullOrBlank()) {
                    remember { ComickGroups(activity, series, comickHid, onChanged) }
                } else null
                SourceRow(
                    icon = iconOf(row.provider),
                    name = stringResource(row.provider.title),
                    nameSize = 15.sp,
                    value = value,
                    ignored = ignored,
                    padding = PaddingValues(horizontal = 24.dp, vertical = 10.dp),
                    expanded = groups?.let { it.open },
                    onExpand = groups?.let { it::toggle },
                ) {
                    ReleaseSourceIgnores.setIgnored(row.provider, target, !ignored, series)
                    version++
                    onChanged()
                }
                if (groups?.open == true) groups.Lines()
            }
            BasicText(
                stringResource(R.string.release_sources_manage),
                Modifier
                    .clickable(remember { MutableInteractionSource() }, null, onClick = onManage)
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                style = viewText(Fonts.poppins, 14.sp, colors.primary),
            )
        }
    }

    /**
     * A provider (or, under Comick, a group) as item_release_source laid it: icon, name over what
     * it reports (dimmed when ignored), the expand arrow when [onExpand], and the toggle.
     */
    @Composable
    private fun SourceRow(
        @DrawableRes icon: Int?,
        name: String,
        nameSize: TextUnit,
        value: String,
        ignored: Boolean,
        padding: PaddingValues,
        expanded: Boolean? = null,
        onExpand: (() -> Unit)? = null,
        onToggle: () -> Unit,
    ) {
        val colors = LocalViewColors.current
        val shown = if (ignored) stringResource(R.string.release_source_ignored_value, value) else value
        Row(Modifier.fillMaxWidth().padding(padding), verticalAlignment = ViewCenterVertically) {
            // A group's row keeps the space, lining its name up under Comick's.
            Box(Modifier.size(24.dp)) {
                if (icon != null) Image(
                    painterResource(icon),
                    null,
                    Modifier.size(24.dp),
                    colorFilter = ColorFilter.tint(colors.primary),
                )
            }
            Column(
                Modifier
                    .padding(start = 16.dp)
                    .weight(1f)
                    .alpha(if (ignored) 0.5f else 1f)
                    .then(
                        if (onExpand != null) Modifier.clickable(remember { MutableInteractionSource() }, null, onClick = onExpand)
                        else Modifier
                    ),
            ) {
                BasicText(name, style = viewText(Fonts.poppinsBold, nameSize, colors.onBackground))
                BasicText(
                    shown,
                    Modifier.alpha(0.7f),
                    style = viewText(Fonts.poppins, 13.sp, colors.onBackground),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (onExpand != null && expanded != null) {
                val rotation by animateFloatAsState(if (expanded) 180f else 0f, tween(200), label = "expand")
                Image(
                    painterResource(R.drawable.ic_round_arrow_drop_down_24),
                    stringResource(if (expanded) R.string.collapse else R.string.expand),
                    Modifier
                        .padding(start = 8.dp)
                        .size(36.dp)
                        .clickable(
                            remember { MutableInteractionSource() },
                            ripple(bounded = false),
                            onClick = onExpand,
                        )
                        .padding(6.dp)
                        .rotate(rotation),
                    colorFilter = ColorFilter.tint(colors.onBackground),
                )
            }
            MaterialButton(
                stringResource(if (ignored) R.string.release_source_track else R.string.release_source_ignore),
                ButtonKind.TONAL,
                onToggle,
                Modifier.padding(start = 12.dp),
            )
        }
    }

    /**
     * The lines under the Comick row, one per scanlation group with its newest upload — fetched
     * when first opened — each ignored or believed again on its own. A group that numbers its
     * uploads ahead of the real chapters is left out this way without losing what the others
     * upload. Groups ignored here that haven't uploaded lately are listed too, to take them back.
     */
    private class ComickGroups(
        private val activity: FragmentActivity,
        private val series: ReleaseSourceIgnores.Series,
        private val hid: String,
        private val onChanged: () -> Unit,
    ) {
        var open by mutableStateOf(false)
        private var loaded = false
        private var status by mutableStateOf<Int?>(null)
        private var lines by mutableStateOf<List<Pair<String, String?>>>(emptyList())
        private var version by mutableIntStateOf(0)

        fun toggle() {
            open = !open
            if (!open || loaded) return
            loaded = true
            status = R.string.release_source_groups_loading
            activity.lifecycleScope.launch {
                val latest = ani.dantotsu.connections.comick.ComickApi.latestByGroup(hid)
                if (latest == null) {
                    loaded = false
                    status = R.string.release_source_groups_failed
                    return@launch
                }
                val recent = latest.map { it.first.lowercase() }.toSet()
                val stale = ReleaseSourceIgnores.ignoredSeries().firstOrNull { it.series.target == series.target }
                    ?.groups.orEmpty().filter { it.lowercase() !in recent }
                lines = latest.map { (group, chapter) -> group to chapter.chap } + stale.map { it to null }
                status = if (lines.isEmpty()) R.string.release_source_groups_none else null
            }
        }

        @Composable
        fun Lines() {
            status?.let {
                BasicText(
                    stringResource(it),
                    Modifier
                        .padding(start = 64.dp, top = 4.dp, end = 24.dp, bottom = 8.dp)
                        .alpha(0.6f),
                    style = viewText(Fonts.poppins, 13.sp, LocalViewColors.current.textPrimary),
                )
                return
            }
            lines.forEach { (group, chap) ->
                version
                val ignored = ReleaseSourceIgnores.isComickGroupIgnored(series.target, group)
                SourceRow(
                    icon = null,
                    name = ReleaseSourceIgnores.groupTitle(activity, group),
                    nameSize = 14.sp,
                    value = chap?.let { stringResource(R.string.chapter_num, it) }
                        ?: stringResource(R.string.release_source_none),
                    ignored = ignored,
                    padding = PaddingValues(horizontal = 24.dp, vertical = 2.dp),
                ) {
                    ReleaseSourceIgnores.setComickGroupIgnored(series.target, group, !ignored, series)
                    version++
                    onChanged()
                }
            }
        }
    }

    private fun iconOf(provider: Provider) = when (provider) {
        Provider.MALSYNC -> R.drawable.ic_malsync_notifications
        Provider.MANGAUPDATES -> R.drawable.ic_mangaupdates
        Provider.COMICK -> R.drawable.ic_comick
    }
}

/**
 * The scanlation group(s) behind Comick's newest chapter of [hid], as the Comick tab names them
 * ("No group" when it names none) — or null when Comick can't be asked. Blocking network: call
 * off the main thread.
 */
suspend fun comickGroupOf(hid: String?, nearChapter: Double?): String? {
    if (hid.isNullOrBlank()) return null
    val latest = runCatching {
        ani.dantotsu.connections.comick.ComickApi.getLatestChapter(hid, nearChapter = nearChapter)
    }.getOrNull() ?: return null
    return groupLabel(latest.group_name)
}

/** A chapter's group(s) as a source: "No group" for an upload naming none, not Comick itself. */
private fun groupLabel(groups: List<String>?): String =
    groups?.filter { it.isNotBlank() }?.joinToString(", ")
        ?.replaceFirstChar { if (it.isLowerCase()) it.titlecase(java.util.Locale.ROOT) else it.toString() }
        ?.takeIf { it.isNotBlank() }
        ?: ani.dantotsu.getAppString(ani.dantotsu.R.string.release_source_no_group)

/**
 * Comick's newest chapter of [hid] as the page for [target] believes it, with the group(s) that
 * uploaded it: the catalog's own [lastChapter] — unless groups are ignored for [target], when it's
 * the newest anyone else uploaded. Null when there's none or Comick can't be asked. Blocking
 * network: call off the main thread.
 */
suspend fun comickLatestFor(hid: String?, lastChapter: Double?, target: String): Pair<Int, String?>? =
    comickLatestExactFor(hid, lastChapter, target)?.let { it.whole to it.group }

/** Comick's newest chapter: whole, as the trackers count, and [exact] as Comick numbers it ("45.2"). */
data class ComickLatest(val whole: Int, val group: String?, val exact: String) {
    /** [exact] when it's a part of [whole] the whole number doesn't say. */
    val splitLabel: String? get() = exact.takeIf { e -> e.toDoubleOrNull()?.let { it % 1.0 != 0.0 } == true }
}

/** [comickLatestFor], with the chapter's exact number. */
suspend fun comickLatestExactFor(hid: String?, lastChapter: Double?, target: String): ComickLatest? {
    fun exactOf(n: Double) = if (n % 1.0 == 0.0) n.toInt().toString() else n.toString()
    val ignored = ReleaseSourceIgnores.comickGroups(target)
    if (ignored.isEmpty()) {
        // The catalog's number can lag: it follows the latest upload, so a re-upload of an old
        // chapter (often group-less, "Fixed …") pulls it back below what's out. The newest
        // chapters, as the unread check asks for them, win when they go further.
        val newest = if (hid.isNullOrBlank()) null else runCatching {
            ani.dantotsu.connections.comick.ComickApi.getLatestChapter(hid)
        }.getOrNull()
        val newestNumber = newest?.chap?.toDoubleOrNull()
        if (newest != null && newestNumber != null && newestNumber.toInt() > 0 &&
            newestNumber.toInt() > (lastChapter?.toInt() ?: 0)
        ) return ComickLatest(newestNumber.toInt(), groupLabel(newest.group_name), exactOf(newestNumber))
        val last = lastChapter?.toInt()?.takeIf { it > 0 } ?: return null
        return ComickLatest(last, comickGroupOf(hid, lastChapter), exactOf(lastChapter))
    }
    if (hid.isNullOrBlank()) return null
    val chapter = runCatching {
        ani.dantotsu.connections.comick.ComickApi.getLatestChapter(hid, ignoredGroups = ignored)
    }.getOrNull() ?: return null
    val number = chapter.chap?.toDoubleOrNull() ?: return null
    val last = number.toInt().takeIf { it > 0 } ?: return null
    return ComickLatest(last, groupLabel(chapter.group_name), exactOf(number))
}
