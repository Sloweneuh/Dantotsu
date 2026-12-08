package ani.dantotsu.parsers

import ani.dantotsu.R
import eu.kanade.tachiyomi.animesource.AnimeSource
import eu.kanade.tachiyomi.animesource.model.FetchType
import android.content.Context
import ani.dantotsu.FileUrl
import ani.dantotsu.currContext
import ani.dantotsu.media.MediaNameAdapter
import ani.dantotsu.media.manga.ImageData
import ani.dantotsu.others.AniSkip
import ani.dantotsu.media.manga.MangaCache
import ani.dantotsu.snackString
import ani.dantotsu.util.Logger
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.ConfigurableAnimeSource
import eu.kanade.tachiyomi.animesource.model.AnimesPage
import eu.kanade.tachiyomi.animesource.model.Hoster
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.Track
import eu.kanade.tachiyomi.animesource.model.Video
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import eu.kanade.tachiyomi.extension.anime.model.AnimeExtension
import eu.kanade.tachiyomi.extension.manga.model.MangaExtension
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.interceptor.CloudflareBypassException
import eu.kanade.tachiyomi.source.anime.getPreferenceKey
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.util.lang.awaitSingle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Headers.Companion.toHeaders
import okhttp3.Request
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.UnsupportedEncodingException
import java.net.MalformedURLException
import java.net.URL
import java.net.URLDecoder

/** How many season-listing series one search expands, and how deep their seasons go. */
private const val MAX_EXPANDED_SERIES = 4
private const val MAX_SEASON_DEPTH = 2

class DynamicAnimeParser(extension: AnimeExtension.Installed) : AnimeParser() {
    val extension: AnimeExtension.Installed
    var sourceLanguage = 0

    init {
        this.extension = extension
    }

    override val name = extension.name
    override val saveName = extension.name
    override val hostUrl =
        extension.sources.firstOrNull()?.let {
            (it as? AnimeHttpSource)?.baseUrl ?: it.name
        } ?: extension.name
    override val isNSFW = extension.isNsfw
    override val icon = extension.icon

    override var selectDub: Boolean
        get() = getDub()
        set(value) {
            setDub(value)
        }

    private fun getDub(): Boolean {
        if (extension.sources.isEmpty()) return false
        if (sourceLanguage >= extension.sources.size) {
            sourceLanguage = extension.sources.size - 1
        }
        if (sourceLanguage < 0) return false
        val configurableSource = extension.sources[sourceLanguage] as? ConfigurableAnimeSource
            ?: return false
        currContext()?.let { context ->
            val sharedPreferences =
                context.getSharedPreferences(
                    configurableSource.getPreferenceKey(),
                    Context.MODE_PRIVATE
                )
            sharedPreferences.all.filterValues { MediaNameAdapter.getSubDub(it.toString()) != MediaNameAdapter.SubDubType.NULL }
                .forEach { value ->
                    return when (MediaNameAdapter.getSubDub(value.value.toString())) {
                        MediaNameAdapter.SubDubType.SUB -> false
                        MediaNameAdapter.SubDubType.DUB -> true
                        MediaNameAdapter.SubDubType.NULL -> false
                    }
                }
        }
        return false
    }

    private fun setDub(setDub: Boolean) {
        if (extension.sources.isEmpty()) return
        if (sourceLanguage >= extension.sources.size) {
            sourceLanguage = extension.sources.size - 1
        }
        if (sourceLanguage < 0) return
        val configurableSource = extension.sources[sourceLanguage] as? ConfigurableAnimeSource
            ?: return
        val type = when (setDub) {
            true -> MediaNameAdapter.SubDubType.DUB
            false -> MediaNameAdapter.SubDubType.SUB
        }
        currContext()?.let { context ->
            val sharedPreferences =
                context.getSharedPreferences(
                    configurableSource.getPreferenceKey(),
                    Context.MODE_PRIVATE
                )
            sharedPreferences.all.filterValues { MediaNameAdapter.getSubDub(it.toString()) != MediaNameAdapter.SubDubType.NULL }
                .forEach { value ->
                    val setValue = MediaNameAdapter.setSubDub(value.value.toString(), type)
                    if (setValue != null) {
                        sharedPreferences.edit().putString(value.key, setValue).apply()
                    }
                }
        }
    }

