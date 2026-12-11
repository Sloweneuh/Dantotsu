package ani.dantotsu.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.databinding.LayoutSearchEmptyStateBinding
import ani.dantotsu.media.MediaPanes
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.ViewTheme
import ani.dantotsu.ui.compose.reorderable
import ani.dantotsu.ui.compose.reorderableItem
import ani.dantotsu.ui.compose.rememberReorderState
import ani.dantotsu.ui.compose.viewText
import ani.dantotsu.util.hideEmptyState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * An Installed tab of the extensions screen: the installed sources of one kind, in the user's
 * order (long-press a row and drag to change it), each with update, uninstall and settings
 * buttons. The search box filters by name.
 *
 * The anime, manga and novel tabs share all of this; a subclass says where its sources come from
 * and what the buttons do.
 */
abstract class InstalledExtensionsFragment<T : Any> : Fragment(), SearchQueryHandler {

    /** One row as drawn. */
    protected class Row(
        val key: String,
        val name: String,
        val version: String,
        val obsolete: Boolean,
        val hasUpdate: Boolean,
        val hasSettings: Boolean,
    )

    /** The installed sources, as they change. */
    protected abstract val installed: Flow<List<T>>

    /** The installed sources now. */
    protected abstract fun installedNow(): List<T>

    protected abstract fun row(item: T): Row

    /** Shows [item]'s icon, unless icons are skipped. */
    protected abstract fun bindIcon(view: ImageView, item: T)

    /** The names in the user's order; sources not in it follow. */
    protected abstract fun pinned(): List<String>

    /** Saves [names] as the user's order. */
    protected abstract fun saveOrder(names: List<String>)

    /** Package names of what the system uninstalls, for [uninstallConfirmation]. */
    protected abstract fun packages(items: List<T>): List<String>

    protected abstract fun onOpen(item: T)
    protected abstract fun onSettings(item: T)
    protected abstract fun onUninstall(item: T)
    protected abstract fun onUpdate(item: T)

    protected val skipIcons: Boolean = PrefManager.getVal(PrefName.SkipExtensionIcons)

    protected val uninstallConfirmation = UninstallConfirmation {
        snackString(getString(R.string.extension_uninstalled))
    }

    private val rows = mutableStateListOf<T>()
    private var updating by mutableStateOf(emptySet<String>())
    private var searchQuery by mutableStateOf("")

    /** Whether the installed sources have been heard from: until then, no empty state either. */
    private var loaded by mutableStateOf(false)

    /** Spins [key]'s update button for as long as its update is in flight. */
    protected fun setUpdating(key: String, on: Boolean) {
        updating = if (on) updating + key else updating - key
    }

    private fun sorted(items: List<T>): List<T> {
        val byName = items.associateBy { row(it).name }
        val pinned = pinned()
        return pinned.mapNotNull { byName[it] } + items.filter { row(it).name !in pinned }
    }

    private fun show(items: List<T>) {
        val query = searchQuery.lowercase(Locale.ROOT)
        val shown = sorted(items).filter { row(it).name.lowercase(Locale.ROOT).contains(query) }
        loaded = true
        if (shown != rows.toList()) {
            rows.clear()
            rows += shown
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        lifecycleScope.launch {
            installed.collect { items ->
                uninstallConfirmation.onInstalledPackagesChanged(packages(items))
                if (isResumed) uninstallConfirmation.flush()
                show(items)
            }
        }
        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { ViewTheme { InstalledList() } }
        }
    }

    override fun onResume() {
        super.onResume()
        // A confirmed uninstall usually lands while the system dialog is still in front.
        uninstallConfirmation.flush()
    }

    override fun updateContentBasedOnQuery(query: String?) {
        // Kept so the empty state can tell "nothing matches what you typed" from "there is nothing".
        searchQuery = query.orEmpty()
        show(installedNow())
    }

    override fun notifyDataChanged() {}

