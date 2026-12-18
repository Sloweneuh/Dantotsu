package ani.dantotsu.profile.notification

import android.os.Build
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.style.StyleSpan
import android.widget.ImageView
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import ani.dantotsu.ui.compose.CoverImage
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.ViewCenterVertically
import ani.dantotsu.ui.compose.popIn
import ani.dantotsu.ui.compose.themeColor
import ani.dantotsu.ui.compose.toAnnotatedString
import ani.dantotsu.ui.compose.viewText
import kotlin.math.abs
import android.text.Html
import android.view.View
import ani.dantotsu.R
import ani.dantotsu.blurImage
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Notification
import ani.dantotsu.connections.anilist.api.NotificationType
import ani.dantotsu.getAppString
import ani.dantotsu.loadImage
import ani.dantotsu.notifications.NotificationReadState
import ani.dantotsu.notifications.comment.CommentStore
import ani.dantotsu.notifications.subscription.SubscriptionStore
import ani.dantotsu.notifications.unread.UnreadChapterStore
import ani.dantotsu.profile.activity.ActivityItemBuilder
import ani.dantotsu.profile.notification.NotificationTab.Type.COMMENT
import ani.dantotsu.profile.notification.NotificationTab.Type.SUBSCRIPTION
import ani.dantotsu.profile.notification.NotificationTab.Type.UNREAD_CHAPTER
import ani.dantotsu.snackString
import ani.dantotsu.util.AppScope
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * One notification card, drawn by [Card] as the item_notification layout drew it, in a row of a tab's list
 * ([NotificationTab]). [unread] and [version] are Compose state, so the row restyles or rebinds
 * itself when they change.
 */
