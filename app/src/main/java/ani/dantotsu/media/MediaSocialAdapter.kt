package ani.dantotsu.media

import android.view.ViewGroup
import androidx.fragment.app.FragmentActivity
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.getAppString
import ani.dantotsu.profile.User
import ani.dantotsu.profile.UserCardHolder
import ani.dantotsu.profile.UserTileStats

/** The people the viewer follows who have this media in a list: status, score and progress. */
class MediaSocialAdapter(
    val user: ArrayList<User>,
    val type: String,
    val activity: FragmentActivity
) : RecyclerView.Adapter<UserCardHolder>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = UserCardHolder(parent.context, grid = true)

    override fun onBindViewHolder(holder: UserCardHolder, position: Int) {
        val user = user[position]
        val status = when (user.status) {
            "CURRENT" -> getAppString(if (type == "ANIME") R.string.watching else R.string.reading)
            else -> user.status ?: ""
        }
        holder.showTile(
            user,
            UserTileStats(
                status = status,
                score = user.score?.div(10.0) ?: 0.0,
                progress = user.progress.toString(),
                total = " | ${user.totalEpisodes ?: "~"}",
            ),
        )
    }

    override fun getItemCount(): Int = user.size
}
