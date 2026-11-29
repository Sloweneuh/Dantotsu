package ani.dantotsu.profile

import android.animation.ObjectAnimator
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.PopupMenu
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.isGone
import androidx.core.view.updateLayoutParams
import androidx.core.view.updateMargins
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.viewpager2.adapter.FragmentStateAdapter
import ani.dantotsu.R
import ani.dantotsu.blurImage
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Query
import ani.dantotsu.copyToClipboard
import ani.dantotsu.databinding.ActivityProfileBinding
import ani.dantotsu.databinding.ItemProfileAppBarBinding
import ani.dantotsu.initActivity
import ani.dantotsu.loadImage
import ani.dantotsu.media.user.ListActivity
import ani.dantotsu.navBarHeight
import ani.dantotsu.openImage
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.profile.activity.ActivityFragment
import ani.dantotsu.profile.activity.ActivityFragment.Companion.ActivityType
import ani.dantotsu.settings.bindQuickSettings
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.toast
import ani.dantotsu.util.useSharedAxisTransitions
import com.google.android.material.appbar.AppBarLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nl.joery.animatedbottombar.AnimatedBottomBar
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import android.widget.TextView
import kotlin.math.abs


class ProfileActivity : AppCompatActivity(), AppBarLayout.OnOffsetChangedListener {
    lateinit var binding: ActivityProfileBinding
    private lateinit var bindingProfileAppBar: ItemProfileAppBarBinding
    private var selected: Int = 0
    private var statsMediaType: StatsMediaType? = null
    private var statsStatType: StatsMeasure? = null
    lateinit var navBar: AnimatedBottomBar

    /**
     * Real top inset, captured the moment it's dispatched — used instead of the app's statusBarHeight
     * global for the banner/close/menu offsets below. That global is only ever populated as a side
     * effect of some other activity's initActivity() call running first; on a true cold start (this
     * screen reachable directly from a widget's header tap now) it can still be 0 by the time these
     * offsets are applied.
     */
    private var liveStatusBarHeight = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        binding = ActivityProfileBinding.inflate(layoutInflater)
        setContentView(binding.root)
        val context = this
        screenWidth = resources.displayMetrics.widthPixels.toFloat()
        navBar = binding.profileNavBar
        // Ensure the side rail is offset from system navigation insets and brought to front
        val rootView = window.decorView.findViewById(android.R.id.content) as View
        ViewCompat.setOnApplyWindowInsetsListener(rootView) { _, insets ->
            // displayCutout as well as statusBars: immersive mode hides the status bar, so statusBars
            // reports a zero top inset there and the banner would sit under the camera cutout.
            liveStatusBarHeight = insets.getInsets(
                WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout()
            ).top
            val navInsets = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            val rightInset = if (isLandscape) navInsets.right else 0
            navBar.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                rightMargin = rightInset
                if (!isLandscape) bottomMargin = 0
            }
            val navZ = 8f * resources.displayMetrics.density
            navBar.translationZ = navZ

