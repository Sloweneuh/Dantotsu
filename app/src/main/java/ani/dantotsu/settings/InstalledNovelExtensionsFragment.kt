package ani.dantotsu.settings

import android.content.Intent
import android.widget.ImageView
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.connections.crashlytics.CrashlyticsInterface
import ani.dantotsu.loadImage
import ani.dantotsu.parsers.NovelSources
import ani.dantotsu.parsers.novel.NovelExtension
import ani.dantotsu.parsers.novel.NovelExtensionManager
import ani.dantotsu.parsers.novel.lnreader.InstalledLNReaderPlugin
import ani.dantotsu.parsers.novel.lnreader.LNReaderPluginManager
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.util.Logger
import ani.dantotsu.util.customAlertDialog
import eu.kanade.tachiyomi.extension.InstallStep
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import rx.android.schedulers.AndroidSchedulers
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/**
 * Installed novel sources: extension APKs and LNReader plugins in one list.
 *
 * They are shown together because a reader picking a source does not care which kind it is, and
 * both are ordered by the same [PrefName.NovelSourcesOrder] preference. Everything that acts on a
 * row — update, uninstall — branches, since the two have nothing in common underneath.
 */
class InstalledNovelExtensionsFragment : InstalledExtensionsFragment<NovelSourceItem>() {
    private val novelExtensionManager: NovelExtensionManager = Injekt.get()
    private val pluginManager: LNReaderPluginManager = Injekt.get()

    override val installed
        get() = combine(
            novelExtensionManager.installedExtensionsFlow,
            pluginManager.installedPluginsFlow,
        ) { extensions, plugins -> combined(extensions, plugins) }

    override fun installedNow() =
        combined(novelExtensionManager.installedExtensionsFlow.value, pluginManager.installedPluginsFlow.value)

    private fun combined(
        extensions: List<NovelExtension.Installed>,
        plugins: List<InstalledLNReaderPlugin>,
    ): List<NovelSourceItem> =
        extensions.map { NovelSourceItem.Extension(it) } + plugins.map { NovelSourceItem.Plugin(it) }

    // Neither an extension source nor a plugin exposes a preference screen.
    override fun row(item: NovelSourceItem) = Row(
        key = item.key,
        name = item.name,
        version = item.versionLabel,
        obsolete = item.isObsolete,
        hasUpdate = item.hasUpdate,
        hasSettings = false,
    )

    override fun bindIcon(view: ImageView, item: NovelSourceItem) {
        when (item) {
            is NovelSourceItem.Extension -> view.setImageDrawable(item.icon)
            is NovelSourceItem.Plugin -> item.iconUrl?.let { view.loadImage(it) }
        }
    }

    override fun pinned() = NovelSources.pinnedNovelSources

    override fun saveOrder(names: List<String>) {
        PrefManager.setVal(PrefName.NovelSourcesOrder, names)
        NovelSources.pinnedNovelSources = names
        NovelSources.performReorderNovelSources()
    }

    override fun packages(items: List<NovelSourceItem>) =
        items.filterIsInstance<NovelSourceItem.Extension>().map { it.extension.pkgName }

    override fun onOpen(item: NovelSourceItem) {
        // Only plugins can be browsed: the browse screen's novel path runs a plugin's popular
        // and search listings, which an extension package has no equivalent of.
        if (item is NovelSourceItem.Plugin) {
            startActivity(
                Intent(requireContext(), ExtensionBrowseActivity::class.java)
                    .putExtra(ExtensionBrowseActivity.EXTRA_PKG, item.plugin.id)
                    .putExtra(ExtensionBrowseActivity.EXTRA_TYPE, ExtensionBrowseActivity.TYPE_NOVEL)
            )
        }
    }

    override fun onSettings(item: NovelSourceItem) {}

    override fun onUninstall(item: NovelSourceItem) {
        if (!isAdded) return
        when (item) {
            is NovelSourceItem.Extension -> {
                uninstallConfirmation.onUninstallRequested(item.extension.pkgName)
                novelExtensionManager.uninstallExtension(item.extension.pkgName)
            }
            // A plugin is a downloaded file, so removal is immediate and needs its own
            // confirmation rather than the package manager's.
            is NovelSourceItem.Plugin -> requireContext().customAlertDialog().apply {
                setTitle(getString(R.string.delete_item, item.name))
                setMessage(getString(R.string.are_you_sure_delete_item, item.name))
                setPosButton(R.string.yes) {
                    pluginManager.uninstall(item.plugin.id)
                    snackString(getString(R.string.extension_uninstalled))
                }
                setNegButton(R.string.no)
                show()
            }
        }
    }

    override fun onUpdate(item: NovelSourceItem) {
        if (!isAdded) return
        if (!item.hasUpdate) {
            snackString(getString(R.string.no_update_available))
            return
        }
        when (item) {
            is NovelSourceItem.Extension -> {
                var lastStep: InstallStep? = null
                setUpdating(item.key, true)
                novelExtensionManager.updateExtension(item.extension)
                    .observeOn(AndroidSchedulers.mainThread())
                    .subscribe(
                        { step -> lastStep = step },
                        { error ->
                            Injekt.get<CrashlyticsInterface>().logException(error)
                            Logger.log(error)
                            setUpdating(item.key, false)
                            snackString(getString(R.string.update_failed, error.message))
                        },
                        {
                            setUpdating(item.key, false)
                            lastStep.updateResultMessage()?.let { snackString(getString(it)) }
                        }
                    )
            }

            is NovelSourceItem.Plugin -> lifecycleScope.launch {
                setUpdating(item.key, true)
                pluginManager.update(item.plugin)
                    .onSuccess { snackString(getString(R.string.extension_installed)) }
                    .onFailure { snackString(getString(R.string.update_failed, it.message.orEmpty())) }
                setUpdating(item.key, false)
            }
        }
    }
}
