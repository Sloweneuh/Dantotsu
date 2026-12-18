package ani.dantotsu.media

import android.content.Intent
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import java.io.Serializable

class AuthorAdapter(
    private val authorList: MutableList<Author>,
) : RecyclerView.Adapter<PersonCardHolder>() {
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = PersonCardHolder(parent.context)

    override fun onBindViewHolder(holder: PersonCardHolder, position: Int) {
        val author = authorList.getOrNull(position) ?: return
        val context = holder.itemView.context
        holder.show(
            title = author.name ?: "",
            // An empty line when there is none: the View card kept its height.
            caption = author.role ?: "",
            cover = author.image,
            onClick = { cover ->
                openWithCover(context, Intent(context, AuthorActivity::class.java).putExtra("author", author as Serializable), cover)
            },
        )
    }

    override fun getItemCount(): Int = authorList.size
}
