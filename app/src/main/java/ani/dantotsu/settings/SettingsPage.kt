package ani.dantotsu.settings

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.view.View
import android.widget.ImageView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.transition.doOnEnd
import androidx.core.view.doOnPreDraw
import ani.dantotsu.R
import ani.dantotsu.media.MediaPanes
import ani.dantotsu.navBarHeight
import ani.dantotsu.others.PatternBackgroundView
import ani.dantotsu.statusBarHeight
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.ViewTheme
import ani.dantotsu.ui.compose.viewText
import kotlinx.coroutines.launch

/**
 * How a settings page's header is laid out: its title and icon, and the few measurements that
 * differ from page to page (kept, so no page moves by a pixel).
 *
 * @param sidePadding the page's own inset from the window's sides, under everything.
 * @param backInset the back and search buttons' inset inside that; negative pulls them outwards.
 * @param iconCentred the icon centred against the title rather than at the top of the row.
 * @param topInset whether the page starts below the status bar.
 * @param search whether the header has the settings search button.
 */
class PageHeader(
    val title: String,
    val icon: Int,
    val sidePadding: Dp = 0.dp,
    val backInset: Dp = 16.dp,
    val titleSize: TextUnit = 28.sp,
    val titleMargin: PaddingValues = PaddingValues(32.dp),
    val iconMargin: PaddingValues = PaddingValues(start = 24.dp, top = 24.dp, end = 44.dp, bottom = 44.dp),
    val iconCentred: Boolean = false,
    val topInset: Boolean = true,
    val search: Boolean = true,
)

/**
 * Scrolls a Compose settings page to one of its rows, for the settings search: set on the page's
 * own View (see [SettingsPage]) and found from a row's anchor by walking up its parents.
 */
fun interface SettingsPageScroller {
    /** Brings [target] up to [margin] px from the page's top; animated when [smooth]. */
    fun scrollTo(target: View, margin: Int, smooth: Boolean)
}

/**
 * Shows [content] as a settings page: the back and search buttons, the title and icon, then it.
 *
 * The page's entrance waits for its header icon: the system pairs up a scene transition's shared
 * views as the activity starts, before Compose has built anything, so without the wait the row's
 * icon had nothing to fly into (going back worked — the page is drawn by then).
 */
fun ComponentActivity.setSettingsPage(header: PageHeader, content: @Composable ColumnScope.() -> Unit) =
    setPageContent { SettingsPage(this, header, content) }

/**
 * A page drawn in Compose whose entrance may fly a row's icon into a [PageIcon]: the entrance waits
 * for it (see [setSettingsPage]), half a second at most.
 */
fun ComponentActivity.setPageContent(content: @Composable () -> Unit) {
    postponeEnterTransition()
    // Never left waiting, whatever happens to the icon.
    window.decorView.postDelayed({ startPostponedEnterTransition() }, 500)
    setContentView(ComposeView(this).apply {
        setContent { ViewTheme { content() } }
    })
}

/**
 * A settings page, as the pages' XML drew it: a scrolling column, in a wide window held to 840dp
 * and centred ([ani.dantotsu.util.capContentWidth]), between the status and navigation bars.
 */
@Composable
fun SettingsPage(activity: Activity, header: PageHeader, content: @Composable ColumnScope.() -> Unit) {
    val scroll = rememberScrollState()
    PageScroller(scroll)
    val twoPane = MediaPanes.isTwoPane(LocalConfiguration.current)
    val density = LocalDensity.current
    Box(Modifier.fillMaxSize().verticalScroll(scroll), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .then(if (twoPane) Modifier.widthIn(max = 840.dp) else Modifier)
                .fillMaxWidth()
                .padding(
                    top = with(density) { if (header.topInset) statusBarHeight.toDp() else 0.dp },
                    bottom = with(density) { navBarHeight.toDp() },
                )
                .padding(horizontal = header.sidePadding),
        ) {
            PageHeaderUi(activity, header)
            content()
        }
    }
}

/** Lets the settings search scroll this page; see [SettingsPageScroller]. */
@Composable
private fun PageScroller(scroll: ScrollState) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val scroller = remember(view) {
        SettingsPageScroller { target, margin, smooth ->
            val page = IntArray(2).also { view.getLocationInWindow(it) }
            val at = IntArray(2).also { target.getLocationInWindow(it) }
            val y = (at[1] - page[1] + scroll.value - margin).coerceIn(0, scroll.maxValue)
            if (smooth) scope.launch { scroll.animateScrollTo(y) }
            else scroll.dispatchRawDelta((y - scroll.value).toFloat())
        }
    }
    SideEffect { view.setTag(R.id.settings_page_scroller, scroller) }
}

