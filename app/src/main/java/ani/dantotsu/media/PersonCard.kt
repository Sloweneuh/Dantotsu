package ani.dantotsu.media

import android.widget.ImageView
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.ui.compose.CoverImage
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.popIn
import ani.dantotsu.ui.compose.viewText

/**
 * The card for a character, a person, a studio or a source's search result (item_character as
 * was): a raised 102×154 cover with 22dp of room for its shadow (16dp of it given back above and
 * below, and at the sides by the row's -16dp margins), and under it the name on one line and,
 * if there is one, a dimmed italic caption in capitals.
 *
 * The name is cut with a two-dot leader, as a marquee TextView left alone was; with [scrolling]
 * it scrolls instead, and with [wrapped] it shows whole. [onCover] gets the cover's View, which a
 * tap hands to the page it opens.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PersonCard(
    title: String,
    caption: String?,
    cover: String?,
    transitionName: String?,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    scrolling: Boolean = false,
    wrapped: Boolean = false,
    coverLoader: CoverLoader = DefaultCoverLoader,
    onCover: (ImageView) -> Unit = {},
) {
    val colors = LocalViewColors.current
    val background = cardViewBackground()
    Box(
        modifier.combinedClickable(
            interactionSource = null,
            indication = null,
            onLongClick = onLongClick,
            onClick = onClick,
        )
    ) {
        Box(
            Modifier
                .cutVertically(16.dp)
                .padding(22.dp)
                .graphicsLayer {
                    // The CardView's 4dp elevation and 8dp translationZ.
                    shadowElevation = 12.dp.toPx()
                    shape = RoundedCornerShape(16.dp)
                    clip = true
                }
                .background(background)
                .size(102.dp, 154.dp)
        ) {
            CoverImage(cover, transitionName, Modifier.fillMaxSize(), load = coverLoader, onView = onCover)
        }
        Column(Modifier.padding(start = 24.dp, top = 160.dp, bottom = 8.dp).width(102.dp)) {
            val style = viewText(Fonts.poppins, 14.sp, colors.textPrimary)
            Text(
                if (wrapped || scrolling) title else twoDotEllipsized(title, style, 102.dp),
                style = style,
                maxLines = if (wrapped) Int.MAX_VALUE else 1,
                softWrap = wrapped,
                modifier = Modifier
                    // The whole name, not the cut one, for TalkBack and for finding the card by it.
                    .clearAndSetSemantics { text = AnnotatedString(title) }
                    .then(if (!wrapped && scrolling) Modifier.basicMarquee(iterations = Int.MAX_VALUE) else Modifier),
            )
            if (caption != null) Text(
                caption.uppercase(),
                style = viewText(Fonts.poppins, 12.sp, colors.textPrimary).copy(fontStyle = FontStyle.Italic),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.alpha(0.58f),
            )
        }
    }
}

/**
 * [text] cut to fit [width] on one line as a TextView set to marquee cuts it while it isn't
 * scrolling: what fits, then a two-dot leader (TruncateAt.END_SMALL's "‥").
 */
@Composable
private fun twoDotEllipsized(text: String, style: TextStyle, width: Dp): String {
    val measurer = rememberTextMeasurer()
    val max = with(LocalDensity.current) { width.toPx() }
    return remember(text, style, max) {
        fun fits(candidate: String) = measurer.measure(candidate, style, softWrap = false, maxLines = 1).size.width <= max
        if (fits(text)) return@remember text
        var low = 0
        var high = text.length
        while (low < high) {
            val mid = (low + high + 1) / 2
            if (fits(text.take(mid).trimEnd() + ELLIPSIS)) low = mid else high = mid - 1
        }
        text.take(low).trimEnd() + ELLIPSIS
    }
}

private const val ELLIPSIS = "\u2025"

/** A row holding a [PersonCard]. */
class PersonCardHolder(context: android.content.Context) :
    ComposeCardHolder(context, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, -16) {

    /** The cover's View, once composed: what a tap hands to the page it opens. */
    var cover: ImageView? = null
        private set

    private var binds by mutableIntStateOf(0)
    private var wrapped by mutableStateOf(false)

    /**
     * Shows a card. A tap calls [onClick] with the cover's View; [onLongClick] is the long press.
     * [toggleWrap] makes the long press show the whole name or one line again instead.
     */
    fun show(
        title: String,
        caption: String?,
        cover: String?,
        transitionName: String? = "characterCover",
        onClick: (ImageView?) -> Unit,
        onLongClick: (() -> Unit)? = null,
        scrolling: Boolean = false,
        toggleWrap: Boolean = false,
        coverLoader: CoverLoader = DefaultCoverLoader,
        /** For a cover with its own gestures (a source's result opens in the browser on a long press). */
        onCoverView: (ImageView) -> Unit = {},
    ) {
        binds++
        val bind = binds
        setRow {
            PersonCard(
                title, caption, cover, transitionName,
                onClick = { onClick(this.cover) },
                onLongClick = if (toggleWrap) ({ wrapped = !wrapped }) else onLongClick,
                // Popped in on each bind, as setAnimation did.
                modifier = Modifier.popIn(bind),
                scrolling = scrolling,
                wrapped = wrapped,
                coverLoader = coverLoader,
                onCover = {
                    this.cover = it
                    onCoverView(it)
                },
            )
        }
    }
}
