package ani.dantotsu.media

import android.os.Bundle
import android.text.format.DateUtils
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.viewText
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.core.net.toUri
import androidx.core.text.HtmlCompat
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.connections.chiaki.Chiaki
import ani.dantotsu.connections.kuroiru.Kuroiru
import ani.dantotsu.connections.mangabaka.MangaBakaApi
import ani.dantotsu.initActivity
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.compose.ListScreen
import ani.dantotsu.ui.compose.ListScreenState
import ani.dantotsu.ui.compose.ViewTheme
import ani.dantotsu.ui.compose.viewItemAnimation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.util.Locale

/**
 * News for one media — announcements, PVs, delays, print runs — from whichever provider covers its
 * type: Kuroiru for anime, MangaBaka for manga and novels. AniList carries none of this.
 *
 * Both providers are keyed by an id that isn't AniList's, so the lookup happens here rather than
 * in the info tab: opening the screen is what costs a request, not showing the button.
 */
class MediaNewsActivity : AppCompatActivity() {
    private val screen = ListScreenState()
    private val entries = mutableStateListOf<NewsEntry>()

    /** One news item, flattened from whichever provider it came from. */
    private data class NewsEntry(
        val title: String,
        val url: String,
        val source: String?,
        val timeMillis: Long?,
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        screen.title = getString(R.string.news)
        setContentView(ComposeView(this).apply {
            setContent {
                ViewTheme {
                    ListScreen(screen, onBack = { onBackPressedDispatcher.onBackPressed() }) {
                        items(entries) { entry ->
                            NewsRow(entry, Modifier.then(viewItemAnimation()))
                        }
                    }
                }
            }
        })

        val isAnime = intent.getBooleanExtra("isAnime", true)
        val malId = intent.getIntExtra("malId", -1)
        val anilistId = intent.getIntExtra("mediaId", -1).takeIf { it > 0 }
        val muSeriesId = intent.getLongExtra("muSeriesId", -1L)
        val titles = intent.getStringArrayListExtra("titles").orEmpty()
        val year = intent.getIntExtra("startYear", -1).takeIf { it > 0 }

        lifecycleScope.launch {
            val loaded =
                if (isAnime) animeNews(malId, titles, year)
                else mangaNews(anilistId, malId, muSeriesId)
            // Both providers answer newest-first, but neither documents it, and the screen
            // only makes sense in that order. Undated items sort to the end.
            entries.addAll(loaded.sortedByDescending { it.timeMillis ?: Long.MIN_VALUE })
            screen.loading = false
            if (entries.isEmpty()) screen.emptyText = getString(R.string.no_news)
        }
    }

    /** Kuroiru, keyed by MAL id — resolved from the titles when AniList has no `idMal`. */
    private suspend fun animeNews(malId: Int, titles: List<String>, year: Int?): List<NewsEntry> {
        val id = malId.takeIf { it > 0 } ?: Chiaki.resolveMalId(titles, year) ?: return emptyList()
        return Kuroiru.getNews(id).map { news ->
            NewsEntry(
                // Kuroiru sends titles HTML-escaped.
                title = HtmlCompat.fromHtml(news.title, HtmlCompat.FROM_HTML_MODE_LEGACY)
                    .toString().trim(),
                url = news.link,
                source = news.link.hostLabel(),
                timeMillis = news.time.takeIf { it > 0 }?.times(1000L),
            )
        }
    }

    /**
     * MangaBaka, keyed by its own series id, which it maps from whichever id the caller has: a
     * MangaUpdates series has no AniList or MAL id to offer, only its own.
     *
     * Unlike Kuroiru, [MangaBakaApi] leaves the dispatcher to its caller, and a long-running
     * series' feed is a thousand-odd items to decode.
     */
    private suspend fun mangaNews(anilistId: Int?, malId: Int, muSeriesId: Long): List<NewsEntry> =
        withContext(Dispatchers.IO) {
            val seriesId = muSeriesId.takeIf { it > 0 }
                ?.let { MangaBakaApi.resolveSeriesId(MangaBakaApi.Source.MANGAUPDATES, it) }
                ?: MangaBakaApi.resolveFromAnilist(anilistId, malId.takeIf { it > 0 })
                ?: return@withContext emptyList()
            MangaBakaApi.getNews(seriesId).map { news ->
                NewsEntry(
                    title = news.title.orEmpty().trim(),
                    url = news.url.orEmpty(),
                    source = news.sourceName?.uppercase(Locale.ROOT) ?: news.url?.hostLabel(),
                    timeMillis = news.publishedAt?.toEpochMillis(),
                )
            }
        }

    private fun String.hostLabel(): String? =
        runCatching { toUri().host?.removePrefix("www.") }.getOrNull()

    /** MangaBaka dates items with an ISO-8601 instant, e.g. `2026-09-06T00:00:00.000Z`. */
    private fun String.toEpochMillis(): Long? =
        runCatching { Instant.parse(this).toEpochMilli() }.getOrNull()

    /** One news item: its headline, and where and when it was published. */
    @Composable
    private fun NewsRow(entry: NewsEntry, modifier: Modifier) {
        val text = LocalViewColors.current.onBackground
        Column(
            modifier
                .fillMaxWidth()
                .clickable { openLinkInBrowser(entry.url) }
                .padding(horizontal = 8.dp, vertical = 12.dp),
        ) {
            BasicText(
                entry.title,
                style = viewText(Fonts.poppinsSemiBold, 14.sp, text),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            val published = entry.timeMillis?.let {
                DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), DateUtils.DAY_IN_MILLIS)
            }
            val meta = listOfNotNull(entry.source, published).joinToString(" • ")
            if (meta.isNotEmpty()) {
                BasicText(
                    meta,
                    Modifier.padding(top = 4.dp).alpha(0.5f),
                    style = viewText(Fonts.poppins, 12.sp, text),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
