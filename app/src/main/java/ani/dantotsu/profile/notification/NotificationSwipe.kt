package ani.dantotsu.profile.notification

import android.animation.ValueAnimator
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Rect
import androidx.core.view.isInvisible
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import ani.dantotsu.R
import ani.dantotsu.databinding.ItemNotificationBinding
import com.google.android.material.color.MaterialColors
import kotlin.math.abs

/**
 * Gmail-style swipes on notification cards: right marks read (or unread again), left deletes.
 *
 * Only the card moves; the row's backdrop stays put and shows the action, its icon growing once
 * the swipe has gone far enough to count. Left is only offered on cards that can be deleted. The
 * gesture itself is the list row's (NotificationTab); this draws it.
 */
object NotificationSwipe {
    /** Fraction of the list's width a swipe has to travel to go through. */
    const val THRESHOLD = 0.35f

    /** Brings a swiped card that stays in the list back from [from] over its backdrop. */
    fun slideBack(binding: ItemNotificationBinding, from: Float, unread: () -> Boolean) {
        if (from == 0f) return
        ValueAnimator.ofFloat(from, 0f).apply {
            duration = 250
            interpolator = FastOutSlowInInterpolator()
            addUpdateListener {
                showSwipe(binding, it.animatedValue as Float, unread(), 0f)
            }
        }.start()
    }

    /**
     * Slides the card to [dX] and shows what the swipe does behind it. [threshold] (in px) is
     * where the icon pops to say "let go now"; 0 when the card is settling back by itself.
     */
    fun showSwipe(binding: ItemNotificationBinding, dX: Float, unread: Boolean, threshold: Float) {
        val backdrop = binding.notificationSwipeBackground
        binding.notificationCard.translationX = dX
        if (dX == 0f) {
            backdrop.isInvisible = true
            backdrop.clipBounds = null
            listOf(binding.notificationSwipeReadIcon, binding.notificationSwipeDeleteIcon).forEach {
                it.animate().cancel()
                it.scaleX = 1f
                it.scaleY = 1f
                it.setTag(R.id.swipe_armed, null)
            }
            return
        }
        backdrop.isInvisible = false
        val toRight = dX > 0
        binding.notificationSwipeRead.isInvisible = !toRight
        binding.notificationSwipeDelete.isInvisible = toRight

        val background = MaterialColors.getColor(
            backdrop,
            if (toRight) androidx.appcompat.R.attr.colorPrimary else androidx.appcompat.R.attr.colorError
        )
        val foreground = MaterialColors.getColor(
            backdrop,
            if (toRight) com.google.android.material.R.attr.colorOnPrimary
            else com.google.android.material.R.attr.colorOnError
        )
        backdrop.backgroundTintList = ColorStateList.valueOf(background)

        val icon = if (toRight) binding.notificationSwipeReadIcon else binding.notificationSwipeDeleteIcon
        val label = if (toRight) binding.notificationSwipeReadText else binding.notificationSwipeDeleteText
        if (toRight) {
            icon.setImageResource(
                if (unread) R.drawable.ic_round_visibility_24
                else R.drawable.ic_round_visibility_off_outline_white_24
            )
            label.setText(
                if (unread) R.string.notification_action_mark_read else R.string.mark_as_unread
            )
        }
        icon.imageTintList = ColorStateList.valueOf(foreground)
        label.setTextColor(foreground)

        // The action fades in over the first stretch, so a tap's jitter doesn't flash it.
        val density = backdrop.resources.displayMetrics.density
        (if (toRight) binding.notificationSwipeRead else binding.notificationSwipeDelete).alpha =
            (abs(dX) / (48 * density)).coerceIn(0f, 1f)

        // Only the strip the card has uncovered, plus its corner radius, so a dimmed (read)
        // card isn't tinted by the colour underneath it.
        val reach = (abs(dX) + 24 * density).toInt()
        val width = backdrop.width
        backdrop.clipBounds =
            if (toRight) Rect(0, 0, reach.coerceAtMost(width), backdrop.height)
            else Rect((width - reach).coerceAtLeast(0), 0, width, backdrop.height)

        val armed = threshold > 0f && abs(dX) >= threshold
        if (icon.getTag(R.id.swipe_armed) != armed) {
            icon.setTag(R.id.swipe_armed, armed)
            val scale = if (armed) 1.3f else 1f
            icon.animate().scaleX(scale).scaleY(scale).setDuration(150).start()
        }
    }
}
