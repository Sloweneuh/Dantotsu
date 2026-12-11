package ani.dantotsu.settings

import android.app.NotificationManager
import android.content.Context
import android.widget.ImageView
import ani.dantotsu.others.LanguageMapper
import ani.dantotsu.settings.saving.PrefName
import com.bumptech.glide.Glide
import eu.kanade.tachiyomi.extension.manga.MangaExtensionManager
import eu.kanade.tachiyomi.extension.manga.model.MangaExtension
import kotlinx.coroutines.flow.combine
import rx.android.schedulers.AndroidSchedulers
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** The manga extensions the repositories offer; see [AvailableExtensionsFragment]. */
class MangaExtensionsFragment : AvailableExtensionsFragment<MangaExtension.Available>() {
    private val mangaExtensionManager: MangaExtensionManager = Injekt.get()

    override val entries = combine(
        mangaExtensionManager.availableExtensionsFlow,
        mangaExtensionManager.installedExtensionsFlow,
    ) { available, installed ->
        val ids = installed.mapTo(HashSet()) { it.pkgName }
        available.filterNot { it.pkgName in ids }
    }

    override val repoPref = PrefName.MangaExtensionRepos

    override fun row(item: MangaExtension.Available) = Row(
        item.pkgName, item.name,
        "${LanguageMapper.getLanguageName(item.lang)} ${item.versionName} ${if (item.isNsfw) "(18+)" else ""}",
        item.lang, item.isNsfw,
    )

    override fun bindIcon(view: ImageView, item: MangaExtension.Available) {
        Glide.with(view).load(item.iconUrl).into(view)
    }

    override fun install(item: MangaExtension.Available) {
        if (!isAdded) return
        setInstalling(item.pkgName, true)
        val context = requireContext()
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val installerSteps = InstallerSteps(notificationManager, context)
        mangaExtensionManager.installExtension(item)
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe(
                { installStep -> installerSteps.onInstallStep(installStep) {} },
                { error ->
                    setInstalling(item.pkgName, false)
                    installerSteps.onError(error) {}
                },
                {
                    setInstalling(item.pkgName, false)
                    installerSteps.onComplete { refilter() }
                }
            )
    }
}
