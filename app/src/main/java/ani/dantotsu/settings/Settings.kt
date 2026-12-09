package ani.dantotsu.settings

import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The control behind a `type = 4` row.
 *
 * [value] and [onChange] work in the slider's own units, not the preference's — the animation-speed
 * row, for one, maps its track positions onto multipliers, and that mapping belongs to the row
 * rather than to this.
 *
 * @param format renders the live value beside the title. Null leaves it hidden.
 */
data class SliderConfig(
    val from: Float,
    val to: Float,
    val stepSize: Float,
    val value: Float,
    val onChange: (Float) -> Unit,
    val format: ((Float) -> String)? = null,
)

/**
 * A number stepped with − and + beside its title, for a `type = 6` row; the number can also be typed.
 *
 * @param step what − and + change it by.
 * @param min / [max] clamp it, typed or stepped; null leaves that end open.
 * @param decimals digits shown after the point (and what a stepped value is rounded to), so 0.1
 *                 steps don't show float residue like 1.5000001.
 * @param onChange called with the new value whenever it changes.
 */
data class StepperConfig(
    val value: Float,
    val step: Float,
    val min: Float? = null,
    val max: Float? = null,
    val decimals: Int = 0,
    val onChange: (Float) -> Unit,
)

/**
 * One button in a `type = 5` row.
 *
 * @param flipHorizontally mirrors the icon, for a glyph that reads the wrong way round in place
 *                         (the home icon in the start-up tab picker is drawn mirrored).
 */
data class ChoiceOption(
    val icon: Int,
    val label: String,
    val visible: Boolean = true,
    val flipHorizontally: Boolean = false,
    /** Turns the icon, for options drawn as one glyph pointing several ways (reading directions). */
    val rotation: Float = 0f,
)

/**
 * The control behind a `type = 5` row: a small set of icon buttons, one of which is selected.
 *
 * For a choice short enough that showing every option beats hiding them behind a dialog — the
 * start-up tab, say, where there are three and each has an obvious icon.
 */
data class ChoiceConfig(
    val options: List<ChoiceOption>,
    /** Updated on each tap, so a re-bind of the row shows the current choice, not the first one. */
    var selected: Int,
    val onSelect: (Int) -> Unit,
    /** Labels beside the icons, for choices an icon alone doesn't name (Off / Daily / Weekly). */
    val showLabels: Boolean = false,
)

data class Settings(
    val type: Int,
    val name: String,
    val desc: String,
    val icon: Int,
    val onClick: ((SettingsRowState) -> Unit)? = null,
    val onLongClick: (() -> Unit)? = null,
    val switch: ((isChecked: Boolean, row: SettingsRowState) -> Unit)? = null,
    /** Run each time the row is bound, to set what it shows from the current state of things. */
    val attach: ((SettingsRowState) -> Unit)? = null,
    /** Required by `type = 4`, ignored otherwise. */
    val slider: SliderConfig? = null,
    /** Required by `type = 5`, ignored otherwise. */
    val choice: ChoiceConfig? = null,
    /** Required by `type = 6`, ignored otherwise. */
    val stepper: StepperConfig? = null,
    val isVisible: Boolean = true,
    val isActivity: Boolean = false,
    var isChecked: Boolean = false,
    val isEnabled: Boolean = true,
    /** Tighter row spacing, for rows nested inside a container that already has its own padding
     *  (the account cards) rather than sitting directly on a full settings screen. */
    val compact: Boolean = false,
    /** A stable id for [SettingsAdapter.indexOfKey] to find this row by — independent of its
     *  (possibly parameterised, possibly retitled) display name. Used to land a settings-search
     *  result on a row nested inside an account card. */
    val anchorKey: String? = null,
    /** In a [SettingsAdapter] with `tiled` on, begins a new group of tiles, set apart from the
     *  rows above it — the way system settings bundle related entries into one rounded block. */
    val startsGroup: Boolean = false,
) {
    /** What the row shows right now, which its callbacks may change while it is on screen. */
    val state: SettingsRowState by lazy { SettingsRowState(name, desc, icon, isChecked, attach != null) }
}

/**
 * The live state of a settings row on screen, handed to its callbacks: a callback that changes what
 * the row says (a new description, a spinning icon) sets it here, and the row redraws.
 */
@Stable
class SettingsRowState internal constructor(
    title: String,
    desc: String,
    @DrawableRes icon: Int,
    checked: Boolean,
    attached: Boolean,
) {
    var title by mutableStateOf(title)
    var desc by mutableStateOf(desc)
    var icon by mutableIntStateOf(icon)
    /** Draws the icon in this colour instead of colorPrimary; null for colorPrimary. */
    var iconColor by mutableStateOf<Int?>(null)
    var iconSpinning by mutableStateOf(false)

    /** Replaces the forward chevron of an [Settings.isActivity] row; 0 keeps the chevron. */
    var trailingIcon by mutableIntStateOf(0)
    var trailingSpinning by mutableStateOf(false)
    var onTrailingClick by mutableStateOf<(() -> Unit)?>(null)

    /** A secondary action beside the text, tapped apart from the row; 0 for none. */
    var extraIcon by mutableIntStateOf(0)
    var onExtraClick by mutableStateOf<(() -> Unit)?>(null)

    /** A switch row's switch. Setting it calls the row's [Settings.switch], as a tap would. */
    var checked by mutableStateOf(checked)

    /** Whether the space under the text, where [attachView] goes, is shown. On for a row with an
     *  [Settings.attach] until it says otherwise, as the empty space under it always was. */
    var attachShown by mutableStateOf(attached)
    internal var attachCreated by mutableStateOf(false)

    /** Views shown under the row's text (a repository list). */
    val attachView: LinearLayout by lazy {
        LinearLayout(view.context).apply { orientation = LinearLayout.VERTICAL }
            .also { attachCreated = true }
    }

    /** The row on screen, what a menu or popup anchors to. Set when the row is bound. */
    lateinit var view: View
        internal set

    internal var iconImage: ImageView? = null

    /** The row's icon, for a page transition to fly into the page it opens. */
    val iconView: View get() = iconImage ?: view
}
