package ani.dantotsu.ui.compose

import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import ani.dantotsu.R
import com.xwray.groupie.GroupieViewHolder
import com.xwray.groupie.Item

/**
 * A Groupie item drawn in Compose. In a GroupAdapter's RecyclerView its row is a ComposeView; in a
 * Compose list, [GroupieRow] draws its [Content] straight into the list's own composition, so no
 * View sits between them (mouse input reaches a nested ComposeView only in part).
 */
abstract class ComposeItem : Item<GroupieViewHolder>() {
    @Composable
    abstract fun Content()

    override fun getLayout(): Int = R.layout.compose_item

    override fun bind(viewHolder: GroupieViewHolder, position: Int) {
        (viewHolder.itemView as ComposeView).setContent { ViewTheme { Content() } }
    }

    override fun createViewHolder(itemView: View): GroupieViewHolder = GroupieViewHolder(itemView)
}
