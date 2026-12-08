package androidx.core.text

import android.text.Html
import android.text.Spanned

// androidx.core isn't in AndroidCompat; this is the one function the host code uses from it.
fun String.parseAsHtml(flags: Int = Html.FROM_HTML_MODE_LEGACY): Spanned = Html.fromHtml(this, flags)
