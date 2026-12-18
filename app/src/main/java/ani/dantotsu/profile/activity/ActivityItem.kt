package ani.dantotsu.profile.activity

import android.content.Intent
import android.util.TypedValue
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.fragment.app.FragmentActivity
import ani.dantotsu.R
import ani.dantotsu.blurImage
import ani.dantotsu.buildMarkwon
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Activity
import ani.dantotsu.profile.User
import ani.dantotsu.profile.UsersDialogFragment
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.ui.compose.CoverImage
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.ViewCenterHorizontally
import ani.dantotsu.ui.compose.ViewCenterVertically
import ani.dantotsu.ui.compose.themeColor
import ani.dantotsu.ui.compose.viewText
import ani.dantotsu.util.ActivityMarkdownCreator
import ani.dantotsu.util.AniMarkdown.Companion.getBasicAniHTML
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One post of a feed ([ActivityFeed]), drawn by [PostRow] as the item_activity layout drew it. */
class ActivityItem(
    private val activity: Activity,
    /** The feed's list, which a deleted post takes itself out of. */
    private val parentList: MutableList<ActivityItem>,
    val clickCallback: (Int, type: String, sharedView: View?) -> Unit,
) {
    /** The post's row key in the feed's list. */
    val key = nextKey++

    private var liked by mutableStateOf(activity.isLiked == true)
    private var likeCount by mutableIntStateOf(activity.likeCount ?: 0)
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    /** Who the avatar and name open: the poster, or a message's sender. */
    private val authorId
        get() = if (activity.typename == "MessageActivity") activity.messengerId else activity.userId

    private fun toggleLike() {
        scope.launch {
            val res = Anilist.mutation.toggleLike(activity.id, "ACTIVITY")
            withContext(Dispatchers.Main) {
                if (res != null) {
                    likeCount += if (liked) -1 else 1
                    liked = !liked
                    activity.likeCount = likeCount
                    activity.isLiked = liked
                } else {
                    snackString(R.string.failed_like_activity)
                }
            }
        }
    }

    private fun delete() {
        scope.launch {
            val res = Anilist.mutation.deleteActivity(activity.id)
            withContext(Dispatchers.Main) {
                if (res) {
                    snackString(R.string.deleted_activity)
                    parentList.remove(this@ActivityItem)
                } else {
                    snackString(R.string.failed_delete_activity)
                }
            }
        }
    }

    private fun edit(context: android.content.Context) {
        val intent = Intent(context, ActivityMarkdownCreator::class.java).putExtra("edit", activity.id)
        if (activity.typename == "MessageActivity") {
            intent.putExtra("type", "message").putExtra("other", activity.message)
                .putExtra("userId", activity.recipientId)
        } else {
            intent.putExtra("type", "activity").putExtra("other", activity.text)
        }
        ContextCompat.startActivity(context, intent, null)
    }

    @Composable
    fun PostRow(modifier: Modifier = Modifier) {
        val context = LocalContext.current
        val colors = LocalViewColors.current
        val text = colors.textPrimary
        val onBackground = colorResource(R.color.bg_opp)
        val noRipple = remember { MutableInteractionSource() }
        // The old bind's pop-in: scaled up from nothing, a touch past full size, at each bind.
        val grow = remember { Animatable(if (PrefManager.getVal(PrefName.LayoutAnimations)) 0f else 1f) }
        LaunchedEffect(Unit) {
            if (grow.value < 1f) {
                val speed = PrefManager.getVal<Float>(PrefName.AnimationSpeed)
                grow.animateTo(1f, tween((150 * speed).toInt(), easing = Overshoot))
            }
        }
        MarginColumn(
            modifier
                .padding(top = 24.dp)
                .graphicsLayer { scaleX = grow.value; scaleY = grow.value }
                .background(themeColor(com.google.android.material.R.attr.colorSurface))
                // The edit row's -12dp margin takes its height off the post, and the post clips.
                .clipToBounds()
                .fillMaxWidth(),
        ) {
            Row(verticalAlignment = ViewCenterVertically) {
                Box(
                    Modifier
                        .padding(start = 12.dp)
                        .size(42.dp)
                        .clickable(noRipple, null) { clickCallback(authorId ?: -1, "USER", null) },
                ) {
                    CoverImage(
                        activity.user?.avatar?.medium ?: activity.messenger?.avatar?.medium,
                        null,
                        Modifier.size(42.dp),
                        corner = 21.dp,
                    )
                }
                Row(Modifier.weight(1f).padding(start = 8.dp)) {
                    Text(
                        activity.user?.name ?: activity.messenger?.name ?: "",
                        style = viewText(Fonts.poppinsSemiBold, 15.sp, text),
                        modifier = Modifier
                            .alignByBaseline()
                            .padding(end = 4.dp)
                            .clickable(noRipple, null) { clickCallback(authorId ?: -1, "USER", null) },
                    )
                    Text(
                        "•",
                        style = viewText(Fonts.poppinsSemiBold, 16.sp, text),
                        modifier = Modifier.alignByBaseline().padding(end = 4.dp).alpha(0.6f),
                    )
                    Text(
                        ActivityItemBuilder.getDateTime(activity.createdAt),
                        style = viewText(Fonts.poppinsSemiBold, 14.sp, text),
                        modifier = Modifier.alignByBaseline().padding(end = 4.dp),
                    )
                    if (activity.typename == "MessageActivity" && activity.isPrivate == true) {
                        Image(
                            painterResource(R.drawable.ic_round_lock_24),
                            null,
                            colorFilter = ColorFilter.tint(themeColor(androidx.appcompat.R.attr.colorControlNormal)),
                            modifier = Modifier.size(24.dp).padding(4.dp).alpha(0.6f),
                        )
                    }
                }
                Counter(
                    R.drawable.ic_round_forum_outline_24,
                    activity.replyCount.toString(),
                    onBackground,
                    onClick = {
                        RepliesBottomDialog.newInstance(activity.id)
                            .show((context as FragmentActivity).supportFragmentManager, "replies")
                    },
                )
                Counter(
                    R.drawable.ic_round_favorite_24,
                    likeCount.toString(),
                    if (liked) colorResource(R.color.yt_red) else onBackground,
                    onClick = ::toggleLike,
                    onLongClick = {
                        val users = activity.likes.orEmpty().map {
                            User(it.id, it.name.toString(), it.avatar?.medium, it.bannerImage)
                        }
                        UsersDialogFragment().apply {
                            userList(ArrayList(users))
                            show((context as FragmentActivity).supportFragmentManager, "dialog")
                        }
                    },
                )
            }
            when (activity.typename) {
                "ListActivity" -> {
                    Actions(canDelete = activity.userId == Anilist.userid, canEdit = false)
                    ListBanner()
                }
                "TextActivity", "MessageActivity" -> {
                    PostText(if (activity.typename == "TextActivity") activity.text else activity.message)
                    val mine = activity.userId == Anilist.userid || activity.messenger?.id == Anilist.userid
                    Actions(
                        canDelete = mine,
                        canEdit = if (activity.typename == "TextActivity") activity.userId == Anilist.userid
                        else activity.messenger?.id == Anilist.userid,
                    )
                }
                else -> Actions(canDelete = false, canEdit = false)
            }
        }
    }

    /** A post's markdown: a Markwon TextView, which draws AniList's images, spoilers and links. */
    @Composable
    private fun PostText(markdown: String?) {
        AndroidView(
            factory = { context ->
                TextView(context).apply {
                    typeface = ResourcesCompat.getFont(context, R.font.poppins_semi_bold)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    val background = TypedValue()
                    context.theme.resolveAttribute(android.R.attr.colorBackground, background, true)
                    setBackgroundColor(background.data)
                }
            },
            update = { view ->
                if (view.getTag(R.id.activity_bound) != key) {
                    view.setTag(R.id.activity_bound, key)
                    val host = view.context as? android.app.Activity
                    if (host?.isDestroyed != true) {
                        buildMarkwon(view.context, false).setMarkdown(view, getBasicAniHTML(markdown ?: ""))
                    }
                }
            },
            modifier = Modifier.padding(start = 64.dp),
        )
    }

    /** Delete and Edit, pulled 12dp up into the post above them. */
    @Composable
    private fun Actions(canDelete: Boolean, canEdit: Boolean) {
        val context = LocalContext.current
        Row(Modifier.layoutId((-12).dp).fillMaxWidth().padding(start = 52.dp)) {
            if (canDelete) ActionText(stringResource(R.string.delete), ::delete)
            if (canEdit) ActionText(stringResource(R.string.edit)) { edit(context) }
        }
    }

    @Composable
    private fun ActionText(label: String, onClick: () -> Unit) {
        Box(
            Modifier
                .padding(start = 12.dp)
                .height(24.dp)
                .clickable(remember { MutableInteractionSource() }, null, onClick = onClick)
                .alpha(0.6f),
            contentAlignment = androidx.compose.ui.Alignment.CenterStart,
        ) {
            Text(label, style = viewText(Fonts.poppinsSemiBold, 12.sp, LocalViewColors.current.textPrimary))
        }
    }

    /** A list update's card: the media's blurred banner, its cover, title and what was done. */
    @Composable
    private fun ListBanner() {
        val cover = activity.media?.coverImage?.large
        val banner = activity.media?.bannerImage ?: cover
        val navBg = colorResource(R.color.nav_bg)
        val navBgInv = colorResource(R.color.nav_bg_inv)
        val coverView = remember { arrayOfNulls<ImageView>(1) }
        val openMedia = { clickCallback(activity.media?.id ?: -1, "MEDIA", coverView[0]) }
        val noRipple = remember { MutableInteractionSource() }
        val shape = RoundedCornerShape(24.dp)
        Box(
            Modifier
                .layoutId(12.dp)
                .fillMaxWidth()
                .shadow(2.dp, shape)
                .background(navBg, shape)
                .clip(shape),
        ) {
            AndroidView(
                // Cropped to its own bounds: a centre-cropped image overflows them, which the old
                // FrameLayout clipped and an AndroidView's holder doesn't.
                factory = { context ->
                    ImageView(context).apply {
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        cropToPadding = true
                    }
                },
                update = { view ->
                    if (view.getTag(R.id.cover_url) != banner) {
                        view.setTag(R.id.cover_url, banner)
                        blurImage(view, banner)
                    }
                },
                modifier = Modifier.fillMaxWidth().height(152.dp),
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(153.dp)
                    .background(Brush.verticalGradient(listOf(navBgInv, navBg))),
            )
            Box(
                Modifier
                    .padding(16.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(colorResource(R.color.bg_white))
                    .clickable(noRipple, null, onClick = openMedia),
            ) {
                CoverImage(
                    cover,
                    "mediaCover",
                    Modifier.size(108.dp, 160.dp),
                    corner = 16.dp,
                    onView = { coverView[0] = it },
                )
            }
            Column(
                Modifier
                    .align(androidx.compose.ui.Alignment.BottomStart)
                    .padding(start = 128.dp, end = 8.dp, bottom = 8.dp)
                    .padding(8.dp),
            ) {
                Text(
                    activity.media?.title?.userPreferred ?: "",
                    style = viewText(Fonts.poppinsBold, 16.sp, LocalViewColors.current.textPrimary),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable(noRipple, null, onClick = openMedia),
                )
                Text(
                    "${activity.user?.name} ${activity.status} ${activity.progress ?: activity.media?.title?.userPreferred}",
                    style = viewText(Fonts.poppinsSemiBold, 14.sp, colorResource(R.color.bg_opp)),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 10.dp).alpha(0.66f),
                )
            }
        }
    }

    private companion object {
        var nextKey = 0L

        /** The bind's R.anim.over_shoot: OvershootInterpolator with a tension of 1.4. */
        val Overshoot = Easing { x ->
            val t = x - 1f
            t * t * (2.4f * t + 1.4f) + 1f
        }
    }
}

