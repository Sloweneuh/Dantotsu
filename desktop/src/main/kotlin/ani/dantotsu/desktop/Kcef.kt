package ani.dantotsu.desktop

import org.cef.CefSettings.LogSeverity
import org.cef.callback.CefCookieVisitor
import org.cef.misc.BoolRef
import org.cef.network.CefCookie
import org.cef.network.CefCookieManager
import org.koin.dsl.module
import xyz.nulldev.androidcompat.webkit.CefHelper
import xyz.nulldev.androidcompat.webkit.KcefWebViewProvider
import java.io.File
import java.net.CookieHandler
import java.net.HttpCookie
import java.net.URI
import java.util.Date
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Starts JCEF (JetBrains' Chromium build, the one Suwayomi pins) the first time an
 * android.webkit.WebView is created. AndroidCompat's WebView runs on it.
 */
object Kcef {
    /** JetBrains Runtime's JCEF files (lib/ and bin/ flattened). */
    private val cefDir get() = System.getProperty("dantotsu.cef.dir")?.let(::File) ?: File(DesktopApp.dataDir, "kcef")
    private val cacheDir get() = File(DesktopApp.dataDir, "kcef-cache")

    fun install() {
        CefHelper.requestStart = {
            if (CefHelper.cefApp.value.getOrNull() == null) thread(name = "cef-start") { start() }
        }
    }

    @Synchronized
    private fun start() {
        if (CefHelper.cefApp.value.getOrNull() != null) return
        val t = System.currentTimeMillis()
        System.loadLibrary("jawt")
        CefHelper.doCreateApp(cefDir.absoluteFile.toPath(), cacheDir.absoluteFile.toPath(), LogSeverity.LOGSEVERITY_WARNING) { config ->
            config.getLoader().loadLibrary("chrome_elf")
            config.getLoader().loadLibrary("libcef")
            config.getLoader().loadLibrary("jcef")
        }
        DesktopApp.log("CEF started in ${System.currentTimeMillis() - t} ms")
    }

    /**
     * Shows the challenge in a visible Chromium window, where the user can click an interactive
     * Turnstile, and waits for a new cf_clearance. One window at a time.
     */
    @Synchronized
    fun solveInWindow(url: String, oldClearance: String?, timeoutMs: Long = 120_000): Boolean {
        val client = kotlinx.coroutines.runBlocking { CefHelper.createClient() }
        val browser = client.createBrowser(url, org.cef.browser.CefRendering.DEFAULT, false)
        lateinit var frame: javax.swing.JFrame
        javax.swing.SwingUtilities.invokeAndWait {
            frame = javax.swing.JFrame("Dantotsu - Cloudflare check").apply {
                contentPane.add(browser.uiComponent)
                setSize(900, 700)
                setLocationRelativeTo(null)
                isVisible = true
            }
        }
        val started = System.currentTimeMillis()
        var solved = false
        while (System.currentTimeMillis() - started < timeoutMs) {
            Thread.sleep(500)
            copyCookiesFromCef(url)
            val store = (CookieHandler.getDefault() as java.net.CookieManager).cookieStore
            val clearance = store.get(URI(url)).firstOrNull { it.name == "cf_clearance" }?.value
            if (clearance != null && clearance != oldClearance) {
                solved = true
                break
            }
        }
        javax.swing.SwingUtilities.invokeAndWait { frame.dispose() }
        browser.close(true)
        client.dispose()
        return solved
    }

    /** KcefWebViewProvider looks this up in Koin when a browser is created: seed CEF with our cookies. */
    val koinModule = module {
        single<KcefWebViewProvider.InitBrowserHandler> {
            object : KcefWebViewProvider.InitBrowserHandler {
                override fun init(provider: KcefWebViewProvider) {
                    val store = (CookieHandler.getDefault() as java.net.CookieManager).cookieStore
                    val cef = CefCookieManager.getGlobalManager()
                    store.cookies.forEach { c ->
                        val url = "https://${c.domain.trimStart('.')}${c.path ?: "/"}"
                        cef.setCookie(
                            url,
                            CefCookie(
                                c.name, c.value, c.domain, c.path ?: "/", c.secure, c.isHttpOnly,
                                Date(), Date(), c.maxAge >= 0, Date(System.currentTimeMillis() + c.maxAge * 1000),
                            ),
                        )
                    }
                }
            }
        }
    }

    /**
     * CEF keeps its own cookie store; Android's WebView shares CookieManager with the app. Copy the
     * browser's cookies for [url] into the JVM store that AndroidCookieJar/OkHttp read.
     */
    fun copyCookiesFromCef(url: String): List<String> {
        val found = mutableListOf<CefCookie>()
        val done = CountDownLatch(1)
        val visiting = CefCookieManager.getGlobalManager().visitUrlCookies(
            url, true,
            object : CefCookieVisitor {
                override fun visit(cookie: CefCookie, count: Int, total: Int, delete: BoolRef): Boolean {
                    found += cookie
                    if (count + 1 >= total) done.countDown()
                    return true
                }
            },
        )
        if (!visiting) return emptyList()
        done.await(2, TimeUnit.SECONDS)
        val store = (CookieHandler.getDefault() as java.net.CookieManager).cookieStore
        val uri = URI(url)
        found.forEach { c ->
            store.add(
                uri,
                HttpCookie(c.name, c.value).apply {
                    domain = c.domain
                    path = c.path
                    secure = c.secure
                    isHttpOnly = c.httponly
                    maxAge = if (c.hasExpires) (c.expires.time - System.currentTimeMillis()) / 1000 else -1
                },
            )
        }
        return found.map { it.name }
    }
}
