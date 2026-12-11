package ani.dantotsu.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.media.MediaPanes
import ani.dantotsu.notifications.extension.RefusedExtensionUpdates
import ani.dantotsu.parsers.novel.NovelExtension
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.ViewTheme
import ani.dantotsu.ui.compose.viewItemAnimation
import ani.dantotsu.ui.compose.viewText
import ani.dantotsu.util.Logger
import ani.dantotsu.util.materialDialog
import com.google.android.material.button.MaterialButton
import eu.kanade.tachiyomi.extension.anime.model.AnimeExtension
import eu.kanade.tachiyomi.extension.manga.model.MangaExtension
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The extensions screen's Updates tab: every installed extension with an update, of every kind,
 * each with its own update button, and "Update all" under them.
 */
class ExtensionUpdatesFragment : Fragment() {
    private val skipIcons: Boolean = PrefManager.getVal(PrefName.SkipExtensionIcons)

    private var updates by mutableStateOf<List<UpdateItem>?>(null)
    private var updating by mutableStateOf(emptySet<String>())
    private var updateAll: MaterialButton? = null

    private fun UpdateItem.key() = "$type::$name"

    private fun setUpdating(item: UpdateItem, on: Boolean) {
        updating = if (on) updating + item.key() else updating - item.key()
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { ViewTheme { UpdatesTab() } }
        }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        loadUpdates()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        updateAll = null
    }

    private fun loadUpdates() {
        // runUpdates' tail can run after the view is gone (the flow completes as the scope cancels).
        if (view == null) return
        viewLifecycleOwner.lifecycleScope.launch {
            updates = withContext(Dispatchers.Default) { ExtensionUpdateRunner.pendingUpdates() }
        }
    }

    /** The list with "Update all" under it, or a message where it would be; held to 840dp wide. */
    @Composable
    private fun UpdatesTab() {
        val items = updates ?: return
        val capped = if (MediaPanes.isTwoPane(LocalConfiguration.current)) Modifier.widthIn(max = 840.dp) else Modifier
        Column(
            Modifier.fillMaxSize().padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (items.isEmpty()) {
                Box(capped.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Text(
                        stringResource(R.string.no_updates_available),
                        style = viewText(Fonts.poppins, 16.sp, LocalViewColors.current.onBackground),
                        textAlign = TextAlign.Center,
                    )
                }
                return@Column
            }
            LazyColumn(capped.fillMaxWidth().weight(1f), contentPadding = PaddingValues(bottom = 80.dp)) {
                items(items, key = { it.key() }) { item ->
                    val isUpdating = item.key() in updating
                    UpdateRow(item, isUpdating, viewItemAnimation())
                }
            }
            AndroidView(
                factory = {
                    FrameLayout(it).also { frame ->
                        LayoutInflater.from(it).inflate(R.layout.extension_updates_button, frame, true)
                        updateAll = frame.findViewById<MaterialButton>(R.id.updateAllButton).apply {
                            setOnClickListener { updates?.takeIf { u -> u.isNotEmpty() }?.let(::updateAllExtensions) }
                        }
                    }
                },
                modifier = capped.fillMaxWidth(),
            )
        }
    }

    @Composable
    private fun UpdateRow(item: UpdateItem, isUpdating: Boolean, modifier: Modifier) {
        val versionText = buildString {
            append(item.type)
            append(" • ")
            append(item.versionName)
            // Only when it's actually different: a repo that re-published the same version
            // number would otherwise render "1.4.5 → 1.4.5", which reads as a display bug.
            item.newVersionName?.takeIf { it != item.versionName }?.let {
                append(" → ")
                append(it)
            }
        }
        // A scheduled run already tried this exact version unattended and the system refused
        // it — the system will not silently replace a package this build is not the installer
        // of record for. Marked here so that stays visible after the one-off notification
        // about it is gone; tapping Update below is attended and works regardless.
        val refused = RefusedExtensionUpdates.isRefused(item)
        ExtensionRow(
            modifier,
            onClick = {},
            name = item.name,
            version = if (refused) "$versionText • ${stringResource(R.string.update_needs_confirmation)}" else versionText,
            warning = refused,
            icon = if (!skipIcons && item.icon != null) { view -> view.setImageDrawable(item.icon) } else null,
        ) {
            ExtensionRowButton(R.drawable.ic_round_sync_24, spinning = isUpdating) {
                if (!isUpdating) runUpdates(listOf(item), announceBatch = false)
            }
        }
    }

    private fun updateAllExtensions(items: List<UpdateItem>) {
        requireContext().materialDialog()
            .setTitle(getString(R.string.update_all_extensions))
            .setMessage(getString(R.string.update_extensions_count, items.size))
            .setPositiveButton("Update") { _, _ ->
                // Each row spins itself as its turn comes; this shows the batch as a whole is
                // running, and stops when the flow ends.
                updateAll?.setIconSpinning(true)
                runUpdates(items, announceBatch = true)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /**
     * Runs [items] through the shared runner, spinning each row as its turn comes.
     *
     * Attended: the user is on this screen, so an extension the system will not replace silently
     * gets its confirmation dialog here rather than being reported and skipped.
     *
     * Scoped to the view lifecycle, so leaving the screen stops the sequence — the installs already
     * handed to the service still finish, since that is a foreground service of its own.
     */
    private fun runUpdates(items: List<UpdateItem>, announceBatch: Boolean) {
        viewLifecycleOwner.lifecycleScope.launch {
            ExtensionUpdateRunner.run(items, unattended = false).collect { progress ->
                when (progress) {
                    is ExtensionUpdateRunner.Progress.Started -> setUpdating(progress.item, true)

                    is ExtensionUpdateRunner.Progress.Finished -> {
                        setUpdating(progress.item, false)
                        progress.step.updateResultMessage()?.let {
                            snackString("${getString(it)}: ${progress.item.name}")
                        }
                        loadUpdates()
                    }

                    is ExtensionUpdateRunner.Progress.Failed -> {
                        Logger.log(progress.error)
                        setUpdating(progress.item, false)
                        snackString(
                            "${getString(R.string.update_failed_short)}: " +
                                "${progress.item.name} - ${progress.error.message}"
                        )
                    }
                }
            }

            if (announceBatch) {
                updateAll?.setIconSpinning(false)
                snackString(getString(R.string.all_extensions_updated))
                (activity as? ExtensionsActivity)?.onExtensionUpdatesFinished()
            }
            loadUpdates()
        }
    }
}

sealed class UpdateItem {
    abstract val name: String

    /** The version installed right now. */
    abstract val versionName: String

    /**
     * The version this update would install, or null when the repo entry can't be matched.
     *
     * Nullable rather than defaulted because "we don't know yet" and "it's the same version" are
     * different things, and only the first should make the row fall back to showing one version.
     * The available list is fetched separately from the installed one, so a refresh that hasn't
     * landed — or an extension whose repo was removed — genuinely has no answer here.
     */
    abstract val newVersionName: String?

    abstract val type: String
    abstract val icon: android.graphics.drawable.Drawable?

    /** Where to look the new version up. */
    abstract val pkgName: String

    data class AnimeUpdate(
        val extension: AnimeExtension.Installed,
        override val newVersionName: String? = null,
    ) : UpdateItem() {
        override val name: String get() = extension.name
        override val versionName: String get() = extension.versionName
        override val type: String get() = "Anime"
        override val icon: android.graphics.drawable.Drawable? get() = extension.icon
        override val pkgName: String get() = extension.pkgName
    }

    data class MangaUpdate(
        val extension: MangaExtension.Installed,
        override val newVersionName: String? = null,
    ) : UpdateItem() {
        override val name: String get() = extension.name
        override val versionName: String get() = extension.versionName
        override val type: String get() = "Manga"
        override val icon: android.graphics.drawable.Drawable? get() = extension.icon
        override val pkgName: String get() = extension.pkgName
    }

    data class NovelUpdate(
        val extension: NovelExtension.Installed,
        override val newVersionName: String? = null,
    ) : UpdateItem() {
        override val name: String get() = extension.name
        override val versionName: String get() = extension.versionName
        override val type: String get() = "Novel"
        override val icon: android.graphics.drawable.Drawable? get() = extension.icon
        override val pkgName: String get() = extension.pkgName
    }
}
