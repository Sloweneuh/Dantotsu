package ani.dantotsu.media

import android.content.Context
import android.content.Intent
import android.widget.ImageView
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Query
import ani.dantotsu.connections.comick.ComickReview
import ani.dantotsu.others.ImageViewDialog
import ani.dantotsu.others.MALReview
import ani.dantotsu.profile.ProfileActivity
import ani.dantotsu.profile.activity.ActivityItemBuilder
import ani.dantotsu.toast
import ani.dantotsu.ui.compose.ComposeItem
import ani.dantotsu.ui.compose.CoverImage
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.ViewCenterVertically
import ani.dantotsu.ui.compose.themeColor
import ani.dantotsu.ui.compose.viewText
import eu.kanade.tachiyomi.util.lang.Hash
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** An AniList review's votes: the total, the viewer's own vote, and whether one is on its way. */
class ReviewVotes(total: Int, mine: String) {
    var total by mutableIntStateOf(total)
    var mine by mutableStateOf(mine)
    var busy by mutableStateOf(false)
}

/**
 * One review in a list: the reviewer's avatar, name, score and date, two lines of the review, and
 * (AniList only) its votes. [onUser] opens the reviewer, and makes a long press on the avatar show
 * it whole.
 */
@Composable
fun ReviewRow(
    name: String?,
    avatar: String?,
    score: String,
    time: String,
    text: String,
    onOpen: () -> Unit,
    onUser: (() -> Unit)? = null,
    votes: ReviewVotes? = null,
    onVote: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val colors = LocalViewColors.current
    val iconTint = ColorFilter.tint(themeColor(androidx.appcompat.R.attr.colorControlNormal))
    val noRipple = remember { MutableInteractionSource() }
    Row(
        Modifier
            .padding(start = 8.dp, top = 8.dp, end = 8.dp, bottom = 4.dp)
            .fillMaxWidth()
            .clickable(noRipple, null, onClick = onOpen),
    ) {
        Box(
            Modifier
                .padding(end = 8.dp)
                .size(42.dp)
                .then(
                    if (onUser == null) Modifier else Modifier.combinedClickable(
                        noRipple, null,
                        onLongClick = {
                            (context.findActivity() as? FragmentActivity)?.let {
                                ImageViewDialog.newInstance(it, context.getString(R.string.avatar, name), avatar ?: "")
                            }
                        },
                        onClick = onUser,
                    )
                ),
        ) {
            // Fitted whole, not cropped, then clipped round, as the old row's card did.
            CoverImage(avatar, null, Modifier.size(42.dp), corner = 21.dp, scale = ImageView.ScaleType.FIT_CENTER)
        }
        Column(Modifier.weight(1f)) {
            Row {
                BasicText(
                    name.orEmpty(),
                    Modifier
                        .weight(1f, fill = false)
                        .alignByBaseline()
                        .padding(end = 4.dp)
                        .then(if (onUser == null) Modifier else Modifier.clickable(noRipple, null, onClick = onUser))
                        .padding(top = 1.dp),
                    style = viewText(Fonts.poppinsBold, 15.sp, colors.primary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                BasicText(
                    score,
                    Modifier.alignByBaseline().padding(end = 6.dp).alpha(0.8f),
                    style = viewText(Fonts.poppinsBold, 12.sp, colors.textPrimary),
                )
                BasicText(
                    "•",
                    Modifier.alignByBaseline().padding(end = 4.dp).alpha(0.6f),
                    style = viewText(Fonts.poppinsSemiBold, 16.sp, colors.textPrimary),
                )
                BasicText(
                    time,
                    Modifier.alignByBaseline().padding(end = 6.dp).alpha(0.6f),
                    style = viewText(Fonts.poppinsSemiBold, 12.sp, colors.textPrimary),
                )
            }
            BasicText(
                text,
                Modifier.padding(end = 4.dp),
                style = viewText(Fonts.poppinsSemiBold, 12.sp, colors.textPrimary),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (votes != null) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = ViewCenterVertically,
                ) {
                    @Composable
                    fun Vote(type: String, down: Boolean) {
                        val mine = votes.mine == type
                        Image(
                            painterResource(if (mine) R.drawable.ic_round_shift_24 else R.drawable.ic_round_shift_outline_24),
                            null,
                            Modifier
                                .padding(start = if (down) 4.dp else 12.dp)
                                .size(24.dp)
                                .alpha(if (mine) 1f else 0.6f)
                                .then(if (down) Modifier.rotate(180f) else Modifier)
                                .clickable(noRipple, null, enabled = !votes.busy) {
                                    onVote(if (mine) "NO_VOTE" else type)
                                }
                                .padding(2.dp),
                            colorFilter = iconTint,
                        )
                    }
                    Vote("UP_VOTE", down = false)
                    BasicText(
                        votes.total.toString(),
                        Modifier.padding(start = 4.dp).alpha(0.6f),
                        style = viewText(Fonts.poppinsSemiBold, 12.sp, colors.textPrimary),
                    )
                    Vote("DOWN_VOTE", down = true)
                }
            }
        }
    }
}

private fun Context.open(intent: Intent) = startActivity(intent)

/** An AniList review, which can be voted on from the list. */
class ReviewAdapter(private val review: Query.Review) : ComposeItem() {
    private val votes = ReviewVotes(review.rating, review.userRating)

    @Composable
    override fun Content() {
        val context = LocalContext.current
        val openUser = {
            context.open(Intent(context, ProfileActivity::class.java).putExtra("userId", review.user?.id))
        }
        ReviewRow(
            name = review.user?.name,
            avatar = review.user?.avatar?.medium,
            score = "[${review.score / 10.0f}]",
            time = ActivityItemBuilder.getDateTime(review.createdAt),
            text = review.summary,
            onOpen = { context.open(Intent(context, ReviewViewActivity::class.java).putExtra("review", review)) },
            onUser = openUser,
            votes = votes,
            onVote = { rate(context, it) },
        )
    }

    private fun rate(context: Context, rating: String) {
        votes.busy = true
        CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
            val result = Anilist.mutation.rateReview(review.id, rating)
            withContext(Dispatchers.Main) {
                if (result != null) {
                    val res = result.data.rateReview
                    review.rating = res.rating
                    review.ratingAmount = res.ratingAmount
                    review.userRating = res.userRating
                    votes.total = res.rating
                    votes.mine = res.userRating
                } else {
                    toast(context.getString(R.string.error_message, "response is null"))
                }
                votes.busy = false
            }
        }
    }
}

