package ani.dantotsu.profile.activity

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.initActivity
import ani.dantotsu.media.MediaPanes
import ani.dantotsu.profile.activity.ActivityFeed.ActivityType
import ani.dantotsu.profile.notification.HeaderAction
import ani.dantotsu.profile.notification.NavBarSlot
import ani.dantotsu.profile.notification.ScreenHeader
import ani.dantotsu.profile.notification.quickSettingsLeaf
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.compose.SharedAxisPager
import ani.dantotsu.ui.compose.ViewTheme
import ani.dantotsu.ui.compose.rememberSharedAxisTabsState
import ani.dantotsu.util.ActivityMarkdownCreator
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import kotlinx.coroutines.launch
import nl.joery.animatedbottombar.AnimatedBottomBar

/** The activity screen: the Following and Global feeds, or one activity opened on its own. */
class FeedActivity : AppCompatActivity() {
    private var selected: Int = 0
    lateinit var navBar: AnimatedBottomBar
    private lateinit var feeds: List<ActivityFeed>
    private lateinit var quickSettings: View
    private var newActivity: ExtendedFloatingActionButton? = null

    /** Whether the Following feed leaves out the signed-in account's own posts. */
    private var hideOwn by mutableStateOf(PrefManager.getVal<Boolean>(PrefName.HideOwnActivityFromFeed))

    /** Moves the pages to the tab the bar picked; set once the pages are composed. */
    private var switchTo: (Int) -> Unit = {}

    /** Reloads the Following feed; set once the pages are composed. */
    private var reloadFollowing: () -> Unit = {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)

        val getOne = intent.getIntExtra("activityId", -1)
        feeds = if (getOne != -1) {
            listOf(ActivityFeed(this, ActivityType.ONE, activityId = getOne))
        } else {
            listOf(ActivityFeed(this, ActivityType.USER), ActivityFeed(this, ActivityType.GLOBAL))
        }

        navBar = layoutInflater.inflate(R.layout.notification_nav_bar, FrameLayout(this), false) as AnimatedBottomBar
        listOf(
            Pair(R.drawable.ic_round_person_24, "Following"),
            Pair(R.drawable.ic_round_language_24, "Global"),
        ).forEach { (icon, title) -> navBar.addTab(navBar.createTab(icon, title)) }
        navBar.selectTabAt(selected)
        navBar.setOnTabSelectListener(object : AnimatedBottomBar.OnTabSelectListener {
            override fun onTabSelected(
                lastIndex: Int,
                lastTab: AnimatedBottomBar.Tab?,
                newIndex: Int,
                newTab: AnimatedBottomBar.Tab
            ) {
                selected = newIndex
                switchTo(newIndex)
            }
        })

        quickSettings = quickSettingsLeaf(this)

        // Writing a post of one's own, from the feed it will appear in.
        if (getOne == -1 && Anilist.userid != null) {
            val frame = FrameLayout(this)
            newActivity = (layoutInflater.inflate(R.layout.feed_new_activity_button, frame, true) as FrameLayout)
                .getChildAt(0) as ExtendedFloatingActionButton
            newActivity?.setOnClickListener {
                reloadOnReturn = true
                startActivity(Intent(this, ActivityMarkdownCreator::class.java).putExtra("type", "activity"))
            }
        }

        setContentView(ComposeView(this).apply {
            setContent { ViewTheme { Screen(single = getOne != -1) } }
        })
    }

    @Composable
    private fun Screen(single: Boolean) {
        val density = LocalDensity.current
        val capped = if (MediaPanes.isTwoPane(LocalConfiguration.current)) Modifier.widthIn(max = 840.dp) else Modifier
        val pager = rememberPagerState(selected) { feeds.size }
        val tabsState = rememberSharedAxisTabsState(pager)
        val travel = with(density) { 30.dp.toPx() }
        switchTo = { tabsState.switchTo(it, travel) }
        val scope = rememberCoroutineScope()
        reloadFollowing = { scope.launch { feeds.first().load() } }
        // Real insets rather than the statusBarHeight/navBarHeight globals: those are only filled
        // in once another activity's initActivity() has run in this task, and a widget's header tap
        // opens this screen first. The cutout too, for immersive mode, where the status bar's is 0.
        val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()
        Column(
            Modifier
                .fillMaxSize()
                .padding(bottom = insets.calculateBottomPadding())
        ) {
            ScreenHeader(
                title = stringResource(R.string.activities),
                top = insets.calculateTopPadding(),
                capped = capped,
                onBack = { onBackPressedDispatcher.onBackPressed() },
                // Hides the signed-in account's own posts from the Following tab; a single activity
                // has none to hide.
                action = if (single) null else HeaderAction(
                    R.drawable.ic_round_visibility_off_outline_white_24,
                    stringResource(R.string.widget_hide_own_activity),
                    alpha = if (hideOwn) 1f else 0.33f,
                ) {
                    hideOwn = !hideOwn
                    PrefManager.setVal(PrefName.HideOwnActivityFromFeed, hideOwn)
                    reloadFollowing()
                },
                quickSettings = quickSettings,
            )
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                SharedAxisPager(
                    tabsState,
                    Modifier.fillMaxSize(),
                    userScrollEnabled = false,
                ) { index ->
                    ActivityFeedPage(feeds[index], capped, onScrolled = ::onFeedScrolled)
                }
                newActivity?.let { button ->
                    AndroidView(
                        factory = { button.parent as View },
                        modifier = Modifier.align(Alignment.BottomEnd),
                    )
                }
            }
            NavBarSlot(navBar.takeUnless { single }, capped)
        }
    }

    /** Back from writing a post: the composer only finishes once it's posted, so it's there now. */
    private var reloadOnReturn = false

    override fun onResume() {
        super.onResume()
        navBar.selectTabAt(selected)
        if (reloadOnReturn) {
            reloadOnReturn = false
            reloadFollowing()
        }
    }

    /** The feed scrolled by [dy]: the post button folds to its icon going down, opens going up. */
    private fun onFeedScrolled(dy: Float) {
        val button = newActivity ?: return
        if (dy > 8) button.shrink() else if (dy < -8) button.extend()
    }
}
