package ani.dantotsu.desktop

import android.app.Application
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.NetworkPlatform
import kotlinx.serialization.json.Json
import org.koin.core.context.startKoin
import org.koin.dsl.module
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.addSingleton
import uy.kohesive.injekt.api.addSingletonFactory
import xyz.nulldev.androidcompat.AndroidCompat
import xyz.nulldev.androidcompat.AndroidCompatInitializer
import xyz.nulldev.androidcompat.androidCompatModule
import xyz.nulldev.ts.config.configManagerModule
import java.io.File
import java.util.concurrent.CountDownLatch

class DantotsuApplication : Application()

/** Process-wide setup: the Android stand-ins extensions expect, and where the app keeps its files. */
object DesktopApp {
    const val VERSION_CODE = 1
    const val VERSION_NAME = "desktop-1.0.0"

    val dataDir: File by lazy {
        val dir = System.getProperty("dantotsu.data.dir")?.let(::File)
            ?: System.getenv("APPDATA")?.let { File(it, "Dantotsu") }
            ?: File(System.getProperty("user.home"), ".dantotsu")
        dir.apply { mkdirs() }
    }

    lateinit var application: Application
        private set

    fun log(message: String) = println("[Dantotsu] $message")

    fun log(error: Throwable) = error.printStackTrace()

    fun init() {
        // AndroidCompat provides android.os.Build, which makes kotlinx.coroutines' fast loader pick its
        // Android main dispatcher (the looper thread below). Compose needs Dispatchers.Main on the Swing
        // event thread; the regular service loader finds only the Swing one.
        System.setProperty("kotlinx.coroutines.fast.service.loader", "false")
        // AndroidCompat (and its config loader) keep their files under this root.
        System.setProperty("suwayomi.tachidesk.config.server.rootDir", dataDir.absolutePath)
        System.setProperty("suwayomi.tachidesk.config.server.debugLogsEnabled", "false")

        // Extensions post to Handler(Looper.getMainLooper()): give them a main looper thread.
        val looperReady = CountDownLatch(1)
        Thread({
            android.os.Looper.prepareMainLooper()
            looperReady.countDown()
            android.os.Looper.loop()
        }, "android-main").apply { isDaemon = true }.start()
        looperReady.await()

        val app = DantotsuApplication()
        application = app
        startKoin {
            modules(
                module { single<Application> { app } },
                androidCompatModule(),
                configManagerModule(),
                Kcef.koinModule,
            )
        }
        AndroidCompatInitializer().init()
        Kcef.install()
        AndroidCompat().startApp(app)

        NetworkPlatform.current = DesktopNetworkPlatform
        // What extensions pull out of Injekt.
        Injekt.addSingleton<Application>(app)
        Injekt.addSingletonFactory { NetworkHelper(app) }
        Injekt.addSingletonFactory { Json { ignoreUnknownKeys = true; explicitNulls = false } }
    }
}
