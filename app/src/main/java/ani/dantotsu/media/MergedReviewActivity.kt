package ani.dantotsu.media

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.comick.ComickApi
import ani.dantotsu.connections.comick.toComickReview
import ani.dantotsu.initActivity
import ani.dantotsu.others.MalScraper
import ani.dantotsu.others.getSerialized
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.tryWithSuspend
import ani.dantotsu.ui.compose.GroupieRow
import ani.dantotsu.ui.compose.ListScreen
import ani.dantotsu.ui.compose.ListScreenState
import ani.dantotsu.ui.compose.ViewTheme
import ani.dantotsu.ui.compose.viewItemAnimation
import com.xwray.groupie.Group
import com.xwray.groupie.Item
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import java.io.Serializable

/**
 * What a source hands a custom tab so its arrow can open a page of several sources' items together.
 *
 * Deliberately not sealed: its implementations live in other files (StackFeed), and Kotlin's
 * incremental compiler intermittently rejected that as "extending sealed classes from a different
 * module" — a failure only a clean rebuild cleared. Nothing switches over it exhaustively.
 */
interface MergedFeed

/** Where one source's reviews come from, for a page that shows several sources' together. */
sealed class ReviewFeed : MergedFeed, Serializable {
    /** One page of cards, and whether there are more. */
    abstract suspend fun load(page: Int): Pair<List<Group>, Boolean>

    data class AniList(val mediaId: Int) : ReviewFeed() {
        override suspend fun load(page: Int): Pair<List<Group>, Boolean> {
            val result = Anilist.query.getReviews(mediaId, page)?.data?.page
            return result?.reviews.orEmpty().map { ReviewAdapter(it) } to (result?.pageInfo?.hasNextPage == true)
        }
    }

    data class Mal(val malId: Int, val isAnime: Boolean) : ReviewFeed() {
        override suspend fun load(page: Int): Pair<List<Group>, Boolean> {
            val result = if (isAnime) MalScraper.getAnimeReviews(malId, page) else MalScraper.getMangaReviews(malId, page)
            return result?.reviews.orEmpty().map { MALReviewAdapter(it) } to (result?.hasNextPage == true)
        }
    }

    /** Comick sends its reviews along with the title, so there is only ever the one page. */
    data class Comick(val slug: String, val mediaType: String) : ReviewFeed() {
        override suspend fun load(page: Int): Pair<List<Group>, Boolean> {
            val reviews = ComickApi.getComicDetails(slug, mediaType = mediaType)?.comic?.reviews.orEmpty()
            return reviews.mapNotNull { raw ->
                try {
                    ComickReviewAdapter(raw.toComickReview())
                } catch (_: Exception) {
                    null
                }
            } to false
        }
    }
}

/**
 * The reviews of every source a custom tab merges. Each scroll to the end takes the next page from
 * all of them, so one with hundreds of reviews doesn't bury the others.
 */
class MergedReviewActivity : AppCompatActivity() {
    private val screen = ListScreenState()
    private val rows = mutableStateListOf<Item<*>>()
    private var feeds: List<ReviewFeed> = emptyList()
    private var page = 1
    private var loading = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        feeds = intent.getSerialized<ArrayList<ReviewFeed>>(EXTRA_FEEDS).orEmpty()
        if (feeds.isEmpty()) {
            finish()
            return
        }
        screen.title = getString(R.string.reviews)
        setContentView(ComposeView(this).apply {
            setContent { ViewTheme { Screen() } }
        })
        loadMore()
    }

    @Composable
    private fun Screen() {
        ListScreen(
            screen,
            onBack = { onBackPressedDispatcher.onBackPressed() },
            onEndReached = ::loadMore,
        ) {
            items(rows) { GroupieRow(it, Modifier.then(viewItemAnimation())) }
        }
    }

    private fun loadMore() {
        if (loading || feeds.isEmpty()) return
        loading = true
        val first = page == 1
        if (!first) screen.loadingMore = true
        val current = feeds
        lifecycleScope.launch {
            val pages = current.map { feed ->
                async(Dispatchers.IO) { tryWithSuspend(snackbar = false) { feed.load(page) } }
            }.awaitAll()
            // Source order within a page, as on the tab.
            rows += pages.flatMap { it?.first.orEmpty() }.filterIsInstance<Item<*>>()
            feeds = current.filterIndexed { index, _ -> pages[index]?.second == true }
            page++
            loading = false
            screen.loading = false
            screen.loadingMore = false
            if (first && rows.isEmpty()) screen.emptyText = getString(R.string.no_reviews)
        }
    }

    companion object {
        const val EXTRA_FEEDS = "feeds"
    }
}
