package ani.dantotsu.profile

import ani.dantotsu.ui.compose.Spinner
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.PopupMenu
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.blurImage
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Query
import ani.dantotsu.copyToClipboard
import ani.dantotsu.initActivity
import ani.dantotsu.loadImage
import ani.dantotsu.media.MediaPanes
import ani.dantotsu.media.user.ListActivity
import ani.dantotsu.navBarHeight
import ani.dantotsu.openImage
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.profile.activity.ActivityFeed
import ani.dantotsu.profile.activity.ActivityFeed.ActivityType
import ani.dantotsu.profile.activity.ActivityFeedPage
import ani.dantotsu.settings.QuickSettingsChip
import ani.dantotsu.ui.compose.ButtonKind
import ani.dantotsu.ui.compose.CoverImage
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.MaterialButton
import ani.dantotsu.ui.compose.ViewCenterAlignment
import ani.dantotsu.ui.compose.ViewCenterHorizontally
import ani.dantotsu.ui.compose.ViewCenterVertically
import ani.dantotsu.ui.compose.themeColor
import ani.dantotsu.ui.compose.viewText
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import com.flaviofaria.kenburnsview.KenBurnsView
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.toast
import ani.dantotsu.ui.compose.SharedAxisPager
import ani.dantotsu.ui.compose.ViewTheme
import ani.dantotsu.ui.compose.rememberSharedAxisTabsState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nl.joery.animatedbottombar.AnimatedBottomBar
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A user's profile: a header (banner, avatar, follow button, counts) that scrolls away as a tab
 * scrolls up and settles open or shut as AppBarLayout's `scroll|exitUntilCollapsed|snap` did, over
 * three tabs — Profile, Feed and Stats — picked by the bottom bar (a side rail in landscape).
 */
class ProfileActivity : AppCompatActivity() {
    private var selected: Int = 0
    private var statsMediaType: StatsMediaType? = null
    private var statsStatType: StatsMeasure? = null
    lateinit var navBar: AnimatedBottomBar

    /** Laid out for landscape: the bar is a rail at the side. Fixed for the activity's life. */
    private var landscape = false

    /**
     * Real top inset, captured the moment it's dispatched — used instead of the app's statusBarHeight
     * global for the banner/close/menu offsets below. That global is only ever populated as a side
     * effect of some other activity's initActivity() call running first; on a true cold start (this
     * screen reachable directly from a widget's header tap now) it can still be 0 by the time these
     * offsets are applied.
     */
    private var liveStatusBarHeight = 0

    /** The system navigation bar's insets: under the bar in portrait, beside the rail in landscape. */
    private var navBottomInset by mutableIntStateOf(0)
    private var navRightInset by mutableIntStateOf(0)

    /** Set once the profile has loaded; until then the screen is a spinner. */
    private var loaded by mutableStateOf(false)
    private lateinit var user: Query.UserProfile
    private var followers = 0
    private var following = 0
    /** The follow button's label, which a follow or unfollow changes. */
    private var followLabel by mutableStateOf("")
    /** Past [percent] of the header scrolled away: its avatar, name and counts slide off sideways. */
    private var collapsed by mutableStateOf(false)
    private var banner: ImageView? = null
    private lateinit var profilePage: ProfilePage
    private lateinit var feed: ActivityFeed
    private lateinit var statsPage: StatsPage
    private lateinit var pageLeaves: List<View>

    /** How far the header has scrolled up, in pixels: 0 down to minus its height. */
    private val headerOffset = mutableFloatStateOf(0f)

