package ani.dantotsu.profile

import android.content.Context
import android.content.Intent
import android.view.ViewGroup
import android.widget.ImageView
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import ani.dantotsu.R
import ani.dantotsu.blurImage
import ani.dantotsu.media.ComposeCardHolder
import ani.dantotsu.media.findActivity
import ani.dantotsu.others.ImageViewDialog
import ani.dantotsu.ui.compose.CoverImage
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.ViewCenterHorizontally
import ani.dantotsu.ui.compose.ViewCenterVertically
import ani.dantotsu.ui.compose.popIn
import ani.dantotsu.ui.compose.themeColor
import ani.dantotsu.ui.compose.viewText
import com.google.android.material.R as MaterialR

private val RowShape = RoundedCornerShape(24.dp)

/** Opens [id]'s profile. */
fun Context.openProfile(id: Int?) {
    startActivity(Intent(this, ProfileActivity::class.java).putExtra("userId", id))
}

/** Shows [image], [name]'s avatar, whole in the image viewer. */
private fun Context.showAvatar(name: String?, image: String?) {
    (findActivity() as? FragmentActivity)?.let {
        ImageViewDialog.newInstance(it, getString(R.string.avatar, name), image)
    }
}

/**
 * A user as a wide row: their banner blurred behind a gradient into the page, their avatar and
 * name over it. [requestActions] adds a follow request's answer (or withdraw) buttons at its end.
 */
@Composable
fun UserRow(
    name: CharSequence,
    avatar: String?,
    banner: String?,
    onClick: () -> Unit,
    requestActions: FollowerItem.RequestActions? = null,
    busy: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val noRipple = remember { MutableInteractionSource() }
    val navBg = colorResource(R.color.nav_bg)
    val navBgInv = colorResource(R.color.nav_bg_inv)
    val gradientHeight = with(LocalDensity.current) { 92.dp.toPx() }
    Box(
        modifier
            .padding(top = 16.dp)
            .fillMaxWidth()
            .clickable(noRipple, null, onClick = onClick)
            .height(90.dp)
            .shadow(2.dp, RowShape)
            .clip(RowShape)
            .background(Color.White),
    ) {
        CoverImage(banner, null, Modifier.fillMaxSize(), corner = 0.dp, load = { view, url -> blurImage(view, url) })
        // The gradient is 92dp tall in the 90dp card, its last 2dp cut off, as the old ImageView was.
        Box(
            Modifier.fillMaxSize().drawBehind {
                drawRect(Brush.verticalGradient(listOf(navBgInv, navBg), startY = 0f, endY = gradientHeight))
            }
        )
        CoverImage(
            avatar, null,
            Modifier.padding(start = 16.dp).size(64.dp).align(Alignment.CenterStart),
            corner = 32.dp, scale = ImageView.ScaleType.FIT_CENTER,
        )
        // A Row for its floored centring: Arrangement.Center would put the odd pixel above.
        Row(
            Modifier
                .padding(start = 100.dp, end = if (requestActions == null) 0.dp else if (requestActions.sent) 64.dp else 112.dp)
                .fillMaxHeight(),
            verticalAlignment = ViewCenterVertically,
        ) {
            BasicText(
                name.toString(),
                style = viewText(Fonts.poppinsSemiBold, 18.sp, LocalViewColors.current.textPrimary),
                maxLines = if (requestActions == null) Int.MAX_VALUE else 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (requestActions != null) {
            Row(Modifier.align(Alignment.CenterEnd).padding(end = 12.dp)) {
                val context = LocalContext.current
                if (!requestActions.sent) {
                    TonalIconButton(
                        R.drawable.ic_round_check_24, context.getString(R.string.follow_request_accept), !busy,
                    ) { requestActions.onAction(true) }
                }
                TonalIconButton(
                    R.drawable.ic_round_close_24,
                    context.getString(if (requestActions.sent) R.string.follow_request_withdraw else R.string.follow_request_decline),
                    !busy,
                    Modifier.padding(start = 4.dp),
                ) { requestActions.onAction(false) }
            }
        }
    }
}

/** Material 3's filled tonal icon button: a 40dp circle with a 24dp icon, in a 48dp touch box. */
@Composable
private fun TonalIconButton(
    @DrawableRes icon: Int,
    description: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .padding(vertical = 4.dp)
            .size(40.dp)
            .alpha(if (enabled) 1f else 0.38f)
            .clip(CircleShape)
            .background(themeColor(MaterialR.attr.colorSecondaryContainer))
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), null, Modifier.size(24.dp), tint = themeColor(MaterialR.attr.colorOnSecondaryContainer))
    }
}

