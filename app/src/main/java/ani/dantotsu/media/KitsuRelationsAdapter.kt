package ani.dantotsu.media

import android.content.Intent
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.connections.kitsu.KitsuApi

/**
 * Kitsu related-media strip — the same compact media cards AniList's relations section uses
 * ([MediaAdaptor] type 0), but built straight from [KitsuApi.Relation] so a tap opens the Kitsu
 * media page rather than an AniList one.
 */
class KitsuRelationsAdapter(
    private val relations: List<KitsuApi.Relation>,
    private val onItemClick: (KitsuApi.Relation) -> Unit,
) : RecyclerView.Adapter<MediaCardHolder>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = MediaCardHolder(parent.context)

    override fun onBindViewHolder(holder: MediaCardHolder, position: Int) {
        val rel = relations[position]
        val media = rel.media
        holder.show(
            MediaCardModel(
                cover = media.posterImage?.medium ?: media.posterImage?.original ?: media.posterImage?.small,
                coverTransition = null,
                title = media.canonicalTitle
                    ?: media.titles?.values?.firstOrNull { !it.isNullOrBlank() } ?: "",
                score = null,
                progress = null,
                total = "",
                typeLabel = rel.role.replace('_', ' '),
                typeIcon = InfoExtraSections.typeIcon(rel.isAnime, media.subtype),
            ),
            onClick = { onItemClick(rel) },
            onLongClick = { openInBrowser(rel, holder.itemView) },
            coverLoader = CrossFadeCoverLoader,
        )
    }

    private fun openInBrowser(rel: KitsuApi.Relation, view: View) {
        val kind = if (rel.isAnime) "anime" else "manga"
        view.context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("${KitsuApi.WEB_URL}/$kind/${rel.media.slug ?: rel.id}"))
        )
    }

    override fun getItemCount() = relations.size
}