    override fun isDubAvailableSeparately(sourceLang: Int?): Boolean {
        if (extension.sources.isEmpty()) return false
        val lang = sourceLang ?: sourceLanguage
        if (lang !in extension.sources.indices) return false
        val configurableSource = extension.sources[lang] as? ConfigurableAnimeSource
            ?: return false
        currContext()?.let { context ->
            Logger.log("isDubAvailableSeparately: ${configurableSource.getPreferenceKey()}")
            val sharedPreferences =
                context.getSharedPreferences(
                    configurableSource.getPreferenceKey(),
                    Context.MODE_PRIVATE
                )
            sharedPreferences.all.filterValues {
                MediaNameAdapter.setSubDub(
                    it.toString(),
                    MediaNameAdapter.SubDubType.NULL
                ) != null
            }
                .forEach { _ -> return true }
        }
        return false
    }

    override suspend fun loadEpisodes(
        animeLink: String,
        extra: Map<String, String>?,
        sAnime: SAnime
    ): List<Episode> {
        if (extension.sources.isEmpty()) return emptyList()
        val source = try {
            extension.sources[sourceLanguage]
        } catch (e: Exception) {
            sourceLanguage = 0
            extension.sources[sourceLanguage]
        } as? AnimeHttpSource ?: (extension.sources[sourceLanguage] as? AnimeCatalogueSource
            ?: return emptyList())
        try {
            // A series that lists seasons has no episodes of its own. Search hands out its seasons
            // one by one (see expandSeasons), so this only meets a series picked some other way —
            // a match saved before seasons existed: take its first season rather than nothing.
            val episodeSource = if (sAnime.fetch_type == FetchType.Seasons) {
                leafSeasons(source, sAnime).firstOrNull()?.second ?: return emptyList()
            } else sAnime
            // The combined call: lib-17 sources may answer only this one. Older sources get
            // a default that calls getEpisodeList.
            val res = source.getAnimeEpisodeUpdate(episodeSource, emptyList(), false, true).episodes
            if (res.isEmpty()) return emptyList()

            val sortedEpisodes = if (res[0].episode_number == -1f) {
                // Find the number in the string and sort by that number
                val sortedByStringNumber = res.sortedBy {
                    val matchResult = MediaNameAdapter.findEpisodeNumber(it.name)
                    val number = matchResult ?: Float.MAX_VALUE
                    it.episode_number = number  // Store the found number in episode_number
                    number
                }

                // If there is no number, reverse the order and give them an incrementing number
                var incrementingNumber = 1f
                sortedByStringNumber.map {
                    if (it.episode_number == Float.MAX_VALUE) {
                        it.episode_number =
                            incrementingNumber++  // Update episode_number with the incrementing number
                    }
                    it
                }
            } else if (episodesAreIncrementing(res)) {
                res.sortedBy { it.episode_number }
            } else {
                var episodeCounter = 1f
                // Group by season, sort within each season, and then renumber while keeping episode number 0 as is
                val seasonGroups =
                    res.groupBy { MediaNameAdapter.findSeasonNumber(it.name) ?: 0 }
                seasonGroups.keys.sortedBy { it }
                    .flatMap { season ->
                        seasonGroups[season]?.sortedBy { it.episode_number }?.map { episode ->
                            if (episode.episode_number != 0f) { // Skip renumbering for episode number 0
                                val potentialNumber =
                                    MediaNameAdapter.findEpisodeNumber(episode.name)
                                if (potentialNumber != null) {
                                    episode.episode_number = potentialNumber
                                } else {
                                    episode.episode_number = episodeCounter
                                }
                                episodeCounter++
                            }
                            episode
                        } ?: emptyList()
                    }
            }
            return sortedEpisodes.map { sEpisodeToEpisode(it) }
        } catch (e: Throwable) {
            Logger.log("Exception: $e")
        }
        return emptyList()
    }

    private fun episodesAreIncrementing(episodes: List<SEpisode>): Boolean {
        val sortedEpisodes = episodes.sortedBy { it.episode_number }
        val takenNumbers = mutableListOf<Float>()
        sortedEpisodes.forEach {
            if (it.episode_number !in takenNumbers) {
                takenNumbers.add(it.episode_number)
            } else {
                return false
            }
        }
        return true
    }

