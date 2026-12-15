package ani.dantotsu.ui.compose

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

/**
 * A create/edit form's page: the form bar ([topBar], layout_form_top_bar) over the form's cards,
 * which scroll, and an optional [bottomBar] (the Markdown bar) under them. The bars are View
 * leaves, inset by their own margins.
 */
@Composable
fun FormScreen(topBar: View, bottomBar: View? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .background(themeColor(com.google.android.material.R.attr.colorSurface))
    ) {
        AndroidView({ topBar }, Modifier.fillMaxWidth())
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 8.dp),
            content = content,
        )
        if (bottomBar != null) AndroidView({ bottomBar }, Modifier.fillMaxWidth())
    }
}

/**
 * Moves this view out of the layout it was inflated into and into a FrameLayout of its own, to be
 * hosted by an AndroidView; the view keeps its width, height and margins.
 */
fun View.intoLeaf(): FrameLayout {
    (parent as? ViewGroup)?.removeView(this)
    val params = layoutParams as? ViewGroup.MarginLayoutParams
    return FrameLayout(context).apply {
        addView(
            this@intoLeaf,
            FrameLayout.LayoutParams(params ?: ViewGroup.MarginLayoutParams(-1, -2)).apply {
                gravity = (params as? FrameLayout.LayoutParams)?.gravity ?: -1
            }
        )
    }
}
