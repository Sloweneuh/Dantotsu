package ani.dantotsu.ui.compose

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.google.android.material.R as MaterialR

/**
 * Material 3's tonal button with an icon (`Widget.Material3.Button.TonalButton.Icon`) as the View
 * drew it: a 40dp pill in colorSecondaryContainer, inside the 48dp a MaterialButton takes with
 * its insets, an 18dp icon 16dp from its start and the label 24dp from its end.
 */
@Composable
fun TonalButton(text: String, @DrawableRes icon: Int?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val fill = themeColor(MaterialR.attr.colorSecondaryContainer)
    val content = themeColor(MaterialR.attr.colorOnSecondaryContainer)
    Row(
        modifier
            .padding(vertical = 4.dp)
            .height(40.dp)
            .clip(CircleShape)
            .background(fill)
            .clickable(onClick = onClick)
            .padding(start = if (icon != null) 16.dp else 24.dp, end = 24.dp),
        verticalAlignment = ViewCenterVertically,
    ) {
        if (icon != null) {
            Icon(painterResource(icon), null, Modifier.size(18.dp), tint = content)
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = viewText(Fonts.poppins, 14.sp, content, letterSpacing = 0.00714286.em), maxLines = 1)
    }
}
