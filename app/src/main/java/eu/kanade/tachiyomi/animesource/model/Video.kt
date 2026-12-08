package eu.kanade.tachiyomi.animesource.model

import android.net.Uri
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import mihon.core.common.extensions.EMPTY
import okhttp3.Headers
import java.io.Serializable

@kotlinx.serialization.Serializable
data class Track(val url: String, val lang: String) : Serializable

@kotlinx.serialization.Serializable
enum class ChapterType {
    Opening,
    Ending,
    Recap,
    MixedOp,
    Other,
}

@kotlinx.serialization.Serializable
data class TimeStamp(
    val start: Double,
    val end: Double,
    val name: String,
    val type: ChapterType = ChapterType.Other,
)

// Primary constructor matches aniyomi-extensions-lib v17 exactly (v16 + memo). Reordering or
// adding parameters here changes the JVM signature of the synthetic default-args
// constructor that extensions are compiled against — keep it in lockstep with
// upstream to avoid NoSuchMethodError at runtime.
open class Video(
    var videoUrl: String = "",
    val videoTitle: String = "",
    val resolution: Int? = null,
    val bitrate: Int? = null,
    val headers: Headers? = null,
    val preferred: Boolean = false,
    val subtitleTracks: List<Track> = emptyList(),
    val audioTracks: List<Track> = emptyList(),
    val timestamps: List<TimeStamp> = emptyList(),
    val mpvArgs: List<Pair<String, String>> = emptyList(),
    val ffmpegStreamArgs: List<Pair<String, String>> = emptyList(),
    val ffmpegVideoArgs: List<Pair<String, String>> = emptyList(),
    val internalData: String = "",
    val initialized: Boolean = false,
    val memo: JsonObject = JsonObject.EMPTY,
) {

    // Legacy field from the pre-v16 API that distinguished the embed/page URL from
    // the stream URL. Not part of the current primary constructor; kept as a
    // mutable property for the older secondary constructors and Dantotsu's own
    // VideoServer wiring.
    var videoPageUrl: String = ""

    @Deprecated("Use videoTitle instead", ReplaceWith("videoTitle"))
    val quality: String
        get() = videoTitle

    @Deprecated("Use videoPageUrl instead", ReplaceWith("videoPageUrl"))
    val url: String
        get() = videoPageUrl

    // Pre-v16 API constructor still used by older extensions.
    constructor(
        url: String,
        quality: String,
        videoUrl: String?,
        headers: Headers? = null,
        subtitleTracks: List<Track> = emptyList(),
        audioTracks: List<Track> = emptyList(),
    ) : this(
        videoUrl = videoUrl ?: "null",
        videoTitle = quality,
        headers = headers,
        subtitleTracks = subtitleTracks,
        audioTracks = audioTracks,
    ) {
        this.videoPageUrl = url
    }

    // Pre-v16 API constructor that includes a Uri argument (kept for binary compat).
    @Suppress("UNUSED_PARAMETER")
    constructor(
        url: String,
        quality: String,
        videoUrl: String?,
        uri: Uri? = null,
        headers: Headers? = null,
    ) : this(url, quality, videoUrl, headers)

    @Deprecated("Used only for compatibility with ext lib 16, do not use", level = DeprecationLevel.HIDDEN)
    constructor(
        videoUrl: String = "",
        videoTitle: String = "",
        resolution: Int? = null,
        bitrate: Int? = null,
        headers: Headers? = null,
        preferred: Boolean = false,
        subtitleTracks: List<Track> = emptyList(),
        audioTracks: List<Track> = emptyList(),
        timestamps: List<TimeStamp> = emptyList(),
        mpvArgs: List<Pair<String, String>> = emptyList(),
        ffmpegStreamArgs: List<Pair<String, String>> = emptyList(),
        ffmpegVideoArgs: List<Pair<String, String>> = emptyList(),
        internalData: String = "",
        initialized: Boolean = false,
    ) : this(
        videoUrl, videoTitle, resolution, bitrate, headers, preferred, subtitleTracks, audioTracks, timestamps, mpvArgs,
        ffmpegStreamArgs, ffmpegVideoArgs, internalData, initialized, JsonObject.EMPTY,
    )

    @Transient
    @Volatile
    var status: State = State.QUEUE
        set(value) {
            field = value
        }

    fun copy(
        videoUrl: String = this.videoUrl,
        videoTitle: String = this.videoTitle,
        resolution: Int? = this.resolution,
        bitrate: Int? = this.bitrate,
        headers: Headers? = this.headers,
        preferred: Boolean = this.preferred,
        subtitleTracks: List<Track> = this.subtitleTracks,
        audioTracks: List<Track> = this.audioTracks,
        timestamps: List<TimeStamp> = this.timestamps,
        mpvArgs: List<Pair<String, String>> = this.mpvArgs,
        ffmpegStreamArgs: List<Pair<String, String>> = this.ffmpegStreamArgs,
        ffmpegVideoArgs: List<Pair<String, String>> = this.ffmpegVideoArgs,
        internalData: String = this.internalData,
        initialized: Boolean = this.initialized,
        memo: JsonObject = this.memo,
    ): Video {
        // videoPageUrl is deliberately not a parameter here: it isn't part of the primary
        // constructor either (see the field's own comment), and copy() must keep the exact
        // param list extensions compile their own copy$default calls against — see the
        // class-level comment on the primary constructor.
        return Video(
            videoUrl = videoUrl,
            videoTitle = videoTitle,
            resolution = resolution,
            bitrate = bitrate,
            headers = headers,
            preferred = preferred,
            subtitleTracks = subtitleTracks,
            audioTracks = audioTracks,
            timestamps = timestamps,
            mpvArgs = mpvArgs,
            ffmpegStreamArgs = ffmpegStreamArgs,
            ffmpegVideoArgs = ffmpegVideoArgs,
            internalData = internalData,
            initialized = initialized,
            memo = memo,
        ).also { it.videoPageUrl = this.videoPageUrl }
    }

    // Ext lib 16 signature (no memo). Keeps the memo, unlike upstream, since
    // the caller can't know about it.
    @Deprecated("Used only for compatibility with ext lib 16, do not use", level = DeprecationLevel.HIDDEN)
    fun copy(
        videoUrl: String = this.videoUrl,
        videoTitle: String = this.videoTitle,
        resolution: Int? = this.resolution,
        bitrate: Int? = this.bitrate,
        headers: Headers? = this.headers,
        preferred: Boolean = this.preferred,
        subtitleTracks: List<Track> = this.subtitleTracks,
        audioTracks: List<Track> = this.audioTracks,
        timestamps: List<TimeStamp> = this.timestamps,
        mpvArgs: List<Pair<String, String>> = this.mpvArgs,
        ffmpegStreamArgs: List<Pair<String, String>> = this.ffmpegStreamArgs,
        ffmpegVideoArgs: List<Pair<String, String>> = this.ffmpegVideoArgs,
        internalData: String = this.internalData,
        initialized: Boolean = this.initialized,
    ): Video = copy(
        videoUrl, videoTitle, resolution, bitrate, headers, preferred, subtitleTracks, audioTracks, timestamps,
        mpvArgs, ffmpegStreamArgs, ffmpegVideoArgs, internalData, initialized, memo,
    )

    /** True when the stream or a track points at [HttpServer.PLACEHOLDER_URL]. */
    fun usesHttpServer(): Boolean {
        if (localUrl.find(videoUrl) != null) return true
        if (audioTracks.any { localUrl.find(it.url) != null }) return true
        if (subtitleTracks.any { localUrl.find(it.url) != null }) return true
        return false
    }

    /** Points the placeholder URLs at a running [HttpServer] on [port]. */
    fun copyHttpServer(port: Int): Video {
        val newHost = "http://localhost:$port"
        return this.copy(
            videoUrl = localUrl.replace(videoUrl, newHost),
            subtitleTracks = subtitleTracks.map {
                it.copy(url = localUrl.replace(it.url, newHost))
            },
            audioTracks = audioTracks.map {
                it.copy(url = localUrl.replace(it.url, newHost))
            },
        )
    }

    enum class State {
        QUEUE,
        LOAD_VIDEO,
        READY,
        ERROR,
    }

    companion object {
        const val MPV_ARGS_TAG = "ANIYOMI_MPV_ARGS"
        private val localUrl = Regex("""http:\/\/localhost:1(?!\d)""")
    }
}

