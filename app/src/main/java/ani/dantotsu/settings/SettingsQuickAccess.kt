package ani.dantotsu.settings

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.view.HapticFeedbackConstants
import android.view.View
import android.os.SystemClock
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.ui.compose.CoverImage
import ani.dantotsu.ui.compose.LocalViewColors
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.databinding.ItemQuickSettingsBinding
import ani.dantotsu.isOnline
import ani.dantotsu.loadImage
import ani.dantotsu.profile.ProfileActivity
import ani.dantotsu.setSafeOnClickListener
import ani.dantotsu.settings.SettingsDialogFragment.Companion.PageType
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

// Reaching the settings sheet used to mean going all the way back to a main tab, because the only
// thing that opened it was the avatar in the home/anime/manga headers. The helpers here put it
// within reach of every other screen without adding chrome to bars that are already full:
//
//  - bindQuickSettings() on screens whose top bar has room for the visible item_quick_settings
//    button (the same avatar affordance the main tabs use).
//  - enableSettingsLongPress() on the in-app back arrow everywhere else, so the entry point exists
//    even where nothing new can be drawn.
//
// Deliberately not wired to the system back button: gesture navigation has no long-press, and
// overloading hardware back would break the one gesture users rely on to leave a screen.

private const val SETTINGS_SHEET_TAG = "settingsSheet"

/**
 * Opens the settings sheet, ignoring the request if one is already up or the activity has already
 * saved its state — long-presses and stray taps arrive at both of those moments.
 */
fun FragmentActivity.openSettingsSheet(pageType: PageType = PageType.HOME) {
    val manager = supportFragmentManager
    if (manager.isStateSaved || manager.isDestroyed) return
    if (manager.findFragmentByTag(SETTINGS_SHEET_TAG) != null) return
    SettingsDialogFragment.newInstance(pageType).show(manager, SETTINGS_SHEET_TAG)
}

/**
 * Makes a long-press on [this] open the settings sheet, leaving its normal click alone.
 *
 * Applied to in-app back arrows: they exist on virtually every screen, sit in the same corner
 * everywhere, and have no long-press behaviour of their own to collide with.
 */
fun View.enableSettingsLongPress(pageType: PageType = PageType.HOME) {
    setOnLongClickListener {
        val activity = context.findFragmentActivity() ?: return@setOnLongClickListener false
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        activity.openSettingsSheet(pageType)
        true
    }
}

/**
 * Wires up the included `item_quick_settings` button: tap opens the sheet, long-press jumps
 * straight to the profile, mirroring the home header avatar.
 *
 * Pass `useAvatar = false` on screens that already show somebody's avatar — the profile page in
 * particular, where a second, smaller face next to the one being viewed just reads as confusion.
 * Those keep the placeholder glyph.
 */
fun ItemQuickSettingsBinding.bindQuickSettings(
    pageType: PageType = PageType.HOME,
    useAvatar: Boolean = true
) {
    val activity = root.context.findFragmentActivity() ?: return
    bindQuickSettings(activity, pageType, useAvatar)
}

fun ItemQuickSettingsBinding.bindQuickSettings(
    activity: FragmentActivity,
    pageType: PageType = PageType.HOME,
    useAvatar: Boolean = true
) {
    root.setSafeOnClickListener { activity.openSettingsSheet(pageType) }

    val offline = !isOnline(activity) || PrefManager.getVal<Boolean>(PrefName.OfflineMode)
    val avatar = Anilist.avatar
    if (useAvatar && !offline && Anilist.token != null && !avatar.isNullOrEmpty()) {
        // The glyph is only a placeholder for the signed-in user; once we have their picture the
        // tint baked into the layout would wash it out.
        quickSettingsAvatar.imageTintList = null
        quickSettingsAvatar.setPadding(0, 0, 0, 0)
        quickSettingsAvatar.loadImage(avatar)
        root.setOnLongClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            ContextCompat.startActivity(
                activity, Intent(activity, ProfileActivity::class.java)
                    .putExtra("userId", Anilist.userid), null
            )
            true
        }
    }
}

/** Views only ever see a themed [ContextWrapper], so the hosting activity has to be unwrapped. */
private tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}

/**
 * The quick-settings button (item_quick_settings) in Compose: a 36dp disc, raised as the CardView
 * was (2dp + 7dp), showing the signed-in user's avatar or a person glyph. A tap opens the settings
 * sheet; with an avatar, a long press opens the user's profile.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun QuickSettingsChip(
    pageType: PageType = PageType.HOME,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    /** Off for the person glyph even when signed in (another user's profile, beside their avatar). */
    useAvatar: Boolean = true,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findFragmentActivity() } ?: return
    val avatar = remember {
        val offline = !isOnline(activity) || PrefManager.getVal<Boolean>(PrefName.OfflineMode)
        Anilist.avatar.takeIf { useAvatar && !offline && Anilist.token != null && !it.isNullOrEmpty() }
    }
    val haptics = LocalHapticFeedback.current
    var lastClick by remember { mutableLongStateOf(0L) }
    val label = stringResource(R.string.settings)
    Box(
        modifier
            .size(size)
            .shadow(9.dp, CircleShape)
            .background(colorResource(R.color.nav_bg), CircleShape)
            .combinedClickable(
                remember { MutableInteractionSource() },
                indication = null,
                onLongClick = if (avatar == null) null else {
                    {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        ContextCompat.startActivity(
                            activity,
                            Intent(activity, ProfileActivity::class.java).putExtra("userId", Anilist.userid),
                            null,
                        )
                    }
                },
            ) {
                val now = SystemClock.elapsedRealtime()
                if (now - lastClick >= 1000) {
                    lastClick = now
                    activity.openSettingsSheet(pageType)
                }
            }
            .semantics { contentDescription = label },
    ) {
        if (avatar != null) {
            CoverImage(avatar, null, Modifier.fillMaxSize(), corner = 0.dp)
        } else {
            Icon(
                painterResource(R.drawable.ic_round_person_24),
                null,
                Modifier.fillMaxSize().padding(6.dp),
                tint = LocalViewColors.current.onBackground,
            )
        }
    }
}
