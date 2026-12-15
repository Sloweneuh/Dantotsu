package ani.dantotsu.download

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.databinding.DownloadHeaderBinding
import ani.dantotsu.download.manage.DownloadManagementPage
import ani.dantotsu.download.manage.DownloadQueuePage
import ani.dantotsu.initActivity
import ani.dantotsu.media.MediaPanes
import ani.dantotsu.navBarHeight
import ani.dantotsu.settings.SettingsRouter
import ani.dantotsu.settings.bindQuickSettings
import ani.dantotsu.statusBarHeight
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.compose.SharedAxisPager
import ani.dantotsu.ui.compose.ViewTheme
import ani.dantotsu.ui.compose.rememberSharedAxisTabsState
import ani.dantotsu.util.LauncherWrapper
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import nl.joery.animatedbottombar.AnimatedBottomBar

/** Downloads: the Queue and Manage tabs, and the download settings panel over them. */
class DownloadActivity : AppCompatActivity() {
    lateinit var launcher: LauncherWrapper
    private lateinit var headerLeaf: FrameLayout
    private lateinit var bar: AnimatedBottomBar
    private lateinit var settingsContainer: FrameLayout

    // Made when first shown, as the pager's fragments were.
    private val queuePage by lazy { DownloadQueuePage(this) }
    private val managePage by lazy { DownloadManagementPage(this) }
    private val pageLeaves = HashMap<Int, FrameLayout>()

    private var selected by mutableStateOf(0)
    private var settingsShown by mutableStateOf(false)
    private var switchTo: (Int) -> Unit = {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        launcher = LauncherWrapper(this, ActivityResultContracts.OpenDocumentTree())

        // Made here, not in composition, so each is set up once.
        headerLeaf = FrameLayout(this)
        val header = DownloadHeaderBinding.inflate(layoutInflater, headerLeaf, true)
        header.downloadBack.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        header.quickSettings.bindQuickSettings(this)
        header.downloadSettingsButton.setOnClickListener {
            if (settingsShown) onBackPressedDispatcher.onBackPressed() else showDownloadSettingsPanel()
        }
        settingsContainer = FrameLayout(this).apply { id = R.id.downloadSettingsContainer }

        bar = layoutInflater.inflate(R.layout.download_nav_bar, FrameLayout(this), false) as AnimatedBottomBar
        bar.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        bar.addTab(
            bar.createTab(
                R.drawable.ic_round_cloud_download_outline_24, R.string.download_queue, R.id.downloadQueueTab
            )
        )
        bar.addTab(
            bar.createTab(
                R.drawable.ic_round_library_books_24,
                R.string.download_management,
                R.id.downloadManageTab
            )
        )
        bar.setOnTabSelectListener(object : AnimatedBottomBar.OnTabSelectListener {
            override fun onTabSelected(
                lastIndex: Int,
                lastTab: AnimatedBottomBar.Tab?,
                newIndex: Int,
                newTab: AnimatedBottomBar.Tab
            ) {
                switchTo(newIndex)
            }
        })

        lifecycleScope.launch {
            FailedDownloads.items.collectLatest { failed ->
                if (failed.isEmpty()) bar.clearBadgeAtTabIndex(0)
                else bar.setBadgeAtTabIndex(0, AnimatedBottomBar.Badge(failed.size.toString()))
            }
        }

        selected = intent.getIntExtra("tab", 0).coerceIn(0, 1)
        bar.selectTabAt(selected)

        setContentView(ComposeView(this).apply {
            setContent { ViewTheme { Screen() } }
        })

        // Settings search lands here for settings that live in the panel below (as opposed to
        // the download location, which stays inline on the Manage tab) — open it automatically.
        val anchorTitle = intent.getIntExtra(SettingsRouter.EXTRA_ANCHOR_TITLE, 0)
        // Posted: the panel's container is placed by the composition, once the window attaches.
        if (anchorTitle in PANEL_SETTING_TITLES) window.decorView.post { showDownloadSettingsPanel() }
    }

    @Composable
    private fun Screen() {
        val density = LocalDensity.current
        // A wide window holds the header, bar and panel to a readable width; the pages cap their own.
        val capped = if (MediaPanes.isTwoPane(LocalConfiguration.current)) Modifier.widthIn(max = 840.dp) else Modifier
        val pager = rememberPagerState(selected) { 2 }
        val tabsState = rememberSharedAxisTabsState(pager)
        val travel = with(density) { 30.dp.toPx() }
        switchTo = { tabsState.switchTo(it, travel) }
        LaunchedEffect(pager) {
            snapshotFlow { pager.currentPage }.collect {
                if (it != selected) {
                    selected = it
                    bar.selectTabAt(it)
                }
                if (it == 1) managePage.onShown()
            }
        }
        Column(
            Modifier
                .fillMaxSize()
                .padding(
                    top = with(density) { statusBarHeight.toDp() },
                    bottom = with(density) { navBarHeight.toDp() },
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AndroidView({ headerLeaf }, capped.fillMaxWidth())
            // Hidden rather than left out, so the bar keeps its state and the panel's fragment its container.
            val shown = !settingsShown
            AndroidView(
                { bar },
                (if (shown) capped.fillMaxWidth().height(72.dp) else Modifier.size(0.dp)),
                update = { it.visibility = if (shown) View.VISIBLE else View.GONE },
            )
            if (shown) SharedAxisPager(tabsState, Modifier.weight(1f).fillMaxWidth()) { index ->
                AndroidView({ pageLeaf(index) }, Modifier.fillMaxSize())
            }
            AndroidView(
                { settingsContainer },
                if (shown) Modifier.size(0.dp) else capped.weight(1f).fillMaxWidth(),
                update = { it.visibility = if (shown) View.GONE else View.VISIBLE },
            )
        }
    }

    private fun pageLeaf(index: Int) = pageLeaves.getOrPut(index) {
        FrameLayout(this).apply {
            val view = if (index == 0) queuePage.view else managePage.view
            (view.parent as? ViewGroup)?.removeView(view)
            addView(view, FrameLayout.LayoutParams(-1, -1))
        }
    }

    override fun onResume() {
        super.onResume()
        // The Manage tab reloaded on each resume while it was the tab showing.
        if (selected == 1 && pageLeaves.containsKey(1)) managePage.onShown()
    }

    private fun showDownloadSettingsPanel() {
        val fragment = DownloadSettingsFragment().getInstance {
            settingsShown = false
        }
        settingsShown = true
        supportFragmentManager.beginTransaction()
            .setCustomAnimations(R.anim.slide_up, R.anim.slide_down, R.anim.slide_up, R.anim.slide_down)
            .replace(R.id.downloadSettingsContainer, fragment)
            .addToBackStack(null)
            .commit()
    }

    companion object {
        /** Titles of settings-search entries that live in [showDownloadSettingsPanel]. */
        private val PANEL_SETTING_TITLES = setOf(
            R.string.download_manager_select,
            R.string.allow_metered_downloads,
            R.string.purge_anime_downloads,
            R.string.purge_manga_downloads,
            R.string.purge_novel_downloads,
        )
    }
}
