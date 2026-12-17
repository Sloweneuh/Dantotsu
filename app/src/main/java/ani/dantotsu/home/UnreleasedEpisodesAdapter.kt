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
import ani.dantotsu.databinding.ItemUnreleasedEpisodeBinding
import ani.dantotsu.loadImage
import ani.dantotsu.media.Media
import android.text.method.LinkMovementMethod
import android.text.util.Linkify
import ani.dantotsu.setSafeOnClickListener
import ani.dantotsu.media.withPressFeedback
import ani.dantotsu.mediaCoverTransitionName

class UnreleasedEpisodesAdapter(
    private val mediaList: List<Media>,
    private val unreleasedInfo: Map<Int, ani.dantotsu.connections.malsync.UnreleasedEpisodeInfo>,
    private var type: Int = 0 // 0 = grid/compact, 1 = list/large
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    inner class CompactViewHolder(val binding: ItemUnreleasedEpisodeBinding) :
        RecyclerView.ViewHolder(binding.root)


    override fun getItemViewType(position: Int): Int = type

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return when (viewType) {
            0 -> CompactViewHolder(
                ItemUnreleasedEpisodeBinding.inflate(
                    LayoutInflater.from(parent.context),
                    parent,
                    false
                ).withPressFeedback()
            )
            1 -> ani.dantotsu.media.MediaLargeCardHolder(parent.context)
            else -> throw IllegalArgumentException("Invalid view type")
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val media = mediaList[position]
        val info = unreleasedInfo[media.id] // May be null if no MALSync data

        when (holder) {
            is CompactViewHolder -> bindCompactView(holder.binding, media, info)
            is ani.dantotsu.media.MediaLargeCardHolder -> bindLargeView(holder, media, info)
        }
    }

    @android.annotation.SuppressLint("SetTextI18n")
    private fun bindCompactView(binding: ItemUnreleasedEpisodeBinding, media: Media, info: ani.dantotsu.connections.malsync.UnreleasedEpisodeInfo?) {
        binding.apply {
            // Load cover image
            itemCompactImage.loadImage(media.cover)
            // Its own name, so the cover flies back to this row and not the first one.
            ViewCompat.setTransitionName(itemCompactImage, mediaCoverTransitionName(media.id))

            // Set title
            itemCompactTitle.text = media.userPreferredName

            // Set progress text
            itemCompactUserProgress.text = (media.userProgress ?: 0).toString()

            val totalEpisodes = media.anime?.totalEpisodes

            // Don't show MALSync episode count if it matches the total (all episodes released)
            if (info != null) {
                if (totalEpisodes != null && info.lastEpisode == totalEpisodes) {
                    // Don't show middle number when language episode count matches total
                    itemCompactTotal.text = " | $totalEpisodes"
                } else {
                    // Show language episode count when it differs from total
                    itemCompactTotal.text = " | ${info.lastEpisode} | ${totalEpisodes ?: "~"}"
                }
            } else {
                // Standard display without MALSync data
                itemCompactTotal.text = " | ${totalEpisodes ?: "~"}"
            }

            // Set language badge with icon and code - hide if empty
            if (info != null && info.languageDisplay.isNotEmpty()) {
                val languageOption = ani.dantotsu.connections.malsync.LanguageMapper.mapLanguage(info.languageId)
                itemCompactLanguageIcon.setImageResource(languageOption.iconRes)
                // Extract short language code (e.g., "EN" from "English", or first 2 chars from languageId)
                val languageCode = ani.dantotsu.connections.malsync.LanguageMapper.shortCode(info.languageId)
                itemCompactLanguageCode.text = languageCode
                itemCompactLanguageBG.visibility = View.VISIBLE
            } else {
                itemCompactLanguageBG.visibility = View.GONE
            }

            // Set score - divide by 10.0 to match Anilist format, fallback to mean score
            val score = if (media.userScore == 0) (media.meanScore ?: 0) else media.userScore
            if (score > 0) {
                itemCompactScore.text = (score / 10.0).toString()
                itemCompactScoreBG.background = ContextCompat.getDrawable(
                    root.context,
                    if (media.userScore != 0) R.drawable.item_user_score else R.drawable.item_score
                )
                    // use badge variant that matches score corners when user score exists
                    try {
                        val isUser = media.userScore != 0
                        itemCompactLanguageBG.setBackgroundResource(
                            if (isUser) R.drawable.item_language_badge_user else R.drawable.item_language_badge
                        )
                        itemCompactLanguageBG.backgroundTintList = itemCompactScoreBG.backgroundTintList
                    } catch (e: Exception) { Logger.log(e) }
                itemCompactScoreBG.visibility = View.VISIBLE
            } else {
                itemCompactScoreBG.visibility = View.GONE
            }

            // Show the "currently airing" indicator only for anime with status RELEASING
            if (isReleasingStatus(media.status)) {
                itemCompactScoreContainer.visibility = View.VISIBLE
            } else {
                itemCompactScoreContainer.visibility = View.GONE
            }

            // Handle click to open media details
            val clickAction = {
                val intent = Intent(root.context, ani.dantotsu.media.MediaDetailsActivity::class.java)
                    .putExtra("media", media)
                intent.putExtra("transitionName", ViewCompat.getTransitionName(itemCompactImage))
                val activity = (root.context as? androidx.fragment.app.FragmentActivity)
                val options = if (activity != null) {
                    ActivityOptionsCompat.makeSceneTransitionAnimation(
                        activity,
                        itemCompactImage,
                        ViewCompat.getTransitionName(itemCompactImage)!!
                    ).toBundle()
                } else null

                ContextCompat.startActivity(root.context, intent, options)
            }
            root.setSafeOnClickListener { clickAction() }
            itemCompactImage.setSafeOnClickListener { clickAction() }
            itemCompactTitle.setSafeOnClickListener { clickAction() }

            // Handle long click to open list editor
            itemCompactImage.setOnLongClickListener {
                val activity = it.context as? androidx.fragment.app.FragmentActivity
                if (activity != null && activity.supportFragmentManager.findFragmentByTag("list") == null) {
                    ani.dantotsu.media.MediaListDialogSmallFragment.newInstance(media)
                        .show(activity.supportFragmentManager, "list")
                }
                true
            }
        }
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
