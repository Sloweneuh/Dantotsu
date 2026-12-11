package ani.dantotsu.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.ViewTheme
import ani.dantotsu.ui.compose.viewItemAnimation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * An Available tab of the extensions screen: what the user's repositories offer that isn't
 * installed, narrowed by the search box and the language picker, each row with an install button.
 *
 * The anime, manga and novel tabs share all of this; a subclass says where its entries come from
 * and how one is installed.
 */
abstract class AvailableExtensionsFragment<T : Any> : Fragment(), SearchQueryHandler {

    /** One row as drawn, with what the filters look at. */
    protected class Row(
        val key: String,
        val name: String,
        val version: String,
        /** ISO code, as the language picker stores it; null for entries it doesn't narrow. */
        val lang: String?,
        val nsfw: Boolean = false,
        /** A tap anywhere on the row installs, not only on its button. */
        val wholeRowInstalls: Boolean = false,
    )

    /** What can be installed, installed entries already left out, as it changes. */
    protected abstract val entries: Flow<List<T>>

    protected abstract fun row(item: T): Row

    /** Shows [item]'s icon, unless icons are skipped. */
    protected abstract fun bindIcon(view: ImageView, item: T)

    /** Which repository list feeds this tab, for the empty state. */
    protected abstract val repoPref: PrefName

    /**
     * Installs [item]. [setInstalling] spins its button: on once the install really starts
     * (which may wait on a prompt), off when it ends.
     */
    protected abstract fun install(item: T)

    protected val skipIcons: Boolean = PrefManager.getVal(PrefName.SkipExtensionIcons)

    private var rows by mutableStateOf(emptyList<T>())
    private var installing by mutableStateOf(emptySet<String>())
    private var loaded by mutableStateOf(false)
    private val searchQuery = MutableStateFlow("")

    /** Bumped when the filters outside this tab change (the language picker, the 18+ setting). */
    private val refresh = MutableStateFlow(0)

    protected fun setInstalling(key: String, on: Boolean) {
        installing = if (on) installing + key else installing - key
    }

    /** Filters the list again, after an install or a change of language. */
    protected fun refilter() {
        refresh.value++
    }

    private fun filtered(items: List<T>, query: String): List<T> {
        val lang: String = PrefManager.getVal(PrefName.LangSort)
        val nsfw: Boolean = PrefManager.getVal(PrefName.NSFWExtension)
        return items.filter {
            val row = row(it)
            (query.isEmpty() || row.name.contains(query, ignoreCase = true)) &&
                (lang == "all" || row.lang == null || row.lang == lang) &&
                (nsfw || !row.nsfw)
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        lifecycleScope.launch {
            combine(entries, searchQuery, refresh) { items, query, _ -> filtered(items, query) }
                .collectLatest {
                    rows = it
                    loaded = true
                }
        }
        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { ViewTheme { AvailableList() } }
        }
    }

    override fun updateContentBasedOnQuery(query: String?) {
        searchQuery.value = query.orEmpty()
    }

    override fun notifyDataChanged() = refilter()

    @Composable
    private fun AvailableList() {
        ExtensionsTab(
            empty = loaded && rows.isEmpty(),
            showEmpty = {
                // "Nothing matches" only when the user narrowed the list; otherwise why it's empty.
                it.showExtensionsEmpty(
                    filtered = searchQuery.value.isNotEmpty() || isLanguageFiltered(),
                    installed = false,
                    repoPref = repoPref,
                )
            },
        ) { modifier ->
            LazyColumn(modifier) {
                items(rows, key = { row(it).key }) { item ->
                    val row = row(item)
                    AvailableRow(item, row, row.key in installing, viewItemAnimation())
                }
            }
        }
    }

    /** A row as item_extension_all drew it: icon, name and version, then the install button. */
    @Composable
    private fun AvailableRow(item: T, row: Row, isInstalling: Boolean, modifier: Modifier) {
        Row(
            modifier
                .fillMaxWidth()
                .then(
                    if (row.wholeRowInstalls) Modifier.clickable(indication = null, interactionSource = null) { install(item) }
                    else Modifier
                )
                .padding(vertical = 10.dp),
            verticalAlignment = ViewCenter,
        ) {
            ExtensionIcon(endMargin = 3.dp) { if (!skipIcons) bindIcon(it, item) }
            ExtensionTexts(row.name, row.version)
            // Installing, the button turns into a turning sync icon: a turn a second.
            val angle = if (isInstalling) {
                rememberInfiniteTransition(label = "install").animateFloat(
                    0f, 360f, infiniteRepeatable(tween(1000, easing = LinearEasing), RepeatMode.Restart), label = "install",
                ).value
            } else 0f
            Image(
                painterResource(if (isInstalling) R.drawable.ic_round_sync_24 else R.drawable.ic_round_download_24),
                contentDescription = null,
                colorFilter = ColorFilter.tint(LocalViewColors.current.onBackground),
                modifier = Modifier
                    .rotate(angle)
                    .clickable(enabled = !isInstalling, indication = null, interactionSource = null) { install(item) },
            )
        }
    }
}
