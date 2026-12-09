package ani.dantotsu.settings

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.View
import android.view.ViewGroup
import androidx.core.view.updateLayoutParams
import com.google.android.material.color.MaterialColors
import androidx.recyclerview.widget.RecyclerView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import ani.dantotsu.ui.compose.ViewTheme
import ani.dantotsu.px
import ani.dantotsu.setAnimation

/** Row spacing used by [Settings.compact] rows — tighter than the 24dp a full settings screen uses,
 *  since a card already frames its own body. */
private const val COMPACT_TOP_MARGIN_DP = 10f

/** Tiled rows: the hairline between tiles of one group, the gap between groups, and the corners
 *  at a group's ends and between its tiles. */
/**
 * A settings row's tile: its corners round where its group begins ([groupStart]) and ends
 * ([groupEnd]), tight in between. Shared with screens laid out by other adapters (extension
 * preferences) so they read as the same settings.
 */
fun settingsTile(row: View, groupStart: Boolean, groupEnd: Boolean): Drawable {
    val top = if (groupStart) TILE_OUTER_RADIUS else TILE_INNER_RADIUS
    val bottom = if (groupEnd) TILE_OUTER_RADIUS else TILE_INNER_RADIUS
    fun shape(color: Int) = GradientDrawable().apply {
        cornerRadii = floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom)
        setColor(color)
    }
    return RippleDrawable(
        ColorStateList.valueOf(
            MaterialColors.getColor(row, androidx.appcompat.R.attr.colorControlHighlight)
        ),
        shape(SectionCard.fill(row, false)),
        shape(Color.WHITE),
    )
}

internal val TILE_GAP get() = 2f.px
internal val TILE_GROUP_GAP get() = 16f.px
private val TILE_OUTER_RADIUS get() = 24f.px.toFloat()
private val TILE_INNER_RADIUS get() = 6f.px.toFloat()

/**
 * Where a visible row of a settings list sits: the space over and under it, in dp, and on a tiled
 * list whether its tile begins or ends its group (where its corners round).
 */
internal class RowPlacement(val top: Float, val bottom: Float, val groupStart: Boolean, val groupEnd: Boolean)

/**
 * The placement of each of [rows], null for a hidden one. Rows are 24dp apart, [Settings.compact]
 * ones 10dp; a header has 6dp over it and 2dp under. On a [tiled] list, tiles in a group are 2dp
 * apart and groups 16dp; a header sits 8dp over its own group and well clear of the one before it.
 *
 * @param afterOtherContent set the first tile apart from what sits above the list.
 */
internal fun rowPlacements(rows: List<Settings>, tiled: Boolean, afterOtherContent: Boolean = false): List<RowPlacement?> {
    // Whether the visible row at [i] begins a group. A hidden row that starts one hands that over
    // to the next row shown, so a group whose first row is hidden still stands apart.
    fun breakBefore(i: Int): Boolean {
        val prev = (i - 1 downTo 0).firstOrNull { rows[it].isVisible } ?: return true
        return rows[prev].type == 3 || (prev + 1..i).any { rows[it].startsGroup }
    }
    return rows.indices.map { i ->
        val row = rows[i]
        if (!row.isVisible) return@map null
        val header = row.type == 3
        val bottom = if (header) 2f else 0f
        if (!tiled) {
            val top = when {
                row.compact -> COMPACT_TOP_MARGIN_DP
                header -> 6f
                else -> 24f
            }
            return@map RowPlacement(top, bottom, groupStart = false, groupEnd = false)
        }
        val prev = (i - 1 downTo 0).firstOrNull { rows[it].isVisible }
        val next = (i + 1 until rows.size).firstOrNull { rows[it].isVisible }
        val top = when {
            prev == null -> if (afterOtherContent) 16f else 0f
            header -> 16f + 8f
            rows[prev].type == 3 -> 8f
            breakBefore(i) -> 16f
            else -> 2f
        }
        RowPlacement(
            top, bottom,
            groupStart = breakBefore(i),
            groupEnd = next == null || rows[next].type == 3 || breakBefore(next),
        )
    }
}

