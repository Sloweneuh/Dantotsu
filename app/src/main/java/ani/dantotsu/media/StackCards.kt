package ani.dantotsu.media

import android.content.Context
import android.view.ViewGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.ui.compose.ComposeRowHolder
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.ViewCenterHorizontally
import ani.dantotsu.ui.compose.ViewTheme
import ani.dantotsu.ui.compose.themeColor
import ani.dantotsu.ui.compose.viewText
import kotlin.math.roundToInt

/** A stack (MangaBaka, MAL, a Comick list) as its compact card shows it: covers, name, and a line under it. */
@Immutable
data class StackCardModel(
    val covers: List<String>,
    val name: String,
    /** Under the name ("by someone"), if anything. */
    val subtitle: String? = null,
)

/**
 * The compact stack card: the stack's fanned covers ([StackCovers]) in a 108×124 box, its name
 * centred under them, and an optional line under that. Laid out as the View card it replaces, with
 * 22dp of room around the covers for their tips, 16dp of that given back above and below and 8dp
 * at the sides (the row's own margins).
 */
@Composable
fun StackCompactCard(
    card: StackCardModel,
    motion: MediaCardMotion,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = LocalViewColors.current
    val fourteen = with(LocalDensity.current) { 14.dp.toSp() }
    val click by rememberUpdatedState(onClick)
    val longClick by rememberUpdatedState(onLongClick)
    Column(
        modifier
            // The card reaches 8dp under each neighbour: only its own part is its to tap.
            .tapInset(8.dp)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        motion.press()
                        motion.release(snap = tryAwaitRelease())
                    },
                    onTap = {
                        motion.release(snap = true)
                        click()
                    },
                    onLongPress = {
                        motion.release(snap = true)
                        longClick?.invoke()
                    },
                )
            }
            .tapInsetEnd(8.dp),
        horizontalAlignment = ViewCenterHorizontally,
    ) {
        Box(
            Modifier
                .cutVertically(16.dp)
                .padding(22.dp)
        ) {
            StackCovers(
                card.covers,
                Modifier
                    .graphicsLayer {
                        scaleX = motion.pressScale
                        scaleY = motion.pressScale
                    }
                    .size(108.dp, 124.dp),
            )
        }
        Column(
            Modifier.padding(start = 16.dp, end = 16.dp, bottom = 2.dp),
            horizontalAlignment = ViewCenterHorizontally,
        ) {
            val titleLayout = remember { arrayOfNulls<TextLayoutResult>(1) }
            Text(
                card.name,
                Modifier
                    .lineSpacingExtra((-4).dp) { titleLayout[0] }
                    .width(108.dp),
                style = viewText(Fonts.poppinsSemiBold, fourteen, colors.onBackground),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { titleLayout[0] = it },
            )
            if (card.subtitle != null) Text(
                card.subtitle,
                Modifier.alpha(0.58f),
                style = viewText(Fonts.poppins, fourteen, colors.textPrimary),
            )
        }
    }
}

/** A stack as its large card shows it. */
@Immutable
data class StackLargeCardModel(
    val covers: List<String>,
    val name: String,
    /** The description, spans and links kept; empty while it's still being read. */
    val description: CharSequence,
    /** Links in it open through this (in the app where it can) rather than in the browser. */
    val onLink: ((String) -> Unit)? = null,
    /** Links drawn in the theme's primary colour, as the View card's own link spans were. */
    val primaryLinks: Boolean = true,
    val entries: String,
    /** After the count: " entries", or MangaBaka's line of who made it, its votes and flags. */
    val detail: String,
    /** The detail is one line, ellipsized, taking the rest of the row. */
    val detailOneLine: Boolean = false,
)

/** The large stack card: [LargeCardShell] with the stack's covers, name, description and size. */
@Composable
fun StackLargeCard(
    card: StackLargeCardModel,
    motion: MediaCardMotion,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = LocalViewColors.current
    val fourteen = with(LocalDensity.current) { 14.dp.toSp() }
    val primary = themeColor(androidx.appcompat.R.attr.colorPrimary)
    val link = themeColor(android.R.attr.textColorLink)
    LargeCardShell(
        card.covers.firstOrNull(), motion, onClick, onLongClick, modifier,
        side = { StackCovers(card.covers, Modifier.padding(8.dp).size(128.dp, 160.dp)) },
    ) {
        // A single line that runs off the edge, as the View title's horizontal scrolling left it.
        Text(
            card.name,
            Modifier.fillMaxWidth(),
            style = viewText(Fonts.poppinsBold, fourteen, colors.textPrimary),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
        )
        Synopsis(
            card.description,
            linkColor = if (card.primaryLinks) primary else link,
            onLink = card.onLink,
            cutAtSixLines = false,
        )
        Row(Modifier.fillMaxWidth()) {
            Text(
                card.entries,
                Modifier.alpha(0.95f),
                style = viewText(Fonts.poppins, fourteen, colors.textPrimary),
            )
            Text(
                card.detail,
                Modifier
                    .padding(start = 6.dp)
                    .then(if (card.detailOneLine) Modifier.weight(1f, fill = false) else Modifier)
                    .alpha(0.58f),
                style = viewText(Fonts.poppins, fourteen, colors.textPrimary),
                maxLines = if (card.detailOneLine) 1 else Int.MAX_VALUE,
                overflow = if (card.detailOneLine) TextOverflow.Ellipsis else TextOverflow.Clip,
            )
        }
    }
}

/**
 * A list row drawn by Compose: by its own ComposeView in a RecyclerView, straight into the
 * screen's composition in an AdapterBridge (see [ComposeRowHolder]). Subclasses set it with [setRow].
 */
abstract class ComposeCardHolder(context: Context, width: Int, horizontalMargin: Int = 0) :
    RecyclerView.ViewHolder(ComposeView(context)), ComposeRowHolder {

    override var inCompose = false
    private var content by mutableStateOf<(@Composable () -> Unit)?>(null)

    val motion = MediaCardMotion()

    init {
        val px = (horizontalMargin * context.resources.displayMetrics.density).roundToInt()
        itemView.layoutParams = RecyclerView.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = px
            marginEnd = px
        }
    }

    @Composable
    override fun Row() {
        content?.invoke()
    }

    protected fun setRow(row: @Composable () -> Unit) {
        val themed: @Composable () -> Unit = { ViewTheme { row() } }
        content = themed
        if (!inCompose) (itemView as ComposeView).setContent(themed)
    }
}

/** A row holding a [StackCompactCard]; -8dp margins at the sides, as the View card's root had. */
class StackCardHolder(context: Context) : ComposeCardHolder(context, ViewGroup.LayoutParams.WRAP_CONTENT, -8) {
    fun show(card: StackCardModel, onClick: () -> Unit, onLongClick: (() -> Unit)? = null) = setRow {
        StackCompactCard(card, motion, onClick, onLongClick)
    }
}

/** A row holding a [StackLargeCard]. */
class StackLargeCardHolder(context: Context) : ComposeCardHolder(context, ViewGroup.LayoutParams.MATCH_PARENT) {
    fun show(card: StackLargeCardModel, onClick: () -> Unit, onLongClick: (() -> Unit)? = null) = setRow {
        StackLargeCard(card, motion, onClick, onLongClick)
    }
}
