package ani.dantotsu.settings

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.AnilistQueries
import ani.dantotsu.connections.anilist.api.MediaRelation
import ani.dantotsu.connections.anilist.api.MediaType
import ani.dantotsu.databinding.ItemToolResultBinding
import ani.dantotsu.initActivity
import ani.dantotsu.loadImage
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.media.MediaPanes
import ani.dantotsu.navBarHeight
import ani.dantotsu.others.MaterialProgressBar
import ani.dantotsu.others.PatternBackgroundView
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.viewText
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A toolbox check over the user's AniList library: titles AniList relates to theirs that they don't
 * have on a list yet. What sets one apart from another is all here; [ToolResultsActivity] runs any.
 *
 * Each has its own ignore list ([ignorePref]), in a General pref so it syncs; entries are "id||cover||title" so [MediaExcludeBottomDialog] manages
 * them as it does the unread exclusion list.
 */
enum class LibraryCheck(
    val titleRes: Int,
    val iconRes: Int,
    /** Whose list the sources come from. */
    val sourcesFromAnime: Boolean,
    val relation: MediaRelation,
    /** The kind of title looked for; relations to anything else are ignored. */
    val targetType: MediaType,
    val ignorePref: PrefName,
    /** "Sequel to %1$s": how a finding is tied to the title it was found from. */
    val sourceRes: Int,
    val summaryRes: Int,
    val emptyRes: Int,
) {
    ANIME_SEQUELS(
        R.string.missed_anime_sequels, R.drawable.ic_round_movie_filter_24,
        sourcesFromAnime = true, MediaRelation.SEQUEL, MediaType.ANIME, PrefName.IgnoredSequels,
        R.string.missed_sequels_source, R.plurals.missed_sequels_summary, R.string.missed_sequels_none,
    ),
    MANGA_SEQUELS(
        R.string.missed_manga_sequels, R.drawable.ic_round_playlist_add_24,
        sourcesFromAnime = false, MediaRelation.SEQUEL, MediaType.MANGA, PrefName.IgnoredMangaSequels,
        R.string.missed_sequels_source, R.plurals.missed_sequels_summary, R.string.missed_sequels_none,
    ),
    ANIME_ADAPTATIONS(
        R.string.anime_adaptations, R.drawable.ic_round_movie_edit_outline_24,
        sourcesFromAnime = false, MediaRelation.ADAPTATION, MediaType.ANIME, PrefName.IgnoredAdaptations,
        R.string.anime_adaptations_source, R.plurals.anime_adaptations_summary, R.string.anime_adaptations_none,
    );

    /**
     * The titles on the list worth checking: for sequels, the ones finished (or being rewatched,
     * which means finished once) — a sequel to something still in progress isn't missed yet. For
     * adaptations, every manga and novel not dropped: an anime is worth knowing about from the
     * first chapter, but not of something the user gave up on.
     */
    fun sources(list: List<Media>): List<Media> = when (relation) {
        MediaRelation.SEQUEL -> list.filter { it.userStatus == "COMPLETED" || it.userStatus == "REPEATING" }
        else -> list.filter { it.format?.replace(' ', '_') in PRINT_FORMATS && it.userStatus != "DROPPED" }
    }

    fun ignoredIds(): Set<Int> = PrefManager.getVal<Set<String>>(ignorePref)
        .mapNotNullTo(HashSet()) { it.substringBefore("||").toIntOrNull() }

    companion object {
        private val PRINT_FORMATS = setOf("MANGA", "NOVEL", "ONE_SHOT")
        private const val SEQUELS_SPLIT_KEY = "ignored_sequels_split"

        /** Whether [splitSequelIgnores] still has to run. */
        fun sequelIgnoresNeedSplit(): Boolean =
            !PrefManager.getCustomVal(SEQUELS_SPLIT_KEY, false) &&
                PrefManager.getVal<Set<String>>(PrefName.IgnoredSequels).isNotEmpty()

        /**
         * Older builds kept the anime and manga sequel checks' ignores in one list, [PrefName.IgnoredSequels],
         * which made both cards show the same count. The entries carry no type, so AniList is asked
         * for each one's, and the manga ones move to [PrefName.IgnoredMangaSequels]. Runs once;
         * true when something moved. Left for next time if AniList doesn't answer.
         */
        suspend fun splitSequelIgnores(): Boolean = withContext(Dispatchers.IO) {
            if (!sequelIgnoresNeedSplit()) return@withContext false
            val entries = PrefManager.getVal<Set<String>>(PrefName.IgnoredSequels)
            val ids = entries.mapNotNull { it.substringBefore("||").toIntOrNull() }.distinct()
            val mangaIds = HashSet<Int>()
            for (chunk in ids.chunked(50)) {
                val query = "{ page0: Page(perPage: ${chunk.size}) { media(id_in: [${chunk.joinToString(",")}]) { id type } } }"
                val pages = runCatching {
                    Anilist.executeQuery<ani.dantotsu.connections.anilist.api.Query.BatchedPageResponse>(query, force = true)?.data
                }.getOrNull() ?: return@withContext false
                pages.values.forEach { page ->
                    page.media.orEmpty().filter { it.type == MediaType.MANGA }.mapTo(mangaIds) { it.id }
                }
            }
            val manga = entries.filterTo(HashSet()) { it.substringBefore("||").toIntOrNull() in mangaIds }
            if (manga.isNotEmpty()) {
                PrefManager.setVal(PrefName.IgnoredSequels, entries - manga)
                PrefManager.setVal(PrefName.IgnoredMangaSequels, PrefManager.getVal<Set<String>>(PrefName.IgnoredMangaSequels) + manga)
            }
            PrefManager.setCustomVal(SEQUELS_SPLIT_KEY, true)
            manga.isNotEmpty()
        }
    }
}

