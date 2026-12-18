package ani.dantotsu.ui.compose

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * The app's loading spinner ([ani.dantotsu.others.MaterialProgressBar] as Compose): Material's
 * 40dp circular indicator, 4dp thick, in a platform ProgressBar's 48dp box.
 */
@Composable
fun Spinner(modifier: Modifier = Modifier, color: Color = LocalViewColors.current.primary) {
    Box(modifier.size(48.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            modifier = Modifier.size(40.dp),
            color = color,
            strokeWidth = 4.dp,
            trackColor = Color.Transparent,
        )
    }
}
