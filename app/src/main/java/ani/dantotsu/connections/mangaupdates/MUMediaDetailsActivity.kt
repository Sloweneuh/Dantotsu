package ani.dantotsu.connections.mangaupdates

import ani.dantotsu.connections.discord.PresenceSources
import ani.dantotsu.media.addProgressChevron
import ani.dantotsu.connections.discord.BrowsingPresence
import android.animation.ObjectAnimator
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.text.bold
import androidx.core.text.color
import androidx.core.view.marginBottom
import androidx.core.view.updateLayoutParams
import androidx.core.view.updateMargins
import androidx.core.view.updatePadding
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.connections.handoff.HandoffBottomSheet
import ani.dantotsu.connections.handoff.HandoffLoadingOverlay
import ani.dantotsu.connections.handoff.HandoffNavigator
import ani.dantotsu.connections.handoff.HandoffPayload
import ani.dantotsu.Refresh
import ani.dantotsu.blurImage
import ani.dantotsu.copyToClipboard
import ani.dantotsu.connections.anilist.api.FuzzyDate
import ani.dantotsu.getThemeColor
import ani.dantotsu.media.Author
import ani.dantotsu.databinding.ActivityMediaBinding
import ani.dantotsu.initActivity
import ani.dantotsu.isOnline
import ani.dantotsu.hideSystemBars
import ani.dantotsu.showSystemBars
import ani.dantotsu.loadCoverImage
import ani.dantotsu.loadImage
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaDetailsViewModel
import ani.dantotsu.media.manga.Manga
import ani.dantotsu.media.manga.MangaReadFragment
import ani.dantotsu.media.novel.NovelReadFragment
import ani.dantotsu.navBarHeight
import ani.dantotsu.others.AndroidBug5497Workaround
import ani.dantotsu.others.ImageViewDialog
import ani.dantotsu.others.getSerialized
import ani.dantotsu.Mapper
import ani.dantotsu.settings.bindQuickSettings
import ani.dantotsu.util.materialDialog
import ani.dantotsu.util.useSharedAxisTransitions
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.statusBarHeight
import ani.dantotsu.themes.ThemeManager
import androidx.lifecycle.MutableLiveData
import com.flaviofaria.kenburnsview.RandomTransitionGenerator
import com.google.android.material.appbar.AppBarLayout
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ani.dantotsu.connections.comick.ComickApi
import ani.dantotsu.connections.comick.ComickComic
import ani.dantotsu.connections.malsync.MalSyncMu
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.media.MediaPagerAdapter
import ani.dantotsu.media.MediaPanes
import ani.dantotsu.media.InfoTabContext
import ani.dantotsu.media.MediaWindow
import ani.dantotsu.media.mediaShareLinks
import ani.dantotsu.media.showShareDialog
import ani.dantotsu.settings.ExtensionMediaLinker
import eu.kanade.tachiyomi.source.model.SManga
import androidx.appcompat.app.AlertDialog
import kotlinx.coroutines.CoroutineScope
import nl.joery.animatedbottombar.AnimatedBottomBar
import kotlin.math.abs
import java.util.Locale
import ani.dantotsu.media.useCoverTransition


class MUMediaDetailsActivity : AppCompatActivity(), AppBarLayout.OnOffsetChangedListener {

    companion object {
        const val EXTRA_EXT_PKG = "ext_pkg"
        const val EXTRA_EXT_LANG = "ext_lang"
        const val EXTRA_EXT_MANGA = "ext_manga"

        /** The matched entry when the extension is an LNReader plugin rather than an Aniyomi one. */
        const val EXTRA_EXT_NOVEL = "ext_novel"
    }

    private lateinit var binding: ActivityMediaBinding
    private val model: MediaDetailsViewModel by viewModels()
    private var selected = 0
    private lateinit var navBar: AnimatedBottomBar
    internal lateinit var muMedia: MUMedia

    private var extensionPkg: String? = null
    private var extensionLangIndex: Int = 0
    private var extensionSManga: SManga? = null
    private var extensionNovel: ani.dantotsu.parsers.ShowResponse? = null

    private var currentChapter: Int? = null

    /**
     * What MALSync says about this series, once its MAL id has been resolved — the same latest
     * chapter and source [MediaDetailsActivity] shows for AniList media. Both stay null for series
     * with no MAL entry, which is most of what MangaUpdates carries and nothing to report on.
     * Held as state because [progress] redraws on every list edit, long after the fetch.
     */
    private var malSyncChapter: Int? = null
    private var malSyncSource: String? = null

    /**
     * The newest chapter the other unread sources know of, and where it is: whatever the unread
     * row or notification picked (passed in, else read back from the unread caches) and Comick's
     * own latest chapter once its entry is found. Without these the page showed MangaUpdates' count
     * alone for series MALSync can't link, even when the row it was opened from said otherwise.
     * Live MALSync only takes over when it's strictly newer — see [progress].
     */
    private var knownChapter: Int? = null
    private var knownSource: String? = null

    /**
     * Offers a newest chapter: the highest wins. Except that MALSync passing on what it read on
     * Comick ([fromMalSync], its source "Comick") gives way to Comick's own answer ([fromComick]),
     * higher or not: asked directly, Comick has the chapter as it numbers it now, and the group.
     */
    private fun offerKnownChapter(
        chapter: Int?,
        source: String?,
        fromMalSync: Boolean = false,
        fromComick: Boolean = false,
        /** Asked on this visit: it wins a tie, as the sources sheet shows it over cached answers. */
        live: Boolean = false,
    ) {
        if (chapter == null) return
        val relayedComick = fromMalSync && source?.trim()?.equals("comick", ignoreCase = true) == true
        if (fromComick) {
            comickAnswered = true
            if (knownViaMalSyncComick) {
                knownChapter = chapter
                knownSource = source
                knownViaMalSyncComick = false
                return
            }
        }
        if (relayedComick && comickAnswered) return
        val known = knownChapter ?: 0
        if (chapter < known || (chapter == known && !live)) return
        knownChapter = chapter
        knownSource = source
        knownViaMalSyncComick = relayedComick
        knownLive = live
    }

    /** Whether [knownChapter] is an answer asked on this visit rather than a cached one. */
    private var knownLive = false

    /** Whether Comick itself has answered for this series; see [offerKnownChapter]. */
    private var comickAnswered = false

    /** Whether [knownChapter] is MALSync's copy of Comick's; see [offerKnownChapter]. */
    private var knownViaMalSyncComick = false

    /** Seeds [knownChapter] from the intent, then from the MangaUpdates and Comick unread caches. */
    private fun loadKnownChapter() {
        // What the opener passed doesn't say which source it came from, so with one ignored it can't
        // be believed. The caches below hold the same answers, without the ignored.
        val target = ani.dantotsu.connections.ReleaseSourceIgnores.mu(muMedia.id)
        val anyIgnored = ani.dantotsu.connections.ReleaseSourceIgnores.Provider.entries.any {
            ani.dantotsu.connections.ReleaseSourceIgnores.isIgnored(it, target)
        }
        val passed = if (anyIgnored) -1 else intent.getIntExtra("lastChapter", -1)
        if (passed > 0) offerKnownChapter(passed, intent.getStringExtra("source"))
        try {
            ani.dantotsu.notifications.unread.UnreadCache.cachedMuInfo()[muMediaKey(muMedia.id)]
                ?.let { offerKnownChapter(it.lastChapter, it.source, fromMalSync = true) }
            ani.dantotsu.notifications.unread.UnreadCache.cachedComick()
                .firstOrNull { it.muMedia?.id == muMedia.id }
                ?.let { offerKnownChapter(it.latestChapter, it.source, fromComick = true) }
            // Comick's last answer for the series, behind or not: enough to stand in for MALSync's
            // copy of it.
            if (!ani.dantotsu.connections.ReleaseSourceIgnores.isIgnored(
                    ani.dantotsu.connections.ReleaseSourceIgnores.Provider.COMICK, target)
            ) ani.dantotsu.connections.ReleaseSourceAnswers
                .get(ani.dantotsu.connections.ReleaseSourceIgnores.Provider.COMICK, target)
                ?.let { offerKnownChapter(it.latest, it.source ?: "Comick", fromComick = true) }
        } catch (_: Exception) {
        }
    }

    /** The series' Comick entry, once found: asked again when a group is ignored in the sheet. */
    private var comickComic: ComickComic? = null

