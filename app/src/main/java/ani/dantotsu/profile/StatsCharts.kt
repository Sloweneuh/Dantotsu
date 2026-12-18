package ani.dantotsu.profile

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import ani.dantotsu.R
import ani.dantotsu.getThemeColor
import ani.dantotsu.px
import ani.dantotsu.util.ColorEditor
import java.text.NumberFormat
import java.util.Locale

/** One label's value per person shown; null where that person has none, which isn't a zero. */
class StatRow(val label: String, val values: List<Double?>)

/** How a measure's numbers read: whole, except a mean score. */
fun formatStat(value: Double?, decimal: Boolean): String = when {
    value == null -> "–"
    decimal -> String.format(Locale.getDefault(), "%.1f", value)
    else -> NumberFormat.getIntegerInstance().format(value.toLong())
}

/** A person's colour: the accent for the first, for the second its opposite, legible on the card. */
fun statPersonColor(context: Context, person: Int): Int {
    val primary = context.getThemeColor(androidx.appcompat.R.attr.colorPrimary)
    if (person == 0) return primary
    val card = context.getThemeColor(com.google.android.material.R.attr.colorSurfaceVariant)
    return ColorEditor.adjustColorForContrast(ColorEditor.oppositeColor(primary), card)
}

/** The colours both charts share. */
private class StatPalette(context: Context) {
    private val first = statPersonColor(context, 0)
    private val second = statPersonColor(context, 1)
    val text = context.getThemeColor(com.google.android.material.R.attr.colorOnSurface)
    val subtle = context.getThemeColor(com.google.android.material.R.attr.colorOnSurfaceVariant)
    val track = (text and 0x00FFFFFF) or (0x1F shl 24)

    fun series(index: Int) = if (index == 0) first else second
}

private fun statTextPaint(context: Context, spSize: Float, color: Int, font: Int): TextPaint =
    TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        textSize = spSize * context.resources.displayMetrics.scaledDensity
        typeface = runCatching { ResourcesCompat.getFont(context, font) }.getOrNull() ?: Typeface.DEFAULT
    }

private fun describe(rows: List<StatRow>, decimal: Boolean) = rows.joinToString(", ") { row ->
    row.label + " " + row.values.joinToString(" / ") { formatStat(it, decimal) }
}

/**
 * A ranked list: each row its label above a bar with the value at its end, one bar per person.
 * Labels get the full width, so a long tag or studio name never has to be turned or cut short.
 * Drawn on a platform canvas with the paints the chart View used, so the text is laid out alike.
 */
@Composable
fun StatRankedBars(rows: List<StatRow>, decimal: Boolean, modifier: Modifier = Modifier, padding: Dp = 16.dp) {
    val context = LocalContext.current
    val chart = remember(context) { RankedBarsChart(context) }
    val pad = with(LocalDensity.current) { padding.toPx() }
    val height = with(LocalDensity.current) { chart.height(rows).toDp() }
    Canvas(
        modifier
            .fillMaxWidth()
            .height(height)
            .semantics { contentDescription = describe(rows, decimal) },
    ) {
        drawIntoCanvas { chart.draw(it.nativeCanvas, rows, decimal, pad, size.width - pad) }
    }
}

private class RankedBarsChart(context: Context) {
    private val palette = StatPalette(context)
    private val labelPaint = statTextPaint(context, 13f, palette.text, R.font.poppins_semi_bold)
    private val valuePaint = statTextPaint(context, 12f, palette.subtle, R.font.poppins)
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    private val labelHeight = 22f.px
    private val barHeight = 8f.px
    private val barGap = 6f.px
    private val rowGap = 14f.px
    private val valueGap = 8f.px

    private fun rowHeight(series: Int) = labelHeight + series * barHeight + (series - 1) * barGap + rowGap

    fun height(rows: List<StatRow>): Int {
        val series = rows.firstOrNull()?.values?.size ?: 1
        return rows.size * rowHeight(series) - if (rows.isEmpty()) 0 else rowGap
    }

