package ani.dantotsu.media

import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.connections.mangaupdates.MUSearchResult

class MangaUpdatesSearchAdapter(
        private val results: List<MUSearchResult>,
        private val onItemClick: (MUSearchResult) -> Unit
) : RecyclerView.Adapter<MediaCardHolder>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = MediaCardHolder(parent.context)

    override fun onBindViewHolder(holder: MediaCardHolder, position: Int) {
        val series = results[position]
        holder.show(
            MediaCardModel(
                cover = series.record?.image?.url?.original,
                coverTransition = null,
                title = series.record?.title ?: series.hit_title ?: "",
                score = null,
                // The View card left its progress line in place, empty.
                progress = "",
                total = "",
            ),
            onClick = { onItemClick(series) },
            // Opens the series on MangaUpdates.
            onLongClick = {
                series.record?.url?.let { url ->
                    holder.itemView.context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                }
            },
            titleModes = TitleMode.MARQUEE to TitleMode.EXPANDED,
        )
    }

    override fun getItemCount(): Int = results.size
}