class SettingsAdapter(
    private val settings: ArrayList<Settings>,
    /** Whether rows pop in as they bind. Off inside a section card, whose opening is the motion. */
    private val popIn: Boolean = true,
    /**
     * Each row on its own rounded tile, rows grouped by [Settings.startsGroup] into blocks with
     * round outer corners and tight inner ones. For a list standing directly on a settings screen;
     * one inside a card already has its frame.
     */
    private val tiled: Boolean = false,
    /** Set apart the first tile from what sits above it in the same RecyclerView — the section
     *  cards a [androidx.recyclerview.widget.ConcatAdapter] puts ahead of these rows. */
    private val afterOtherContent: Boolean = false,
) : RecyclerView.Adapter<SettingsAdapter.RowHolder>() {
    /** A row, drawn in Compose by [SettingsRowUi]: what it shows follows [bound]. */
    class RowHolder(view: ComposeView, tiled: Boolean) : RecyclerView.ViewHolder(view) {
        class Bound(val row: Settings, val groupStart: Boolean, val groupEnd: Boolean)

        var bound by mutableStateOf<Bound?>(null)

        init {
            view.setContent {
                ViewTheme {
                    bound?.let {
                        // A holder handed another row starts over: the switch, slider and stepper
                        // views inside are built around the row they were made for.
                        key(it.row) { SettingsRowUi(it.row, tiled, it.groupStart, it.groupEnd) }
                    }
                }
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RowHolder {
        require(viewType in 1..6) { "Unknown settings row type $viewType" }
        return RowHolder(
            ComposeView(parent.context).apply {
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                )
            },
            tiled,
        )
    }

    override fun onBindViewHolder(holder: RowHolder, position: Int) {
        val settings = settings[position]
        // Worked out afresh each time: a row shown or hidden moves the gaps around its neighbours.
        val place = rowPlacements(this.settings, tiled, afterOtherContent)[position]
        holder.itemView.visibility = if (place != null) View.VISIBLE else View.GONE
        holder.itemView.updateLayoutParams<RecyclerView.LayoutParams> {
            // A hidden row takes no room at all: zero height alone left its margin behind, a gap in
            // the list wherever a row was hidden.
            height = if (place != null) ViewGroup.LayoutParams.WRAP_CONTENT else 0
            topMargin = place?.top?.px ?: 0
            bottomMargin = place?.bottom?.px ?: 0
        }
        holder.itemView.alpha = if (settings.isEnabled) 1f else 0.5f
        if (popIn && settings.type != 3) setAnimation(holder.itemView.context, holder.itemView)
        settings.state.view = holder.itemView
        holder.bound = RowHolder.Bound(settings, place?.groupStart == true, place?.groupEnd == true)
        settings.attach?.invoke(settings.state)
    }

    override fun getItemCount(): Int = settings.size

    override fun getItemViewType(position: Int): Int {
        return settings[position].type
    }

    /** Position of the first visible row whose title matches [title], or -1 if none. */
    /**
     * Where the row titled [title] sits, for the settings search to scroll to and flash.
     *
     * A prefix match backs up the exact one because some rows render their current setting into
     * their own title — "Unread chapter check interval : 6 hours" — which no fixed string can ever
     * equal. Exact wins where both apply, so a label that happens to prefix a neighbouring row
     * can't take that row's place.
     */
    fun indexOfTitle(title: String): Int =
        settings.indexOfFirst { it.isVisible && it.name == title }
            .takeIf { it >= 0 }
            ?: settings.indexOfFirst { it.isVisible && it.name.startsWith(title) }

    /** Where the row tagged [key] sits (see [Settings.anchorKey]), or -1 if there is none. */
    fun indexOfKey(key: String): Int =
        settings.indexOfFirst { it.isVisible && it.anchorKey == key }
}