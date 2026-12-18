package ani.dantotsu.ui.compose

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos

/** Where [slideIn] brings a thing in from: its own width off to the end, or its height below. */
enum class SlideFrom { END, BOTTOM }

/**
 * A list's first layout, as a RecyclerView's layout animation saw it: only rows there in its first
 * frames animate in, not those scrolled to later.
 */
class LayoutEntrance internal constructor() {
    internal var settled = false
}

@Composable
fun rememberLayoutEntrance(): LayoutEntrance {
    val entrance = remember { LayoutEntrance() }
    LaunchedEffect(entrance) {
        withFrameNanos { }
        withFrameNanos { }
        entrance.settled = true
    }
    return entrance
}

/**
 * [ani.dantotsu.setSlideIn] / [ani.dantotsu.setSlideUp] as Compose: a fade in over 500ms and a
 * slide of its own size over 750ms with a slight overshoot, both scaled by the animation speed.
 * In a list ([entrance] given), row [index] starts a quarter of the slide after the one before, as
 * `LayoutAnimationController(setSlideIn(), 0.25f)` staggered them. Off with layout animations.
 */
@Composable
fun Modifier.slideIn(
    from: SlideFrom = SlideFrom.END,
    entrance: LayoutEntrance? = null,
    index: Int = 0,
    key: Any? = Unit,
): Modifier {
    val animate = remember(key) { PrefManager.getVal<Boolean>(PrefName.LayoutAnimations) && entrance?.settled != true }
    val progress = remember(key) { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(progress) {
        if (progress.value < 1f) {
            val speed = PrefManager.getVal<Float>(PrefName.AnimationSpeed)
            val slide = 750 * speed
            delay((index * 0.25f * slide).toLong())
            progress.animateTo(1f, tween(slide.toInt(), easing = LinearEasing))
        }
    }
    return graphicsLayer {
        val t = progress.value
        // The fade is over in two thirds of the slide's time.
        alpha = AccelerateDecelerate.transform((t * 1.5f).coerceAtMost(1f))
        val left = 1f - SlideOvershoot.transform(t)
        when (from) {
            SlideFrom.END -> translationX = size.width * left
            SlideFrom.BOTTOM -> translationY = size.height * left
        }
    }
}

private val AccelerateDecelerate = Easing { x -> (cos((x + 1) * PI) / 2 + 0.5).toFloat() }

/** OvershootInterpolator(1.1f). */
private val SlideOvershoot = Easing { x ->
    val t = x - 1f
    t * t * (2.1f * t + 1.1f) + 1f
}
