package ani.dantotsu.profile

import ani.dantotsu.others.setViewModeIcon
import ani.dantotsu.px
import androidx.recyclerview.widget.RecyclerView
import android.graphics.Rect
import ani.dantotsu.media.listColumns
import android.content.Intent
import android.os.Bundle
import android.text.SpannableString
import android.view.View
import android.view.ViewGroup.MarginLayoutParams
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.User
import ani.dantotsu.databinding.ActivityFollowBinding
import ani.dantotsu.initActivity
import ani.dantotsu.navBarHeight
import ani.dantotsu.snackString
import ani.dantotsu.settings.enableSettingsLongPress
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.statusBarHeight
import ani.dantotsu.themes.ThemeManager
import com.xwray.groupie.GroupieAdapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext


class FollowActivity : AppCompatActivity() {
    private lateinit var binding: ActivityFollowBinding
    val adapter = GroupieAdapter()
    var users: List<User>? = null
    private var layoutType = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        binding = ActivityFollowBinding.inflate(layoutInflater)
        binding.listToolbar.updateLayoutParams<MarginLayoutParams> { topMargin = statusBarHeight }
        binding.listFrameLayout.updateLayoutParams<MarginLayoutParams> {
            bottomMargin = navBarHeight
        }
        setContentView(binding.root)
        layoutType = if (PrefManager.getVal<Int>(PrefName.FollowerLayout) == 1) 1 else 0
        binding.followFilterButton.visibility = View.GONE
        binding.followerViewToggle.setViewModeIcon(showingGrid = layoutType == 1)
        binding.listRecyclerView.layoutManager = LinearLayoutManager(
            this,
            LinearLayoutManager.VERTICAL,
            false
        )
        binding.listRecyclerView.adapter = adapter
        binding.listProgressBar.visibility = View.VISIBLE
        binding.listBack.enableSettingsLongPress()
        binding.listBack.setOnClickListener { onBackPressedDispatcher.onBackPressed() }

        val title = intent.getStringExtra("title")
        val userID = intent.getIntExtra("userId", 0)
        // Older callers passed only the title, which a translation broke for "Followers".
        mode = intent.getStringExtra(EXTRA_MODE) ?: when (title) {
            "Following" -> MODE_FOLLOWING
            else -> MODE_FOLLOWERS
        }
        binding.listTitle.text = when (mode) {
            MODE_REQUESTS -> getString(R.string.follow_requests)
            MODE_SENT_REQUESTS -> getString(R.string.sent_follow_requests)
            else -> title
        }
        if (isRequestMode) {
            // A request row carries its buttons, which the grid tiles have no room for.
            layoutType = 0
            binding.followerViewToggle.visibility = View.GONE
        }

