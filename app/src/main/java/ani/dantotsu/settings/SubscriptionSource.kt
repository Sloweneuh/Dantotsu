package ani.dantotsu.settings

import android.content.Context
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.ui.compose.ComposeItem
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.viewText
import ani.dantotsu.notifications.subscription.SubscriptionHelper
import ani.dantotsu.util.customAlertDialog
import com.xwray.groupie.GroupieAdapter

class SubscriptionSource(
    private val parserName: String,
    private val subscriptions: MutableList<SubscriptionHelper.Companion.SubscribeMedia>,
    private val adapter: GroupieAdapter,
    private var parserIcon: Drawable? = null,
    private val onGroupRemoved: (SubscriptionSource) -> Unit
) : ComposeItem() {
    private var isExpanded = false
    private var count by mutableIntStateOf(subscriptions.size)

    /** The source's row: its icon, name and subscription count; tapped to list them, held to remove them all. */
    @Composable
    override fun Content() {
        val context = LocalContext.current
        val colors = LocalViewColors.current
        Row(
            Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onLongClick = { showRemoveAllSubscriptionsDialog(context) },
                    onClick = {
                        isExpanded = !isExpanded
                        toggleSubscriptions()
                    },
                )
                .padding(vertical = 10.dp),
            verticalAlignment = ViewCenter,
        ) {
            // 28 pixels, not dp: the old row set the icon's margin in raw pixels.
            Spacer(Modifier.width(with(LocalDensity.current) { 28.toDp() }))
            ExtensionIcon(endMargin = 9.dp) { view ->
                parserIcon?.let { view.setImageDrawable(it) }
                    ?: view.setImageResource(R.drawable.control_background_40dp)
            }
            BasicText(
                parserName,
                Modifier.weight(1f),
                style = viewText(Fonts.poppinsSemiBold, 15.sp, colors.textPrimary),
            )
            if (count > 0) {
                BasicText(
                    count.toString(),
                    Modifier.padding(12.dp),
                    style = viewText(Fonts.poppinsBold, 14.sp, colors.textPrimary),
                )
            }
            Image(
                painterResource(R.drawable.ui_bg),
                null,
                colorFilter = ColorFilter.tint(colors.onBackground),
            )
        }
    }

    private fun showRemoveAllSubscriptionsDialog(context: Context) {
        context.customAlertDialog().apply {
            setTitle(R.string.remove_all_subscriptions)
            setMessage(R.string.remove_all_subscriptions_desc, parserName)
            setPosButton(R.string.ok) { removeAllSubscriptions() }
            setNegButton(R.string.cancel)
            show()
        }
    }

    private fun removeAllSubscriptions() {
        subscriptions.forEach { subscription ->
            SubscriptionHelper.deleteSubscription(subscription.id, false)
        }
        if (isExpanded) {
            val startPosition = adapter.getAdapterPosition(this) + 1
            repeat(subscriptions.size) {
                adapter.removeGroupAtAdapterPosition(startPosition)
            }
        }
        subscriptions.clear()
        count = 0
        onGroupRemoved(this)
    }

    private fun removeSubscription(id: Any?) {
        subscriptions.removeAll { it.id == id }
        count = subscriptions.size
        if (subscriptions.isEmpty()) onGroupRemoved(this)
    }

    private fun toggleSubscriptions() {
        val startPosition = adapter.getAdapterPosition(this) + 1
        if (isExpanded) {
            subscriptions.forEachIndexed { index, subscribeMedia ->
                adapter.add(
                    startPosition + index,
                    SubscriptionItem(subscribeMedia.id, subscribeMedia, adapter) { removedId ->
                        removeSubscription(removedId)
                    })
            }
        } else {
            repeat(subscriptions.size) {
                adapter.removeGroupAtAdapterPosition(startPosition)
            }
        }
    }

}