    override suspend fun loadVideoServers(
        episodeLink: String,
        extra: Map<String, String>?,
        sEpisode: SEpisode
    ): List<VideoServer> {
        if (extension.sources.isEmpty()) return emptyList()
        val source = try {
            extension.sources[sourceLanguage]
        } catch (e: Exception) {
            sourceLanguage = 0
            extension.sources[sourceLanguage]
        } as? AnimeHttpSource ?: (extension.sources[sourceLanguage] as? AnimeCatalogueSource
            ?: return emptyList())

        return try {
            val httpSource = source as AnimeHttpSource
            // Try the new hoster API (extensions-lib v16+) first. The base API throws
            // IllegalStateException("Not used") when an extension hasn't implemented it,
            // which we treat as a signal to fall back to the legacy getVideoList path.
            // Reflection on declaredMethods alone misses overrides provided by intermediate
            // base classes (e.g. AnimeStream / DooPlay templates).
            val hosters: List<Hoster>? = try {
                httpSource.sortHosterList(httpSource.getHosterList(sEpisode))
            } catch (e: IllegalStateException) {
                null
            }
            if (!hosters.isNullOrEmpty()) {
                val (deferred, eager) = hosters.partition { it.videoList == null && it.lazy }
                // The extension flagged these as expensive to resolve. Defer them to
                // VideoServerPassthrough.extract(), which loadByVideoServers() runs
                // concurrently across every server.
                val lazyServers = deferred.map { hoster ->
                    VideoServer(
                        name = hoster.hosterName,
                        embed = FileUrl(""),
                        hoster = hoster,
                    )
                }
                // The rest resolve side by side too: each is its own round of requests to the
                // site (several seconds apiece for some sources), which one after another kept
                // the server sheet waiting on their sum. awaitAll keeps the source's order.
                // Prefer videos the hoster already carries (extensions like AnimePahe fill
                // Hoster.videoList in hosterListParse); only call getVideoList(hoster) when null.
                val eagerVideos = coroutineScope {
                    eager.map { hoster ->
                        async(Dispatchers.IO) {
                            val videos = hoster.videoList ?: httpSource.getVideoListWithRetry(hoster)
                            httpSource.labelAndSortHosterVideos(hoster, videos)
                        }
                    }.awaitAll().flatten()
                }
                // `Video.preferred` is the extension's explicit "play this one" marker. Stable
                // partition so it lands first without otherwise disturbing the order above; a
                // no-op for the extensions that never set it. Only the eagerly-resolved videos
                // take part: lazy hosters resolve independently and later, in extract(), so
                // there's no combined list left to reorder against by then.
                (eagerVideos.preferredFirst().map { videoToVideoServer(it) }) + lazyServers
            } else {
                val allVideos = httpSource.getVideoList(sEpisode)
                allVideos.preferredFirst().map { videoToVideoServer(it) }
            }
        } catch (e: Throwable) {
            Logger.log("Exception occurred: ${e.message}")
            emptyList()
        }
    }


    override suspend fun getVideoExtractor(server: VideoServer): VideoExtractor {
        val httpSource = extension.sources.getOrNull(sourceLanguage) as? AnimeHttpSource
        return VideoServerPassthrough(server, httpSource)
    }

    override suspend fun search(query: String): List<ShowResponse> {
        if (extension.sources.isEmpty()) return emptyList()
        val source = try {
            extension.sources[sourceLanguage]
        } catch (e: Exception) {
            sourceLanguage = 0
            extension.sources[sourceLanguage]
        } as? AnimeHttpSource ?: (extension.sources[sourceLanguage] as? AnimeCatalogueSource
            ?: return emptyList())
        return try {
            val res = source.getSearchAnime(1, query, source.getFilterList())
            Logger.log("query: $query")
            expandSeasons(source, convertAnimesPageToShowResponse(res))
        } catch (e: CloudflareBypassException) {
            Logger.log("Exception in search: $e")
            Logger.log(e)
            withContext(Dispatchers.Main) {
                snackString(R.string.failed_bypass_cloudflare)
            }
            emptyList()
        } catch (e: Throwable) {
            Logger.log("General exception in search: $e")
            Logger.log(e)
            emptyList()
        }
    }


