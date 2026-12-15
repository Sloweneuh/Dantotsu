package ani.dantotsu.profile

import android.content.Intent
import android.os.Bundle
import android.text.SpannableString
import android.view.View
import android.widget.ImageView
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.User
import ani.dantotsu.initActivity
import ani.dantotsu.media.listColumns
import ani.dantotsu.others.setViewModeIcon
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.compose.GroupieRow
import ani.dantotsu.ui.compose.ListScreen
import ani.dantotsu.ui.compose.ListScreenState
import ani.dantotsu.ui.compose.ViewTheme
import ani.dantotsu.ui.compose.listViewToggleView
import ani.dantotsu.ui.compose.viewItemAnimation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A user's followers or following, or the signed-in account's follow requests. */
class FollowActivity : AppCompatActivity() {
    private val screen = ListScreenState()

    /** A row and the key that keeps it in place while others come and go. */
    private class Row(val key: Long, val item: FollowerItem)

    private val rows = mutableStateListOf<Row>()
    private var nextKey = 0L
    var users: List<User>? = null
    private var layoutType by mutableIntStateOf(0)
    private var toggle: View? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        layoutType = if (PrefManager.getVal<Int>(PrefName.FollowerLayout) == 1) 1 else 0

        val title = intent.getStringExtra("title")
        val userID = intent.getIntExtra("userId", 0)
        // Older callers passed only the title, which a translation broke for "Followers".
        mode = intent.getStringExtra(EXTRA_MODE) ?: when (title) {
            "Following" -> MODE_FOLLOWING
            else -> MODE_FOLLOWERS
        }
        screen.title = when (mode) {
            MODE_REQUESTS -> getString(R.string.follow_requests)
            MODE_SENT_REQUESTS -> getString(R.string.sent_follow_requests)
            else -> title.orEmpty()
        }
        if (isRequestMode) {
            // A request row carries its buttons, which the grid tiles have no room for.
            layoutType = 0
        } else {
            toggle = listViewToggleView(this) { button ->
                layoutType = if (layoutType == 1) 0 else 1
                (button as ImageView).setViewModeIcon(showingGrid = layoutType == 1, animate = true)
                PrefManager.setVal(PrefName.FollowerLayout, layoutType)
                fillList()
            }.also {
                it.findViewById<ImageView>(R.id.followerViewToggle).setViewModeIcon(showingGrid = layoutType == 1)
            }
        }

        setContentView(ComposeView(this).apply {
            setContent { ViewTheme { Screen(userID) } }
        })
        load(userID)
    }

    @Composable
    private fun Screen(userID: Int) {
        val screenWidth = resources.displayMetrics.run { widthPixels / density }
        val columns = if (layoutType == 0) listColumns(this) else (screenWidth / 120f).toInt()
        // Rows side by side (a wide window's list view) need a gap; one column has the edges.
        val gap = if (layoutType == 0 && columns >= 2) 4.dp else 0.dp
        ListScreen(
            screen,
            onBack = { onBackPressedDispatcher.onBackPressed() },
            columns = columns,
            endControl = toggle?.let { view -> { AndroidView(factory = { view }) } },
            onRefresh = { if (isRequestMode) load(userID) },
        ) {
            items(rows, key = { it.key }) { row ->
                GroupieRow(row.item, Modifier.then(viewItemAnimation()).padding(horizontal = gap))
            }
        }
    }

    private var mode = MODE_FOLLOWERS
    private val isRequestMode get() = mode == MODE_REQUESTS || mode == MODE_SENT_REQUESTS

    private fun load(userID: Int) {
        screen.loading = true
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
                screen.loading = false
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
                rows.removeAll { it.item === item }
                updateEmptyState()
            }
        }
    }

    private fun updateEmptyState() {
        val empty = isRequestMode && users.isNullOrEmpty()
        screen.emptyText = if (empty) getString(R.string.no_follow_requests) else null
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
        rows.clear()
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
                rows += Row(nextKey++, item)
            } else {
                rows += Row(
                    nextKey++,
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