package ani.dantotsu.profile.notification

import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.isVisible
import androidx.fragment.app.FragmentActivity
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Notification
import ani.dantotsu.databinding.ItemNotificationBinding
import ani.dantotsu.notifications.NotificationReadState
import ani.dantotsu.notifications.comment.CommentStore
import ani.dantotsu.notifications.subscription.SubscriptionStore
import ani.dantotsu.notifications.unread.UnreadChapterStore
import ani.dantotsu.others.MaterialProgressBar
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.ui.compose.verticalFadingEdges
import ani.dantotsu.ui.compose.viewItemAnimation
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

/**
 * One tab of the notification screen: what it lists, how it fetches more, and its state for the
 * page that shows it ([NotificationTabPage]).
 */
class NotificationTab(
    private val activity: FragmentActivity,
    val type: Type,
    /** The one notification to show, for [Type.ONE]. */
    private val id: Int = -1,
    /** Whether the screen's "show all" is on; otherwise only unread notifications are listed. */
    private val showAll: () -> Boolean,
    private val onClick: (Int, Int?, ClickType, View?) -> Unit,
) {
    enum class ClickType { USER, MEDIA, ACTIVITY, COMMENT, UNDEFINED }
    enum class Type { MEDIA, USER, SUBSCRIPTION, UNREAD_CHAPTER, COMMENT, ONE }

    val items = mutableStateListOf<NotificationItem>()

    /** The first load, or a reload: the whole page shows a spinner. */
    var loading by mutableStateOf(true)
        private set

    /** A pull to refresh. */
    var refreshing by mutableStateOf(false)
        private set

    /** The next page, fetched when the list is scrolled to its end. */
    var loadingMore by mutableStateOf(false)
        private set

    /** The empty message, once a load has found nothing; null while there is something, or loading. */
    var emptyText by mutableStateOf<String?>(null)
        private set

    private var currentPage = 1
    private var hasNextPage = false

    /** Smallest id on the last AniList page fetched, before the tab's own filter. */
    private var lastPageMinId: Int? = null

    /** Unread-only unless the screen's "show all" is on; a single deep-linked one always shows. */
    private fun unreadOnly(): Boolean = type != Type.ONE && !showAll()

    /** The "show all" the list was last loaded for; a page shown again keeps what it has. */
    private var loadedFor: Boolean? = null

    /** Loads the list for [all], unless it already holds that. */
    suspend fun loadFor(all: Boolean) {
        if (loadedFor == all) return
        loadedFor = all
        load()
    }

    private suspend fun load() {
        loading = true
        reload()
        loading = false
    }

    suspend fun refresh() {
        refreshing = true
        reload()
        refreshing = false
    }

    suspend fun loadMore() {
        if (!hasNextPage || loadingMore || items.isEmpty()) return
        loadingMore = true
        getList()
        loadingMore = false
    }

    /**
     * Marks this tab's notifications read — every stored one, not just the pages loaded. An
     * unread-only list empties; a "show all" list restyles its cards in place.
     */
    fun markAllRead() {
        val prefix = when (type) {
            Type.USER -> NotificationReadState.PREFIX_ANILIST_USER
            Type.MEDIA -> NotificationReadState.PREFIX_ANILIST_MEDIA
            Type.SUBSCRIPTION -> NotificationReadState.PREFIX_SUBSCRIPTION
            Type.UNREAD_CHAPTER -> NotificationReadState.PREFIX_CHAPTER
            Type.COMMENT -> NotificationReadState.PREFIX_COMMENT
            Type.ONE -> return
        }
        NotificationReadState.markAllRead(prefix)
        if (unreadOnly()) {
            items.clear()
            updateEmptyView()
        } else {
            items.forEach { it.setRead() }
        }
    }

    /**
     * Drops cards read since the list was last in front. A tapped card is only restyled at the
     * time — pulling it out mid-transition would break the shared-element animation into the
     * page it opens — so an unread-only list sheds it here, once the user is back.
     */
    fun pruneRead() {
        if (!unreadOnly() || loading) return
        val read = items.filterNot { it.isUnread }
        if (read.isEmpty()) return
        items.removeAll(read)
        updateEmptyView()
    }

    private fun updateEmptyView() {
        emptyText = if (items.isNotEmpty()) null else activity.getString(
            if (unreadOnly()) R.string.no_unread_notifications else R.string.nothing_here
        )
    }

    private suspend fun reload() {
        items.clear()
        currentPage = 1
        hasNextPage = false
        emptyText = null
        getList()
    }

    private suspend fun getList() {
        val unreadOnly = unreadOnly()
        val isAnilist = type == Type.USER || type == Type.MEDIA
        // Unread AniList notifications are the newest, so in unread-only mode pages are pulled
        // until the oldest unread id has been passed — the list may otherwise be too short to
        // scroll, and scrolling to the end is what fetches the next page.
        val oldestUnread = NotificationReadState.oldestUnreadAnilistId()
        var pagesLoaded = 0
        do {
            val list = when (type) {
                Type.ONE -> getNotificationsFiltered(false) { it.id == id }
                // Only the User tab resets AniList's own unread count: it fetches the unfiltered
                // page, which is the one that count lines up with.
                Type.MEDIA -> getNotificationsFiltered(reset = false, type = true) { it.media != null }
                Type.USER -> getNotificationsFiltered { it.media == null }
                Type.SUBSCRIPTION -> getSubscriptions()
                Type.UNREAD_CHAPTER -> getUnreadChapters()
                Type.COMMENT -> getComments()
            }
            items += list.mapNotNull { notification ->
                val key = NotificationReadState.keyOf(notification)
                val unread = NotificationReadState.isUnread(key)
                if (unreadOnly && !unread) null
                else NotificationItem(
                    notification, type, items, onClick, key, unread, unreadOnly, ::updateEmptyView
                )
            }
            pagesLoaded++

            if (unreadOnly && isAnilist) {
                val pageMin = lastPageMinId
                val pastOldestUnread =
                    oldestUnread == null || pageMin == null || pageMin <= oldestUnread
                if (pastOldestUnread) hasNextPage = false
            }
        } while (unreadOnly && isAnilist && hasNextPage && pagesLoaded < MAX_AUTO_PAGES)

        updateEmptyView()
    }

    private suspend fun getNotificationsFiltered(
        reset: Boolean = true,
        type: Boolean? = null,
        filter: (Notification) -> Boolean
    ): List<Notification> {
        val userId =
            Anilist.userid ?: PrefManager.getVal<String>(PrefName.AnilistUserId).toIntOrNull() ?: 0
        val res = Anilist.query.getNotifications(userId, currentPage, reset, type)?.data?.page
        currentPage = res?.pageInfo?.currentPage?.plus(1) ?: 1
        hasNextPage = res?.pageInfo?.hasNextPage ?: false
        lastPageMinId = res?.notifications?.minOfOrNull { it.id }
        return res?.notifications?.filter(filter) ?: listOf()
    }

    private fun getSubscriptions(): List<Notification> {
        val list = PrefManager.getNullableVal<List<SubscriptionStore>>(
            PrefName.SubscriptionNotificationStore,
            null
        ) ?: listOf()

        return list
            .sortedByDescending { (it.time / 1000L).toInt() }
            .filter { it.image != null } // to remove old data
            .map {
                Notification(
                    it.type,
                    System.currentTimeMillis().toInt(),
                    commentId = it.mediaId,
                    mediaId = it.mediaId,
                    notificationType = it.type,
                    context = it.title + ": " + it.content,
                    createdAt = (it.time / 1000L).toInt(),
                    image = it.image,
                    banner = it.banner ?: it.image,
                    readKey = NotificationReadState.keyOf(it)
                )
            }
    }

    private fun getComments(): List<Notification> {
        val list = PrefManager.getNullableVal<List<CommentStore>>(
            PrefName.CommentNotificationStore,
            null
        ) ?: listOf()
        return list
            .sortedByDescending { (it.time / 1000L).toInt() }
            .map {
                Notification(
                    it.type.toString(),
                    System.currentTimeMillis().toInt(),
                    commentId = it.commentId,
                    notificationType = it.type.toString(),
                    mediaId = it.mediaId,
                    context = it.title + "\n" + it.content,
                    createdAt = (it.time / 1000L).toInt(),
                    readKey = NotificationReadState.keyOf(it)
                )
            }
    }

    private fun getUnreadChapters(): List<Notification> {
        val list = PrefManager.getNullableVal<List<UnreadChapterStore>>(
            PrefName.UnreadChapterNotificationStore,
            null
        ) ?: listOf()
        // One per series, its highest chapter: each check posts its own notification for a new
        // chapter, and the same series can reach the list from AniList, MangaUpdates and Comick —
        // under the AniList id, or the MangaUpdates key, which the reading list maps back.
        val muByKey = ani.dantotsu.widgets.MuListCache.load(activity)
            .associate { ani.dantotsu.connections.mangaupdates.muMediaKey(it.id) to it.id }
        val keys = ani.dantotsu.notifications.unread.UnreadDedup.Keys()
        val newestFirst = list
            .sortedByDescending { (it.time / 1000L).toInt() }
            .filter { it.image != null } // Remove old/invalid data
        return ani.dantotsu.notifications.unread.UnreadDedup.keepHighest(
            newestFirst,
            key = { "${it.type}|" + (muByKey[it.mediaId]?.let(keys::mu) ?: keys.anilist(it.mediaId)) },
            latest = { it.lastChapter },
            // A part of the same chapter (Comick's 37.1) beats another check's whole 37.
            exact = { n ->
                n.lastChapterExact?.toDoubleOrNull()?.takeIf { kotlin.math.floor(it).toInt() == n.lastChapter }
                    ?: n.lastChapter.toDouble()
            },
        )
            .map {
                // Format with HTML for better styling - each on separate line
                val title = "<b>${it.mediaName}</b>"
                val unit = if (it.type == "UnreadEpisode") "Episode" else "Chapter"
                val pending = if (it.type == "UnreadEpisode") "unwatched" else "unread"
                val number = it.lastChapterExact ?: it.lastChapter.toString()
                val chapter = if (it.unreadCount <= 1) {
                    "$unit $number"
                } else {
                    "$unit $number <i>(${it.unreadCount} $pending)</i>"
                }
                val source = if (it.type == "UnreadEpisode" && !it.language.isNullOrBlank()) {
                    "<small>${ani.dantotsu.connections.malsync.LanguageMapper.displayWithType(it.language)}</small>"
                } else if (it.source.isNotBlank()) {
                    "<small>Source: ${it.source}</small>"
                } else ""

                // Use <br/> for HTML line breaks to ensure separation
                val content = if (source.isNotEmpty()) {
                    "$title<br/>$chapter<br/>$source"
                } else {
                    "$title<br/>$chapter"
                }

                Notification(
                    it.type,
                    System.currentTimeMillis().toInt(),
                    commentId = it.mediaId,
                    mediaId = it.mediaId,
                    notificationType = it.type,
                    context = content,
                    createdAt = (it.time / 1000L).toInt(),
                    image = it.image,
                    banner = it.banner ?: it.image,
                    readKey = NotificationReadState.keyOf(it),
                    link = it.link,
                )
            }
    }

    private companion object {
        /** Bound on the pages fetched back-to-back to fill an unread-only AniList tab. */
        const val MAX_AUTO_PAGES = 4
    }
}

