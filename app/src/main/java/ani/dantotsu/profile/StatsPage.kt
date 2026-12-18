package ani.dantotsu.profile

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Query
import ani.dantotsu.media.MediaPanes
import ani.dantotsu.snackString
import ani.dantotsu.statusBarHeight
import ani.dantotsu.ui.compose.ButtonKind
import ani.dantotsu.ui.compose.ConnectedSegment
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.MaterialButton
import ani.dantotsu.ui.compose.Spinner
import ani.dantotsu.ui.compose.ViewCenterHorizontally
import ani.dantotsu.ui.compose.ViewCenterVertically
import ani.dantotsu.ui.compose.themeColor
import ani.dantotsu.ui.compose.viewText
import ani.dantotsu.ui.compose.toAnnotatedString
import kotlinx.coroutines.launch
import java.util.Locale

enum class StatsMediaType { ANIME, MANGA }

/** What the charts count: titles, time (hours watched or chapters read), or the mean score. */
enum class StatsMeasure { COUNT, TIME, AVG_SCORE }

/** A profile's Stats tab: AniList's breakdowns of the user's lists, as charts, optionally beside the viewer's. */
class StatsPage(
    private val activity: ProfileActivity,
    private val user: Query.UserProfile,
    mediaType: StatsMediaType? = null,
    statType: StatsMeasure? = null,
) {
    private val resources get() = activity.resources
    private fun getString(@StringRes id: Int) = activity.getString(id)
    private fun getString(@StringRes id: Int, vararg args: Any) = activity.getString(id, *args)

    /** The profile's owner, then the viewer when comparing. */
    private var stats by mutableStateOf<List<Query.StatisticsUser>>(emptyList())
    private var type by mutableStateOf(StatsMediaType.ANIME)
    private var measure by mutableStateOf(StatsMeasure.COUNT)
    private var loading by mutableStateOf(false)
    private var comparing by mutableStateOf(false)
    /** What stands in for the charts: a failed load (with a retry) or nothing to chart. */
    private var message by mutableStateOf<Int?>(null)
    private var retry by mutableStateOf(false)
    private var sections by mutableStateOf<List<Section>>(emptyList())
    private val expanded = mutableStateListOf<String>()

    init {
        mediaType?.let { type = it }
        statType?.let { measure = it }
    }

    /** The tab came into view. */
    fun onShown() {
        // On first being shown rather than when created: the tab may never be opened.
        if (stats.isEmpty() && !loading) load()
    }

    private fun load() {
        loading = true
        message = null
        activity.lifecycleScope.launch {
            val owner = Anilist.query.getUserStatistics(user.id)?.data?.user
            loading = false
            if (owner == null) {
                showMessage(R.string.stats_load_failed, retry = true)
                return@launch
            }
            stats = listOf(owner)
            render()
        }
    }

    private fun onCompare(checked: Boolean) {
        comparing = checked
        if (!checked) {
            stats = stats.filter { it.id == user.id }
            render()
            return
        }
        val viewer = Anilist.userid ?: return
        loading = true
        activity.lifecycleScope.launch {
            val mine = Anilist.query.getUserStatistics(viewer)?.data?.user
            loading = false
            if (mine == null) {
                snackString(R.string.stats_load_failed)
                comparing = false
                return@launch
            }
            stats = stats + mine
            render()
        }
    }

    private fun selectType(selected: StatsMediaType) {
        if (type != selected) {
            type = selected
            expanded.clear()
        }
        render()
    }

    private fun selectMeasure(selected: StatsMeasure) {
        measure = selected
        render()
    }

    private fun showMessage(@StringRes text: Int, retry: Boolean) {
        message = text
        this.retry = retry
    }

    private fun statsOf(user: Query.StatisticsUser) =
        if (type == StatsMediaType.ANIME) user.statistics.anime else user.statistics.manga

    private fun render() {
        if (stats.isEmpty()) return
        message = null
        sections = buildSections()
        if (sections.isEmpty() && stats.all { statsOf(it).count == 0 }) {
            showMessage(R.string.stats_empty, retry = false)
        }
    }

    // ---- data ------------------------------------------------------------------------------------

    /** One line of any of AniList's breakdowns: [key] matches it across two people's. */
    private class Entry(
        val key: String,
        val label: String,
        val count: Int,
        val meanScore: Float,
        val minutes: Int,
        val chapters: Int,
        val order: Int = 0,
    )

    private enum class Shape { RANKED, ORDERED_BARS, COLUMNS }

    private class SectionSpec(
        val key: String,
        @StringRes val title: Int,
        val shape: Shape,
        val entries: (Query.StatisticsUser, Query.Statistics) -> List<Entry>,
        val scrollsToEnd: Boolean = false,
    )

    private fun statusLabel(status: String): String {
        val labels = resources.getStringArray(
            if (type == StatsMediaType.ANIME) R.array.status_anime else R.array.status_manga
        )
        return when (status) {
            "PLANNING" -> labels[0]
            "CURRENT" -> labels[1]
            "COMPLETED" -> labels[2]
            "REPEATING" -> labels[3]
            "PAUSED" -> labels[4]
            "DROPPED" -> labels[5]
            else -> status
        }
    }

    private fun formatLabel(format: String): String = when (format) {
        "TV_SHORT" -> getString(R.string.stats_format_tv_short)
        "MOVIE" -> getString(R.string.stats_format_movie)
        "SPECIAL" -> getString(R.string.stats_format_special)
        "MUSIC" -> getString(R.string.stats_format_music)
        "MANGA" -> getString(R.string.manga)
        "NOVEL" -> getString(R.string.stats_format_novel)
        "ONE_SHOT" -> getString(R.string.stats_format_one_shot)
        else -> format
    }

    private fun countryLabel(code: String): String =
        Locale("", code).displayCountry.ifBlank { code }

    /** "2-6" and "101+" sort by where they start. */
    private fun lengthOrder(length: String?): Int =
        length?.takeWhile { it.isDigit() }?.toIntOrNull() ?: Int.MAX_VALUE

    private fun convertScore(score: Int, format: String?): Int = when (format) {
        "POINT_10" -> score * 10
        "POINT_5" -> score * 20
        "POINT_3" -> score * 33
        else -> score
    }

    private val specs: List<SectionSpec> = listOf(
        SectionSpec("status", R.string.status_title, Shape.RANKED, { _, s ->
            s.statuses.map {
                Entry(it.status, statusLabel(it.status), it.count, it.meanScore, it.minutesWatched, it.chaptersRead)
            }
        }),
        SectionSpec("format", R.string.format, Shape.RANKED, { _, s ->
            s.formats.map {
                Entry(it.format, formatLabel(it.format), it.count, it.meanScore, it.minutesWatched, it.chaptersRead)
            }
        }),
        SectionSpec("score", R.string.score, Shape.COLUMNS, { u, s ->
            s.scores.map {
                val score = convertScore(it.score, u.mediaListOptions.scoreFormat?.toString())
                Entry(score.toString(), score.toString(), it.count, it.meanScore, it.minutesWatched, it.chaptersRead, score)
            }
        }),
        SectionSpec("genres", R.string.genres, Shape.RANKED, { _, s ->
            s.genres.map {
                Entry(it.genre, it.genre, it.count, it.meanScore, it.minutesWatched, it.chaptersRead)
            }
        }),
        SectionSpec("tags", R.string.tags, Shape.RANKED, { _, s ->
            s.tags.map {
                Entry(it.tag.name, it.tag.name, it.count, it.meanScore, it.minutesWatched, it.chaptersRead)
            }
        }),
        SectionSpec("release_year", R.string.stats_release_year, Shape.COLUMNS, { _, s ->
            s.releaseYears.map {
                val year = it.releaseYear
                Entry(year.toString(), year.toString(), it.count, it.meanScore, it.minutesWatched, it.chaptersRead, year)
            }
        }, scrollsToEnd = true),
        SectionSpec("start_year", R.string.stats_start_year, Shape.COLUMNS, { _, s ->
            s.startYears.map {
                val year = it.startYear
                Entry(year.toString(), year.toString(), it.count, it.meanScore, it.minutesWatched, it.chaptersRead, year)
            }
        }, scrollsToEnd = true),
        SectionSpec("length", R.string.stats_length, Shape.ORDERED_BARS, { _, s ->
            s.lengths.map {
                val length = it.length
                Entry(
                    length ?: "", length ?: getString(R.string.unknown),
                    it.count, it.meanScore, it.minutesWatched, it.chaptersRead, lengthOrder(length),
                )
            }
        }),
        SectionSpec("country", R.string.stats_country, Shape.RANKED, { _, s ->
            s.countries.map {
                Entry(it.country, countryLabel(it.country), it.count, it.meanScore, it.minutesWatched, it.chaptersRead)
            }
        }),
        SectionSpec("studios", R.string.studios, Shape.RANKED, { _, s ->
            s.studios.map {
                Entry(it.studio.name, it.studio.name, it.count, it.meanScore, it.minutesWatched, it.chaptersRead)
            }
        }),
        SectionSpec("staff", R.string.staff, Shape.RANKED, { _, s ->
            s.staff.map {
                val name = it.staff.name.full ?: getString(R.string.unknown)
                Entry(name, name, it.count, it.meanScore, it.minutesWatched, it.chaptersRead)
            }
        }),
        SectionSpec("voice_actors", R.string.voice_actors, Shape.RANKED, { _, s ->
            s.voiceActors.map {
                val name = it.voiceActor.name.full ?: getString(R.string.unknown)
                Entry(name, name, it.count, it.meanScore, it.minutesWatched, it.chaptersRead)
            }
        }),
    )

    private fun valueOf(entry: Entry): Double? = when (measure) {
        StatsMeasure.COUNT -> entry.count.toDouble()
        StatsMeasure.TIME ->
            if (type == StatsMediaType.ANIME) (entry.minutes / 60).toDouble() else entry.chapters.toDouble()
        // AniList gives titles nobody scored a 0, which isn't a score of 0.
        StatsMeasure.AVG_SCORE -> entry.meanScore.toDouble().takeIf { it > 0 }
    }

    private fun buildSections(): List<Section> = specs.mapNotNull { spec ->
        val perPerson = stats.map { person ->
            spec.entries(person, statsOf(person)).associateBy { it.key }
        }
        val keys = perPerson.flatMap { it.keys }.distinct()
        val rows = keys.mapNotNull { key ->
            val first = perPerson.firstNotNullOfOrNull { it[key] } ?: return@mapNotNull null
            val values = perPerson.map { person -> person[key]?.let { valueOf(it) } }
            if (values.none { it != null && it > 0 }) return@mapNotNull null
            first to StatRow(first.label, values)
        }
        if (rows.isEmpty()) return@mapNotNull null
        val sorted = when (spec.shape) {
            Shape.RANKED -> rows.sortedWith(
                compareByDescending<Pair<Entry, StatRow>> { it.second.values[0] ?: -1.0 }
                    .thenByDescending { it.second.values.getOrNull(1) ?: -1.0 }
            )

            else -> rows.sortedBy { it.first.order }
        }
        Section(
            key = spec.key,
            title = getString(spec.title),
            rows = sorted.map { it.second },
            columns = spec.shape == Shape.COLUMNS,
            decimal = measure == StatsMeasure.AVG_SCORE,
            scrollsToEnd = spec.scrollsToEnd,
        )
    }

    // ---- list ------------------------------------------------------------------------------------

    private class Section(
        val key: String,
        val title: String,
        val rows: List<StatRow>,
        val columns: Boolean,
        val decimal: Boolean,
        val scrollsToEnd: Boolean,
    )

    @Composable
    fun Content(modifier: Modifier = Modifier) {
        val density = LocalDensity.current
        val bottom = with(density) { activity.pageBottomPadding().toDp() }
        val top = with(density) { statusBarHeight.toDp() }
        val twoPane = MediaPanes.isTwoPane(LocalConfiguration.current)
        Column(modifier.fillMaxSize()) {
            if (stats.isNotEmpty()) Filters(Modifier.padding(top = top))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                // A wide window takes the sections two to a row; the summary keeps the whole width.
                LazyVerticalGrid(
                    GridCells.Fixed(if (twoPane) 2 else 1),
                    contentPadding = PaddingValues(bottom = bottom),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (stats.isNotEmpty()) {
                        item(key = "summary", span = { GridItemSpan(maxLineSpan) }) { Summary() }
                        items(sections, key = { it.key }) { SectionCard(it) }
                    }
                }
                if (loading) Spinner(Modifier.align(Alignment.TopCenter).padding(top = 48.dp))
                message?.let { Message(it) }
            }
        }
    }

    /** Anime or manga, and what to count; the compare box on someone else's profile. */
    @Composable
    private fun Filters(modifier: Modifier) {
        Column(modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 12.dp)) {
            Row(Modifier.fillMaxWidth()) {
                Row(Modifier.weight(2f), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    val types = listOf(StatsMediaType.ANIME to R.string.anime, StatsMediaType.MANGA to R.string.manga)
                    types.forEachIndexed { index, (value, label) ->
                        ConnectedSegment(
                            getString(label), type == value, index == 0, index == types.lastIndex,
                            Modifier.weight(1f),
                        ) { selectType(value) }
                    }
                }
                // Outside the weights, as the first group's end margin was: it takes its 8dp first.
                Spacer(Modifier.width(8.dp))
                Row(Modifier.weight(3f), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    val measures = listOf(
                        StatsMeasure.COUNT to R.string.stats_count,
                        StatsMeasure.TIME to if (type == StatsMediaType.ANIME) R.string.stats_hours else R.string.stats_chapters,
                        StatsMeasure.AVG_SCORE to R.string.score,
                    )
                    measures.forEachIndexed { index, (value, label) ->
                        ConnectedSegment(
                            getString(label), measure == value, index == 0, index == measures.lastIndex,
                            Modifier.weight(1f),
                        ) { selectMeasure(value) }
                    }
                }
            }
            if (user.id != Anilist.userid) CompareBox(Modifier.align(Alignment.CenterHorizontally))
        }
    }

    /** The CheckBox the page had: Material's box, its label in the accent. */
    @Composable
    private fun CompareBox(modifier: Modifier) {
        val colors = LocalViewColors.current
        Row(
            modifier
                .height(48.dp)
                .toggleable(comparing, role = Role.Checkbox, onValueChange = ::onCompare),
            verticalAlignment = ViewCenterVertically,
        ) {
            Checkbox(
                comparing, null,
                colors = CheckboxDefaults.colors(
                    checkedColor = colors.primary,
                    uncheckedColor = colors.onSurfaceVariant,
                    checkmarkColor = themeColor(com.google.android.material.R.attr.colorOnPrimary),
                ),
                modifier = Modifier.padding(start = 7.dp, end = 3.dp),
            )
            // Underlined in the string itself.
            Text(
                activity.getText(R.string.compare).toAnnotatedString(colors.primary),
                // The CheckBox's own text appearance (body medium) brings its letter spacing.
                style = viewText(Fonts.poppinsBold, 12.sp, colors.primary, letterSpacing = 0.0178571429.em),
                modifier = Modifier.padding(end = 4.dp),
            )
        }
    }

    @Composable
    private fun Message(text: Int) {
        Column(
            Modifier.fillMaxWidth().padding(start = 32.dp, top = 48.dp, end = 32.dp),
            horizontalAlignment = ViewCenterHorizontally,
        ) {
            Text(
                getString(text),
                style = viewText(Fonts.poppinsSemiBold, 14.sp, LocalViewColors.current.textPrimary).copy(textAlign = TextAlign.Center),
                modifier = Modifier.alpha(0.7f),
            )
            if (retry) MaterialButton(getString(R.string.retry), ButtonKind.TONAL, ::load, Modifier.padding(top = 12.dp))
        }
    }

    /** The cards' shape: colorSurfaceVariant, 20dp corners, 16dp in from the sides, 12dp apart. */
    @Composable
    private fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
        Column(
            modifier
                .padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(themeColor(com.google.android.material.R.attr.colorSurfaceVariant)),
            content = content,
        )
    }

    /** Each person's totals: titles, time, episodes or volumes, and mean score. */
    @Composable
    private fun Summary() {
        val context = LocalContext.current
        Card {
            Column(Modifier.padding(horizontal = 8.dp, vertical = 12.dp)) {
                stats.forEachIndexed { index, person ->
                    val s = statsOf(person)
                    val color = Color(statPersonColor(context, index))
                    if (stats.size > 1) Text(
                        person.name,
                        style = viewText(Fonts.poppinsSemiBold, 12.sp, color),
                        modifier = Modifier.padding(start = 8.dp, top = if (index == 0) 0.dp else 10.dp, end = 8.dp, bottom = 4.dp),
                    )
                    val metrics = if (type == StatsMediaType.ANIME) listOf(
                        R.string.stats_titles to formatStat(s.count.toDouble(), false),
                        R.string.stats_hours to formatStat((s.minutesWatched / 60).toDouble(), false),
                        R.string.stats_episodes to formatStat(s.episodesWatched.toDouble(), false),
                        R.string.score to formatStat(s.meanScore.toDouble().takeIf { it > 0 }, true),
                    ) else listOf(
                        R.string.stats_titles to formatStat(s.count.toDouble(), false),
                        R.string.stats_chapters to formatStat(s.chaptersRead.toDouble(), false),
                        R.string.stats_volumes to formatStat(s.volumesRead.toDouble(), false),
                        R.string.score to formatStat(s.meanScore.toDouble().takeIf { it > 0 }, true),
                    )
                    Row(Modifier.fillMaxWidth()) {
                        metrics.forEach { (label, value) ->
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(value, style = viewText(Fonts.poppinsBold, 17.sp, color), maxLines = 1)
                                Text(
                                    getString(label),
                                    style = viewText(Fonts.poppins, 11.sp, LocalViewColors.current.onSurfaceVariant),
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    /** One breakdown: its title, then ranked bars (the first eight until "Show all") or columns. */
    @Composable
    private fun SectionCard(section: Section) {
        val colors = LocalViewColors.current
        Card {
            Column(Modifier.padding(vertical = 14.dp)) {
                Text(
                    section.title,
                    style = viewText(Fonts.poppinsBold, 15.sp, colors.onSurface),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp).padding(horizontal = 16.dp),
                )
                if (section.columns) {
                    StatColumns(section.rows, section.decimal, section.scrollsToEnd)
                } else {
                    val open = section.key in expanded
                    val capped = section.rows.size > RANKED_CAP
                    StatRankedBars(if (capped && !open) section.rows.take(RANKED_CAP) else section.rows, section.decimal)
                    if (capped) Text(
                        if (open) getString(R.string.stats_show_less) else getString(R.string.stats_show_all, section.rows.size),
                        style = viewText(Fonts.poppinsSemiBold, 13.sp, colors.primary),
                        modifier = Modifier
                            .align(Alignment.End)
                            .padding(top = 4.dp, end = 8.dp)
                            .clickable { if (!expanded.remove(section.key)) expanded.add(section.key) }
                            .padding(8.dp),
                    )
                }
            }
        }
    }

    companion object {
        /** Rows a ranked section shows before "Show all". */
        private const val RANKED_CAP = 8

    }
}
