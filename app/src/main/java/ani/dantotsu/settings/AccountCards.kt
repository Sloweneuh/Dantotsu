package ani.dantotsu.settings

import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.isVisible
import ani.dantotsu.R
import ani.dantotsu.getThemeColor
import ani.dantotsu.loadImage
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.viewText
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors

/** The provider cards on the Accounts screen, in display order. */
enum class AccountProvider { ANILIST, MANGAUPDATES, MAL, MANGABAKA, KITSU, SIMKL, DISCORD, COMICK, MALSYNC }

sealed class AccountState {
    /** Never connected on any device. */
    data object SignedOut : AccountState()

    /** Not signed in on this device, but the account name synced from another one. */
    data class KnownAccount(val name: String) : AccountState()

    data class SignedIn(val name: String, val avatarUrl: String?) : AccountState()

    /** No login concept at all — an info source only (Comick, MALSync). */
    data object NoLogin : AccountState()
}

data class AccountCard(
    val provider: AccountProvider,
    val logoRes: Int,
    val label: String,
    val state: AccountState,
    /** false → the Login button is shown disabled (a tracker that needs AniList connected first). */
    val loginEnabled: Boolean = true,
    /** Discord only, when signed in: the current presence-status drawable for the badge. */
    val discordStatusRes: Int? = null,
)

/**
 * The provider cards on the Accounts screen, and which one is open. One card is open at a time;
 * an open card's rows are built by [rowsFor].
 */
class AccountCardsState(private val rowsFor: (AccountProvider) -> List<Settings>) {
    var cards by mutableStateOf<List<AccountCard>>(emptyList())
        private set
    private var open by mutableStateOf<AccountProvider?>(null)
    private val rows = mutableStateMapOf<AccountProvider, List<Settings>>()

    /**
     * Shows [list]. Nothing happens if it is what is shown already: rebuilding anyway rebuilt the
     * open card's rows on each return to the screen, throwing away the row a page had been opened
     * from just as that page's icon was flying home to it.
     */
    fun submit(list: List<AccountCard>) {
        if (list == cards) return
        cards = list
        open?.let { rows[it] = rowsFor(it) }
    }

    fun isOpen(provider: AccountProvider) = open == provider

    internal fun rowsOf(provider: AccountProvider): List<Settings> = rows[provider].orEmpty()

    /** Opens [provider]'s card, a no-op if it is already open: used to land a settings search on a
     *  setting inside it. */
    fun expand(provider: AccountProvider) {
        if (open == provider) return
        rows[provider] = rowsFor(provider)
        open = provider
    }

    internal fun toggle(provider: AccountProvider) {
        if (open == provider) open = null else expand(provider)
    }
}

/**
 * A vertical list of collapsible provider cards. Collapsed a card shows the mark, name, avatar and
 * a login/logout control; expanded it drops down that provider's own toggles and shortcuts.
 */
@Composable
fun AccountCards(
    state: AccountCardsState,
    anchors: SettingsAnchors?,
    onLogin: (AccountProvider) -> Unit,
    onLogout: (AccountProvider) -> Unit,
    onAvatarTap: (AccountProvider) -> Unit,
    onInfo: (AccountProvider) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        state.cards.forEach { card ->
            key(card.provider) {
                Spacer(Modifier.height(10.dp))
                AccountCardUi(card, state, anchors, onLogin, onLogout, onAvatarTap, onInfo)
            }
        }
    }
}