    fun draw(canvas: Canvas, rows: List<StatRow>, decimal: Boolean, left: Float, right: Float) {
        if (right <= left) return
        val series = rows.firstOrNull()?.values?.size ?: 1
        val scale = rows.flatMap { it.values }.filterNotNull().maxOrNull()?.takeIf { it > 0 } ?: 1.0
        val valueWidth = rows.flatMap { it.values }.maxOfOrNull { valuePaint.measureText(formatStat(it, decimal)) } ?: 0f
        val barEnd = right - valueWidth - valueGap
        val radius = barHeight / 2f
        var top = 0f
        rows.forEach { row ->
            val label = TextUtils.ellipsize(row.label, labelPaint, right - left, TextUtils.TruncateAt.END)
            canvas.drawText(label, 0, label.length, left, top + labelPaint.textSize, labelPaint)
            var y = top + labelHeight
            row.values.forEachIndexed { person, value ->
                rect.set(left, y, barEnd, y + barHeight)
                barPaint.color = palette.track
                canvas.drawRoundRect(rect, radius, radius, barPaint)
                if (value != null && value > 0) {
                    val fill = ((value / scale).toFloat() * (barEnd - left)).coerceAtLeast(barHeight.toFloat())
                    rect.set(left, y, left + fill, y + barHeight)
                    barPaint.color = palette.series(person)
                    canvas.drawRoundRect(rect, radius, radius, barPaint)
                }
                val text = formatStat(value, decimal)
                val textY = y + barHeight / 2f - (valuePaint.ascent() + valuePaint.descent()) / 2f
                canvas.drawText(text, right - valuePaint.measureText(text), textY, valuePaint)
                y += barHeight + barGap
            }
            top += rowHeight(series)
        }
    }
}

/**
 * Values in their natural order, scores and years, as columns with the value above and the label
 * below. As wide as the space where they fit, wider where they don't, to scroll sideways in; a
 * timeline ([scrollsToEnd]) opens at its latest end.
 */
@Composable
fun StatColumns(rows: List<StatRow>, decimal: Boolean, scrollsToEnd: Boolean, modifier: Modifier = Modifier, padding: Dp = 12.dp) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val chart = remember(context) { ColumnsChart(context) }
    val pad = with(density) { padding.toPx() }
    val scroll = rememberScrollState()
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val wanted = with(density) { (2 * pad + chart.minWidth(rows)).toDp() }
        Canvas(
            Modifier
                .horizontalScroll(scroll)
                .width(maxOf(maxWidth, wanted))
                .height(with(density) { chart.chartHeight.toDp() })
                .semantics { contentDescription = describe(rows, decimal) },
        ) {
            drawIntoCanvas { chart.draw(it.nativeCanvas, rows, decimal, pad, size.width - pad, size.height) }
        }
    }
    LaunchedEffect(rows, scrollsToEnd) {
        scroll.scrollTo(if (scrollsToEnd) scroll.maxValue else 0)
    }
}

private class ColumnsChart(context: Context) {
    private val palette = StatPalette(context)
    private val labelPaint = statTextPaint(context, 11f, palette.text, R.font.poppins).apply {
        textAlign = Paint.Align.CENTER
    }
    private val valuePaint = statTextPaint(context, 10f, palette.subtle, R.font.poppins).apply {
        textAlign = Paint.Align.CENTER
    }
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val linePaint = Paint().apply {
        color = palette.track
        strokeWidth = 1f.px.toFloat()
    }
    private val rect = RectF()

    val chartHeight = 170f.px
    private val labelArea = 22f.px
    private val valueArea = 16f.px
    private val columnGap = 4f.px

    private fun minSlot(series: Int) = (if (series > 1) 64f else 40f).px

    fun minWidth(rows: List<StatRow>): Int = rows.size * minSlot(rows.firstOrNull()?.values?.size ?: 1)

    fun draw(canvas: Canvas, rows: List<StatRow>, decimal: Boolean, left: Float, right: Float, height: Float) {
        if (rows.isEmpty()) return
        val series = rows.first().values.size
        val scale = rows.flatMap { it.values }.filterNotNull().maxOrNull()?.takeIf { it > 0 } ?: 1.0
        val slot = (right - left) / rows.size
        val base = height - labelArea
        val tallest = base - valueArea
        canvas.drawLine(left, base, right, base, linePaint)
        rows.forEachIndexed { index, row ->
            val centre = left + slot * index + slot / 2f
            val column = ((slot - columnGap * (series + 1)) / series).coerceAtMost(28f.px.toFloat())
            val group = column * series + columnGap * (series - 1)
            row.values.forEachIndexed { person, value ->
                val x = centre - group / 2f + person * (column + columnGap)
                val heightOf = if (value == null || value <= 0) 0f
                else ((value / scale).toFloat() * tallest).coerceAtLeast(2f.px.toFloat())
                if (heightOf > 0) {
                    rect.set(x, base - heightOf, x + column, base)
                    barPaint.color = palette.series(person)
                    canvas.drawRoundRect(rect, 4f.px.toFloat(), 4f.px.toFloat(), barPaint)
                }
                canvas.drawText(formatStat(value, decimal), x + column / 2f, base - heightOf - 4f.px, valuePaint)
            }
            canvas.drawText(row.label, centre, base + labelArea - 6f.px, labelPaint)
        }
    }
}
