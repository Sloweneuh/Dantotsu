package ani.dantotsu.home

import android.content.Intent
import ani.dantotsu.util.Logger
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.app.ActivityOptionsCompat
import androidx.core.view.ViewCompat
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.blurImage
import ani.dantotsu.connections.anilist.api.isHiatusStatus
import ani.dantotsu.connections.anilist.api.isReleasingStatus
import ani.dantotsu.loadImage
import ani.dantotsu.media.Media
import android.text.method.LinkMovementMethod
import android.text.util.Linkify
import ani.dantotsu.setSafeOnClickListener
import ani.dantotsu.mediaCoverTransitionName

class UnreleasedEpisodesAdapter(
    private val mediaList: List<Media>,
    private val unreleasedInfo: Map<Int, ani.dantotsu.connections.malsync.UnreleasedEpisodeInfo>,
    private var type: Int = 0 // 0 = grid/compact, 1 = list/large
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {



    override fun getItemViewType(position: Int): Int = type

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return when (viewType) {
            0 -> ani.dantotsu.media.MediaCardHolder(parent.context)
            1 -> ani.dantotsu.media.MediaLargeCardHolder(parent.context)
            else -> throw IllegalArgumentException("Invalid view type")
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val media = mediaList[position]
        val info = unreleasedInfo[media.id] // May be null if no MALSync data

        when (holder) {
            is ani.dantotsu.media.MediaCardHolder -> bindCompactView(holder, media, info)
            is ani.dantotsu.media.MediaLargeCardHolder -> bindLargeView(holder, media, info)
        }
    }

    private fun bindCompactView(h: ani.dantotsu.media.MediaCardHolder, media: Media, info: ani.dantotsu.connections.malsync.UnreleasedEpisodeInfo?) {
        val context = h.itemView.context
        val totalEpisodes = media.anime?.totalEpisodes
        val score = if (media.userScore == 0) (media.meanScore ?: 0) else media.userScore
        // The episode count in the user's language, unless it's all of them already.
        val total = if (info != null && !(totalEpisodes != null && info.lastEpisode == totalEpisodes)) {
            " | ${info.lastEpisode} | ${totalEpisodes ?: "~"}"
        } else " | ${totalEpisodes ?: "~"}"
        h.show(
            ani.dantotsu.media.MediaCardModel(
                cover = media.cover,
                // Its own name, so the cover flies back to this row and not the first one.
                coverTransition = mediaCoverTransitionName(media.id),
                title = media.userPreferredName,
                score = if (score > 0) (score / 10.0).toString() else null,
                userScored = media.userScore != 0,
                progress = (media.userProgress ?: 0).toString(),
                total = total,
                // Only for anime still airing.
                airing = if (isReleasingStatus(media.status)) ani.dantotsu.media.Airing.ONGOING else null,
                // The language the episodes are counted in.
                label = info?.takeIf { it.languageDisplay.isNotEmpty() }?.let {
                    ani.dantotsu.media.CoverLabel(
                        ani.dantotsu.connections.malsync.LanguageMapper.shortCode(it.languageId),
                        ani.dantotsu.connections.malsync.LanguageMapper.mapLanguage(it.languageId).iconRes,
                    )
                },
                raised = true,
                titleFlush = true,
            ),
            onClick = { image -> ani.dantotsu.media.openMediaDetails(context, media, image) },
            onLongClick = { ani.dantotsu.media.openMediaListEditor(context, media) },
        )
    }

    private fun bindLargeView(h: ani.dantotsu.media.MediaLargeCardHolder, media: Media, info: ani.dantotsu.connections.malsync.UnreleasedEpisodeInfo?) {
        val context = h.itemView.context
        val totalEpisodes = media.anime?.totalEpisodes
        val score = if (media.userScore == 0) (media.meanScore ?: 0) else media.userScore
        // The episode count in the user's language, unless it's all of them already.
        val total = if (info != null && !(totalEpisodes != null && info.lastEpisode == totalEpisodes)) {
            "${info.lastEpisode} | ${totalEpisodes ?: "~"}"
        } else (totalEpisodes ?: "~").toString()
        // The language the episodes are counted in, on the cover.
        val language = info?.takeIf { it.languageDisplay.isNotEmpty() }?.let {
            ani.dantotsu.media.CoverLabel(
                ani.dantotsu.connections.malsync.LanguageMapper.shortCode(it.languageId),
                ani.dantotsu.connections.malsync.LanguageMapper.mapLanguage(it.languageId).iconRes,
            )
        }
        h.show(
            ani.dantotsu.media.MediaLargeCardModel(
                cover = media.cover,
                // Its own name, so the cover flies back to this row and not the first one.
                coverTransition = mediaCoverTransitionName(media.id),
                banner = media.banner ?: media.cover,
                title = media.userPreferredName,
                score = if (score > 0) (score / 10.0).toString() else null,
                userScored = media.userScore != 0,
                airing = ani.dantotsu.media.airingOf(media.status),
                label = language,
                status = media.status?.takeIf { it.isNotBlank() },
                synopsis = ani.dantotsu.media.htmlSynopsis(media.description)
                    ?: context.getString(R.string.no_description_available),
                progress = ani.dantotsu.media.LargeProgress((media.userProgress ?: 0).toString(), total, ""),
            ),
            onClick = { image -> ani.dantotsu.media.openMediaDetails(context, media, image) },
            onLongClick = { ani.dantotsu.media.openMediaListEditor(context, media) },
        )
    }

    override fun getItemCount(): Int = mediaList.size
}