    /** Moves the pages to the tab the bar picked; set once the pages are composed. */
    private var switchTo: (Int) -> Unit = {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        screenWidth = resources.displayMetrics.widthPixels.toFloat()
        navBar = layoutInflater.inflate(R.layout.profile_nav_bar, FrameLayout(this), false) as AnimatedBottomBar
        // The composition sizes the bar; held at its wrap height it sat in the middle of its slot.
        navBar.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        val rootView = window.decorView.findViewById(android.R.id.content) as View
        ViewCompat.setOnApplyWindowInsetsListener(rootView) { _, insets ->
            // displayCutout as well as statusBars: immersive mode hides the status bar, so statusBars
            // reports a zero top inset there and the banner would sit under the camera cutout.
            liveStatusBarHeight = insets.getInsets(
                WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout()
            ).top
            val navInsets = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            if (!landscape) {
                navBottomInset = navInsets.bottom
                navRightInset = 0
                navBar.setPadding(0, 0, 0, navInsets.bottom)
            } else {
                navBottomInset = 0
                navRightInset = navInsets.right
                navBar.setPadding(0, 0, 0, 0)
                fun rotateTextIn(view: View) {
                    if (view is TextView) {
                        view.rotation = -90f
                        view.pivotX = (view.width / 2).toFloat()
                        view.pivotY = (view.height / 2).toFloat()
                    } else if (view is ViewGroup) {
                        for (i in 0 until view.childCount) rotateTextIn(view.getChildAt(i))
                    }
                }
                for (i in 0 until navBar.childCount) rotateTextIn(navBar.getChildAt(i))
            }
            insets
        }
        selected = intent.getIntExtra("selectedTab", 0)
        intent.getStringExtra("statsMediaType")?.let { name ->
            statsMediaType = StatsMediaType.entries.find { it.name == name }
        }
        intent.getStringExtra("statsStatType")?.let { name ->
            statsStatType = StatsMeasure.entries.find { it.name == name }
        }

        navBar.addTab(navBar.createTab(R.drawable.ic_round_person_24, "Profile"))
        navBar.addTab(navBar.createTab(R.drawable.ic_round_menu_24, "Feed"))
        navBar.addTab(navBar.createTab(R.drawable.ic_round_bar_chart_24, "Stats"))

        setContentView(ComposeView(this).apply {
            setContent { ViewTheme { Screen() } }
        })

        lifecycleScope.launch(Dispatchers.IO) {
            val userid = intent.getIntExtra("userId", -1)
            val username = intent.getStringExtra("username") ?: ""
            val respond =
                if (userid != -1) Anilist.query.getUserProfile(userid) else
                    Anilist.query.getUserProfile(username)
            val user = respond?.data?.user
            if (user == null) {
                toast(R.string.user_not_found)
                finish()
                return@launch
            }

            withContext(Dispatchers.Main) {
                profilePage = ProfilePage(this@ProfileActivity, user)
                feed = ActivityFeed(this@ProfileActivity, ActivityType.OTHER_USER, userId = user.id)
                statsPage = StatsPage(this@ProfileActivity, user, statsMediaType, statsStatType)
                pageLeaves = listOf(profilePage.view, statsPage.view).map { leaf(it) }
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
                this@ProfileActivity.user = user
                followers = respond.data.followerPage?.pageInfo?.total ?: 0
                following = respond.data.followingPage?.pageInfo?.total ?: 0
                followLabel = followText()
                loaded = true
            }
        }
    }

    /**
     * Room under a page's content for the bar over it and the system navigation, as setBaseline
     * gave it: the bar's wrap height. Not measured off the live bar: measuring it outside its
     * layout left Flexbox laying its tabs out at the wrong size.
     */
    fun pageBottomPadding(): Int = navBarHeight + (NAV_BAR_WRAP_HEIGHT_DP * resources.displayMetrics.density).toInt()