    /**
     * Extensions-lib 16 lets a series list seasons — each an [SAnime] with its own episodes —
     * instead of episodes. An AniList entry is normally one season, so search hands out the
     * seasons as results of their own ("Frieren – Season 2"): the matcher, which already reads
     * season numbers out of titles, then pairs each entry with its season, and "Wrong title?"
     * offers them like any other result. Only the first few such series are expanded, since each
     * costs a request.
     */
    private suspend fun expandSeasons(source: AnimeSource, results: List<ShowResponse>): List<ShowResponse> {
        var expanded = 0
        return results.flatMap { result ->
            val series = result.sAnime
            if (series == null || series.fetch_type != FetchType.Seasons || expanded >= MAX_EXPANDED_SERIES) {
                return@flatMap listOf(result)
            }
            expanded++
            val seasons = try {
                leafSeasons(source, series)
            } catch (e: Throwable) {
                Logger.log("Seasons of ${series.title} failed: $e")
                emptyList()
            }
            seasons.ifEmpty { return@flatMap listOf(result) }.map { (name, season) ->
                ShowResponse(
                    name = name,
                    link = season.url,
                    // The series' cover, headers and all, for a season without one of its own.
                    coverUrl = season.thumbnail_url?.let { FileUrl(it) } ?: result.coverUrl,
                    sAnime = season,
                )
            }
        }
    }

    /**
     * The seasons under [anime], named for matching — "Show – Season 2", the show's name only added
     * when the season's doesn't already carry it — and descended into when a season lists seasons
     * of its own (bounded, in case a source loops).
     */
    private suspend fun leafSeasons(
        source: AnimeSource,
        anime: SAnime,
        name: String = anime.title,
        depth: Int = 0,
    ): List<Pair<String, SAnime>> {
        if (anime.fetch_type != FetchType.Seasons || depth > MAX_SEASON_DEPTH) return listOf(name to anime)
        val seasons = source.getAnimeSeasonUpdate(anime, emptyList(), false, true).seasons
        return seasons.flatMap { season ->
            val label = when {
                season.title.contains(name, ignoreCase = true) -> season.title
                season.title.isNotBlank() -> "$name – ${season.title}"
                season.season_number >= 0 -> "$name – Season ${season.season_number.toInt()}"
                else -> name
            }
            leafSeasons(source, season, label, depth + 1)
        }
    }

    private fun convertAnimesPageToShowResponse(animesPage: AnimesPage): List<ShowResponse> {
        return animesPage.animes.map { sAnime ->
            // Extract required fields from sAnime
            val name = sAnime.title
            val link = sAnime.url
            val coverUrl = sAnime.thumbnail_url ?: ""

            // Create a new ShowResponse
            ShowResponse(name, link, coverUrl, sAnime)
        }
    }

    private fun sEpisodeToEpisode(sEpisode: SEpisode): Episode {
        //if the float episode number is a whole number, convert it to an int
        val episodeNumberInt =
            if (sEpisode.episode_number % 1 == 0f) {
                sEpisode.episode_number.toInt()
            } else {
                sEpisode.episode_number
            }
        return Episode(
            if (episodeNumberInt.toInt() != -1) {
                if (sEpisode.episode_number % 1 == 0f) {
                    episodeNumberInt.toInt().toString()
                } else {
                    sEpisode.episode_number.toString()
                }
            } else {
                sEpisode.name
            },
            sEpisode.url,
            sEpisode.name,
            sEpisode.preview_url?.let { FileUrl(it) },
            sEpisode.summary,
            sEpisode.fillermark,
            null,
            sEpisode
        )
    }

    private fun videoToVideoServer(video: Video): VideoServer {
        return VideoServer(
            video.quality,
            video.url,
            null,
            video
        )
    }
}

/**
 * Labels a hoster's videos with its name and applies the source's own [AnimeHttpSource.sortVideos]
 * preference. Shared by the eager path in [DynamicAnimeParser.loadVideoServers] and the deferred
 * one in [VideoServerPassthrough] for lazy hosters, so both order a hoster's own videos the same way.
 */
private fun AnimeHttpSource.labelAndSortHosterVideos(hoster: Hoster, videos: List<Video>): List<Video> =
    sortVideos(videos).map { it.copy(videoTitle = "${hoster.hosterName} - ${it.videoTitle}") }

