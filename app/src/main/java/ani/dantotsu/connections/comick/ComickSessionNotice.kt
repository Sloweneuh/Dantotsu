package ani.dantotsu.connections.comick

import android.app.Activity
import android.content.Context
import androidx.core.content.edit
import ani.dantotsu.App
import ani.dantotsu.R
import ani.dantotsu.currActivity
import ani.dantotsu.util.AppNotices
import ani.dantotsu.util.Logger
import ani.dantotsu.util.TopBanner
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

/**
 * Says that the Comick connection ended on its own — the refresh token was refused, or the access
 * token ran out with no refresh token to renew it — and offers to sign in again.
 *
 * Without it the only sign is the library, sync and release checks quietly going stale. Usually
 * found by a background check, so the pending state is kept on disk (in Comick's own preferences
 * file, which neither syncs nor backs up) until the user reconnects, disconnects or dismisses it.
 */
object ComickSessionNotice {

    const val ID = "comick_session"

    private const val PREFS_NAME = "ani.dantotsu.comick_oauth"
    private const val KEY_EXPIRED = "session_expired"

    private fun prefs() = (App.context ?: currActivity())?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isPending(): Boolean = prefs()?.getBoolean(KEY_EXPIRED, false) == true

    /** The session ended without the user signing out. Shown at once when the app is in front. */
    fun raise() {
        prefs()?.edit { putBoolean(KEY_EXPIRED, true) }
        Logger.log("ComickSessionNotice: Comick sign-in expired")
        MainScope().launch {
            currActivity()?.let { runCatching { AppNotices.showPending(it) } }
        }
    }

    fun clear() {
        if (!isPending()) return
        prefs()?.edit { remove(KEY_EXPIRED) }
        AppNotices.dismissStale()
    }

    fun spec(activity: Activity) = TopBanner.Spec(
        id = ID,
        iconRes = R.drawable.ic_comick,
        title = activity.getString(R.string.comick_session_expired),
        subtitle = activity.getString(R.string.comick_session_expired_desc),
        actionLabel = activity.getString(R.string.comick_reconnect),
        // Cleared when the new login lands, not here: a cancelled Custom Tab leaves it expired.
        onAction = { current -> Comick.loginIntent(current) },
        onDismiss = { prefs()?.edit { remove(KEY_EXPIRED) } },
    )
}
