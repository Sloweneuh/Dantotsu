package ani.dantotsu.settings

import android.content.res.ColorStateList
import kotlin.math.roundToInt
import kotlin.math.pow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.layout.Layout
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import android.view.ViewGroup
import android.widget.ImageView
import androidx.annotation.DrawableRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import ani.dantotsu.R
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.elegantTextHeight
import ani.dantotsu.ui.compose.viewText
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import ani.dantotsu.ui.compose.themeColor

/**
 * A row of a settings list ([SettingsAdapter]) in Compose, drawn as its View layout was.
 *
 * @param tiled the row stands on its own tile (a list directly on a settings screen), its corners
 *              round where its group begins ([groupStart]) and ends ([groupEnd]).
 */
@Composable
internal fun SettingsRowUi(row: Settings, tiled: Boolean, groupStart: Boolean, groupEnd: Boolean) {
    when (row.type) {
        3 -> RowHeader(row.state.title, tiled)
        2 -> SwitchRow(row, tiled, groupStart, groupEnd)
        4 -> SliderRow(row, tiled, groupStart, groupEnd)
        5, 6 -> ControlRow(row, tiled, groupStart, groupEnd)
        else -> PlainRow(row, tiled, groupStart, groupEnd)
    }
}

/** A small capitalised header over a group of rows. On tiles, it lines up with their icons. */
@Composable
private fun RowHeader(text: String, tiled: Boolean) {
    Text(
        text.uppercase(),
        style = viewText(Fonts.poppinsBold, 11.sp, LocalViewColors.current.primary, letterSpacing = (11 * 0.08).sp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = if (tiled) 16.dp else 0.dp),
    )
}

/**
 * The row's frame: its tile and press ripple on a tiled list; nothing to see otherwise, where a
 * row (as its View did) shows no press at all. A row with no [onClick] takes no taps itself (its
 * control does), and has no ripple.
 *
 * @param tilePadding the tile's padding above and below the row.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Modifier.rowFrame(
    tiled: Boolean,
    groupStart: Boolean,
    groupEnd: Boolean,
    onClick: (() -> Unit)?,
    onLongClick: (() -> Unit)? = null,
    tilePadding: Dp = 8.dp,
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    if (!tiled) {
        return if (onClick == null) this
        else combinedClickable(interaction, indication = null, onClick = onClick, onLongClick = onLongClick)
    }
    val top = if (groupStart) TileOuterRadius else TileInnerRadius
    val bottom = if (groupEnd) TileOuterRadius else TileInnerRadius
    return clip(RoundedCornerShape(top, top, bottom, bottom))
        .background(LocalViewColors.current.tile)
        .let {
            if (onClick == null) it
            else it.combinedClickable(interaction, indication = ripple(), onClick = onClick, onLongClick = onLongClick)
        }
        .padding(horizontal = 16.dp, vertical = tilePadding)
}

/** Centred as a LinearLayout centres: an odd pixel left goes below, where Compose puts it above. */
internal val ViewCenter = Alignment.Vertical { size, space -> (space - size) / 2 }

/** [ViewCenter] across: a LinearLayout's centre_horizontal, the odd pixel to the left. */
internal val ViewCenterHorizontally = Alignment.Horizontal { size, space, _ -> (space - size) / 2 }

/** The 24dp margin rows give their icons, which a tile trades for its own padding. */
private fun iconMargin(tiled: Boolean): Dp = if (tiled) 16.dp else 24.dp

@Composable
private fun minTextHeight(): Dp = with(LocalDensity.current) { 44.sp.toDp() }