/**
 * Calls getVideoList(hoster), retrying once if the attempt throws or comes back empty.
 * Hoster resolution can depend on a fragile bypass step (e.g. AnimePahe's Cloudflare/Kwik
 * extraction), which tends to fail closed — an empty list, not an exception — often enough
 * that a single retry meaningfully improves how consistently a hoster's videos show up.
 * IllegalStateException means the hoster genuinely isn't implemented, so it skips the retry.
 */
private suspend fun AnimeHttpSource.getVideoListWithRetry(hoster: Hoster): List<Video> {
    repeat(2) { attempt ->
        val videos = try {
            getVideoList(hoster)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IllegalStateException) {
            // The extension implements neither getVideoList(Hoster) nor videoListParse for
            // this hoster — retrying changes nothing.
            Logger.log("no video resolver for hoster '${hoster.hosterName}'")
            return emptyList()
        } catch (e: Throwable) {
            Logger.log("getVideoList failed for hoster '${hoster.hosterName}' (attempt ${attempt + 1}): ${e.message}")
            emptyList()
        }
        if (videos.isNotEmpty()) return videos
    }
    return emptyList()
}

/** Stable-partitions [Video.preferred] entries to the front; a no-op when none are set. */
private fun List<Video>.preferredFirst(): List<Video> =
    if (any { it.preferred }) filter { it.preferred } + filterNot { it.preferred } else this

class DynamicMangaParser(extension: MangaExtension.Installed) : MangaParser() {
    private val mangaCache = Injekt.get<MangaCache>()
    val extension: MangaExtension.Installed
    var sourceLanguage = 0

    init {
        this.extension = extension
    }

    override val name = extension.name
    override val saveName = extension.name
    override val hostUrl =
        (extension.sources.first() as? HttpSource)?.baseUrl ?: extension.sources.first().name
    override val isNSFW = extension.isNsfw
    override val icon = extension.icon

    override suspend fun loadChapters(
        mangaLink: String,
        extra: Map<String, String>?,
        sManga: SManga
    ): List<MangaChapter> {
        val source = try {
            extension.sources[sourceLanguage]
        } catch (e: Exception) {
            sourceLanguage = 0
            extension.sources[sourceLanguage]
        } as? HttpSource ?: return emptyList()

        return try {
            // Chapters only — details are already known here, so the source is told not to spend a
            // request on them. Sources on lib 1.6 implement nothing but this combined call.
            val res = source.getMangaUpdate(sManga, emptyList(), false, true).chapters
            val reversedRes = res.reversed()
            val chapterList = reversedRes.map { sChapterToMangaChapter(it) }
            chapterList
        } catch (e: Throwable) {
            Logger.log("loadChapters Exception: $e")
            emptyList()
        }
    }


    override suspend fun loadImages(chapterLink: String, sChapter: SChapter): List<MangaImage> {
        val source = try {
            extension.sources[sourceLanguage]
        } catch (e: Exception) {
            sourceLanguage = 0
            extension.sources[sourceLanguage]
        } as? HttpSource ?: return emptyList()
        val imageDataList: MutableList<ImageData> = mutableListOf()
        val ret = coroutineScope {
            try {
                Logger.log("source.name " + source.name)
                val res = source.getPageList(sChapter)
                val reIndexedPages =
                    res.mapIndexed { index, page -> Page(index, page.url, page.imageUrl, page.uri) }

                val deferreds = reIndexedPages.map { page ->
                    async(Dispatchers.IO) {
                        // Normalize cache key: prefer imageUrl, fallback to uri or page.url
                        val key = page.imageUrl ?: page.uri?.toString() ?: page.url ?: ""
                        Logger.log("MangaCache PUT: key='$key', chapter=${sChapter.url}, index=${page.index}")
                        mangaCache.put(key, ImageData(page, source))
                        imageDataList += ImageData(page, source)
                        Logger.log("put page: $key")
                        pageToMangaImage(page)
                    }
                }

                deferreds.awaitAll()

            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Logger.log("loadImages Exception: $e")
                snackString(ani.dantotsu.getAppString(R.string.failed_load_images, e.toString()))
                emptyList()
            }
        }
        return ret
    }

