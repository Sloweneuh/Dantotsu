package ani.dantotsu.settings

import android.view.View
import android.view.animation.OvershootInterpolator
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.viewText
import ani.dantotsu.util.animationsEnabled
import com.google.android.material.color.MaterialColors

/**
 * One collapsible group on a settings screen.
 *
 * [rows] and [summary] are lambdas rather than values because a group's contents and its collapsed
 * one-line summary both depend on preferences the rows themselves change — expanding a card has to
 * read the current state, not the state at the moment the screen was built.
 *
 * @param key      stable id, independent of the (localized, possibly parameterised) title. Used by
 *                 [SettingsSectionsState.expand] to land a settings-search result on a group.
 * @param summary  what the group reads as while collapsed, e.g. an interval. Blank hides the line.
 */
data class SettingsSection(
    val key: String,
    val title: String,
    val icon: Int,
    val summary: () -> String,
    val rows: () -> List<Settings>,
)

/**
 * Where the rows and cards of a Compose settings screen are, for the settings search to scroll to
 * and flash: each sits over a plain View of its own size (see [anchorView]), which the search's
 * View-based scrolling and highlighting work with as they did with the rows' own Views.
 */
class SettingsAnchors {
    private val rows = LinkedHashMap<Settings, View>()
    internal val cards = HashMap<String, View>()
    internal val headers = HashMap<String, View>()

    internal fun putRow(row: Settings, view: View) = rows.put(row, view)
    internal fun removeRow(row: Settings, view: View) = rows.remove(row, view)

    /**
     * The row titled [title]. A prefix match backs up the exact one because some rows render their
     * current setting into their own title, which no fixed string can equal.
     */
    fun rowTitled(title: String): View? =
        rows.entries.firstOrNull { it.key.isVisible && it.key.name == title }?.value
            ?: rows.entries.firstOrNull { it.key.isVisible && it.key.name.startsWith(title) }?.value

    /** The row tagged [key] (see [Settings.anchorKey]). */
    fun rowKeyed(key: String): View? =
        rows.entries.firstOrNull { it.key.isVisible && it.key.anchorKey == key }?.value
}

/**
 * A plain View under the composable it is placed in, the same size, that the settings search
 * scrolls to and flashes, and that a row's menus anchor to. [bleed] widens it on both sides: a row
 * inside a card is highlighted across the card's whole width, as it always was.
 */
@Composable
private fun AnchorView(modifier: Modifier, bleed: Dp = 0.dp, onView: (View) -> Unit) {
    AndroidView(
        factory = { View(it).also(onView) },
        modifier = modifier.layout { measurable, constraints ->
            val extra = bleed.roundToPx()
            val placeable = measurable.measure(
                constraints.copy(
                    minWidth = constraints.minWidth + 2 * extra,
                    maxWidth = constraints.maxWidth + 2 * extra,
                )
            )
            layout(constraints.maxWidth, placeable.height) { placeable.place(-extra, 0) }
        },
    )
}

/** View animation's overshoot, as res/anim/over_shoot.xml and SectionCard use it. */
private fun overshoot(tension: Float) = OvershootInterpolator(tension).let { Easing { x -> it.getInterpolation(x) } }

/**
 * A settings list in Compose, laid out as [SettingsAdapter] lays one out ([rowPlacements]).
 *
 * @param popIn rows scale in as they first appear, as a bound row does.
 * @param anchorBleed see [AnchorView].
 */
@Composable
fun SettingsRowList(
    rows: List<Settings>,
    modifier: Modifier = Modifier,
    tiled: Boolean = false,
    afterOtherContent: Boolean = false,
    popIn: Boolean = false,
    anchors: SettingsAnchors? = null,
    anchorBleed: Dp = 0.dp,
) {
    val placements = rowPlacements(rows, tiled, afterOtherContent)
    val popInOn = remember { popIn && PrefManager.getVal<Boolean>(PrefName.LayoutAnimations) }
    Column(modifier) {
        rows.forEachIndexed { i, row ->
            val place = placements[i] ?: return@forEachIndexed
            key(row) {
                Spacer(Modifier.height(place.top.dp))
                val scale = remember { Animatable(if (popInOn && row.type != 3) 0f else 1f) }
                if (popInOn && row.type != 3) {
                    LaunchedEffect(Unit) {
                        val speed = PrefManager.getVal<Float>(PrefName.AnimationSpeed)
                        scale.animateTo(1f, tween((150 * speed).toInt(), easing = overshoot(1.4f)))
                    }
                }
                Box(Modifier.scale(scale.value).alpha(if (row.isEnabled) 1f else 0.5f)) {
                    AnchorView(Modifier.matchParentSize(), anchorBleed) { view ->
                        row.state.view = view
                        anchors?.putRow(row, view)
                    }
                    SettingsRowUi(row, tiled, place.groupStart, place.groupEnd)
                }
                // Once the row is on screen, as SettingsAdapter runs it once the row is bound.
                DisposableEffect(row) {
                    row.attach?.invoke(row.state)
                    onDispose { anchors?.removeRow(row, row.state.view) }
                }
                if (place.bottom > 0f) Spacer(Modifier.height(place.bottom.dp))
            }
        }
    }
}

