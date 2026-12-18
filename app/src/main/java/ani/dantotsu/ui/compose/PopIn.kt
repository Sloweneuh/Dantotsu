package ani.dantotsu.ui.compose

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

/**
 * [ani.dantotsu.setAnimation] as Compose: a row scales up from nothing, a touch past full size,
 * each time it is bound, i.e. composed or [key] changes. Off with the app's layout animations.
 */
@Composable
fun Modifier.popIn(key: Any? = Unit): Modifier {
    val grow = remember(key) { Animatable(if (PrefManager.getVal(PrefName.LayoutAnimations)) 0f else 1f) }
    LaunchedEffect(grow) {
        if (grow.value < 1f) {
            val speed = PrefManager.getVal<Float>(PrefName.AnimationSpeed)
            grow.animateTo(1f, tween((150 * speed).toInt(), easing = PopInOvershoot))
        }
    }
    return graphicsLayer { scaleX = grow.value; scaleY = grow.value }
}

/** R.anim.over_shoot: OvershootInterpolator with a tension of 1.4. */
private val PopInOvershoot = Easing { x ->
    val t = x - 1f
    t * t * (2.4f * t + 1.4f) + 1f
}
