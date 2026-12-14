package ani.dantotsu.media

import android.annotation.SuppressLint
import android.text.SpannableString
import android.text.method.LinkMovementMethod
import android.text.util.Linkify
import androidx.core.text.HtmlCompat
import android.text.method.ScrollingMovementMethod
import android.view.MotionEvent
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.ImageView
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.FragmentActivity
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import ani.dantotsu.R
import ani.dantotsu.blurImage
import ani.dantotsu.connections.anilist.api.isHiatusStatus
import ani.dantotsu.connections.anilist.api.isReleasingStatus
import ani.dantotsu.connections.anilist.api.mediaStatusOf
import ani.dantotsu.connections.mangaupdates.isMuNovelType
import ani.dantotsu.currActivity
import ani.dantotsu.isOnline
import ani.dantotsu.databinding.ItemMediaCompactBinding
import ani.dantotsu.databinding.ItemMediaLargeBinding
import ani.dantotsu.databinding.ItemMediaPageBinding
import ani.dantotsu.databinding.ItemMediaPageSmallBinding
import ani.dantotsu.loadImage
import ani.dantotsu.mediaCoverTransitionName
import ani.dantotsu.setSafeOnClickListener
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.materialDialog
import com.flaviofaria.kenburnsview.RandomTransitionGenerator
import java.io.Serializable