/**
 * Which of a screen's [sections] are open, and their rows while they are.
 *
 * @param stateKey where to remember which cards are open, or null not to.
 *
 * Worth persisting rather than holding in memory: a lot of these settings rebuild the screen — the
 * theme rows call [ani.dantotsu.reloadActivity], and everything from banner animations to blur
 * radius calls [ani.dantotsu.restartApp], both of which `finish()` and start a fresh Activity.
 * Neither carries saved instance state, so an in-memory set would collapse every card on each
 * change, dropping the user out of the group they were working in at exactly the moment they are
 * most likely to adjust the setting next to it.
 *
 * @param keepExpanded whether this launch restores the cards that were open: true when the screen
 * was opened *at* something (a search result naming a group), where collapsing what the user had
 * open would be the wrong greeting. A relaunch the screen triggered itself counts too, but is
 * detected through [markRelaunch]: restartApp and reloadActivity start a fresh Intent with no
 * extras, so from the outside it is indistinguishable from opening the screen for the first time.
 */
class SettingsSectionsState(
    val sections: List<SettingsSection>,
    private val stateKey: String? = null,
    keepExpanded: Boolean = false,
) {
    private var expanded by mutableStateOf(loadExpanded(keepExpanded))

    /** Bumped by [refreshSummaries]: the cards read their summaries again. */
    internal var version by mutableIntStateOf(0)
        private set

    private val rows = mutableStateMapOf<String, List<Settings>>()

    init {
        expanded.forEach { build(it) }
    }

    private fun prefKey() = "$EXPANDED_PREF_PREFIX$stateKey"
    private fun relaunchKey() = "$RELAUNCH_PREF_PREFIX$stateKey"

    private fun loadExpanded(keep: Boolean): Set<String> {
        if (stateKey == null) return emptySet()
        // Consumed on read: one relaunch, one restore.
        val relaunched = PrefManager.getCustomVal(relaunchKey(), false)
        if (relaunched) PrefManager.setCustomVal(relaunchKey(), false)
        if (!relaunched && !keep) {
            PrefManager.setCustomVal(prefKey(), "")
            return emptySet()
        }
        return PrefManager.getCustomVal(prefKey(), "")
            .split(SEPARATOR)
            .filter { it.isNotBlank() }
            .toSet()
    }

    private fun saveExpanded() {
        if (stateKey == null) return
        PrefManager.setCustomVal(prefKey(), expanded.joinToString(SEPARATOR))
    }

    /**
     * Call immediately before a restart or reload this screen triggers, so the groups the user has
     * open survive it.
     */
    fun markRelaunch() {
        if (stateKey != null) PrefManager.setCustomVal(relaunchKey(), true)
    }

    fun isOpen(key: String) = key in expanded

    internal fun rowsOf(key: String): List<Settings> = rows[key].orEmpty()

    private fun build(key: String) {
        sections.firstOrNull { it.key == key }?.let { rows[key] = it.rows() }
    }

    /** Opens [key]'s card, a no-op if it is already open: one card is open at a time. */
    fun expand(key: String) {
        if (key in expanded || sections.none { it.key == key }) return
        build(key)
        expanded = setOf(key)
        saveExpanded()
    }

    internal fun toggle(key: String) {
        if (key in expanded) {
            expanded = expanded - key
            saveExpanded()
        } else {
            expand(key)
        }
    }

    /**
     * Re-reads every card's summary, the only way a card changed from inside another one catches
     * up. An open card's rows are rebuilt only if they changed: rebuilding them every time threw
     * away the row a page had just been opened from, so coming back, that page's icon had no row
     * icon left to fly home to.
     */
    fun refreshSummaries() {
        version++
        expanded.forEach { key ->
            val fresh = sections.firstOrNull { it.key == key }?.rows() ?: return@forEach
            if (fresh.map { it.name } != rows[key]?.map { it.name }) rows[key] = fresh
        }
    }

    /** Builds [key]'s rows again, whatever changed in them. */
    fun rebuild(key: String) {
        if (key in expanded) build(key)
        version++
    }

    companion object {
        private const val EXPANDED_PREF_PREFIX = "settings_expanded_"
        private const val RELAUNCH_PREF_PREFIX = "settings_relaunch_"
        private const val SEPARATOR = ","

        /** Section state keys, so a screen and its stored expansion set can't drift apart. */
        const val STATE_NOTIFICATIONS = "notifications"
        const val STATE_APPEARANCE = "appearance"
        const val STATE_SOURCES = "sources"
    }
}