@Composable
private fun AccountCardUi(
    card: AccountCard,
    state: AccountCardsState,
    anchors: SettingsAnchors?,
    onLogin: (AccountProvider) -> Unit,
    onLogout: (AccountProvider) -> Unit,
    onAvatarTap: (AccountProvider) -> Unit,
    onInfo: (AccountProvider) -> Unit,
) {
    val colors = LocalViewColors.current
    val context = LocalContext.current
    val account = card.state
    val toggle = { state.toggle(card.provider) }
    CollapsibleCard(
        open = state.isOpen(card.provider),
        onToggle = toggle,
        rows = state.rowsOf(card.provider),
        anchors = anchors,
        anchorKey = card.provider.name,
        headerModifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
        chevronGap = 4.dp,
    ) {
        // The avatar stays as it is rather than taking an icon tile's colours.
        AndroidView(
            factory = { LayoutInflater.from(it).inflate(R.layout.account_avatar_frame, null, false) },
            update = { frame ->
                if (frame.tag != card) {
                    frame.tag = card
                    bindAvatar(frame, card)
                }
                frame.setOnClickListener {
                    if (account is AccountState.SignedIn) onAvatarTap(card.provider) else toggle()
                }
                frame.setOnLongClickListener {
                    it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    onInfo(card.provider)
                    true
                }
            },
            modifier = Modifier.size(46.dp),
        )
        Column(Modifier.weight(1f).padding(start = 14.dp, end = 6.dp)) {
            Text(
                when (account) {
                    is AccountState.SignedIn -> account.name.ifBlank { card.label }
                    is AccountState.KnownAccount -> account.name.ifBlank { card.label }
                    else -> card.label
                },
                style = viewText(Fonts.poppinsBold, 15.sp, colors.onSurface),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.alpha(if (account is AccountState.KnownAccount) 0.5f else 1f),
            )
            Text(
                when {
                    // An avatar and the Logout button already say "connected"; spelling it out too
                    // was the line most likely to get clipped on a narrow phone.
                    account is AccountState.SignedIn || account is AccountState.KnownAccount -> card.label
                    account is AccountState.NoLogin -> stringResource(R.string.account_info_source)
                    !card.loginEnabled -> stringResource(R.string.account_needs_anilist)
                    else -> stringResource(R.string.account_not_connected)
                },
                style = viewText(Fonts.poppinsSemiBold, 12.sp, colors.onSurfaceVariant),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.alpha(0.66f),
            )
        }
        HeaderIcon(R.drawable.ic_round_help_24, stringResource(R.string.cd_account_info), colors.onSurfaceVariant) {
            onInfo(card.provider)
        }
        when (account) {
            is AccountState.SignedIn -> {
                val error = remember { Color(MaterialColors.getColor(context, androidx.appcompat.R.attr.colorError, 0)) }
                HeaderIcon(
                    R.drawable.ic_round_logout_24, stringResource(R.string.logout), error,
                    Modifier.padding(start = 2.dp),
                ) { onLogout(card.provider) }
            }
            is AccountState.NoLogin -> Unit
            else -> AndroidView(
                factory = { LayoutInflater.from(it).inflate(R.layout.account_login_button, null, false) },
                update = { button ->
                    button.isEnabled = card.loginEnabled
                    button.setOnClickListener { onLogin(card.provider) }
                },
                modifier = Modifier.padding(start = 2.dp).height(36.dp),
            )
        }
    }
}

/** A 36dp icon button in a card header, its ripple unbounded as the View's borderless one. */
@Composable
private fun HeaderIcon(
    @DrawableRes icon: Int,
    description: String,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Image(
        painterResource(icon),
        contentDescription = description,
        colorFilter = ColorFilter.tint(tint),
        modifier = modifier
            .size(36.dp)
            .clickable(remember { MutableInteractionSource() }, ripple(bounded = false), onClick = onClick)
            .padding(7.dp),
    )
}

/** The user's photo or the provider's mark, and the badge over its corner. */
private fun bindAvatar(frame: View, card: AccountCard) {
    val ctx = frame.context
    val state = card.state
    val accent = ctx.getThemeColor(androidx.appcompat.R.attr.colorPrimary)
    val avatar = frame.findViewById<ImageView>(R.id.accountAvatar)
    val logo = frame.findViewById<ImageView>(R.id.accountLogo)
    val badgeCard = frame.findViewById<MaterialCardView>(R.id.accountBadgeCard)
    val badge = frame.findViewById<ImageView>(R.id.accountBadge)
    when {
        state is AccountState.SignedIn && !state.avatarUrl.isNullOrBlank() -> {
            avatar.isVisible = true
            logo.isVisible = false
            avatar.loadImage(state.avatarUrl)
        }
        state is AccountState.SignedIn -> {
            avatar.isVisible = false
            logo.isVisible = true
            logo.setImageResource(R.drawable.ic_round_person_24)
            logo.setColorFilter(accent)
        }
        else -> {
            avatar.isVisible = false
            logo.isVisible = true
            logo.setImageResource(card.logoRes)
            logo.setColorFilter(accent)
        }
    }
    val statusRes = card.discordStatusRes
    when {
        card.provider == AccountProvider.DISCORD && state is AccountState.SignedIn && statusRes != null -> {
            badgeCard.isVisible = true
            badgeCard.radius = 10.5f * ctx.resources.displayMetrics.density
            // The vectors' own `android:tint` isn't reliably applied through AppCompat, so colour
            // the dot explicitly instead of leaving it white.
            badge.imageTintList = null
            badge.setImageResource(statusRes)
            badge.setColorFilter(discordStatusColor(statusRes))
        }
        state is AccountState.SignedIn -> {
            badgeCard.isVisible = true
            badgeCard.radius = 7f * ctx.resources.displayMetrics.density
            badge.imageTintList = null
            badge.setImageResource(card.logoRes)
            badge.setColorFilter(accent)
        }
        else -> badgeCard.isVisible = false
    }
}

/** Matches each status drawable's own baked-in colour (see the discord_status_* vectors). */
private fun discordStatusColor(res: Int): Int = when (res) {
    R.drawable.discord_status_online -> 0xFF50A361.toInt()
    R.drawable.discord_status_idle -> 0xFFFF9F09.toInt()
    R.drawable.discord_status_dnd -> 0xFFEC3B37.toInt()
    else -> 0xFF81848F.toInt()
}
