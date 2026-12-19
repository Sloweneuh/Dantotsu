package ani.dantotsu.media.comments

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.text.style.URLSpan
import android.util.TypedValue
import android.view.View
import android.widget.PopupMenu
import android.widget.TextView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.fragment.app.FragmentActivity
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.connections.comments.Comment
import ani.dantotsu.connections.comments.CommentsAPI
import ani.dantotsu.copyToClipboard
import ani.dantotsu.getAppString
import ani.dantotsu.getThemeColor
import ani.dantotsu.media.findActivity
import ani.dantotsu.others.ImageViewDialog
import ani.dantotsu.others.SpoilerPlugin
import ani.dantotsu.profile.ProfileActivity
import ani.dantotsu.snackString
import ani.dantotsu.ui.compose.ComposeItem
import ani.dantotsu.ui.compose.CoverImage
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.ViewCenterVertically
import ani.dantotsu.ui.compose.popIn
import ani.dantotsu.ui.compose.themeColor
import ani.dantotsu.ui.compose.viewText
import ani.dantotsu.util.ColorEditor.Companion.adjustColorForContrast
import ani.dantotsu.util.ColorEditor.Companion.getContrastRatio
import ani.dantotsu.util.customAlertDialog
import com.google.android.material.R as MaterialR
import com.xwray.groupie.GroupieAdapter
import com.xwray.groupie.Section
import io.noties.markwon.Markwon
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.sqrt
import androidx.compose.ui.graphics.Color as ComposeColor

private val CardShape = RoundedCornerShape(18.dp)
private val PillShape = RoundedCornerShape(16.dp)
private val TagShape = RoundedCornerShape(12.dp)