class MediaAdaptor(
    var type: Int,
    private val mediaList: MutableList<Media>?,
    private val activity: FragmentActivity,
    private val matchParent: Boolean = false,
    private val viewPager: ViewPager2? = null,
    private val fav: Boolean = false,
    private val fromMalStack: Boolean = false,
    private val currentMedia: Media? = null,
    /** A stack mixing kinds of work, whose cards each say which they are. */
    private val mixedTypes: Boolean = false,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private enum class MediaKind { ANIME, MANGA, NOVEL }

    private fun mediaKind(media: Media): MediaKind? = when {
        media.anime != null -> MediaKind.ANIME
        media.manga != null && isMuNovelType(media.format) -> MediaKind.NOVEL
        media.manga != null -> MediaKind.MANGA
        else -> null
    }

    /**
     * When [currentMedia] is set (i.e. this adapter renders a "Recommended" carousel), recommended
     * items can cross media type (an anime's recommendation can be a manga/novel, and vice versa),
     * which the compact card otherwise gives no indication of. Returns the label/icon to badge the
     * item with, mirroring the existing Novel badge, or null if the type matches or is unknown.
     */
    private fun differingTypeBadge(media: Media): Pair<Int, Int>? {
        val current = currentMedia?.let { mediaKind(it) } ?: return null
        val item = mediaKind(media) ?: return null
        if (current == item) return null
        return when (item) {
            MediaKind.ANIME -> R.string.anime to R.drawable.ic_round_movie_filter_24
            MediaKind.MANGA -> R.string.manga to R.drawable.ic_round_import_contacts_24
            MediaKind.NOVEL -> R.string.novel to R.drawable.ic_round_book_24
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return when (type) {
            0 -> MediaViewHolder(
                ItemMediaCompactBinding.inflate(
                    LayoutInflater.from(parent.context),
                    parent,
                    false
                )
            )

            1 -> MediaLargeViewHolder(
                ItemMediaLargeBinding.inflate(
                    LayoutInflater.from(parent.context),
                    parent,
                    false
                )
            )

            2 -> MediaPageViewHolder(
                ItemMediaPageBinding.inflate(
                    LayoutInflater.from(parent.context),
                    parent,
                    false
                )
            )

            3 -> MediaPageSmallViewHolder(
                ItemMediaPageSmallBinding.inflate(
                    LayoutInflater.from(parent.context),
                    parent,
                    false
                )
            )

            else -> throw IllegalArgumentException()
        }

    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (type) {
            0 -> {
                val b = (holder as MediaViewHolder).binding
                animateEntrance(b.root, position)
                val media = mediaList?.getOrNull(position)
                if (media != null) {
                    b.itemCompactImage.loadImage(media.cover)
                    // Its own name, so the cover flies back to this row and not the first one.
                    ViewCompat.setTransitionName(b.itemCompactImage, mediaCoverTransitionName(media.id))
                    run {
                        val isReleasing = isReleasingStatus(media.status)
                        val isHiatus = isHiatusStatus(media.status)
                        if (isReleasing || isHiatus) {
                            b.itemCompactOngoing.isVisible = true
                            try {
                                val dot = b.itemCompactOngoing.getChildAt(0)
                                if (isHiatus) dot?.setBackgroundResource(R.drawable.item_hiatus) else dot?.setBackgroundResource(R.drawable.item_ongoing)
                            } catch (e: Exception) {
                            }
                        } else {
                            b.itemCompactOngoing.isVisible = false
                        }
                    }
                    b.itemCompactTitle.text = media.userPreferredName
                    b.itemCompactScore.text =
                        ((if (media.userScore == 0) (media.meanScore
                            ?: 0) else media.userScore) / 10.0).toString()
                    b.itemCompactScoreBG.background = ContextCompat.getDrawable(
                        b.root.context,
                        (if (media.userScore != 0) R.drawable.item_user_score else R.drawable.item_score)
                    )
                    // mirror score badge tint on other top badges when available
                    b.itemCompactUserProgress.text = (media.userProgress ?: "~").toString()
                    if (media.relation != null) {
                        b.itemCompactRelation.text = "${media.relation}  "
                        b.itemCompactType.visibility = View.VISIBLE
                    } else if (currentMedia != null) {
                        // Recommendation context: badge only when the item's type actually
                        // differs from the media the recommendations came from, in both the
                        // carousel and the fullscreen "see more" list.
                        val typeBadge = differingTypeBadge(media)
                        if (typeBadge != null) {
                            val (labelRes, iconRes) = typeBadge
                            b.itemCompactRelation.text = activity.getString(labelRes)
                            b.itemCompactTypeImage.setImageDrawable(
                                AppCompatResources.getDrawable(activity, iconRes)
                            )
                            b.itemCompactType.visibility = View.VISIBLE
                        } else {
                            b.itemCompactType.visibility = View.GONE
                        }
                    } else if (StackFilters.typeLine(activity, media, mixedTypes, novels = fromMalStack) != null) {
                        // What kind of work it is: on every card of a mixed stack, on a novel's in other stacks.
                        val (label, icon) = StackFilters.typeLine(activity, media, mixedTypes, novels = fromMalStack)!!
                        b.itemCompactRelation.text = label
                        b.itemCompactTypeImage.setImageResource(icon)
                        b.itemCompactType.visibility = View.VISIBLE
                    } else {
                        b.itemCompactType.visibility = View.GONE
                    }
                    if (media.anime != null) {
                        if (media.relation != null) b.itemCompactTypeImage.setImageDrawable(
                            AppCompatResources.getDrawable(
                                activity,
                                R.drawable.ic_round_movie_filter_24
                            )
                        )
                        b.itemCompactTotal.text =
                            " | ${if (media.anime.displayReleaseProgress != null) (media.anime.displayReleaseProgress.toString() + " | " + (media.anime.totalEpisodes ?: "~").toString()) else (media.anime.totalEpisodes ?: "~").toString()}"
                    } else if (media.manga != null) {
                        if (media.relation != null) b.itemCompactTypeImage.setImageDrawable(
                            AppCompatResources.getDrawable(
                                activity,
                                InfoExtraSections.typeIcon(false, media.format)
                            )
                        )
                        // MangaUpdates has no reliable total, so show its latest chapter in the
                        // middle slot and leave the total as "~".
                        b.itemCompactTotal.text = media.muLatestChapter?.let { " | $it | ~" }
                            ?: " | ${media.manga.totalChapters ?: "~"}"
                    }
                    // compact layout has no info button; skip showing MAL intro here
                    b.itemCompactProgressContainer.visibility = if (fav) View.GONE else View.VISIBLE
                    b.itemCompactSourceBadge.visibility =
                        if (media.muSeriesId != null) View.VISIBLE else View.GONE
                }
            }

            1 -> {
                val b = (holder as MediaLargeViewHolder).binding
                animateEntrance(b.root, position, rise = true)
                val media = mediaList?.get(position)
                if (media != null) {
                    b.itemCompactImage.loadImage(media.cover)
                    ViewCompat.setTransitionName(b.itemCompactImage, mediaCoverTransitionName(media.id))
                    blurImage(b.itemCompactBanner, media.banner ?: media.cover)
                    run {
                        val isReleasing = isReleasingStatus(media.status)
                        val isHiatus = isHiatusStatus(media.status)
                        if (isReleasing || isHiatus) {
                            b.itemCompactOngoing.isVisible = true
                            try {
                                val dot = b.itemCompactOngoing.getChildAt(0)
                                if (isHiatus) dot?.setBackgroundResource(R.drawable.item_hiatus) else dot?.setBackgroundResource(R.drawable.item_ongoing)
                            } catch (e: Exception) {
                            }
                        } else {
                            b.itemCompactOngoing.isVisible = false
                        }
                    }
                    b.itemCompactTitle.text = media.userPreferredName
                    b.itemCompactScore.text =
                        ((if (media.userScore == 0) (media.meanScore
                            ?: 0) else media.userScore) / 10.0).toString()
                    b.itemCompactScoreBG.background = ContextCompat.getDrawable(
                        b.root.context,
                        (if (media.userScore != 0) R.drawable.item_user_score else R.drawable.item_score)
                    )
                    // mirror score badge tint on other top badges when available
                    // AniList media hold the translated label already; MangaUpdates ones and old
                    // downloads can hold a raw token ("RELEASING"), which is read back and labelled.
                    b.itemCompactStatus.text =
                        mediaStatusOf(media.status)?.toString() ?: media.status ?: ""
                    b.itemCompactStatus.visibility = if (!b.itemCompactStatus.text.isNullOrBlank()) View.VISIBLE else View.GONE
                    // Synopsis preview (stripped from HTML) and user progress
                    try {
                        val synopsis = synopsisOf(media.description)
                        b.itemCompactSynopsis.text =
                            synopsis ?: activity.getString(R.string.no_description_available)
                        b.itemCompactSynopsis.movementMethod = LinkMovementMethod.getInstance()
                        b.itemCompactSynopsis.scrollTo(0, 0)
                        b.itemCompactSynopsis.setOnTouchListener { v, event ->
                            when (event.action) {
                                MotionEvent.ACTION_DOWN -> v.parent?.requestDisallowInterceptTouchEvent(true)
                                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.parent?.requestDisallowInterceptTouchEvent(false)
                            }
                            false
                        }
                    } catch (e: Exception) {
                        b.itemCompactSynopsis.text = activity.getString(R.string.no_description_available)
                        b.itemCompactSynopsis.scrollTo(0, 0)
                    }
                    b.itemUserProgressLarge.text = (media.userProgress ?: "~").toString()
                    // Show 'Novel' badge when media is a novel (format == NOVEL)
                    try {
                        if (media.relation != null) {
                            b.itemCompactRelation.text = "${media.relation}  "
                            b.itemCompactType.visibility = View.VISIBLE
                        } else if (currentMedia != null) {
                            // Recommendation context: badge only when the item's type actually
                            // differs from the media the recommendations came from, in both the
                            // carousel and the fullscreen "see more" list.
                            val typeBadge = differingTypeBadge(media)
                            if (typeBadge != null) {
                                val (labelRes, iconRes) = typeBadge
                                b.itemCompactRelation.text = activity.getString(labelRes)
                                b.itemCompactTypeImage.setImageDrawable(
                                    AppCompatResources.getDrawable(activity, iconRes)
                                )
                                b.itemCompactType.visibility = View.VISIBLE
                            } else {
                                b.itemCompactType.visibility = View.GONE
                            }
                        } else if (StackFilters.typeLine(activity, media, mixedTypes, novels = fromMalStack) != null) {
                            // What kind of work it is: on every card of a mixed stack, on a novel's in other stacks.
                            val (label, icon) = StackFilters.typeLine(activity, media, mixedTypes, novels = fromMalStack)!!
                            b.itemCompactRelation.text = label
                            b.itemCompactTypeImage.setImageResource(icon)
                            b.itemCompactType.visibility = View.VISIBLE
                        } else {
                            b.itemCompactType.visibility = View.GONE
                        }
                    } catch (e: Exception) {
                        b.itemCompactType.visibility = View.GONE
                    }
                    if (media.anime != null) {
                        val itemTotal = " " + if ((media.anime.totalEpisodes
                                ?: 0) != 1
                        ) currActivity()!!.getString(R.string.episode_plural) else currActivity()!!.getString(
                            R.string.episode_singular
                        )
                        b.itemTotal.text = itemTotal
                        // Show only total count here; separator is handled in layout
                        b.itemCompactTotal.text = (media.anime.totalEpisodes ?: "??").toString()
                    } else if (media.manga != null) {
                        val itemTotal = " " + if ((media.manga.totalChapters
                                ?: 0) != 1
                        ) currActivity()!!.getString(R.string.chapter_plural) else currActivity()!!.getString(
                            R.string.chapter_singular
                        )
                        b.itemTotal.text = itemTotal
                        b.itemCompactTotal.text =
                            (media.muLatestChapter ?: media.manga.totalChapters ?: "??").toString()
                    }
                    if (position == mediaList!!.size - 2 && viewPager != null) viewPager.post {
                        val start = mediaList.size
                        mediaList.addAll(mediaList)
                        val end = mediaList.size - start
                        notifyItemRangeInserted(start, end)
                    }
                    // Info button: show scraped MAL intro if available (large layout)
                    try {
                        if (!activity.isFinishing && media.malIntro != null && media.malIntro!!.isNotBlank()) {
                            b.itemInfoButton.visibility = View.VISIBLE
                            b.itemInfoButton.setOnClickListener {
                                try {
                                    val inflater = LayoutInflater.from(activity)
                                    val popupView = inflater.inflate(R.layout.speech_bubble_popup, null)
                                    val popupText = popupView.findViewById<android.widget.TextView>(R.id.popupText)
                                    popupText.text = media.malIntro
                                    // reduce background opacity for the bubble programmatically
                                    try {
                                        popupText.background?.mutate()?.alpha = (0.85f * 255).toInt()
                                    } catch (ignored: Exception) {
                                    }

                                    val popup = android.widget.PopupWindow(
                                        popupView,
                                        android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                                        android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                                        true
                                    )
                                    popup.isOutsideTouchable = true
                                    popup.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))

                                    // measure popup and decide whether to show above or below the button
                                    popupView.measure(
                                        android.view.View.MeasureSpec.UNSPECIFIED,
                                        android.view.View.MeasureSpec.UNSPECIFIED
                                    )
                                    val pw = popupView.measuredWidth
                                    val ph = popupView.measuredHeight
                                    val loc = IntArray(2)
                                    // use getLocationInWindow to align with showAtLocation coordinates
                                    b.itemInfoButton.getLocationInWindow(loc)
                                    val bx = loc[0]
                                    val by = loc[1]
                                    val buttonWidth = b.itemInfoButton.width

                                    val screenHeight = activity.resources.displayMetrics.heightPixels

                                    // offset to center popup horizontally relative to button
                                    val xOff = (buttonWidth - pw) / 2

                                    // if not enough space above, show below; otherwise show above
                                    val showAbove = by - ph > 0
                                    val arrowTop = popupView.findViewById<android.widget.ImageView>(R.id.popupArrowTop)
                                    val arrowBottom = popupView.findViewById<android.widget.ImageView>(R.id.popupArrowBottom)
                                    if (showAbove) {
                                        // show bubble above button: use bottom arrow (arrow points down)
                                        arrowTop?.visibility = View.GONE
                                        arrowBottom?.visibility = View.VISIBLE
                                        arrowBottom?.rotation = 0f

                                        // compute absolute screen coords so arrow centers exactly over button
                                        val decor = activity.window.decorView
                                        val screenX = bx + buttonWidth / 2 - pw / 2
                                        val screenY = by - ph
                                        popup.showAtLocation(decor, android.view.Gravity.NO_GRAVITY, screenX, screenY)
                                    } else {
                                        // show bubble below button: show top arrow and rotate it to point up
                                        arrowBottom?.visibility = View.GONE
                                        arrowTop?.visibility = View.VISIBLE
                                        arrowTop?.rotation = 180f

                                        val decor = activity.window.decorView
                                        val screenX = bx + buttonWidth / 2 - pw / 2
                                        val screenY = by + b.itemInfoButton.height
                                        popup.showAtLocation(decor, android.view.Gravity.NO_GRAVITY, screenX, screenY)
                                    }
                                } catch (e: Exception) {
                                    // fallback to dialog on error
                                    try {
                                        activity.materialDialog()
                                            .setTitle(activity.getString(R.string.info))
                                            .setMessage(media.malIntro)
                                            .setPositiveButton(android.R.string.ok, null)
                                            .show()
                                    } catch (ignored: Exception) {
                                    }
                                }
                            }
                        } else {
                            b.itemInfoButton.visibility = View.GONE
                        }
                    } catch (e: Exception) {
                        b.itemInfoButton.visibility = View.GONE
                    }
                    b.itemCompactSourceBadge.visibility =
                        if (media.muSeriesId != null) View.VISIBLE else View.GONE
                }
            }

            2 -> {
                val b = (holder as MediaPageViewHolder).binding
                val media = mediaList?.get(position)
                if (media != null) {

                    val bannerAnimations: Boolean = PrefManager.getVal(PrefName.BannerAnimations)
                    b.itemCompactImage.loadImage(media.cover)
                    if (bannerAnimations)
                        b.itemCompactBanner.setTransitionGenerator(
                            RandomTransitionGenerator(
                                (10000 + 15000 * ((PrefManager.getVal(PrefName.AnimationSpeed)) as Float)).toLong(),
                                AccelerateDecelerateInterpolator()
                            )
                        )
                    blurImage(
                        if (bannerAnimations) b.itemCompactBanner else b.itemCompactBannerNoKen,
                        media.banner ?: media.cover
                    )
                    run {
                        val isReleasing = isReleasingStatus(media.status)
                        val isHiatus = isHiatusStatus(media.status)
                        if (isReleasing || isHiatus) {
                            b.itemCompactOngoing.isVisible = true
                            try {
                                val dot = b.itemCompactOngoing.getChildAt(0)
                                if (isHiatus) dot?.setBackgroundResource(R.drawable.item_hiatus) else dot?.setBackgroundResource(R.drawable.item_ongoing)
                            } catch (e: Exception) {
                            }
                        } else {
                            b.itemCompactOngoing.isVisible = false
                        }
                    }
                    b.itemCompactTitle.text = media.userPreferredName
                    b.itemCompactScore.text =
                        ((if (media.userScore == 0) (media.meanScore
                            ?: 0) else media.userScore) / 10.0).toString()
                    b.itemCompactScoreBG.background = ContextCompat.getDrawable(
                        b.root.context,
                        (if (media.userScore != 0) R.drawable.item_user_score else R.drawable.item_score)
                    )
                    // mirror score badge tint on other top badges when available
                    if (media.anime != null) {
                        b.itemTotal.text = " " + if ((media.anime.totalEpisodes
                                ?: 0) != 1
                        ) currActivity()!!.getString(R.string.episode_plural)
                        else currActivity()!!.getString(R.string.episode_singular)
                        b.itemCompactTotal.text =
                            if (media.anime.displayReleaseProgress != null) (media.anime.displayReleaseProgress.toString() + " / " + (media.anime.totalEpisodes
                                ?: "??").toString()) else (media.anime.totalEpisodes
                                ?: "??").toString()
                    } else if (media.manga != null) {
                        b.itemTotal.text = " " + if ((media.manga.totalChapters
                                ?: 0) != 1
                        ) currActivity()!!.getString(R.string.chapter_plural)
                        else currActivity()!!.getString(R.string.chapter_singular)
                        b.itemCompactTotal.text = "${media.manga.totalChapters ?: "??"}"
                    }
                    @SuppressLint("NotifyDataSetChanged")
                    if (position == mediaList!!.size - 2 && viewPager != null) viewPager.post {
                        val size = mediaList.size
                        mediaList.addAll(mediaList)
                        notifyItemRangeInserted(size - 1, mediaList.size)
                    }
                }
            }

            3 -> {
                val b = (holder as MediaPageSmallViewHolder).binding
                val media = mediaList?.get(position)
                if (media != null) {
                    val bannerAnimations: Boolean = PrefManager.getVal(PrefName.BannerAnimations)
                    b.itemCompactImage.loadImage(media.cover)
                    if (bannerAnimations)
                        b.itemCompactBanner.setTransitionGenerator(
                            RandomTransitionGenerator(
                                (10000 + 15000 * ((PrefManager.getVal(PrefName.AnimationSpeed) as Float))).toLong(),
                                AccelerateDecelerateInterpolator()
                            )
                        )
                    blurImage(
                        if (bannerAnimations) b.itemCompactBanner else b.itemCompactBannerNoKen,
                        media.banner ?: media.cover
                    )
                    run {
                        val isReleasing = isReleasingStatus(media.status)
                        val isHiatus = isHiatusStatus(media.status)
                        if (isReleasing || isHiatus) {
                            b.itemCompactOngoing.isVisible = true
                            try {
                                val dot = b.itemCompactOngoing.getChildAt(0)
                                if (isHiatus) dot?.setBackgroundResource(R.drawable.item_hiatus) else dot?.setBackgroundResource(R.drawable.item_ongoing)
                            } catch (e: Exception) {
                            }
                        } else {
                            b.itemCompactOngoing.isVisible = false
                        }
                    }
                    b.itemCompactTitle.text = media.userPreferredName
                    b.itemCompactScore.text =
                        ((if (media.userScore == 0) (media.meanScore
                            ?: 0) else media.userScore) / 10.0).toString()
                    b.itemCompactScoreBG.background = ContextCompat.getDrawable(
                        b.root.context,
                        (if (media.userScore != 0) R.drawable.item_user_score else R.drawable.item_score)
                    )
                    media.genres.apply {
                        if (isNotEmpty()) {
                            var genres = ""
                            forEach { genres += "$it • " }
                            genres = genres.removeSuffix(" • ")
                            b.itemCompactGenres.text = genres
                        }
                    }
                    // AniList media hold the translated label already; MangaUpdates ones and old
                    // downloads can hold a raw token ("RELEASING"), which is read back and labelled.
                    b.itemCompactStatus.text =
                        mediaStatusOf(media.status)?.toString() ?: media.status ?: ""
                    if (media.anime != null) {
                        b.itemTotal.text = " " + if ((media.anime.totalEpisodes
                                ?: 0) != 1
                        ) currActivity()!!.getString(R.string.episode_plural)
                        else currActivity()!!.getString(R.string.episode_singular)
                        b.itemCompactTotal.text =
                            if (media.anime.displayReleaseProgress != null) (media.anime.displayReleaseProgress.toString() + " / " + (media.anime.totalEpisodes
                                ?: "??").toString()) else (media.anime.totalEpisodes
                                ?: "??").toString()
                    } else if (media.manga != null) {
                        b.itemTotal.text = " " + if ((media.manga.totalChapters
                                ?: 0) != 1
                        ) currActivity()!!.getString(R.string.chapter_plural)
                        else currActivity()!!.getString(R.string.chapter_singular)
                        b.itemCompactTotal.text = "${media.manga.totalChapters ?: "??"}"
                    }
                    @SuppressLint("NotifyDataSetChanged")
                    if (position == mediaList!!.size - 2 && viewPager != null) viewPager.post {
                        val size = mediaList.size
                        mediaList.addAll(mediaList)
                        notifyItemRangeInserted(size - 1, mediaList.size)
                    }
                }
            }
        }
    }

    /**
     * The row's synopsis, parsed and linkified once.
     *
     * Both steps used to run inside onBindViewHolder, so every row re-parsed its whole HTML
     * description and re-scanned it for URLs each time it scrolled into view — for a description
     * that had not changed, on a list where the same rows come back past the viewport constantly.
     *
     * Keyed by the description itself rather than the media id, so a media whose description is
     * filled in later (MangaUpdates entries resolve theirs after the row is already showing) picks
     * up the new text instead of the placeholder it was first drawn with. String hash codes are
     * cached after the first call, so the lookup does not re-walk the text.
     *
     * The returned value is shared between rows. That is safe because nothing writes to it: the
     * spans are static URLSpans and the TextViews only render it. Null means "no description",
     * which callers turn into the placeholder string themselves.
     */
    private fun synopsisOf(description: String?): CharSequence? {
        val raw = description?.takeIf { it.isNotBlank() && it != "null" } ?: return null
        synchronized(synopsisCache) { synopsisCache[raw] }?.let { return it }
        val parsed = HtmlCompat.fromHtml(raw, HtmlCompat.FROM_HTML_MODE_LEGACY)
        if (parsed.isBlank() || parsed.toString() == "null") return null
        val linkified = SpannableString(parsed)
        Linkify.addLinks(linkified, Linkify.WEB_URLS)
        synchronized(synopsisCache) { synopsisCache[raw] = linkified }
        return linkified
    }

    override fun getItemCount() = mediaList!!.size

    override fun getItemViewType(position: Int): Int {
        return type
    }

    fun randomOptionClick() {
        if (!mediaList.isNullOrEmpty()) {
            try {
                val listCopy = ArrayList(mediaList)
                MediaRandomDialogFragment.newInstance(listCopy)
                    .show(activity.supportFragmentManager, "random")
            } catch (e: Exception) {
                // fallback to previous behavior
                val media = mediaList.random()
                val index = mediaList.indexOf(media)
                clicked(index, null)
            }
        }
    }

    /**
     * The highest position that has played its entrance. Each item comes in once, the first time
     * it's shown; scrolling back to it, or a refresh rebinding it, leaves it where it is. It used to
     * scale up from nothing on every bind, so a row popped its covers again each time it scrolled.
     */
    private var enteredUpTo = -1

    /**
     * Fades [view] in from slightly smaller (and, with [rise], from a little below) the first time
     * [position] is shown. Settles rather than overshoots: a list of covers bouncing in reads as
     * busy where one that eases in reads as loaded.
     *
     * Plays on the row's children, never on the row itself. The row's root belongs to
     * RecyclerView's item animator, which drives it through the same ViewPropertyAnimator: an
     * entrance there was cancelled by every move, leaving the row at whatever alpha it had reached
     * (often none — present and counted in the tab, but blank), and cancelling at bind time cut
     * short the item animator's own fade-out of a removed row, which then tried to recycle that row
     * in the middle of a layout pass and crashed.
     */
    private fun animateEntrance(view: View, position: Int, rise: Boolean = false) {
        val parts = entranceParts(view)
        parts.forEach { it.animate().cancel(); resetEntrance(it) }
        if (position <= enteredUpTo) return
        enteredUpTo = position
        if (!PrefManager.getVal<Boolean>(PrefName.LayoutAnimations)) return
        val speed = PrefManager.getVal<Float>(PrefName.AnimationSpeed)
        val rideUp = if (rise) 16f * view.resources.displayMetrics.density else 0f
        parts.forEach { part ->
            part.alpha = 0f
            part.scaleX = ENTRANCE_SCALE
            part.scaleY = ENTRANCE_SCALE
            part.translationY = rideUp
            part.animate()
                .alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                .setDuration((ENTRANCE_MS * speed).toLong())
                .setInterpolator(DecelerateInterpolator(1.8f))
                .start()
        }
    }

    private fun entranceParts(view: View): List<View> =
        (view as? ViewGroup)?.children?.toList().orEmpty()

    private fun resetEntrance(view: View) {
        view.alpha = 1f
        view.scaleX = 1f
        view.scaleY = 1f
        view.translationY = 0f
    }

    /** A holder going back to the pool mid-entrance would come out of it half faded. */
    override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
        super.onViewRecycled(holder)
        entranceParts(holder.itemView).forEach { it.animate().cancel(); resetEntrance(it) }
    }

    inner class MediaViewHolder(val binding: ItemMediaCompactBinding) :
        RecyclerView.ViewHolder(binding.root) {
        init {
            if (matchParent) itemView.updateLayoutParams { width = -1 }
            binding.withPressFeedback()
            itemView.setSafeOnClickListener {
                clicked(
                    bindingAdapterPosition,
                    binding.itemCompactImage,
                    resizeBitmap(getBitmapFromImageView(binding.itemCompactImage), 100)
                )
            }
            itemView.setOnLongClickListener { longClicked(bindingAdapterPosition) }
        }
    }

    inner class MediaLargeViewHolder(val binding: ItemMediaLargeBinding) :
        RecyclerView.ViewHolder(binding.root) {
        init {
            binding.withPressFeedback()
            itemView.setSafeOnClickListener {
                clicked(
                    bindingAdapterPosition,
                    binding.itemCompactImage,
                    resizeBitmap(getBitmapFromImageView(binding.itemCompactImage), 100)
                )
            }
            itemView.setOnLongClickListener { longClicked(bindingAdapterPosition) }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    inner class MediaPageViewHolder(val binding: ItemMediaPageBinding) :
        RecyclerView.ViewHolder(binding.root) {
        init {
            binding.itemCompactImage.setSafeOnClickListener {
                clicked(
                    bindingAdapterPosition,
                    binding.itemCompactImage,
                    resizeBitmap(getBitmapFromImageView(binding.itemCompactImage), 100)
                )
            }
            itemView.setOnTouchListener { _, _ -> true }
            binding.itemCompactImage.setOnLongClickListener { longClicked(bindingAdapterPosition) }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    inner class MediaPageSmallViewHolder(val binding: ItemMediaPageSmallBinding) :
        RecyclerView.ViewHolder(binding.root) {
        init {
            binding.itemCompactImage.setSafeOnClickListener {
                clicked(
                    bindingAdapterPosition,
                    binding.itemCompactImage,
                    resizeBitmap(getBitmapFromImageView(binding.itemCompactImage), 100)
                )
            }
            binding.itemCompactTitleContainer.setSafeOnClickListener {
                clicked(
                    bindingAdapterPosition,
                    binding.itemCompactImage,
                    resizeBitmap(getBitmapFromImageView(binding.itemCompactImage), 100)
                )
            }
            itemView.setOnTouchListener { _, _ -> true }
            binding.itemCompactImage.setOnLongClickListener { longClicked(bindingAdapterPosition) }
        }
    }

    fun clicked(position: Int, itemCompactImage: ImageView?, bitmap: Bitmap? = null) {
        if ((mediaList?.size ?: 0) > position && position != -1) {
            val media = mediaList?.get(position)
            if (bitmap != null) MediaSingleton.bitmap = bitmap
            if (StackResolver.openMangaBakaOnly(activity, media)) return
            val muSeriesId = media?.muSeriesId
            // The tapped cover's name, which the page takes for its own cover so the two pair up.
            val coverName = itemCompactImage?.let { ViewCompat.getTransitionName(it) }
            val transition = if (itemCompactImage != null) {
                ActivityOptionsCompat.makeSceneTransitionAnimation(
                    activity,
                    itemCompactImage,
                    ViewCompat.getTransitionName(itemCompactImage)!!
                ).toBundle()
            } else null
            if (muSeriesId != null) {
                val muMedia = ani.dantotsu.connections.mangaupdates.MUMedia(
                    id = muSeriesId,
                    title = media.name,
                    url = media.shareLink ?: "https://www.mangaupdates.com/series/${muSeriesId.toString(36)}",
                    coverUrl = media.cover,
                    listId = media.muListId ?: 0,
                    userChapter = media.userProgress,
                    userVolume = null,
                    latestChapter = null,
                    bayesianRating = null,
                    priority = null,
                )
                ContextCompat.startActivity(
                    activity,
                    Intent(activity, ani.dantotsu.connections.mangaupdates.MUMediaDetailsActivity::class.java)
                        .putExtra("muMedia", muMedia as Serializable)
                        .putExtra("transitionName", coverName),
                    transition
                )
            } else {
                // Offline, open the downloaded copy (media.json + local chapters/episodes)
                // instead of trying to fetch the media from the network.
                val offline = !isOnline(activity) ||
                        PrefManager.getVal<Boolean>(PrefName.OfflineMode)
                ContextCompat.startActivity(
                    activity,
                    Intent(activity, MediaDetailsActivity::class.java)
                        .putExtra("media", media as Serializable)
                        .putExtra("download", offline)
                        .putExtra("transitionName", coverName),
                    transition
                )
            }
        }
    }


    fun longClicked(position: Int): Boolean {
        if ((mediaList?.size ?: 0) > position && position != -1) {
            val media = mediaList?.get(position) ?: return false
            // A MangaBaka-only stack entry has no AniList list entry to edit.
            if (media.mangaBakaSeriesId != null && media.muSeriesId == null) return false
            if (activity.supportFragmentManager.findFragmentByTag("list") == null) {
                MediaListDialogSmallFragment.newInstance(media)
                    .show(activity.supportFragmentManager, "list")
                return true
            }
        }
        return false
    }

    fun getBitmapFromImageView(imageView: ImageView): Bitmap? {
        val drawable = imageView.drawable ?: return null

        // If the drawable is a BitmapDrawable, then just get the bitmap
        if (drawable is BitmapDrawable) {
            return drawable.bitmap
        }

        // Create a bitmap with the same dimensions as the drawable. A placeholder colour has no
        // size of its own: it takes the view's, and with neither there is no picture to pass on.
        val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: imageView.width
        val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: imageView.height
        if (width <= 0 || height <= 0) return null
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)

        // Draw the drawable onto the bitmap
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)

        return bitmap
    }

    fun resizeBitmap(source: Bitmap?, maxDimension: Int): Bitmap? {
        if (source == null) return null
        val width = source.width
        val height = source.height
        val newWidth: Int
        val newHeight: Int

        if (width > height) {
            newWidth = maxDimension
            newHeight = (height * (maxDimension.toFloat() / width)).toInt()
        } else {
            newHeight = maxDimension
            newWidth = (width * (maxDimension.toFloat() / height)).toInt()
        }

        return Bitmap.createScaledBitmap(source, newWidth, newHeight, true)
    }

    private companion object {
        /** An item's entrance: how long, at animation speed 1, and how small it starts. */
        private const val ENTRANCE_MS = 260L
        private const val ENTRANCE_SCALE = 0.9f

        /**
         * Shared by every adapter so the work survives switching tabs or screens, and bounded by
         * least-recent use so a long library does not keep every description it has ever drawn.
         * Guarded by its own monitor: binds happen on the main thread, but there is no reason for
         * this to depend on that.
         */
        private const val MAX_CACHED_SYNOPSES = 300

        private val synopsisCache =
            object : LinkedHashMap<String, CharSequence>(64, 0.75f, true) {
                override fun removeEldestEntry(
                    eldest: MutableMap.MutableEntry<String, CharSequence>
                ): Boolean = size > MAX_CACHED_SYNOPSES
            }
    }
}