            if (!isLandscape) {
                val baseDp = 72f
                val basePx = (baseDp * resources.displayMetrics.density).toInt()
                val extra = navInsets.bottom
                navBar.updateLayoutParams {
                    height = basePx + extra
                }
                navBar.setPadding(0, 0, 0, extra)
                binding.profileBottomInset.visibility = View.GONE
            } else {
                val wideDp = 56
                val widePx = (wideDp * resources.displayMetrics.density).toInt()
                navBar.updateLayoutParams {
                    width = widePx
                    height = ViewGroup.LayoutParams.MATCH_PARENT
                }
                navBar.setPadding(0, 0, 0, 0)
                binding.profileBottomInset.visibility = View.GONE

                fun rotateTextIn(view: View) {
                    if (view is TextView) {
                        view.rotation = -90f
                        view.pivotX = (view.width / 2).toFloat()
                        view.pivotY = (view.height / 2).toFloat()
                    } else if (view is ViewGroup) {
                        for (i in 0 until view.childCount) rotateTextIn(view.getChildAt(i))
                    }
                }
                for (i in 0 until navBar.childCount) {
                    rotateTextIn(navBar.getChildAt(i))
                }
            }
            insets
        }
        val showBottomInset = resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        val navRightInset = ViewCompat.getRootWindowInsets(rootView)
            ?.getInsets(WindowInsetsCompat.Type.navigationBars())
            ?.right
            ?: navBarHeight
        navBar.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            rightMargin = if (showBottomInset) 0 else navRightInset
            bottomMargin = 0
        }
        binding.profileBottomInset.updateLayoutParams<ViewGroup.LayoutParams> {
            height = if (showBottomInset) navBarHeight else 0
        }
        binding.profileBottomInset.visibility = if (showBottomInset) View.VISIBLE else View.GONE
        selected = intent.getIntExtra("selectedTab", 0)
        intent.getStringExtra("statsMediaType")?.let { name ->
            statsMediaType = StatsMediaType.entries.find { it.name == name }
        }
        intent.getStringExtra("statsStatType")?.let { name ->
            statsStatType = StatsMeasure.entries.find { it.name == name }
        }

        val feedTab = navBar.createTab(R.drawable.ic_round_menu_24, "Feed")
        val profileTab = navBar.createTab(R.drawable.ic_round_person_24, "Profile")
        val statsTab = navBar.createTab(R.drawable.ic_round_bar_chart_24, "Stats")
        navBar.addTab(profileTab)
        navBar.addTab(feedTab)
        navBar.addTab(statsTab)
        navBar.visibility = View.GONE
        binding.profileViewPager.isUserInputEnabled = false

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
                binding.profileViewPager.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                    bottomMargin = navBarHeight
                }
                binding.profileViewPager.adapter =
                    ViewPagerAdapter(supportFragmentManager, lifecycle, user)
                binding.profileViewPager.setOffscreenPageLimit(3)
                binding.profileViewPager.useSharedAxisTransitions()
                binding.profileViewPager.setCurrentItem(selected, false)
                navBar.visibility = View.VISIBLE
                navBar.selectTabAt(selected)
                navBar.setOnTabSelectListener(object : AnimatedBottomBar.OnTabSelectListener {
                    override fun onTabSelected(
                        lastIndex: Int,
                        lastTab: AnimatedBottomBar.Tab?,
                        newIndex: Int,
                        newTab: AnimatedBottomBar.Tab
                    ) {
                        selected = newIndex
                        binding.profileViewPager.setCurrentItem(selected, false)
                    }
                })

                bindingProfileAppBar = ItemProfileAppBarBinding.bind(binding.root).apply {
                    binding.profileProgressBar.visibility = View.GONE
                    followButton.isGone =
                        user.id == Anilist.userid || Anilist.userid == null

                    fun followText(): String {
                        return getString(
                            when {
                                user.isFollowing && user.isFollower -> R.string.mutual
                                user.isFollowing -> R.string.unfollow
                                // An account with follower requests on: ours is waiting on them.
                                user.isFollowRequested == true -> R.string.follow_requested
                                user.isFollower -> R.string.follows_you
                                else -> R.string.follow
                            }
                        )
                    }

                    followButton.text = followText()

                    followButton.setOnClickListener {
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
                                followButton.text = followText()
                            }
                        }
                    }
                    profileAppBar.visibility = View.VISIBLE
                    // On one's own profile the header already shows it; on another's, this is the
                    // only thing here that's the viewer's.
                    quickSettings.bindQuickSettings(context, useAvatar = user.id != Anilist.userid)
                    profileMenuButton.setOnClickListener {
                        val popup = PopupMenu(context, profileMenuButton)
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
                                    shareIntent.putExtra(
                                        Intent.EXTRA_TEXT,
                                        getString(R.string.anilist_link, user.name)
                                    )
                                    startActivity(
                                        Intent.createChooser(
                                            shareIntent,
                                            "Share Profile"
                                        )
                                    )
                                    true
                                }

                                R.id.action_copy_user_id -> {
                                    copyToClipboard(user.id.toString(), true)
                                    true
                                }

                                R.id.action_follow_requests,
                                R.id.action_sent_follow_requests -> {
                                    startActivity(
                                        Intent(context, FollowActivity::class.java).putExtra(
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

                    profileUserAvatar.loadImage(user.avatar?.medium)
                    profileUserAvatar.openImage(
                        context.getString(R.string.avatar, user.name),
                        user.avatar?.medium ?: ""
                    )
                    profileUserName.text = user.name
                    profileUserName.setOnClickListener {
                        copyToClipboard(profileUserName.text.toString(), true)
                    }
                    val bannerAnimations: ImageView =
                        if (PrefManager.getVal(PrefName.BannerAnimations)) profileBannerImage else profileBannerImageNoKen

                    blurImage(
                        bannerAnimations,
                        user.bannerImage ?: user.avatar?.medium
                    )
                    profileBannerImage.updateLayoutParams { height += liveStatusBarHeight }
                    profileBannerImageNoKen.updateLayoutParams { height += liveStatusBarHeight }
                    profileBannerGradient.updateLayoutParams { height += liveStatusBarHeight }
                    profileCloseButton.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin += liveStatusBarHeight }
                    // The whole action row, not the menu button alone: it now has the quick-settings
                    // button beside it, and offsetting one child leaves the two out of line.
                    profileTopActions.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin += liveStatusBarHeight }
                    profileButtonContainer.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin += liveStatusBarHeight }

                    profileBannerImage.openImage(
                        context.getString(R.string.banner, user.name),
                        user.bannerImage ?: user.avatar?.medium ?: ""
                    )

                    mMaxScrollSize = profileAppBar.totalScrollRange
                    profileAppBar.addOnOffsetChangedListener(context)


                    profileFollowerCount.text =
                        (respond.data.followerPage?.pageInfo?.total ?: 0).toString()
                    profileFollowerCountContainer.setOnClickListener {
                        ContextCompat.startActivity(
                            context,
                            Intent(context, FollowActivity::class.java)
                                .putExtra("title", getString(R.string.followers))
                                .putExtra(FollowActivity.EXTRA_MODE, FollowActivity.MODE_FOLLOWERS)
                                .putExtra("userId", user.id),
                            null
                        )
                    }
                    profileFollowingCount.text =
                        (respond.data.followingPage?.pageInfo?.total ?: 0).toString()
                    profileFollowingCountContainer.setOnClickListener {
                        ContextCompat.startActivity(
                            context,
                            Intent(context, FollowActivity::class.java)
                                .putExtra("title", getString(R.string.following))
                                .putExtra(FollowActivity.EXTRA_MODE, FollowActivity.MODE_FOLLOWING)
                                .putExtra("userId", user.id),
                            null
                        )
                    }

                    profileAnimeCount.text = user.statistics.anime.count.toString()
                    profileAnimeCountContainer.setOnClickListener {
                        ContextCompat.startActivity(
                            context,
                            Intent(context, ListActivity::class.java)
                                .putExtra("anime", true)
                                .putExtra("userId", user.id)
                                .putExtra("username", user.name),
                            null
                        )
                    }

                    profileMangaCount.text = user.statistics.manga.count.toString()
                    profileMangaCountContainer.setOnClickListener {
                        ContextCompat.startActivity(
                            context,
                            Intent(context, ListActivity::class.java)
                                .putExtra("anime", false)
                                .putExtra("userId", user.id)
                                .putExtra("username", user.name),
                            null
                        )
                    }

                    profileCloseButton.setOnClickListener {
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
        }
    }

    //Collapsing UI Stuff
    private var isCollapsed = false
    private val percent = 65
    private var mMaxScrollSize = 0
    private var screenWidth: Float = 0f

    override fun onOffsetChanged(appBar: AppBarLayout, i: Int) {
        if (mMaxScrollSize == 0) mMaxScrollSize = appBar.totalScrollRange
        val percentage = abs(i) * 100 / mMaxScrollSize

        with(bindingProfileAppBar) {
            profileUserAvatarContainer.visibility =
                if (profileUserAvatarContainer.scaleX == 0f) View.GONE else View.VISIBLE
            val duration = (200 * (PrefManager.getVal(PrefName.AnimationSpeed) as Float)).toLong()
            if (percentage >= percent && !isCollapsed) {
                isCollapsed = true
                ObjectAnimator.ofFloat(profileUserDataContainer, "translationX", screenWidth)
                    .setDuration(duration).start()
                ObjectAnimator.ofFloat(profileUserAvatarContainer, "translationX", screenWidth)
                    .setDuration(duration).start()
                ObjectAnimator.ofFloat(profileButtonContainer, "translationX", screenWidth)
                    .setDuration(duration).start()
                profileBannerImage.pause()
            }
            if (percentage <= percent && isCollapsed) {
                isCollapsed = false
                ObjectAnimator.ofFloat(profileUserDataContainer, "translationX", 0f)
                    .setDuration(duration).start()
                ObjectAnimator.ofFloat(profileUserAvatarContainer, "translationX", 0f)
                    .setDuration(duration).start()
                ObjectAnimator.ofFloat(profileButtonContainer, "translationX", 0f)
                    .setDuration(duration).start()

                if (PrefManager.getVal(PrefName.BannerAnimations)) profileBannerImage.resume()
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val rightMargin = if (resources.configuration.orientation ==
            Configuration.ORIENTATION_LANDSCAPE
        ) navBarHeight else 0
        val bottomMargin = if (resources.configuration.orientation ==
            Configuration.ORIENTATION_LANDSCAPE
        ) 0 else navBarHeight
        val params: ViewGroup.MarginLayoutParams =
            navBar.layoutParams as ViewGroup.MarginLayoutParams
        params.updateMargins(right = rightMargin, bottom = bottomMargin)
    }

    override fun onResume() {
        if (this::navBar.isInitialized) {
            navBar.selectTabAt(selected)
        }
        super.onResume()
    }

    private inner class ViewPagerAdapter(
        fragmentManager: FragmentManager,
        lifecycle: Lifecycle,
        private val user: Query.UserProfile
    ) :
        FragmentStateAdapter(fragmentManager, lifecycle) {

        override fun getItemCount(): Int = 3
        override fun createFragment(position: Int): Fragment = when (position) {
            0 -> ProfileFragment.newInstance(user)
            1 -> ActivityFragment.newInstance(ActivityType.OTHER_USER, user.id)
            2 -> StatsFragment.newInstance(user, statsMediaType, statsStatType)
            else -> ProfileFragment.newInstance(user)
        }
    }
}