@Composable
private fun PlainRow(row: Settings, tiled: Boolean, groupStart: Boolean, groupEnd: Boolean) {
    val state = row.state
    val colors = LocalViewColors.current
    Row(
        Modifier.fillMaxWidth().rowFrame(
            tiled, groupStart, groupEnd,
            onClick = { if (row.isEnabled) row.onClick?.invoke(state) },
            onLongClick = row.onLongClick,
        ),
        verticalAlignment = ViewCenter,
    ) {
        RowIcon(state, Modifier.padding(vertical = iconMargin(tiled)).padding(end = 24.dp))
        Column(Modifier.weight(1f).heightIn(min = minTextHeight())) {
            Text(state.title, style = viewText(Fonts.poppinsBold, 16.sp, colors.onSurface))
            // Shown even when empty, a blank line, as the row always had.
            Desc(state.desc)
            if (state.attachShown) {
                if (state.attachCreated) {
                    AndroidView(
                        factory = {
                            state.attachView.also { (it.parent as? ViewGroup)?.removeView(it) }
                        },
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    )
                } else {
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
        if (state.extraIcon != 0) {
            SideIcon(state.extraIcon, state.onExtraClick, Modifier.padding(end = 12.dp))
        }
        // A tile reads as tappable on its own; the chevron only crowded it.
        if (row.isActivity && !tiled) {
            SideIcon(
                state.trailingIcon.takeIf { it != 0 } ?: R.drawable.ic_round_arrow_forward_ios_24,
                state.onTrailingClick,
                Modifier.padding(vertical = iconMargin(tiled)),
                spinning = state.trailingSpinning,
            )
        }
    }
}

@Composable
private fun SwitchRow(row: Settings, tiled: Boolean, groupStart: Boolean, groupEnd: Boolean) {
    val state = row.state
    val colors = LocalViewColors.current
    // The value the row's callback last heard. Setting [SettingsRowState.checked] from outside
    // calls the row as a tap does, as setting the View's isChecked did.
    val applied = remember(state) { booleanArrayOf(state.checked) }
    fun apply(checked: Boolean) {
        if (applied[0] == checked) return
        applied[0] = checked
        if (!row.isEnabled) return
        row.isChecked = checked
        row.switch?.invoke(checked, state)
    }
    LaunchedEffect(state, state.checked) { apply(state.checked) }
    val toggle: (Boolean) -> Unit = { checked ->
        if (row.isEnabled) {
            state.checked = checked
            apply(checked)
        }
    }
    Row(
        Modifier.fillMaxWidth().rowFrame(tiled, groupStart, groupEnd, onClick = {}, onLongClick = row.onLongClick),
        verticalAlignment = ViewCenter,
    ) {
        RowIcon(state, Modifier.padding(vertical = iconMargin(tiled)).padding(end = 24.dp))
        Column(
            Modifier.fillMaxWidth().heightIn(min = minTextHeight()),
            verticalArrangement = Arrangement.Center,
        ) {
            // The title was the switch's own text, so tapping it flips the switch too.
            Row(
                Modifier.clickable(remember { MutableInteractionSource() }, indication = null) {
                    toggle(!state.checked)
                },
                verticalAlignment = ViewCenter,
            ) {
                Text(
                    state.title,
                    // The switch's text appearance (bodyMedium) spaced its letters 0.0179em apart.
                    style = viewText(Fonts.poppinsBold, 16.sp, colors.onBackground, letterSpacing = 0.0178571429.em),
                    modifier = Modifier.weight(1f).elegantTextHeight(R.font.poppins_bold, 16.sp),
                )
                RowSwitch(state.checked, row.isEnabled, toggle)
            }
            if (state.desc.isNotEmpty() || state.extraIcon != 0) {
                Row {
                    Box(Modifier.weight(1f)) { if (state.desc.isNotEmpty()) Desc(state.desc) }
                    if (state.extraIcon != 0) {
                        SideIcon(state.extraIcon, state.onExtraClick, Modifier.padding(top = 6.dp, end = 12.dp))
                    }
                }
            }
        }
    }
}

/** The MaterialSwitch the rows had: its thumb in the accent while off, the background's colour while on. */
@Composable
private fun RowSwitch(checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    val colors = LocalViewColors.current
    val background = themeColor(android.R.attr.colorBackground)
    val track = themeColor(com.google.android.material.R.attr.colorSurfaceContainerHighest)
    val outline = themeColor(com.google.android.material.R.attr.colorOutline)
    Switch(
        checked = checked,
        onCheckedChange = onChange,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = background,
            checkedTrackColor = colors.primary,
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = colors.primary,
            uncheckedTrackColor = track,
            uncheckedBorderColor = outline,
        ),
    )
}

/** A row's second line: dimmed, kept clear of the row's end. */
@Composable
private fun Desc(text: String) {
    Box(Modifier.alpha(0.66f).padding(end = 28.dp)) {
        Text(text, style = viewText(Fonts.poppinsSemiBold, 14.sp, LocalViewColors.current.onSurfaceVariant))
    }
}

/** The row's icon: a real ImageView, which a page transition carries into the page the row opens. */
@Composable
private fun RowIcon(state: SettingsRowState, modifier: Modifier) {
    val primary = LocalViewColors.current.primary.toArgb()
    AndroidView(
        factory = { ImageView(it).also { view -> state.iconImage = view } },
        update = { view ->
            state.iconImage = view
            view.setImageDrawable(ContextCompat.getDrawable(view.context, state.icon))
            view.imageTintList = ColorStateList.valueOf(state.iconColor ?: primary)
            view.setSpinning(state.iconSpinning)
        },
        modifier = modifier.size(24.dp),
    )
}

/** A 24dp icon at the row's end, tapped apart from the row when it has [onClick]. */
@Composable
private fun SideIcon(@DrawableRes icon: Int, onClick: (() -> Unit)?, modifier: Modifier, spinning: Boolean = false) {
    Image(
        painterResource(icon),
        contentDescription = null,
        colorFilter = ColorFilter.tint(LocalViewColors.current.primary),
        modifier = modifier.size(24.dp)
            .let { if (spinning) it.spinning() else it }
            .let {
                if (onClick == null) it
                else it.clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            },
    )
}

/** Turns forever, as res/anim/rotate_indefinite turns an ImageView ([setSpinning]). */
@Composable
private fun Modifier.spinning(): Modifier {
    val angle by rememberInfiniteTransition("spin").animateFloat(
        0f, -360f, infiniteRepeatable(tween(700, easing = LinearEasing)), "angle",
    )
    return graphicsLayer { rotationZ = angle }
}

/** A control row's title: the rows with a control set theirs with elegantTextHeight. */
@Composable
private fun ControlTitle(text: String, modifier: Modifier = Modifier, letterSpacing: TextUnit = TextUnit.Unspecified) {
    Text(
        text,
        style = viewText(Fonts.poppinsBold, 16.sp, LocalViewColors.current.onBackground, letterSpacing),
        modifier = modifier.elegantTextHeight(R.font.poppins_bold, 16.sp),
    )
}

/** A row whose control is a slider under its text, the live value beside the title. */
@Composable
private fun SliderRow(row: Settings, tiled: Boolean, groupStart: Boolean, groupEnd: Boolean) {
    val state = row.state
    val cfg = row.slider ?: return
    val colors = LocalViewColors.current
    var value by remember(cfg) { mutableFloatStateOf(cfg.value.coerceIn(cfg.from, cfg.to)) }
    Row(
        Modifier.fillMaxWidth().rowFrame(tiled, groupStart, groupEnd, onClick = null),
        verticalAlignment = ViewCenter,
    ) {
        RowIcon(state, Modifier.padding(vertical = iconMargin(tiled)).padding(end = 24.dp))
        Column(
            Modifier.fillMaxWidth().heightIn(min = minTextHeight()),
            verticalArrangement = Arrangement.Center,
        ) {
            // Baseline to baseline, as a horizontal LinearLayout lines up its text.
            Row {
                ControlTitle(state.title, Modifier.weight(1f).alignByBaseline())
                cfg.format?.invoke(value)?.let {
                    Text(
                        it,
                        style = viewText(Fonts.poppinsBold, 16.sp, colors.primary),
                        modifier = Modifier.alignByBaseline().padding(horizontal = 12.dp),
                    )
                }
            }
            // A slider whose reading says it all (a size, a percentage) has no description.
            if (state.desc.isNotEmpty()) Desc(state.desc)
            RowSlider(cfg, value, row.isEnabled) {
                value = it
                // Only a drag commits: several of these rows restart the app when written.
                if (row.isEnabled) cfg.onChange(it)
            }
        }
    }
}

/**
 * A row with a control at its end, a segmented choice (type 5) or a stepper (type 6): beside the
 * text when the title keeps to one line and the description to two there, under the text
 * otherwise (as ControlRowLayout lays it out).
 */
@Composable
private fun ControlRow(row: Settings, tiled: Boolean, groupStart: Boolean, groupEnd: Boolean) {
    val state = row.state
    val colors = LocalViewColors.current
    val measurer = rememberTextMeasurer()
    val titleStyle = viewText(Fonts.poppinsBold, 16.sp, colors.onBackground)
    val descStyle = viewText(Fonts.poppinsSemiBold, 14.sp, colors.onSurfaceVariant)
    val titleLayout = remember { arrayOfNulls<TextLayoutResult>(1) }
    val density = LocalDensity.current
    val iconGap = with(density) { 24.dp.roundToPx() }
    val besideGap = with(density) { 12.dp.roundToPx() }
    val belowGap = with(density) { 10.dp.roundToPx() }
    Layout(
        content = {
            RowIcon(state, Modifier)
            Column {
                Text(
                    state.title,
                    style = titleStyle,
                    onTextLayout = { titleLayout[0] = it },
                    modifier = Modifier.fillMaxWidth().elegantTextHeight(R.font.poppins_bold, 16.sp),
                )
                if (state.desc.isNotEmpty()) {
                    Box(Modifier.alpha(0.66f)) { Text(state.desc, style = descStyle, modifier = Modifier.fillMaxWidth()) }
                }
            }
            when (row.type) {
                5 -> ChoiceControl(row)
                else -> StepperControl(row)
            }
        },
        modifier = Modifier.fillMaxWidth()
            .rowFrame(tiled, groupStart, groupEnd, onClick = null, tilePadding = 12.dp)
            .padding(vertical = if (tiled) 0.dp else 12.dp),
    ) { measurables, constraints ->
        val (iconM, textM, controlM) = measurables
        val loose = Constraints()
        val icon = iconM.measure(loose)
        val control = controlM.measure(loose)
        val width = constraints.maxWidth
        val textStart = icon.width + iconGap
        val besideWidth = width - textStart - control.width - besideGap
        fun fits(w: Int): Boolean {
            val titleFits = measurer.measure(state.title, titleStyle, softWrap = false).size.width <= w
            val descFits = state.desc.isEmpty() ||
                measurer.measure(state.desc, descStyle, constraints = Constraints(maxWidth = w)).lineCount <= 2
            return titleFits && descFits
        }
        val beside = besideWidth > 0 && fits(besideWidth)
        val textWidth = if (beside) besideWidth else width - textStart
        val text = textM.measure(Constraints.fixedWidth(textWidth.coerceAtLeast(0)))
        val height = if (beside) maxOf(text.height, control.height, icon.height)
        else maxOf(text.height, icon.height) + belowGap + control.height
        layout(width, height) {
            if (beside) {
                fun centred(h: Int) = (height - h) / 2
                icon.place(0, centred(icon.height))
                text.place(textStart, centred(text.height))
                control.place(width - control.width, centred(control.height))
            } else {
                // The icon level with the title's first line, as on the rows whose text wraps.
                val firstLine = titleLayout[0]?.getLineBottom(0)?.toInt() ?: icon.height
                icon.place(0, maxOf(0, (firstLine - icon.height) / 2))
                text.place(textStart, 0)
                control.place(textStart, maxOf(text.height, icon.height) + belowGap)
            }
        }
    }
}

/** The Material slider the rows had: a track that thins to a gap round its bar of a handle. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RowSlider(cfg: SliderConfig, value: Float, enabled: Boolean, onChange: (Float) -> Unit) {
    val colors = LocalViewColors.current
    val container = themeColor(com.google.android.material.R.attr.colorSecondaryContainer)
    val onContainer = themeColor(com.google.android.material.R.attr.colorOnSecondaryContainer)
    val steps = if (cfg.stepSize > 0f) ((cfg.to - cfg.from) / cfg.stepSize).roundToInt() - 1 else 0
    val sliderColors = SliderDefaults.colors(
        thumbColor = colors.primary,
        activeTrackColor = colors.primary,
        activeTickColor = colors.onPrimary,
        inactiveTrackColor = container,
        inactiveTickColor = onContainer,
    )
    Slider(
        value = value,
        onValueChange = onChange,
        valueRange = cfg.from..cfg.to,
        steps = steps.coerceAtLeast(0),
        enabled = enabled,
        colors = sliderColors,
        // The View inset its track by the handle's half width and a little; this Slider less.
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp).padding(horizontal = 12.dp),
        track = {
            // No dot at the end of the track: the View showed its last tick there.
            SliderDefaults.Track(it, colors = sliderColors, enabled = enabled, drawStopIndicator = null)
        },
    )
}

/**
 * A type 5 row's segmented choice, the Design Lab's connected button group: the option lit is the
 * one selected, which only the row decides.
 */
@Composable
private fun ChoiceControl(row: Settings) {
    val cfg = row.choice ?: return
    var selected by remember(cfg) { mutableIntStateOf(cfg.selected) }
    val visible = cfg.options.withIndex().filter { it.value.visible }
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        visible.forEachIndexed { position, (index, option) ->
            ChoiceSegment(
                option = option,
                label = cfg.showLabels,
                chosen = index == selected,
                first = position == 0,
                last = position == visible.lastIndex,
                enabled = row.isEnabled,
            ) {
                if (!row.isEnabled) return@ChoiceSegment
                selected = index
                cfg.selected = index
                cfg.onSelect(index)
            }
        }
    }
}

/**
 * One segment of [ChoiceControl], drawn as ChoiceToggleButton drew one: the chosen segment a pill
 * on a wash of the accent, the rest on a faint neutral fill, rounded only at the group's ends.
 */
@Composable
private fun ChoiceSegment(
    option: ChoiceOption,
    label: Boolean,
    chosen: Boolean,
    first: Boolean,
    last: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalViewColors.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    // The inner corners tighten while pressed; a chosen segment is a pill all round.
    val inner by animateDpAsState(if (pressed) 4.dp else 8.dp, label = "inner")
    val shape = if (chosen) CircleShape else {
        val full = CornerSize(50)
        val small = CornerSize(inner)
        val start = if (first) full else small
        val end = if (last) full else small
        RoundedCornerShape(topStart = start, topEnd = end, bottomEnd = end, bottomStart = start)
    }
    val fill = when {
        chosen && hovered -> colors.primary.copy(alpha = 84 / 255f)
        chosen -> colors.primary.copy(alpha = 56 / 255f)
        hovered -> colors.onSurface.copy(alpha = 34 / 255f)
        else -> colors.onSurface.copy(alpha = 18 / 255f)
    }
    val tint = if (chosen) colors.primary else colors.onSurfaceVariant.copy(alpha = 190 / 255f)
    Row(
        Modifier
            .height(48.dp)
            .let { if (label) it else it.width(52.dp) }
            .clip(shape)
            .background(fill)
            .clickable(
                interaction,
                // Pressed only: a mouse resting on a segment lit it as though it were chosen.
                indication = ripple(color = colors.primary.copy(alpha = 60 / 255f)),
                enabled = enabled,
                onClick = onClick,
            )
            .semantics { contentDescription = option.label }
            .let { if (label) it.padding(horizontal = 16.dp) else it },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painterResource(option.icon),
            contentDescription = null,
            colorFilter = ColorFilter.tint(tint),
            modifier = Modifier.size(20.dp).graphicsLayer {
                rotationZ = option.rotation
                if (option.flipHorizontally) scaleX = -1f
            },
        )
        if (label) {
            Spacer(Modifier.width(8.dp))
            Text(option.label, style = viewText(Fonts.poppins, 14.sp, tint, letterSpacing = 0.00714286.em))
        }
    }
}

