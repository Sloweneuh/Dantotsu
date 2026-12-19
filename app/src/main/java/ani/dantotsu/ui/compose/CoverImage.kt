package ani.dantotsu.ui.compose

import android.widget.ImageView
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.ViewCompat
import ani.dantotsu.R
import ani.dantotsu.loadImage
import com.google.android.material.imageview.ShapeableImageView
import com.google.android.material.shape.ShapeAppearanceModel

/**
 * A media cover, the one View a Compose media card keeps on Android: the cover flying into a media
 * page and back is an activity shared-element transition, which only a View can take part in. It
 * carries [transitionName] for that, and is handed to [onView] so a tap can pass it on. Rounded by
 * [corner] itself (not clipped from outside), so the flight is rounded too.
 *
 * Desktop draws the same slot with a Compose image.
 */
@Composable
fun CoverImage(
    url: String?,
    transitionName: String?,
    modifier: Modifier = Modifier,
    corner: Dp = 16.dp,
    scale: ImageView.ScaleType = ImageView.ScaleType.CENTER_CROP,
    /** Puts [url]'s image into the View; [loadImage]'s shimmer and fade unless a card says otherwise. */
    load: (ImageView, String?) -> Unit = { view, image -> view.loadImage(image) },
    onView: (ImageView) -> Unit = {},
) {
    val radius = with(LocalDensity.current) { corner.toPx() }
    AndroidView(
        factory = { context ->
            ShapeableImageView(context).apply {
                scaleType = scale
                shapeAppearanceModel = ShapeAppearanceModel.builder().setAllCornerSizes(radius).build()
            }
        },
        modifier = modifier,
        update = { view ->
            onView(view)
            if (ViewCompat.getTransitionName(view) != transitionName) ViewCompat.setTransitionName(view, transitionName)
            // Only when it changes: a recomposition must not restart the load (and its shimmer).
            if (view.getTag(R.id.cover_url) != url) {
                view.setTag(R.id.cover_url, url)
                load(view, url)
            }
        },
    )
}
