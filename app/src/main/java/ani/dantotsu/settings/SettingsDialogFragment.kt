package ani.dantotsu.settings

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.BuildConfig
import ani.dantotsu.MainActivity
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.sync.SyncStatus
import ani.dantotsu.getThemeColor
import ani.dantotsu.home.AnimeFragment
import ani.dantotsu.home.HomeFragment
import ani.dantotsu.home.LoginFragment
import ani.dantotsu.home.MangaFragment
import ani.dantotsu.home.NoInternet
import ani.dantotsu.isOnline
import ani.dantotsu.loadImage
import ani.dantotsu.profile.ProfileActivity
import ani.dantotsu.profile.notification.NotificationActivity
import ani.dantotsu.settings.quicktiles.QuickTileHost
import ani.dantotsu.settings.quicktiles.QuickTiles
import ani.dantotsu.settings.quicktiles.TilePanel
import ani.dantotsu.settings.quicktiles.TilePanelState
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.startMainActivity
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.ViewTheme
import ani.dantotsu.ui.compose.themeColor
import ani.dantotsu.ui.compose.viewText
import ani.dantotsu.util.customAlertDialog
import eu.kanade.tachiyomi.util.system.getSerializableCompat
import java.util.Timer
import kotlin.concurrent.schedule

/** Centred as a FrameLayout centres: the odd pixel left over goes after. */
private val Centered = Alignment { size, space, _ ->
    IntOffset((space.width - size.width) / 2, (space.height - size.height) / 2)
}
private val CenterStart = Alignment { size, space, _ -> IntOffset(0, (space.height - size.height) / 2) }

