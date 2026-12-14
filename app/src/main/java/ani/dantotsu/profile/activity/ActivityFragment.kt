package ani.dantotsu.profile.activity

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import ani.dantotsu.media.MediaPanes
import ani.dantotsu.profile.activity.ActivityFeed.ActivityType
import ani.dantotsu.ui.compose.ViewTheme
import eu.kanade.tachiyomi.util.system.getSerializableCompat

/** A user's feed as a profile page's tab ([ActivityFeedPage] in a fragment, for the View pager). */
class ActivityFragment : Fragment() {
    private var feed: ActivityFeed? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val args = requireArguments()
        val feed = feed ?: ActivityFeed(
            requireActivity(),
            args.getSerializableCompat<ActivityType>("type") as ActivityType,
            userId = args.getInt("userId"),
            activityId = args.getInt("activityId"),
        ).also { feed = it }
        return ComposeView(inflater.context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                ViewTheme {
                    val capped = if (MediaPanes.isTwoPane(LocalConfiguration.current)) {
                        Modifier.widthIn(max = 840.dp)
                    } else Modifier
                    ActivityFeedPage(
                        feed,
                        capped,
                        Modifier.nestedScroll(rememberNestedScrollInteropConnection()),
                    )
                }
            }
        }
    }

    companion object {
        fun newInstance(
            type: ActivityType,
            userId: Int? = null,
            activityId: Int? = null
        ): ActivityFragment {
            return ActivityFragment().apply {
                arguments = Bundle().apply {
                    putSerializable("type", type)
                    userId?.let { putInt("userId", it) }
                    activityId?.let { putInt("activityId", it) }
                }
            }
        }
    }
}
