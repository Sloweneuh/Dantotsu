package ani.dantotsu.ui.compose

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import ani.dantotsu.R

/** The "›" of the ui_bg drawable: the iOS back arrow turned round, 24dp. */
@Composable
fun ForwardArrow(tint: Color, modifier: Modifier = Modifier) {
    Image(
        painterResource(R.drawable.ic_round_arrow_back_ios_new_24),
        null,
        modifier.size(24.dp).rotate(180f),
        colorFilter = ColorFilter.tint(tint),
    )
}

/**
 * ui_bg as a wrap_content ImageView's src drew it: the layer-list's 70x24dp (its 48dp ripple layer
 * sits 22dp from the end), the arrow 32dp from the end. painterResource can't load a layer-list.
 */
@Composable
fun UiBgArrow(tint: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(70.dp, 24.dp)) {
        ForwardArrow(tint, Modifier.padding(start = 14.dp))
    }
}
