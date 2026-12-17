package ani.dantotsu.ui.compose

import android.graphics.Typeface
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.text.style.URLSpan
import android.text.style.UnderlineSpan
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.em

/**
 * Text a TextView would have shown with its spans (from Html, Linkify, Markwon…), as Compose
 * text: bold, italic, underline, strike-through, colours, relative sizes and monospace carry over,
 * and links become [LinkAnnotation.Url]s, drawn as a TextView draws a URLSpan (underlined, in
 * [linkColor]) and opened on a tap: by [onLink] when given, else as the system opens a link.
 * Spans it doesn't know are dropped, their text kept.
 */
fun CharSequence.toAnnotatedString(linkColor: Color, onLink: ((String) -> Unit)? = null): AnnotatedString {
    val text = this
    if (text !is Spanned) return AnnotatedString(text.toString())
    return buildAnnotatedString {
        append(text.toString())
        val linkStyle = TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline))
        for (span in text.getSpans(0, text.length, Any::class.java)) {
            val start = text.getSpanStart(span)
            val end = text.getSpanEnd(span)
            if (start < 0 || end <= start) continue
            when (span) {
                is URLSpan -> {
                    val url = span.url
                    addLink(LinkAnnotation.Url(url, linkStyle, onLink?.let { open -> LinkInteractionListener { open(url) } }), start, end)
                }
                is StyleSpan -> addStyle(
                    when (span.style) {
                        Typeface.BOLD -> SpanStyle(fontWeight = FontWeight.Bold)
                        Typeface.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic)
                        Typeface.BOLD_ITALIC -> SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic)
                        else -> continue
                    },
                    start, end,
                )
                is UnderlineSpan -> addStyle(SpanStyle(textDecoration = TextDecoration.Underline), start, end)
                is StrikethroughSpan -> addStyle(SpanStyle(textDecoration = TextDecoration.LineThrough), start, end)
                is ForegroundColorSpan -> addStyle(SpanStyle(color = Color(span.foregroundColor)), start, end)
                is RelativeSizeSpan -> addStyle(SpanStyle(fontSize = span.sizeChange.em), start, end)
                is TypefaceSpan -> if (span.family == "monospace") {
                    addStyle(SpanStyle(fontFamily = FontFamily.Monospace), start, end)
                }
            }
        }
    }
}