    /**
     * Comick's latest chapter for the series, once its Comick entry has been found — the newest one
     * uploaded by a group not ignored here — with the group(s) behind it, as the Comick tab finds them.
     */
    private fun offerComickChapter(comic: ComickComic?) {
        comic ?: return
        comickComic = comic
        val target = ani.dantotsu.connections.ReleaseSourceIgnores.mu(muMedia.id)
        lifecycleScope.launch(Dispatchers.IO) {
            // A hand pick Comick now links to this series itself is an automatic match.
            comic.slug?.let { ani.dantotsu.connections.comick.ComickMatches.retireIfLinked(it, comic.links) }
            // Where the account is in a split chapter ("45.1" where MangaUpdates counts 45), as on
            // the AniList page: only Comick knows, and the chapter list reads it from SplitProgress.
            val progressSplit = if (!ani.dantotsu.connections.comick.Comick.getSavedToken()) null else runCatching {
                (comic.hid?.let { ani.dantotsu.connections.comick.Comick.getEntry(it) }
                    as? ani.dantotsu.connections.comick.Comick.EntryLookup.Followed)
                    ?.entry?.progress?.number?.trim()
                    ?.takeIf { n -> n.toDoubleOrNull()?.let { it % 1.0 != 0.0 } == true }
            }.getOrNull()
            ani.dantotsu.notifications.unread.SplitProgress.record(muMediaKey(muMedia.id), progressSplit)
            val latest = ani.dantotsu.media.comickLatestExactFor(comic.hid, comic.last_chapter, target)
            if (latest == null) {
                if (progressSplit != null) withContext(Dispatchers.Main) {
                    if (isDestroyed) return@withContext
                    liveComickProgressSplit = progressSplit
                    progress()
                }
                return@launch
            }
            val last = latest.whole
            val group = latest.group
            ani.dantotsu.connections.ReleaseSourceAnswers.record(
                ani.dantotsu.connections.ReleaseSourceIgnores.Provider.COMICK, target, last, group, latest.exact,
            )
            withContext(Dispatchers.Main) {
                if (isDestroyed) return@withContext
                liveComickChapter = last
                liveComickSource = group
                liveComickProgressSplit = progressSplit
                liveComickLatestSplit = latest.splitLabel
                // Redrawn even when the whole number didn't move: a newer part (45.2) still shows.
                progress()
                if (ani.dantotsu.connections.ReleaseSourceIgnores.isIgnored(ani.dantotsu.connections.ReleaseSourceIgnores.Provider.COMICK, target)) return@withContext
                val before = knownChapter to knownSource
                offerKnownChapter(last, liveComickSource ?: "Comick", fromComick = true, live = true)
                if (knownChapter to knownSource != before) progress()
            }
        }
    }

    private var muUserEntryDeferred: kotlinx.coroutines.Deferred<Unit>? = null
    private var detectedAniListId: Int? = null

    private var enterTransitionStarted = false

    // The shared-element cover animation must not run until this activity's layout has
    // settled (inset-driven height/margin corrections happen after the first frame), otherwise
    // the cover flies to a stale position — mirrors MediaDetailsActivity's fix.
    private fun maybeStartEnterTransition() {
        android.util.Log.d(
            "TransitionDebug",
            "MU maybeStartEnterTransition called, alreadyStarted=$enterTransitionStarted, " +
                "sharedElementNames=${window.sharedElementEnterTransition}, " +
                "hasFeature=${window.hasFeature(android.view.Window.FEATURE_ACTIVITY_TRANSITIONS)}, " +
                "t=${System.currentTimeMillis()}"
        )
        if (enterTransitionStarted) return
        enterTransitionStarted = true
        startPostponedEnterTransition()
    }
    private var detectedComickComic: ComickComic? = null
    private var useNovelReader: Boolean = false

    // The one "AniList media found" popup this page shows. MangaBaka and Comick can each find a
    // match (and disagree on the id), so only the first is shown — unless MangaBaka's, the more
    // reliable mapping, arrives while a Comick-sourced popup is still up, which it then replaces.
    private var lastSuggestedAniListId: Int? = null
    private var switchDialog: AlertDialog? = null
    private var switchFromMangaBaka = false

    private val muStatusNames = listOf("Reading", "Planning", "Completed", "Dropped", "Paused")

    private fun getListDisplayName(listId: Int): String? {
        if (listId in 0..4) return muStatusNames[listId]
        val titlesJson = PrefManager.getVal<String>(PrefName.MuCustomListTitles)
        if (titlesJson.isBlank()) return null
        return try {
            Mapper.json.decodeFromString<Map<String, String>>(titlesJson)[listId.toString()]
        } catch (_: Exception) { null }
    }

    private fun isNovelType(type: String?): Boolean {
        return type?.contains("novel", ignoreCase = true) == true
    }

    /** Comick's newest chapter, once its entry is found — for the sources sheet, ignored or not. */
    private var liveComickChapter: Int? = null
    private var liveComickSource: String? = null

    /** Where Comick says the account is in a split chapter ("45.1"), from this visit's lookup. */
    private var liveComickProgressSplit: String? = null

    /** Comick's newest chapter as it numbers it, when that's a part of a split one ("45.2"). */
    private var liveComickLatestSplit: String? = null

    /**
     * The sheet behind the progress line: MangaUpdates, MALSync and Comick, each with what it
     * reports, to ignore the one that is wrong for this series.
     */
    private fun showReleaseSources() {
        val key = muMediaKey(muMedia.id)
        val cache = ani.dantotsu.notifications.unread.UnreadCache
        val target = ani.dantotsu.connections.ReleaseSourceIgnores.mu(muMedia.id)
        // Live from this visit, else the last check's answer (caught up or not), else the unread
        // cache from before answers were kept.
        val malSync = malSyncChapter?.let { it to malSyncSource }
            ?: ani.dantotsu.connections.ReleaseSourceAnswers.get(ani.dantotsu.connections.ReleaseSourceIgnores.Provider.MALSYNC, target)
                ?.let { it.latest to it.source }
            ?: cache.rawMuInfo()[key]?.let { it.lastChapter to it.source }
        // What a group ignored here uploaded isn't Comick's answer any more.
        val ignores = ani.dantotsu.connections.ReleaseSourceIgnores
        val groups = ignores.comickGroups(target)
        val comick = cache.rawComick().firstOrNull { it.muMedia?.id == muMedia.id }
            ?.takeUnless { ignores.isChapterIgnored(ignores.groupsOf(it.source), groups) }
        val comickAnswer = ani.dantotsu.connections.ReleaseSourceAnswers.get(ani.dantotsu.connections.ReleaseSourceIgnores.Provider.COMICK, target)
            ?.takeUnless { ignores.isChapterIgnored(ignores.groupsOf(it.source), groups) }
        // Each candidate's chapter with the uploader it came with; the newest is shown.
        val comickBest = listOfNotNull(
            liveComickChapter?.let { it to liveComickSource },
            comick?.let { it.latestChapter to it.source },
            comickAnswer?.let { it.latest to it.source },
        ).maxByOrNull { it.first }
        val rows = listOf(
            ani.dantotsu.media.ReleaseSourcesSheet.Row(ani.dantotsu.connections.ReleaseSourceIgnores.Provider.MANGAUPDATES, muMedia.latestChapter),
            ani.dantotsu.media.ReleaseSourcesSheet.Row(ani.dantotsu.connections.ReleaseSourceIgnores.Provider.MALSYNC, malSync?.first, malSync?.second),
            ani.dantotsu.media.ReleaseSourcesSheet.Row(
                ani.dantotsu.connections.ReleaseSourceIgnores.Provider.COMICK,
                comickBest?.first,
                comickBest?.second,
                // As Comick numbers it, when that's a part of a split chapter (37.1).
                comick?.latestLabel?.takeIf { comick.latestChapter == comickBest?.first }
                    ?: comickAnswer?.exact?.takeIf { comickAnswer.latest == comickBest?.first },
            ),
        )
        val series = ani.dantotsu.connections.ReleaseSourceIgnores.Series(target, muMedia.title, muMedia.coverUrl, muMedia.id)
        var groupsBefore = ani.dantotsu.connections.ReleaseSourceIgnores.comickGroups(target)
        val comickHid = comickComic?.hid ?: cache.rawComick().firstOrNull { it.muMedia?.id == muMedia.id }?.hid
        ani.dantotsu.media.ReleaseSourcesSheet.show(this, series, false, rows, comickHid) {
            // A group ignored or believed again: Comick's newest may now be another upload.
            val groupsNow = ani.dantotsu.connections.ReleaseSourceIgnores.comickGroups(target)
            if (groupsNow != groupsBefore) {
                groupsBefore = groupsNow
                liveComickChapter = null
                liveComickSource = null
                liveComickLatestSplit = null
                offerComickChapter(comickComic)
            }
            // Worked out again from what is still believed: the caches read without what is
            // ignored, and the unread row's passed-in chapter dropped, as it may be the one.
            intent.removeExtra("lastChapter")
            intent.removeExtra("source")
            knownChapter = null
            knownSource = null
            comickAnswered = false
            knownViaMalSyncComick = false
            knownLive = false
            if (muMedia.listId != 2) loadKnownChapter()
            liveComickChapter?.let { last ->
                if (!ani.dantotsu.connections.ReleaseSourceIgnores.isIgnored(ani.dantotsu.connections.ReleaseSourceIgnores.Provider.COMICK, ani.dantotsu.connections.ReleaseSourceIgnores.mu(muMedia.id))) {
                    offerKnownChapter(last, liveComickSource ?: "Comick", fromComick = true, live = true)
                }
            }
            progress()
        }
    }

