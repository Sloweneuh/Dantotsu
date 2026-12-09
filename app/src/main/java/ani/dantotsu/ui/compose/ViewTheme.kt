package ani.dantotsu.ui.compose

import android.content.Context
import androidx.annotation.AttrRes
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.TextUnit
import ani.dantotsu.R
import com.google.android.material.color.MaterialColors

/**
 * The current View theme's colours, for Compose screens that sit among View screens and must look
 * the same: read from the Activity's theme (whichever of the app's themes, OLED or dynamic colour
 * is applied), not from a Compose colour scheme of their own.
 */
@Immutable
class ViewColors(
    val primary: Color,
    val onBackground: Color,
    val surface: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    /** The ripple colour Views use (?attr/colorControlHighlight), alpha included. */
    val controlHighlight: Color,
    /** A settings tile: colorSurface with 5% colorOnSurface over it, as SectionCard.fill. */
    val tile: Color,
) {
    companion object {
        fun from(context: Context): ViewColors {
            fun attr(@AttrRes id: Int) = MaterialColors.getColor(context, id, 0)
            val surface = attr(com.google.android.material.R.attr.colorSurface)
            val onSurface = attr(com.google.android.material.R.attr.colorOnSurface)
            return ViewColors(
                primary = Color(attr(androidx.appcompat.R.attr.colorPrimary)),
                onBackground = Color(attr(com.google.android.material.R.attr.colorOnBackground)),
                surface = Color(surface),
                onSurface = Color(onSurface),
                onSurfaceVariant = Color(attr(com.google.android.material.R.attr.colorOnSurfaceVariant)),
                controlHighlight = Color(attr(androidx.appcompat.R.attr.colorControlHighlight)),
                tile = Color(MaterialColors.layer(surface, onSurface, 0.05f)),
            )
        }
    }
}

val LocalViewColors = staticCompositionLocalOf<ViewColors> { error("ViewTheme not set") }

/** The app's fonts, one family per file, as the layouts name them (no synthesised weights). */
object Fonts {
    val poppins = FontFamily(Font(R.font.poppins))
    val poppinsSemiBold = FontFamily(Font(R.font.poppins_semi_bold))
    val poppinsBold = FontFamily(Font(R.font.poppins_bold))
}

/**
 * A TextView's text, as Compose: font padding included (TextView's default), so lines take the
 * same height and baselines land on the same pixels.
 */
fun viewText(family: FontFamily, size: TextUnit, color: Color, letterSpacing: TextUnit = TextUnit.Unspecified) = TextStyle(
    fontFamily = family,
    fontSize = size,
    color = color,
    letterSpacing = letterSpacing,
    platformStyle = PlatformTextStyle(includeFontPadding = true),
)

/** Provides [LocalViewColors] and View-like ripples (colorControlHighlight as is) to [content]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val colors = remember(context) { ViewColors.from(context) }
    val alpha = colors.controlHighlight.alpha
    CompositionLocalProvider(
        LocalViewColors provides colors,
        // A RippleDrawable draws a press at the colour's own alpha, and the background it shows
        // while hovered or focused at a fifth / three fifths of it (RippleDrawable's target
        // background opacities). Material's ripple would use its own state alphas instead.
        LocalRippleConfiguration provides RippleConfiguration(
            color = colors.controlHighlight.copy(alpha = 1f),
            rippleAlpha = RippleAlpha(
                draggedAlpha = alpha,
                focusedAlpha = alpha * 0.6f,
                hoveredAlpha = alpha * 0.2f,
                pressedAlpha = alpha,
            ),
        ),
        content = content,
    )
}
