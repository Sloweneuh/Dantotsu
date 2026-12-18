package ani.dantotsu.media

import android.content.Intent
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.copyToClipboard
import java.io.Serializable

class StudioAdapter(
    private val studioList: MutableList<Studio>
) : RecyclerView.Adapter<PersonCardHolder>() {
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = PersonCardHolder(parent.context)

    override fun onBindViewHolder(holder: PersonCardHolder, position: Int) {
        val studio = studioList.getOrNull(position) ?: return
        val context = holder.itemView.context
        holder.show(
            title = studio.name,
            caption = null,
            cover = studio.imageUrl,
            onClick = { cover ->
                openWithCover(context, Intent(context, StudioActivity::class.java).putExtra("studio", studio as Serializable), cover)
            },
            onLongClick = { copyToClipboard(studio.name) },
        )
    }

    override fun getItemCount(): Int = studioList.size
}