    private fun progress() {
        binding.mediaProgressTap.setOnClickListener { showReleaseSources() }
        val statusName = getListDisplayName(muMedia.listId)
        binding.mediaAddToList.text = statusName ?: getString(R.string.add_list)

        val white = getThemeColor(com.google.android.material.R.attr.colorOnBackground)
        val colorSecondary = getThemeColor(com.google.android.material.R.attr.colorSecondary)
        val progress = currentChapter ?: 0
        // latest_chapter from MU is the newest released chapter, not the series total.
        val latest = MalSyncMu.latestChapter(
            MalSyncMu.latestChapter(ani.dantotsu.connections.ReleaseSourceIgnores.muLatest(muMedia.id, muMedia.latestChapter), believedMalSync()),
            knownChapter,
        )
        // Split chapters, Comick's, as on the AniList page: where the account is in one (45.1
        // while MangaUpdates counts 45), and a newer part out at the newest whole number (45.2).
        val ignores = ani.dantotsu.connections.ReleaseSourceIgnores
        val target = ignores.mu(muMedia.id)
        val comickIgnored = ignores.isIgnored(ani.dantotsu.connections.ReleaseSourceIgnores.Provider.COMICK, target)
        fun wholeOf(label: String?) = label?.toDoubleOrNull()?.let { kotlin.math.floor(it).toInt() }
        fun isSplit(label: String?) = label?.toDoubleOrNull()?.let { it % 1.0 != 0.0 } == true
        val progressSplit = if (statusName == null) null
        else ani.dantotsu.notifications.unread.SplitProgress.label(muMediaKey(muMedia.id), currentChapter, liveComickProgressSplit)
        val cachedComick = if (comickIgnored) null
        else ani.dantotsu.notifications.unread.UnreadCache.rawComick().firstOrNull { it.muMedia?.id == muMedia.id }
        val latestSplit = if (comickIgnored) null else (
            liveComickLatestSplit ?: cachedComick?.latestLabel
                ?: ani.dantotsu.connections.ReleaseSourceAnswers.get(ani.dantotsu.connections.ReleaseSourceIgnores.Provider.COMICK, target)?.exact?.takeIf { isSplit(it) }
            )?.takeIf { wholeOf(it) == latest }
        // A newer part of the chapter read to is something left to read too.
        val splitUnread = latestSplit != null && latest == progress &&
            latestSplit.toDouble() > (progressSplit?.toDouble() ?: progress.toDouble())
        binding.mediaTotal.text = SpannableStringBuilder().apply {
            if (statusName != null) {
                append(getString(R.string.read_num))
                bold { color(colorSecondary) { append("$progress") } }
                // "Read 45 (45.1)": MangaUpdates' count, then the part Comick has read to.
                progressSplit?.let { bold { color(colorSecondary) { append(" ($it)") } } }
                append(getString(R.string.chapters_out_of))
            } else {
                append(getString(R.string.chapters_total_of))
            }
            // Only shown when it is >= user progress (i.e. there are still chapters to read).
            if (latest != null && latest >= progress) {
                bold { color(white) { append(latestSplit ?: "$latest") } }
                append(" / ")
            }
            bold { color(white) { append("??") } }
        }
        binding.mediaTotal.addProgressChevron()
        binding.mediaTotal.visibility = View.VISIBLE

        // The source line only earns its space while there is something unread to read there.
        // MALSync only relabels the chapter when it is strictly newer than what the unread row or
        // Comick already found, as on the AniList page.
        // A tie goes to MALSync's live answer over a cached one, which the sources sheet no longer
        // shows — but not over Comick's own answer to what MALSync only relays from Comick.
        val malRelaysComick = malSyncSource?.trim()?.equals("comick", ignoreCase = true) == true
        val malWins = (believedMalSync() ?: 0) > (knownChapter ?: 0) ||
            (believedMalSync() != null && believedMalSync() == knownChapter && !knownLive &&
                !(malRelaysComick && comickAnswered))
        val bestChapter = if (malWins) believedMalSync() else knownChapter
        val bestSource = if (malWins) malSyncSource else knownSource
        val unread = (bestChapter ?: 0) > (currentChapter ?: 0)
        val source = if (!unread && splitUnread) {
            liveComickSource ?: cachedComick?.source ?: getString(R.string.release_source_comick)
        } else bestSource?.takeIf { it.isNotBlank() && unread }
        binding.mediaUnreadSource?.isVisible = source != null
        if (source != null) {
            binding.mediaUnreadSource?.text =
                getString(R.string.notification_source_subtext, source)
        }
    }

    /** [malSyncChapter], unless MALSync is ignored for this series. */
    private fun believedMalSync(): Int? = malSyncChapter?.takeUnless {
        ani.dantotsu.connections.ReleaseSourceIgnores.isIgnored(ani.dantotsu.connections.ReleaseSourceIgnores.Provider.MALSYNC, ani.dantotsu.connections.ReleaseSourceIgnores.mu(muMedia.id))
    }

    /**
     * Asks MALSync where this series can be read and how far it has got, then redraws [progress].
     *
     * Only series MangaUpdates can be linked to a MAL entry have anything to fetch — see
     * [MalSyncMu] — so this quietly does nothing for the rest. Completed entries are skipped for the
     * same reason the AniList screen skips them: there is no "latest chapter" worth chasing.
     */
    private fun fetchMalSyncProgress() {
        if (!MalSyncMu.enabledForManga()) return
        if (muMedia.listId == 2) return // Completed
        lifecycleScope.launch(Dispatchers.IO) {
            val result = MalSyncMu.lastChapter(
                muSeriesId = muMedia.id,
                titles = collectQuickSearchTitles(),
                comickSlug = model.comickSlug.value,
            ) ?: return@launch
            val lastEp = result.lastEp ?: return@launch
            withContext(Dispatchers.Main) {
                if (isDestroyed) return@withContext
                malSyncChapter = lastEp.total
                malSyncSource = result.source
                ani.dantotsu.connections.ReleaseSourceAnswers.record(
                    ani.dantotsu.connections.ReleaseSourceIgnores.Provider.MALSYNC, ani.dantotsu.connections.ReleaseSourceIgnores.mu(muMedia.id),
                    lastEp.total, result.source,
                )
                progress()
            }
        }
    }

    private fun collectQuickSearchTitles(comickComic: ComickComic? = detectedComickComic): List<String> {
        val series = model.mangaUpdatesSeries.value
        val muSynonyms = MangaUpdates.synonymsCache[muMedia.id].orEmpty()
        val titles = mutableListOf<String>()

        fun addTitle(value: String?) {
            val normalized = value?.trim()?.takeIf { it.isNotEmpty() } ?: return
            titles.add(normalized)
        }

        addTitle(muMedia.title)
        addTitle(series?.title)
        series?.associated?.forEach { addTitle(it.title) }
        muSynonyms.forEach { addTitle(it) }

        addTitle(comickComic?.title)
        comickComic?.md_titles?.forEach { addTitle(it.title) }

        // MangaBaka titles (fetched into the shared model by MUMediaInfoContainerFragment)
        model.mangaBakaSeries.value?.let { mb ->
            addTitle(mb.displayTitle())
            addTitle(mb.romanizedTitle())
            mb.titles?.forEach { addTitle(it.title) }   // includes the native title
        }

        return titles.distinctBy { it.lowercase(Locale.ROOT) }
    }

    private fun launchAniListQuickSearch() {
        // Recompute rather than reuse the cached snapshot: MangaBaka/Comick data may have
        // finished loading after the button state was last set.
        val candidates = collectQuickSearchTitles()
        if (candidates.isEmpty()) return
        AniListQuickSearchDialogFragment
            .newInstance(
                titles = ArrayList(candidates),
                type = if (useNovelReader) AniListQuickSearchDialogFragment.TYPE_NOVEL
                else AniListQuickSearchDialogFragment.TYPE_MANGA,
                extensionPkg = extensionPkg,
                extensionLangIndex = extensionLangIndex,
                sManga = extensionSManga,
                novel = extensionNovel,
            )
            .show(supportFragmentManager, "mu_anilist_quick_results")
    }

