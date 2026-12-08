package ani.dantotsu.desktop

import android.content.Context
import eu.kanade.tachiyomi.network.AndroidCookieJar
import eu.kanade.tachiyomi.network.NetworkPlatform
import eu.kanade.tachiyomi.network.interceptor.CloudflareInterceptor
import eu.kanade.tachiyomi.network.NetworkHelper
import okhttp3.OkHttpClient
import java.net.CookieHandler
import java.net.CookieManager
import java.net.CookiePolicy

object DesktopNetworkPlatform : NetworkPlatform {
    // Matches the bundled CEF (Chromium 144): cf_clearance is bound to the User-Agent that earned it.
    override fun defaultUserAgent() =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/144.0.0.0 Safari/537.36"

    override fun beforeClientBuilt() {
        // AndroidCompat's android.webkit.CookieManager sits on the JVM-wide store: extensions that set
        // cookies through it and OkHttp (through AndroidCookieJar) then share one store, as on Android.
        if (CookieHandler.getDefault() == null) {
            CookieHandler.setDefault(CookieManager(null, CookiePolicy.ACCEPT_ALL))
        }
    }

    override fun configure(builder: OkHttpClient.Builder, context: Context, cookieJar: AndroidCookieJar) {
        builder.addInterceptor(CloudflareInterceptor(context, cookieJar, NetworkHelper::defaultUserAgentProvider))
    }

    override fun onCookieManagerUnavailable(error: Exception) = log(error)
}
