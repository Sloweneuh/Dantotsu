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



    override fun getItemViewType(position: Int): Int = type

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return when (viewType) {
            0 -> ani.dantotsu.media.MediaCardHolder(parent.context)
            1 -> ani.dantotsu.media.MediaLargeCardHolder(parent.context)
            else -> throw IllegalArgumentException("Invalid view type")
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        // MangaUpdates entries reach this adapter either as a MUMedia or as a Media carrying
        // muSeriesId (the marker MediaAdaptor uses, e.g. MAL-stack entries with no AniList match).
        // Normalize so both render as MangaUpdates items rather than falling through as AniList.
        when (val item = muAt(position) ?: items[position]) {
            is MUMedia -> when (holder) {
                is ani.dantotsu.media.MediaCardHolder -> bindMuCompactView(holder, item)
                is ani.dantotsu.media.MediaLargeCardHolder -> bindMuLargeView(holder, item)
            }
            is ComickUnreadEntry -> when (holder) {
                is ani.dantotsu.media.MediaCardHolder -> bindComickCompactView(holder, item)
                is ani.dantotsu.media.MediaLargeCardHolder -> bindComickLargeView(holder, item)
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
                    is ani.dantotsu.media.MediaCardHolder -> bindCompactView(holder, item, info)
                    is ani.dantotsu.media.MediaLargeCardHolder -> bindLargeView(holder, item, info)
                }
            }
        }
    }

    private fun bindCompactView(h: ani.dantotsu.media.MediaCardHolder, media: Media, info: UnreadChapterInfo) {
        val context = h.itemView.context
        val score = if (media.userScore == 0) (media.meanScore ?: 0) else media.userScore
        val totalChapters = media.manga?.totalChapters ?: "~"
        // What kind of work it is: on every card of a mixed stack, on a novel's in other stacks.
        val typeLine = StackFilters.typeLine(context, media, mixedTypes, novels = fromMalStack)
        h.show(
            ani.dantotsu.media.MediaCardModel(
                cover = media.cover,
                // Its own name, so the cover flies back to this row and not the first one.
                coverTransition = mediaCoverTransitionName(media.id),
                title = media.userPreferredName,
                score = if (score > 0) (score / 10.0).toString() else null,
                userScored = media.userScore != 0,
                // The user's chapter, then the last one out and the total.
                progress = furthestPart(info.userProgressLabel, media.id, info.userProgress) ?: info.userProgress.toString(),
                total = if (info.lastChapter > 0) " | ${info.lastChapterLabel ?: info.lastChapter} | $totalChapters" else " | $totalChapters",
                typeLabel = typeLine?.first,
                typeIcon = typeLine?.second ?: R.drawable.ic_round_import_contacts_24,
                // The dot means "still being released"; this row has no hiatus one.
                airing = if (isReleasingStatus(media.status)) ani.dantotsu.media.Airing.ONGOING else null,
                // The source, named in full on the cover.
                label = info.source?.takeIf { it.isNotBlank() }?.let { ani.dantotsu.media.CoverLabel(it) },
                raised = true,
            ),
            onClick = { image ->
                if (!ani.dantotsu.media.StackResolver.openMangaBakaOnly(context, media)) {
                    ani.dantotsu.media.openMediaDetails(context, media, image) {
                        it.putExtra("source", info.source).putExtra("lastChapter", info.lastChapter)
                    }
                }
            },
            onLongClick = { ani.dantotsu.media.openMediaListEditor(context, media) },
        )
    }

    private fun bindLargeView(h: ani.dantotsu.media.MediaLargeCardHolder, media: Media, info: UnreadChapterInfo) {
        val context = h.itemView.context
        val score = if (media.userScore == 0) (media.meanScore ?: 0) else media.userScore
        val totalChapters = media.manga?.totalChapters ?: "~"
        val typeLine = StackFilters.typeLine(context, media, mixedTypes, novels = fromMalStack)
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
                // The source, named in full on the cover.
                label = info.source?.takeIf { it.isNotBlank() }?.let { ani.dantotsu.media.CoverLabel(it) },
                status = media.status?.takeIf { it.isNotBlank() },
                synopsis = ani.dantotsu.media.htmlSynopsis(media.description)
                    ?: context.getString(R.string.no_description_available),
                // The user's chapter, then the last one out and the total.
                progress = ani.dantotsu.media.LargeProgress(
                    furthestPart(info.userProgressLabel, media.id, info.userProgress) ?: info.userProgress.toString(),
                    if (info.lastChapter > 0) "${info.lastChapterLabel ?: info.lastChapter} | $totalChapters" else "$totalChapters",
                    "",
                ),
                // What kind of work it is: on every card of a mixed stack, on a novel's in other stacks.
                typeLabel = typeLine?.first,
                typeIcon = typeLine?.second ?: R.drawable.ic_round_import_contacts_24,
            ),
            onClick = { image ->
                if (!ani.dantotsu.media.StackResolver.openMangaBakaOnly(context, media)) {
                    ani.dantotsu.media.openMediaDetails(context, media, image) {
                        it.putExtra("source", info.source).putExtra("lastChapter", info.lastChapter)
                    }
                }
            },
            onLongClick = { ani.dantotsu.media.openMediaListEditor(context, media) },
        )
    }

    override fun getItemCount(): Int = items.size

    /**
     * What MALSync says about a MangaUpdates entry, for the series that could be linked to a MAL
     * entry. Null for the rest, which stay on MangaUpdates' own chapter count.
     */
    private fun malSyncInfoFor(item: MUMedia): UnreadChapterInfo? = unreadInfo[muMediaKey(item.id)]

    private fun bindMuCompactView(h: ani.dantotsu.media.MediaCardHolder, item: MUMedia) {
        val context = h.itemView.context
        val malSync = malSyncInfoFor(item)
        val userChapter = item.userChapter
        val latest = MalSyncMu.latestChapter(ani.dantotsu.connections.ReleaseSourceIgnores.muLatest(item.id, item.latestChapter), malSync?.lastChapter)
        val split = malSync?.lastChapterLabel != null && latest == malSync.lastChapter
        val showLatest = latest != null && latest > 0 &&
            (userChapter == null || latest > userChapter || (split && latest == userChapter))
        val shown = if (split) malSync?.lastChapterLabel else latest?.toString()
        // Badge: the MU logo on its own, or — when MALSync knows where the newest chapter is —
        // the source name behind the same logo. The two badges share a corner, so only one can
        // show; keeping the logo inside the wider one is what stops the entry from reading as
        // an AniList one.
        val source = malSync?.source?.takeIf { it.isNotBlank() && showLatest }
        val typeLine = StackFilters.typeLine(context, item.toMedia(), mixedTypes, novels = fromMalStack)
        h.show(
            ani.dantotsu.media.MediaCardModel(
                cover = item.coverUrl ?: MUDetailsCache.get(item.id)?.coverUrl,
                // Its own name, so the cover flies back to this row and not the first one.
                coverTransition = mediaCoverTransitionName(item.id),
                title = item.title ?: "",
                score = item.bayesianRating?.takeIf { it > 0.0 }?.let { String.format("%.1f", it) },
                progress = furthestPart(
                    malSync?.userProgressLabel?.takeIf { userChapter == malSync.userProgress },
                    muMediaKey(item.id), userChapter,
                ) ?: userChapter?.toString() ?: "~",
                total = if (showLatest) " | $shown | ~" else " | ~",
                typeLabel = typeLine?.first,
                typeIcon = typeLine?.second ?: R.drawable.ic_round_import_contacts_24,
                // The same dot an AniList row gets; the status comes with the series record
                // [MUDetailsCache] fetches for the cover.
                airing = if (isReleasingStatus(MUDetailsCache.get(item.id)?.status)) ani.dantotsu.media.Airing.ONGOING else null,
                fromMangaUpdates = source == null,
                label = source?.let { ani.dantotsu.media.CoverLabel(it, R.drawable.ic_mangaupdates) },
                raised = true,
            ),
            onClick = { image ->
                ani.dantotsu.connections.mangaupdates.openMuMedia(context, item, image) { intent ->
                    malSync?.let { intent.putExtra("source", it.source).putExtra("lastChapter", it.lastChapter) }
                }
            },
            onLongClick = { ani.dantotsu.connections.mangaupdates.openMuListEditor(context, item) },
        )
    }

    private fun bindMuLargeView(h: ani.dantotsu.media.MediaLargeCardHolder, item: MUMedia) {
        val context = h.itemView.context
        val cached = MUDetailsCache.get(item.id)
        val coverUrl = item.coverUrl ?: cached?.coverUrl
        val typeLine = StackFilters.typeLine(context, item.toMedia(), mixedTypes, novels = fromMalStack)
        val malSync = malSyncInfoFor(item)
        val userChapter = item.userChapter
        val latest = MalSyncMu.latestChapter(ani.dantotsu.connections.ReleaseSourceIgnores.muLatest(item.id, item.latestChapter), malSync?.lastChapter)
        // Badge: MU logo alone, or the MALSync source behind it — see [bindMuCompactView].
        val source = malSync?.source?.takeIf { it.isNotBlank() }
        h.show(
            ani.dantotsu.media.MediaLargeCardModel(
                cover = coverUrl,
                // Its own name, so the cover flies back to this row and not the first one.
                coverTransition = mediaCoverTransitionName(item.id),
                banner = coverUrl,
                title = item.title ?: "",
                score = item.bayesianRating?.takeIf { it > 0.0 }?.let { String.format("%.1f", it) },
                // Same dot an AniList row gets; the status rides along with the series record
                // [MUDetailsCache] already fetches for the cover. See [muStatusWord].
                airing = ani.dantotsu.media.airingOf(cached?.status),
                fromMangaUpdates = source == null,
                label = source?.let { ani.dantotsu.media.CoverLabel(it, R.drawable.ic_mangaupdates) },
                status = cached?.status?.takeIf { it.isNotBlank() },
                synopsis = ani.dantotsu.media.htmlSynopsis(cached?.description) ?: "",
                progress = ani.dantotsu.media.LargeProgress(
                    furthestPart(
                        malSync?.userProgressLabel?.takeIf { userChapter == malSync.userProgress },
                        muMediaKey(item.id), userChapter,
                    ) ?: userChapter?.toString() ?: "~",
                    malSync?.lastChapterLabel?.takeIf { latest == malSync.lastChapter } ?: latest?.toString() ?: "??",
                    " " + context.getString(R.string.chapter_plural),
                ),
                typeLabel = typeLine?.first,
                typeIcon = typeLine?.second ?: R.drawable.ic_round_import_contacts_24,
            ),
            onClick = { image ->
                ani.dantotsu.connections.mangaupdates.openMuMedia(context, item, image) { intent ->
                    malSync?.let { intent.putExtra("source", it.source).putExtra("lastChapter", it.lastChapter) }
                }
            },
            onLongClick = { ani.dantotsu.connections.mangaupdates.openMuListEditor(context, item) },
        )
    }

    /**
     * A title only Comick knows — no AniList or MangaUpdates entry to show it as. Badged with the
     * Comick logo and the group behind its newest chapter; opens Comick's page.
     */
    private fun bindComickCompactView(h: ani.dantotsu.media.MediaCardHolder, item: ComickUnreadEntry) {
        val context = h.itemView.context
        val open = { inAppIntentForLink(context, item.webUrl)?.let { context.startActivity(it) }; Unit }
        h.show(
            ani.dantotsu.media.MediaCardModel(
                cover = item.coverUrl,
                coverTransition = null,
                title = item.title,
                // Comick's site-wide score, styled as a MangaUpdates row's (not the user's own).
                score = item.bayesianRating?.takeIf { it > 0.0 }?.let { String.format("%.1f", it) },
                progress = item.progressLabel() ?: item.progress.toString(),
                total = " | ${item.latestLabel ?: item.latestChapter} | ~",
                // The releasing dot, as an AniList row has it; this row has no hiatus one.
                airing = if (isReleasingStatus(item.publicationStatus)) ani.dantotsu.media.Airing.ONGOING else null,
                label = ani.dantotsu.media.CoverLabel(item.source, R.drawable.ic_comick),
                raised = true,
            ),
            onClick = { open() },
            onLongClick = { open() },
        )
    }

    private fun bindComickLargeView(h: ani.dantotsu.media.MediaLargeCardHolder, item: ComickUnreadEntry) {
        val context = h.itemView.context
        val open = { inAppIntentForLink(context, item.webUrl)?.let { context.startActivity(it) }; Unit }
        h.show(
            ani.dantotsu.media.MediaLargeCardModel(
                cover = item.coverUrl,
                coverTransition = null,
                banner = item.coverUrl,
                title = item.title,
                // Comick's site-wide score, styled as a MangaUpdates row's (not the user's own).
                score = item.bayesianRating?.takeIf { it > 0.0 }?.let { String.format("%.1f", it) },
                airing = ani.dantotsu.media.airingOf(item.publicationStatus),
                label = ani.dantotsu.media.CoverLabel(item.source, R.drawable.ic_comick),
                synopsis = "",
                progress = ani.dantotsu.media.LargeProgress(
                    item.progressLabel() ?: item.progress.toString(),
                    item.latestLabel ?: item.latestChapter.toString(),
                    " " + context.getString(R.string.chapter_plural),
                ),
            ),
            onClick = { open() },
            onLongClick = { open() },
        )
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
