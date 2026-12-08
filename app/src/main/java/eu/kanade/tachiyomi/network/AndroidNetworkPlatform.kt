package eu.kanade.tachiyomi.network

import android.content.Context
import android.os.Build
import ani.dantotsu.Mapper
import ani.dantotsu.R
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.util.Logger
import com.lagradost.nicehttp.Requests
import eu.kanade.tachiyomi.network.interceptor.CloudflareInterceptor
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import java.net.Authenticator
import java.net.PasswordAuthentication
import java.util.concurrent.TimeUnit

/** The Android app's side of [NetworkHelper]: its preferences, its logger, WebView Cloudflare. */
object AndroidNetworkPlatform : NetworkPlatform {

    override fun defaultUserAgent(): String = PrefManager.getVal(PrefName.DefaultUserAgent)

    override fun beforeClientBuilt() = setupSocks5Proxy()

    private fun setupSocks5Proxy() {
        val proxyEnabled = PrefManager.getVal<Boolean>(PrefName.EnableSocks5Proxy)
        val proxyHost = PrefManager.getVal<String>(PrefName.Socks5ProxyHost)
        // An enabled proxy with no host set every request through a proxy at "", which fails all
        // networking with nothing on screen to explain it. The toggle and the host live in
        // different preference locations (the host is Protected), so they can get out of step —
        // treat a hostless proxy as off rather than as broken.
        if (proxyEnabled && proxyHost.isNotBlank()) {
            val proxyPort = PrefManager.getVal<String>(PrefName.Socks5ProxyPort)

            System.setProperty("socksProxyHost", proxyHost)
            System.setProperty("socksProxyPort", proxyPort)

            if (PrefManager.getVal<Boolean>(PrefName.ProxyAuthEnabled)) {
                val proxyUsername = PrefManager.getVal<String>(PrefName.Socks5ProxyUsername)
                val proxyPassword = PrefManager.getVal<String>(PrefName.Socks5ProxyPassword)

                Authenticator.setDefault(object : Authenticator() {
                    override fun getPasswordAuthentication(): PasswordAuthentication {
                        return PasswordAuthentication(proxyUsername, proxyPassword.toCharArray())
                    }
                })
            }
        } else {
            System.clearProperty("socksProxyHost")
            System.clearProperty("socksProxyPort")
            Authenticator.setDefault(null)
        }
    }

    override fun configure(builder: OkHttpClient.Builder, context: Context, cookieJar: AndroidCookieJar) {
        if (PrefManager.getVal<Boolean>(PrefName.VerboseLogging)) {
            val httpLoggingInterceptor = HttpLoggingInterceptor { Logger.log("OkHttp: $it") }.apply {
                level = HttpLoggingInterceptor.Level.BASIC
            }
            builder.addNetworkInterceptor(httpLoggingInterceptor)
        }

        builder.addInterceptor(
            CloudflareInterceptor(context, cookieJar, NetworkHelper::defaultUserAgentProvider),
        )

        when (PrefManager.getVal<Int>(PrefName.DohProvider)) {
            PREF_DOH_CLOUDFLARE -> builder.dohCloudflare()
            PREF_DOH_GOOGLE -> builder.dohGoogle()
            PREF_DOH_ADGUARD -> builder.dohAdGuard()
            PREF_DOH_QUAD9 -> builder.dohQuad9()
            PREF_DOH_ALIDNS -> builder.dohAliDNS()
            PREF_DOH_DNSPOD -> builder.dohDNSPod()
            PREF_DOH_360 -> builder.doh360()
            PREF_DOH_QUAD101 -> builder.dohQuad101()
            PREF_DOH_MULLVAD -> builder.dohMullvad()
            PREF_DOH_CONTROLD -> builder.dohControlD()
            PREF_DOH_NJALLA -> builder.dohNajalla()
            PREF_DOH_SHECAN -> builder.dohShecan()
            PREF_DOH_LIBREDNS -> builder.dohLibreDNS()
            PREF_DOH_OPENDNS -> builder.dohOpenDNS()
            PREF_DOH_CLEANBROWSING -> builder.dohCleanBrowsing()
            PREF_DOH_NEXTDNS -> builder.dohNextDNS()
        }
    }

    override fun onCookieManagerUnavailable(error: Exception) {
        snackString(R.string.webview_outdated)
    }

    override fun log(message: String) = Logger.log(message)

    override fun log(error: Throwable) = Logger.log(error)
}

private val requestClients = HashMap<NetworkHelper, Requests>()

/** NiceHttp on top of [NetworkHelper.client], for the app's own scrapers (not extensions). */
val NetworkHelper.requestClient: Requests
    get() = synchronized(requestClients) {
        requestClients.getOrPut(this) {
            Requests(
                client,
                mapOf(
                    "User-Agent" to
                            NetworkHelper.defaultUserAgentProvider()
                                .format(Build.VERSION.RELEASE, Build.MODEL)
                ),
                defaultCacheTime = 6,
                defaultCacheTimeUnit = TimeUnit.HOURS,
                responseParser = Mapper
            )
        }
    }