/**
 * What a [LibraryCheck] finds, one row each: the title, the user's title it was found from, "Add to
 * Planning" (on AniList), and "Ignore" (with undo), which keeps it out of every later run.
 *
 * The check runs here, behind the spinner, rather than on the screen it was started from: it reads
 * the whole list and every title's relations, which takes a while on a large library.
 */
class ToolResultsActivity : AppCompatActivity() {
    private lateinit var check: LibraryCheck
    private val rows = mutableStateListOf<AnilistQueries.RelatedTitle>()
    private var loading by mutableStateOf(true)
    private var failed by mutableStateOf(false)

    /** Titles being added to Planning: their button stays off until AniList answers. */
    private var planning by mutableStateOf(emptySet<Int>())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        check = intent.getStringExtra(EXTRA_CHECK)
            ?.let { name -> LibraryCheck.entries.firstOrNull { it.name == name } }
            ?: run { finish(); return }
        setPageContent { ResultsPage() }
        load()
    }

    private fun load() {
        val userId = Anilist.userid
        if (userId == null) {
            fail()
            return
        }
        lifecycleScope.launch {
            // So a manga sequel ignored on an older build isn't suggested again.
            if (check.relation == MediaRelation.SEQUEL) LibraryCheck.splitSequelIgnores()
            val found = withContext(Dispatchers.IO) {
                runCatching {
                    // Null rather than empty when AniList didn't answer, so an outage can't read as
                    // "nothing missed".
                    val list = Anilist.query.getMediaListsOrNull(check.sourcesFromAnime, userId)
                        ?.get("All") ?: return@runCatching null
                    Anilist.query.getRelatedNotOnList(
                        check.sources(list).map { it.id }, check.relation, check.targetType, check.ignoredIds(),
                    )
                }.getOrNull()
            }
            loading = false
            if (found == null) {
                fail()
                return@launch
            }
            rows.clear()
            rows += found.sortedBy { it.related.userPreferredName.lowercase() }
        }
    }

    private fun fail() {
        loading = false
        failed = true
    }

    /**
     * The settings pages' header, the count of findings, then the findings, scrolling under it;
     * held to 840dp in a wide window. With nothing to show, a message over the toolbox pattern.
     */
    @Composable
    private fun ResultsPage() {
        val colors = LocalViewColors.current
        val density = LocalDensity.current
        val empty = !loading && (failed || rows.isEmpty())
        val capped = if (MediaPanes.isTwoPane(LocalConfiguration.current)) Modifier.widthIn(max = 840.dp) else Modifier
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            if (empty) AndroidView(
                factory = { PatternBackgroundView(it).apply { setPatternIcon(R.drawable.ic_round_handyman_24) } },
                modifier = Modifier.fillMaxSize(),
            )
            Column(
                capped
                    .fillMaxSize()
                    .padding(bottom = with(density) { navBarHeight.toDp() })
                    .padding(horizontal = 16.dp),
            ) {
                Box(Modifier.padding(top = 32.dp)) {
                    HeaderButton(R.drawable.ic_round_arrow_back_ios_new_24, stringResource(R.string.back)) {
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
                Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = ViewCenter) {
                    Text(
                        stringResource(check.titleRes),
                        style = viewText(Fonts.poppinsBold, 28.sp, colors.textPrimary),
                        modifier = Modifier.weight(1f).padding(vertical = 24.dp),
                    )
                    // No padding: the flight to and from the row scales the whole view, padding and
                    // all, so a padded icon shrank to a fraction of the row's on the way back.
                    PageIcon(
                        this@ToolResultsActivity, check.iconRes,
                        Modifier.padding(start = 24.dp, end = 12.dp).size(48.dp),
                    )
                }
                // Full strength: the View page's entrance fade (shared axis) left its 0.7 alpha at 1.
                if (rows.isNotEmpty()) Text(
                    pluralStringResource(check.summaryRes, rows.size, rows.size),
                    style = viewText(Fonts.poppins, 14.sp, colors.textPrimary),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp),
                )
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                        items(rows, key = { it.related.id }) { row -> ResultRow(row, Modifier.animateItem()) }
                    }
                    if (empty) Text(
                        stringResource(if (failed) R.string.tool_results_failed else check.emptyRes),
                        style = viewText(Fonts.poppinsBold, 14.sp, colors.textPrimary),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.align(Alignment.Center).alpha(0.6f),
                    )
                    if (loading) AndroidView(
                        factory = { MaterialProgressBar(it) },
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
            }
        }
    }

    /**
     * One finding: the title, the title of the user's it was found from (which opens that one),
     * and buttons to add it to Planning or stop suggesting it. The card is the list's View.
     */
    @Composable
    private fun ResultRow(row: AnilistQueries.RelatedTitle, modifier: Modifier) {
        val busy = row.related.id in planning
        AndroidView(
            factory = {
                FrameLayout(it).also { frame ->
                    ItemToolResultBinding.inflate(LayoutInflater.from(it), frame, true)
                }
            },
            update = { frame ->
                val b = ItemToolResultBinding.bind(frame.getChildAt(0))
                bind(b, row)
                b.toolResultPlan.isEnabled = !busy
            },
            modifier = modifier.fillMaxWidth(),
        )
    }

    private fun bind(b: ItemToolResultBinding, row: AnilistQueries.RelatedTitle) {
        val media = row.related
        b.toolResultCover.loadImage(media.cover)
        b.toolResultName.text = media.userPreferredName
        b.toolResultInfo.text = listOfNotNull(
            anilistFormatLabel(media.format?.replace(' ', '_')),
            media.startDate?.year?.toString(),
            media.status?.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
        b.toolResultSource.text = getString(check.sourceRes, row.source.userPreferredName)
        b.toolResultOpen.setOnClickListener { openMedia(media) }
        b.toolResultSource.setOnClickListener { openMedia(row.source) }
        b.toolResultIgnore.setOnClickListener { ignore(row) }
        b.toolResultPlan.setOnClickListener { plan(row) }
    }

    /** Where the snackbars show: the page. */
    private val messageTarget: View get() = findViewById(android.R.id.content)

    /** Puts [row]'s title on the user's AniList Planning list, which takes it out of the results. */
    private fun plan(row: AnilistQueries.RelatedTitle) {
        val media = row.related
        planning = planning + media.id
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { Anilist.mutation.editList(media.id, status = "PLANNING") }.getOrDefault(false)
            }
            // Failed, the button comes back on.
            planning = planning - media.id
            if (ok) rows.removeAll { it.related.id == media.id }
            val message = if (ok) R.string.tool_results_planned else R.string.tool_results_plan_failed
            Snackbar.make(messageTarget, getString(message, media.userPreferredName), Snackbar.LENGTH_LONG).show()
        }
    }

    private fun openMedia(media: Media) {
        startActivity(Intent(this, MediaDetailsActivity::class.java).putExtra("mediaId", media.id))
    }

    /** Stops suggesting [row]'s title, here and in every later run; the snackbar undoes it. */
    private fun ignore(row: AnilistQueries.RelatedTitle) {
        val index = rows.indexOfFirst { it.related.id == row.related.id }
        if (index < 0) return
        val media = row.related
        val entry = "${media.id}||${media.cover.orEmpty()}||${media.userPreferredName}"
        PrefManager.setVal(check.ignorePref, PrefManager.getVal<Set<String>>(check.ignorePref) + entry)
        rows.removeAt(index)
        Snackbar.make(messageTarget, getString(R.string.tool_results_ignored, media.userPreferredName), Snackbar.LENGTH_LONG)
            .setAction(R.string.undo) {
                PrefManager.setVal(check.ignorePref, PrefManager.getVal<Set<String>>(check.ignorePref) - entry)
                rows.add(index.coerceAtMost(rows.size), row)
            }
            .show()
    }

    companion object {
        /** The [LibraryCheck] to run, by name. */
        const val EXTRA_CHECK = "check"
    }
}
