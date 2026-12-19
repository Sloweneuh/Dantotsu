package ani.dantotsu.profile.activity

import android.content.Context
import android.content.Intent
import android.util.TypedValue
import android.widget.ImageView
import android.widget.TextView
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import ani.dantotsu.ui.compose.ViewCenterAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.res.ResourcesCompat
import androidx.fragment.app.FragmentActivity
import ani.dantotsu.R
import ani.dantotsu.buildMarkwon
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.ActivityReply
import ani.dantotsu.profile.User
import ani.dantotsu.profile.UsersDialogFragment
import ani.dantotsu.snackString
import ani.dantotsu.ui.compose.ComposeItem
import ani.dantotsu.ui.compose.CoverImage
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.ViewCenterHorizontally
import ani.dantotsu.ui.compose.ViewCenterVertically
import ani.dantotsu.ui.compose.viewText
import ani.dantotsu.util.ActivityMarkdownCreator
import ani.dantotsu.util.AniMarkdown.Companion.getBasicAniHTML
import com.xwray.groupie.GroupieAdapter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * One reply in a post's replies sheet: the replier's avatar, name and time, the like count, the
 * reply's markdown, and Reply (plus Delete and Edit on one's own) pulled up under it.
 */
class ActivityReplyItem(
    private val reply: ActivityReply,
    private val parentId: Int,
    private val fragActivity: FragmentActivity,
    private val parentAdapter: GroupieAdapter,
    private val clickCallback: (Int, type: String) -> Unit,
) : ComposeItem() {
    private var liked by mutableStateOf(reply.isLiked)
    private var likeCount by mutableIntStateOf(reply.likeCount)
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private fun toggleLike() {
        scope.launch {
            val res = Anilist.mutation.toggleLike(reply.id, "ACTIVITY_REPLY")
            withContext(Dispatchers.Main) {
                if (res != null) {
                    likeCount += if (liked) -1 else 1
                    liked = !liked
                    reply.likeCount = likeCount
                    reply.isLiked = liked
                } else {
                    snackString(R.string.failed_like_activity)
                }
            }
        }
    }

    private fun delete() {
        scope.launch {
            val res = Anilist.mutation.deleteActivityReply(reply.id)
            withContext(Dispatchers.Main) {
                if (res) {
                    snackString(R.string.deleted)
                    parentAdapter.remove(this@ActivityReplyItem)
                } else {
                    snackString(R.string.failed_delete)
                }
            }
        }
    }

    private fun compose(context: Context, text: String, edit: Boolean) {
        val intent = Intent(context, ActivityMarkdownCreator::class.java)
            .putExtra("type", "replyActivity")
            .putExtra("parentId", parentId)
            .putExtra("other", text)
        if (edit) intent.putExtra("edit", reply.id)
        context.startActivity(intent)
    }

    @Composable
    override fun Content() {
        val context = LocalContext.current
        val text = LocalViewColors.current.textPrimary
        val noRipple = remember { MutableInteractionSource() }
        val openUser = { clickCallback(reply.userId, "USER") }
        val mine = reply.userId == Anilist.userid
        MarginColumn(Modifier.padding(start = 8.dp, top = 16.dp).fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = ViewCenterVertically) {
                CoverImage(
                    reply.user.avatar?.medium, null,
                    Modifier
                        .padding(start = 12.dp)
                        .size(42.dp)
                        .clickable(noRipple, null, onClick = openUser),
                    corner = 21.dp, scale = ImageView.ScaleType.FIT_CENTER,
                )
                Row(Modifier.weight(1f).padding(start = 8.dp)) {
                    BasicText(
                        reply.user.name.orEmpty(),
                        Modifier
                            .alignByBaseline()
                            .padding(end = 4.dp)
                            .clickable(noRipple, null, onClick = openUser),
                        style = viewText(Fonts.poppinsSemiBold, 15.sp, text),
                        maxLines = 1,
                    )
                    BasicText(
                        "•",
                        Modifier.alignByBaseline().padding(end = 4.dp).alpha(0.6f),
                        style = viewText(Fonts.poppinsSemiBold, 16.sp, text),
                    )
                    BasicText(
                        ActivityItemBuilder.getDateTime(reply.createdAt),
                        Modifier.alignByBaseline(),
                        style = viewText(Fonts.poppinsSemiBold, 14.sp, text),
                        maxLines = 1,
                    )
                }
                Column(
                    Modifier
                        .padding(end = 20.dp)
                        .combinedClickable(
                            noRipple, null,
                            onLongClick = {
                                val users = reply.likes.orEmpty().map {
                                    User(it.id, it.name.toString(), it.avatar?.medium, it.bannerImage)
                                }
                                UsersDialogFragment().apply {
                                    userList(ArrayList(users))
                                    show(fragActivity.supportFragmentManager, "dialog")
                                }
                            },
                            onClick = ::toggleLike,
                        ),
                ) {
                    Image(
                        painterResource(R.drawable.ic_round_favorite_24), null,
                        Modifier.size(18.dp),
                        colorFilter = ColorFilter.tint(colorResource(if (liked) R.color.yt_red else R.color.bg_opp)),
                    )
                    BasicText(
                        likeCount.toString(),
                        Modifier.width(18.dp).align(ViewCenterHorizontally),
                        style = viewText(Fonts.poppinsSemiBold, 12.sp, text).copy(textAlign = TextAlign.Center),
                    )
                }
            }
            ReplyText()
            Row(Modifier.layoutId((-12).dp).fillMaxWidth().padding(start = 52.dp)) {
                ActionText(stringResource(R.string.reply)) { compose(context, "@${reply.user.name} ", edit = false) }
                if (mine) {
                    ActionText(stringResource(R.string.delete), ::delete)
                    ActionText(stringResource(R.string.edit)) { compose(context, reply.text, edit = true) }
                }
            }
        }
    }

    /** The reply's markdown: a Markwon TextView, which draws AniList's images, spoilers and links. */
    @Composable
    private fun ReplyText() {
        AndroidView(
            factory = { context ->
                TextView(context).apply {
                    typeface = ResourcesCompat.getFont(context, R.font.poppins_semi_bold)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                }
            },
            update = { view ->
                if (view.getTag(R.id.activity_bound) != reply.id) {
                    view.setTag(R.id.activity_bound, reply.id)
                    buildMarkwon(view.context).setMarkdown(view, getBasicAniHTML(reply.text))
                }
            },
            modifier = Modifier.padding(start = 64.dp),
        )
    }

    @Composable
    private fun ActionText(label: String, onClick: () -> Unit) {
        Box(
            Modifier
                .padding(start = 12.dp)
                .height(24.dp)
                .clickable(remember { MutableInteractionSource() }, null, onClick = onClick)
                .alpha(0.6f),
            contentAlignment = ViewCenterAlignment,
        ) {
            BasicText(label, style = viewText(Fonts.poppinsSemiBold, 12.sp, LocalViewColors.current.textPrimary))
        }
    }
}
