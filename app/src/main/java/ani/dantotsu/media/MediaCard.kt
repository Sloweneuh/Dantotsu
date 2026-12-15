package ani.dantotsu.media

import android.animation.ValueAnimator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.ImageView
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import ani.dantotsu.R
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.ui.compose.CoverImage
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.themeColor
import ani.dantotsu.ui.compose.viewText

/** Whether a work is still coming out, as the dot on its cover's corner says. */
enum class Airing { ONGOING, HIATUS }

/**
 * What a compact media card shows, worked out from a [Media] by its list: plain values, so the
 * card itself knows nothing of where they came from.
 */
@Immutable
data class MediaCardModel(
    val cover: String?,
    /** The cover's shared-element name, so it flies to its page and back to this card. */
    val coverTransition: String?,
    val title: String,
    /** The score as shown ("8.4"): the user's own when they gave one, else the average. */
    val score: String,
    val userScored: Boolean,
    /** The user's progress, or null for a card without the progress line (favourites). */
    val progress: String?,
    /** What follows the progress: " | released | total", " | total". */
    val total: String,
    /** The line under it saying what the work is to this list (a relation, its kind), if any. */
    val typeLabel: String?,
    @DrawableRes val typeIcon: Int,
    val airing: Airing?,
    /** Whether it comes from MangaUpdates, badged on its cover. */
    val fromMangaUpdates: Boolean,
)

/**
 * A compact card's motion, kept by whatever holds the card (a list row) rather than by the
 * composition, which a recycled row starts again: its entrance, the cover shrinking while pressed,
 * and the badges fading while the cover is away on its page.
 */
class MediaCardMotion : CoverBadgeHost {
    var entrance by mutableFloatStateOf(1f)
        private set
    var pressScale by mutableFloatStateOf(1f)
        private set
    var badgeAlpha by mutableFloatStateOf(1f)
        private set

    private var entering: ValueAnimator? = null
    private var pressing: ValueAnimator? = null
    private var fading: ValueAnimator? = null

    private fun animate(from: Float, to: Float, ms: Long, interpolator: android.animation.TimeInterpolator, set: (Float) -> Unit) =
        ValueAnimator.ofFloat(from, to).apply {
            duration = ms
            this.interpolator = interpolator
            addUpdateListener { set(it.animatedValue as Float) }
            start()
        }

    /** Fades the card in from slightly smaller, or puts it straight where it belongs. */
    fun enter(animated: Boolean) {
        entering?.cancel()
        entering = null
        if (!animated) {
            entrance = 1f
            return
        }
        entrance = 0f
        val speed = PrefManager.getVal<Float>(PrefName.AnimationSpeed)
        entering = animate(0f, 1f, (ENTRANCE_MS * speed).toLong(), DecelerateInterpolator(1.8f)) { entrance = it }
    }

    /** A recycled card coming out of the pool whole. */
    fun reset() {
        enter(false)
        pressing?.cancel()
        pressScale = 1f
    }

    fun press() {
        if (!PrefManager.getVal<Boolean>(PrefName.LayoutAnimations)) return
        pressing?.cancel()
        pressing = animate(pressScale, PRESSED_SCALE, 120, DecelerateInterpolator()) { pressScale = it }
    }

    /**
     * Back to full size: sprung, for a touch that turned into a scroll; at once, for a tap, whose
     * page's cover flight starts from wherever this cover is at that instant.
     */
    fun release(snap: Boolean) {
        pressing?.cancel()
        if (snap || pressScale == 1f) {
            pressScale = 1f
            return
        }
        pressing = animate(pressScale, 1f, 220, OvershootInterpolator(2f)) { pressScale = it }
    }

    override fun hideBadges() {
        fading?.cancel()
        fading = animate(badgeAlpha, 0f, CoverBadgeTransitions.BADGE_FADE_MS, DecelerateInterpolator()) { badgeAlpha = it }
    }

    override fun showBadges() {
        fading?.cancel()
        val speed = PrefManager.getVal<Float>(PrefName.AnimationSpeed)
        fading = animate(badgeAlpha, 1f, (CoverBadgeTransitions.BADGE_FADE_MS * 1.5f * speed).toLong(), DecelerateInterpolator()) {
            badgeAlpha = it
        }
    }