    private fun updateAniListButtonState(anilistId: Int?) {
        detectedAniListId = anilistId
        binding.mediaAniList?.visibility = View.VISIBLE
        binding.mediaAniList?.setImageResource(
            if (anilistId != null) R.drawable.ic_anilist else R.drawable.ic_anilist_search
        )
        binding.mediaAniList?.setOnClickListener {
            val id = detectedAniListId
            if (id != null) {
                applyExtensionLink(id)
                startActivity(
                    Intent(this, MediaDetailsActivity::class.java).apply {
                        putExtra("mediaId", id)
                    }
                )
            } else {
                launchAniListQuickSearch()
            }
        }
    }


    override fun onCreate(savedInstanceState: Bundle?) {

        // Apply the selected theme before inflating the layout
        ThemeManager(this).applyTheme()
        super.onCreate(savedInstanceState)
        android.util.Log.d(
            "TransitionDebug",
            "MU onCreate: postponeEnterTransition, hasFeature=${window.hasFeature(android.view.Window.FEATURE_ACTIVITY_TRANSITIONS)}, t=${System.currentTimeMillis()}"
        )
        postponeEnterTransition()
        // Otherwise the rest of the content has no enter transition of its own and appears fully
        // opaque immediately, on top of the still-animating shared element cover.
        window.allowEnterTransitionOverlap = false

        Log.d("MUMediaDetailsActivity", "onCreate called with intent: $intent")

        // Handle deep link: https://www.mangaupdates.com/series/{slugOrId}
        val action = intent?.action
        val data = intent?.data
        Log.d("MUMediaDetailsActivity", "Intent action: $action, data: $data")
        if (Intent.ACTION_VIEW == action && data != null && data.host == "www.mangaupdates.com" && data.pathSegments?.firstOrNull() == "series") {
            // Set up binding and content view here — needed to show the loading overlay while
            // the deep link resolves. launchMediaDetails() below replaces both with a fresh
            // binding once real data is ready (see the comment in the else branch for why the
            // normal, non-deep-link path skips this and goes straight to launchMediaDetails()).
            binding = ActivityMediaBinding.inflate(layoutInflater)
            setContentView(binding.root)
            val slugOrId = data.pathSegments.getOrNull(1)
            Log.d("MUMediaDetailsActivity", "Deep link detected, slugOrId: $slugOrId, pathSegments: ${data.pathSegments}")
            // Show loading overlay, hide main content
            binding.loadingOverlay?.visibility = View.VISIBLE
            // Ensure loading bar uses colorPrimary
            binding.loadingProgressBar?.indeterminateTintList = android.content.res.ColorStateList.valueOf(getThemeColor(androidx.appcompat.R.attr.colorPrimary))
            binding.mediaAppBar?.visibility = View.INVISIBLE
            binding.mediaViewPagerContainer?.visibility = View.INVISIBLE
            binding.mediaBottomBar?.visibility = View.INVISIBLE
            binding.mediaClose?.visibility = View.INVISIBLE
            binding.quickSettings.root.visibility = View.INVISIBLE
            binding.mediaCover?.visibility = View.INVISIBLE
            binding.commentBox.root.visibility = View.INVISIBLE
            lifecycleScope.launch(Dispatchers.IO) {
                // Ensure we are logged in and have a token before fetching user lists
                MangaUpdates.getSavedToken()
                val details = MangaUpdates.getSeriesFromUrl(slugOrId)
                var muMedia: MUMedia? = null
                if (details != null) {
                    // Try to find user list entry for this series
                    val allUserLists = MangaUpdates.getAllUserLists()
                    val userEntry = allUserLists.values.flatten().find { it.id == details.seriesId }
                    muMedia = if (userEntry != null) {
                        // Use the user's list entry (with progress, listId, etc.)
                        userEntry.copy(
                            title = details.title,
                            url = "https://www.mangaupdates.com/series/$slugOrId",
                            coverUrl = details.image?.url?.original ?: details.image?.url?.thumb,
                            latestChapter = details.latest_chapter?.toInt(),
                                bayesianRating = details.bayesian_rating?.toDoubleOrNull(),
                                format = details.type
                        )
                    } else {
                        // Not in user list, use details only
                        MUMedia(
                            id = details.seriesId,
                            title = details.title,
                            url = "https://www.mangaupdates.com/series/$slugOrId",
                            coverUrl = details.image?.url?.original ?: details.image?.url?.thumb,
                            listId = -1,
                            userChapter = null,
                            userVolume = null,
                            latestChapter = details.latest_chapter?.toInt(),
                            bayesianRating = details.bayesian_rating?.toDoubleOrNull(),
                                priority = null,
                                format = details.type
                        )
                    }
                }
                withContext(Dispatchers.Main) {
                    if (muMedia != null) {
                        Log.d("MUMediaDetailsActivity", "MangaUpdates.getSeriesFromUrl returned details: $details, userEntry: ${muMedia.listId}")
                        // Hide loading, show content
                        binding.loadingOverlay?.visibility = View.GONE
                        binding.mediaAppBar?.visibility = View.VISIBLE
                        binding.mediaViewPagerContainer?.visibility = View.VISIBLE
                        binding.mediaBottomBar?.isVisible = !panes.twoPane
                        binding.mediaClose?.visibility = View.VISIBLE
                        binding.quickSettings.root.visibility = View.VISIBLE
                        binding.mediaCover?.visibility = View.VISIBLE
                        binding.commentBox.root.visibility = View.VISIBLE
                        launchMediaDetails(muMedia)
                    } else {
                        Log.e("MUMediaDetailsActivity", "No details found for slugOrId: $slugOrId, finishing activity.")
                        ani.dantotsu.toast("No details found for this MangaUpdates link.", android.widget.Toast.LENGTH_LONG)
                        finish()
                    }
                }
            }
            return
        } else {
            Log.w("MUMediaDetailsActivity", "Intent did not match deep link, attempting to getSerialized(muMedia)")
            muMedia = intent?.getSerialized("muMedia") ?: run {
                Log.e("MUMediaDetailsActivity", "muMedia is null, finishing activity.")
                ani.dantotsu.toast("No media data found, closing.", android.widget.Toast.LENGTH_LONG)
                finish()
                return
            }
            // Go straight to launchMediaDetails() — it sets up its own binding/content view.
            // Calling setContentView() here too (the old code did, then set every section back
            // to VISIBLE on a binding that's immediately discarded) attaches the shared-element
            // transition to a content view that's replaced a moment later, which loses the
            // animated hand-off: the cover just pops into its final spot instead of flying in
            // from the list. This is the one thing that differs from MediaDetailsActivity
            // (single setContentView call), which is why AniList media animates in properly and
            // this didn't.
            launchMediaDetails(muMedia)
        }
    }

    private fun applyExtensionLink(aniListId: Int) {
        val pkg = extensionPkg ?: return
        // A novel arrives with a matched entry instead of an SManga; the two extension kinds are
        // never both set, since the screen was opened from one source or the other.
        extensionNovel?.let {
            ExtensionMediaLinker.linkNovelMedia(aniListId, pkg, it)
            return
        }
        val manga = extensionSManga ?: return
        ExtensionMediaLinker.linkMangaMedia(aniListId, pkg, extensionLangIndex, manga)
    }

    /**
     * Returns a copy of the synthetic [media] enriched with the MangaUpdates series metadata, so it
     * gets saved into the download's `media.json` (and therefore shown offline). MangaUpdates fields
     * are mapped onto their AniList-Media equivalents: categories → tags, followers → favourites,
     * etc. `status`/`meanScore` are `val` on Media so they're set via `copy`; the rest are mutated
     * on the returned instance.
     */
    private fun applySeriesToMedia(media: Media, details: MUSeriesRecord): Media {
        var totalChapters: Int? = null
        var status: String? = media.status
        // e.g. "143 Chapters (Ongoing)" → totalChapters=143, status="Ongoing"
        details.status?.let { full ->
            Regex("""(\d+)\s+Chapter""").find(full)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?.let { totalChapters = it }
            Regex("""\(([^)]+)\)""").find(full)?.groupValues?.getOrNull(1)?.let { status = it }
        }
        val meanScore =
            details.bayesian_rating?.toDoubleOrNull()?.let { (it * 10).toInt() } ?: media.meanScore

        val enriched = media.copy(status = status, meanScore = meanScore)
        totalChapters?.let { enriched.manga?.totalChapters = it }
        if (enriched.description.isNullOrBlank()) enriched.description = details.description
        details.year?.toIntOrNull()?.let { enriched.startDate = FuzzyDate(year = it) }
        details.genres?.mapNotNull { it.genre?.trim() }?.filter { it.isNotEmpty() }
            ?.takeIf { it.isNotEmpty() }?.let { genreList ->
                enriched.genres = ArrayList(genreList)
                // MangaUpdates carries no isAdult flag, so derive one from its own 18+ genre
                // markers. This is what gates progress updates behind the "Update Progress for
                // Hentai" setting — without it, adult MU series would always be tracked.
                if (genreList.any { it.equals("Hentai", true) || it.equals("Adult", true) })
                    enriched.isAdult = true
            }
        details.categories?.mapNotNull { it.category?.trim() }?.filter { it.isNotEmpty() }
            ?.takeIf { it.isNotEmpty() }?.let { enriched.tags = ArrayList(it) }
        details.associated?.mapNotNull { it.title?.trim() }?.filter { it.isNotEmpty() }
            ?.takeIf { it.isNotEmpty() }?.let { enriched.synonyms = ArrayList(it) }
        details.authors?.firstOrNull { !it.name.isNullOrBlank() }?.name?.let { name ->
            enriched.manga?.author = Author(0, name, null, "Author")
        }
        details.rank?.lists?.let { lists ->
            val followers = (lists.reading ?: 0) + (lists.wish ?: 0) + (lists.complete ?: 0) +
                    (lists.unfinished ?: 0) + (lists.custom ?: 0)
            if (followers > 0) enriched.favourites = followers
        }
        if (enriched.format.isNullOrBlank()) enriched.format = details.type
        // MangaUpdates has no country, but its type says as much; the reader goes by it to tell
        // a webtoon from paged manga, and translation to guess the script.
        if (enriched.countryOfOrigin == null) enriched.countryOfOrigin = muTypeCountry(details.type)
        return enriched
    }