class NotificationItem(
    private val notification: Notification,
    val type: NotificationTab.Type,
    /** The tab's list, which this card takes itself out of and puts itself back into. */
    private val parentList: MutableList<NotificationItem>,
    val clickCallback: (Int, Int?, NotificationTab.ClickType, View?) -> Unit,
    /** [NotificationReadState] key; what tapping the card marks read. */
    private val readKey: String,
    initiallyUnread: Boolean,
    /** Whether this tab is filtered to unread-only, i.e. AniList/NotificationActivity's "show all" is off. */
    private val unreadOnly: Boolean,
    /** Run after this card removes itself from [parentList], so the empty-state text can refresh. */
    private val onListChanged: () -> Unit,
) {
    /** Keeps the card's row when it leaves the list and comes back (an undone swipe). */
    val key = nextKey++

    private var unread by mutableStateOf(initiallyUnread)
    val isUnread: Boolean get() = unread

    /** Bumped when the card needs binding again from scratch (a follow request answered). */
    var version by mutableIntStateOf(0)
        private set

    /**
     * Restyles the card as read. The card stays put rather than vanishing from an unread-only
     * list under the user's finger; the next reload drops it. The stored state is the caller's
     * to update: one tap marks its own key, "mark all as read" clears the tab in one go.
     */
    fun setRead() {
        if (!unread) return
        unread = false
    }

    /** The reverse of [setRead], for a swipe on a card that was already read. */
    private fun setUnread() {
        if (unread) return
        unread = true
    }

    /**
     * Every tap target on the card goes through here: opening what a notification is about is
     * what counts as reading it.
     */
    private fun open(id: Int, optional: Int?, clickType: NotificationTab.ClickType, sharedView: View?) {
        if (unread) {
            NotificationReadState.markRead(readKey)
            setRead()
        }
        clickCallback(id, optional, clickType, sharedView)
    }

    /** Whether a left swipe can delete this card: only notifications kept in a local store can be. */
    val canDelete: Boolean
        get() = type == COMMENT || type == SUBSCRIPTION || type == UNREAD_CHAPTER

    /**
     * A right swipe: marks the notification read, or unread again if it already was. Marking read
     * is what clears an unread-only tab, as "mark all as read" does, so the card leaves it;
     * anywhere else it slides back restyled. The snackbar's Undo reverses either.
     *
     * @return whether the card stays in the list.
     */
    fun onSwipedRead(): Boolean {
        val position = parentList.indexOf(this)
        if (unread) {
            NotificationReadState.markRead(readKey)
            if (unreadOnly) {
                unread = false
                leaveList()
            } else {
                setRead()
            }
            offerUndo(R.string.notification_marked_read) {
                NotificationReadState.markUnread(readKey)
                if (unreadOnly) {
                    unread = true
                    returnToList(position)
                } else {
                    setUnread()
                }
            }
            return !unreadOnly
        }
        NotificationReadState.markUnread(readKey)
        setUnread()
        offerUndo(R.string.notification_marked_unread) {
            NotificationReadState.markRead(readKey)
            setRead()
        }
        return true
    }

    /**
     * A left swipe, only offered when [canDelete]: drops it from its store, with an Undo.
     *
     * @return whether the card stays in the list.
     */
    fun onSwipedDelete(): Boolean {
        val position = parentList.indexOf(this)
        val wasUnread = unread
        val restore = when (type) {
            COMMENT -> removeStored<CommentStore>(PrefName.CommentNotificationStore) {
                it.commentId == notification.commentId
            }
            SUBSCRIPTION -> removeStored<SubscriptionStore>(PrefName.SubscriptionNotificationStore) {
                (it.time / 1000L).toInt() == notification.createdAt
            }
            UNREAD_CHAPTER -> removeStored<UnreadChapterStore>(PrefName.UnreadChapterNotificationStore) {
                (it.time / 1000L).toInt() == notification.createdAt
            }
            else -> return true
        }
        NotificationReadState.markRead(readKey)
        leaveList()
        offerUndo(R.string.notification_deleted) {
            restore()
            if (wasUnread) NotificationReadState.markUnread(readKey)
            returnToList(position)
        }
        return false
    }

    /** Removes the entries [matches] picks from [pref]'s store; the returned function puts them back. */
    private fun <T> removeStored(pref: PrefName, matches: (T) -> Boolean): () -> Unit {
        val stored = PrefManager.getNullableVal<List<T>>(pref, null) ?: listOf()
        val removed = stored.filter(matches)
        PrefManager.setVal(pref, stored.filterNot(matches))
        return {
            val now = PrefManager.getNullableVal<List<T>>(pref, null) ?: listOf()
            PrefManager.setVal(pref, now + removed)
        }
    }

    private fun leaveList() {
        parentList.remove(this)
        onListChanged()
    }

    private fun returnToList(position: Int) {
        parentList.add(position.coerceIn(0, parentList.size), this)
        onListChanged()
    }

    private fun offerUndo(messageRes: Int, undo: () -> Unit) {
        ani.dantotsu.util.InAppMessages.post(
            getAppString(messageRes),
            long = true,
            actionRes = R.string.undo,
            onAction = undo,
        )
    }

    /** Whether this card's follow request has been answered, so the card no longer offers it. */
    private var requestAnswered by mutableStateOf(false)

    /** A follow request's answer in flight: its buttons wait. */
    private var answering by mutableStateOf(false)

    /** What a card shows and what its two tap targets (banner, avatar) open. */
    private class Look(
        /** A person's avatar at the start instead of a media cover, with a shorter banner. */
        val user: Boolean = false,
        val avatar: String? = null,
        /** Dantotsu's own round logo for the avatar (comment notifications). */
        val appAvatar: Boolean = false,
        val cover: String? = null,
        /** Shown in the cover's place when there is no [cover] image. */
        @DrawableRes val coverPlaceholder: Int? = null,
        val coverShown: Boolean = true,
        /** Whether the banner was loaded at all; [banner] null then shows the plain gradient. */
        val bannerLoaded: Boolean = true,
        val banner: String? = null,
        val onBanner: ((View?) -> Unit)? = null,
        val onAvatar: (() -> Unit)? = null,
        /** The user a pending follow request is from, offered Accept and Decline. */
        val requestFrom: Int? = null,
    )

    private fun look(): Look {
        val type = NotificationType.of(notification.notificationType) ?: return Look(coverShown = false, bannerLoaded = false)
        val n = notification
        val userBanner = n.user?.bannerImage ?: n.user?.avatar?.medium
        fun openUser(id: Int?) = { open(id ?: 0, null, NotificationTab.ClickType.USER, null) }
        fun personCard(onBanner: () -> Unit) = Look(
            user = true,
            avatar = n.user?.avatar?.large,
            banner = userBanner,
            onAvatar = openUser(n.user?.id),
            onBanner = { onBanner() },
        )
        fun mediaCard(id: Int?) = Look(
            cover = n.media?.coverImage?.large,
            banner = n.media?.bannerImage ?: n.media?.coverImage?.large,
            onBanner = { cover -> open(id ?: 0, null, NotificationTab.ClickType.MEDIA, cover) },
        )
        val openActivity = { open(n.activityId ?: 0, null, NotificationTab.ClickType.ACTIVITY, null) }
        return when (type) {
            NotificationType.ACTIVITY_MESSAGE, NotificationType.ACTIVITY_REPLY, NotificationType.ACTIVITY_MENTION,
            NotificationType.ACTIVITY_LIKE, NotificationType.ACTIVITY_REPLY_LIKE,
            NotificationType.ACTIVITY_REPLY_SUBSCRIBED -> personCard(openActivity)

            NotificationType.THREAD_COMMENT_MENTION, NotificationType.THREAD_SUBSCRIBED,
            NotificationType.THREAD_COMMENT_REPLY, NotificationType.THREAD_LIKE,
            NotificationType.THREAD_COMMENT_LIKE -> personCard(openUser(n.user?.id))

            NotificationType.FOLLOWING -> personCard(openUser(n.userId))

            NotificationType.FOLLOW_REQUEST, NotificationType.FOLLOW_REQUEST_ACCEPTED -> {
                // About a person: both tap targets open their profile.
                val userId = n.user?.id ?: n.userId
                personCard(openUser(userId)).let {
                    val pending = type == NotificationType.FOLLOW_REQUEST && n.pending == true && !requestAnswered
                    if (!pending || userId == null) it
                    else Look(it.user, it.avatar, it.appAvatar, banner = it.banner, onBanner = it.onBanner,
                        onAvatar = openUser(userId), requestFrom = userId)
                }
            }

            NotificationType.AIRING, NotificationType.RELATED_MEDIA_ADDITION,
            NotificationType.MEDIA_DATA_CHANGE, NotificationType.MEDIA_MERGE -> mediaCard(n.media?.id)

            NotificationType.MEDIA_DELETION -> Look(coverShown = false, bannerLoaded = false)

            NotificationType.UNREAD_CHAPTER, NotificationType.UnreadChapter, NotificationType.UnreadEpisode -> Look(
                cover = n.image,
                // A placeholder that matches what this is about when there's no cover: a book for
                // a manga chapter, a clapperboard for an anime episode.
                coverPlaceholder = if (type == NotificationType.UnreadEpisode) R.drawable.ic_round_movie_filter_24
                else R.drawable.ic_round_import_contacts_24,
                banner = n.banner ?: n.image,
                onBanner = { cover ->
                    // A Comick title matched since this was stored opens as what it's matched to.
                    val link = n.link?.let { ani.dantotsu.connections.comick.ComickMatches.trackerLinkFor(it) ?: it }
                    if (link != null && ani.dantotsu.openLinkInApp(link)) {
                        if (unread) {
                            NotificationReadState.markRead(readKey)
                            setRead()
                        }
                    } else {
                        open(n.mediaId ?: 0, null, NotificationTab.ClickType.MEDIA, cover)
                    }
                },
            )

            NotificationType.COMMENT_REPLY, NotificationType.COMMENT_WARNING -> Look(
                user = true,
                appAvatar = true,
                banner = userBanner,
                onBanner = if (n.commentId != null && n.mediaId != null) {
                    { cover -> open(n.mediaId, n.commentId, NotificationTab.ClickType.COMMENT, cover) }
                } else null,
            )

            NotificationType.DANTOTSU_UPDATE -> Look(user = true, avatar = n.user?.avatar?.large, banner = userBanner)

            NotificationType.SUBSCRIPTION -> Look(
                cover = n.image,
                banner = n.banner,
                onBanner = { cover -> open(n.mediaId ?: 0, null, NotificationTab.ClickType.MEDIA, cover) },
            )
        }
    }

    /** The card text, its HTML (chapter entries use bold, small and line breaks) rendered. */
    private fun styledContent(): CharSequence {
        val contentText = ActivityItemBuilder.getContent(notification)
        val html = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            Html.fromHtml(contentText, Html.FROM_HTML_MODE_COMPACT)
        } else {
            @Suppress("DEPRECATION")
            Html.fromHtml(contentText)
        }
        // The text is bold already: a TextView ignores a bold span over a bold font, where Compose
        // would thicken it again.
        return SpannableStringBuilder(html).apply {
            getSpans(0, length, StyleSpan::class.java).filter { it.style == Typeface.BOLD }.forEach(::removeSpan)
        }
    }

    private fun answerFollowRequest(userId: Int, accept: Boolean) {
        val name = notification.user?.name.orEmpty()
        answering = true
        AppScope.launch {
            val result = if (accept) Anilist.mutation.approveFollowRequest(userId)
            else Anilist.mutation.declineFollowRequest(userId)
            withContext(Dispatchers.Main) {
                answering = false
                if (result == null) {
                    snackString(R.string.follow_request_answer_failed)
                    return@withContext
                }
                snackString(
                    getAppString(
                        if (accept) R.string.follow_request_accepted_by_you
                        else R.string.follow_request_declined_by_you,
                        name
                    )
                )
                requestAnswered = true
                if (unread) {
                    NotificationReadState.markRead(readKey)
                    setRead()
                }
                version++
            }
        }
    }

    /**
     * The card, as item_notification drew it, slid [offset] px across its swipe backdrop.
     * [armedAt] is where the backdrop's icon grows to say a release will go through; 0 while the
     * card settles by itself.
     */
    @Composable
    fun Card(offset: Float, armedAt: Float, modifier: Modifier = Modifier) {
        val colors = LocalViewColors.current
        val look = remember(version, requestAnswered) { look() }
        val text = remember(version) { styledContent() }
        val coverView = remember { arrayOfNulls<View>(1) }
        val navBg = colorResource(R.color.nav_bg)
        val navBgInv = colorResource(R.color.nav_bg_inv)
        val shape = RoundedCornerShape(24.dp)
        val bannerHeight = when {
            look.requestFrom != null -> 136.dp
            look.user -> 90.dp
            else -> 153.dp
        }
        val noRipple = remember { MutableInteractionSource() }
        Box(modifier.padding(8.dp).popIn(version)) {
            if (offset != 0f) SwipeBackdrop(offset, armedAt, Modifier.matchParentSize())
            Box(
                Modifier
                    .graphicsLayer { translationX = offset }
                    .fillMaxWidth()
                    .shadow(2.dp, shape)
                    .background(navBg, shape)
                    .clip(shape),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(bannerHeight)
                        .let { m ->
                            val onBanner = look.onBanner ?: return@let m
                            m.clickable(noRipple, null) { onBanner(coverView[0]) }
                        },
                ) {
                    if (look.bannerLoaded) AndroidView(
                        factory = { context ->
                            ImageView(context).apply {
                                scaleType = ImageView.ScaleType.CENTER_CROP
                                cropToPadding = true
                            }
                        },
                        update = { view ->
                            val banner = look.banner
                            if (view.getTag(R.id.cover_url) != (banner ?: "")) {
                                view.setTag(R.id.cover_url, banner ?: "")
                                blurImage(view, banner)
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(bannerHeight)
                        .background(Brush.verticalGradient(listOf(navBgInv, navBg))),
                )
                if (look.user) {
                    Box(
                        Modifier
                            .align(ViewCenterStart)
                            .padding(start = 23.dp)
                            .size(64.dp)
                            .clip(CircleShape)
                            .let { m ->
                                val onAvatar = look.onAvatar ?: return@let m
                                m.clickable(noRipple, null, onClick = onAvatar)
                            },
                    ) {
                        if (look.appAvatar) {
                            Image(
                                painterResource(R.drawable.ic_dantotsu_round),
                                null,
                                Modifier.fillMaxSize().graphicsLayer { scaleX = 1.4f; scaleY = 1.4f },
                            )
                        } else if (look.avatar != null) {
                            CoverImage(look.avatar, null, Modifier.fillMaxSize(), corner = 32.dp)
                        } else {
                            Image(painterResource(R.drawable.ic_round_add_circle_24), null, Modifier.fillMaxSize())
                        }
                    }
                } else if (look.coverShown) {
                    Box(Modifier.align(ViewCenterStart).padding(16.dp)) {
                        CoverImage(
                            look.cover,
                            "mediaCover",
                            Modifier.size(108.dp, 160.dp),
                            corner = 16.dp,
                            load = { view, url ->
                                val placeholder = look.coverPlaceholder
                                if (url == null && placeholder != null) view.setImageResource(placeholder)
                                else view.loadImage(url)
                            },
                            onView = { coverView[0] = it },
                        )
                    }
                }
                Column(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(start = if (look.user) 90.dp else 125.dp, end = 8.dp, bottom = 4.dp)
                        .padding(8.dp),
                ) {
                    Text(
                        text.toAnnotatedString(colors.primary),
                        style = viewText(
                            Fonts.poppinsBold,
                            with(LocalDensity.current) { 14.dp.toSp() },
                            colors.textPrimary,
                        ),
                    )
                    val from = look.requestFrom
                    if (from != null) Row(Modifier.padding(top = 4.dp)) {
                        RequestButton(stringResource(R.string.follow_request_accept), tonal = true, enabled = !answering) {
                            answerFollowRequest(from, accept = true)
                        }
                        RequestButton(
                            stringResource(R.string.follow_request_decline), tonal = false, enabled = !answering,
                            modifier = Modifier.padding(start = 8.dp),
                        ) {
                            answerFollowRequest(from, accept = false)
                        }
                    }
                    Text(
                        ActivityItemBuilder.getDateTime(notification.createdAt),
                        style = viewText(Fonts.poppinsSemiBold, 10.sp, colors.textPrimary).copy(textAlign = TextAlign.End),
                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp).alpha(0.66f),
                    )
                }
                if (unread) {
                    val surface = themeColor(com.google.android.material.R.attr.colorSurface)
                    Canvas(Modifier.align(Alignment.TopEnd).padding(12.dp).size(14.dp)) {
                        // An oval GradientDrawable: its fill and its stroke both on the outline
                        // inset by half the stroke, the stroke reaching the bounds.
                        val stroke = 2.dp.toPx()
                        val radius = size.minDimension / 2 - stroke / 2
                        drawCircle(colors.primary, radius)
                        drawCircle(surface, radius, style = Stroke(stroke))
                    }
                } else {
                    // A read card sits back under a scrim in the page colour, rather than its own
                    // alpha, so it stays opaque over the swipe backdrop.
                    Box(
                        Modifier
                            .matchParentSize()
                            .alpha(0.45f)
                            .background(themeColor(android.R.attr.colorBackground)),
                    )
                }
            }
        }
    }

    /**
     * What a swipe does, behind the card: right marks read (or unread again), left deletes. Only
     * the strip the card has uncovered shows, plus its corner radius, so a dimmed (read) card
     * isn't tinted by it; the action fades in over the first 48dp, and its icon grows once the
     * swipe has gone far enough to count.
     */
    @Composable
    private fun SwipeBackdrop(offset: Float, armedAt: Float, modifier: Modifier) {
        val toRight = offset > 0f
        val background = themeColor(if (toRight) androidx.appcompat.R.attr.colorPrimary else androidx.appcompat.R.attr.colorError)
        val foreground = themeColor(
            if (toRight) com.google.android.material.R.attr.colorOnPrimary else com.google.android.material.R.attr.colorOnError
        )
        val density = LocalDensity.current
        val armed = armedAt > 0f && abs(offset) >= armedAt
        val iconScale by animateFloatAsState(if (armed) 1.3f else 1f, tween(150), label = "armed")
        val fade = (abs(offset) / with(density) { 48.dp.toPx() }).coerceIn(0f, 1f)
        Box(
            modifier
                .drawWithContent {
                    val reach = abs(offset) + 24.dp.toPx()
                    val left = if (toRight) 0f else (size.width - reach).coerceAtLeast(0f)
                    val right = if (toRight) reach.coerceAtMost(size.width) else size.width
                    clipRect(left, 0f, right, size.height) { this@drawWithContent.drawContent() }
                }
                .background(background, RoundedCornerShape(24.dp)),
        ) {
            val label = viewText(Fonts.poppinsBold, 14.sp, foreground)
            @Composable
            fun Icon(@DrawableRes res: Int) = Image(
                painterResource(res),
                null,
                Modifier.size(24.dp).graphicsLayer { scaleX = iconScale; scaleY = iconScale },
                colorFilter = ColorFilter.tint(foreground),
            )
            if (toRight) {
                Row(
                    Modifier.align(ViewCenterStart).padding(horizontal = 24.dp).alpha(fade),
                    verticalAlignment = ViewCenterVertically,
                ) {
                    Icon(if (unread) R.drawable.ic_round_visibility_24 else R.drawable.ic_round_visibility_off_outline_white_24)
                    Text(
                        stringResource(if (unread) R.string.notification_action_mark_read else R.string.mark_as_unread),
                        style = label,
                        modifier = Modifier.padding(start = 12.dp),
                    )
                }
            } else {
                Row(
                    Modifier.align(ViewCenterEnd).padding(horizontal = 24.dp).alpha(fade),
                    verticalAlignment = ViewCenterVertically,
                ) {
                    Text(stringResource(R.string.delete), style = label, modifier = Modifier.padding(end = 12.dp))
                    Icon(R.drawable.ic_round_delete_24)
                }
            }
        }
    }

    private companion object {
        var nextKey = 0L
    }
}
/** start|center_vertical, the odd pixel below as a FrameLayout leaves it. */
private val ViewCenterStart = Alignment { size, space, _ -> IntOffset(0, (space.height - size.height) / 2) }

/** end|center_vertical, likewise. */
private val ViewCenterEnd = Alignment { size, space, _ ->
    IntOffset(space.width - size.width, (space.height - size.height) / 2)
}

/** A follow request's Accept (a tonal button) or Decline (an outlined one), 40dp tall. */
@Composable
private fun RequestButton(text: String, tonal: Boolean, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val primary = LocalViewColors.current.primary
    val fill = if (tonal) themeColor(com.google.android.material.R.attr.colorSecondaryContainer) else Color.Transparent
    val content = if (tonal) themeColor(com.google.android.material.R.attr.colorOnSecondaryContainer) else primary
    val outline = themeColor(com.google.android.material.R.attr.colorOutline)
    Box(
        modifier
            .height(40.dp)
            .alpha(if (enabled) 1f else 0.38f)
            .clip(CircleShape)
            .background(fill)
            .let { if (tonal) it else it.border(1.dp, outline, CircleShape) }
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = viewText(Fonts.poppinsBold, 12.sp, content), maxLines = 1)
    }
}
