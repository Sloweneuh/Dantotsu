package ani.dantotsu.settings

import android.app.NotificationManager
import android.content.Context
import android.widget.ImageView
import androidx.core.app.NotificationCompat
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.connections.crashlytics.CrashlyticsInterface
import ani.dantotsu.loadImage
import ani.dantotsu.others.LanguageMapper
import ani.dantotsu.parsers.novel.NovelExtension
import ani.dantotsu.parsers.novel.NovelExtensionManager
import ani.dantotsu.parsers.novel.lnreader.LNReaderPlugin
import ani.dantotsu.parsers.novel.lnreader.LNReaderPluginManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import com.bumptech.glide.Glide
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.extension.InstallStep
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import rx.android.schedulers.AndroidSchedulers
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** A row of the novel tab: an LNReader plugin or an extension package. */
sealed class AvailableNovelSource {
    data class Plugin(val plugin: LNReaderPlugin) : AvailableNovelSource()
    data class Extension(val extension: NovelExtension.Available) : AvailableNovelSource()
}

/**
 * The novel sources the repositories offer: LNReader plugins first, then extension packages.
 * See [AvailableExtensionsFragment].
 */
class NovelExtensionsFragment : AvailableExtensionsFragment<AvailableNovelSource>() {
    private val novelExtensionManager: NovelExtensionManager = Injekt.get()
    private val pluginManager: LNReaderPluginManager = Injekt.get()

    // Installed plugins drop off this list entirely, the way installed extensions do: left here
    // with the install action hidden, a row would do nothing.
    override val entries = combine(
        pluginManager.availablePluginsFlow,
        pluginManager.installedPluginsFlow,
        novelExtensionManager.availableExtensionsFlow,
        novelExtensionManager.installedExtensionsFlow,
    ) { plugins, _, available, installed ->
        val ids = installed.mapTo(HashSet()) { it.pkgName }
        plugins.filterNot { pluginManager.isInstalled(it.id) }.map { AvailableNovelSource.Plugin(it) } +
            available.filterNot { it.pkgName in ids }.map { AvailableNovelSource.Extension(it) }
    }

    override val repoPref = PrefName.NovelExtensionRepos

    override fun onViewCreated(view: android.view.View, savedInstanceState: android.os.Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (pluginManager.availablePluginsFlow.value.isEmpty()) {
            lifecycleScope.launch { pluginManager.findAvailablePlugins() }
        }
    }

    override fun row(item: AvailableNovelSource) = when (item) {
        // The picker stores an ISO code, and a plugin names its language in full ("English"), so
        // the two only meet through the mapper.
        is AvailableNovelSource.Plugin -> Row(
            "plugin:${item.plugin.id}", item.plugin.name, "${item.plugin.lang} ${item.plugin.version}",
            LanguageMapper.getLanguageCode(item.plugin.lang), wholeRowInstalls = true,
        )
        is AvailableNovelSource.Extension -> Row(
            "ext:${item.extension.pkgName}", item.extension.name,
            "${LanguageMapper.getLanguageName("all")} ${item.extension.versionName} ",
            // Novel packages were never narrowed by language or the 18+ setting.
            lang = null,
        )
    }

    override fun bindIcon(view: ImageView, item: AvailableNovelSource) {
        when (item) {
            is AvailableNovelSource.Plugin -> item.plugin.iconUrl?.let { view.loadImage(it) }
            is AvailableNovelSource.Extension -> Glide.with(view).load(item.extension.iconUrl).into(view)
        }
    }

    override fun install(item: AvailableNovelSource) {
        when (item) {
            is AvailableNovelSource.Plugin -> installPlugin(item.plugin)
            is AvailableNovelSource.Extension -> installExtension(item.extension)
        }
    }

    private fun installPlugin(plugin: LNReaderPlugin) {
        snackString(getString(R.string.installing_extension_text))
        lifecycleScope.launch {
            pluginManager.install(plugin)
                .onSuccess { snackString(getString(R.string.extension_installed)) }
                .onFailure {
                    snackString(getString(R.string.installation_failed, it.message.orEmpty()))
                }
        }
    }

    private fun installExtension(pkg: NovelExtension.Available) {
        if (!isAdded) return
        val key = "ext:${pkg.pkgName}"
        setInstalling(key, true)
        val context = requireContext()
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        // Completion alone doesn't mean success: the stream also ends on cancellation (Idle)
        // and failure (Error), so remember the terminal step.
        var lastStep: InstallStep? = null

        // Start the installation process
        novelExtensionManager.installExtension(pkg)
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe(
                { installStep ->
                    lastStep = installStep
                    val builder = NotificationCompat.Builder(
                        context,
                        Notifications.CHANNEL_DOWNLOADER_PROGRESS
                    )
                        .setSmallIcon(R.drawable.ic_round_sync_24)
                        .setContentTitle(getString(R.string.installing_extension_text))
                        .setContentText(getString(R.string.install_step, installStep))
                        .setPriority(NotificationCompat.PRIORITY_LOW)
                    notificationManager.notify(1, builder.build())
                },
                { error ->
                    Injekt.get<CrashlyticsInterface>().logException(error)
                    val builder = NotificationCompat.Builder(
                        context,
                        Notifications.CHANNEL_DOWNLOADER_ERROR
                    )
                        .setSmallIcon(R.drawable.ic_round_info_24)
                        .setContentTitle(getString(R.string.installation_failed, error.message))
                        .setContentText(getString(R.string.error_message, error.message))
                        .setPriority(NotificationCompat.PRIORITY_HIGH)
                    notificationManager.notify(1, builder.build())
                    snackString(getString(R.string.installation_failed, error.message))
                },
                {
                    notificationManager.cancel(1)
                    setInstalling(key, false)
                    refilter()
                    when (lastStep) {
                        InstallStep.Installed ->
                            snackString(getString(R.string.extension_installed))

                        InstallStep.Idle ->
                            snackString(getString(R.string.installation_cancelled))

                        InstallStep.Error ->
                            snackString(getString(R.string.installation_failed_short))

                        else -> {}
                    }
                }
            )
    }
}