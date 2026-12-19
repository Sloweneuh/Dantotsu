package ani.dantotsu.profile.notification

import android.content.Intent
import android.os.Bundle

import android.view.View
import android.widget.CheckBox
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import ani.dantotsu.R
import ani.dantotsu.initActivity
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.media.MediaPanes
import ani.dantotsu.navBarHeight
import ani.dantotsu.notifications.NotificationReadState
import ani.dantotsu.profile.ProfileActivity
import ani.dantotsu.profile.activity.FeedActivity
import ani.dantotsu.settings.NotificationSection
import ani.dantotsu.settings.notificationSettingsIntent
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.statusBarHeight
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.compose.SharedAxisPager
import ani.dantotsu.ui.compose.ViewTheme
import ani.dantotsu.ui.compose.rememberSharedAxisTabsState
import com.google.android.material.button.MaterialButton
import ani.dantotsu.ui.compose.AnimatedTabBar
import ani.dantotsu.ui.compose.TabBarItem

class NotificationActivity : AppCompatActivity() {
    private var selected by mutableIntStateOf(0)
    private var tabItems by mutableStateOf(emptyList<TabBarItem>())
    private var single = false
    private val CommentsEnabled = PrefManager.getVal<Int>(PrefName.CommentsEnabled) == 1

    /**
     * Whether the tabs list every notification or only unread ones. Off each time the screen is
     * opened (kept across a rotation only); each tab loads again when it changes.
     */
    private var showAll by mutableStateOf(false)

    private lateinit var tabs: List<NotificationTab>
    private lateinit var controls: View

    /** Moves the pages to the tab the bar picked; set once the pages are composed. */
    private var switchTo: (Int) -> Unit = {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)

        val tabIcons = mutableListOf(
            Pair(R.drawable.ic_round_person_24, "User"),
            Pair(R.drawable.ic_round_movie_filter_24, "Media"),
            Pair(R.drawable.ic_round_notifications_active_24, "Subs"),
            Pair(R.drawable.ic_malsync_notifications, "MalSync")
        )
        if (CommentsEnabled) {
            tabIcons.add(Pair(R.drawable.ic_round_forum_outline_24, "Comments"))
        }

        val getOne = intent.getIntExtra("activityId", -1)
        val click = ::onClick
        tabs = if (getOne != -1) {
            listOf(NotificationTab(this, NotificationTab.Type.ONE, getOne, { showAll }, click))
        } else {
            listOf(
                NotificationTab.Type.USER, NotificationTab.Type.MEDIA, NotificationTab.Type.SUBSCRIPTION,
                NotificationTab.Type.UNREAD_CHAPTER, NotificationTab.Type.COMMENT,
            ).take(tabIcons.size).map { NotificationTab(this, it, showAll = { showAll }, onClick = click) }
        }

        tabItems = tabIcons.map { (icon, title) -> TabBarItem(icon, title) }
        single = getOne != -1

        val requestedTab = intent.getIntExtra("selectedTab", -1)
        if (requestedTab in tabIcons.indices && getOne == -1) selected = requestedTab


        controls = FrameLayout(this).also {
            layoutInflater.inflate(R.layout.notification_list_controls, it, true)
        }
        val showAllBox = controls.findViewById<CheckBox>(R.id.notificationShowAll)
        val restoredShowAll = savedInstanceState?.getBoolean(KEY_SHOW_ALL) ?: false
        showAll = restoredShowAll
        showAllBox.isChecked = restoredShowAll
        showAllBox.setOnCheckedChangeListener { _, checked ->
            if (showAll != checked) showAll = checked
        }
        controls.findViewById<MaterialButton>(R.id.notificationMarkAllRead).setOnClickListener {
            tabs.getOrNull(selected)?.markAllRead()
        }

        // Per-tab unread counts on the tab icons, kept live off the stored set: an item tapped
        // here, "mark all as read", or a notification swiped away in the shade all move them.
        PrefManager.getLiveVal(PrefName.UnreadNotificationKeys, setOf<String>())
            .observe(this) { keys -> refreshTabBadges(keys) }


