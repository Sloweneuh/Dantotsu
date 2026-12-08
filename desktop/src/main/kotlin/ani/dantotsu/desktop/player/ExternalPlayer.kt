package ani.dantotsu.desktop.player

import ani.dantotsu.desktop.Settings
import ani.dantotsu.desktop.source.CatalogSource
import eu.kanade.tachiyomi.animesource.model.Video
import okhttp3.Headers

/** Plays in mpv for now (the in-app player comes later); VLC if mpv isn't there. */
object ExternalPlayer {
    class NotFound : Exception("mpv wasn't found. Install it (mpv.io) or set its path in Settings.")

    fun play(source: CatalogSource.Anime, video: Video, title: String) {
        val headers = video.headers ?: source.headers ?: Headers.headersOf()
        val mpv = Settings.executable(Settings.value.mpvPath, "mpv")
        if (mpv != null) {
            val args = buildList {
                add(mpv.absolutePath)
                add("--force-media-title=$title")
                headers["User-Agent"]?.let { add("--user-agent=$it") }
                headers.filter { !it.first.equals("User-Agent", true) }
                    .forEach { (k, v) -> add("--http-header-fields-append=$k: $v") }
                video.subtitleTracks.forEach { add("--sub-file=${it.url}") }
                video.audioTracks.forEach { add("--audio-file=${it.url}") }
                video.mpvArgs.forEach { (k, v) -> add(if (v.isEmpty()) "--$k" else "--$k=$v") }
                add("--")
                add(video.videoUrl)
            }
            ProcessBuilder(args).inheritIO().start()
            return
        }
        val vlc = Settings.executable("", "vlc")
            ?: listOf("C:/Program Files/VideoLAN/VLC/vlc.exe", "C:/Program Files (x86)/VideoLAN/VLC/vlc.exe")
                .map { java.io.File(it) }.firstOrNull { it.isFile }
            ?: throw NotFound()
        val args = buildList {
            add(vlc.absolutePath)
            add("--meta-title=$title")
            headers["User-Agent"]?.let { add("--http-user-agent=$it") }
            (headers["Referer"] ?: headers["referer"])?.let { add("--http-referrer=$it") }
            video.subtitleTracks.firstOrNull()?.let { add("--input-slave=${it.url}") }
            add(video.videoUrl)
        }
        ProcessBuilder(args).start()
    }
}
