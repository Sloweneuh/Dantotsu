package ani.dantotsu.settings

import android.view.LayoutInflater
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import ani.dantotsu.databinding.LayoutSearchEmptyStateBinding
import ani.dantotsu.media.MediaPanes
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.viewText
import ani.dantotsu.util.hideEmptyState

/**
 * What every tab of the extensions screen sits in: 16dp in from the sides, held to 840dp in a wide
 * window, with the empty state over the list while [empty] says so ([showEmpty] fills it in).
 */
@Composable
internal fun ExtensionsTab(
    empty: Boolean,
    showEmpty: (LayoutSearchEmptyStateBinding) -> Unit,
    list: @Composable BoxScope.(Modifier) -> Unit,
) {
    val capped = if (MediaPanes.isTwoPane(LocalConfiguration.current)) Modifier.widthIn(max = 840.dp) else Modifier
    Box(Modifier.fillMaxSize().padding(horizontal = 16.dp), contentAlignment = Alignment.TopCenter) {
        list(capped.fillMaxSize())
        if (empty) AndroidView(
            factory = {
                FrameLayout(it).also { frame -> LayoutSearchEmptyStateBinding.inflate(LayoutInflater.from(it), frame, true) }
            },
            update = { frame -> showEmpty(LayoutSearchEmptyStateBinding.bind(frame.getChildAt(0))) },
            onReset = { LayoutSearchEmptyStateBinding.bind(it.getChildAt(0)).hideEmptyState() },
            modifier = capped.fillMaxSize(),
        )
    }
}

/** An extension's icon: a View, since it's a package's drawable or a picture from the web. */
@Composable
internal fun ExtensionIcon(endMargin: Dp, bind: (ImageView) -> Unit) {
    AndroidView(
        factory = { ImageView(it) },
        update = bind,
        modifier = Modifier.padding(end = endMargin).size(40.dp),
    )
}

/** An extension's name over its version line, taking the row's free width. */
@Composable
internal fun RowScope.ExtensionTexts(name: String, version: String, versionColor: Color? = null) {
    val colors = LocalViewColors.current
    Column(Modifier.weight(1f)) {
        ExtensionTextLines(name, version, versionColor ?: colors.textPrimary)
    }
}

@Composable
private fun ColumnScope.ExtensionTextLines(name: String, version: String, versionColor: Color) {
    Text(name, style = viewText(Fonts.poppinsSemiBold, 15.sp, LocalViewColors.current.textPrimary))
    Text(version, style = viewText(Fonts.poppinsSemiBold, 10.sp, versionColor))
}
