package eu.kanade.tachiyomi.network

import android.content.Context
import eu.kanade.tachiyomi.network.interceptor.BrotliNetworkInterceptor
import eu.kanade.tachiyomi.network.interceptor.DohErrorInterceptor
import eu.kanade.tachiyomi.network.interceptor.UncaughtExceptionInterceptor
import eu.kanade.tachiyomi.network.interceptor.UserAgentInterceptor
import okhttp3.Cache
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * The HTTP stack extensions get through Injekt. Its public members are what extensions link
 * against ([client], [cookieJar], [cloudflareClient], [defaultUserAgentProvider]); the parts that
 * differ between Android and desktop come from [NetworkPlatform].
 */
class NetworkHelper(context: Context) {

    private val platform = NetworkPlatform.current

    init {
        platform.beforeClientBuilt()
    }

    val cookieJar = AndroidCookieJar()

    val client: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(2, TimeUnit.MINUTES)
        .cache(
            Cache(
                directory = File(context.externalCacheDir ?: context.cacheDir, "network_cache"),
                maxSize = 5L * 1024 * 1024, // 5 MiB
            ),
        )
        .addInterceptor(UncaughtExceptionInterceptor())
        .addInterceptor(DohErrorInterceptor())
        .addInterceptor(UserAgentInterceptor(::defaultUserAgentProvider))
        // Brotli at the network layer, behind OkHttp's own gzip handling, so every interceptor
        // above it (an extension's too) reads decoded bodies. No IgnoreGzipInterceptor: extensions
        // built against lib 1.6 refuse a client carrying it, and this doesn't need it.
        .addNetworkInterceptor(BrotliNetworkInterceptor)
        .also { platform.configure(it, context, cookieJar) }
        .build()

    val downloadClient = client.newBuilder().callTimeout(20, TimeUnit.MINUTES).build()

    /**
     * @deprecated Since extension-lib 1.5
     */
    @Deprecated("The regular client handles Cloudflare by default")
    @Suppress("UNUSED")
    val cloudflareClient: OkHttpClient = client

    /** A member as in extensions-lib, which some extensions call on the instance. */
    fun defaultUserAgentProvider() = Companion.defaultUserAgentProvider()

    companion object {
        fun defaultUserAgentProvider() = NetworkPlatform.current.defaultUserAgent()
    }
}