/**
 * A tab's page: a spinner while it loads, the empty message over its pattern, or the cards, pulled
 * down to refresh and fetching more at their end.
 *
 * @param showAll read so the page loads again when "show all" is switched.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationTabPage(tab: NotificationTab, showAll: Boolean, capped: Modifier) {
    val scope = rememberCoroutineScope()
    LaunchedEffect(showAll) { tab.loadFor(showAll) }
    if (tab.loading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            AndroidView(factory = { MaterialProgressBar(it) })
        }
        return
    }
    val empty = tab.emptyText
    if (empty != null && tab.items.isEmpty()) {
        AndroidView(
            factory = { context ->
                FrameLayout(context).also {
                    LayoutInflater.from(context).inflate(R.layout.notification_empty_state, it, true)
                }
            },
            update = { it.findViewById<TextView>(R.id.emptyTextView).apply { text = empty; isVisible = true } },
            modifier = Modifier.fillMaxSize(),
        )
        return
    }
    val list = rememberLazyListState()
    // The next page once the end of the list is in view and it can go no further.
    LaunchedEffect(list) {
        snapshotFlow {
            val last = list.layoutInfo.visibleItemsInfo.lastOrNull()?.index
            last != null && last == list.layoutInfo.totalItemsCount - 1 && !list.canScrollForward
        }.collect { atEnd -> if (atEnd) tab.loadMore() }
    }
    Column(Modifier.fillMaxSize()) {
        val pull = rememberPullToRefreshState()
        PullToRefreshBox(
            isRefreshing = tab.refreshing,
            onRefresh = { scope.launch { tab.refresh() } },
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
                    isRefreshing = tab.refreshing,
                    modifier = Modifier.align(Alignment.TopCenter),
                    containerColor = Color(0xFFFAFAFA),
                    color = Color.Black,
                )
            },
        ) {
            LazyColumn(
                Modifier
                    .fillMaxSize()
                    .verticalFadingEdges(list),
                state = list,
            ) {
                items(tab.items, key = { it.key }) { item -> NotificationRow(item) }
            }
        }
        if (tab.loadingMore) {
            AndroidView(
                factory = { MaterialProgressBar(it) },
                modifier = Modifier
                    .fillMaxWidth()
                    .wrapContentWidth(),
            )
        }
    }
}

/**
 * A card, swiped as ItemTouchHelper swiped it: past [NotificationSwipe.THRESHOLD] of the row's
 * width (or flung), it carries on off the edge and the action runs; short of it, it comes back.
 */
