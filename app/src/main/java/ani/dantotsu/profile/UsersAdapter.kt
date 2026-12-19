package ani.dantotsu.profile

import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView

/** Users as wide rows, or as avatar tiles in a grid; each opens its profile. */
class UsersAdapter(private val user: MutableList<User>, private val grid: Boolean = false) :
    RecyclerView.Adapter<UserCardHolder>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = UserCardHolder(parent.context, grid)

    override fun onBindViewHolder(holder: UserCardHolder, position: Int) {
        val user = user.getOrNull(position) ?: return
        if (grid) holder.showTile(user) else holder.showRow(user)
    }

    override fun getItemCount(): Int = user.size
}