/** A type 6 row's stepper: − and + change the number, which can also be typed. */
@Composable
private fun StepperControl(row: Settings) {
    val cfg = row.stepper ?: return
    val colors = LocalViewColors.current
    fun format(v: Float) = if (cfg.decimals == 0) v.roundToInt().toString() else "%.${cfg.decimals}f".format(v)
    var value by remember(cfg) { mutableFloatStateOf(cfg.value) }
    var text by remember(cfg) { mutableStateOf(TextFieldValue(format(cfg.value))) }
    fun clamp(v: Float): Float {
        var r = v
        cfg.min?.let { r = maxOf(r, it) }
        cfg.max?.let { r = minOf(r, it) }
        val scale = 10f.pow(cfg.decimals)
        return (r * scale).roundToInt() / scale
    }
    fun commit(v: Float) {
        val next = clamp(v)
        text = TextFieldValue(format(next))
        if (next != value) {
            value = next
            cfg.onChange(next)
        }
    }
    val focus = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        StepperButton(R.drawable.ic_round_remove_24, stringResource(R.string.list_editor_decrease), row.isEnabled) {
            commit(value - cfg.step)
        }
        BasicTextField(
            value = text,
            onValueChange = { text = it },
            enabled = row.isEnabled,
            singleLine = true,
            textStyle = viewText(Fonts.poppinsBold, 13.sp, colors.onSurface).copy(textAlign = TextAlign.Center),
            cursorBrush = SolidColor(colors.primary),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            // A typed number is taken when the field is left or Done is pressed; one that doesn't
            // parse puts the last good value back.
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
            modifier = Modifier
                // The outlined box kept 6dp over itself for a floating hint the field never had.
                .padding(start = 8.dp, end = 8.dp, top = 6.dp)
                .size(72.dp, 48.dp)
                .onFocusChanged {
                    if (focused && !it.isFocused) commit(text.text.toFloatOrNull() ?: value)
                    focused = it.isFocused
                },
            decorationBox = { field ->
                Box(
                    Modifier.fillMaxSize()
                        .border(
                            if (focused) 2.dp else 1.dp,
                            if (focused) colors.primary
                            else themeColor(com.google.android.material.R.attr.colorPrimaryContainer),
                            RoundedCornerShape(12.dp),
                        )
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center,
                ) { field() }
            },
        )
        StepperButton(R.drawable.ic_round_add_tinted_24, stringResource(R.string.list_editor_increase), row.isEnabled) {
            commit(value + cfg.step)
        }
    }
}

/** A stepper's − or +: a tonal icon button. */
@Composable
private fun StepperButton(@DrawableRes icon: Int, description: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(36.dp)
            .clip(CircleShape)
            .background(themeColor(com.google.android.material.R.attr.colorSecondaryContainer))
            .clickable(enabled = enabled, onClickLabel = description, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painterResource(icon),
            contentDescription = null,
            colorFilter = ColorFilter.tint(themeColor(com.google.android.material.R.attr.colorOnSecondaryContainer)),
            modifier = Modifier.size(18.dp),
        )
    }
}
