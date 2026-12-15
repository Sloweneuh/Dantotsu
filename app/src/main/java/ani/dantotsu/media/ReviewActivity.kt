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
import ani.dantotsu.connections.anilist.Anilist

/** A media's AniList reviews, a page at a time. */
class ReviewActivity : AppCompatActivity() {
    private val screen = ListScreenState()
    private val rows = mutableStateListOf<Item<*>>()
    var mediaId = 0
    private var currentPage: Int = 1
    private var hasNextPage: Boolean = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        mediaId = intent.getIntExtra("mediaId", -1)
        if (mediaId == -1) {
            finish()
            return
        }
        screen.title = getString(R.string.reviews)
        setContentView(ComposeView(this).apply {
            setContent { ViewTheme { Screen() } }
        })

        lifecycleScope.launch(Dispatchers.IO) {
            val response = Anilist.query.getReviews(mediaId)?.data?.page
            withContext(Dispatchers.Main) {
                screen.loading = false
                currentPage = response?.pageInfo?.currentPage ?: 1
                hasNextPage = response?.pageInfo?.hasNextPage ?: false
                response?.reviews?.let { reviews -> rows += reviews.map { ReviewAdapter(it) } }
                if (rows.isEmpty()) screen.emptyText = getString(R.string.no_reviews)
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
        lifecycleScope.launch(Dispatchers.IO) {
            val response = Anilist.query.getReviews(mediaId, ++currentPage)
            currentPage = response?.data?.page?.pageInfo?.currentPage ?: 1
            hasNextPage = response?.data?.page?.pageInfo?.hasNextPage ?: false
            withContext(Dispatchers.Main) {
                response?.data?.page?.reviews?.let { reviews -> rows += reviews.map { ReviewAdapter(it) } }
                screen.loadingMore = false
            }
        }
    }
}
