package ani.dantotsu.media

import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.connections.simkl.SimklApi

/**
 * Compact media-card strip for the Simkl page's Relations / Recommendations sections — the same
 * card shape AniList uses. A tap opens that entry's [SimklMediaActivity].
 */
class SimklMediaCardAdapter(
    private val cards: List<Card>,
    private val onClick: (Long) -> Unit,
) : RecyclerView.Adapter<MediaCardHolder>() {

    data class Card(
        val title: String,
        val posterPath: String?,
        val label: String?,
        val simklId: Long?,
    )

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = MediaCardHolder(parent.context)

    override fun onBindViewHolder(holder: MediaCardHolder, position: Int) {
        val card = cards[position]
        holder.show(
            MediaCardModel(
                cover = SimklApi.posterUrl(card.posterPath),
                coverTransition = null,
                title = card.title,
                score = null,
                progress = null,
                total = "",
                typeLabel = card.label?.takeIf { it.isNotBlank() }?.replace('_', ' '),
            ),
            onClick = { card.simklId?.let(onClick) },
            onLongClick = {
                card.simklId?.let {
                    holder.itemView.context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse("https://simkl.com/anime/$it"))
                    )
                }
            },
            coverLoader = CrossFadeCoverLoader,
        )
    }

    override fun getItemCount() = cards.size
}
