package ani.dantotsu.profile

import android.text.SpannableString
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ani.dantotsu.ui.compose.ComposeItem

/** A user on a follow list: a [UserRow], or in the grid layout a [UserTile]. */
class FollowerItem(
    private val grid: Boolean,
    private val id: Int,
    private val name: SpannableString,
    private val avatar: String?,
    private val banner: String?,
    val clickCallback: (Int) -> Unit,
    /** Set on a follow request row (list layout only): the buttons that answer or withdraw it. */
    private val requestActions: RequestActions? = null,
) : ComposeItem() {

    /**
     * [sent]: the viewer's own request, which can only be withdrawn; otherwise one sent to them.
     * [onAction] gets true for Accept, false for Decline or Withdraw.
     */
    class RequestActions(val sent: Boolean, val onAction: (accept: Boolean) -> Unit)

    private var working by mutableStateOf(false)

    /** Re-enables the buttons after an action that failed. */
    fun setBusy(busy: Boolean) {
        working = busy
    }

    @Composable
    override fun Content() {
        if (grid) {
            UserTile(name.toString(), avatar, onClick = { clickCallback(id) })
        } else {
            UserRow(
                name, avatar, banner,
                onClick = { clickCallback(id) },
                requestActions = requestActions?.let { actions ->
                    FollowerItem.RequestActions(actions.sent) { accept ->
                        working = true
                        actions.onAction(accept)
                    }
                },
                busy = working,
            )
        }
    }
}
