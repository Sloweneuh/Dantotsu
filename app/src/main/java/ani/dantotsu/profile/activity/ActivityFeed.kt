package ani.dantotsu.profile.activity

import android.content.Intent
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.fragment.app.FragmentActivity
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Activity
import ani.dantotsu.databinding.ItemActivityBinding
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.navBarHeight
import ani.dantotsu.others.MaterialProgressBar
import ani.dantotsu.profile.ProfileActivity
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.ui.compose.verticalFadingEdges
import ani.dantotsu.ui.compose.viewItemAnimation
import ani.dantotsu.util.ActivityMarkdownCreator
import kotlinx.coroutines.launch

/**
 * A feed of AniList activity — the activity screen's tabs, or a user's on their profile — and its
 * state for the page that shows it ([ActivityFeedPage]).
 */
class ActivityFeed(
    private val activity: FragmentActivity,
    val type: ActivityType,
    private val userId: Int? = null,
    private val activityId: Int? = null,
) {
    enum class ActivityType { GLOBAL, USER, OTHER_USER, ONE }

    val items = mutableStateListOf<ActivityItem>()

    /** The first load, or a reload: the whole page shows a spinner. */
    var loading by mutableStateOf(true)
        private set

    /** A pull to refresh. */
    var refreshing by mutableStateOf(false)
        private set

    /** The next page, fetched when the list is scrolled to its end. */
    var loadingMore by mutableStateOf(false)
        private set

    /** Whether a load found nothing. */
    var empty by mutableStateOf(false)
        private set

    private var page = 1
    private var started = false

    /** The first load, once. */
    suspend fun start() {
        if (started) return
        started = true
        load()
    }

    /** Clears and loads from the top — used when [PrefName.HideOwnActivityFromFeed] is toggled. */
    suspend fun load() {
        loading = true
        items.clear()
        page = 1
        getList()
        empty = items.isEmpty()
        loading = false
    }

    suspend fun refresh() {
        refreshing = true
        items.clear()
        page = 1
        getList()
        refreshing = false
    }

    suspend fun loadMore() {
        if (loadingMore || loading || items.isEmpty()) return
        loadingMore = true
        getList()
        loadingMore = false
    }

    private suspend fun getList() {
        val list = when (type) {
            ActivityType.GLOBAL -> getActivities(global = true)
            ActivityType.USER -> getActivities(
                filter = true,
                excludeSelf = PrefManager.getVal(PrefName.HideOwnActivityFromFeed)
            )

            ActivityType.OTHER_USER -> getActivities(userId = userId)
            ActivityType.ONE -> getActivities(activityId = activityId)
        }
        items += list.map { ActivityItem(it, items, ::onActivityClick) }
    }

    private suspend fun getActivities(
        global: Boolean = false,
        userId: Int? = null,
        activityId: Int? = null,
        filter: Boolean = false,
        excludeSelf: Boolean = false
    ): List<Activity> {
        val exclude = if (excludeSelf) Anilist.userid else null
        val res = Anilist.query.getFeed(userId, global, page, activityId, exclude)?.data?.page?.activities
        page += 1
        return res
            ?.filter { if (Anilist.adult) true else it.media?.isAdult != true }
            ?.filterNot { it.recipient?.id != null && it.recipient.id != Anilist.userid && filter }
            ?: emptyList()
    }

    /** Whether this is the signed-in user's own feed. */
    val isOwn: Boolean get() = userId == Anilist.userid

    /** The title bar's add button: a post of one's own, or a message to this user. */
    fun writeNew() {
        val intent = Intent(activity, ActivityMarkdownCreator::class.java).apply {
            putExtra("type", if (userId == Anilist.userid) "activity" else "message")
            putExtra("userId", userId)
        }
        ContextCompat.startActivity(activity, intent, null)
    }

    private fun onActivityClick(id: Int, type: String, sharedView: View?) {
        val intent = when (type) {
            "USER" -> Intent(activity, ProfileActivity::class.java).putExtra("userId", id)
            "MEDIA" -> Intent(activity, MediaDetailsActivity::class.java).putExtra("mediaId", id)
            else -> return
        }
        val options = sharedView?.let {
            ActivityOptionsCompat.makeSceneTransitionAnimation(
                activity, it, ViewCompat.getTransitionName(it)!!
            ).toBundle()
        }
        ContextCompat.startActivity(activity, intent, options)
    }
}