private const val CARD_MS = 280

/** A vertical list of collapsible section cards, each opening into its own rows. */
@Composable
fun SettingsSectionCards(state: SettingsSectionsState, anchors: SettingsAnchors? = null, modifier: Modifier = Modifier) {
    Column(modifier) {
        state.sections.forEach { section ->
            key(section.key) {
                Spacer(Modifier.height(10.dp))
                SectionCardUi(section, state, anchors)
            }
        }
    }
}

@Composable
private fun SectionCardUi(section: SettingsSection, state: SettingsSectionsState, anchors: SettingsAnchors?) {
    CollapsibleCard(
        open = state.isOpen(section.key),
        onToggle = { state.toggle(section.key) },
        rows = state.rowsOf(section.key),
        anchors = anchors,
        anchorKey = section.key,
        headerModifier = SectionHeaderPadding,
        chevronGap = 8.dp,
    ) { tint ->
        val summary = remember(state.version) { section.summary() }
        SectionHeader(section.icon, section.title, summary, tint)
    }
}

/** The padding of a section card's header, item_settings_section_header.xml's. */
internal val SectionHeaderPadding = Modifier.heightIn(min = 68.dp).padding(horizontal = 14.dp, vertical = 12.dp)

/** A section card's header up to its chevron: icon tile, title and (unless blank) summary. */
@Composable
internal fun RowScope.SectionHeader(icon: Int, title: String, summary: String?, tint: CardTint) {
    val colors = LocalViewColors.current
    if (icon != 0) {
        Box(
            Modifier.size(40.dp).background(tint.tile, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painterResource(icon),
                contentDescription = null,
                colorFilter = ColorFilter.tint(tint.icon),
                modifier = Modifier.size(22.dp),
            )
        }
    }
    Column(Modifier.weight(1f).padding(start = if (icon != 0) 14.dp else 0.dp)) {
        Text(
            title,
            style = viewText(Fonts.poppinsBold, 15.sp, colors.onSurface),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!summary.isNullOrBlank()) {
            Text(
                summary,
                style = viewText(Fonts.poppins, 12.sp, colors.onSurfaceVariant),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** A card header's icon tile colours, which follow the card open and shut. */
class CardTint(val tile: Color, val icon: Color)

/**
 * A collapsible settings card: a soft filled surface while shut; open, a wash of the theme's primary
 * and its icon tile filled solid, so the group being worked in stands out from the ones around it.
 * Opening grows it to its [rows], which drift down into place as they fade in. The whole card gives
 * a little under the finger while its header is pressed.
 *
 * @param header the header's content up to the chevron, which the card adds [chevronGap] after it.
 * @param anchorKey the card's (and its header's) key in [anchors].
 */
@Composable
internal fun CollapsibleCard(
    open: Boolean,
    onToggle: () -> Unit,
    rows: List<Settings>,
    anchors: SettingsAnchors?,
    anchorKey: String,
    headerModifier: Modifier,
    chevronGap: Dp,
    header: @Composable RowScope.(CardTint) -> Unit,
) = CollapsibleCard(
    open, onToggle, anchors, anchorKey, headerModifier, chevronGap,
    hasBody = rows.isNotEmpty(), header = header,
) {
    Column {
        Box(
            Modifier
                .padding(horizontal = 18.dp)
                .fillMaxWidth()
                .height(1.dp)
                .alpha(0.5f)
                .background(LocalViewColors.current.outlineVariant),
        )
        SettingsRowList(
            rows,
            Modifier.padding(horizontal = 16.dp).padding(bottom = 10.dp),
            anchors = anchors,
            anchorBleed = 16.dp,
        )
    }
}

/**
 * [CollapsibleCard] around any [body].
 *
 * @param nested a sub-section drawn inside another card: no fill or corners of its own, and no give
 * under the finger, only the header's open and shut colours.
 */
@Composable
internal fun CollapsibleCard(
    open: Boolean,
    onToggle: () -> Unit,
    anchors: SettingsAnchors?,
    anchorKey: String,
    headerModifier: Modifier,
    chevronGap: Dp,
    hasBody: Boolean = true,
    nested: Boolean = false,
    header: @Composable RowScope.(CardTint) -> Unit,
    body: @Composable () -> Unit,
) {
    val colors = LocalViewColors.current
    val animate = remember { animationsEnabled }
    fun <T> spec(ms: Int = CARD_MS) = if (animate) tween<T>(ms, easing = FastOutSlowInEasing) else snap()

    val fill by animateColorAsState(
        if (open) Color(MaterialColors.layer(colors.surface.toArgb(), colors.primary.toArgb(), 0.09f)) else colors.tile,
        spec(), label = "fill",
    )
    val tile by animateColorAsState(if (open) colors.primary else colors.primary.withAlpha(36), spec(), label = "tile")
    val icon by animateColorAsState(if (open) colors.onPrimary else colors.primary, spec(), label = "icon")
    val chevronBack by animateColorAsState(
        if (open) colors.primary.withAlpha(40) else colors.onSurface.withAlpha(18), spec(), label = "chevronBack",
    )
    val chevron by animateColorAsState(if (open) colors.primary else colors.onSurfaceVariant, spec(), label = "chevron")
    val turn by animateFloatAsState(
        if (open) 180f else 0f,
        if (animate) tween(CARD_MS + 80, easing = overshoot(1.6f)) else snap(),
        label = "turn",
    )

    // Around the header rather than the card's centre: the card changes height as the tap opens or
    // closes it, and a moving pivot would drag the header along.
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press = remember { Animatable(1f) }
    LaunchedEffect(pressed) {
        if (!animate || nested) return@LaunchedEffect
        if (pressed) press.animateTo(0.98f, tween(120, easing = FastOutSlowInEasing))
        else press.animateTo(1f, tween(220, easing = overshoot(2f)))
    }
    var headerHeight by remember { mutableIntStateOf(0) }
    val drift = with(LocalDensity.current) { 12.dp.roundToPx() }

    Box(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = press.value
                scaleY = press.value
                transformOrigin = TransformOrigin(0.5f, if (size.height > 0) headerHeight / 2f / size.height else 0.5f)
            },
    ) {
        AnchorView(Modifier.matchParentSize()) { anchors?.cards?.put(anchorKey, it) }
        Column(if (nested) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(fill)) {
            Box(Modifier.onSizeChanged { headerHeight = it.height }) {
                AnchorView(Modifier.matchParentSize()) { anchors?.headers?.put(anchorKey, it) }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(interaction, ripple(), onClick = onToggle)
                        .then(headerModifier),
                    verticalAlignment = ViewCenter,
                ) {
                    header(CardTint(tile, icon))
                    Image(
                        painterResource(ani.dantotsu.R.drawable.ic_round_arrow_drop_down_24),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(chevron),
                        modifier = Modifier
                            .padding(start = chevronGap)
                            .size(32.dp)
                            .rotate(turn)
                            .background(chevronBack, CircleShape)
                            .padding(4.dp),
                    )
                }
            }
            // The divider and rows together, growing open with their contents drifting down into
            // place as they fade in, and fading as the card shrinks over them.
            AnimatedVisibility(
                visible = open && hasBody,
                enter = if (!animate) EnterTransition.None else
                    expandVertically(tween(CARD_MS, easing = FastOutSlowInEasing), expandFrom = Alignment.Top) +
                        fadeIn(tween(CARD_MS, delayMillis = 60, easing = FastOutSlowInEasing)) +
                        slideInVertically(tween(CARD_MS, delayMillis = 60, easing = FastOutSlowInEasing)) { -drift },
                exit = if (!animate) ExitTransition.None else
                    shrinkVertically(tween(CARD_MS, easing = FastOutSlowInEasing), shrinkTowards = Alignment.Top) +
                        fadeOut(tween(CARD_MS / 2)),
            ) {
                body()
            }
        }
    }
}

/** [color] at [alpha] (out of 255) of its own alpha, as MaterialColors.compositeARGBWithAlpha. */
private fun Color.withAlpha(alpha: Int) = Color(MaterialColors.compositeARGBWithAlpha(toArgb(), alpha))

/**
 * A settings page's own list, as `SettingsAdapter(rows, tiled = true)` showed it: tiled, each row
 * popping in as it appears (a row replaced by a changed copy pops in again, as a rebound one did).
 * [rows] is read inside the composition, so a page that keeps them in snapshot state redraws as
 * they change.
 */
fun androidx.compose.ui.platform.ComposeView.setSettingsRows(anchors: SettingsAnchors, rows: () -> List<Settings>) =
    setContent {
        ani.dantotsu.ui.compose.ViewTheme {
            SettingsRowList(rows(), tiled = true, popIn = true, anchors = anchors)
        }
    }
