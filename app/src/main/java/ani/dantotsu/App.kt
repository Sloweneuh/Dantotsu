package ani.dantotsu

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ComponentCallbacks2
import android.content.Context
import android.os.Bundle
import android.os.StrictMode
import android.util.Log
import androidx.multidex.MultiDex
import androidx.multidex.MultiDexApplication
import ani.dantotsu.addons.download.DownloadAddonManager
import ani.dantotsu.addons.torrent.TorrentAddonManager
import ani.dantotsu.connections.handoff.GlobalHandoffReceiver
import ani.dantotsu.aniyomi.anime.custom.AppModule
import ani.dantotsu.aniyomi.anime.custom.PreferenceModule
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.comments.CommentsAPI
import ani.dantotsu.connections.crashlytics.CrashlyticsInterface
import ani.dantotsu.media.manga.MangaCache
import ani.dantotsu.notifications.TaskScheduler
import ani.dantotsu.notifications.WorkManagerScheduler
import ani.dantotsu.notifications.AlarmManagerScheduler
import ani.dantotsu.notifications.firebase.FirebaseBackgroundScheduler
import ani.dantotsu.others.AppShortcuts
import ani.dantotsu.others.DisabledReports
import ani.dantotsu.others.AppUpdater
import ani.dantotsu.parsers.AnimeSources
import ani.dantotsu.parsers.MangaSources
import ani.dantotsu.parsers.NovelSources
import ani.dantotsu.parsers.novel.NovelExtensionManager
import ani.dantotsu.parsers.novel.lnreader.LNReaderEpub
import ani.dantotsu.parsers.novel.lnreader.LNReaderPluginManager
import ani.dantotsu.settings.SettingsActivity
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.FinalExceptionHandler
import ani.dantotsu.util.BitmapUtil
import ani.dantotsu.util.LeakDetection
import ani.dantotsu.util.Logger
import com.google.android.material.color.DynamicColors
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.extension.anime.AnimeExtensionManager
import eu.kanade.tachiyomi.extension.manga.MangaExtensionManager
import ani.dantotsu.notifications.extension.ExtensionUpdateScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import ani.dantotsu.util.AppScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import logcat.AndroidLogcatLogger
import logcat.LogPriority
import logcat.LogcatLogger
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.addSingletonFactory
import uy.kohesive.injekt.api.get


@SuppressLint("StaticFieldLeak")
class App : MultiDexApplication() {
    private lateinit var animeExtensionManager: AnimeExtensionManager
    private lateinit var mangaExtensionManager: MangaExtensionManager
    private lateinit var novelExtensionManager: NovelExtensionManager
    private lateinit var lnReaderPluginManager: LNReaderPluginManager
    private lateinit var torrentAddonManager: TorrentAddonManager
    private lateinit var downloadAddonManager: DownloadAddonManager

    override fun attachBaseContext(base: Context?) {
        // Every manifest ContentProvider's onCreate() — LeakCanary's, Firebase's, WorkManager's —
        // runs between this method and Application.onCreate(). CloseGuard decides whether to track
        // a resource at the moment that resource is constructed, so setting the policy in onCreate()
        // was already too late for anything one of those providers allocates during its own init;
        // it would stay untracked for its whole lifetime. This is the earliest app code runs at all.
        if (BuildConfig.DEBUG) {
            StrictMode.setVmPolicy(
                StrictMode.VmPolicy.Builder()
                    .detectLeakedClosableObjects()
                    .penaltyLog()
                    .build()
            )
        }
        // Apply language before anything else
        val context = base?.let { ani.dantotsu.util.LanguageHelper.applyLanguageToContext(it) } ?: base
        super.attachBaseContext(context)
        MultiDex.install(this)
    }

    init {
        instance = this
    }

    val mFTActivityLifecycleCallbacks = FTActivityLifecycleCallbacks()