    private companion object {
        const val ENTRANCE_MS = 260L
        const val ENTRANCE_SCALE = 0.9f
        const val PRESSED_SCALE = 0.94f
    }

    internal val entranceScale get() = ENTRANCE_SCALE + (1f - ENTRANCE_SCALE) * entrance
}

/**
 * The compact media card: a 102×154 cover with its score, source and airing badges, and the
 * title, progress and kind underneath. Laid out as the View card it replaces was, down to the
 * cover's 22dp of room for its shadow with 16dp of that given back above, below and at the sides
 * (the row's own margins of -16dp).
 *
 * [onCover] receives the cover's View, which a tap hands to the page it opens.
 */
@Composable
fun MediaCompactCard(
    card: MediaCardModel,
    motion: MediaCardMotion,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    onCover: (ImageView) -> Unit = {},
) {
    val colors = LocalViewColors.current
    val density = LocalDensity.current
    // The View card's text sizes were in dp, not sp: they don't follow the system font size.
    val fourteen = with(density) { 14.dp.toSp() }
    val cardBackground = cardViewBackground()
    Column(
        modifier.pointerInput(Unit) {
            detectTapGestures(
                onPress = {
                    motion.press()
                    motion.release(snap = tryAwaitRelease())
                },
                onTap = {
                    motion.release(snap = true)
                    onClick()
                },
                onLongPress = {
                    motion.release(snap = true)
                    onLongClick()
                },
            )
        },
        horizontalAlignment = ViewCenterHorizontally,
    ) {
        Box(
            Modifier
                .cutVertically(16.dp)
                .graphicsLayer {
                    alpha = motion.entrance
                    scaleX = motion.entranceScale
                    scaleY = motion.entranceScale
                }
                .padding(22.dp)
        ) {
            Box(
                Modifier
                    .graphicsLayer {
                        scaleX = motion.pressScale
                        scaleY = motion.pressScale
                        shadowElevation = 5.dp.toPx()
                        shape = RoundedCornerShape(16.dp)
                        clip = true
                    }
                    .background(cardBackground)
                    .size(102.dp, 154.dp)
            ) {
                CoverImage(card.cover, card.coverTransition, Modifier.fillMaxSize()) { view ->
                    view.setTag(R.id.cover_badges, motion)
                    onCover(view)
                }
                ScoreBadge(card, Modifier.align(Alignment.BottomEnd).graphicsLayer { alpha = motion.badgeAlpha })
                if (card.fromMangaUpdates) Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .graphicsLayer { alpha = motion.badgeAlpha }
                        .background(colors.primary, RoundedCornerShape(topEnd = 16.dp, bottomStart = 16.dp))
                        .padding(horizontal = 5.dp, vertical = 4.dp)
                ) {
                    Image(
                        painterResource(R.drawable.ic_mangaupdates), null, Modifier.size(16.dp),
                        colorFilter = ColorFilter.tint(colors.onPrimary),
                    )
                }
            }
            card.airing?.let { airing ->
                // It hangs off the cover's corner, so it shrinks about the cover's centre with it.
                val origin = TransformOrigin(51f / 16f, (77f - 138f) / 16f)
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .size(16.dp)
                        .graphicsLayer {
                            scaleX = motion.pressScale
                            scaleY = motion.pressScale
                            transformOrigin = origin
                            alpha = motion.badgeAlpha
                            shadowElevation = 6.dp.toPx()
                            shape = CircleShape
                            clip = true
                        }
                        .background(cardBackground)
                        .background(if (airing == Airing.HIATUS) HiatusFill else OngoingFill, CircleShape)
                        .border(2.dp, if (airing == Airing.HIATUS) HiatusStroke else OngoingStroke, CircleShape)
                )
            }
        }
        Column(
            Modifier
                .graphicsLayer {
                    alpha = motion.entrance
                    scaleX = motion.entranceScale
                    scaleY = motion.entranceScale
                }
                .padding(start = 16.dp, end = 16.dp, bottom = 2.dp)
        ) {
            val titleLayout = remember { arrayOfNulls<TextLayoutResult>(1) }
            Text(
                card.title,
                Modifier
                    .padding(top = 2.dp)
                    .lineSpacingExtra(-4.dp) { titleLayout[0] }
                    .width(108.dp),
                style = viewText(Fonts.poppinsSemiBold, fourteen, colors.onBackground),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { titleLayout[0] = it },
            )
            if (card.progress != null) Row {
                Text(card.progress, style = viewText(Fonts.poppins, fourteen, themeColor(com.google.android.material.R.attr.colorSecondary)))
                Text(card.total, Modifier.alpha(0.58f), style = viewText(Fonts.poppins, fourteen, colors.textPrimary))
            }
            if (card.typeLabel != null) Row {
                Image(
                    painterResource(card.typeIcon), null,
                    Modifier
                        .size(18.dp)
                        .alpha(0.58f),
                    colorFilter = ColorFilter.tint(themeColor(androidx.appcompat.R.attr.colorControlNormal)),
                )
                Text(
                    card.typeLabel.uppercase(),
                    Modifier
                        .alpha(0.58f)
                        .padding(horizontal = 4.dp),
                    style = viewText(Fonts.poppinsSemiBold, 11.sp, colors.textPrimary, 0.03.em),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ScoreBadge(card: MediaCardModel, modifier: Modifier) {
    val colors = LocalViewColors.current
    val fill = if (card.userScored) themeColor(com.google.android.material.R.attr.colorTertiary) else colors.primary
    Row(
        modifier
            .background(fill, RoundedCornerShape(topStart = 20.dp))
            .padding(start = 8.dp, end = 6.dp)
            .height(IntrinsicSize.Min)
    ) {
        Text(
            card.score,
            Modifier.padding(start = 2.dp, top = 2.dp),
            style = viewText(Fonts.poppinsBold, 12.sp, colors.onPrimary),
        )
        Image(
            painterResource(R.drawable.ic_round_star_24), null,
            Modifier
                .width(12.dp)
                .fillMaxHeight(),
            colorFilter = ColorFilter.tint(colors.onPrimary),
        )
    }
}

/** A CardView's own background where none is set: white on a light theme, dark grey on a dark one. */
@Composable
private fun cardViewBackground(): Color {
    val background = themeColor(android.R.attr.colorBackground)
    val hsl = FloatArray(3).also { ColorUtils.colorToHSL(background.toArgb(), it) }
    return if (hsl[2] > 0.5f) Color.White else Color(0xFF424242)
}

private val OngoingFill = Color(0xFF6BF170)
private val OngoingStroke = Color(0xFF208358)
private val HiatusFill = Color(0xFFFFB86B)
private val HiatusStroke = Color(0xFFC46300)

/** Centres as a LinearLayout's `gravity="center_horizontal"` does, the odd pixel going right. */
private val ViewCenterHorizontally = Alignment.Horizontal { size, space, _ -> (space - size) / 2 }

/** Takes [cut] off the top and bottom of the space this takes, drawing over it: a negative margin. */
private fun Modifier.cutVertically(cut: Dp) = layout { measurable, constraints ->
    val px = cut.roundToPx()
    val placeable = measurable.measure(constraints)
    layout(placeable.width, (placeable.height - 2 * px).coerceAtLeast(0)) { placeable.place(0, -px) }
}

/**
 * A TextView's `lineSpacingExtra`: every line but the last moves the ones after it by [extra].
 * [layout] gives the text's layout, as its `onTextLayout` last reported it; the text is drawn in
 * bands, one per line, each shifted by the spacing above it.
 */
private fun Modifier.lineSpacingExtra(extra: Dp, layout: () -> TextLayoutResult?) =
    this
        .layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            val lines = layout()?.lineCount ?: 1
            val shift = extra.roundToPx() * (lines - 1)
            layout(placeable.width, placeable.height + shift) { placeable.place(0, 0) }
        }
        .drawWithContent {
            val text = layout()
            if (text == null || text.lineCount < 2) {
                drawContent()
                return@drawWithContent
            }
            val step = extra.roundToPx().toFloat()
            for (line in 0 until text.lineCount) {
                val top = if (line == 0) Float.NEGATIVE_INFINITY else text.getLineTop(line)
                val bottom = if (line == text.lineCount - 1) Float.POSITIVE_INFINITY else text.getLineBottom(line)
                translate(top = step * line) {
                    clipRect(top = top.coerceAtLeast(-1e6f), bottom = bottom.coerceAtMost(1e6f)) {
                        this@drawWithContent.drawContent()
                    }
                }
            }
        }
