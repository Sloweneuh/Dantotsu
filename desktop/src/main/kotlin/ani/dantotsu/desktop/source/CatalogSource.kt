package ani.dantotsu.desktop.source

import ani.dantotsu.desktop.extension.LoadedExtension
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.Video
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.Request

/** A title as a source lists it. */
class Entry(val title: String, val cover: String?, val raw: Any)

/** An episode or chapter. */
class Item(val name: String, val number: Float, val date: Long, val scanlator: String?, val raw: Any)

class Details(
    val entry: Entry,
    val description: String?,
    val author: String?,
    val genres: List<String>,
    val items: List<Item>,
)

class EntryPage(val entries: List<Entry>, val hasNext: Boolean)

/** Anime and manga sources behind one interface, for the screens that don't care which. */
sealed class CatalogSource(val extension: LoadedExtension) {
    abstract val id: Long
    abstract val name: String
    abstract val lang: String
    abstract val isAnime: Boolean
    abstract val supportsLatest: Boolean
    abstract val client: OkHttpClient?
    abstract val headers: Headers?

    abstract suspend fun popular(page: Int): EntryPage
    abstract suspend fun latest(page: Int): EntryPage
    abstract suspend fun search(query: String, page: Int): EntryPage
    abstract suspend fun details(entry: Entry): Details

    /** Request for a cover or page image, with the headers the site wants. */
    fun imageRequest(url: String): Request = Request.Builder().url(url).apply { headers?.let { headers(it) } }.build()

    val label get() = if (extension.sources.size > 1) "$name (${lang.uppercase()})" else name

    class Anime(val source: AnimeCatalogueSource, ext: LoadedExtension) : CatalogSource(ext) {
        override val id get() = source.id
        override val name get() = source.name
        override val lang get() = source.lang
        override val isAnime = true
        override val supportsLatest get() = source.supportsLatest
        private val http get() = source as? AnimeHttpSource
        override val client get() = http?.client
        override val headers get() = http?.headers

        private fun SAnime.entry() = Entry(title, thumbnail_url, this)
        override suspend fun popular(page: Int) = io { source.getPopularAnime(page).let { p -> EntryPage(p.animes.map { it.entry() }, p.hasNextPage) } }
        override suspend fun latest(page: Int) = io { source.getLatestUpdates(page).let { p -> EntryPage(p.animes.map { it.entry() }, p.hasNextPage) } }
        override suspend fun search(query: String, page: Int) = io {
            source.getSearchAnime(page, query, source.getFilterList()).let { p -> EntryPage(p.animes.map { it.entry() }, p.hasNextPage) }
        }

        override suspend fun details(entry: Entry) = io {
            val update = source.getAnimeEpisodeUpdate(entry.raw as SAnime, emptyList(), true, true)
            val a = update.anime
            Details(
                entry = Entry(a.title, a.thumbnail_url ?: entry.cover, a),
                description = a.description,
                author = a.author ?: a.artist,
                genres = a.genre?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty(),
                items = update.episodes.map { Item(it.name, it.episode_number, it.date_upload, it.scanlator, it) },
            )
        }

        /** Every playable video for [episode]: hosters resolved in parallel, as the Android app does. */
        suspend fun videos(episode: Item): List<Video> = io {
            val ep = episode.raw as SEpisode
            val all = try {
                val hosters = source.getHosterList(ep).let { http?.sortHosterList(it) ?: it }
                coroutineScope {
                    hosters.map { h ->
                        async { runCatching { h.videoList ?: source.getVideoList(h) }.getOrDefault(emptyList()) }
                    }.awaitAll().flatten()
                }
            } catch (e: IllegalStateException) {
                source.getVideoList(ep)
            }
            val sorted = http?.sortVideos(all) ?: all
            sorted.mapNotNull { v -> http?.let { runCatching { it.resolveVideo(v) }.getOrNull() } ?: v.takeIf { http == null } }
                .map { LocalServers.bind(this@Anime, it) }
        }
    }

    class Manga(val source: CatalogueSource, ext: LoadedExtension) : CatalogSource(ext) {
        override val id get() = source.id
        override val name get() = source.name
        override val lang get() = source.lang
        override val isAnime = false
        override val supportsLatest get() = source.supportsLatest
        private val http get() = source as? HttpSource
        override val client get() = http?.client
        override val headers get() = http?.headers

        private fun SManga.entry() = Entry(title, thumbnail_url, this)
        override suspend fun popular(page: Int) = io { source.getPopularManga(page).let { p -> EntryPage(p.mangas.map { it.entry() }, p.hasNextPage) } }
        override suspend fun latest(page: Int) = io { source.getLatestUpdates(page).let { p -> EntryPage(p.mangas.map { it.entry() }, p.hasNextPage) } }
        override suspend fun search(query: String, page: Int) = io {
            source.getSearchManga(page, query, source.getFilterList()).let { p -> EntryPage(p.mangas.map { it.entry() }, p.hasNextPage) }
        }

        override suspend fun details(entry: Entry) = io {
            // lib 1.6 sources implement only getMangaUpdate; its default covers the older ones.
            val update = source.getMangaUpdate(entry.raw as SManga, emptyList(), fetchDetails = true, fetchChapters = true)
            val m = update.manga
            Details(
                entry = Entry(m.title, m.thumbnail_url ?: entry.cover, m),
                description = m.description,
                author = m.author ?: m.artist,
                genres = m.genre?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty(),
                items = update.chapters.map { Item(it.name, it.chapter_number, it.date_upload, it.scanlator, it) },
            )
        }

        suspend fun pages(chapter: Item): List<Page> = io { source.getPageList(chapter.raw as SChapter) }

        /** The image bytes of one page; resolves its image URL first when the source lists page URLs. */
        suspend fun pageImage(page: Page): ByteArray = io {
            val http = http ?: error("not an HTTP source")
            if (page.imageUrl == null) page.imageUrl = http.fetchImageUrl(page).toBlocking().first()
            http.getImage(page).use { it.body.bytes() }
        }
    }

    companion object {
        fun of(source: Any, ext: LoadedExtension): CatalogSource? = when (source) {
            is AnimeCatalogueSource -> Anime(source, ext)
            is CatalogueSource -> Manga(source, ext)
            else -> null
        }
    }
}

private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }
