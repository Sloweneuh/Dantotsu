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
import ani.dantotsu.initActivity
import ani.dantotsu.others.MalScraper
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.compose.GroupieRow
import ani.dantotsu.ui.compose.ListScreen
import ani.dantotsu.ui.compose.ListScreenState
import ani.dantotsu.ui.compose.ViewTheme
import ani.dantotsu.ui.compose.viewItemAnimation
import com.xwray.groupie.Item
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A media's MyAnimeList reviews, scraped a page at a time. */
class MALReviewActivity : AppCompatActivity() {
    private val screen = ListScreenState()
    private val rows = mutableStateListOf<Item<*>>()
    private var malId = 0
    private var isAnime = true
    private var currentPage = 1
    private var hasNextPage = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        malId = intent.getIntExtra("malId", -1)
        isAnime = intent.getBooleanExtra("isAnime", true)
        if (malId == -1) {
            finish()
            return
        }
        screen.title = getString(R.string.reviews)
        setContentView(ComposeView(this).apply {
            setContent { ViewTheme { Screen() } }
        })

        lifecycleScope.launch(Dispatchers.IO) {
            val response = if (isAnime) MalScraper.getAnimeReviews(malId) else MalScraper.getMangaReviews(malId)
            withContext(Dispatchers.Main) {
                screen.loading = false
                response?.reviews?.let { reviews ->
                    hasNextPage = response.hasNextPage
                    rows += reviews.map { MALReviewAdapter(it) }
                }
            }
        }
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
        if (!hasNextPage || screen.loadingMore || rows.isEmpty()) return
        screen.loadingMore = true
        val page = ++currentPage
        lifecycleScope.launch(Dispatchers.IO) {
            val response = if (isAnime) MalScraper.getAnimeReviews(malId, page) else MalScraper.getMangaReviews(malId, page)
            withContext(Dispatchers.Main) {
                hasNextPage = response?.hasNextPage == true
                response?.reviews?.let { reviews -> rows += reviews.map { MALReviewAdapter(it) } }
                screen.loadingMore = false
            }
        }
    }
}
