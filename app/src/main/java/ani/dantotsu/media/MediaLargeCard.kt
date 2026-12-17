package ani.dantotsu.media

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Rect
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.PopupWindow
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ripple
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.blurImage
import ani.dantotsu.ui.compose.CoverImage
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.ViewCenterVertically
import ani.dantotsu.ui.compose.ViewTheme
import ani.dantotsu.ui.compose.themeColor
import ani.dantotsu.ui.compose.toAnnotatedString
import ani.dantotsu.ui.compose.viewText
import ani.dantotsu.util.materialDialog
import kotlin.math.roundToInt

/** The badge at the top of a large card's cover: a source or language, with its icon if it has one. */
@Immutable
data class CoverLabel(val text: String, @DrawableRes val icon: Int? = null)

/** A large card's progress line: "12 | 24 episodes", the user's part in the secondary colour. */
@Immutable
data class LargeProgress(val progress: String, val total: String, val unit: String)

/**
 * What a large media card shows, worked out by its list, as [MediaCardModel] is for the compact
 * card. Whatever is null is left out, the space it took with it.
 */
@Immutable
data class MediaLargeCardModel(
    val cover: String?,
    val coverTransition: String?,
    /** The picture blurred behind the card: the banner, or the cover where there's none. */
    val banner: String?,
    val title: String,
    val score: String?,
    val userScored: Boolean = false,
    val airing: Airing? = null,
    val fromMangaUpdates: Boolean = false,
    val label: CoverLabel? = null,
    /** The status line under the title ("RELEASING"), set in capitals. */
    val status: String? = null,
    /** The synopsis, spans and links kept. Null leaves its box out; empty keeps it, blank. */
    val synopsis: CharSequence? = null,
    val progress: LargeProgress? = null,
    val typeLabel: String? = null,
    @DrawableRes val typeIcon: Int = R.drawable.ic_round_import_contacts_24,
    /** A note behind the status line's info button (MAL's intro), shown in a bubble. */
    val info: String? = null,
)

/**
 * The large media card: the banner blurred across the top behind a gradient into the card's
 * surface, the cover with its badges, and beside it on a scrim the title, status, a synopsis that
 * scrolls in its own box, the progress and the kind of work. Laid out as the View card it
 * replaces was; its 8dp margin is padding here, so the card's shadow stays inside the row.
 */
