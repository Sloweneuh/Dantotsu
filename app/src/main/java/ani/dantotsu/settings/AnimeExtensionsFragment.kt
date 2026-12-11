package ani.dantotsu.settings

import android.app.NotificationManager
import android.content.Context
import android.widget.ImageView
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.addons.AddonDownloader
import ani.dantotsu.addons.torrent.TorrentAddonManager
import ani.dantotsu.addons.torrent.TorrentServerService
import ani.dantotsu.others.LanguageMapper
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.util.customAlertDialog
import com.bumptech.glide.Glide
import eu.kanade.tachiyomi.extension.anime.AnimeExtensionManager
import eu.kanade.tachiyomi.extension.anime.model.AnimeExtension
import kotlinx.coroutines.flow.combine
import rx.android.schedulers.AndroidSchedulers
import tachiyomi.core.util.lang.launchIO
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** The anime extensions the repositories offer; see [AvailableExtensionsFragment]. */
class AnimeExtensionsFragment : AvailableExtensionsFragment<AnimeExtension.Available>() {
    private val animeExtensionManager: AnimeExtensionManager = Injekt.get()

    override val entries = combine(
        animeExtensionManager.availableExtensionsFlow,
        animeExtensionManager.installedExtensionsFlow,
    ) { available, installed ->
        val ids = installed.mapTo(HashSet()) { it.pkgName }
        available.filterNot { it.pkgName in ids }
    }

    override val repoPref = PrefName.AnimeExtensionRepos

    override fun row(item: AnimeExtension.Available): Row {
        // Most torrent extensions already say so in their name.
        val torrent = if (item.isTorrent && !item.name.contains("torrent", ignoreCase = true)) {
            getString(R.string.extension_torrent_tag)
        } else ""
        val version = listOf(
            LanguageMapper.getLanguageName(item.lang), item.versionName, torrent, if (item.isNsfw) "(18+)" else "",
        ).filter { it.isNotEmpty() }.joinToString(" ")
        return Row(item.pkgName, item.name, version, item.lang, item.isNsfw)
    }

    override fun bindIcon(view: ImageView, item: AnimeExtension.Available) {
        Glide.with(view).load(item.iconUrl).into(view)
    }

    /**
     * A torrent extension's streams only play through the Torrent add-on, and without it nothing
     * says so until an episode is picked. So before installing one, it offers to set the add-on up
     * too: download it, or switch it on when it's installed but off.
     */
    override fun install(item: AnimeExtension.Available) {
        val pkg = item
        val onStart = { setInstalling(pkg.pkgName, true) }
        if (!isAdded) return
        val torrent = Injekt.get<TorrentAddonManager>()
        if (!pkg.isTorrent || torrent.isAvailable()) {
            installNow(pkg)
            onStart()
            return
        }
        val addonInstalled = torrent.isAvailable(andEnabled = false)
        requireContext().customAlertDialog().apply {
            setTitle(getString(R.string.torrent_extension_needs_addon_title))
            setMessage(
                if (addonInstalled) R.string.torrent_extension_addon_disabled
                else R.string.torrent_extension_addon_missing,
                pkg.name,
            )
            setPosButton(
                getString(
                    if (addonInstalled) R.string.torrent_extension_enable_and_install
                    else R.string.torrent_extension_install_both
                )
            ) {
                // Enabled up front either way: a downloaded add-on starts its server on install.
                PrefManager.setVal(PrefName.TorrentEnabled, true)
                if (addonInstalled) {
                    launchIO { if (!TorrentServerService.isRunning()) TorrentServerService.start() }
                } else {
                    val activity = requireActivity()
                    snackString(getString(R.string.downloading))
                    lifecycleScope.launchIO {
                        AddonDownloader.update(
                            activity = activity,
                            torrent,
                            repo = TorrentAddonManager.REPO,
                            currentVersion = torrent.getVersion() ?: "",
                        )
                    }
                }
                installNow(pkg)
                onStart()
            }
            setNeutralButton(getString(R.string.torrent_extension_install_anyway)) {
                installNow(pkg)
                onStart()
            }
            setNegButton(getString(R.string.cancel))
        }.show()
    }

    private fun installNow(pkg: AnimeExtension.Available) {
        if (!isAdded) return
        val context = requireContext()
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val installerSteps = InstallerSteps(notificationManager, context)
        animeExtensionManager.installExtension(pkg)
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe(
                { installStep -> installerSteps.onInstallStep(installStep) {} },
                { error ->
                    setInstalling(pkg.pkgName, false)
                    installerSteps.onError(error) {}
                },
                {
                    setInstalling(pkg.pkgName, false)
                    installerSteps.onComplete { refilter() }
                }
            )
    }
}