    suspend fun imageList(sChapter: SChapter): List<ImageData> {
        val source = try {
            extension.sources[sourceLanguage]
        } catch (e: Exception) {
            sourceLanguage = 0
            extension.sources[sourceLanguage]
        } as? HttpSource ?: return emptyList()

        return coroutineScope {
            try {
                Logger.log("source.name " + source.name)
                val res = source.getPageList(sChapter)
                val reIndexedPages =
                    res.mapIndexed { index, page -> Page(index, page.url, page.imageUrl, page.uri) }

                val semaphore = Semaphore(5)
                val deferreds = reIndexedPages.map { page ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            ImageData(page, source)
                        }
                    }
                }

                deferreds.awaitAll()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Logger.log("loadImages Exception: $e")
                snackString(ani.dantotsu.getAppString(R.string.failed_load_images, e.toString()))
                emptyList()
            }
        }
    }

    override suspend fun search(query: String): List<ShowResponse> {
        val source = try {
            extension.sources[sourceLanguage]
        } catch (e: Exception) {
            sourceLanguage = 0
            extension.sources[sourceLanguage]
        } as? HttpSource ?: return emptyList()

        return try {
            // Suspend API — see CatalogueSource; lib 1.6 sources have no Observable implementation.
            val res = source.getSearchManga(1, query, source.getFilterList())
            Logger.log("res observable: $res")
            convertMangasPageToShowResponse(res)
        } catch (e: CloudflareBypassException) {
            Logger.log("Exception in search: $e")
            withContext(Dispatchers.Main) {
                snackString(R.string.failed_bypass_cloudflare)
            }
            emptyList()
        } catch (e: Throwable) {
            Logger.log("General exception in search: $e")
            emptyList()
        }
    }


    private fun convertMangasPageToShowResponse(mangasPage: MangasPage): List<ShowResponse> {
        return mangasPage.mangas.map { sManga ->
            // Extract required fields from sManga
            val name = sManga.title
            val link = sManga.url
            val coverUrl = sManga.thumbnail_url ?: ""

            // Create a new ShowResponse
            ShowResponse(name, link, coverUrl, sManga)
        }
    }

    private fun pageToMangaImage(page: Page): MangaImage {
        var headersMap = mapOf<String, String>()
        // Use imageUrl when available, otherwise fall back to page.url
        val resolvedUrl = page.imageUrl ?: page.url ?: ""

        resolvedUrl.takeIf { it.isNotEmpty() }?.let {
            val splitUrl = it.split("&")
            // Keep the full resolved URL as the FileUrl.url
            // Extract additional header-like key=value pairs if present after the first part
            headersMap = splitUrl.drop(1).mapNotNull { part ->
                val idx = part.indexOf("=")
                if (idx != -1) {
                    try {
                        val key = URLDecoder.decode(part.substring(0, idx), "UTF-8")
                        val value = URLDecoder.decode(part.substring(idx + 1), "UTF-8")
                        Pair(key, value)
                    } catch (e: UnsupportedEncodingException) {
                        null
                    }
                } else {
                    null
                }
            }.toMap()
        }

        return MangaImage(
            FileUrl(resolvedUrl, headersMap),
            false,
            page
        )
    }


    private fun sChapterToMangaChapter(sChapter: SChapter): MangaChapter {
        return MangaChapter(
            sChapter.name,
            sChapter.url,
            null,
            null,
            sChapter.scanlator ?: "Unknown",
            sChapter,
            sChapter.date_upload
        )
    }
}

// Enough of the stream to cover a playlist header or a container's magic bytes.
private const val PROBE_BYTES = 1024L