    /**
     * Hands the bitmap caches back when the system says memory is tight, and — via UI_HIDDEN — when
     * the app simply goes to the background.
     *
     * There was no handler here at all, so nothing in the process ever responded to pressure. That
     * matters most for [MangaCache], whose pixel half is budgeted at a quarter of the heap and, being
     * an application-scoped singleton, held that quarter indefinitely once a reader had filled it.
     * Both caches evicted here are recoverable — a redecode, not lost state — so giving them up is
     * always cheaper than being killed for them.
     *
     * Deliberately from RUNNING_LOW upward rather than the usual `>= TRIM_MEMORY_UI_HIDDEN`: the
     * running-* levels are numerically *below* UI_HIDDEN, so that comparison silently skips the
     * foreground warnings, which are exactly the ones these crashes arrived as.
     */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // Every trim level means the app is either backgrounded or under pressure, and both are
        // points we might not come back from. IdCache buffers its writes, so this is where a
        // handful of lookups that never reached its flush threshold get persisted; it does nothing
        // when there is nothing pending.
        runCatching { ani.dantotsu.connections.IdCache.flushAsync() }
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) releaseBitmapCaches()
    }

    override fun onLowMemory() {
        super.onLowMemory()
        releaseBitmapCaches()
    }

    private fun releaseBitmapCaches() {
        runCatching { Injekt.get<MangaCache>().evictBitmaps() }
        runCatching { BitmapUtil.evictAll() }
    }

    @OptIn(DelicateCoroutinesApi::class)
    override fun onCreate() {
        super.onCreate()
        // Only ever set from background entry points before now, so on the UI path [currentContext]
        // had nothing to fall back on and handed out the current activity or nothing at all. Now
        // that the activity reference is released on destroy, that fallback has to actually exist.
        App.context = applicationContext
        // Before anything allocates. LeakCanary itself is already installed by its own
        // ContentProvider by this point; this only sets how it behaves. No-op in release builds.
        LeakDetection.install()
        PrefManager.init(this)
        // NetworkHelper (in :core) reads the app's network preferences and User-Agent through this,
        // so it goes in right after them and before anything can build a client.
        eu.kanade.tachiyomi.network.NetworkPlatform.current = eu.kanade.tachiyomi.network.AndroidNetworkPlatform
        ani.dantotsu.media.history.WatchHistory.init(this)
        ani.dantotsu.util.LanguageHelper.applyAppLocales(this)
        // Only names the file; nothing is read from disk until a tracker first asks.
        ani.dantotsu.connections.IdCache.init(this)
        ani.dantotsu.connections.anilist.MediaListCache.init(this)
        // Off the main thread: it reads a file, and the unread row asks it for release
        // dates synchronously while binding.
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            ani.dantotsu.connections.mangaupdates.MUDetailsCache.preload()
        }
        // Registers the NetworkHelper factory that initializeNetwork() below resolves, and must
        // therefore land before it and before TrackerSessions.start(): that call spawns an IO
        // coroutine that hits the network immediately (MAL.getSavedToken() -> client), and used to
        // reach the lateinit `client` in Network.kt before initializeNetwork() — called much later
        // in this method at the time — had assigned it, throwing UninitializedPropertyAccessException
        // on nearly every cold start.
        Injekt.importModule(AppModule(this))
        initializeNetwork()
        // Before anything can query AniList. Entry points other than MainActivity (a notification
        // tap, a media deep link, a widget) go straight to a details screen and skip the session
        // restore that lives on the home path, which left those queries unauthenticated and so
        // without the user's list entry. Prefs-only, no network.
        Anilist.restoreSession()
        // The same problem for every other tracker, except theirs can't be solved synchronously —
        // an expired token has to be refreshed over the network. Started here so that a session
        // opened from a notification or a deep link has its accounts by the time anything writes.
        ani.dantotsu.connections.TrackerSessions.start()
        // A Discord status the last process left behind when it died without clearing it.
        ani.dantotsu.connections.discord.RPCManager.cleanupStaleSession(this)
        ani.dantotsu.offline.BackOnlineNotice.watch(this)
        AppUpdater.cleanupDownloadedApkFiles(this)

        val crashlytics =
            ani.dantotsu.connections.crashlytics.CrashlyticsFactory.createCrashlytics()
        Injekt.addSingletonFactory<CrashlyticsInterface> { crashlytics }
        crashlytics.initialize(this)
        // Settled before FinalExceptionHandler goes in: enabling starts Sentry, whose own handler
        // has to be the one FinalExceptionHandler passes crashes on to.
        val disableCrashReports = DisabledReports || PrefManager.getVal(PrefName.DisableCrashReports)
        crashlytics.setCrashlyticsCollectionEnabled(!disableCrashReports)
        Logger.init(this)
        Thread.setDefaultUncaughtExceptionHandler(FinalExceptionHandler())
        Logger.log(Log.WARN, "App: Logging started")

        Injekt.importModule(PreferenceModule(this))


        val useMaterialYou: Boolean = PrefManager.getVal(PrefName.UseMaterialYou)
        if (useMaterialYou) {
            DynamicColors.applyToActivitiesIfAvailable(this)
        }
        registerActivityLifecycleCallbacks(mFTActivityLifecycleCallbacks)
        // Controllers and remotes are TV mode's: the phone interface ignores them.
        registerActivityLifecycleCallbacks(ani.dantotsu.tv.PhoneControllerBlock)
        // Keeps media covers' badges with the cover through its shared-element flight.
        registerActivityLifecycleCallbacks(ani.dantotsu.media.CoverBadgeTransitions)
        // Settings pages move on a shared X axis between each other.
        registerActivityLifecycleCallbacks(ani.dantotsu.settings.SettingsPageTransitions)
        runCatching { ani.dantotsu.notifications.NotificationReadState.migrateLegacyCounter() }
        runCatching { ani.dantotsu.connections.ReleaseSourceIgnores.migrateLegacyExclusions() }

        if (!disableCrashReports) {
            (PrefManager.getVal(PrefName.SharedUserID) as Boolean).let {
                if (!it) return@let
                val dUsername = PrefManager.getVal(PrefName.DiscordUserName, null as String?)
                val aUsername = PrefManager.getVal(PrefName.AnilistUserName, null as String?)
                if (dUsername != null) {
                    crashlytics.setCustomKey("dUsername", dUsername)
                }
                if (aUsername != null) {
                    crashlytics.setCustomKey("aUsername", aUsername)
                }
            }
            crashlytics.setCustomKey("device Info", SettingsActivity.getDeviceInfo())
        }

        // A process killed in the background leaves no trace the user can report — the app is just
        // cold next time they open it. Ask the platform why the last one went away, now that the
        // reporting decision above is settled. Off the main thread, and silent unless something
        // actually died.
        ani.dantotsu.util.ProcessExitReporter.report(this, crashlytics, !disableCrashReports)

        setupNotificationChannels()
        AppShortcuts.publish(this)
        if (!LogcatLogger.isInstalled) {
            LogcatLogger.install(AndroidLogcatLogger(LogPriority.VERBOSE))
        }

        if (PrefManager.getVal<Int>(PrefName.CommentsEnabled) == 0) {
            if (BuildConfig.FLAVOR.contains("fdroid")) {
                PrefManager.setVal(PrefName.CommentsEnabled, 2)
            } else {
                PrefManager.setVal(PrefName.CommentsEnabled, 1)
            }
        }

        val scope = CoroutineScope(Dispatchers.IO)
        // Off the main thread deliberately: it reads the whole preferences map, which on a device
        // that has synced its lists is large enough that doing so is exactly the cost being
        // reclaimed. One-shot, and a no-op once it has run.
        scope.launch {
            PrefManager.pruneStaleCustomVals()
            ani.dantotsu.settings.saving.ResumePositions.prune()
        }
        // Cheap and idempotent: puts the extension auto-update worker on its schedule, or takes it
        // off when the preference is off. Safe to run every launch — the unique work is UPDATEd, so
        // an unchanged request keeps the countdown it is already on.
        scope.launch { runCatching { ExtensionUpdateScheduler.apply(this@App) } }
        scope.launch { runCatching { ani.dantotsu.others.AppUpdater.scheduleBackgroundCheck(this@App) } }
        scope.launch {
            animeExtensionManager = Injekt.get()
            launch {
                animeExtensionManager.findAvailableExtensions()
            }
            Logger.log("Anime Extensions: ${animeExtensionManager.installedExtensionsFlow.first()}")
            AnimeSources.init(animeExtensionManager.installedExtensionsFlow)
        }
        scope.launch {
            mangaExtensionManager = Injekt.get()
            launch {
                mangaExtensionManager.findAvailableExtensions()
            }
            Logger.log("Manga Extensions: ${mangaExtensionManager.installedExtensionsFlow.first()}")
            MangaSources.init(mangaExtensionManager.installedExtensionsFlow)
        }
        scope.launch {
            novelExtensionManager = Injekt.get()
            launch {
                novelExtensionManager.findAvailableExtensions()
            }
            lnReaderPluginManager = Injekt.get()
            // Books packaged for reading online are disposable — every one of them can be rebuilt
            // from the plugin — and the multi-chapter reader writes one per window, so without
            // this the directory grows for as long as the app is installed.
            runCatching { LNReaderEpub.clearCache(this@App) }
            launch {
                // A restore or a cloud sync brings back the record of which plugins are installed,
                // but not the bundles — those are files. Fetching them here covers every way the
                // preference can arrive, and costs nothing when none is missing.
                lnReaderPluginManager.restoreMissingSources()
                lnReaderPluginManager.findAvailablePlugins()
            }
            Logger.log("Novel Extensions: ${novelExtensionManager.installedExtensionsFlow.first()}")
            NovelSources.init(
                novelExtensionManager.installedExtensionsFlow,
                lnReaderPluginManager.installedPluginsFlow,
            )
        }
        AppScope.launch(Dispatchers.Default) {
            torrentAddonManager = Injekt.get()
            downloadAddonManager = Injekt.get()
            torrentAddonManager.init()
            downloadAddonManager.init()
            if (PrefManager.getVal<Int>(PrefName.CommentsEnabled) == 1) {
                CommentsAPI.fetchAuthToken(this@App)
            }

            runCatching { ani.dantotsu.settings.saving.AutoBackup.schedule(this@App) }
                .onFailure { Logger.log(it) }

            val useAlarmManager = PrefManager.getVal<Boolean>(PrefName.UseAlarmManager)
            val scheduler = TaskScheduler.create(this@App, useAlarmManager)
            try {
                scheduler.scheduleAllTasks(this@App)
                // Initialize Firebase background scheduler for better reliability
                // Only available in Google Play build variant
                if (BuildConfig.FLAVOR == "google") {
                    try {
                        FirebaseBackgroundScheduler.initialize(this@App)
                        Logger.log("Firebase background scheduler initialized")
                    } catch (e: Exception) {
                        Logger.log("Failed to initialize Firebase: ${e.message}")
                    }
                }
                // Ensure unread chapter checks are scheduled on both mechanisms
                // to improve reliability: WorkManager (periodic, survives reboots) and
                // AlarmManager (can wake device and run during Doze with setExactAndAllowWhileIdle).
                try {
                    val unreadInterval = PrefManager.getVal<Long>(PrefName.UnreadChapterNotificationInterval)
                    // Schedule on WorkManager
                    WorkManagerScheduler(this@App).scheduleRepeatingTask(TaskScheduler.TaskType.UNREAD_CHAPTER_NOTIFICATION, unreadInterval)
                    // Schedule on AlarmManager
                    AlarmManagerScheduler(this@App).scheduleRepeatingTask(TaskScheduler.TaskType.UNREAD_CHAPTER_NOTIFICATION, unreadInterval)
                } catch (e: Exception) {
                    Logger.log("Failed to schedule unread checks on both schedulers: ${e.message}")
                }
                // Trigger a single immediate run at startup to ensure user gets timely notifications
                try {
                    TaskScheduler.scheduleSingleWork(this@App)
                } catch (e: Exception) {
                    Logger.log("Failed to enqueue single work at startup: ${e.message}")
                }
            } catch (e: IllegalStateException) {
                Logger.log("Failed to schedule tasks")
                Logger.log(e)
            }
        }
    }

    private fun setupNotificationChannels() {
        try {
            Notifications.createChannels(this)
        } catch (e: Exception) {
            Logger.log("Failed to modify notification channels")
            Logger.log(e)
        }
    }

    inner class FTActivityLifecycleCallbacks : ActivityLifecycleCallbacks {
        var currentActivity: Activity? = null
        var lastActivity: String? = null
        private var lastUnreadChapterCheck = 0L
        private var lastCloudPull = 0L

        /**
         * When the settings pull last actually started — separate from [lastCloudPull] because it
         * is the only one that defers, and a window consumed by a deferral is a window spent on
         * nothing. Advanced only when [ani.dantotsu.connections.sync.CloudSync.pullInBackground]
         * says it ran.
         */
        private var lastSettingsPull = 0L
        private var resumeCount = 0
        private var startedActivities = 0

        /** Whether any activity of ours is currently started, i.e. the process has a UI on screen. */
        val isForeground get() = startedActivities > 0

        /** Every settings screen lives in this package, and none share a base class to hook. */
        private fun isSettingsScreen(activity: Activity) =
            activity.javaClass.name.startsWith("ani.dantotsu.settings.")

        /**
         * The one point ahead of every activity's `onCreate`.
         *
         * [ani.dantotsu.themes.AppFont] draws through the activity's LayoutInflater, which accepts a
         * single factory — and AppCompat takes it inside `super.onCreate`. Activities that theme
         * themselves after that line were left with nowhere to install, so the font goes on here
         * instead, before either of them runs.
         */
        override fun onActivityPreCreated(p0: Activity, p1: Bundle?) {
            runCatching { ani.dantotsu.themes.AppFont.install(p0) }
        }

        override fun onActivityCreated(p0: Activity, p1: Bundle?) {
            lastActivity = p0.javaClass.simpleName
            // A fresh launch (not a recreation) from one of our system notifications: whichever
            // screen it lands on, that notification has now been seen.
            if (p1 == null) {
                runCatching { ani.dantotsu.notifications.NotificationReadState.consumeLaunchIntent(p0.intent) }
            }
        }

        override fun onActivityStarted(p0: Activity) {
            currentActivity = p0
            // Stay discoverable for "Continue on another device" while the app is foreground.
            if (startedActivities++ == 0) {
                runCatching { GlobalHandoffReceiver.start(this@App) }
            }
        }

        override fun onActivityResumed(p0: Activity) {
            currentActivity = p0
            ani.dantotsu.util.InAppMessages.onResumed(p0)
            resumeCount++
            if (isSettingsScreen(p0)) ani.dantotsu.connections.sync.CloudSync.settingsUiOpen = true
            // In-app notices are raised by background work with no screen of its own, so they're
            // shown here: wherever the user actually is, rather than only on the home screen.
            runCatching { ani.dantotsu.util.AppNotices.showPending(p0) }
            val now = System.currentTimeMillis()

            // Pull cloud data when returning to the app, not just on cold start: the pull in
            // getUserId() only runs once per process, so a change made on another device otherwise
            // didn't land until this one was fully restarted. Rate-limited because onActivityResumed
            // fires on every screen change; the in-flight flags coalesce anything that slips past.
            // Skipped on the first resume of a launch, where the cold-start pull already covers us.
            if (resumeCount > 1 && now - lastCloudPull > CLOUD_PULL_INTERVAL_MS) {
                lastCloudPull = now
                runCatching {
                    ani.dantotsu.connections.sync.ProgressSync.pullInBackground()
                    ani.dantotsu.connections.sync.ExtensionSettingsSync.pullInBackground()
                    // Can't apply anything itself — installing needs the user — so all it does is
                    // notice a difference and raise the banner that offers to sort it out.
                    ani.dantotsu.connections.sync.ExtensionSync.checkInBackground()
                }
            }

            // Settings, on their own clock: this is the one pull that declines to run while a
            // settings screen is open, and it reports that rather than pretending it ran. Sharing
            // the clock above spent the window on those refusals, so every settings screen resumed
            // pushed the real pull back another interval — worst of all on the sync screen itself,
            // which is where a user goes to look at the very state being withheld.
            if (resumeCount > 1 && now - lastSettingsPull > CLOUD_PULL_INTERVAL_MS) {
                val started = runCatching {
                    ani.dantotsu.connections.sync.CloudSync.pullInBackground()
                }.getOrDefault(false)
                if (started) lastSettingsPull = now
            }

            // Check for unread chapters when app comes to foreground
            // Only check if:
            // 1. It's been more than the configured interval since last check
            // 2. This isn't the very first activity resume (skip initial app launch)
            // The home row runs the same checks when it loads (HomeUnreadCheck): counted, or opening
            // a page and coming back asked MALSync for the whole list again minutes later.
            val timeSinceLastCheck = now - maxOf(
                lastUnreadChapterCheck,
                ani.dantotsu.notifications.unread.HomeUnreadCheck.lastRunAt,
            )

            // Get user's configured interval (in minutes), with a minimum of 15 minutes
            val intervalMinutes = kotlin.math.max(
                PrefManager.getVal<Long>(PrefName.UnreadChapterNotificationInterval),
                15L
            )
            val intervalMillis = intervalMinutes * 60 * 1000L

            if (resumeCount > 1 && timeSinceLastCheck > intervalMillis) {
                lastUnreadChapterCheck = now
                Logger.log("FTActivityLifecycleCallbacks: Triggering unread chapter check (${intervalMinutes}min interval)")

                // Enqueue the worker rather than running the task inline. The worker carries
                // the DNS-readiness gate (avoids the transient post-wake UnknownHostException
                // spam), the 60s de-dup guard, and WorkManager's retry/backoff.
                try {
                    androidx.work.WorkManager.getInstance(this@App).enqueueUniqueWork(
                        ani.dantotsu.notifications.unread.UnreadChapterNotificationWorker.WORK_NAME + "_resume",
                        androidx.work.ExistingWorkPolicy.KEEP,
                        androidx.work.OneTimeWorkRequest.Builder(
                            ani.dantotsu.notifications.unread.UnreadChapterNotificationWorker::class.java
                        ).build()
                    )
                } catch (e: Exception) {
                    Logger.log("FTActivityLifecycleCallbacks: Error enqueuing unread chapter check: ${e.message}")
                }
            }
        }

        override fun onActivityPaused(p0: Activity) {
            ani.dantotsu.util.InAppMessages.onPaused(p0)
            if (isSettingsScreen(p0)) ani.dantotsu.connections.sync.CloudSync.settingsUiOpen = false
        }
        override fun onActivityStopped(p0: Activity) {
            if (--startedActivities <= 0) {
                startedActivities = 0
                runCatching { GlobalHandoffReceiver.stop() }
                // App backgrounded: push anything changed during this session. This coalesces a
                // whole foreground session's edits into a single upload (our "debounce"). Goes
                // through WorkManager so a swipe-away doesn't kill the upload mid-flight.
                ani.dantotsu.connections.sync.SyncPushWorker.enqueue(this@App)
            }
        }
        override fun onActivitySaveInstanceState(p0: Activity, p1: Bundle) {}

        /**
         * Let go of the activity, which nothing here used to do.
         *
         * [currentActivity] is reachable from a static ([instance]), so whatever it last pointed at
         * was kept alive for the life of the process — a destroyed activity, its whole view tree,
         * and every cover and banner bitmap bound into it. That is dead weight the process carries
         * into the background, where its size is what the low-memory killer chooses on, so it made
         * the app likelier to be killed while the user was away and to come back cold.
         *
         * Only when it is still the activity we are holding: a forward navigation resumes the new
         * screen before destroying the old one, so an unconditional clear would drop the live
         * activity and leave [currentActivity] null for the rest of the session.
         */
        override fun onActivityDestroyed(p0: Activity) {
            if (currentActivity === p0) currentActivity = null
        }
    }

    companion object {
        /** How often returning to the app may trigger a cloud pull. */
        private const val CLOUD_PULL_INTERVAL_MS = 5 * 60 * 1000L

        var instance: App? = null

        /** Reference to the application context.
         *
         * USE WITH EXTREME CAUTION!**/
        var context: Context? = null
        fun currentContext(): Context? {
            return instance?.mFTActivityLifecycleCallbacks?.currentActivity ?: context
        }

        fun currentActivity(): Activity? {
            return instance?.mFTActivityLifecycleCallbacks?.currentActivity
        }
    }
}