/** A MyAnimeList review, scraped: no votes, and no profile to open. */
class MALReviewAdapter(private val review: MALReview) : ComposeItem() {
    @Composable
    override fun Content() {
        val context = LocalContext.current
        ReviewRow(
            name = review.username ?: "Anonymous",
            avatar = review.avatarUrl ?: "",
            score = review.score?.let { "[$it]" } ?: "",
            time = review.dateUnix?.let { ActivityItemBuilder.getDateTime(it) } ?: "",
            text = review.review ?: "",
            onOpen = {
                context.open(Intent(context, MALReviewViewActivity::class.java).putExtra("mal_review", review))
            },
        )
    }
}

/** A Comick review, its avatar the reviewer's Gravatar (an identicon without an email). */
class ComickReviewAdapter(private val review: ComickReview) : ComposeItem() {
    @Composable
    override fun Content() {
        val context = LocalContext.current
        val email = review.email.orEmpty()
        val hash = if (email.isBlank()) "" else Hash.md5(email.trim().lowercase())
        val gravatar = if (hash.isBlank()) "https://www.gravatar.com/avatar/?d=identicon"
        else "https://www.gravatar.com/avatar/$hash?s=80&d=identicon"
        ReviewRow(
            name = review.username ?: "Anonymous",
            avatar = gravatar,
            score = review.rating?.let { "[$it]" } ?: "",
            time = review.createdAt?.let { ActivityItemBuilder.getDateTime(it) } ?: "",
            text = review.content ?: "",
            onOpen = {
                context.open(Intent(context, ComickReviewViewActivity::class.java).putExtra("comick_review", review))
            },
        )
    }
}