@Composable
private fun LazyItemScope.NotificationRow(item: NotificationItem) {
    val scope = rememberCoroutineScope()
    val holder = remember { arrayOfNulls<ItemNotificationBinding>(1) }
    val offset = remember { Animatable(0f) }
    AndroidView(
        factory = { context ->
            // Inflated into a frame so its margins hold.
            val frame = FrameLayout(context)
            holder[0] = ItemNotificationBinding.inflate(LayoutInflater.from(context), frame, true)
            frame
        },
        update = { _ ->
            val binding = holder[0] ?: return@AndroidView
            val version = item.version
            val bound = binding.root.getTag(R.id.notification_bound)
            if (bound != item.key to version) {
                binding.root.setTag(R.id.notification_bound, item.key to version)
                item.bind(binding)
            }
            item.bindReadState()
        },
        modifier = Modifier
            .fillMaxWidth()
            .then(viewItemAnimation())
            .pointerInput(item) {
                val width = size.width.toFloat()
                val threshold = width * NotificationSwipe.THRESHOLD
                fun draw(dx: Float, armable: Boolean) {
                    holder[0]?.let {
                        NotificationSwipe.showSwipe(it, dx, item.isUnread, if (armable) threshold else 0f)
                    }
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var dx = 0f
                    fun allowed(x: Float) = if (x < 0f && !item.canDelete) 0f else x
                    val tracker = VelocityTracker()
                    tracker.addPosition(down.uptimeMillis, down.position)
                    val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                        if (allowed(over) != 0f) {
                            change.consume()
                            dx = allowed(over)
                        }
                    } ?: return@awaitEachGesture
                    scope.launch { offset.snapTo(dx) }
                    draw(dx, true)
                    val completed = horizontalDrag(start.id) { change ->
                        dx = allowed(dx + change.positionChange().x)
                        tracker.addPosition(change.uptimeMillis, change.position)
                        change.consume()
                        draw(dx, true)
                    }
                    val velocity = tracker.calculateVelocity().x
                    // ItemTouchHelper's swipe escape velocity: a flick past it counts.
                    val flung = completed && abs(velocity) >= 120.dp.toPx() &&
                        sign(velocity) == sign(dx) && allowed(velocity) != 0f
                    val through = completed && dx != 0f && (abs(dx) >= threshold || flung)
                    scope.launch {
                        offset.snapTo(dx)
                        if (!through) {
                            offset.animateTo(0f, tween(250)) { draw(value, false) }
                            draw(0f, false)
                            return@launch
                        }
                        val end = sign(dx) * width
                        offset.animateTo(end, tween(250)) { draw(value, true) }
                        val stays = if (end > 0) item.onSwipedRead() else item.onSwipedDelete()
                        val binding = holder[0]
                        if (stays && binding != null) NotificationSwipe.slideBack(binding, end) { item.isUnread }
                        offset.snapTo(0f)
                    }
                }
            },
    )
}
