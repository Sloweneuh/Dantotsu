package ani.dantotsu.profile.notification

import android.view.View
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import ani.dantotsu.R
import ani.dantotsu.databinding.ItemQuickSettingsBinding
import ani.dantotsu.settings.bindQuickSettings
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.viewText

/*
 * The frame the notification and activity screens share (it was one layout,
 * activity_notification.xml): the header, and the tab bar's slot at the bottom.
 */

/** Centred down as a FrameLayout centres: the odd pixel left over goes below. */
private val CenterStart = Alignment { size, space, _ -> IntOffset(0, (space.height - size.height) / 2) }
private val CenterEnd = Alignment { size, space, _ ->
    IntOffset(space.width - size.width, (space.height - size.height) / 2)
}

/** The header's icon left of the quick-settings chip. */
class HeaderAction(
    val icon: Int,
    val description: String?,
    val alpha: Float = 1f,
    val onClick: () -> Unit,
)

/** The quick-settings chip, in a padded frame so its shadow isn't cut off. Made once per screen. */
fun quickSettingsLeaf(activity: AppCompatActivity): View = FrameLayout(activity).apply {
    val pad = (12 * resources.displayMetrics.density).toInt()
    setPadding(pad, pad, pad, pad)
    clipChildren = false
    clipToPadding = false
    ItemQuickSettingsBinding.inflate(activity.layoutInflater, this, true).bindQuickSettings(activity)
}

/** Back, the title, [action] and the quick-settings chip, in a 48dp row below [top]. */
@Composable
fun ScreenHeader(
    title: String,
    top: Dp,
    capped: Modifier,
    onBack: () -> Unit,
    action: HeaderAction?,
    quickSettings: View,
) {
    val colors = LocalViewColors.current
    Box(
        Modifier
            .padding(top = top)
            .fillMaxWidth()
            .wrapContentWidth()
            .then(capped)
            .fillMaxWidth()
            .height(48.dp)
    ) {
        Icon(
            painterResource(R.drawable.ic_round_arrow_back_ios_new_24), null,
            Modifier
                .align(CenterStart)
                .padding(start = 12.dp)
                .size(24.dp)
                .clickable(remember { MutableInteractionSource() }, null, onClick = onBack),
            tint = colors.onBackground,
        )
        Box(Modifier.padding(start = 44.dp).height(48.dp)) {
            Text(
                title,
                modifier = Modifier.align(CenterStart),
                style = viewText(Fonts.poppinsBold, 18.sp, colors.onBackground),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (action != null) Icon(
            painterResource(action.icon),
            action.description,
            Modifier
                .align(CenterEnd)
                .padding(end = 56.dp)
                .size(48.dp)
                .alpha(action.alpha)
                .clickable(remember { MutableInteractionSource() }, ripple(bounded = false), onClick = action.onClick)
                .padding(12.dp),
            tint = colors.onBackground,
        )
        Box(
            Modifier
                .align(CenterEnd)
                .padding(end = 12.dp)
                .size(36.dp)
        ) {
            AndroidView(factory = { quickSettings }, modifier = Modifier.requiredSize(60.dp))
        }
    }
}

/**
 * The tab bar at the top of a 67dp slot (the old -67dp/67dp margin pair placed it so), which stays
 * when there is no bar.
 */
@Composable
fun NavBarSlot(navBar: View?, capped: Modifier) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(67.dp),
    ) {
        if (navBar != null) AndroidView(
            factory = { navBar },
            modifier = Modifier
                .fillMaxWidth()
                .wrapContentWidth()
                .then(capped)
                .fillMaxWidth()
                .wrapContentHeight(Alignment.Top, unbounded = true),
        )
    }
}