    /**
     * Shows the "AniList counterpart found" popup once per resolved id. When the MangaUpdates series
     * is in the user's list, a third (neutral) button converts it: it's added to the AniList list
     * and removed from MangaUpdates in one step.
     */
    private fun suggestSwitchToAniList(anilistId: Int, fromMangaBaka: Boolean = false) {
        val currentAnilistId = model.getMedia().value?.id
        val isMuMedia = model.getMedia().value?.muSeriesId != null
        if (!isMuMedia || anilistId == currentAnilistId || lastSuggestedAniListId == anilistId) return
        if (lastSuggestedAniListId != null) {
            val previous = switchDialog
            if (!fromMangaBaka || switchFromMangaBaka || previous?.isShowing != true) return
            previous.dismiss()
        }
        lastSuggestedAniListId = anilistId
        switchFromMangaBaka = fromMangaBaka

        // The Convert button requires knowing the MU list membership, which can load after match
        // detection. Show the popup immediately with the neutral button hidden, then reveal it once
        // we confirm the series is in the user's list (either already known or after a lazy load).
        val dialog = materialDialog()
            .setTitle(getString(R.string.switch_to_anilist_title))
            .setMessage(getString(R.string.switch_to_anilist_message))
            .setPositiveButton(android.R.string.ok) { _, _ -> openAniListMedia(anilistId) }
            .setNegativeButton(android.R.string.cancel, null)
            .setNeutralButton(getString(R.string.convert_to_anilist)) { _, _ -> convertAndOpen(anilistId) }
            .create()
        dialog.setOnShowListener {
            val convertButton = dialog.getButton(AlertDialog.BUTTON_NEUTRAL)
            convertButton.visibility =
                if (::muMedia.isInitialized && muMedia.listId in 0..4) View.VISIBLE else View.GONE
            if (convertButton.visibility != View.VISIBLE) {
                lifecycleScope.launch {
                    ensureMuUserEntry()
                    if (dialog.isShowing && muMedia.listId in 0..4) {
                        convertButton.visibility = View.VISIBLE
                    }
                }
            }
        }
        switchDialog = dialog
        dialog.show()
    }

    /**
     * Loads this series' MangaUpdates list membership once, when it wasn't provided up front (e.g.
     * the media came from a search). The load is shared via a cached [Deferred] so the progress
     * display and the convert popup never fetch it twice.
     */
    private suspend fun ensureMuUserEntry() {
        if (!::muMedia.isInitialized || muMedia.listId >= 0) return
        val deferred = muUserEntryDeferred ?: lifecycleScope.async(Dispatchers.IO) {
            val userEntry = MangaUpdates.getAllUserLists().values.flatten()
                .find { it.id == muMedia.id } ?: return@async
            val updated = muMedia.copy(
                listId = userEntry.listId,
                userChapter = userEntry.userChapter,
                userVolume = userEntry.userVolume,
                // Only the list API reports when the series was added, and it's the start date that
                // converting and list sync push — so keep it rather than the null a search gave us.
                addedAt = userEntry.addedAt,
            )
            withContext(Dispatchers.Main) {
                muMedia = updated
                currentChapter = updated.userChapter
                model.getMedia().value?.let { m ->
                    m.userProgress = updated.userChapter
                    m.muListId = updated.listId
                    m.muAddedAt = updated.addedAt
                    model.setMedia(m)
                }
                progress()
            }
        }.also { muUserEntryDeferred = it }
        deferred.await()
    }

    /** Opens the AniList media, carrying over the extension source this page was opened with. */
    internal fun openAniListMedia(anilistId: Int) {
        applyExtensionLink(anilistId)
        startActivity(
            android.content.Intent(this, ani.dantotsu.media.MediaDetailsActivity::class.java)
                .putExtra("mediaId", anilistId)
        )
    }

