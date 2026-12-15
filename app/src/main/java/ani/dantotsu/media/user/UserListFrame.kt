package ani.dantotsu.media.user

import android.view.View
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import ani.dantotsu.databinding.ActivityListBinding
import ani.dantotsu.ui.compose.SharedAxisPager
import ani.dantotsu.ui.compose.SharedAxisTabStrip
import ani.dantotsu.ui.compose.SharedAxisTabsState
import ani.dantotsu.ui.compose.TabStripStyle
import ani.dantotsu.ui.compose.ViewTheme
import ani.dantotsu.ui.compose.intoLeaf
import ani.dantotsu.ui.compose.rememberSharedAxisTabsState
import ani.dantotsu.ui.compose.themeColor

/** A tab of the list screen or the calendar; see [ListPage] and [MUOnlyListPage]. */
interface UserListPage {
    val view: View
    fun scrollToTop()
    fun randomOptionClick()
    fun dispose()
}

/**
 * A tab: [tag] identifies it across rebuilds (its page is kept while a tab with the same tag is
 * there), [label] is what the strip shows, and [create] makes its page the first time it shows.
 */
class UserListTab(val tag: String, val label: String, val create: () -> UserListPage)

/**
 * The list screen's and the calendar's frame (activity_list): the bar with its search field and
 * filter chips, the tab strip and the pages under it, the spinner and the empty state. The tab set
 * changes as data arrives; pages whose tab stays keep their views, and so their scroll positions.
 */
class UserListFrame(private val activity: AppCompatActivity, val binding: ActivityListBinding) {
    /** The tabs shown, and the one each new set of them opens on. */
    private class Tabs(val tabs: List<UserListTab>, val initial: Int)

    private var tabs by mutableStateOf(Tabs(emptyList(), 0))
    private var labels by mutableStateOf<List<String>>(emptyList())
    private val pages = HashMap<String, UserListPage>()
    private val leaves = HashMap<String, FrameLayout>()
    private var state: SharedAxisTabsState? = null

    /** The tab showing, by index, once the pager settles on it (also when a new set opens). */
    var onSettled: ((Int) -> Unit)? = null

    /** Padding at the bottom and top, for the system bars; set by the activity's insets. */
    var bottomInset by mutableIntStateOf(0)

    val view: ComposeView

    init {
        // Moved out in onCreate, so the activity can set them up before composition runs.
        val header = binding.listAppBar.intoLeaf()
        val progress = binding.listProgressBar.intoLeaf()
        val empty = binding.listEmptyState.root.intoLeaf()
        view = ComposeView(activity).apply {
            setContent { ViewTheme { Screen(header, progress, empty) } }
        }
        activity.setContentView(view)
    }

    val tabCount get() = tabs.tabs.size

    /** The tab showing now, or the one a tap is switching to. */
    val currentIndex: Int get() = state?.selected ?: tabs.initial

    fun tagAt(index: Int): String? = tabs.tabs.getOrNull(index)?.tag

    fun labelAt(index: Int): String? = labels.getOrNull(index)

    /** The current tab's page, if it has been made. */
    val currentPage: UserListPage? get() = tagAt(currentIndex)?.let { pages[it] }

    /**
     * Shows a new tab set, opening on [select]; pages of tabs no longer there are dropped. Pages,
     * and the pager with them, start over only when the set really changed.
     */
    fun setTabs(newTabs: List<UserListTab>, select: Int) {
        val tags = newTabs.map { it.tag }.toSet()
        (pages.keys - tags).forEach { tag ->
            pages.remove(tag)?.dispose()
            leaves.remove(tag)
        }
        labels = newTabs.map { it.label }
        tabs = Tabs(newTabs, select.coerceIn(0, (newTabs.size - 1).coerceAtLeast(0)))
    }

    /** New labels (counts) for the same tabs. */
    fun relabel(newLabels: List<String>) {
        labels = newLabels
    }

    /** Takes every tab and page away, as a reload does. */
    fun clear() = setTabs(emptyList(), 0)

    private fun leaf(tab: UserListTab): FrameLayout = leaves.getOrPut(tab.tag) {
        val page = pages.getOrPut(tab.tag) { tab.create() }
        FrameLayout(activity).apply { addView(page.view) }
    }

    @Composable
    private fun Screen(header: View, progress: View, empty: View) {
        val current = tabs
        Box(Modifier.fillMaxSize()) {
            AndroidView({ progress }, Modifier.align(Alignment.Center))
            Column(Modifier.fillMaxSize().padding(bottom = with(androidx.compose.ui.platform.LocalDensity.current) { bottomInset.toDp() })) {
                AndroidView({ header }, Modifier.fillMaxWidth())
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (current.tabs.isNotEmpty()) key(current) {
                        val pager = rememberPagerState(current.initial) { current.tabs.size }
                        val tabsState = rememberSharedAxisTabsState(pager)
                        state = tabsState
                        LaunchedEffect(tabsState) {
                            snapshotFlow { pager.settledPage }.collect { onSettled?.invoke(it) }
                        }
                        Column(Modifier.fillMaxSize()) {
                            val surface = themeColor(com.google.android.material.R.attr.colorSurface)
                            SharedAxisTabStrip(
                                tabsState,
                                labels,
                                Modifier.background(surface),
                                TabStripStyle(
                                    contentStart = 32.dp,
                                    tabPadding = 16.dp,
                                    selectedColor = themeColor(androidx.appcompat.R.attr.colorPrimary),
                                    unselectedColor = themeColor(com.google.android.material.R.attr.colorOutline),
                                    divider = false,
                                ),
                                onReselect = { currentPage?.scrollToTop() },
                            )
                            SharedAxisPager(
                                tabsState,
                                Modifier.weight(1f).fillMaxWidth(),
                                key = { current.tabs[it].tag },
                            ) { index ->
                                val tab = current.tabs[index]
                                AndroidView({ leaf(tab) }, Modifier.fillMaxSize())
                            }
                        }
                    } else {
                        state = null
                        // Only while there are no tabs: a leaf over the pages would take their touches.
                        AndroidView({ empty }, Modifier.fillMaxSize())
                    }
                }
            }
        }
    }
}
