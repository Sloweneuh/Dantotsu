package ani.dantotsu.media

import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.connections.comick.ComickListComic
import ani.dantotsu.connections.comick.displayTitle
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade

class ComickListComicAdapter(
    private val onItemClick: (ComickListComic) -> Unit
) : RecyclerView.Adapter<MediaCardHolder>() {

    private val items = mutableListOf<ComickListComic>()

    fun appendItems(newItems: List<ComickListComic>) {
        val start = items.size
        items.addAll(newItems)
        notifyItemRangeInserted(start, newItems.size)
    }

    fun setItems(newItems: List<ComickListComic>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun getItemCount() = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = MediaCardHolder(parent.context)

    override fun onBindViewHolder(holder: MediaCardHolder, position: Int) {
        val comic = items[position]
        val context = holder.itemView.context
        val b2key = comic.md_covers?.firstOrNull()?.b2key
        val thumbUrl = b2key?.let {
            val lastDot = it.lastIndexOf('.')
            val thumbKey = if (lastDot > 0) it.substring(0, lastDot) + "-s" + it.substring(lastDot) else "$it-s"
            "https://meo.comick.pictures/$thumbKey"
        }
        val lastCh = comic.last_chapter?.takeIf { it > 0 }
        holder.show(
            MediaCardModel(
                cover = thumbUrl,
                coverTransition = null,
                title = comic.displayTitle() ?: context.getString(R.string.unknown),
                score = null,
                progress = lastCh?.let { if (it == it.toLong().toDouble()) it.toLong().toString() else it.toString() },
                total = " ${context.getString(R.string.comick_chapters_count)}",
            ),
            onClick = { onItemClick(comic) },
            // Opens the comic on the site.
            onLongClick = {
                val slug = comic.slug
                if (!slug.isNullOrBlank()) {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://comick.dev/comic/$slug")))
                }
            },
            titleModes = TitleMode.TWO_LINES to TitleMode.EXPANDED,
            coverLoader = { view, url ->
                if (url != null && b2key != null) Glide.with(view.context)
                    .load(url)
                    .thumbnail(Glide.with(view.context).load("https://meo.comick.pictures/$b2key"))
                    .transition(withCrossFade())
                    .into(view)
            },
        )
    }
}