        load(userID)
        binding.followerViewToggle.setOnClickListener {
            layoutType = if (layoutType == 1) 0 else 1
            binding.followerViewToggle.setViewModeIcon(showingGrid = layoutType == 1, animate = true)
            PrefManager.setVal(PrefName.FollowerLayout, layoutType)
            fillList()
        }
        binding.followSwipeRefresh.setOnRefreshListener {
            binding.followSwipeRefresh.isRefreshing = false
            if (isRequestMode) load(userID)
        }
    }

    private var mode = MODE_FOLLOWERS
    private val isRequestMode get() = mode == MODE_REQUESTS || mode == MODE_SENT_REQUESTS

    private fun load(userID: Int) {
        binding.listProgressBar.visibility = View.VISIBLE
        lifecycleScope.launch(Dispatchers.IO) {
            val respond = when (mode) {
                MODE_FOLLOWING -> Anilist.query.userFollowing(userID)?.data?.page?.following
                MODE_REQUESTS -> Anilist.query.followRequests(sent = false)?.data?.page?.users
                MODE_SENT_REQUESTS -> Anilist.query.followRequests(sent = true)?.data?.page?.users
                else -> Anilist.query.userFollowers(userID)?.data?.page?.followers
            }
            users = respond
            withContext(Dispatchers.Main) {
                fillList()
                binding.listProgressBar.visibility = View.GONE
            }
        }
    }

    /** Accept, decline or withdraw one request; its row leaves the list once AniList agrees. */
    private fun answer(user: User, item: FollowerItem, accept: Boolean) {
        lifecycleScope.launch(Dispatchers.IO) {
            val result = when {
                mode == MODE_SENT_REQUESTS -> Anilist.mutation.cancelFollowRequest(user.id)
                accept -> Anilist.mutation.approveFollowRequest(user.id)
                else -> Anilist.mutation.declineFollowRequest(user.id)
            }
            withContext(Dispatchers.Main) {
                if (result == null) {
                    snackString(R.string.follow_request_answer_failed)
                    item.setBusy(false)
                    return@withContext
                }
                val name = user.name.orEmpty()
                snackString(
                    when {
                        mode == MODE_SENT_REQUESTS -> getString(R.string.follow_request_cancelled)
                        accept -> getString(R.string.follow_request_accepted_by_you, name)
                        else -> getString(R.string.follow_request_declined_by_you, name)
                    }
                )
                users = users?.filterNot { it.id == user.id }
                adapter.remove(item)
                updateEmptyState()
            }
        }
    }

    private fun updateEmptyState() {
        val empty = isRequestMode && users.isNullOrEmpty()
        binding.listEmptyContainer.visibility = if (empty) View.VISIBLE else View.GONE
        binding.followSwipeRefresh.visibility = if (empty) View.GONE else View.VISIBLE
        binding.listEmptyText.setText(R.string.no_follow_requests)
    }

    companion object {
        const val EXTRA_MODE = "mode"
        const val MODE_FOLLOWERS = "followers"
        const val MODE_FOLLOWING = "following"
        /** The authenticated user's incoming follow requests; userId is unused. */
        const val MODE_REQUESTS = "requests"
        /** The follow requests the authenticated user sent and are still pending. */
        const val MODE_SENT_REQUESTS = "sentRequests"
    }

    private fun fillList() {
        adapter.clear()
        val screenWidth = resources.displayMetrics.run { widthPixels / density }
        // Rows side by side (a wide window's list view) need a gap; one column has the edges.
        if (binding.listRecyclerView.itemDecorationCount == 0) {
            binding.listRecyclerView.addItemDecoration(object : RecyclerView.ItemDecoration() {
                override fun getItemOffsets(
                    outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State
                ) {
                    val columns = (parent.layoutManager as? GridLayoutManager)?.spanCount ?: 1
                    if (layoutType != 0 || columns < 2) return
                    outRect.left = 4f.px
                    outRect.right = 4f.px
                }
            })
        }
        binding.listRecyclerView.layoutManager = when (layoutType) {
            0 -> GridLayoutManager(this, listColumns(this))
            1 -> GridLayoutManager(
                this,
                (screenWidth / 120f).toInt(),
                GridLayoutManager.VERTICAL,
                false
            )

            else -> LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false)
        }
        users?.forEach { user ->
            val username = SpannableString(user.name ?: "Unknown")
            if (layoutType == 0) {
                lateinit var item: FollowerItem
                val actions = if (isRequestMode) {
                    FollowerItem.RequestActions(sent = mode == MODE_SENT_REQUESTS) { accept ->
                        answer(user, item, accept)
                    }
                } else null
                item = FollowerItem(
                    false,
                    user.id,
                    username,
                    user.avatar?.medium,
                    user.bannerImage ?: user.avatar?.medium,
                    { onUserClick(it) },
                    actions
                )
                adapter.add(item)
            } else {
                adapter.add(
                    FollowerItem(
                        true,
                        user.id,
                        username,
                        user.avatar?.medium,
                        user.bannerImage ?: user.avatar?.medium,
                        { onUserClick(it) }
                    )
                )
            }
        }
        updateEmptyState()
    }

    private fun onUserClick(id: Int) {
        val intent = Intent(this, ProfileActivity::class.java)
        intent.putExtra("userId", id)
        startActivity(intent)
    }
}