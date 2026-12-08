package eu.kanade.tachiyomi.network.interceptor

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import eu.kanade.tachiyomi.network.AndroidCookieJar
import okhttp3.Cookie
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import ani.dantotsu.desktop.Kcef
import java.io.IOException

/**
 * Desktop CloudflareInterceptor. Same flow as Dantotsu's Android one — load the page in a WebView,
 * wait (30 s max) for a new cf_clearance cookie, retry the request — on AndroidCompat's WebView,
 * which runs on CEF. Two differences, both gaps in the desktop WebView rather than in the logic:
 *  - AndroidCompat doesn't report 403/503 main-frame loads to onReceivedError, so "challenge found"
 *    comes from the response that triggered this interceptor (it *is* the challenge).
 *  - CEF has its own cookie store, so its cookies are copied into the JVM store while waiting.
 *  - Interactive Turnstile challenges don't pass off-screen: after [HEADLESS_MS] the check moves to
 *    a visible browser window, where the user can click it.
 * Keeps the exact class name: lib 1.6 extensions check the client for it.
 */
class CloudflareInterceptor(
    private val context: Context,
    private val cookieJar: AndroidCookieJar,
    private val defaultUserAgentProvider: () -> String,
) : Interceptor {

    private val main = Handler(Looper.getMainLooper())

    private fun shouldIntercept(response: Response): Boolean {
        if (response.code !in ERROR_CODES || response.header("Server") !in SERVER_CHECK) return false
        if (response.header("Content-Type")?.contains("json", ignoreCase = true) == true) return false
        return true
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)
        if (!shouldIntercept(response)) return response
        try {
            response.close()
            cookieJar.remove(request.url, COOKIE_NAMES, 0)
            val oldCookie = cookieJar.get(request.url).firstOrNull { it.name == "cf_clearance" }
            resolveWithWebView(request, oldCookie)
            return chain.proceed(request)
        } catch (e: CloudflareBypassException) {
            throw IOException("Failed to bypass Cloudflare")
        } catch (e: Exception) {
            throw IOException(e)
        }
    }

    private fun resolveWithWebView(originalRequest: Request, oldCookie: Cookie?) {
        val url = originalRequest.url.toString()
        val headers = originalRequest.headers
            .filter { (name, _) -> name.lowercase() !in UNSAFE_HEADERS }
            .associate { it.first to it.second }
        var webview: WebView? = null
        val started = System.currentTimeMillis()

        main.post {
            webview = WebView(context).apply {
                with(settings) {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    databaseEnabled = true
                    cacheMode = WebSettings.LOAD_DEFAULT
                    // cf_clearance is bound to the User-Agent: the retry must send the same one.
                    userAgentString = originalRequest.header("User-Agent") ?: defaultUserAgentProvider()
                }
                webViewClient = WebViewClient()
                loadUrl(url, headers)
            }
        }

        var bypassed = false
        while (System.currentTimeMillis() - started < HEADLESS_MS) {
            Thread.sleep(500)
            Kcef.copyCookiesFromCef(url)
            val cookie = cookieJar.get(originalRequest.url).firstOrNull { it.name == "cf_clearance" }
            if (cookie != null && cookie != oldCookie) {
                bypassed = true
                break
            }
        }

        main.post {
            webview?.run {
                stopLoading()
                destroy()
            }
        }
        if (!bypassed && !Kcef.solveInWindow(url, oldCookie?.value)) throw CloudflareBypassException()
    }
}

private const val HEADLESS_MS = 12_000L
private val ERROR_CODES = listOf(403, 503)
private val SERVER_CHECK = arrayOf("cloudflare-nginx", "cloudflare")
private val COOKIE_NAMES = listOf("cf_clearance")
private val UNSAFE_HEADERS = setOf(
    "content-length", "host", "trailer", "te", "upgrade", "cookie2", "keep-alive", "transfer-encoding", "set-cookie",
)

class CloudflareBypassException : Exception()
