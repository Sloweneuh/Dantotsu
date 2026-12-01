package ani.dantotsu.home

import android.annotation.SuppressLint
import ani.dantotsu.util.Logger
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import android.view.ViewGroup
import androidx.core.app.ActivityOptionsCompat
import androidx.core.view.ViewCompat
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.blurImage
import ani.dantotsu.connections.anilist.api.isHiatusStatus
import ani.dantotsu.connections.anilist.api.isReleasingStatus
import ani.dantotsu.connections.malsync.MalSyncMu
import ani.dantotsu.connections.malsync.UnreadChapterInfo
import ani.dantotsu.connections.mangaupdates.MUListEditorFragment
import ani.dantotsu.connections.mangaupdates.MUMedia
import ani.dantotsu.connections.mangaupdates.MUMediaDetailsActivity
import ani.dantotsu.connections.mangaupdates.MUDetailsCache
import ani.dantotsu.connections.mangaupdates.muMediaKey
import ani.dantotsu.connections.mangaupdates.toMUMedia
import ani.dantotsu.connections.mangaupdates.toMedia
import ani.dantotsu.databinding.ItemMediaLargeBinding
import ani.dantotsu.databinding.ItemUnreadChapterBinding
import ani.dantotsu.inAppIntentForLink
import ani.dantotsu.loadImage
import ani.dantotsu.media.Media
import ani.dantotsu.notifications.unread.ComickUnreadEntry
import android.text.method.LinkMovementMethod
import android.text.util.Linkify
import ani.dantotsu.setSafeOnClickListener
import ani.dantotsu.media.MediaNameAdapter
import ani.dantotsu.media.StackFilters
import java.io.Serializable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import ani.dantotsu.media.withPressFeedback
import ani.dantotsu.mediaCoverTransitionName

