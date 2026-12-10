package ani.dantotsu.settings

import android.content.res.ColorStateList
import kotlin.math.roundToInt
import kotlin.math.pow
import com.google.android.material.slider.Slider
import com.google.android.material.button.MaterialButtonToggleGroup
import ani.dantotsu.px
import ani.dantotsu.databinding.ItemSettingsChoiceButtonBinding
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.layout.Layout
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import android.widget.EditText
import android.view.LayoutInflater
import android.view.View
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
import com.google.android.material.materialswitch.MaterialSwitch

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
    val switch = remember { arrayOfNulls<MaterialSwitch>(1) }
    Row(
        Modifier.fillMaxWidth().rowFrame(tiled, groupStart, groupEnd, onClick = {}, onLongClick = row.onLongClick),
        verticalAlignment = ViewCenter,
    ) {
        RowIcon(state, Modifier.padding(vertical = iconMargin(tiled)).padding(end = 24.dp))
        Column(
            Modifier.fillMaxWidth().heightIn(min = minTextHeight()),
            verticalArrangement = Arrangement.Center,
        ) {
            // The title is the switch's own text in the View, so tapping it flips the switch too.
            Row(
                Modifier.clickable(remember { MutableInteractionSource() }, indication = null) {
                    switch[0]?.toggle()
                },
                verticalAlignment = ViewCenter,
            ) {
                Text(
                    state.title,
                    // The switch's text appearance (bodyMedium) spaces its letters 0.0179em apart.
                    style = viewText(Fonts.poppinsBold, 16.sp, colors.onBackground, letterSpacing = 0.0178571429.em),
                    modifier = Modifier.weight(1f).elegantTextHeight(R.font.poppins_bold, 16.sp),
                )
                AndroidView(
                    factory = { context ->
                        MaterialSwitch(context).apply {
                            thumbTintList = ContextCompat.getColorStateList(context, R.color.button_switch_track)
                            showText = false
                            isChecked = state.checked
                            setOnCheckedChangeListener { _, checked ->
                                if (!row.isEnabled) return@setOnCheckedChangeListener
                                row.isChecked = checked
                                state.checked = checked
                                row.switch?.invoke(checked, state)
                            }
                        }.also { switch[0] = it }
                    },
                    // A callback setting [SettingsRowState.checked] calls the row again, as setting
                    // the View's isChecked did.
                    update = {
                        it.isEnabled = row.isEnabled
                        if (it.isChecked != state.checked) it.isChecked = state.checked
                    },
                )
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
    val primary = LocalViewColors.current.primary.toArgb()
    AndroidView(
        factory = { ImageView(it) },
        update = { view ->
            view.setImageDrawable(ContextCompat.getDrawable(view.context, icon))
            view.imageTintList = ColorStateList.valueOf(primary)
            view.setSpinning(spinning)
            if (onClick != null) view.setOnClickListener { onClick() } else {
                view.setOnClickListener(null)
                view.isClickable = false
            }
        },
        modifier = modifier.size(24.dp),
    )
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
            AndroidView(
                factory = { context ->
                    Slider(context).apply {
                        setPaddingRelative(paddingStart, paddingTop, 24f.px, paddingBottom)
                        valueFrom = cfg.from
                        valueTo = cfg.to
                        stepSize = cfg.stepSize
                        this.value = value
                        addOnChangeListener { _, v, fromUser ->
                            value = v
                            // Only a drag commits: several of these rows restart the app when written.
                            if (fromUser && row.isEnabled) cfg.onChange(v)
                        }
                    }
                },
                update = { it.isEnabled = row.isEnabled },
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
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

/** A type 5 row's segmented choice: the option shown lit is the one selected. */
@Composable
private fun ChoiceControl(row: Settings) {
    val cfg = row.choice ?: return
    AndroidView(
        factory = { context ->
            LayoutInflater.from(context).inflate(R.layout.settings_choice_group, null, false)
                as MaterialButtonToggleGroup
        },
        update = { group ->
            group.removeAllViews()
            // The row alone decides what is lit, through the segments' alpha. Left on, the group's
            // own required single selection put the previous choice back.
            group.isSelectionRequired = false
            group.isSingleSelection = false
            val inflater = LayoutInflater.from(group.context)
            cfg.options.forEachIndexed { index, option ->
                if (!option.visible) return@forEachIndexed
                val segment = ItemSettingsChoiceButtonBinding.inflate(inflater, group, false).choiceButton
                segment.apply {
                    icon = ContextCompat.getDrawable(context, option.icon)
                    turnIcon(option.flipHorizontally, option.rotation)
                    contentDescription = option.label
                    if (cfg.showLabels) {
                        text = option.label
                        iconPadding = 8f.px
                        val pad = 16f.px
                        setPaddingRelative(pad, 0, pad, 0)
                        layoutParams = layoutParams.apply { width = ViewGroup.LayoutParams.WRAP_CONTENT }
                    }
                    // The segment reads alpha as its checked state; see ChoiceToggleButton.
                    alpha = if (index == cfg.selected) 1f else 0.33f
                    isEnabled = row.isEnabled
                    setOnClickListener {
                        if (!row.isEnabled) return@setOnClickListener
                        for (i in 0 until group.childCount) {
                            val child = group.getChildAt(i)
                            child.alpha = if (child === this) 1f else 0.33f
                        }
                        cfg.selected = index
                        cfg.onSelect(index)
                    }
                }
                group.addView(segment)
            }
        },
    )
}

/** A type 6 row's stepper: − and + change the number, which can also be typed. */
@Composable
private fun StepperControl(row: Settings) {
    val cfg = row.stepper ?: return
    AndroidView(
        factory = { context ->
            val control = LayoutInflater.from(context).inflate(R.layout.settings_stepper_control, null, false)
            val field = control.findViewById<EditText>(R.id.settingsValue)
            val decrement = control.findViewById<View>(R.id.settingsDecrement)
            val increment = control.findViewById<View>(R.id.settingsIncrement)
            var value = cfg.value
            fun format(v: Float) =
                if (cfg.decimals == 0) v.roundToInt().toString() else "%.${cfg.decimals}f".format(v)
            fun clamp(v: Float): Float {
                var r = v
                cfg.min?.let { r = maxOf(r, it) }
                cfg.max?.let { r = minOf(r, it) }
                val scale = 10f.pow(cfg.decimals)
                return (r * scale).roundToInt() / scale
            }
            fun commit(v: Float) {
                val next = clamp(v)
                field.setText(format(next))
                if (next != value) {
                    value = next
                    cfg.onChange(next)
                }
            }
            field.setText(format(value))
            decrement.setOnClickListener { commit(value - cfg.step) }
            increment.setOnClickListener { commit(value + cfg.step) }
            // A typed number is taken when the field is left or Done is pressed; one that doesn't
            // parse puts the last good value back.
            field.setOnFocusChangeListener { _, focused ->
                if (!focused) commit(field.text.toString().toFloatOrNull() ?: value)
            }
            field.setOnEditorActionListener { v, _, _ ->
                commit(field.text.toString().toFloatOrNull() ?: value)
                v.clearFocus()
                false
            }
            control
        },
        update = { control ->
            listOf(R.id.settingsDecrement, R.id.settingsIncrement, R.id.settingsValue)
                .forEach { control.findViewById<View>(it).isEnabled = row.isEnabled }
        },
    )
}