@Composable
private fun PageHeaderUi(activity: Activity, header: PageHeader) {
    val colors = LocalViewColors.current
    // The back button on the left, search across from it; neither had a pressed look.
    Row(Modifier.padding(top = 32.dp).horizontalMargin(header.backInset)) {
        HeaderButton(R.drawable.ic_round_arrow_back_ios_new_24, stringResource(R.string.back)) {
            (activity as? ComponentActivity)?.onBackPressedDispatcher?.onBackPressed() ?: activity.finish()
        }
        Spacer(Modifier.weight(1f))
        if (header.search) HeaderButton(R.drawable.ic_round_search_24, stringResource(R.string.search_settings)) {
            activity.startActivity(
                Intent(activity, SettingsActivity::class.java)
                    .putExtra(SettingsActivity.EXTRA_SEARCH_ONLY, true)
            )
        }
    }
    Row(Modifier.fillMaxWidth()) {
        Text(
            header.title,
            style = viewText(Fonts.poppinsBold, header.titleSize, colors.textPrimary),
            modifier = Modifier.weight(1f).padding(header.titleMargin),
        )
        PageIcon(
            activity, header.icon,
            Modifier
                .then(if (header.iconCentred) Modifier.align(ViewCenter) else Modifier)
                .padding(header.iconMargin)
                .size(48.dp),
        )
    }
}

/**
 * A toolbox-style page: the back button, the title and icon, then [content] filling the rest of the
 * window (a list that scrolls on its own), held to 840dp in a wide window. Behind it all, while
 * [pattern] is on, the drifting empty-state pattern of [patternIcon].
 */
@Composable
internal fun ListPage(
    activity: ComponentActivity,
    title: String,
    icon: Int,
    patternIcon: Int,
    pattern: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalViewColors.current
    val density = LocalDensity.current
    val capped = if (MediaPanes.isTwoPane(LocalConfiguration.current)) Modifier.widthIn(max = 840.dp) else Modifier
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        if (pattern) AndroidView(
            factory = { PatternBackgroundView(it).apply { setPatternIcon(patternIcon) } },
            modifier = Modifier.fillMaxSize(),
        )
        Column(
            capped
                .fillMaxSize()
                .padding(bottom = with(density) { navBarHeight.toDp() })
                .padding(horizontal = 16.dp),
        ) {
            Box(Modifier.padding(top = 32.dp)) {
                HeaderButton(R.drawable.ic_round_arrow_back_ios_new_24, stringResource(R.string.back)) {
                    activity.onBackPressedDispatcher.onBackPressed()
                }
            }
            Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = ViewCenter) {
                Text(
                    title,
                    style = viewText(Fonts.poppinsBold, 28.sp, colors.textPrimary),
                    modifier = Modifier.weight(1f).padding(vertical = 24.dp),
                )
                // No padding: the flight to and from the row scales the whole view, padding and
                // all, so a padded icon shrank to a fraction of the row's on the way back.
                PageIcon(activity, icon, Modifier.padding(start = 24.dp, end = 12.dp).size(48.dp))
            }
            content()
        }
    }
}

/**
 * A page's header icon: a View, for the page-opening transition to fly the row's icon into (see
 * SettingsPageTransitions); the page's entrance waits for it ([setPageContent]).
 */
@Composable
internal fun PageIcon(activity: Activity, icon: Int, modifier: Modifier) {
    val tint = LocalViewColors.current.onBackground.toArgb()
    AndroidView(
        factory = {
            ImageView(it).apply {
                setImageResource(icon)
                imageTintList = ColorStateList.valueOf(tint)
                transitionName = SettingsPageTransitions.ICON_TRANSITION
                doOnPreDraw { activity.startPostponedEnterTransition() }
                // Landing, the system puts the flown icon back and redraws only its parent: that
                // never reaches Compose, which kept drawing the frame where the icon was hidden.
                activity.window.sharedElementEnterTransition?.doOnEnd { redrawAfterFlight() }
            }
        },
        modifier = modifier,
    )
}

@Composable
internal fun HeaderButton(icon: Int, description: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(64.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(colorResource(R.color.nav_bg_inv))
            .clickable(indication = null, interactionSource = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painterResource(icon),
            contentDescription = description,
            colorFilter = ColorFilter.tint(LocalViewColors.current.onBackground),
            modifier = Modifier.size(24.dp),
        )
    }
}

/** Horizontal margins on both sides, which (unlike padding) may be negative. */
private fun Modifier.horizontalMargin(margin: Dp) = layout { measurable, constraints ->
    val m = margin.roundToPx()
    val width = (constraints.maxWidth - 2 * m).coerceAtLeast(0)
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(constraints.maxWidth, placeable.height) { placeable.place(m, 0) }
}

/** Redraws this view once the shared-element flight has handed it back, and a frame later in case it hadn't yet. */
private fun View.redrawAfterFlight() {
    invalidate()
    postOnAnimation { invalidate(); post { invalidate() } }
}