/** A replies or likes count: its 18dp icon over the number, tapped (and held) apart from the post. */
@Composable
private fun Counter(
    icon: Int,
    count: String,
    tint: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    Column(
        Modifier
            .padding(end = 12.dp)
            .combinedClickable(remember { MutableInteractionSource() }, null, onLongClick = onLongClick, onClick = onClick),
        horizontalAlignment = androidx.compose.ui.Alignment.Start,
    ) {
        Image(painterResource(icon), null, Modifier.size(18.dp), colorFilter = ColorFilter.tint(tint))
        Text(
            count,
            style = viewText(Fonts.poppinsSemiBold, 12.sp, LocalViewColors.current.textPrimary)
                .copy(textAlign = TextAlign.Center),
            modifier = Modifier.align(ViewCenterHorizontally),
        )
    }
}

/**
 * A vertical LinearLayout's stacking, negative margins included: each child sits its top margin
 * (its `layoutId`, a [Dp], negative allowed) below the one before. The column is as tall as that
 * comes to, so a -12dp margin on an empty row takes 12dp off the column.
 */
@Composable
private fun MarginColumn(modifier: Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0, maxHeight = Constraints.Infinity)
        var y = 0
        val placed = measurables.map { measurable ->
            y += ((measurable.layoutId as? Dp) ?: 0.dp).roundToPx()
            val placeable = measurable.measure(loose)
            val at = y
            y += placeable.height
            placeable to at
        }
        val height = y.coerceAtLeast(0).coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(constraints.maxWidth, height) { placed.forEach { (p, at) -> p.place(0, at) } }
    }
}