class SettingsDialogFragment : BottomSheetDialogFragment() {
    private lateinit var pageType: PageType
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pageType = arguments?.getSerializableCompat("pageType") as? PageType ?: PageType.HOME
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val offline = !isOnline(requireContext()) || PrefManager.getVal<Boolean>(PrefName.OfflineMode)
        // A shortcut back to the home page, pointless when that is where the sheet was opened from.
        // Every screen that is not a main tab reports the default HOME page type, so the home tab is
        // only actually "here" when the host is MainActivity (or the offline home).
        val onHomePage = (activity is MainActivity && pageType == PageType.HOME) ||
            pageType == PageType.OfflineHOME
        val panel = TilePanelState(
            catalogue = QuickTiles,
            host = QuickTileHost(
                activity = requireActivity(),
                dismiss = { dismiss() },
                setOfflineMode = ::switchOfflineMode,
            ),
            offline = offline,
        )
        val version = getString(
            R.string.quick_tiles_version, getString(R.string.app_name), BuildConfig.VERSION_NAME,
        )
        if (!offline) SyncStatus.refresh()
        return ComposeView(requireContext()).apply {
            setBackgroundResource(R.drawable.bottom_sheet_background)
            setContent {
                ViewTheme {
                    val scroll = rememberScrollState()
                    Column(
                        Modifier
                            .nestedScroll(rememberNestedScrollInteropConnection())
                            .verticalScroll(scroll)
                            .padding(top = 8.dp)
                    ) {
                        // No drag handle: the sheet is always shown at its content height and can't
                        // be resized, so a handle would advertise a gesture that doesn't exist.
                        AccountRow(offline, onHomePage)
                        // The row above is the account and stays fixed; everything below it is
                        // whatever the user arranged. Shared with the search sheet.
                        TilePanel(panel, version, scroll)
                    }
                }
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val window = dialog?.window
        window?.statusBarColor = Color.CYAN
        window?.navigationBarColor =
            requireContext().getThemeColor(com.google.android.material.R.attr.colorSurface)
    }

    /**
     * The account, and round buttons beside it. The row stays offline: who you are signed in as,
     * and your avatar, come from cache and are as true without a connection. Only what needs to
     * reach out goes away — notifications, sync state, the toolbox (every tool reads the lists from
     * the trackers), and opening the profile.
     */
    @Composable
    private fun AccountRow(offline: Boolean, onHomePage: Boolean) {
        val colors = LocalViewColors.current
        // Four buttons beside the account shrink: at full size they left the name column a few
        // characters wide, and the username and "Logout" broke letter by letter down the row.
        val compact = !onHomePage
        val button = if (compact) COMPACT_BUTTON_DP.dp else 52.dp
        val gap = if (compact) COMPACT_GAP_DP.dp else 12.dp
        val signedIn = Anilist.token != null
        Row(
            Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            AndroidView(
                factory = { context ->
                    FrameLayout(context).also { frame ->
                        LayoutInflater.from(context).inflate(R.layout.settings_sheet_avatar, frame, true)
                        val avatar = frame.findViewById<ImageView>(R.id.settingsUserAvatar)
                        // Guarded offline: loadImage clears the view when handed nothing, glyph and all.
                        if (offline) Anilist.avatar?.takeIf { it.isNotBlank() }?.let { avatar.loadImage(it) }
                        else if (signedIn) avatar.loadImage(Anilist.avatar)
                        if (!offline) avatar.setOnClickListener {
                            ContextCompat.startActivity(
                                context, Intent(context, ProfileActivity::class.java)
                                    .putExtra("userId", Anilist.userid), null
                            )
                        }
                    }
                },
                modifier = Modifier
                    .padding(4.dp)
                    .size(52.dp),
            )
            Box(
                Modifier
                    .padding(start = 16.dp)
                    .weight(1f)
                    .heightIn(min = 64.dp)
            ) {
                Column(Modifier.align(CenterStart)) {
                    val username = Anilist.username
                    if (username != null && (offline || signedIn)) {
                        Text(
                            username,
                            // Its bottom margin of -4dp pulls the line below up under it.
                            modifier = Modifier.layout { measurable, constraints ->
                                val p = measurable.measure(constraints)
                                layout(p.width, p.height - 4.dp.roundToPx()) { p.place(0, 0) }
                            },
                            style = viewText(Fonts.poppinsBold, 16.sp, colors.textPrimary),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    // Where login/logout normally sits, offline: a status, not an action. Logging out
                    // there would strand the user on a sign-in screen they cannot use.
                    val (label, action) = when {
                        offline -> R.string.offline_mode to null
                        signedIn -> R.string.logout to ::confirmLogout
                        else -> R.string.login to {
                            dismiss()
                            Anilist.loginIntent(requireActivity())
                        }
                    }
                    Text(
                        stringResource(label),
                        // 16dp of padding to touch, with as much negative margin so it lines up.
                        modifier = Modifier
                            .layout { measurable, constraints ->
                                val pad = 16.dp.roundToPx()
                                val p = measurable.measure(constraints.offset(horizontal = pad))
                                layout(p.width - pad, p.height - 2 * pad) { p.place(-pad, -pad) }
                            }
                            .then(
                                if (action == null) Modifier
                                else Modifier.clickable(remember { MutableInteractionSource() }, null) { action() }
                            )
                            .padding(16.dp),
                        style = viewText(Fonts.poppinsBold, 14.sp, themeColor(com.google.android.material.R.attr.colorSecondary)),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (!onHomePage) {
                RoundButton(R.drawable.ic_round_home_24, R.string.home, button, Modifier.padding(top = 4.dp, end = gap)) {
                    val intent = Intent(activity, MainActivity::class.java).putExtra(
                        "FRAGMENT_CLASS_NAME",
                        if (Anilist.token != null) HomeFragment::class.java.name
                        else LoginFragment::class.java.name
                    )
                    startActivity(intent)
                    dismiss()
                }
            }
            if (!offline) {
                // The toolbox: checks and fixers that work over the whole library.
                RoundButton(R.drawable.ic_round_handyman_24, R.string.toolbox, button, Modifier.padding(top = 4.dp, end = gap)) {
                    startActivity(Intent(requireContext(), ToolboxActivity::class.java))
                    dismiss()
                }
                // Cloud sync at a glance. Sync is silent by design, so without this nothing anywhere
                // tells "off", "working" and "needs you" apart. Collected rather than read once: a
                // pull or push can start and finish while the sheet is up.
                val sync by SyncStatus.state.collectAsState()
                RoundButton(cloudIcon(sync), R.string.cloud_sync, button, Modifier.padding(top = 4.dp, end = gap)) {
                    // Everything the icon can be reporting is acted on from the same screen.
                    startActivity(Intent(activity, SettingsBackupSyncActivity::class.java))
                    dismiss()
                }
                val unread = Anilist.unreadNotificationCount
                Box(Modifier.padding(top = 4.dp, end = 16.dp)) {
                    RoundButton(
                        if (unread > 0) R.drawable.ic_round_notifications_active_24
                        else R.drawable.ic_round_notifications_outline_24,
                        null, button,
                    ) {
                        startActivity(Intent(activity, NotificationActivity::class.java))
                        dismiss()
                    }
                    if (unread > 0) {
                        Box(
                            Modifier
                                .align(Alignment.BottomEnd)
                                .size(18.dp)
                                .background(themeColor(androidx.appcompat.R.attr.colorError), CircleShape),
                            contentAlignment = Centered,
                        ) {
                            Text(
                                unread.toString(),
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                style = viewText(
                                    Fonts.poppinsSemiBold, 12.sp,
                                    themeColor(com.google.android.material.R.attr.colorOnError),
                                ),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }

    /** One of the round buttons beside the account: an icon on a see-through disc. */
    @Composable
    private fun RoundButton(icon: Int, description: Int?, size: Dp, modifier: Modifier = Modifier, onClick: () -> Unit) {
        Box(
            modifier
                .size(size)
                .clickable(remember { MutableInteractionSource() }, null, onClick = onClick),
            contentAlignment = Centered,
        ) {
            Icon(
                painterResource(icon), description?.let { stringResource(it) },
                Modifier.size(24.dp), tint = colorResource(R.color.bg_opp),
            )
        }
    }

    private fun cloudIcon(state: SyncStatus.State) = when (state) {
        SyncStatus.State.Disabled -> R.drawable.ic_round_cloud_off_outline_24
        SyncStatus.State.Synced -> R.drawable.ic_round_cloud_done_outline_24
        SyncStatus.State.Downloading -> R.drawable.ic_round_cloud_download_outline_24
        SyncStatus.State.Uploading -> R.drawable.ic_round_cloud_upload_outline_24
        SyncStatus.State.Conflict -> R.drawable.ic_round_cloud_alert_outline_24
    }

    private fun confirmLogout() {
        requireContext().customAlertDialog().apply {
            setTitle(R.string.logout)
            setMessage(R.string.logout_confirm)
            setPosButton(R.string.yes) {
                Anilist.removeSavedToken()
                startMainActivity(requireActivity())
            }
            setNegButton(R.string.no)
            show()
        }
    }

    /**
     * Leaving or entering offline mode means leaving the current page too, since half of them do
     * not exist on the other side of the switch. Lifted verbatim from the old offline switch.
     */
    private fun switchOfflineMode(enabled: Boolean) {
        Timer().schedule(300) {
            // Written before navigating: the offline home leaves by itself when it finds itself
            // online with the preference off, which it would if it started before this landed.
            PrefManager.setVal(PrefName.OfflineMode, enabled)
            PrefManager.setVal(PrefName.OfflineModeAuto, false)
            when (pageType) {
                PageType.MANGA, PageType.ANIME, PageType.HOME -> {
                    // Entering offline mode: the single offline home is shown regardless of
                    // which page we came from.
                    startActivity(Intent(activity, NoInternet::class.java))
                }

                PageType.OfflineMANGA -> {
                    val intent = Intent(activity, MainActivity::class.java)
                    intent.putExtra("FRAGMENT_CLASS_NAME", MangaFragment::class.java.name)
                    startActivity(intent)
                }

                PageType.OfflineHOME -> {
                    val intent = Intent(activity, MainActivity::class.java)
                    intent.putExtra(
                        "FRAGMENT_CLASS_NAME",
                        if (Anilist.token != null) HomeFragment::class.java.name else LoginFragment::class.java.name
                    )
                    startActivity(intent)
                }

                PageType.OfflineANIME -> {
                    val intent = Intent(activity, MainActivity::class.java)
                    intent.putExtra("FRAGMENT_CLASS_NAME", AnimeFragment::class.java.name)
                    startActivity(intent)
                }
            }

            dismiss()
        }
    }

    companion object {
        /** The header's round buttons when there are four of them; see [AccountRow]. */
        private const val COMPACT_BUTTON_DP = 44
        private const val COMPACT_GAP_DP = 6

        enum class PageType {
            MANGA, ANIME, HOME, OfflineMANGA, OfflineANIME, OfflineHOME
        }

        fun newInstance(pageType: PageType): SettingsDialogFragment {
            val fragment = SettingsDialogFragment()
            val args = Bundle()
            args.putSerializable("pageType", pageType)
            fragment.arguments = args
            return fragment
        }
    }
}