        setContentView(ComposeView(this).apply {
            setContent { ViewTheme { Screen(single = getOne != -1) } }
        })
    }

    @Composable
    private fun Screen(single: Boolean) {
        val density = LocalDensity.current
        val capped = if (MediaPanes.isTwoPane(LocalConfiguration.current)) Modifier.widthIn(max = 840.dp) else Modifier
        val pager = rememberPagerState(selected) { tabs.size }
        val tabsState = rememberSharedAxisTabsState(pager)
        val travel = with(density) { 30.dp.toPx() }
        switchTo = { tabsState.switchTo(it, travel) }
        Column(
            Modifier
                .fillMaxSize()
                .padding(bottom = with(density) { navBarHeight.toDp() })
        ) {
            ScreenHeader(
                title = stringResource(R.string.notifications),
                top = with(density) { statusBarHeight.toDp() },
                capped = capped,
                onBack = { onBackPressedDispatcher.onBackPressed() },
                action = HeaderAction(
                    R.drawable.ic_round_settings_24,
                    stringResource(R.string.cd_notification_settings),
                ) { openSettingsForCurrentTab() },
            )
            if (!single) {
                AndroidView(
                    factory = { controls },
                    modifier = Modifier
                        .fillMaxWidth()
                        .wrapContentWidth()
                        .then(capped)
                        .fillMaxWidth(),
                )
            }
            SharedAxisPager(
                tabsState,
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                userScrollEnabled = false,
                beyondViewportPageCount = 0,
            ) { index ->
                NotificationTabPage(tabs[index], showAll, capped)
            }
            NavBarSlot(capped, if (single) null else { m ->
                AnimatedTabBar(
                    tabItems, selected,
                    onSelect = {
                        selected = it
                        switchTo(it)
                    },
                    modifier = m,
                    indicatorMargin = 28.dp,
                    // Five tabs leave a selected label like "COMMENTS" too little width at the usual size.
                    textSize = if (tabItems.size >= 5) 12.sp else 14.sp,
                    badgeColor = Color(0xFFC6140A),
                )
            })
        }
    }

    /** What a card's tap targets open: a profile, a page, an activity, or a comment thread. */
    private fun onClick(id: Int, optional: Int?, type: NotificationTab.ClickType, sharedView: View?) {
        val intent = when (type) {
            NotificationTab.ClickType.USER -> Intent(this, ProfileActivity::class.java)
                .putExtra("userId", id)

            NotificationTab.ClickType.MEDIA -> Intent(this, MediaDetailsActivity::class.java)
                .putExtra("mediaId", id)

            NotificationTab.ClickType.ACTIVITY -> Intent(this, FeedActivity::class.java)
                .putExtra("activityId", id)

            NotificationTab.ClickType.COMMENT -> Intent(this, MediaDetailsActivity::class.java)
                .putExtra("FRAGMENT_TO_LOAD", "COMMENTS")
                .putExtra("mediaId", id)
                .putExtra("commentId", optional ?: -1)

            NotificationTab.ClickType.UNDEFINED -> null
        } ?: return
        val options = sharedView?.let {
            ActivityOptionsCompat.makeSceneTransitionAnimation(
                this, it, ViewCompat.getTransitionName(it)!!
            ).toBundle()
        }
        ContextCompat.startActivity(this, intent, options)
    }

    override fun onResume() {
        super.onResume()
        if (this::tabs.isInitialized) {
            // Cards opened while away were only restyled; an unread-only list sheds them now.
            tabs.forEach { it.pruneRead() }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_SHOW_ALL, showAll)
    }

    private fun refreshTabBadges(keys: Set<String>) {
        if (single) return
        tabItems = tabItems.mapIndexed { index, item ->
            val count = TAB_PREFIXES.getOrNull(index)?.let { NotificationReadState.unreadCount(it, keys) } ?: 0
            TabBarItem(item.icon, item.title, count.takeIf { it > 0 }?.toString())
        }
    }

    private fun openSettingsForCurrentTab() {
        // One notification screen now; the tab picks which group it opens expanded.
        val section = when (selected) {
            2 -> NotificationSection.SUBSCRIPTIONS // Subscription tab
            3 -> NotificationSection.MALSYNC       // Unread Chapter tab
            4 -> NotificationSection.COMMENTS      // Comments tab
            else -> NotificationSection.ANILIST    // User and Media tabs
        }
        startActivity(notificationSettingsIntent(this, section))
    }

    private companion object {
        const val KEY_SHOW_ALL = "showAll"

        /** Tab order: User, Media, Subs, MalSync, Comments. */
        val TAB_PREFIXES = listOf(
            NotificationReadState.PREFIX_ANILIST_USER,
            NotificationReadState.PREFIX_ANILIST_MEDIA,
            NotificationReadState.PREFIX_SUBSCRIPTION,
            NotificationReadState.PREFIX_CHAPTER,
            NotificationReadState.PREFIX_COMMENT,
        )
    }
}