    /** The list, in a wide window held to 840dp, or the empty state in its place. */
    @Composable
    private fun InstalledList() {
        val reorder = rememberReorderState(
            onMove = { from, to -> rows.add(to, rows.removeAt(from)) },
            onDrop = { saveOrder(rows.map { row(it).name }) },
        )
        val capped = if (MediaPanes.isTwoPane(LocalConfiguration.current)) Modifier.widthIn(max = 840.dp) else Modifier
        Box(Modifier.fillMaxSize().padding(horizontal = 16.dp), contentAlignment = Alignment.TopCenter) {
            LazyColumn(capped.fillMaxSize().reorderable(reorder), state = reorder.listState) {
                items(rows, key = { row(it).key }) { item ->
                    val row = row(item)
                    ExtensionRow(item, row, row.key in updating, reorderableItem(reorder, row.key))
                }
            }
            // Installed sources are never filtered by language, only by the search box.
            if (loaded && rows.isEmpty()) AndroidView(
                factory = {
                    FrameLayout(it).also { frame -> LayoutSearchEmptyStateBinding.inflate(LayoutInflater.from(it), frame, true) }
                },
                update = { frame ->
                    val b = LayoutSearchEmptyStateBinding.bind(frame.getChildAt(0))
                    b.showExtensionsEmpty(filtered = searchQuery.isNotEmpty(), installed = true)
                },
                onReset = { LayoutSearchEmptyStateBinding.bind(it.getChildAt(0)).hideEmptyState() },
                modifier = capped.fillMaxSize(),
            )
        }
    }

    /** A row as item_extension drew it: drag mark, icon, name and version, then its buttons. */
    @Composable
    private fun ExtensionRow(item: T, row: Row, isUpdating: Boolean, modifier: Modifier) {
        val colors = LocalViewColors.current
        Row(
            modifier
                .fillMaxWidth()
                .clickable { onOpen(item) }
                .padding(vertical = 10.dp),
            verticalAlignment = ViewCenter,
        ) {
            Image(
                painterResource(R.drawable.ic_round_equal_24),
                contentDescription = null,
                modifier = Modifier.startMargin((-10).dp).padding(end = 3.dp).size(40.dp, 24.dp),
            )
            AndroidView(
                factory = { ImageView(it) },
                update = { if (!skipIcons) bindIcon(it, item) },
                modifier = Modifier.padding(end = 9.dp).size(40.dp),
            )
            Column(Modifier.weight(1f)) {
                Text(row.name, style = viewText(Fonts.poppinsSemiBold, 15.sp, colors.textPrimary))
                val version = if (row.obsolete) "${row.version} • ${getString(R.string.obsolete_extension)}" else row.version
                Text(
                    version,
                    style = viewText(
                        Fonts.poppinsSemiBold, 10.sp,
                        if (row.obsolete) colorResource(R.color.warning) else colors.textPrimary,
                    ),
                )
            }
            if (row.hasUpdate) RowButton(R.drawable.ic_round_sync_24, spinning = isUpdating) {
                if (!isUpdating) onUpdate(item)
            }
            RowButton(R.drawable.ic_round_delete_24) { onUninstall(item) }
            // Nothing to configure: dimmed and off rather than there to be tapped for a toast.
            RowButton(R.drawable.ic_round_more_vert_24, enabled = row.hasSettings) { onSettings(item) }
        }
    }

    @Composable
    private fun RowButton(icon: Int, spinning: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
        val angle = if (spinning) {
            // As res/anim/rotate_indefinite: a turn backwards every 700ms.
            rememberInfiniteTransition(label = "spin").animateFloat(
                0f, -360f, infiniteRepeatable(tween(700, easing = LinearEasing), RepeatMode.Restart), label = "spin",
            ).value
        } else 0f
        Image(
            painterResource(icon),
            contentDescription = null,
            colorFilter = ColorFilter.tint(LocalViewColors.current.onBackground),
            modifier = Modifier
                .padding(end = 10.dp)
                .alpha(if (enabled) 1f else 0.4f)
                .rotate(angle)
                .clickable(enabled = enabled, indication = null, interactionSource = null, onClick = onClick),
        )
    }
}

/** A start margin, which (unlike padding) may be negative and pull the view and those after it in. */
private fun Modifier.startMargin(margin: Dp) = layout { measurable, constraints ->
    val m = margin.roundToPx()
    val placeable = measurable.measure(constraints)
    layout((placeable.width + m).coerceAtLeast(0), placeable.height) { placeable.place(m, 0) }
}