@kotlinx.serialization.Serializable
data class SerializableVideo(
    val videoUrl: String = "",
    val videoTitle: String = "",
    val resolution: Int? = null,
    val bitrate: Int? = null,
    val headers: List<Pair<String, String>>? = null,
    val preferred: Boolean = false,
    val subtitleTracks: List<Track> = emptyList(),
    val audioTracks: List<Track> = emptyList(),
    val timestamps: List<TimeStamp> = emptyList(),
    val mpvArgs: List<Pair<String, String>> = emptyList(),
    val ffmpegStreamArgs: List<Pair<String, String>> = emptyList(),
    val ffmpegVideoArgs: List<Pair<String, String>> = emptyList(),
    val internalData: String = "",
    val initialized: Boolean = false,
    val videoPageUrl: String = "",
    val memo: JsonObject = JsonObject.EMPTY,
) {

    companion object {
        fun List<Video>.serialize(): String =
            Json.encodeToString(
                this.map { vid ->
                    SerializableVideo(
                        videoUrl = vid.videoUrl,
                        videoTitle = vid.videoTitle,
                        resolution = vid.resolution,
                        bitrate = vid.bitrate,
                        headers = vid.headers?.toList(),
                        preferred = vid.preferred,
                        subtitleTracks = vid.subtitleTracks,
                        audioTracks = vid.audioTracks,
                        timestamps = vid.timestamps,
                        mpvArgs = vid.mpvArgs,
                        ffmpegStreamArgs = vid.ffmpegStreamArgs,
                        ffmpegVideoArgs = vid.ffmpegVideoArgs,
                        internalData = vid.internalData,
                        initialized = vid.initialized,
                        videoPageUrl = vid.videoPageUrl,
                        memo = vid.memo,
                    )
                },
            )

        fun String.toVideoList(): List<Video> =
            Json.decodeFromString<List<SerializableVideo>>(this)
                .map { sVid ->
                    Video(
                        videoUrl = sVid.videoUrl,
                        videoTitle = sVid.videoTitle,
                        resolution = sVid.resolution,
                        bitrate = sVid.bitrate,
                        headers = sVid.headers
                            ?.flatMap { it.toList() }
                            ?.let { Headers.headersOf(*it.toTypedArray()) },
                        preferred = sVid.preferred,
                        subtitleTracks = sVid.subtitleTracks,
                        audioTracks = sVid.audioTracks,
                        timestamps = sVid.timestamps,
                        mpvArgs = sVid.mpvArgs,
                        ffmpegStreamArgs = sVid.ffmpegStreamArgs,
                        ffmpegVideoArgs = sVid.ffmpegVideoArgs,
                        internalData = sVid.internalData,
                        initialized = sVid.initialized,
                        memo = sVid.memo,
                    ).also { it.videoPageUrl = sVid.videoPageUrl }
                }
    }
}