    private fun convertAndOpen(anilistId: Int) {
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                convertMuToAnilist(
                    muSeriesId = muMedia.id,
                    muListId = muMedia.listId,
                    anilistId = anilistId,
                    chapter = muMedia.userChapter ?: currentChapter,
                    volume = muMedia.userVolume,
                    addedAt = muMedia.addedAt,
                )
            }
            if (ok) {
                snackString(getString(R.string.converted_to_anilist))
                Refresh.all()
                openAniListMedia(anilistId)
            } else {
                snackString(getString(R.string.list_update_failed))
            }
        }
    }

    /** Opt-in Discord presence for this page — see [BrowsingPresence]. */
    private val browsingPresence = BrowsingPresence(this)

    private fun launchMediaDetails(muMedia: MUMedia) {
        this.muMedia = muMedia
        extensionPkg = intent.getStringExtra(EXTRA_EXT_PKG)
        extensionLangIndex = intent.getIntExtra(EXTRA_EXT_LANG, 0)
        @Suppress("DEPRECATION")
        extensionSManga = intent.getSerializableExtra(EXTRA_EXT_MANGA) as? SManga
        @Suppress("DEPRECATION")
        extensionNovel =
            intent.getSerializableExtra(EXTRA_EXT_NOVEL) as? ani.dantotsu.parsers.ShowResponse
        // Theme is already applied in onCreate(), before postponeEnterTransition() — calling
        // setTheme() again here, after postponement already started, is redundant and (unlike
        // MediaDetailsActivity, which only ever applies its theme once) is the one remaining
        // difference from the AniList path.
        initActivity(this)

        // MangaUpdates details (series metadata, Comick/MangaBaka/AniList matching, list editing,
        // handoff) all need the network. Offline we skip them and render the downloaded basics.
        val offline = !isOnline(this) || PrefManager.getVal<Boolean>(PrefName.OfflineMode)

        binding = ActivityMediaBinding.inflate(layoutInflater)
        setContentView(binding.root)
        // Match the transition name to the exact list row that was tapped. RecyclerView rows all
        // carry the same static XML transitionName, so without this, every entry into this screen
        // would resolve to whichever same-named row the departing window's transition machinery
        // happens to find first (in practice, always the first list item) instead of the one
        // actually clicked.
        android.util.Log.d(
            "TransitionDebug",
            "MU setContentView done, extra transitionName=${intent.getStringExtra("transitionName")}, " +
                "coverTransitionNameBefore=${ViewCompat.getTransitionName(binding.mediaCoverImage)}, t=${System.currentTimeMillis()}"
        )
        useCoverTransition()
        intent.getStringExtra("transitionName")?.let {
            ViewCompat.setTransitionName(binding.mediaCoverImage, it)
        }
        android.util.Log.d(
            "TransitionDebug",
            "MU coverTransitionNameAfter=${ViewCompat.getTransitionName(binding.mediaCoverImage)}"
        )
        // Safety net: if insets never dispatch, don't hang the shared-element transition forever.
        binding.root.postDelayed({ maybeStartEnterTransition() }, 300)
        // Block interaction while a received handoff resolves and auto-opens the reader, showing
        // what's being opened so the user can see it's progressing rather than a blank spinner.
        if (intent.getBooleanExtra(HandoffNavigator.EXTRA_AUTO_START, false)) {
            val number = intent.getStringExtra(HandoffNavigator.EXTRA_NUMBER)
            HandoffLoadingOverlay.show(
                this,
                title = intent.getStringExtra(HandoffNavigator.EXTRA_TITLE),
                cover = intent.getStringExtra(HandoffNavigator.EXTRA_COVER),
                // Shown verbatim — the source already labels it (e.g. "Vol. 4 Ch. 20").
                subtitle = number,
                status = intent.getStringExtra(HandoffNavigator.EXTRA_SENDER)
                    ?.let { getString(R.string.handoff_loading_from, it) },
            )
        }

        screenWidth = resources.displayMetrics.widthPixels.toFloat()
        navBar = binding.mediaBottomBar

        // Capture the height actually used so the insets listener can apply corrections if
        // the real status bar height arrives later (e.g. cold-start directly into this activity).
        var appliedStatusBarHeight = statusBarHeight

        // Ensure the side rail is offset from system navigation insets and brought to front
        val rootViewForInsets = window.decorView.findViewById(android.R.id.content) as View
        ViewCompat.setOnApplyWindowInsetsListener(rootViewForInsets) { _, insets ->
            val statusInsets = insets.getInsets(WindowInsetsCompat.Type.statusBars())
            val realStatusBarHeight = statusInsets.top
            if (realStatusBarHeight > 0 && realStatusBarHeight != appliedStatusBarHeight) {
                val delta = realStatusBarHeight - appliedStatusBarHeight
                appliedStatusBarHeight = realStatusBarHeight
                statusBarHeight = realStatusBarHeight
                binding.fragmentExtensionsContainer.updatePadding(top = realStatusBarHeight)
                binding.mediaBanner.updateLayoutParams { height += delta }
                binding.mediaBannerNoKen.updateLayoutParams { height += delta }
                binding.mediaClose.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                    topMargin += delta
                }
                binding.incognito.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                    topMargin += delta
                }
                binding.quickSettings.root.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                    topMargin += delta
                }
                binding.mediaCollapsing.minimumHeight = realStatusBarHeight
            }
            val navInsets = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            navBar.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                rightMargin = 0
                if (!isLandscape) bottomMargin = 0
            }
            val navZ = 8f * resources.displayMetrics.density
            navBar.translationZ = navZ

            if (!isLandscape) {
                // Portrait: extend nav bar height and add bottom padding to cover system nav
                val baseDp = 72f
                val basePx = (baseDp * resources.displayMetrics.density).toInt()
                val extra = navInsets.bottom
                navBar.updateLayoutParams {
                    height = basePx + extra
                }
                navBar.setPadding(0, 0, 0, extra)
                if (extra > 0) {
                    // Nav bar covers the system inset; avoid showing spacer
                    binding.mediaBottomInset.updateLayoutParams<ViewGroup.LayoutParams> {
                        height = 0
                    }
                    binding.mediaBottomInset.visibility = View.GONE
                } else {
                    binding.mediaBottomInset.updateLayoutParams<ViewGroup.LayoutParams> {
                        height = navBarHeight
                    }
                    binding.mediaBottomInset.visibility = View.VISIBLE
                }
            } else {
                val wideDp = 56
                val widePx = (wideDp * resources.displayMetrics.density).toInt()
                navBar.updateLayoutParams {
                    width = widePx
                    height = ViewGroup.LayoutParams.MATCH_PARENT
                }
                navBar.setPadding(0, 0, 0, 0)
                binding.mediaBottomInset.updateLayoutParams<ViewGroup.LayoutParams> {
                    height = 0
                }
                binding.mediaBottomInset.visibility = View.GONE

                fun rotateTextIn(view: View) {
                    if (view is android.widget.TextView) {
                        view.rotation = -90f
                        view.pivotX = (view.width / 2).toFloat()
                        view.pivotY = (view.height / 2).toFloat()
                    } else if (view is ViewGroup) {
                        for (i in 0 until view.childCount) rotateTextIn(view.getChildAt(i))
                    }
                }
                for (i in 0 until navBar.childCount) {
                    rotateTextIn(navBar.getChildAt(i))
                }
            }
            // mediaBottomInset already handled above depending on extra inset; no-op here
            maybeStartEnterTransition()
            insets
        }
        useNovelReader = isNovelType(muMedia.format) || isNovelType(MUDetailsCache.get(muMedia.id)?.type)

        // Build a minimal Media object so MangaReadFragment can search for chapters.
        // We use the MU series ID (truncated to Int) as a synthetic Anilist-like ID.
        val media = Media(
            id = (muMedia.id and 0x7FFFFFFF).toInt(),
            name = muMedia.title,
            nameRomaji = muMedia.title ?: "",
            userPreferredName = muMedia.title ?: "",
            cover = muMedia.coverUrl,
            banner = muMedia.coverUrl,
            isAdult = false,
            manga = Manga(),
            format = if (useNovelReader) "NOVEL" else "MANGA",
            userProgress = muMedia.userChapter,
            userVolume = muMedia.userVolume,
            muSeriesId = muMedia.id,
            muListId = muMedia.listId,
        )
        // Add MU URL to external links so ComickInfoFragment can validate Comick entries by MU link
        val muUrl = muMedia.url ?: "https://www.mangaupdates.com/series/${muMedia.id.toString(36)}"
        media.externalLinks.add(arrayListOf(null, muUrl))
        // Link the extension to the MU synthetic ID so the reader can find the source immediately.
        applyExtensionLink(media.id)
        media.selected = model.loadSelected(media)
        model.setMedia(media)

        // Continue on another device (MangaUpdates media, opened via the MU series link).
        binding.mediaHandoff.isVisible = !offline
        binding.mediaHandoff.setOnClickListener {
            lifecycleScope.launch {
                // Attach the matched extension entry (if the read tab has loaded one) so the
                // receiver loads the chapter list directly instead of re-searching.
                val sourceMedia = withContext(Dispatchers.IO) {
                    runCatching {
                        model.mangaReadSources?.get(media.selected?.sourceIndex ?: 0)
                            ?.loadSavedShowResponse(media.id)
                    }.getOrNull()
                }
                HandoffBottomSheet.send(
                    HandoffPayload(
                        mediaId = media.id,
                        isMAL = false,
                        isAnime = false,
                        mediaType = "MANGA",
                        title = muMedia.title,
                        // muMedia.coverUrl is often null on entry; the cover is fetched async into
                        // media.cover (that's what the details page shows), so prefer it.
                        cover = media.cover ?: muMedia.coverUrl,
                        sourceName = model.loadSelectedSourceName(media.id),
                        muSeriesId = muMedia.id,
                        sourceMedia = HandoffPayload.encodeShowResponse(sourceMedia),
                    )
                ).show(supportFragmentManager, "handoff")
            }
        }

        // Fetch full MU series data in background for the info tab
        val bannerAnimations: Boolean = PrefManager.getVal(PrefName.BannerAnimations)
        val banner = if (bannerAnimations) binding.mediaBanner else binding.mediaBannerNoKen
        if (!offline) lifecycleScope.launch(Dispatchers.IO) {
            val details = MangaUpdates.getSeriesDetails(muMedia.id) ?: return@launch
            model.mangaUpdatesSeries.postValue(details)

            // Enrich the Media with the series metadata so it's persisted in the download's
            // media.json and shown offline (parity with AniList media).
            val enriched = applySeriesToMedia(media, details)

            val coverUrl = details.image?.url?.original ?: details.image?.url?.thumb
            val needNewCover = !coverUrl.isNullOrBlank() && muMedia.coverUrl == null
            val switchToNovel = isNovelType(details.type) && !useNovelReader

            withContext(Dispatchers.Main) {
                if (needNewCover) {
                    enriched.cover = coverUrl
                    enriched.banner = coverUrl
                }
                if (switchToNovel) {
                    useNovelReader = true
                    enriched.format = "NOVEL"
                    enriched.selected = model.loadSelected(enriched)
                }
                model.setMedia(enriched)
                if (needNewCover) {
                    binding.mediaCoverImage.loadImage(coverUrl)
                    blurImage(banner, coverUrl)
                }
                if (switchToNovel) {
                    val currentItem = binding.mediaViewPager.currentItem
                    binding.mediaViewPager.adapter =
                        pagerAdapter()
                    binding.mediaViewPager.setCurrentItem(currentItem, false)
                    panes.setUp(replace = true) { listFragment() }
                }
            }
        }

        // ViewPager bottom margin
        binding.mediaViewPager.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            bottomMargin = navBarHeight
        }
        val oldMargin = binding.mediaViewPager.marginBottom
        val showBottomInset =
            resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        AndroidBug5497Workaround.assistActivity(this) {
            if (it) {
                binding.mediaViewPager.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                    bottomMargin = 0
                }
                navBar.visibility = View.GONE
            } else {
                binding.mediaViewPager.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                    bottomMargin = oldMargin
                }
                navBar.isVisible = !panes.twoPane
            }
        }

        navBar.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            // initActivity insets the whole screen from the sides.
            rightMargin = 0
            bottomMargin = 0
        }
        val rootInsetsNow = ViewCompat.getRootWindowInsets(rootViewForInsets)
        val bottomNow = rootInsetsNow?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
        if (showBottomInset) {
            if (bottomNow > 0) {
                binding.mediaBottomInset.updateLayoutParams<ViewGroup.LayoutParams> { height = 0 }
                binding.mediaBottomInset.visibility = View.GONE
            } else {
                binding.mediaBottomInset.updateLayoutParams<ViewGroup.LayoutParams> { height = navBarHeight }
                binding.mediaBottomInset.visibility = View.VISIBLE
            }
        } else {
            binding.mediaBottomInset.updateLayoutParams<ViewGroup.LayoutParams> { height = 0 }
            binding.mediaBottomInset.visibility = View.GONE
        }

        // System bar insets
        binding.mediaBanner.updateLayoutParams { height += statusBarHeight }
        binding.mediaBannerNoKen.updateLayoutParams { height += statusBarHeight }
        binding.mediaClose.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin += statusBarHeight }
        binding.incognito.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin += statusBarHeight }
        // This screen shares activity_media with the AniList one, so it inherits the quick-settings
        // chip and has to give it the same inset and stacking the close chip beside it gets.
        binding.quickSettings.root.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            topMargin += statusBarHeight
        }
        binding.quickSettings.bindQuickSettings(this)
        binding.mediaCollapsing.minimumHeight = statusBarHeight
        // Source preference fragments (opened from item_media_source) fill this container over the
        // whole activity, so it has to clear the status bar itself.
        binding.fragmentExtensionsContainer.updatePadding(top = statusBarHeight)

        mMaxScrollSize = binding.mediaAppBar.totalScrollRange
        binding.mediaAppBar.addOnOffsetChangedListener(this)

        // Banner
        if (bannerAnimations) {
            val adi = AccelerateDecelerateInterpolator()
            val generator = RandomTransitionGenerator(
                (10000 + 15000 * (PrefManager.getVal(PrefName.AnimationSpeed) as Float)).toLong(),
                adi
            )
            binding.mediaBanner.setTransitionGenerator(generator)
        }
        // muMedia.coverUrl is frequently null until the series details land (see the comment
        // below) — the list row falls back to MUDetailsCache to show a cover at all, so without
        // the same fallback here loadCoverImage(null) resolves synchronously and releases the
        // postponed transition before the first layout pass, collapsing the animation entirely.
        val resolvedCoverUrl = muMedia.coverUrl ?: MUDetailsCache.get(muMedia.id)?.coverUrl
        blurImage(banner, resolvedCoverUrl)
        // Gate the postponed transition on the cover actually having pixels: releasing it while
        // Glide is still mid-fetch (even a cache hit resolves on a later frame, never instantly)
        // animates an empty view, which reads as "the cover never flies in".
        binding.mediaCoverImage.loadCoverImage(resolvedCoverUrl) { maybeStartEnterTransition() }
        binding.mediaCoverImage.setOnLongClickListener {
            // Resolved at click time: the cover is often only filled in once the series details
            // come back and land in the shared Media.
            val cover = model.getMedia().value?.cover ?: muMedia.coverUrl
            ImageViewDialog.newInstance(
                this, getString(R.string.cover, muMedia.title ?: ""), cover
            )
        }

        // Title
        binding.mediaTitle.translationX = -screenWidth
        binding.mediaTitle.text = muMedia.title ?: ""
        browsingPresence.update(
            BrowsingPresence.Page(
                muMedia.title.orEmpty(),
                muMedia.coverUrl,
                PresenceSources.mangaUpdates(
                    muMedia.id,
                    PresenceSources.noun(false, muMedia.format?.contains("novel", ignoreCase = true) == true),
                ),
            )
        )
        binding.mediaTitleCollapse.text = muMedia.title ?: ""
        binding.mediaTitle.setOnLongClickListener {
            copyToClipboard(muMedia.title ?: "")
            true
        }
        binding.mediaTitleCollapse.setOnLongClickListener {
            copyToClipboard(muMedia.title ?: "")
            true
        }
        binding.mediaStatus.text = ""

        // Progress state tracked locally so we can optimistically update UI
        currentChapter = muMedia.userChapter
        if (muMedia.listId != 2) loadKnownChapter() // Completed: nothing to chase, as for MALSync
        progress()

        // When muMedia came from a search result, user list data (listId/userChapter) is absent.
        // Fetch it in the background and refresh the progress display when found.
        if (muMedia.listId < 0 && !offline) {
            lifecycleScope.launch { ensureMuUserEntry() }
        }
        // Editing the MangaUpdates list entry needs the network.
        binding.mediaAddToList.visibility = if (offline) View.GONE else View.VISIBLE

        binding.mediaAddToList.setOnClickListener {
            if (supportFragmentManager.findFragmentByTag("muListEditor") == null) {
                // Use the latest values from model.getMedia() if available
                val currentMedia = model.getMedia().value
                val updatedMuMedia = if (currentMedia != null && currentMedia.muSeriesId == muMedia.id) {
                    muMedia.copy(
                        listId = currentMedia.muListId ?: muMedia.listId,
                        userChapter = currentMedia.userProgress ?: muMedia.userChapter
                    )
                } else muMedia
                MUListEditorFragment.newInstance(updatedMuMedia).show(supportFragmentManager, "muListEditor")
            }
        }
        binding.mediaAddToList.setOnLongClickListener {
            val mediaId = (muMedia.id and 0x7FFFFFFF).toInt()
            PrefManager.setCustomVal("${mediaId}_progressDialog", true)
            snackString(getString(R.string.auto_update_reset))
            true
        }

        // Hide other Anilist-specific UI elements
        binding.mediaFav.visibility = View.GONE
        binding.incognito.visibility = View.GONE
        binding.commentBox.commentInputLayout.visibility = View.GONE
        binding.mediaLanguageButton.visibility = View.GONE
        // Shown again by [progress] if MALSync turns out to have a source for this series.
        binding.mediaUnreadSource?.visibility = View.GONE

        binding.mediaAniList?.visibility = View.GONE

        if (!offline) fetchMalSyncProgress()

        val initialTitleCandidates = collectQuickSearchTitles().ifEmpty {
            listOfNotNull(muMedia.title).filter { it.isNotBlank() }
        }
        if (!offline) lifecycleScope.launch(Dispatchers.IO) {
            try {
                // Prefer MangaBaka's cross-source mapping (MU slug -> series -> AniList id); it's far
                // more reliable than Comick's title matching. Fall back to Comick when MangaBaka has
                // no matching series or no AniList link.
                val mangaBakaAniListId =
                    ani.dantotsu.connections.mangabaka.MangaBakaApi.getAnilistIdFromMangaUpdates(muMedia.id)
                if (mangaBakaAniListId != null) {
                    withContext(Dispatchers.Main) {
                        updateAniListButtonState(mangaBakaAniListId)
                        suggestSwitchToAniList(mangaBakaAniListId, fromMangaBaka = true)
                    }
                    return@launch
                }

                val slug = ComickApi.searchAndMatchComicByMuId(initialTitleCandidates, muMedia.id)
                val comickData = slug?.let { ComickApi.getComicDetails(it) }
                val comickComic = comickData?.comic
                val anilistId = comickComic?.links?.al?.toIntOrNull()
                withContext(Dispatchers.Main) {
                    detectedComickComic = comickComic
                    offerComickChapter(comickComic)
                    updateAniListButtonState(anilistId)
                    if (anilistId != null) suggestSwitchToAniList(anilistId)
                }
            } catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    updateAniListButtonState(null)
                }
            }
        }

        // Share button — shows a dialog with available links (MangaUpdates, Comick)
        binding.mediaShare.setOnClickListener {
            showShareDialog(
                muMedia.title ?: "",
                mediaShareLinks(
                    order = InfoTabContext.forMangaUpdates(useNovelReader),
                    isAnime = false,
                    aniListId = detectedAniListId,
                    malId = model.getMedia().value?.idMAL ?: model.muMalId.value,
                    comickSlug = model.comickSlug.value,
                    mangaUpdatesUrl = muMedia.url ?: "https://www.mangaupdates.com/series/${muMedia.id.toString(36)}",
                    mangaBakaId = model.mangaBakaId.value
                )
            )
        }

        binding.mediaClose.setOnClickListener { onBackPressedDispatcher.onBackPressed() }

        // ViewPager
        val viewPager = binding.mediaViewPager
        viewPager.isUserInputEnabled = false
        viewPager.useSharedAxisTransitions()
        viewPager.adapter = pagerAdapter()
        panes.setUp { listFragment() }

        // Bottom tab bar: Info + Read
        val infoTab = navBar.createTab(R.drawable.ic_round_info_24, R.string.info, R.id.info)
        val readTab = navBar.createTab(
            if (useNovelReader) R.drawable.ic_round_book_24 else R.drawable.ic_round_import_contacts_24,
            R.string.read,
            R.id.read
        )
        navBar.addTab(infoTab)
        // Two panes keep the list on screen, which leaves Info alone: no bar for one tab.
        if (panes.twoPane) {
            navBar.isVisible = false
            binding.mediaViewPagerContainer.updatePadding(bottom = 0)
        } else {
            navBar.addTab(readTab)
        }
        navBar.selectTabAt(selected)
        navBar.setOnTabSelectListener(object : AnimatedBottomBar.OnTabSelectListener {
            override fun onTabSelected(
                lastIndex: Int,
                lastTab: AnimatedBottomBar.Tab?,
                newIndex: Int,
                newTab: AnimatedBottomBar.Tab
            ) {
                selected = newIndex
                viewPager.setCurrentItem(selected, false)
            }
        })

        // Observe Refresh.all() so that reader progress updates refresh the progress button
        val live = Refresh.activity.getOrPut(this.hashCode()) { MutableLiveData(false) }
        live.observe(this) { shouldRefresh ->
            if (shouldRefresh) {
                // Pick up the updated userProgress and muListId written by UpdateProgress.kt
                // or by MUListEditorFragment via model.setMedia()
                val currentMedia = model.getMedia().value
                if (currentMedia != null) {
                    currentMedia.userProgress?.let { currentChapter = it }
                    currentMedia.muListId?.let { this@MUMediaDetailsActivity.muMedia = muMedia.copy(listId = it) }
                    // Re-post so MangaReadFragment (which observes getMedia) re-renders
                    model.setMedia(currentMedia)
                }
                progress()
                live.postValue(false)
            }
        }

        // Observe Comick slug changes and suggest switching to AniList media if the Comick
        // entry contains an AniList link and the current media is a MangaUpdates entry.
        val model: MediaDetailsViewModel by viewModels()
        model.comickSlug.observe(this) { slug ->
            if (slug.isNullOrBlank()) return@observe
            // Avoid duplicate suggestions for the same AniList ID
            lifecycleScope.launch {
                try {
                    val comickData = withContext(Dispatchers.IO) { ComickApi.getComicDetails(slug) }
                    detectedComickComic = comickData?.comic
                    offerComickChapter(comickData?.comic)
                    val anilistId = comickData?.comic?.links?.al?.toIntOrNull()
                    if (detectedAniListId == null) {
                        updateAniListButtonState(anilistId)
                    }
                    if (anilistId != null) suggestSwitchToAniList(anilistId)
                } catch (_: Exception) {
                    // ignore errors silently
                }
            }
        }
    }

    override fun onDestroy() {
        Refresh.activity.remove(this.hashCode())
        super.onDestroy()
    }

    override fun onStop() {
        super.onStop()
        // The reader launched on top (or the user left): drop the handoff block.
        HandoffLoadingOverlay.hide(this)
    }

    override fun onResume() {
        super.onResume()
        if (::navBar.isInitialized) navBar.selectTabAt(selected)

        // Re-apply activity-level UI settings and insets
        initActivity(this)
        val rootView = window.decorView.findViewById(android.R.id.content) as View
        ViewCompat.requestApplyInsets(rootView)

        val windowInsets = ViewCompat.getRootWindowInsets(rootView)
        val navInsets = windowInsets?.getInsets(WindowInsetsCompat.Type.navigationBars())
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        if (::navBar.isInitialized) {
            navBar.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                rightMargin = 0
                if (!isLandscape) bottomMargin = 0
            }
        }

        val showBottomInset = resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        val bottomNow = navInsets?.bottom ?: 0
        if (showBottomInset) {
            if (bottomNow > 0) {
                // navBar already extends into the system inset; don't display extra spacer
                binding.mediaBottomInset.updateLayoutParams<ViewGroup.LayoutParams> {
                    height = 0
                }
                binding.mediaBottomInset.visibility = View.GONE
            } else {
                binding.mediaBottomInset.updateLayoutParams<ViewGroup.LayoutParams> {
                    height = navBarHeight
                }
                binding.mediaBottomInset.visibility = View.VISIBLE
            }
            binding.mediaViewPager.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                bottomMargin = navBarHeight
            }
        } else {
            binding.mediaBottomInset.updateLayoutParams<ViewGroup.LayoutParams> {
                height = 0
            }
            binding.mediaBottomInset.visibility = View.GONE
            binding.mediaViewPager.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                bottomMargin = 0
            }
        }

        if (!PrefManager.getVal<Boolean>(PrefName.ShowSystemBarsUI)) this.hideSystemBars() else this.showSystemBars()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            val rootView = window.decorView.findViewById(android.R.id.content) as View
            ViewCompat.requestApplyInsets(rootView)
            if (!PrefManager.getVal<Boolean>(PrefName.ShowSystemBarsUI)) this.hideSystemBars() else this.showSystemBars()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val params = navBar.layoutParams as ViewGroup.MarginLayoutParams
        val showBottomInset = newConfig.orientation != Configuration.ORIENTATION_LANDSCAPE
        val rootViewForInsets = window.decorView.findViewById(android.R.id.content) as View
        params.updateMargins(right = 0, bottom = 0)
        val rootInsetsNow = ViewCompat.getRootWindowInsets(rootViewForInsets)
        val bottomNow = rootInsetsNow?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
        if (showBottomInset) {
            if (bottomNow > 0) {
                binding.mediaBottomInset.updateLayoutParams<ViewGroup.LayoutParams> { height = 0 }
                binding.mediaBottomInset.visibility = View.GONE
            } else {
                binding.mediaBottomInset.updateLayoutParams<ViewGroup.LayoutParams> { height = navBarHeight }
                binding.mediaBottomInset.visibility = View.VISIBLE
            }
        } else {
            binding.mediaBottomInset.updateLayoutParams<ViewGroup.LayoutParams> { height = 0 }
            binding.mediaBottomInset.visibility = View.GONE
        }
    }

    // Same pages as [MediaDetailsActivity], without Comments.
    private val panes by lazy { MediaPanes(this, binding) }
    private val pageWindows by lazy { panes.pageWindows(listOf(MediaWindow.INFO, MediaWindow.LIST)) }

    private fun listFragment(): Fragment = if (useNovelReader) NovelReadFragment() else MangaReadFragment()

    private fun pagerAdapter() = MediaPagerAdapter(this, pageWindows) {
        if (it == MediaWindow.LIST) listFragment() else MUMediaInfoContainerFragment()
    }

    // Collapsing toolbar state
    private var isCollapsed = false
    private val percent = 45
    private var mMaxScrollSize = 0
    private var screenWidth: Float = 0f

    override fun onOffsetChanged(appBar: AppBarLayout, i: Int) {
        if (mMaxScrollSize == 0) mMaxScrollSize = appBar.totalScrollRange
        val percentage = abs(i) * 100 / mMaxScrollSize

        binding.mediaCover.visibility =
            if (binding.mediaCover.scaleX == 0f) View.GONE else View.VISIBLE
        val duration = (200 * (PrefManager.getVal(PrefName.AnimationSpeed) as Float)).toLong()

        if (percentage >= percent && !isCollapsed) {
            isCollapsed = true
            ObjectAnimator.ofFloat(binding.mediaTitle, "translationX", 0f).setDuration(duration).start()
            ObjectAnimator.ofFloat(binding.mediaAccessContainer, "translationX", screenWidth).setDuration(duration).start()
            ObjectAnimator.ofFloat(binding.mediaCover, "translationX", screenWidth).setDuration(duration).start()
            ObjectAnimator.ofFloat(binding.mediaCollapseContainer, "translationX", screenWidth).setDuration(duration).start()
            binding.mediaBanner.pause()
        }
        if (percentage <= percent && isCollapsed) {
            isCollapsed = false
            ObjectAnimator.ofFloat(binding.mediaTitle, "translationX", -screenWidth).setDuration(duration).start()
            ObjectAnimator.ofFloat(binding.mediaAccessContainer, "translationX", 0f).setDuration(duration).start()
            ObjectAnimator.ofFloat(binding.mediaCover, "translationX", 0f).setDuration(duration).start()
            ObjectAnimator.ofFloat(binding.mediaCollapseContainer, "translationX", 0f).setDuration(duration).start()
            if (PrefManager.getVal(PrefName.BannerAnimations)) binding.mediaBanner.resume()
        }
        if (percentage == 1 && model.scrolledToTop.value != false) model.scrolledToTop.postValue(false)
        if (percentage == 0 && model.scrolledToTop.value != true) model.scrolledToTop.postValue(true)
    }
}
