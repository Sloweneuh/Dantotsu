package ani.dantotsu.settings

import android.content.Intent
import android.widget.ImageView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.media.findActivity
import ani.dantotsu.media.openWithCover
import ani.dantotsu.notifications.subscription.SubscriptionHelper
import ani.dantotsu.ui.compose.ComposeItem
import ani.dantotsu.ui.compose.CoverImage
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.viewText
import com.xwray.groupie.GroupieAdapter

private val CoverShape = RoundedCornerShape(16.dp)

/**
 * A media in a settings list (subscriptions, media hidden from lists): its cover, name and a
 * remove button. Tapping it opens the media, its cover flying there.
 */
@Composable
fun MediaEntryRow(name: String, cover: String?, mediaId: Int?, onRemove: () -> Unit) {
    val context = LocalContext.current
    val noRipple = remember { MutableInteractionSource() }
    val coverView = remember { arrayOfNulls<ImageView>(1) }
    Row(
        Modifier
            .padding(horizontal = 8.dp)
            .fillMaxWidth()
            .clickable(noRipple, null) {
                val id = mediaId ?: return@clickable
                openWithCover(
                    context.findActivity() ?: context,
                    Intent(context, MediaDetailsActivity::class.java).putExtra("mediaId", id),
                    coverView[0],
                )
            },
        verticalAlignment = ViewCenter,
    ) {
        Box(
            Modifier
                .padding(16.dp)
                .clip(CoverShape)
                .background(colorResource(R.color.bg_white)),
        ) {
            CoverImage(cover, "mediaCover", Modifier.size(108.dp, 160.dp), corner = 16.dp, onView = { coverView[0] = it })
        }
        BasicText(
            name,
            Modifier.weight(1f),
            style = viewText(Fonts.poppinsSemiBold, 16.sp, LocalViewColors.current.textPrimary),
        )
        Image(
            painterResource(R.drawable.ic_round_close_24),
            stringResource(R.string.delete),
            Modifier
                .padding(end = 8.dp)
                .size(28.dp)
                .clickable(noRipple, null, onClick = onRemove),
            colorFilter = ColorFilter.tint(LocalViewColors.current.onBackground),
        )
    }
}

/** A media hidden from lists; [entry] is `id||cover||name`, as the preference stores it. */
class MediaExcludeItem(
    private val entry: String,
    private val adapter: GroupieAdapter,
    private val onRemoved: (String) -> Unit
) : ComposeItem() {
    @Composable
    override fun Content() {
        val parts = entry.split("||", limit = 3)
        val id = parts[0]
        MediaEntryRow(
            name = parts.getOrElse(2) { id },
            cover = parts.getOrElse(1) { "" }.ifBlank { null },
            mediaId = id.toIntOrNull(),
        ) {
            adapter.remove(this)
            onRemoved(entry)
        }
    }
}

/** One subscription under its source in the subscriptions sheet. */
class SubscriptionItem(
    val id: Int,
    private val media: SubscriptionHelper.Companion.SubscribeMedia,
    private val adapter: GroupieAdapter,
    private val onItemRemoved: (Int) -> Unit
) : ComposeItem() {
    @Composable
    override fun Content() {
        MediaEntryRow(media.name, media.image, media.id) {
            SubscriptionHelper.deleteSubscription(id, true)
            adapter.remove(this)
            onItemRemoved(id)
        }
    }
}
