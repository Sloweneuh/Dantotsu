package eu.kanade.tachiyomi.animesource.model

import android.util.Log
import fi.iki.elonen.NanoHTTPD

/**
 * Local server an extension can run to serve or proxy its streams (ext lib 17).
 * Videos point at [PLACEHOLDER_URL]; the player starts the server and swaps in
 * the real port with [Video.copyHttpServer].
 */
// Bound to loopback rather than NanoHTTPD's every-interface default: the player and
// downloader are the only clients, and the source's streams shouldn't be on the LAN.
open class HttpServer : NanoHTTPD("127.0.0.1", 0) {
    val url: String
        get() = "http://localhost:$listeningPort"

    fun isRunning(): Boolean {
        return isRunning
    }

    @Volatile
    private var isRunning = false

    override fun start() {
        try {
            super.start()
            isRunning = true
        } catch (e: Exception) {
            Log.w("HttpServer", "Failed to start extension http server", e)
        }
    }

    override fun stop() {
        super.stop()
        isRunning = false
    }

    companion object {
        const val PLACEHOLDER_URL = "http://localhost:1"
    }
}
