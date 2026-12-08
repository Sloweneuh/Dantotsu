package ani.dantotsu.desktop.source

import eu.kanade.tachiyomi.animesource.model.Video
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import eu.kanade.tachiyomi.animesource.model.HttpServer

/**
 * lib 17 sources can serve their videos from a local server (http://localhost:1 placeholder URLs).
 * One server per source for the whole run, started the first time one of its videos needs it.
 */
object LocalServers {
    private val servers = mutableMapOf<Long, HttpServer>()

    fun bind(source: CatalogSource.Anime, video: Video): Video {
        val http = source.source as? AnimeHttpSource ?: return video
        if (!video.usesHttpServer()) return video
        val server = synchronized(servers) {
            servers[source.id]?.takeIf { it.isRunning() } ?: http.createHttpServer()?.also {
                it.start()
                servers[source.id] = it
            }
        } ?: return video
        return video.copyHttpServer(server.listeningPort)
    }
}