/**
 * A feed's page: a spinner while it loads, the empty message over its pattern, or the posts, pulled
 * down to refresh and fetching more at their end. Another user's feed has a title bar for writing
 * to them on top.
 *
 * @param onScrolled the list moved by this many pixels (down positive).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivityFeedPage(
    feed: ActivityFeed,
    capped: Modifier,
    modifier: Modifier = Modifier,
    onScrolled: (Float) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    LaunchedEffect(feed) { feed.start() }
    if (feed.loading) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            AndroidView(factory = { MaterialProgressBar(it) })
        }
        return
    }
    val list = rememberLazyListState()
    LaunchedEffect(list) {
        snapshotFlow {
            val last = list.layoutInfo.visibleItemsInfo.lastOrNull()?.index
            last != null && last == list.layoutInfo.totalItemsCount - 1 && !list.canScrollForward
        }.collect { atEnd -> if (atEnd) feed.loadMore() }
    }
    val scrolled = remember(onScrolled) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (consumed.y != 0f) onScrolled(-consumed.y)
                return Offset.Zero
            }
        }
    }
    Column(modifier.fillMaxSize()) {
        if (feed.type == ActivityFeed.ActivityType.OTHER_USER) {
            AndroidView(
                factory = { context ->
                    FrameLayout(context).also { frame ->
                        LayoutInflater.from(context).inflate(R.layout.feed_title_bar, frame, true)
                        frame.findViewById<TextView>(R.id.titleText).setText(
                            if (feed.isOwn) R.string.create_new_activity else R.string.write_a_message
                        )
                        frame.findViewById<ImageView>(R.id.titleImage).setOnClickListener { feed.writeNew() }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .wrapContentWidth()
                    .then(capped)
                    .fillMaxWidth(),
            )
        }
        if (feed.empty) {
            AndroidView(
                factory = { context ->
                    FrameLayout(context).also {
                        LayoutInflater.from(context).inflate(R.layout.notification_empty_state, it, true)
                        it.findViewById<TextView>(R.id.emptyTextView).apply {
                            setText(R.string.nothing_here)
                            isVisible = true
                        }
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
            return@Column
        }
        val pull = rememberPullToRefreshState()
        PullToRefreshBox(
            isRefreshing = feed.refreshing,
            onRefresh = { scope.launch { feed.refresh() } },
            state = pull,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .wrapContentWidth()
                .then(capped)
                .padding(horizontal = 12.dp),
            // SwipeRefreshLayout's: a light disc with a black arrow.
            indicator = {
                PullToRefreshDefaults.Indicator(
                    state = pull,
                    isRefreshing = feed.refreshing,
                    modifier = Modifier.align(Alignment.TopCenter),
                    containerColor = Color(0xFFFAFAFA),
                    color = Color.Black,
                )
            },
        ) {
            LazyColumn(
                Modifier
                    .fillMaxSize()
                    .nestedScroll(scrolled)
                    .verticalFadingEdges(list),
                state = list,
            ) {
                items(feed.items, key = { it.key }) { item -> ActivityRow(item) }
            }
        }
        if (feed.loadingMore) {
            AndroidView(
                factory = { MaterialProgressBar(it) },
                modifier = Modifier
                    .fillMaxWidth()
                    .wrapContentWidth()
                    .padding(bottom = with(LocalDensity.current) { navBarHeight.toDp() }),
            )
        }
    }
}

@Composable
private fun LazyItemScope.ActivityRow(item: ActivityItem) {
    val holder = remember { arrayOfNulls<ItemActivityBinding>(1) }
    AndroidView(
        factory = { context ->
            // Inflated into a frame so its margins hold.
            val frame = FrameLayout(context)
            holder[0] = ItemActivityBinding.inflate(LayoutInflater.from(context), frame, true)
            frame
        },
        update = { _ ->
            val binding = holder[0] ?: return@AndroidView
            if (binding.root.getTag(R.id.activity_bound) != item.key) {
                binding.root.setTag(R.id.activity_bound, item.key)
                item.bind(binding)
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .then(viewItemAnimation()),
    )
}
