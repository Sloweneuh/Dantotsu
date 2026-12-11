package ani.dantotsu.settings

import android.content.Intent
import android.widget.ImageView
import androidx.core.view.isGone
import androidx.core.view.isVisible
import ani.dantotsu.R
import ani.dantotsu.connections.crashlytics.CrashlyticsInterface
import ani.dantotsu.others.LanguageMapper.Companion.getLanguageName
import ani.dantotsu.parsers.AnimeSources
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.util.Logger
import eu.kanade.tachiyomi.animesource.ConfigurableAnimeSource
import eu.kanade.tachiyomi.extension.InstallStep
import eu.kanade.tachiyomi.extension.anime.AnimeExtensionManager
import eu.kanade.tachiyomi.extension.anime.model.AnimeExtension
import rx.android.schedulers.AndroidSchedulers
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** The installed anime extensions; see [InstalledExtensionsFragment]. */
class InstalledAnimeExtensionsFragment : InstalledExtensionsFragment<AnimeExtension.Installed>() {
    private val manager: AnimeExtensionManager = Injekt.get()

    override val installed get() = manager.installedExtensionsFlow
    override fun installedNow() = manager.installedExtensionsFlow.value

    override fun row(item: AnimeExtension.Installed) = Row(
        key = item.pkgName,
        name = item.name,
        version = "${getLanguageName(item.lang)} ${item.versionName} ${if (item.isNsfw) "(18+)" else ""}",
        obsolete = item.isObsolete,
        hasUpdate = item.hasUpdate,
        hasSettings = item.sources.filterIsInstance<ConfigurableAnimeSource>().isNotEmpty(),
    )

    override fun bindIcon(view: ImageView, item: AnimeExtension.Installed) = view.setImageDrawable(item.icon)

    override fun pinned() = AnimeSources.pinnedAnimeSources

    override fun saveOrder(names: List<String>) {
        PrefManager.setVal(PrefName.AnimeSourcesOrder, names)
        AnimeSources.pinnedAnimeSources = names
        AnimeSources.performReorderAnimeSources()
    }

    override fun packages(items: List<AnimeExtension.Installed>) = items.map { it.pkgName }

    override fun onOpen(item: AnimeExtension.Installed) {
        startActivity(
            Intent(requireContext(), ExtensionBrowseActivity::class.java)
                .putExtra(ExtensionBrowseActivity.EXTRA_PKG, item.pkgName)
                .putExtra(ExtensionBrowseActivity.EXTRA_TYPE, ExtensionBrowseActivity.TYPE_ANIME)
        )
    }

    override fun onSettings(item: AnimeExtension.Installed) {
        val allSettings = item.sources.filterIsInstance<ConfigurableAnimeSource>()
        // When the preferences close, the extensions screen comes back as it was.
        val changeAction: (() -> Unit)? = {
            val activity = requireActivity() as ExtensionsActivity
            activity.findViewById<androidx.viewpager2.widget.ViewPager2>(R.id.viewPager).isVisible = true
            activity.findViewById<com.google.android.material.tabs.TabLayout>(R.id.tabLayout).isVisible = true
            activity.findViewById<com.google.android.material.textfield.TextInputLayout>(R.id.searchView).isVisible = true
            activity.findViewById<android.widget.ImageView>(R.id.languageselect).isVisible = true
            activity.findViewById<android.widget.TextView>(R.id.extensions).text = getString(R.string.extensions)
            activity.findViewById<android.widget.FrameLayout>(R.id.fragmentExtensionsContainer).isGone = true
        }
        ExtensionSettingsOpener.openConfigurableSourcePreferences(requireActivity(), allSettings, changeAction)
    }

    override fun onUninstall(item: AnimeExtension.Installed) {
        if (!isAdded) return
        uninstallConfirmation.onUninstallRequested(item.pkgName)
        manager.uninstallExtension(item.pkgName)
    }

    override fun onUpdate(item: AnimeExtension.Installed) {
        if (!isAdded) return
        if (!item.hasUpdate) {
            snackString(getString(R.string.no_update_available))
            return
        }
        var lastStep: InstallStep? = null
        setUpdating(item.pkgName, true)
        manager.updateExtension(item)
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe(
                { step -> lastStep = step },
                { error ->
                    Injekt.get<CrashlyticsInterface>().logException(error)
                    Logger.log(error)
                    setUpdating(item.pkgName, false)
                    snackString(getString(R.string.update_failed, error.message))
                },
                {
                    setUpdating(item.pkgName, false)
                    lastStep.updateResultMessage()?.let { snackString(getString(it)) }
                }
            )
    }
}