@Composable
fun MediaLargeCard(
    card: MediaLargeCardModel,
    motion: MediaCardMotion,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    coverLoader: CoverLoader = DefaultCoverLoader,
    onCover: (ImageView) -> Unit = {},
) {
    val colors = LocalViewColors.current
    val density = LocalDensity.current
    // The View card's text sizes were in dp, not sp, except the synopsis and the small caps lines.
    val fourteen = with(density) { 14.dp.toSp() }
    val cardBackground = cardViewBackground()
    val textPrimary = colors.textPrimary
    LargeCardShell(
        card.banner, motion, onClick, onLongClick, modifier,
        side = {
            Box(Modifier.padding(8.dp)) {
                Box(
                    Modifier
                        .graphicsLayer {
                            shadowElevation = 5.dp.toPx()
                            shape = RoundedCornerShape(16.dp)
                            clip = true
                        }
                        .background(cardBackground)
                        .size(108.dp, 160.dp)
                ) {
                    CoverImage(card.cover, card.coverTransition, Modifier.fillMaxSize(), load = coverLoader) { view ->
                        view.setTag(R.id.cover_badges, motion)
                        onCover(view)
                    }
                    val badges = Modifier.graphicsLayer { alpha = motion.badgeAlpha }
                    if (card.score != null) ScoreBadge(card.score, card.userScored, badges.align(Alignment.BottomEnd))
                    val badgeFill = if (card.userScored) themeColor(com.google.android.material.R.attr.colorTertiary) else colors.primary
                    val badgeShape = RoundedCornerShape(topEnd = 16.dp, bottomStart = 16.dp)
                    if (card.fromMangaUpdates) Box(
                        badges
                            .align(Alignment.TopEnd)
                            .background(badgeFill, badgeShape)
                            .padding(horizontal = 5.dp, vertical = 4.dp)
                    ) {
                        Image(
                            painterResource(R.drawable.ic_mangaupdates), null, Modifier.size(16.dp),
                            colorFilter = ColorFilter.tint(colors.onPrimary),
                        )
                    }
                    card.label?.let { label ->
                        Row(
                            badges
                                .align(Alignment.TopEnd)
                                .background(badgeFill, badgeShape)
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (label.icon != null) Image(
                                painterResource(label.icon), null,
                                Modifier
                                    .padding(end = 3.dp)
                                    .size(13.dp),
                                colorFilter = ColorFilter.tint(colors.onPrimary),
                            )
                            Text(label.text, style = viewText(Fonts.poppinsBold, 12.sp, colors.onPrimary))
                        }
                    }
                }
                card.airing?.let { airing ->
                    Box(
                        Modifier
                            .align(Alignment.BottomStart)
                            .size(16.dp)
                            .graphicsLayer {
                                alpha = 0.8f * motion.badgeAlpha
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
        },
    ) {
        Text(
            card.title,
            Modifier.fillMaxWidth(),
            style = viewText(Fonts.poppinsBold, fourteen, textPrimary),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        // There even when empty, as the View card's row was: its 2dp of padding stays.
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (card.status != null) Text(
                card.status.uppercase(),
                Modifier
                    .weight(1f)
                    .alpha(0.66f),
                style = viewText(Fonts.poppinsSemiBold, 11.sp, textPrimary, 0.03.em),
            )
            if (card.info != null) InfoButton(card.info)
        }
        if (card.synopsis != null) Synopsis(card.synopsis)
        card.progress?.let { progress ->
            Row {
                Text(
                    progress.progress,
                    Modifier.alpha(0.95f),
                    style = viewText(Fonts.poppins, fourteen, themeColor(com.google.android.material.R.attr.colorSecondary)),
                )
                Text(
                    " | " + progress.total + progress.unit,
                    Modifier.alpha(0.58f),
                    style = viewText(Fonts.poppins, fourteen, textPrimary),
                )
            }
        }
        if (card.typeLabel != null) Row(Modifier.padding(bottom = 4.dp)) {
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
                style = viewText(Fonts.poppinsSemiBold, 11.sp, textPrimary, 0.03.em),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * A large card's frame, shared by media and stack cards: the banner blurred across the top behind
 * a gradient into the card's surface, [side] (the cover) and beside it on a scrim [text]. Laid
 * out as the View cards were; their 8dp margin is padding here, so the shadow stays inside the row.
 * The whole card gives a little when pressed.
 */
@Composable
internal fun LargeCardShell(
    banner: String?,
    motion: MediaCardMotion,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier,
    side: @Composable () -> Unit,
    text: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalViewColors.current
    val density = LocalDensity.current
    val click by rememberUpdatedState(onClick)
    val longClick by rememberUpdatedState(onLongClick)
    val rise = with(density) { 16.dp.toPx() }
    // The entrance plays on the card's contents, each about its own centre; the card stays put.
    val entering: GraphicsLayerScope.() -> Unit = {
        alpha = motion.entrance
        scaleX = motion.entranceScale
        scaleY = motion.entranceScale
        translationY = rise * motion.entranceRise
    }
    Box(modifier.padding(8.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = motion.pressScale
                    scaleY = motion.pressScale
                    shadowElevation = 2.dp.toPx()
                    shape = RoundedCornerShape(28.dp)
                    clip = true
                }
                .background(colors.surface)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            motion.press(LARGE_PRESSED_SCALE)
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
        ) {
            BannerImage(
                banner,
                Modifier
                    .graphicsLayer(entering)
                    .fillMaxWidth()
                    .height(210.dp)
            )
            Box(
                Modifier
                    .graphicsLayer(entering)
                    .fillMaxWidth()
                    .height(211.dp)
                    .background(Brush.verticalGradient(listOf(colorResource(R.color.nav_bg_inv), colors.surface)))
            )
            Row(
                Modifier
                    .graphicsLayer(entering)
                    .fillMaxWidth()
                    .heightIn(min = 211.dp)
                    .padding(8.dp),
                verticalAlignment = ViewCenterVertically,
            ) {
                side()
                Column(
                    Modifier
                        .padding(start = 6.dp)
                        .weight(1f, fill = false)
                        .width(IntrinsicSize.Max)
                        .background(colorResource(R.color.text_scrim), RoundedCornerShape(16.dp))
                        .padding(12.dp),
                    content = text,
                )
            }
        }
    }
}

/**
 * The synopsis: 80dp tall whatever its length, scrolling inside that, its links opening on a tap.
 * A touch on it keeps the list from taking the gesture, so a drag scrolls the synopsis rather than
 * the list, as the View card's did.
 */
@Composable
internal fun Synopsis(
    text: CharSequence,
    linkColor: androidx.compose.ui.graphics.Color = themeColor(android.R.attr.textColorLink),
    onLink: ((String) -> Unit)? = null,
    /** Cut at six lines with an ellipsis, as the media card's synopsis was; the stack card's scrolls through it all. */
    cutAtSixLines: Boolean = true,
) {
    val colors = LocalViewColors.current
    val view = LocalView.current
    val annotated = remember(text, linkColor) { text.toAnnotatedString(linkColor, onLink) }
    // Another work in this row starts at the top of its synopsis.
    key(text) {
        val scroll = rememberScrollState()
        Box(
            Modifier
                .fillMaxWidth()
                .height(80.dp)
                .padding(top = 4.dp)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        // In a RecyclerView, keep the list from taking a drag that starts here.
                        view.parent?.requestDisallowInterceptTouchEvent(true)
                        val mouse = down.type == PointerType.Mouse
                        var dragging = false
                        var last = down.position.y
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            // Compose's own scrolling ignores a mouse drag, which the View card's
                            // synopsis followed: follow it here, as WSA users scroll it that way.
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (mouse && change != null && change.pressed) {
                                val dy = change.position.y - last
                                if (!dragging && kotlin.math.abs(change.position.y - down.position.y) > viewConfiguration.touchSlop) dragging = true
                                if (dragging) {
                                    scroll.dispatchRawDelta(-dy)
                                    change.consume()
                                }
                                last = change.position.y
                            }
                        } while (event.changes.any { it.pressed })
                        view.parent?.requestDisallowInterceptTouchEvent(false)
                    }
                }
                .verticalScroll(scroll)
        ) {
            Text(
                annotated,
                Modifier
                    .fillMaxWidth()
                    .alpha(0.9f),
                style = viewText(Fonts.poppins, 12.sp, colors.textPrimary),
                maxLines = if (cutAtSixLines) 6 else Int.MAX_VALUE,
                overflow = if (cutAtSixLines) TextOverflow.Ellipsis else TextOverflow.Clip,
            )
        }
    }
}

/** The info button on the status line, showing [text] in a speech bubble pointing at it. */
@Composable
private fun InfoButton(text: String) {
    val context = LocalContext.current
    val at = remember { arrayOfNulls<LayoutCoordinates>(1) }
    Box(
        Modifier
            .padding(start = 8.dp)
            .size(36.dp)
            .onGloballyPositioned { at[0] = it }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false),
            ) {
                val activity = context.findActivity() ?: return@clickable
                val bounds = at[0]?.takeIf { it.isAttached }?.boundsInWindow() ?: return@clickable
                showInfoBubble(
                    activity,
                    Rect(bounds.left.roundToInt(), bounds.top.roundToInt(), bounds.right.roundToInt(), bounds.bottom.roundToInt()),
                    text,
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painterResource(R.drawable.ic_round_info_24), stringResource(R.string.info),
            Modifier.size(24.dp),
            colorFilter = ColorFilter.tint(themeColor(androidx.appcompat.R.attr.colorControlNormal)),
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * [text] in a speech bubble over [anchor] (its bounds in the window), or under it where there's
 * no room above; a plain dialog if the bubble can't be shown.
 */
fun showInfoBubble(activity: Activity, anchor: Rect, text: String) {
    if (activity.isFinishing) return
    try {
        val popupView = LayoutInflater.from(activity).inflate(R.layout.speech_bubble_popup, null)
        val popupText = popupView.findViewById<TextView>(R.id.popupText)
        popupText.text = text
        popupText.background?.mutate()?.alpha = (0.85f * 255).toInt()
        val popup = PopupWindow(popupView, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, true)
        popup.isOutsideTouchable = true
        popup.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
        popupView.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val pw = popupView.measuredWidth
        val ph = popupView.measuredHeight
        val arrowTop = popupView.findViewById<ImageView>(R.id.popupArrowTop)
        val arrowBottom = popupView.findViewById<ImageView>(R.id.popupArrowBottom)
        val x = anchor.centerX() - pw / 2
        // Above the button, its arrow pointing down; below it, the arrow turned to point up.
        val above = anchor.top - ph > 0
        arrowTop?.visibility = if (above) View.GONE else View.VISIBLE
        arrowBottom?.visibility = if (above) View.VISIBLE else View.GONE
        arrowBottom?.rotation = 0f
        arrowTop?.rotation = 180f
        val y = if (above) anchor.top - ph else anchor.bottom
        popup.showAtLocation(activity.window.decorView, Gravity.NO_GRAVITY, x, y)
    } catch (e: Exception) {
        runCatching {
            activity.materialDialog()
                .setTitle(activity.getString(R.string.info))
                .setMessage(text)
                .setPositiveButton(android.R.string.ok, null)
                .show()
        }
    }
}

/** The card's banner, blurred by [blurImage] as the View card's was. */
@Composable
private fun BannerImage(url: String?, modifier: Modifier) {
    AndroidView(
        factory = { ImageView(it).apply { scaleType = ImageView.ScaleType.CENTER_CROP } },
        modifier = modifier,
        update = { view ->
            if (view.getTag(R.id.cover_url) == (url ?: NO_BANNER)) return@AndroidView
            view.setTag(R.id.cover_url, url ?: NO_BANNER)
            if (url == null) view.setImageDrawable(null) else blurImage(view, url)
        },
    )
}

private const val NO_BANNER = "\u0000"
private const val LARGE_PRESSED_SCALE = 0.98f

/**
 * A list row holding a [MediaLargeCard], for any adapter that shows large cards; bound by [show]
 * as [MediaCardHolder] is.
 */
class MediaLargeCardHolder(context: Context) :
    RecyclerView.ViewHolder(ComposeView(context)), ani.dantotsu.ui.compose.ComposeRowHolder {

    override var inCompose = false
    private var content by mutableStateOf<(@Composable () -> Unit)?>(null)

    @Composable
    override fun Row() {
        content?.invoke()
    }

    val motion = MediaCardMotion()

    /** The cover's View, once composed: what a tap hands to the page it opens. */
    var cover: ImageView? = null
        private set

    private var lastClick = 0L

    init {
        itemView.layoutParams = RecyclerView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
    }

    /** Shows [card]; a tap calls [onClick] with the cover's View, once a second at most. */
    fun show(
        card: MediaLargeCardModel,
        onClick: (ImageView?) -> Unit,
        onLongClick: (() -> Unit)? = null,
        coverLoader: CoverLoader = DefaultCoverLoader,
    ) {
        val row: @Composable () -> Unit = {
            ViewTheme {
                MediaLargeCard(
                    card, motion,
                    onClick = {
                        val now = android.os.SystemClock.elapsedRealtime()
                        if (now - lastClick >= 1000) {
                            lastClick = now
                            onClick(cover)
                        }
                    },
                    onLongClick = onLongClick,
                    coverLoader = coverLoader,
                    onCover = { cover = it },
                )
            }
        }
        content = row
        // Drawn by its own ComposeView only in a RecyclerView; a bridge draws [Row] itself.
        if (!inCompose) (itemView as ComposeView).setContent(row)
    }
}

/**
 * A description as a large card's synopsis: its HTML read, its web addresses made links. Null
 * when there's nothing to show, which the caller turns into its placeholder or a blank box.
 */
fun htmlSynopsis(raw: String?): CharSequence? {
    if (raw.isNullOrBlank()) return null
    val parsed = androidx.core.text.HtmlCompat.fromHtml(raw, androidx.core.text.HtmlCompat.FROM_HTML_MODE_LEGACY)
    if (parsed.isBlank() || parsed.toString() == "null") return null
    return android.text.SpannableString(parsed).also {
        android.text.util.Linkify.addLinks(it, android.text.util.Linkify.WEB_URLS)
    }
}

/** Opens [media]'s page, its cover flying there from [cover] when there is one. */
fun openMediaDetails(context: Context, media: Media, cover: View?, extras: (android.content.Intent) -> Unit = {}) {
    val name = cover?.let { androidx.core.view.ViewCompat.getTransitionName(it) }
    val activity = context.findActivity()
    val options = if (activity != null && cover != null && name != null) {
        androidx.core.app.ActivityOptionsCompat.makeSceneTransitionAnimation(activity, cover, name).toBundle()
    } else null
    context.startActivity(
        android.content.Intent(context, MediaDetailsActivity::class.java)
            .putExtra("media", media as java.io.Serializable)
            .putExtra("transitionName", name)
            .also(extras),
        options,
    )
}

/** [media]'s list editor, unless one is already open. */
fun openMediaListEditor(context: Context, media: Media) {
    val activity = (context.findActivity() ?: ani.dantotsu.currActivity()) as? androidx.fragment.app.FragmentActivity ?: return
    if (activity.supportFragmentManager.findFragmentByTag("list") == null) {
        MediaListDialogSmallFragment.newInstance(media).show(activity.supportFragmentManager, "list")
    }
}
