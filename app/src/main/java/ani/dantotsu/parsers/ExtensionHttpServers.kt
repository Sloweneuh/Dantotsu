package ani.dantotsu.parsers

import ani.dantotsu.util.Logger
import eu.kanade.tachiyomi.animesource.model.HttpServer
import eu.kanade.tachiyomi.animesource.model.Video
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource

/**
 * The local servers ext-lib-17 sources run for videos pointing at [HttpServer.PLACEHOLDER_URL].
 *
 * Aniyomi starts one per playback, but here a video's URL is fixed when its server is listed,
 * well before playback, and the same URL may later go to the downloader. So each source gets
 * one server, started on first need and kept for the life of the process.
 */
object ExtensionHttpServers {
    private val servers = HashMap<Long, HttpServer>()

    /** [video] pointed at its source's running server; [video] itself when it needs none. */
    fun bind(source: AnimeHttpSource, video: Video): Video {
        if (!video.usesHttpServer()) return video
        val port = portFor(source) ?: throw Exception("Extension http server failed to start")
        return video.copyHttpServer(port)
    }

    @Synchronized
    private fun portFor(source: AnimeHttpSource): Int? {
        servers[source.id]?.takeIf { it.isRunning() }?.let { return it.listeningPort }
        val server = try {
            source.createHttpServer()
        } catch (e: Throwable) {
            Logger.log("createHttpServer failed for ${source.name}: ${e.message}")
            null
        } ?: return null
        server.start()
        if (!server.isRunning()) return null
        servers[source.id] = server
        return server.listeningPort
    }
}