/** What a media page's social tile adds under a user: their status, score and progress. */
class UserTileStats(val status: String, val score: Double, val progress: String, val total: String)

/**
 * A user as a grid tile: their round avatar over their name. [stats] (a media page's friends)
 * adds a score badge on the avatar, the status above the name and the progress under it; there
 * the avatar, not the whole tile, opens the profile, and a long press on it shows it whole.
 */
@Composable
fun UserTile(
    name: String?,
    avatar: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    stats: UserTileStats? = null,
) {
    val context = LocalContext.current
    val colors = LocalViewColors.current
    val noRipple = remember { MutableInteractionSource() }
    Column(
        modifier
            .then(if (stats == null) Modifier.clickable(noRipple, null, onClick = onClick) else Modifier)
            .padding(8.dp)
            .width(92.dp),
    ) {
        Box(
            Modifier
                .size(92.dp)
                .then(
                    if (stats == null) Modifier else Modifier.combinedClickable(
                        noRipple, null,
                        onLongClick = { context.showAvatar(name, avatar) },
                        onClick = onClick,
                    )
                ),
        ) {
            CoverImage(avatar, null, Modifier.size(92.dp), corner = 46.dp, scale = ImageView.ScaleType.FIT_CENTER)
            if (stats != null) {
                val onPrimary = themeColor(MaterialR.attr.colorOnPrimary)
                Row(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .width(80.dp)
                        .clip(androidx.compose.foundation.shape.GenericShape { size, _ ->
                            addOval(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height))
                        })
                        .background(
                            if (stats.score == 0.0) colors.primary else themeColor(MaterialR.attr.colorTertiary)
                        )
                        .padding(start = 8.dp, end = 6.dp),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                    verticalAlignment = ViewCenterVertically,
                ) {
                    BasicText(
                        stats.score.toString(),
                        Modifier.padding(start = 6.dp).padding(top = 2.dp),
                        style = viewText(Fonts.poppinsBold, 12.sp, onPrimary),
                    )
                    Image(
                        painterResource(R.drawable.ic_round_star_24), null,
                        Modifier.width(12.dp).height(12.dp),
                        colorFilter = ColorFilter.tint(onPrimary),
                    )
                }
            }
        }
        if (stats != null) {
            BasicText(
                stats.status,
                Modifier.fillMaxWidth().alpha(0.58f),
                style = viewText(Fonts.poppinsSemiBold, 12.sp, colors.textPrimary)
                    .copy(fontStyle = FontStyle.Italic, textAlign = TextAlign.Center),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        BasicText(
            name.orEmpty(),
            Modifier.fillMaxWidth(),
            style = viewText(Fonts.poppins, 14.sp, colors.onBackground).copy(textAlign = TextAlign.Center),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (stats != null) {
            val size = with(LocalDensity.current) { 14.dp.toSp() }
            Row(Modifier.align(ViewCenterHorizontally)) {
                BasicText(stats.progress, style = viewText(Fonts.poppins, size, themeColor(MaterialR.attr.colorSecondary)))
                BasicText(stats.total, Modifier.alpha(0.58f), style = viewText(Fonts.poppins, size, colors.textPrimary))
            }
        }
    }
}

/** A RecyclerView row holding a [UserRow] or a [UserTile], popping in as it is bound. */
class UserCardHolder(context: Context, grid: Boolean) : ComposeCardHolder(
    context, if (grid) ViewGroup.LayoutParams.WRAP_CONTENT else ViewGroup.LayoutParams.MATCH_PARENT,
) {
    private var bound = 0

    fun showRow(user: User) {
        val key = ++bound
        setRow {
            val context = LocalContext.current
            UserRow(user.name, user.pfp, user.banner ?: user.pfp, onClick = { context.openProfile(user.id) },
                modifier = Modifier.popIn(key))
        }
    }

    fun showTile(user: User, stats: UserTileStats? = null) {
        val key = ++bound
        setRow {
            val context = LocalContext.current
            UserTile(user.name, user.pfp, onClick = { context.openProfile(user.id) }, Modifier.popIn(key), stats)
        }
    }
}
