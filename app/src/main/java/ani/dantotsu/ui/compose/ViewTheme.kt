package ani.dantotsu.ui.compose

import android.content.Context
import android.util.TypedValue
import android.view.View
import android.widget.TextView
import androidx.annotation.FontRes
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.core.content.res.ResourcesCompat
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
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineBreak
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
    val onPrimary: Color,
    val onBackground: Color,
    val surface: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val outlineVariant: Color,
    /** The ripple colour Views use (?attr/colorControlHighlight), alpha included. */
    val controlHighlight: Color,
    /** A settings tile: colorSurface with 5% colorOnSurface over it, as SectionCard.fill. */
    val tile: Color,
    /** A TextView's default text colour (?android:attr/textColorPrimary). */
    val textPrimary: Color,
) {
    companion object {
        fun from(context: Context): ViewColors {
            fun attr(@AttrRes id: Int) = MaterialColors.getColor(context, id, 0)
            val surface = attr(com.google.android.material.R.attr.colorSurface)
            val onSurface = attr(com.google.android.material.R.attr.colorOnSurface)
            return ViewColors(
                primary = Color(attr(androidx.appcompat.R.attr.colorPrimary)),
                onPrimary = Color(attr(com.google.android.material.R.attr.colorOnPrimary)),
                onBackground = Color(attr(com.google.android.material.R.attr.colorOnBackground)),
                surface = Color(surface),
                onSurface = Color(onSurface),
                onSurfaceVariant = Color(attr(com.google.android.material.R.attr.colorOnSurfaceVariant)),
                outlineVariant = Color(attr(com.google.android.material.R.attr.colorOutlineVariant)),
                controlHighlight = Color(attr(androidx.appcompat.R.attr.colorControlHighlight)),
                tile = Color(MaterialColors.layer(surface, onSurface, 0.05f)),
                // Whatever a plain TextView in this context starts with: the theme's text colour
                // state list resolved for its own state, as the pages' titles drew it.
                textPrimary = Color(android.widget.TextView(context).currentTextColor),
            )
        }
    }
}

val LocalViewColors = staticCompositionLocalOf<ViewColors> { error("ViewTheme not set") }

/** Any colour of the current View theme, by attribute, for the few that [ViewColors] doesn't carry. */
@Composable
fun themeColor(@AttrRes attr: Int): Color {
    val context = LocalContext.current
    return remember(context, attr) { Color(MaterialColors.getColor(context, attr, 0)) }
}

/** A CardView's own fill when none is set: light or dark by the theme's background. */
@Composable
fun cardViewColor(): Color {
    val background = themeColor(android.R.attr.colorBackground)
    return colorResource(
        if (maxOf(background.red, background.green, background.blue) > 0.5f) androidx.cardview.R.color.cardview_light_background
        else androidx.cardview.R.color.cardview_dark_background
    )
}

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
    // A TextView's own line breaking: high quality, and no line-break or word-break style, so a
    // long link breaks after one of its slashes as it does there instead of moving to a line of
    // its own.
    lineBreak = LineBreak(LineBreak.Strategy.HighQuality, LineBreak.Strictness.Default, LineBreak.WordBreak.Default),
)

/**
 * A TextView's `android:elegantTextHeight`: its first line's top and its last line's bottom come
 * from the platform's fixed "elegant" metrics instead of the font's own, which moves a Poppins
 * title down a little and changes its height. Put after any size modifier on the Text.
 */
@Composable
fun Modifier.elegantTextHeight(@FontRes font: Int, size: TextUnit): Modifier {
    val context = LocalContext.current
    val density = LocalDensity.current
    val (top, bottom) = remember(font, size, density) {
        // Measured off two TextViews, one each way, rather than worked out from font metrics:
        // where the platform puts an elegant line is its own business.
        fun line(elegant: Boolean): Pair<Int, Int> {
            val view = TextView(context).apply {
                typeface = ResourcesCompat.getFont(context, font)
                setTextSize(TypedValue.COMPLEX_UNIT_PX, with(density) { size.toPx() })
                isElegantTextHeight = elegant
                text = "Hg"
            }
            val unspecified = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            view.measure(unspecified, unspecified)
            return view.baseline to view.measuredHeight - view.baseline
        }
        val (normalAbove, normalBelow) = line(false)
        val (elegantAbove, elegantBelow) = line(true)
        (elegantAbove - normalAbove) to (elegantBelow - normalBelow)
    }
    return layout { measurable, constraints ->
        val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
        val height = (placeable.height + top + bottom).coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(placeable.width, height) { placeable.place(0, top) }
    }
}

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