class UnreadChaptersAdapter(
    initialItems: List<Any>,  // List<Media | MUMedia | ComickUnreadEntry>
    private val unreadInfo: Map<Int, UnreadChapterInfo>,
    private var type: Int = 0, // 0 = grid/compact, 1 = list/large
    private val fromMalStack: Boolean = false,
    /** A stack mixing kinds of work, whose cards each say which they are. */
    private val mixedTypes: Boolean = false,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private val items: List<Any> = initialItems

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    /**
     * The MangaUpdates entry at [position], however it arrived — as a [MUMedia], or as a [Media]
     * carrying `muSeriesId` (how a MAL stack passes one that has no AniList match). Null for an
     * ordinary AniList entry.
     *
     * Shared with [onBindViewHolder] so the two agree. They didn't: covers were prefetched for
     * [MUMedia] alone while binding rendered both forms, so a stack's MangaUpdates fallbacks asked
     * the cache for a cover nothing had ever been told to fetch.
     */
    private fun muAt(position: Int): MUMedia? =
        items.getOrNull(position)?.let { if (it is Media) it.toMUMedia() else it } as? MUMedia

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        // Covers only. Release dates are the host's business — it holds the list back until they
        // are in (see [UnreadOrder.awaitReleaseDates]), so by the time this adapter exists the
        // order is already settled and re-sorting here would only shuffle it under the user.
        val muIds = items.indices.mapNotNull { muAt(it) }
            .filter { it.coverUrl == null }
            .map { it.id }
        MUDetailsCache.prefetch(scope, muIds) { id ->
            val pos = items.indices.firstOrNull { muAt(it)?.id == id }
            if (pos != null) notifyItemChanged(pos)
        }
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        super.onDetachedFromRecyclerView(recyclerView)
        scope.cancel()
    }

    inner class CompactViewHolder(val binding: ItemUnreadChapterBinding) :
        RecyclerView.ViewHolder(binding.root)

    inner class LargeViewHolder(val binding: ItemMediaLargeBinding) :
        RecyclerView.ViewHolder(binding.root)

    override fun getItemViewType(position: Int): Int = type

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return when (viewType) {
            0 -> CompactViewHolder(
                ItemUnreadChapterBinding.inflate(
                    LayoutInflater.from(parent.context),
                    parent,
                    false
                ).withPressFeedback()
            )
            1 -> LargeViewHolder(
                ItemMediaLargeBinding.inflate(
                    LayoutInflater.from(parent.context),
                    parent,
                    false
                ).withPressFeedback()
            )
            else -> throw IllegalArgumentException("Invalid view type")
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        // MangaUpdates entries reach this adapter either as a MUMedia or as a Media carrying
        // muSeriesId (the marker MediaAdaptor uses, e.g. MAL-stack entries with no AniList match).
        // Normalize so both render as MangaUpdates items rather than falling through as AniList.
        when (val item = muAt(position) ?: items[position]) {
            is MUMedia -> when (holder) {
                is CompactViewHolder -> bindMuCompactView(holder.binding, item)
                is LargeViewHolder -> bindMuLargeView(holder.binding, item)
            }
            is ComickUnreadEntry -> when (holder) {
                is CompactViewHolder -> bindComickCompactView(holder.binding, item)
                is LargeViewHolder -> bindComickLargeView(holder.binding, item)
            }
            is Media -> {
                val info = unreadInfo[item.id] ?: run {
                    // Try to derive the last known chapter from the manga chapters list if available
                    val derivedLast = item.manga?.chapters?.values
                        ?.mapNotNull { MediaNameAdapter.findChapterNumber(it.number)?.toInt() }
                        ?.maxOrNull()
                        ?: item.manga?.totalChapters
                        ?: 0
                    ani.dantotsu.connections.malsync.UnreadChapterInfo(
                        mediaId = item.id,
                        lastChapter = derivedLast,
                        source = "",
                        userProgress = item.userProgress ?: 0
                    )
                }
                when (holder) {
                    is CompactViewHolder -> bindCompactView(holder.binding, item, info)
                    is LargeViewHolder -> bindLargeView(holder.binding, item, info)
                }
            }
        }
    }

    @android.annotation.SuppressLint("SetTextI18n")
    private fun bindCompactView(binding: ItemUnreadChapterBinding, media: Media, info: UnreadChapterInfo) {
        binding.apply {
            // Load cover image
            itemCompactImage.loadImage(media.cover)
            // Its own name, so the cover flies back to this row and not the first one.
            ViewCompat.setTransitionName(itemCompactImage, mediaCoverTransitionName(media.id))

            // Set title
            itemCompactTitle.text = media.userPreferredName

            // Set progress text in format: progress | lastEp | totalChapters (or ~)
            itemCompactUserProgress.text = furthestPart(info.userProgressLabel, media.id, info.userProgress)
                ?: info.userProgress.toString()

            val totalChapters = media.manga?.totalChapters ?: "~"
            itemCompactTotal.text = if (info.lastChapter > 0) {
                " | ${info.lastChapterLabel ?: info.lastChapter} | $totalChapters"
            } else {
                " | $totalChapters"
            }

            // Show source as badge on top of cover (icon + short code) to match anime badge
            itemCompactSourceBadge.visibility = View.GONE
                if (!info.source.isNullOrBlank()) {
                    // Show full source name in badge and hide icon
                    itemCompactLanguageIcon.visibility = View.GONE
                    itemCompactLanguageCode.text = info.source
                    itemCompactLanguageBG.visibility = View.VISIBLE
                    itemCompactSource.visibility = View.GONE
                } else {
                    itemCompactLanguageBG.visibility = View.GONE
                    // itemCompactSource's text is never populated for this adapter; showing it
                    // empty just reserves a blank line above the novel badge below.
                    itemCompactSource.visibility = View.GONE
                }

            // The dot means "still being released". This layout has it visible by default and no
            // binder here ever turned it off, so every entry in the row wore one — finished series
            // included, which is where it first got noticed on MangaUpdates entries.
            itemCompactScoreContainer.visibility =
                if (isReleasingStatus(media.status)) View.VISIBLE else View.GONE

            // What kind of work it is: on every card of a mixed stack, on a novel's in other stacks.
            val typeLine = StackFilters.typeLine(root.context, media, mixedTypes, novels = fromMalStack)
            itemCompactNovelContainer.visibility = if (typeLine != null) View.VISIBLE else View.GONE
            typeLine?.let { (label, icon) ->
                itemCompactNovel.text = label
                itemCompactNovelIcon.setImageResource(icon)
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
                try {
                    val isUser = media.userScore != 0
                    itemCompactSourceBadge.setBackgroundResource(
                        if (isUser) R.drawable.item_language_badge_user else R.drawable.item_language_badge
                    )
                    itemCompactSourceBadge.backgroundTintList = itemCompactScoreBG.backgroundTintList
                } catch (e: Exception) { Logger.log(e) }
                itemCompactScoreBG.visibility = View.VISIBLE
            } else {
                itemCompactScoreBG.visibility = View.GONE
            }

            // Handle click to open media details
            val clickAction = clickAction@{
                if (ani.dantotsu.media.StackResolver.openMangaBakaOnly(root.context, media)) return@clickAction
                val intent = Intent(root.context, ani.dantotsu.media.MediaDetailsActivity::class.java)
                    .putExtra("media", media)
                    .putExtra("source", info.source)
                    .putExtra("lastChapter", info.lastChapter)
                intent.putExtra("transitionName", ViewCompat.getTransitionName(itemCompactImage))
                val activity = (root.context as? androidx.fragment.app.FragmentActivity)
                val options = if (activity != null) {
                    ActivityOptionsCompat.makeSceneTransitionAnimation(
                        activity,
                        itemCompactImage,
                        ViewCompat.getTransitionName(itemCompactImage)!!
                    ).toBundle()
                } else null

                root.context.startActivity(intent, options)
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

    @android.annotation.SuppressLint("SetTextI18n")
    private fun bindLargeView(binding: ItemMediaLargeBinding, media: Media, info: UnreadChapterInfo) {
        binding.apply {
            // Load cover and banner images
            itemCompactImage.loadImage(media.cover)
            // Its own name, so the cover flies back to this row and not the first one.
            ViewCompat.setTransitionName(itemCompactImage, mediaCoverTransitionName(media.id))
            blurImage(itemCompactBanner, media.banner ?: media.cover)

            // Set title
            itemCompactTitle.text = media.userPreferredName

            // Set progress info - show: userProgress / (lastChapter | totalChapters)
            val totalChapters = media.manga?.totalChapters ?: "~"
            itemUserProgressLarge.text = furthestPart(info.userProgressLabel, media.id, info.userProgress)
                ?: info.userProgress.toString()
            itemProgressSeparator.visibility = View.VISIBLE
            itemCompactTotal.text = if (info.lastChapter > 0) "${info.lastChapterLabel ?: info.lastChapter} | $totalChapters" else "$totalChapters"
            itemTotal.text = ""

            // Synopsis preview (strip HTML) and make it scrollable
            try {
                val rawDesc = media.description ?: ""
                val parsed = androidx.core.text.HtmlCompat.fromHtml(rawDesc, androidx.core.text.HtmlCompat.FROM_HTML_MODE_LEGACY)
                itemCompactSynopsis.text = if (parsed.isBlank() || parsed.toString() == "null") root.context.getString(R.string.no_description_available) else parsed
                Linkify.addLinks(itemCompactSynopsis, Linkify.WEB_URLS)
                itemCompactSynopsis.movementMethod = LinkMovementMethod.getInstance()
                itemCompactSynopsis.scrollTo(0, 0)
                itemCompactSynopsis.setOnTouchListener { v, event ->
                    when (event.action) {
                        android.view.MotionEvent.ACTION_DOWN -> v.parent?.requestDisallowInterceptTouchEvent(true)
                        android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> v.parent?.requestDisallowInterceptTouchEvent(false)
                    }
                    false
                }
            } catch (e: Exception) {
                itemCompactSynopsis.text = root.context.getString(R.string.no_description_available)
                itemCompactSynopsis.scrollTo(0, 0)
            }

            // Show source as a badge on top of the cover (icon + short code)
            itemCompactSourceBadge.visibility = View.GONE
            val sourceDisplay = info.source
                if (!sourceDisplay.isNullOrBlank()) {
                    // Show full source name in badge and hide icon
                    itemCompactLanguageIcon.visibility = View.GONE
                    itemCompactLanguageCode.text = sourceDisplay
                    itemCompactLanguageBG.visibility = View.VISIBLE
                } else {
                    itemCompactLanguageBG.visibility = View.GONE
                }

            // What kind of work it is: on every card of a mixed stack, on a novel's in other stacks.
            val typeLine = StackFilters.typeLine(root.context, media, mixedTypes, novels = fromMalStack)
            itemCompactType.visibility = if (typeLine != null) View.VISIBLE else View.GONE
            typeLine?.let { (label, icon) ->
                itemCompactRelation.text = label
                itemCompactTypeImage.setImageResource(icon)
            }

            // Show media status between title and synopsis when available
            itemCompactStatus.text = media.status ?: ""
            itemCompactStatus.visibility = if (!itemCompactStatus.text.isNullOrBlank()) View.VISIBLE else View.GONE

            // Show releasing/hiatus status dot
            run {
                val isReleasing = isReleasingStatus(media.status)
                val isHiatus = isHiatusStatus(media.status)
                if (isReleasing || isHiatus) {
                    itemCompactOngoing.visibility = View.VISIBLE
                    try {
                        val dot = itemCompactOngoing.getChildAt(0)
                        if (isHiatus) dot?.setBackgroundResource(R.drawable.item_hiatus)
                        else dot?.setBackgroundResource(R.drawable.item_ongoing)
                    } catch (e: Exception) { Logger.log(e) }
                } else {
                    itemCompactOngoing.visibility = View.GONE
                }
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
                try {
                    val isUser = media.userScore != 0
                    itemCompactSourceBadge.setBackgroundResource(
                        if (isUser) R.drawable.item_language_badge_user else R.drawable.item_language_badge
                    )
                    itemCompactSourceBadge.backgroundTintList = itemCompactScoreBG.backgroundTintList
                } catch (e: Exception) { Logger.log(e) }
                itemCompactScoreBG.visibility = View.VISIBLE
            } else {
                itemCompactScoreBG.visibility = View.GONE
            }

            // Handle click to open media details
            val clickAction = clickAction@{
                if (ani.dantotsu.media.StackResolver.openMangaBakaOnly(root.context, media)) return@clickAction
                val intent = Intent(root.context, ani.dantotsu.media.MediaDetailsActivity::class.java)
                    .putExtra("media", media)
                    .putExtra("source", info.source)
                    .putExtra("lastChapter", info.lastChapter)
                intent.putExtra("transitionName", ViewCompat.getTransitionName(itemCompactImage))
                val activity = (root.context as? androidx.fragment.app.FragmentActivity)
                val options = if (activity != null) {
                    ActivityOptionsCompat.makeSceneTransitionAnimation(
                        activity,
                        itemCompactImage,
                        ViewCompat.getTransitionName(itemCompactImage)!!
                    ).toBundle()
                } else null
                root.context.startActivity(intent, options)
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

    override fun getItemCount(): Int = items.size

    /**
     * What MALSync says about a MangaUpdates entry, for the series that could be linked to a MAL
     * entry. Null for the rest, which stay on MangaUpdates' own chapter count.
     */
    private fun malSyncInfoFor(item: MUMedia): UnreadChapterInfo? = unreadInfo[muMediaKey(item.id)]

    @SuppressLint("SetTextI18n")
    private fun bindMuCompactView(binding: ItemUnreadChapterBinding, item: MUMedia) {
        binding.apply {
            itemCompactImage.loadImage(item.coverUrl ?: MUDetailsCache.get(item.id)?.coverUrl)
            // Its own name, so the cover flies back to this row and not the first one.
            ViewCompat.setTransitionName(itemCompactImage, mediaCoverTransitionName(item.id))
            itemCompactTitle.text = item.title ?: ""

            val malSync = malSyncInfoFor(item)
            val userChapter = item.userChapter
            itemCompactUserProgress.text = furthestPart(
                malSync?.userProgressLabel?.takeIf { userChapter == malSync.userProgress },
                muMediaKey(item.id), userChapter,
            ) ?: userChapter?.toString() ?: "~"
            val latest = MalSyncMu.latestChapter(ani.dantotsu.connections.ReleaseSourceIgnores.muLatest(item.id, item.latestChapter), malSync?.lastChapter)
            val split = malSync?.lastChapterLabel != null && latest == malSync.lastChapter
            val showLatest = latest != null && latest > 0 &&
                (userChapter == null || latest > userChapter || (split && latest == userChapter))
            val shown = if (split) malSync?.lastChapterLabel else latest?.toString()
            itemCompactTotal.text = if (showLatest) " | $shown | ~" else " | ~"

            // No dot here, unlike [bindMuLargeView] — this row's layout has no view for one, not
            // because the status is unknown. It is known: [MUDetailsCache] carries it now.
            itemCompactScoreContainer.visibility = View.GONE

            // Set either way: a recycled row would otherwise keep the line of whatever it showed last.
            val typeLine = StackFilters.typeLine(root.context, item.toMedia(), mixedTypes, novels = fromMalStack)
            itemCompactNovelContainer.visibility = if (typeLine != null) View.VISIBLE else View.GONE
            typeLine?.let { (label, icon) ->
                itemCompactNovel.text = label
                itemCompactNovelIcon.setImageResource(icon)
            }

            // Badge: the MU logo on its own, or — when MALSync knows where the newest chapter is —
            // the source name behind the same logo. The two badges share a corner, so only one can
            // show; keeping the logo inside the wider one is what stops the entry from reading as
            // an AniList one.
            itemCompactSource.visibility = View.GONE
            val source = malSync?.source?.takeIf { it.isNotBlank() && showLatest }
            if (source != null) {
                itemCompactLanguageIcon.setImageResource(R.drawable.ic_mangaupdates)
                itemCompactLanguageIcon.visibility = View.VISIBLE
                itemCompactLanguageCode.text = source
                itemCompactLanguageBG.visibility = View.VISIBLE
                itemCompactSourceBadge.visibility = View.GONE
            } else {
                itemCompactLanguageBG.visibility = View.GONE
                itemCompactSourceBadge.visibility = View.VISIBLE
            }

            val rating = item.bayesianRating
            if (rating != null && rating > 0.0) {
                itemCompactScore.text = String.format("%.1f", rating)
                itemCompactScoreBG.backgroundTintList = ColorStateList.valueOf(Color.WHITE)
                try {
                    itemCompactSourceBadge.setBackgroundResource(R.drawable.item_language_badge)
                    itemCompactSourceBadge.backgroundTintList = itemCompactScoreBG.backgroundTintList
                } catch (e: Exception) { Logger.log(e) }
                itemCompactScoreBG.visibility = View.VISIBLE
            } else {
                itemCompactScoreBG.visibility = View.GONE
            }

            val clickAction = {
                val intent = Intent(root.context, MUMediaDetailsActivity::class.java)
                    .putExtra("muMedia", item as Serializable)
                malSync?.let {
                    intent.putExtra("source", it.source).putExtra("lastChapter", it.lastChapter)
                }
                intent.putExtra("transitionName", ViewCompat.getTransitionName(itemCompactImage))
                val activity = (root.context as? FragmentActivity)
                val options = if (activity != null) {
                    ActivityOptionsCompat.makeSceneTransitionAnimation(
                        activity,
                        itemCompactImage,
                        ViewCompat.getTransitionName(itemCompactImage)!!
                    ).toBundle()
                } else null
                root.context.startActivity(intent, options)
            }
            root.setSafeOnClickListener { clickAction() }
            itemCompactImage.setSafeOnClickListener { clickAction() }
            itemCompactTitle.setSafeOnClickListener { clickAction() }

            itemCompactImage.setOnLongClickListener {
                val fm = (it.context as? FragmentActivity)?.supportFragmentManager
                if (fm != null && fm.findFragmentByTag("muListEditor") == null) {
                    MUListEditorFragment.newInstance(item).show(fm, "muListEditor")
                }
                true
            }
        }
    }

    @SuppressLint("SetTextI18n")
    private fun bindMuLargeView(binding: ItemMediaLargeBinding, item: MUMedia) {
        binding.apply {
            val cached = MUDetailsCache.get(item.id)
            val coverUrl = item.coverUrl ?: cached?.coverUrl
            itemCompactImage.loadImage(coverUrl)
            // Its own name, so the cover flies back to this row and not the first one.
            ViewCompat.setTransitionName(itemCompactImage, mediaCoverTransitionName(item.id))
            blurImage(itemCompactBanner, coverUrl)
            itemCompactTitle.text = item.title ?: ""
            // Same dot an AniList row gets; the status rides along with the series record
            // [MUDetailsCache] already fetches for the cover. See [muStatusWord].
            val muStatus = cached?.status
            val muReleasing = isReleasingStatus(muStatus)
            val muHiatus = isHiatusStatus(muStatus)
            itemCompactOngoing.visibility = if (muReleasing || muHiatus) View.VISIBLE else View.GONE
            itemCompactOngoing.getChildAt(0)?.setBackgroundResource(
                if (muHiatus) R.drawable.item_hiatus else R.drawable.item_ongoing
            )
            val typeLine = StackFilters.typeLine(root.context, item.toMedia(), mixedTypes, novels = fromMalStack)
            itemCompactType.visibility = if (typeLine != null) View.VISIBLE else View.GONE
            typeLine?.let { (label, icon) ->
                itemCompactRelation.text = label
                itemCompactTypeImage.setImageResource(icon)
            }
            itemCompactStatus.text = muStatus ?: ""
            itemCompactStatus.visibility =
                if (itemCompactStatus.text.isNullOrBlank()) View.GONE else View.VISIBLE
            val desc = cached?.description
            if (desc != null) {
                itemCompactSynopsis.text = androidx.core.text.HtmlCompat.fromHtml(desc, androidx.core.text.HtmlCompat.FROM_HTML_MODE_LEGACY)
                Linkify.addLinks(itemCompactSynopsis, Linkify.WEB_URLS)
                itemCompactSynopsis.movementMethod = LinkMovementMethod.getInstance()
            } else {
                itemCompactSynopsis.text = ""
            }

            val malSync = malSyncInfoFor(item)
            val userChapter = item.userChapter
            itemUserProgressLarge.text = furthestPart(
                malSync?.userProgressLabel?.takeIf { userChapter == malSync.userProgress },
                muMediaKey(item.id), userChapter,
            ) ?: userChapter?.toString() ?: "~"
            itemProgressSeparator.visibility = View.VISIBLE
            val latest = MalSyncMu.latestChapter(ani.dantotsu.connections.ReleaseSourceIgnores.muLatest(item.id, item.latestChapter), malSync?.lastChapter)
            itemCompactTotal.text = malSync?.lastChapterLabel?.takeIf { latest == malSync.lastChapter }
                ?: latest?.toString() ?: "??"
            itemTotal.text = " " + root.context.getString(R.string.chapter_plural)

            // Badge: MU logo alone, or the MALSync source behind it — see [bindMuCompactView].
            val source = malSync?.source?.takeIf { it.isNotBlank() }
            if (source != null) {
                itemCompactLanguageIcon.setImageResource(R.drawable.ic_mangaupdates)
                itemCompactLanguageIcon.visibility = View.VISIBLE
                itemCompactLanguageCode.text = source
                itemCompactLanguageBG.visibility = View.VISIBLE
                itemCompactSourceBadge.visibility = View.GONE
            } else {
                itemCompactLanguageBG.visibility = View.GONE
                itemCompactSourceBadge.visibility = View.VISIBLE
            }

            val rating = item.bayesianRating
            if (rating != null && rating > 0.0) {
                itemCompactScore.text = String.format("%.1f", rating)
                itemCompactScoreBG.backgroundTintList = ColorStateList.valueOf(Color.WHITE)
                try {
                    itemCompactSourceBadge.setBackgroundResource(R.drawable.item_language_badge)
                    itemCompactSourceBadge.backgroundTintList = itemCompactScoreBG.backgroundTintList
                } catch (e: Exception) { Logger.log(e) }
                itemCompactScoreBG.visibility = View.VISIBLE
            } else {
                itemCompactScoreBG.visibility = View.GONE
            }

            // Cover and title must be rebound too: this holder is shared with the AniList
            // binder, which sets its own listeners on them, so leaving them alone would keep
            // the recycled entry's click action and open an unrelated media.
            val clickAction = {
                val intent = Intent(root.context, MUMediaDetailsActivity::class.java)
                    .putExtra("muMedia", item as Serializable)
                malSync?.let {
                    intent.putExtra("source", it.source).putExtra("lastChapter", it.lastChapter)
                }
                intent.putExtra("transitionName", ViewCompat.getTransitionName(itemCompactImage))
                val activity = (root.context as? FragmentActivity)
                val options = if (activity != null) {
                    ActivityOptionsCompat.makeSceneTransitionAnimation(
                        activity,
                        itemCompactImage,
                        ViewCompat.getTransitionName(itemCompactImage)!!
                    ).toBundle()
                } else null
                root.context.startActivity(intent, options)
            }
            root.setSafeOnClickListener { clickAction() }
            itemCompactImage.setSafeOnClickListener { clickAction() }
            itemCompactTitle.setSafeOnClickListener { clickAction() }

            itemCompactImage.setOnLongClickListener {
                val fm = (it.context as? FragmentActivity)?.supportFragmentManager
                if (fm != null && fm.findFragmentByTag("muListEditor") == null) {
                    MUListEditorFragment.newInstance(item).show(fm, "muListEditor")
                }
                true
            }
        }
    }

    /**
     * A title only Comick knows — no AniList or MangaUpdates entry to show it as. Badged with the
     * Comick logo and the group behind its newest chapter; opens Comick's page.
     */
    @SuppressLint("SetTextI18n")
    private fun bindComickCompactView(binding: ItemUnreadChapterBinding, item: ComickUnreadEntry) {
        binding.apply {
            itemCompactImage.loadImage(item.coverUrl)
            itemCompactTitle.text = item.title
            itemCompactUserProgress.text = item.progressLabel() ?: item.progress.toString()
            itemCompactTotal.text = " | ${item.latestLabel ?: item.latestChapter} | ~"
            // The releasing dot, as an AniList row has it; this layout has no hiatus variant.
            itemCompactScoreContainer.visibility =
                if (isReleasingStatus(item.publicationStatus)) View.VISIBLE else View.GONE
            itemCompactNovelContainer.visibility = View.GONE
            bindComickScore(itemCompactScoreBG, itemCompactScore, itemCompactLanguageBG, item)
            itemCompactSource.visibility = View.GONE
            itemCompactSourceBadge.visibility = View.GONE
            itemCompactLanguageIcon.setImageResource(R.drawable.ic_comick)
            itemCompactLanguageIcon.visibility = View.VISIBLE
            itemCompactLanguageCode.text = item.source
            itemCompactLanguageBG.visibility = View.VISIBLE
            bindComickClicks(root, itemCompactImage, itemCompactTitle, item)
        }
    }

    @SuppressLint("SetTextI18n")
    private fun bindComickLargeView(binding: ItemMediaLargeBinding, item: ComickUnreadEntry) {
        binding.apply {
            itemCompactImage.loadImage(item.coverUrl)
            blurImage(itemCompactBanner, item.coverUrl)
            itemCompactTitle.text = item.title
            val releasing = isReleasingStatus(item.publicationStatus)
            val hiatus = isHiatusStatus(item.publicationStatus)
            itemCompactOngoing.visibility = if (releasing || hiatus) View.VISIBLE else View.GONE
            itemCompactOngoing.getChildAt(0)?.setBackgroundResource(
                if (hiatus) R.drawable.item_hiatus else R.drawable.item_ongoing
            )
            itemCompactType.visibility = View.GONE
            itemCompactStatus.visibility = View.GONE
            itemCompactSynopsis.text = ""
            itemUserProgressLarge.text = item.progressLabel() ?: item.progress.toString()
            itemProgressSeparator.visibility = View.VISIBLE
            itemCompactTotal.text = item.latestLabel ?: item.latestChapter.toString()
            itemTotal.text = " " + root.context.getString(R.string.chapter_plural)
            bindComickScore(itemCompactScoreBG, itemCompactScore, itemCompactLanguageBG, item)
            itemCompactSourceBadge.visibility = View.GONE
            itemCompactLanguageIcon.setImageResource(R.drawable.ic_comick)
            itemCompactLanguageIcon.visibility = View.VISIBLE
            itemCompactLanguageCode.text = item.source
            itemCompactLanguageBG.visibility = View.VISIBLE
            bindComickClicks(root, itemCompactImage, itemCompactTitle, item)
        }
    }

    /**
     * Comick's site-wide score in the score badge, styled as a MangaUpdates row's (also not the
     * user's own), and the source badge given the matching corners. Hidden when Comick has none.
     */
    private fun bindComickScore(scoreBg: View, score: TextView, sourceBadge: View, item: ComickUnreadEntry) {
        val rating = item.bayesianRating?.takeIf { it > 0.0 }
        if (rating == null) {
            scoreBg.visibility = View.GONE
            return
        }
        score.text = String.format("%.1f", rating)
        scoreBg.setBackgroundResource(R.drawable.item_score)
        scoreBg.backgroundTintList = ColorStateList.valueOf(Color.WHITE)
        sourceBadge.setBackgroundResource(R.drawable.item_language_badge)
        sourceBadge.backgroundTintList = scoreBg.backgroundTintList
        scoreBg.visibility = View.VISIBLE
    }

    /**
     * Opens the title's Comick page. Every target is rebound, as in [bindMuLargeView]: these
     * holders are shared with the other binders, whose listeners would otherwise stay.
     */
    private fun bindComickClicks(root: View, cover: View, title: View, item: ComickUnreadEntry) {
        val open = {
            inAppIntentForLink(root.context, item.webUrl)?.let { root.context.startActivity(it) }
            Unit
        }
        root.setSafeOnClickListener { open() }
        cover.setSafeOnClickListener { open() }
        title.setSafeOnClickListener { open() }
        cover.setOnLongClickListener { open(); true }
    }
}


/**
 * Where a row is inside a split chapter: the furthest of [rowLabel] (the unread check's answer,
 * Comick's or MALSync's, only as fresh as that check) and what [SplitProgress][ani.dantotsu.notifications.unread.SplitProgress]
 * knows — read in the app since, which Comick can lag behind. The media page takes the furthest too,
 * so the two agree.
 */
private fun furthestPart(rowLabel: String?, id: Int, whole: Int?): String? =
    listOfNotNull(rowLabel, ani.dantotsu.notifications.unread.SplitProgress.label(id, whole))
        .maxByOrNull { it.toDoubleOrNull() ?: 0.0 }
