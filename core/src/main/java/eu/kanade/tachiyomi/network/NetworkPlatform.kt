package eu.kanade.tachiyomi.network

import android.content.Context
import okhttp3.OkHttpClient

/**
 * What [NetworkHelper] needs from the app it runs in. The Android app answers from its preferences
 * and adds WebView-based Cloudflare solving; the desktop app answers its own way. Set [current]
 * before the first [NetworkHelper] is created.
 */
interface NetworkPlatform {

    /** The User-Agent requests go out with unless an extension sets its own. */
    fun defaultUserAgent(): String

    /** Runs once, before the client is built: process-wide settings such as a SOCKS proxy. */
    fun beforeClientBuilt() {}

    /**
     * Adds what only this platform has to the shared client: logging, Cloudflare handling, DNS over
     * HTTPS. Called after the common interceptors are in place, so these run inside them.
     */
    fun configure(builder: OkHttpClient.Builder, context: Context, cookieJar: AndroidCookieJar) {}

    /** The WebView cookie store couldn't be opened (an outdated or missing WebView). */
    fun onCookieManagerUnavailable(error: Exception) {}

    fun log(message: String) = println(message)

    fun log(error: Throwable) = error.printStackTrace()

    companion object {
        @Volatile
        var current: NetworkPlatform = object : NetworkPlatform {
            override fun defaultUserAgent() =
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/144.0.0.0 Safari/537.36"
        }
    }
}