class VideoServerPassthrough(
    private val videoServer: VideoServer,
    @Transient private val source: AnimeHttpSource? = null,
) : VideoExtractor() {
    override val server: VideoServer
        get() = videoServer

    override suspend fun extract(): VideoContainer {
        // A hoster the server list deferred (Hoster.lazy, extensions-lib v16+) hasn't been
        // resolved into videos yet; do it now, here, where loadByVideoServers() runs every
        // server concurrently instead of one after another.
        val rawVideos = videoServer.hoster?.let { resolveLazyHoster(it) }
            ?: listOfNotNull(videoServer.video)

        // For v16+ extensions (e.g. AnimePahe) the Video carries an embed/page
        // URL that needs resolveVideo() to swap in the real stream URL. The
        // default base implementation returns the input unchanged, so this is a
        // no-op for older extensions that already hand back a playable URL.
        //
        // resolveVideo() returning null is a deliberate "drop this video" signal (e.g.
        // AnimePahe when its Cloudflare/Kwik resolution fails) and must be told apart from
        // "no source to resolve with". Using `?:` for both used to resurrect videos that
        // asked to be dropped, feeding an unresolved, empty-URL Video into aniVideoToSaiVideo
        // instead of just skipping it — the source of servers vanishing unpredictably.
        val resolvedVideos = rawVideos.mapNotNull { original ->
            try {
                if (source == null) original else source.resolveVideo(original)
            } catch (e: Throwable) {
                Logger.log("resolveVideo failed: ${e.message}")
                original
            }
        }.mapNotNull { video ->
            // Ext-lib-17 videos served by the source's own local server (HttpServer.PLACEHOLDER_URL).
            if (source == null || !video.usesHttpServer()) return@mapNotNull video
            try {
                ExtensionHttpServers.bind(source, video)
            } catch (e: Throwable) {
                Logger.log("Skipping '${videoServer.name}': ${e.message}")
                null
            }
        }

        // A lazy hoster can resolve to several qualities at once, unlike the single Video
        // every other VideoServer carries, so one bad quality must not sink the rest.
        val vidList = resolvedVideos.mapNotNull { video ->
            try {
                aniVideoToSaiVideo(video).also { sourceVideos()[it.file.url] = video }
            } catch (e: Throwable) {
                Logger.log("Skipping unplayable video from '${videoServer.name}': ${e.message}")
                null
            }
        }
        val subList = resolvedVideos.firstOrNull()?.subtitleTracks?.map { trackToSubtitle(it) } ?: emptyList()
        val audioList = resolvedVideos.firstOrNull()?.audioTracks ?: emptyList()
        // Every quality of one episode shares the same intro/outro, so the first video that
        // carries marks speaks for all of them.
        val stamps = AniSkip.fromSource(resolvedVideos.firstOrNull { it.timestamps.isNotEmpty() }?.timestamps)

        return if (vidList.isNotEmpty()) {
            VideoContainer(vidList, subList, audioList, stamps)
        } else {
            throw Exception("No videos found")
        }
    }

    // The extension's own Video behind each playable one, for getVideoThumbnails. Transient,
    // so nullable: Java deserialization skips initializers.
    @Transient
    private var sourceVideos: MutableMap<String, Video>? = null

    private fun sourceVideos() = sourceVideos ?: HashMap<String, Video>().also { sourceVideos = it }

    override suspend fun seekThumbnails(video: ani.dantotsu.parsers.Video): SeekThumbnails? {
        val httpSource = source ?: return null
        val sourceVideo = sourceVideos?.get(video.file.url) ?: return null
        val info = httpSource.getVideoThumbnails(sourceVideo) ?: return null
        val frames = info.tileInfo.map {
            SeekThumbnails.Frame(it.imageIndex, it.timeMs, it.x, it.y, it.width, it.height)
        }
        if (frames.isEmpty() || info.imageTileUrls.isEmpty()) return null
        return SeekThumbnails(frames, info.imageTileUrls) { url -> httpSource.getImageTile(url) }
    }

    private suspend fun resolveLazyHoster(hoster: Hoster): List<Video> {
        val httpSource = source ?: return emptyList()
        hoster.status = Hoster.State.LOADING
        val videos = httpSource.getVideoListWithRetry(hoster)
        val ordered = httpSource.labelAndSortHosterVideos(hoster, videos).preferredFirst()
        hoster.status = if (ordered.isNotEmpty()) Hoster.State.READY else Hoster.State.ERROR
        return ordered
    }

    private suspend fun aniVideoToSaiVideo(aniVideo: Video): ani.dantotsu.parsers.Video {
        // Prefer the structured resolution an extensions-lib v16+ extension may have set;
        // fall back to pulling a number out of the title for extensions that only set that.
        val number = aniVideo.resolution
            ?: Regex("""\d+""").find(aniVideo.videoTitle)?.value?.toInt()
            ?: 0

        // Check for null video URL
        val videoUrl = aniVideo.videoUrl ?: throw Exception("Video URL is null")

        val headersMap: Map<String, String> =
            aniVideo.headers?.toMultimap()?.mapValues { it.value.joinToString() } ?: mapOf()

        var format: VideoType?

        try {
            format = getVideoType(URL(videoUrl).path)

            // Aniyomi stops guessing here: it hands the URL straight to mpv, which probes the
            // container with ffmpeg. ExoPlayer has to commit to a media source before it reads
            // a byte, so when the URL tells us nothing we probe the stream ourselves rather
            // than assert a container the extension never promised.
            if (format == null) {
                format = probeVideoType(videoUrl, headersMap)
            }

            // If the format is still undetermined, log an error
            if (format == null) {
                Logger.log("Unknown video format: $videoUrl")
                format = VideoType.CONTAINER
            }
        } catch (malformed: MalformedURLException) {
            if (videoUrl.startsWith("magnet:") || videoUrl.endsWith(".torrent"))
                format = VideoType.CONTAINER
            else
                throw malformed
        }

        return Video(
            number,
            format!!,
            FileUrl(videoUrl, headersMap),
            null
        )
    }

    /**
     * Mirrors Aniyomi's `ExternalIntents.getMime()`: the extension of the URL path decides the
     * type, and nothing else about the URL is interpreted. Extensions never declare a container
     * (Aniyomi's `Video` has no such field), so anything this doesn't recognise is genuinely
     * unknown rather than an invitation to guess.
     */
    private fun getVideoType(path: String): VideoType? =
        when (path.substringAfterLast(".").lowercase()) {
            "mp4", "mkv" -> VideoType.CONTAINER
            "m3u8" -> VideoType.M3U8
            "mpd" -> VideoType.DASH
            else -> null
        }

    /**
     * Works out what a stream actually is by reading the start of it, the way ffmpeg does for
     * mpv. The declared Content-Type comes first, then the leading bytes, because proxies and
     * CDNs routinely serve playlists as text/plain or application/octet-stream.
     *
     * Returns null if the stream can't be reached or looks like neither a playlist nor a
     * manifest; the caller falls back to [VideoType.CONTAINER] as before.
     */
    private suspend fun probeVideoType(
        videoUrl: String,
        headers: Map<String, String>,
    ): VideoType? = withContext(Dispatchers.IO) {
        try {
            Logger.log("Probing video format for $videoUrl")
            val client = Injekt.get<NetworkHelper>().client
            val request = Request.Builder()
                .url(videoUrl)
                .headers(headers.toHeaders())
                .build()

            // Ask for just the head of the stream, but fall back to a plain GET for the
            // servers that reject ranged requests -- the body is abandoned after the peek
            // either way, so the only cost is a few discarded packets.
            var response = client.newCall(
                request.newBuilder().header("Range", "bytes=0-$PROBE_BYTES").build(),
            ).execute()
            if (!response.isSuccessful) {
                response.close()
                response = client.newCall(request).execute()
            }

            response.use { response ->
                if (!response.isSuccessful) {
                    Logger.log("Probe failed for $videoUrl: HTTP ${response.code}")
                    return@use null
                }

                val contentType = response.header("Content-Type").orEmpty()
                when {
                    contentType.contains("mpegurl", ignoreCase = true) -> VideoType.M3U8
                    contentType.contains("dash", ignoreCase = true) -> VideoType.DASH
                    contentType.contains("mp4", ignoreCase = true) -> VideoType.CONTAINER
                    contentType.contains("matroska", ignoreCase = true) -> VideoType.CONTAINER
                    else -> {
                        // Lossy decode is fine: we only look for text markers, and binary
                        // containers simply won't match them.
                        val head = String(response.peekBody(PROBE_BYTES).bytes())
                            .trimStart('﻿', ' ', '\n', '\r', '\t')
                        when {
                            head.startsWith("#EXTM3U") -> VideoType.M3U8
                            head.contains("<MPD") -> VideoType.DASH
                            else -> null
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.log("Exception while probing $videoUrl: $e")
            null
        }
    }

    private fun trackToSubtitle(track: Track): Subtitle =
        Subtitle(track.lang, track.url, findSubtitleType(track.url))

    private fun findSubtitleType(url: String): SubtitleType {
        // First, try to determine the type based on the URL file extension
        val type: SubtitleType = when {
            url.endsWith(".vtt", true) -> SubtitleType.VTT
            url.endsWith(".ass", true) -> SubtitleType.ASS
            url.endsWith(".srt", true) -> SubtitleType.SRT
            else -> SubtitleType.UNKNOWN
        }

        return type
    }
}