    /** [view] in a frame of its own, so the composition can take it up and put it back. */
    private fun leaf(view: View, height: Int = ViewGroup.LayoutParams.MATCH_PARENT) = FrameLayout(this).apply {
        addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height))
        // AndroidView passes a View's nested scrolling on to the composition only when the View it
        // hosts has it on: the page's own scrolling then moves the header.
        isNestedScrollingEnabled = true
    }

    private fun followText(): String = getString(
        when {
            user.isFollowing && user.isFollower -> R.string.mutual
            user.isFollowing -> R.string.unfollow
            // An account with follower requests on: ours is waiting on them.
            user.isFollowRequested == true -> R.string.follow_requested
            user.isFollower -> R.string.follows_you
            else -> R.string.follow
        }
    )

    private fun toggleFollow() {
        lifecycleScope.launch(Dispatchers.IO) {
            // ToggleFollow on such an account sends a request rather than
            // following; a pending one is withdrawn through its own mutation.
            val withdrawing = !user.isFollowing && user.isFollowRequested == true
            val res = if (withdrawing) Anilist.mutation.cancelFollowRequest(user.id)
            else Anilist.mutation.toggleFollow(user.id)?.data?.toggleFollow
            withContext(Dispatchers.Main) {
                if (res == null) {
                    snackString(R.string.error)
                    return@withContext
                }
                user.isFollowing = res.isFollowing
                user.isFollowRequested = res.isFollowRequested == true
                snackString(
                    when {
                        withdrawing -> R.string.follow_request_cancelled
                        user.isFollowRequested == true -> R.string.follow_request_sent
                        else -> R.string.success
                    }
                )
                followLabel = followText()
            }
        }
    }

    private fun showMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        popup.menuInflater.inflate(R.menu.menu_profile, popup.menu)
        // UpdateUser only ever touches the account the token belongs to, so a
        // forced recalculation is meaningless on anyone else's profile.
        val ownProfile = Anilist.userid != null && user.id == Anilist.userid
        popup.menu.findItem(R.id.action_update_stats).isVisible = ownProfile
        // Requests are only ever the authenticated account's own.
        popup.menu.findItem(R.id.action_follow_requests).isVisible = ownProfile
        popup.menu.findItem(R.id.action_sent_follow_requests).isVisible = ownProfile
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_view_on_anilist -> {
                    openLinkInBrowser(getString(R.string.anilist_link, user.name))
                    true
                }

                R.id.action_share_profile -> {
                    val shareIntent = Intent(Intent.ACTION_SEND)
                    shareIntent.type = "text/plain"
                    shareIntent.putExtra(Intent.EXTRA_TEXT, getString(R.string.anilist_link, user.name))
                    startActivity(Intent.createChooser(shareIntent, "Share Profile"))
                    true
                }

                R.id.action_copy_user_id -> {
                    copyToClipboard(user.id.toString(), true)
                    true
                }

                R.id.action_follow_requests,
                R.id.action_sent_follow_requests -> {
                    startActivity(
                        Intent(this, FollowActivity::class.java).putExtra(
                            FollowActivity.EXTRA_MODE,
                            if (item.itemId == R.id.action_follow_requests) FollowActivity.MODE_REQUESTS
                            else FollowActivity.MODE_SENT_REQUESTS
                        )
                    )
                    true
                }

                R.id.action_update_stats -> {
                    snackString(R.string.please_wait)
                    lifecycleScope.launch(Dispatchers.IO) {
                        val success = Anilist.mutation.forceStatsUpdate()
                        withContext(Dispatchers.Main) {
                            snackString(
                                if (success) R.string.stats_update_requested
                                else R.string.stats_update_failed
                            )
                        }
                    }
                    true
                }

                else -> false
            }
        }
        popup.show()
    }

    private fun openFollows(mode: String, title: Int) {
        startActivity(
            Intent(this, FollowActivity::class.java)
                .putExtra("title", getString(title))
                .putExtra(FollowActivity.EXTRA_MODE, mode)
                .putExtra("userId", user.id)
        )
    }

    private fun openList(anime: Boolean) {
        startActivity(
            Intent(this, ListActivity::class.java)
                .putExtra("anime", anime)
                .putExtra("userId", user.id)
                .putExtra("username", user.name)
        )
    }

    /**
     * The banner (blurred, drifting unless banner animations are off) under a gradient, the avatar,
     * name and follow button at its foot, close and menu buttons at its top, and the counts card
     * below it.
     */
    @Composable
    private fun Header(modifier: Modifier) {
        val colors = LocalViewColors.current
        val statusBar = with(LocalDensity.current) { liveStatusBarHeight.toDp() }
        val bannerHeight = 200.dp + statusBar
        val duration = (200 * PrefManager.getVal<Float>(PrefName.AnimationSpeed)).toInt()
        val shift by animateFloatAsState(
            if (collapsed) screenWidth else 0f,
            tween(duration, easing = FastOutSlowInEasing),
            label = "headerShift",
        )
        val bgOpp = colorResource(R.color.bg_opp)
        Box(modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth()) {
                AndroidView(
                    factory = { context ->
                        val image = if (PrefManager.getVal(PrefName.BannerAnimations)) KenBurnsView(context) else ImageView(context)
                        image.apply {
                            scaleType = ImageView.ScaleType.CENTER_CROP
                            blurImage(this, user.bannerImage ?: user.avatar?.medium)
                            openImage(getString(R.string.banner, user.name), user.bannerImage ?: user.avatar?.medium ?: "")
                            banner = this
                        }
                    },
                    // KenBurnsView draws its drifting image past its bounds: a FrameLayout parent clipped it.
                    modifier = Modifier.fillMaxWidth().height(bannerHeight).clipToBounds(),
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(bannerHeight)
                        .background(Brush.verticalGradient(listOf(colorResource(R.color.nav_bg_inv), themeColor(android.R.attr.colorBackground)))),
                )
                Column(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 8.dp)
                        .graphicsLayer { translationX = shift },
                    horizontalAlignment = ViewCenterHorizontally,
                ) {
                    CoverImage(
                        user.avatar?.medium,
                        null,
                        // The avatar's own card moved with it as well as the column.
                        Modifier.size(82.dp).graphicsLayer { translationX = shift },
                        corner = 41.dp,
                    ) { it.openImage(getString(R.string.avatar, user.name), user.avatar?.medium ?: "") }
                    Text(
                        user.name,
                        style = viewText(Fonts.poppinsSemiBold, 18.sp, colors.primary),
                        modifier = Modifier
                            .padding(top = 10.dp)
                            .clickable(interactionSource = null, indication = null) { copyToClipboard(user.name, true) },
                    )
                    if (user.id != Anilist.userid && Anilist.userid != null) MaterialButton(
                        followLabel,
                        ButtonKind.OUTLINED,
                        ::toggleFollow,
                        font = Fonts.poppinsBold,
                        fillColor = themeColor(com.google.android.material.R.attr.colorOnPrimary),
                        contentColor = bgOpp,
                        outlineColor = themeColor(com.google.android.material.R.attr.colorOnPrimary),
                        shape = RoundedCornerShape(8.dp),
                    )
                }
                Box(
                    Modifier
                        .padding(start = 20.dp, top = 20.dp + statusBar)
                        .size(32.dp)
                        .shadow(4.dp, CircleShape)
                        .background(colorResource(R.color.nav_bg), CircleShape)
                        .clickable { onBackPressedDispatcher.onBackPressed() },
                    contentAlignment = ViewCenterAlignment,
                ) {
                    Icon(painterResource(R.drawable.ic_round_close_24), stringResource(R.string.close), Modifier.size(24.dp), tint = bgOpp)
                }
                Row(
                    Modifier.align(Alignment.TopEnd).padding(top = 20.dp + statusBar, end = 16.dp),
                    verticalAlignment = ViewCenterVertically,
                ) {
                    // On one's own profile the header already shows it; on another's, this is the
                    // only thing here that's the viewer's.
                    QuickSettingsChip(modifier = Modifier.padding(end = 12.dp), size = 32.dp, useAvatar = user.id != Anilist.userid)
                    Box(Modifier.size(32.dp)) {
                        val anchor = remember { arrayOfNulls<View>(1) }
                        AndroidView(factory = { View(it).also { v -> anchor[0] = v } }, modifier = Modifier.matchParentSize())
                        Icon(
                            painterResource(R.drawable.ic_round_more_vert_24),
                            stringResource(R.string.menu),
                            Modifier
                                .matchParentSize()
                                .clickable(interactionSource = null, indication = null) { anchor[0]?.let(::showMenu) },
                            tint = bgOpp,
                        )
                    }
                }
            }
            Counts(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 12.dp, top = bannerHeight, end = 12.dp, bottom = 2.dp)
                    .graphicsLayer { translationX = shift },
            )
        }
    }

    /** Followers, following, anime and manga, each opening its list, split by the theme's divider. */
    @Composable
    private fun Counts(modifier: Modifier) {
        val context = LocalContext.current
        val divider = remember(context) {
            context.obtainStyledAttributes(intArrayOf(android.R.attr.listDivider)).run { getDrawable(0).also { recycle() } }
        }
        Row(
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(themeColor(com.google.android.material.R.attr.colorSurfaceVariant))
                .height(IntrinsicSize.Min),
        ) {
            val cells = listOf(
                followers.toString() to R.string.followers,
                following.toString() to R.string.following,
                user.statistics.anime.count.toString() to R.string.anime,
                user.statistics.manga.count.toString() to R.string.manga,
            )
            cells.forEachIndexed { index, (count, label) ->
                if (index > 0) Box(
                    Modifier.width(3.dp).fillMaxHeight().drawBehind {
                        divider?.run {
                            setBounds(0, 0, size.width.toInt(), size.height.toInt())
                            draw(drawContext.canvas.nativeCanvas)
                        }
                    },
                )
                CountCell(count, stringResource(label), Modifier.weight(1f)) {
                    when (index) {
                        0 -> openFollows(FollowActivity.MODE_FOLLOWERS, R.string.followers)
                        1 -> openFollows(FollowActivity.MODE_FOLLOWING, R.string.following)
                        2 -> openList(true)
                        else -> openList(false)
                    }
                }
            }
        }
    }

    @Composable
    private fun CountCell(count: String, label: String, modifier: Modifier, onClick: () -> Unit) {
        val colors = LocalViewColors.current
        Column(
            modifier
                .padding(vertical = 4.dp)
                .clickable(interactionSource = null, indication = null, onClick = onClick),
            horizontalAlignment = ViewCenterHorizontally,
        ) {
            Text(count, style = viewText(Fonts.poppinsSemiBold, 14.sp, colors.primary))
            Text(label, style = viewText(Fonts.poppinsSemiBold, 14.sp, colors.textPrimary))
        }
    }

    @Composable
    private fun Screen() {
        val density = LocalDensity.current
        // The bar is there from the start, hidden until the profile has loaded, as the old layout
        // had it: attached only once loaded, it laid its tabs out zero wide.
        val shown = loaded
        @Composable
        fun Body(modifier: Modifier) {
            if (shown) Content(modifier)
            else Box(modifier, contentAlignment = Alignment.Center) {
                Spinner()
            }
        }
        if (landscape) {
            Row(Modifier.fillMaxSize()) {
                Body(Modifier.weight(1f).fillMaxHeight())
                AndroidView(
                    factory = { navBar },
                    update = { it.visibility = if (shown) View.VISIBLE else View.GONE },
                    modifier = Modifier
                        .padding(end = with(density) { navRightInset.toDp() })
                        .width(56.dp)
                        .fillMaxHeight(),
                )
            }
        } else {
            Box(Modifier.fillMaxSize()) {
                Body(Modifier.fillMaxSize())
                AndroidView(
                    factory = { navBar },
                    update = { it.visibility = if (shown) View.VISIBLE else View.GONE },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(72.dp + with(density) { navBottomInset.toDp() })
                        // The bar's 8dp translationZ, whose shadow falls on the pages above it.
                        .graphicsLayer {
                            shadowElevation = 8.dp.toPx()
                            shape = RectangleShape
                        },
                )
            }
        }
    }

    /** The header over the pages, scrolled away by them. */
    @Composable
    private fun Content(modifier: Modifier) {
        val density = LocalDensity.current
        val capped = if (MediaPanes.isTwoPane(LocalConfiguration.current)) Modifier.widthIn(max = 840.dp) else Modifier
        val pager = rememberPagerState(selected) { 3 }
        val tabsState = rememberSharedAxisTabsState(pager)
        val travel = with(density) { 30.dp.toPx() }
        switchTo = { tabsState.switchTo(it, travel) }
        LaunchedEffect(pager) {
            snapshotFlow { pager.currentPage }.collect { onShown(it) }
        }

        var range by remember { mutableFloatStateOf(0f) }
        var offset by headerOffset
        LaunchedEffect(Unit) {
            snapshotFlow { offset to range }.collect { (o, r) -> if (r > 0f) onOffsetChanged(o.roundToInt(), r.roundToInt()) }
        }

        // AppBarLayout's snap: once a scroll lets go part way, the header settles on whichever
        // end is nearer, faster the less of it is left to go.
        suspend fun snap() {
            val from = offset
            if (range == 0f || from == 0f || from == -range) return
            val to = if (from < -range / 2) -range else 0f
            val duration = ((1f + abs(to - from) / range) * 150).toInt()
            animate(from, to, animationSpec = tween(duration, easing = { 1f - (1f - it) * (1f - it) })) { value, _ ->
                offset = value
            }
        }

        // Scrolling up takes the header away before the page moves; scrolling down brings it
        // back once the page is at its top.
        val connection = remember {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (available.y >= 0f) return Offset.Zero
                    val next = (offset + available.y).coerceAtLeast(-range)
                    val used = next - offset
                    offset = next
                    return Offset(0f, used)
                }

                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                    if (available.y <= 0f) return Offset.Zero
                    val next = (offset + available.y).coerceAtMost(0f)
                    val used = next - offset
                    offset = next
                    return Offset(0f, used)
                }

                override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                    snap()
                    return Velocity.Zero
                }
            }
        }
        val drag = rememberDraggableState { offset = (offset + it).coerceIn(-range, 0f) }

        Layout(
            content = {
                Header(Modifier.draggable(drag, Orientation.Vertical, onDragStopped = { snap() }))
                SharedAxisPager(
                    tabsState,
                    Modifier.fillMaxSize(),
                    userScrollEnabled = false,
                    beyondViewportPageCount = 2,
                ) { index ->
                    when (index) {
                        1 -> ActivityFeedPage(feed, capped)
                        else -> AndroidView(
                            factory = { pageLeaves[if (index == 0) 0 else 1] },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            },
            modifier = modifier.nestedScroll(connection),
        ) { measurables, constraints ->
            val width = constraints.maxWidth
            val headerPlaceable = measurables[0].measure(Constraints(minWidth = width, maxWidth = width))
            range = headerPlaceable.height.toFloat()
            // As appbar_scrolling_view_behavior measured them: the whole height, short of the
            // system navigation bar.
            val pagesHeight = (constraints.maxHeight - navBarHeight).coerceAtLeast(0)
            val pages = measurables[1].measure(Constraints.fixed(width, pagesHeight))
            layout(width, constraints.maxHeight) {
                val y = offset.coerceAtLeast(-range).roundToInt()
                pages.place(0, headerPlaceable.height + y)
                headerPlaceable.place(0, y)
            }
        }
    }

    private fun onShown(page: Int) {
        when (page) {
            0 -> profilePage.onShown()
            2 -> statsPage.onShown()
        }
    }

    //Collapsing UI Stuff
    private var isCollapsed = false
    private val percent = 65
    private var screenWidth: Float = 0f

    private fun onOffsetChanged(i: Int, maxScrollSize: Int) {
        val percentage = abs(i) * 100 / maxScrollSize
        if (percentage >= percent && !isCollapsed) {
            isCollapsed = true
            collapsed = true
            (banner as? KenBurnsView)?.pause()
        }
        if (percentage <= percent && isCollapsed) {
            isCollapsed = false
            collapsed = false
            if (PrefManager.getVal(PrefName.BannerAnimations)) (banner as? KenBurnsView)?.resume()
        }
    }

    override fun onResume() {
        if (loaded) {
            navBar.selectTabAt(selected)
            onShown(selected)
        }
        super.onResume()
    }

    private companion object {
        /** What AnimatedBottomBar measures to when left to wrap its tabs. */
        const val NAV_BAR_WRAP_HEIGHT_DP = 64
    }
}
