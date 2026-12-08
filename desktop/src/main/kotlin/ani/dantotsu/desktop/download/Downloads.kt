package ani.dantotsu.desktop.download

import ani.dantotsu.desktop.DesktopApp
import ani.dantotsu.desktop.Settings
import ani.dantotsu.desktop.source.CatalogSource
import eu.kanade.tachiyomi.animesource.model.Video
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import okhttp3.Headers
import java.io.File
import kotlin.concurrent.thread

/**
 * Episode downloads with FFmpeg, as the Android download add-on does them (stream copy into .mkv,
 * subtitles muxed in), but with a separate ffmpeg executable instead of the add-on's library.
 */
object Downloads {
    enum class Status { Running, Done, Failed, Cancelled }

    data class Job(
        val id: Long,
        val title: String,
        val episode: String,
        val file: File,
        val status: Status = Status.Running,
        /** 0..1, or null while the length isn't known yet. */
        val progress: Float? = null,
        val error: String? = null,
    )

    class FfmpegNotFound : Exception("ffmpeg wasn't found. Install it (ffmpeg.org) or set its path in Settings.")

    private val _jobs = MutableStateFlow<List<Job>>(emptyList())
    val jobs: StateFlow<List<Job>> = _jobs
    private val processes = mutableMapOf<Long, Process>()

    private fun set(id: Long, change: (Job) -> Job) = _jobs.update { list -> list.map { if (it.id == id) change(it) else it } }

    fun start(source: CatalogSource.Anime, video: Video, title: String, episode: String) {
        val ffmpeg = Settings.executable(Settings.value.ffmpegPath, "ffmpeg") ?: throw FfmpegNotFound()
        val dir = File(Settings.downloadDir, safeName(title)).apply { mkdirs() }
        val file = File(dir, safeName(episode) + ".mkv")
        val headers = video.headers ?: source.headers ?: Headers.headersOf()
        val args = command(ffmpeg, video, headers, file)
        val job = Job(System.nanoTime(), title, episode, file)
        _jobs.update { it + job }

        val process = ProcessBuilder(args).redirectErrorStream(false).start()
        synchronized(processes) { processes[job.id] = process }
        var durationUs = 0L
        val errorTail = ArrayDeque<String>()
        thread(name = "ffmpeg-err-${job.id}", isDaemon = true) {
            process.errorStream.bufferedReader().forEachLine { line ->
                DURATION.find(line)?.let { m ->
                    val (h, mi, s) = m.destructured
                    if (durationUs == 0L) durationUs = ((h.toLong() * 3600 + mi.toLong() * 60) * 1_000_000 + (s.toDouble() * 1_000_000)).toLong()
                }
                synchronized(errorTail) {
                    errorTail.addLast(line)
                    if (errorTail.size > 8) errorTail.removeFirst()
                }
            }
        }
        thread(name = "ffmpeg-${job.id}", isDaemon = true) {
            process.inputStream.bufferedReader().forEachLine { line ->
                if (line.startsWith("out_time_us=") && durationUs > 0) {
                    line.substringAfter('=').toLongOrNull()?.let { us ->
                        set(job.id) { it.copy(progress = (us.toFloat() / durationUs).coerceIn(0f, 1f)) }
                    }
                }
            }
            val code = process.waitFor()
            synchronized(processes) { processes.remove(job.id) }
            set(job.id) {
                when {
                    it.status == Status.Cancelled -> it
                    code == 0 -> it.copy(status = Status.Done, progress = 1f)
                    else -> it.copy(status = Status.Failed, error = synchronized(errorTail) { errorTail.lastOrNull() } ?: "ffmpeg exited with $code")
                }
            }
            if (code != 0) DesktopApp.log("ffmpeg failed for ${file.name}: ${synchronized(errorTail) { errorTail.joinToString("\n") }}")
        }
    }

    fun cancel(job: Job) {
        set(job.id) { it.copy(status = Status.Cancelled) }
        synchronized(processes) { processes.remove(job.id) }?.destroy()
        thread(isDaemon = true) {
            Thread.sleep(500)
            job.file.delete()
        }
    }

    fun clearFinished() = _jobs.update { list -> list.filter { it.status == Status.Running } }

    private fun command(ffmpeg: File, video: Video, headers: Headers, out: File): List<String> = buildList {
        val headerBlock = headers.filter { !it.first.equals("User-Agent", true) }
            .joinToString("") { (k, v) -> "$k: $v\r\n" }
        fun input(url: String, streamArgs: List<Pair<String, String>> = emptyList()) {
            if (url.startsWith("http")) {
                headers["User-Agent"]?.let { addAll(listOf("-user_agent", it)) }
                if (headerBlock.isNotEmpty()) addAll(listOf("-headers", headerBlock))
                // Microseconds: give slow hosts 10 minutes before giving up on a read.
                addAll(listOf("-timeout", "600000000", "-reconnect", "1", "-reconnect_streamed", "1", "-reconnect_delay_max", "5"))
            }
            streamArgs.forEach { (k, v) -> add("-$k"); if (v.isNotEmpty()) add(v) }
            addAll(listOf("-i", url))
        }
        addAll(listOf(ffmpeg.absolutePath, "-hide_banner", "-nostdin", "-y", "-nostats", "-progress", "pipe:1"))
        input(video.videoUrl, video.ffmpegStreamArgs)
        video.audioTracks.forEach { input(it.url) }
        video.subtitleTracks.forEach { input(it.url) }
        addAll(listOf("-map", "0:v?", "-map", "0:a?"))
        val audioStart = 1
        video.audioTracks.indices.forEach { addAll(listOf("-map", "${audioStart + it}:a?")) }
        val subStart = audioStart + video.audioTracks.size
        video.subtitleTracks.forEachIndexed { i, t ->
            addAll(listOf("-map", "${subStart + i}:s?", "-metadata:s:s:$i", "title=${t.lang}"))
        }
        addAll(listOf("-c", "copy"))
        video.ffmpegVideoArgs.forEach { (k, v) -> add("-$k"); if (v.isNotEmpty()) add(v) }
        add(out.absolutePath)
    }

    private val DURATION = Regex("""Duration: (\d+):(\d+):(\d+(?:\.\d+)?)""")

    private fun safeName(name: String) = name.replace(Regex("""[\\/:*?"<>|]"""), " ").trim().take(120).ifEmpty { "Untitled" }
}
