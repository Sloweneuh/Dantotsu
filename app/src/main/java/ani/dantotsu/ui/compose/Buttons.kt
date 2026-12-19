package ani.dantotsu.ui.compose

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.google.android.material.R as MaterialR

/** The Material 3 button styles a [MaterialButton] draws. */
enum class ButtonKind { FILLED, TONAL, OUTLINED, TEXT }

/**
 * A Material 3 MaterialButton as the View drew it: a 40dp pill inside the 48dp its 4dp insets make,
 * an 18dp icon 8dp before the label, 24dp of padding each side (12dp for a text button). [start]
 * overrides the start padding (the `.Icon` styles use 16dp).
 */
@Composable
fun MaterialButton(
    text: String,
    kind: ButtonKind,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    font: FontFamily = Fonts.poppins,
    start: Dp? = null,
    enabled: Boolean = true,
    /** Overrides of the kind's own colours (backgroundTint, textColor, strokeColor) and shape. */
    fillColor: Color? = null,
    contentColor: Color? = null,
    outlineColor: Color? = null,
    shape: Shape = CircleShape,
) {
    val primary = LocalViewColors.current.primary
    val (kindFill, kindContent) = when (kind) {
        ButtonKind.FILLED -> primary to themeColor(MaterialR.attr.colorOnPrimary)
        ButtonKind.TONAL -> themeColor(MaterialR.attr.colorSecondaryContainer) to
            themeColor(MaterialR.attr.colorOnSecondaryContainer)
        ButtonKind.OUTLINED, ButtonKind.TEXT -> Color.Transparent to primary
    }
    val fill = fillColor ?: kindFill
    val content = contentColor ?: kindContent
    val side = if (kind == ButtonKind.TEXT) 12.dp else 24.dp
    val outline = outlineColor ?: themeColor(MaterialR.attr.colorOutline)
    Row(
        modifier
            .padding(vertical = 4.dp)
            .height(40.dp)
            .alpha(if (enabled) 1f else 0.38f)
            .clip(shape)
            .background(fill)
            .let { if (kind == ButtonKind.OUTLINED) it.border(1.dp, outline, shape) else it }
            .clickable(enabled = enabled, onClick = onClick)
            .padding(start = start ?: side, end = side),
        verticalAlignment = ViewCenterVertically,
    ) {
        if (icon != null) {
            Icon(painterResource(icon), null, Modifier.size(18.dp), tint = content)
            Spacer(Modifier.width(8.dp))
        }
        // Measured against the View: its label takes 1px less than a Text's rounded-up width, so the
        // button came out 1px wider. Report one less and let the last pixel draw into the padding.
        Text(
            text,
            Modifier.layout { measurable, constraints ->
                val label = measurable.measure(constraints)
                layout((label.width - 1).coerceAtLeast(0), label.height) { label.place(0, 0) }
            },
            style = viewText(font, 14.sp, content, letterSpacing = 0.00714286.em),
            maxLines = 1,
        )
    }
}

/**
 * Material 3's tonal button with an icon (`Widget.Material3.Button.TonalButton.Icon`): an 18dp
 * icon 16dp from its start and the label 24dp from its end.
 */
@Composable
fun TonalButton(text: String, @DrawableRes icon: Int?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    MaterialButton(text, ButtonKind.TONAL, onClick, modifier, icon, start = if (icon != null) 16.dp else null)
}