class CommentItem(
    val comment: Comment,
    private val markwon: Markwon,
    val parentSection: Section,
    private val commentsFragment: CommentsFragment,
    private val backgroundColor: Int,
    val commentDepth: Int
) : ComposeItem() {
    /** The replies shown under this comment, drawn inline (see [Replies]). */
    val adapter = GroupieAdapter()
    private var subCommentIds: MutableList<Int> = mutableListOf()
    val repliesSection = Section()
    private var isEditing by mutableStateOf(false)
    var isReplying by mutableStateOf(false)
    private var repliesVisible by mutableStateOf(false)
    private var expanded by mutableStateOf(false)
    /** Bumped whenever [repliesSection] changes, so the replies drawn here follow it. */
    private var repliesVersion by mutableIntStateOf(0)
    /** Bumped when a vote lands: only the vote pill changes. */
    private var votesVersion by mutableIntStateOf(0)
    var MAX_DEPTH = 3

    init {
        adapter.add(repliesSection)
        adapter.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
            override fun onChanged() { repliesVersion++ }
            override fun onItemRangeChanged(positionStart: Int, itemCount: Int) { repliesVersion++ }
            override fun onItemRangeChanged(positionStart: Int, itemCount: Int, payload: Any?) { repliesVersion++ }
            override fun onItemRangeInserted(positionStart: Int, itemCount: Int) { repliesVersion++ }
            override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) { repliesVersion++ }
            override fun onItemRangeMoved(fromPosition: Int, toPosition: Int, itemCount: Int) { repliesVersion++ }
        })
    }

    /**
     * One comment: avatar beside a header (name, level, age, badges, the chapter it's about), the
     * text, one row of actions under it, then its replies, indented behind a thread line. Only a
     * top-level comment is a card; its replies sit inside it.
     */
    @Composable
    override fun Content() {
        val context = LocalContext.current
        val colors = LocalViewColors.current
        val topLevel = commentDepth == 0
        val surface = themeColor(MaterialR.attr.colorSurface)
        val onSurface = themeColor(MaterialR.attr.colorOnSurface)
        // The list editor's card fill (SectionCard), so comments read as the same kind of
        // surface; the action pills take the same blend a step stronger to stand out on it.
        val pill = onSurface.copy(alpha = if (topLevel) 0.10f else 0.07f).compositeOver(surface)
        val isUserComment = CommentsAPI.userId == comment.userId
        val noRipple = remember { MutableInteractionSource() }
        Column(
            Modifier
                .popIn()
                .padding(
                    start = if (topLevel) 8.dp else 0.dp, end = if (topLevel) 8.dp else 0.dp,
                    top = if (topLevel) 4.dp else 2.dp, bottom = if (topLevel) 4.dp else 0.dp,
                )
                .fillMaxWidth()
                .then(
                    if (topLevel) Modifier.background(onSurface.copy(alpha = 0.05f).compositeOver(surface), CardShape)
                    else Modifier
                )
                .padding(start = if (topLevel) 12.dp else 0.dp, top = 12.dp, end = if (topLevel) 10.dp else 0.dp, bottom = 8.dp),
        ) {
            Row {
                Avatar()
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Header()
                    CommentText()
                    Row(Modifier.padding(top = 8.dp).fillMaxWidth(), verticalAlignment = ViewCenterVertically) {
                        Votes(pill)
                        ActionPill(
                            R.drawable.ic_round_reply_24,
                            stringResource(if (isReplying) R.string.cancel else R.string.reply),
                            pill,
                        ) {
                            replying(!isReplying)
                            commentsFragment.replyTo(this@CommentItem, comment.username)
                            commentsFragment.replyCallback(this@CommentItem)
                        }
                        if (isUserComment) {
                            ActionPill(
                                R.drawable.ic_round_edit_outline_24,
                                stringResource(if (isEditing) R.string.cancel else R.string.edit),
                                pill,
                            ) {
                                editing(!isEditing)
                                commentsFragment.editCallback(this@CommentItem)
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        MoreButton(isUserComment)
                    }
                    if ((comment.replyCount ?: 0) > 0) {
                        Row(
                            Modifier.padding(top = 6.dp).clickable(noRipple, null, onClick = ::toggleReplies),
                            verticalAlignment = ViewCenterVertically,
                        ) {
                            Box(Modifier.size(20.dp, 2.dp).alpha(0.5f).background(colors.onBackground))
                            BasicText(
                                if (repliesVisible) context.getString(R.string.hide_replies)
                                else if (comment.replyCount == 1) context.getString(R.string.view_reply)
                                else context.getString(R.string.view_replies_count, comment.replyCount),
                                Modifier.padding(start = 8.dp).padding(vertical = 4.dp),
                                style = viewText(Fonts.poppinsBold, 12.sp, colors.primary),
                            )
                        }
                    }
                }
            }
            Replies()
        }
    }

    @Composable
    private fun Avatar() {
        val context = LocalContext.current
        Box(
            Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(themeColor(MaterialR.attr.colorSurfaceContainerHigh))
                .combinedClickable(
                    remember { MutableInteractionSource() }, null,
                    onLongClick = {
                        (context.findActivity() as? FragmentActivity)?.let {
                            ImageViewDialog.newInstance(
                                it, context.getString(R.string.avatar, comment.username), comment.profilePictureUrl ?: ""
                            )
                        }
                    },
                    onClick = ::openProfile,
                ),
        ) {
            val url = comment.profilePictureUrl
            if (url != null) {
                CoverImage(url, null, Modifier.size(36.dp), corner = 18.dp)
            } else {
                Image(
                    painterResource(R.drawable.ic_round_person_24), null, Modifier.size(36.dp),
                    colorFilter = ColorFilter.tint(themeColor(androidx.appcompat.R.attr.colorControlNormal)),
                )
            }
        }
    }

    /** Name, level, age, badges and chapter on one line; the name gives way first. */
    @Composable
    private fun Header() {
        val colors = LocalViewColors.current
        val levelColor = remember(comment.totalVotes) { getAvatarColor(comment.totalVotes, backgroundColor) }
        val noRipple = remember { MutableInteractionSource() }
        Row(Modifier.fillMaxWidth(), verticalAlignment = ViewCenterVertically) {
            BasicText(
                comment.username,
                Modifier
                    .weight(1f, fill = false)
                    .widthIn(max = 180.dp)
                    .clickable(noRipple, null, onClick = ::openProfile),
                style = viewText(Fonts.poppinsBold, 14.sp, colors.primary),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                "[${levelColor.second}]",
                Modifier.padding(start = 4.dp),
                style = viewText(Fonts.poppinsBold, 11.sp, ComposeColor(levelColor.first)),
            )
            if (comment.isAdmin == true) Badge(R.drawable.ic_round_crown_outline_24, ComposeColor(0xFFFCBA03))
            if (comment.isMod == true) Badge(R.drawable.ic_round_shield_outline_24, ComposeColor(0xFFFF0F0F))
            BasicText(
                "· " + formatTimestamp(comment.timestamp),
                Modifier.padding(start = 6.dp).alpha(0.55f),
                style = viewText(Fonts.poppins, 11.sp, colors.textPrimary),
                maxLines = 1,
            )
            comment.tag?.let { tag ->
                // The chapter or episode the comment is about, when it was tagged with one.
                val onContainer = themeColor(MaterialR.attr.colorOnSecondaryContainer)
                Row(
                    Modifier
                        .padding(start = 8.dp)
                        .clip(TagShape)
                        .background(themeColor(MaterialR.attr.colorSecondaryContainer))
                        .clickable { commentsFragment.onTagClicked(tag) }
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                    verticalAlignment = ViewCenterVertically,
                ) {
                    Image(
                        painterResource(R.drawable.ic_round_label_outline_24), null, Modifier.size(12.dp),
                        colorFilter = ColorFilter.tint(onContainer),
                    )
                    BasicText(
                        tag.toString(),
                        Modifier.padding(start = 3.dp),
                        style = viewText(Fonts.poppinsBold, 11.sp, onContainer),
                        maxLines = 1,
                    )
                }
            }
        }
    }

    @Composable
    private fun Badge(icon: Int, tint: ComposeColor) {
        Image(painterResource(icon), null, Modifier.padding(start = 4.dp).size(16.dp), colorFilter = ColorFilter.tint(tint))
    }

    /**
     * The comment's markdown: a TextView, which Markwon draws spoilers, images and links into. Cut
     * at eight lines until tapped; held, it copies the comment.
     */
    @Composable
    private fun CommentText() {
        val lines = if (expanded) Int.MAX_VALUE else COLLAPSED_LINES
        AndroidView(
            factory = { context ->
                TextView(context).apply {
                    typeface = ResourcesCompat.getFont(context, R.font.poppins_family)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                    setLineSpacing(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 1f, resources.displayMetrics), 1f)
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setOnLongClickListener {
                        copyToClipboard(comment.content)
                        true
                    }
                    // Long comments open up in full on a tap, rather than staying cut at eight lines.
                    setOnClickListener { expanded = !expanded }
                }
            },
            update = { view ->
                val bound = comment.commentId to comment.content
                if (view.getTag(R.id.activity_bound) != bound) {
                    view.setTag(R.id.activity_bound, bound)
                    markwon.setMarkdown(view, comment.content)
                    if (commentsFragment.timestampsLinkable()) linkTimestamps(view)
                }
                if (view.maxLines != lines) view.maxLines = lines
            },
            modifier = Modifier.padding(top = 1.dp).fillMaxWidth(),
        )
    }

    /** Up, the score and down in one pill. */
    @Composable
    private fun Votes(pill: ComposeColor) {
        @Suppress("UNUSED_EXPRESSION") votesVersion
        val colors = LocalViewColors.current
        val voted = comment.userVoteType == 1 || comment.userVoteType == -1
        Row(Modifier.height(34.dp).clip(PillShape).background(pill), verticalAlignment = ViewCenterVertically) {
            VoteArrow(up = true)
            BasicText(
                (comment.upvotes - comment.downvotes).toString(),
                Modifier.widthIn(min = 14.dp),
                style = viewText(Fonts.poppinsBold, 12.sp, if (voted) colors.primary else colors.onBackground)
                    .copy(textAlign = TextAlign.Center),
            )
            VoteArrow(up = false)
        }
    }

    @Composable
    private fun VoteArrow(up: Boolean) {
        val mine = comment.userVoteType == if (up) 1 else -1
        Box(
            Modifier
                .size(38.dp, 34.dp)
                .clickable(remember { MutableInteractionSource() }, ripple(bounded = false)) { vote(up) }
                .padding(horizontal = 10.dp, vertical = 8.dp)
                .alpha(if (mine) 1f else 0.7f),
        ) {
            Image(
                painterResource(if (mine) R.drawable.ic_round_shift_24 else R.drawable.ic_round_shift_outline_24),
                stringResource(if (up) R.string.upvote else R.string.downvote),
                Modifier.size(18.dp).then(if (up) Modifier else Modifier.rotate(180f)),
                colorFilter = ColorFilter.tint(themeColor(androidx.appcompat.R.attr.colorControlNormal)),
            )
        }
    }

    /** Reply or Edit: an icon and a word on a pill of their own. */
    @Composable
    private fun ActionPill(icon: Int, label: String, pill: ComposeColor, onClick: () -> Unit) {
        val colors = LocalViewColors.current
        Row(
            Modifier
                .padding(start = 8.dp)
                .height(34.dp)
                .clip(PillShape)
                .background(pill)
                .clickable(onClick = onClick)
                .padding(start = 12.dp, end = 14.dp),
            verticalAlignment = ViewCenterVertically,
        ) {
            Image(painterResource(icon), null, Modifier.size(24.dp), colorFilter = ColorFilter.tint(colors.onBackground))
            BasicText(
                label,
                Modifier.padding(start = 6.dp),
                style = viewText(Fonts.poppinsBold, 12.sp, colors.textPrimary),
            )
        }
    }

    /** The menu: copy, profile, and report, delete or ban as the viewer may. */
    @Composable
    private fun MoreButton(isUserComment: Boolean) {
        val anchor = remember { arrayOfNulls<View>(1) }
        Box(
            Modifier
                .size(36.dp)
                .clickable(remember { MutableInteractionSource() }, ripple(bounded = false)) {
                    anchor[0]?.let { showMenu(it, isUserComment) }
                },
        ) {
            // Only where the menu drops from: PopupMenu wants a View to hang off.
            AndroidView(factory = { View(it) }, Modifier.matchParentSize(), update = { anchor[0] = it })
            Image(
                painterResource(R.drawable.ic_round_more_vert_24),
                stringResource(R.string.more),
                Modifier.padding(7.dp).size(22.dp).alpha(0.7f),
                colorFilter = ColorFilter.tint(themeColor(androidx.appcompat.R.attr.colorControlNormal)),
            )
        }
    }

    /** The replies, indented under the avatar behind a thread line that shows while they do. */
    @Composable
    private fun Replies() {
        @Suppress("UNUSED_EXPRESSION") repliesVersion
        val replies = (0 until adapter.itemCount).mapNotNull { adapter.getItem(it) as? CommentItem }
        if (replies.isEmpty()) return
        val line = LocalViewColors.current.onBackground.copy(alpha = 0.15f)
        Row(
            Modifier.fillMaxWidth().drawBehind {
                if (repliesVisible) drawRect(line, Offset(17.dp.toPx(), 0f), Size(2.dp.toPx(), size.height))
            },
        ) {
            Spacer(Modifier.width(46.dp))
            Column(Modifier.weight(1f)) {
                replies.forEach { reply -> key(reply.comment.commentId) { reply.Content() } }
            }
        }
    }

    private fun toggleReplies() {
        repliesSection.clear()
        if (repliesVisible) {
            removeSubCommentIds()
            repliesVisible = false
        } else {
            commentsFragment.viewReplyCallback(this)
            repliesVisible = true
        }
    }

    private fun vote(up: Boolean) {
        val target = if (up) 1 else -1
        val voteType = if (comment.userVoteType == target) 0 else target
        val previousVoteType = comment.userVoteType
        CoroutineScope(Dispatchers.Main + SupervisorJob()).launch {
            if (CommentsAPI.vote(comment.commentId, voteType)) {
                comment.userVoteType = voteType
                if (up) {
                    if (previousVoteType == -1) comment.downvotes -= 1
                    comment.upvotes += if (voteType == 1) 1 else -1
                } else {
                    if (previousVoteType == 1) comment.upvotes -= 1
                    comment.downvotes += if (voteType == -1) 1 else -1
                }
                votesVersion++
            }
        }
    }

    private fun showMenu(anchor: View, isUserComment: Boolean) {
        val popup = PopupMenu(commentsFragment.requireContext(), anchor)
        popup.menuInflater.inflate(R.menu.profile_details_menu, popup.menu)
        popup.menu.findItem(R.id.commentDelete)?.isVisible =
            isUserComment || CommentsAPI.isAdmin || CommentsAPI.isMod
        popup.menu.findItem(R.id.commentBanUser)?.isVisible =
            (CommentsAPI.isAdmin || CommentsAPI.isMod) && !isUserComment
        popup.menu.findItem(R.id.commentReport)?.isVisible = !isUserComment
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.commentCopy -> {
                    copyToClipboard(comment.content)
                    true
                }

                R.id.commentProfile -> {
                    openProfile()
                    true
                }

                R.id.commentReport -> {
                    dialogBuilder(
                        getAppString(R.string.report_comment),
                        getAppString(R.string.report_comment_confirm)
                    ) {
                        CoroutineScope(Dispatchers.Main + SupervisorJob()).launch {
                            val success = CommentsAPI.reportComment(
                                comment.commentId,
                                comment.username,
                                commentsFragment.mediaName,
                                comment.userId
                            )
                            if (success) {
                                snackString(R.string.comment_reported)
                            }
                        }
                    }
                    true
                }

                R.id.commentDelete -> {
                    dialogBuilder(
                        getAppString(R.string.delete_comment),
                        getAppString(R.string.delete_comment_confirm)
                    ) {
                        CoroutineScope(Dispatchers.Main + SupervisorJob()).launch {
                            val success = CommentsAPI.deleteComment(comment.commentId)
                            if (success) {
                                snackString(R.string.comment_deleted)
                                parentSection.remove(this@CommentItem)
                            }
                        }
                    }
                    true
                }

                R.id.commentBanUser -> {
                    dialogBuilder(
                        getAppString(R.string.ban_user),
                        getAppString(R.string.ban_user_confirm)
                    ) {
                        CoroutineScope(Dispatchers.Main + SupervisorJob()).launch {
                            val success = CommentsAPI.banUser(comment.userId)
                            if (success) {
                                snackString(R.string.user_banned)
                            }
                        }
                    }
                    true
                }

                else -> {
                    false
                }
            }
        }
        popup.show()
    }

    fun containsGif(): Boolean {
        return comment.content.contains(".gif")
    }

    fun replying(isReplying: Boolean) {
        this.isReplying = isReplying
    }

    fun editing(isEditing: Boolean) {
        this.isEditing = isEditing
    }

    /**
     * Marks the replies as open before they're bound — for a thread shown down to one comment,
     * whose replies are put in place by the fragment rather than fetched by a tap.
     */
    fun markRepliesOpen() {
        repliesVisible = true
    }

    /**
     * Turns every timestamp in an anime comment ("12:34", "1:02:03") into a link that opens the
     * episode at that point. One inside an unrevealed spoiler stays hidden: the first tap reveals
     * the spoiler, as it would anywhere else in it.
     */
    private fun linkTimestamps(textView: TextView) {
        val spannable = textView.text as? Spannable ?: SpannableStringBuilder(textView.text)
        val matches = TIMESTAMP.findAll(spannable).toList()
        if (matches.isEmpty()) return
        val accent = textView.context.getThemeColor(androidx.appcompat.R.attr.colorPrimary)
        matches.forEach { match ->
            val start = match.range.first
            val end = match.range.last + 1
            if (spannable.getSpans(start, end, URLSpan::class.java).isNotEmpty()) return@forEach
            val hours = match.groupValues[1].toLongOrNull() ?: 0L
            val minutes = match.groupValues[2].toLongOrNull() ?: 0L
            val seconds = match.groupValues[3].toLongOrNull() ?: 0L
            val positionMs = (hours * 3600 + minutes * 60 + seconds) * 1000
            fun spoiler() = spannable.getSpans(start, end, SpoilerPlugin.RedditSpoilerSpan::class.java)
                .firstOrNull()?.takeIf { !it.revealed }
            spannable.setSpan(object : ClickableSpan() {
                override fun onClick(widget: View) {
                    val hidden = spoiler()
                    if (hidden != null) {
                        hidden.setRevealed(true)
                        widget.postInvalidateOnAnimation()
                    } else commentsFragment.onTimestampClicked(comment.tag, positionMs)
                }

                override fun updateDrawState(ds: TextPaint) {
                    if (spoiler() != null) return
                    ds.color = accent
                    ds.typeface = Typeface.create(ds.typeface, Typeface.BOLD)
                    ds.isUnderlineText = true
                }
            }, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        textView.text = spannable
        textView.movementMethod = LinkMovementMethod.getInstance()
    }

    private fun openProfile() {
        ContextCompat.startActivity(
            commentsFragment.activity,
            Intent(commentsFragment.activity, ProfileActivity::class.java)
                .putExtra("userId", comment.userId.toInt()),
            null
        )
    }

    fun registerSubComment(id: Int) {
        subCommentIds.add(id)
    }

    private fun removeSubCommentIds() {
        subCommentIds.forEach { id ->
            @Suppress("UNCHECKED_CAST")
            val parentComments = parentSection.groups as? List<CommentItem> ?: emptyList()
            val commentToRemove = parentComments.find { it.comment.commentId == id }
            commentToRemove?.let {
                it.removeSubCommentIds()
                parentSection.remove(it)
            }
        }
        subCommentIds.clear()
    }

    @SuppressLint("SimpleDateFormat")
    private fun formatTimestamp(timestamp: String): String {
        return try {
            val dateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT)
            dateFormat.timeZone = TimeZone.getTimeZone("UTC")
            val parsedDate = dateFormat.parse(timestamp)
            val currentDate = Date()

            val diff = currentDate.time - (parsedDate?.time ?: 0)

            val days = diff / (24 * 60 * 60 * 1000)
            val hours = diff / (60 * 60 * 1000) % 24
            val minutes = diff / (60 * 1000) % 60

            val context = commentsFragment.activity
            return when {
                days >= 365 -> context.getString(R.string.comment_age_years, (days / 365).toInt())
                days >= 30 -> context.getString(R.string.comment_age_months, (days / 30).toInt())
                days >= 7 -> context.getString(R.string.comment_age_weeks, (days / 7).toInt())
                days > 0 -> context.getString(R.string.comment_age_days, days.toInt())
                hours > 0 -> context.getString(R.string.comment_age_hours, hours.toInt())
                minutes > 0 -> context.getString(R.string.comment_age_minutes, minutes.toInt())
                else -> context.getString(R.string.comment_age_now)
            }
        } catch (e: Exception) {
            commentsFragment.activity.getString(R.string.comment_age_now)
        }
    }

    companion object {
        private const val COLLAPSED_LINES = 8

        /** h:mm:ss or mm:ss, as a whole word. */
        private val TIMESTAMP = Regex("""\b(?:([0-1]?\d|2[0-3]):)?([0-5]?\d):([0-5]\d)\b""")

        @SuppressLint("SimpleDateFormat")
        fun timestampToMillis(timestamp: String): Long {
            val dateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT)
            dateFormat.timeZone = TimeZone.getTimeZone("UTC")
            val parsedDate = dateFormat.parse(timestamp)
            return parsedDate?.time ?: 0
        }
    }

    private fun getAvatarColor(voteCount: Int, backgroundColor: Int): Pair<Int, Int> {
        val level = if (voteCount < 0) 0 else sqrt(abs(voteCount.toDouble()) / 0.8).toInt()
        val colorString =
            if (level > usernameColors.size - 1) usernameColors[usernameColors.size - 1] else usernameColors[level]
        var color = Color.parseColor(colorString)
        val ratio = getContrastRatio(color, backgroundColor)
        if (ratio < 4.5) {
            color = adjustColorForContrast(color, backgroundColor)
        }

        return Pair(color, level)
    }

    /**
     * Builds the dialog for yes/no confirmation
     * no doesn't do anything, yes calls the callback
     * @param title the title of the dialog
     * @param message the message of the dialog
     * @param callback the callback to call when the user clicks yes
     */
    private fun dialogBuilder(title: String, message: String, callback: () -> Unit) {
        commentsFragment.activity.customAlertDialog().apply {
            setTitle(title)
            setMessage(message)
            setPosButton(R.string.yes) {
                callback()
            }
            setNegButton(R.string.no) {}
        }.show()
    }

    private val usernameColors: Array<String> = arrayOf(
        "#9932cc",
        "#a020f0",
        "#8b008b",
        "#7b68ee",
        "#da70d6",
        "#dda0dd",
        "#ffe4b5",
        "#f0e68c",
        "#ffb6c1",
        "#fa8072",
        "#b03060",
        "#ff1493",
        "#ff00ff",
        "#ff69b4",
        "#dc143c",
        "#8b0000",
        "#ff0000",
        "#a0522d",
        "#f4a460",
        "#b8860b",
        "#ffa500",
        "#d2691e",
        "#ff6347",
        "#808000",
        "#ffd700",
        "#ffff54",
        "#8fbc8f",
        "#3cb371",
        "#008000",
        "#00fa9a",
        "#98fb98",
        "#00ff00",
        "#adff2f",
        "#32cd32",
        "#556b2f",
        "#9acd32",
        "#7fffd4",
        "#2f4f4f",
        "#5f9ea0",
        "#87ceeb",
        "#00bfff",
        "#00ffff",
        "#1e90ff",
        "#4682b4",
        "#0000ff",
        "#0000cd",
        "#00008b",
        "#191970",
        "#ffffff",
    )

}