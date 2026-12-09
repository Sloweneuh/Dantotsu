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
private val COMPACT_TOP_MARGIN get() = 10f.px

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
private val TILE_COLUMN_GAP get() = 12f.px
private val TILE_OUTER_RADIUS get() = 24f.px.toFloat()
private val TILE_INNER_RADIUS get() = 6f.px.toFloat()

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
    /**
     * Columns the list is laid out in (a wide window's settings home). Past one, each tile stands
     * alone — round on every corner, evenly spaced — since a group can't run down a grid.
     */
    var columns = 1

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

    /** Whether the tile at [position] begins and ends its group, where its corners round. */
    private fun groupEdges(position: Int): Pair<Boolean, Boolean> {
        val next = (position + 1 until settings.size).firstOrNull { settings[it].isVisible }
        val first = groupBreakBefore(position)
        val last = next == null || settings[next].type == 3 || groupBreakBefore(next)
        return (first || columns > 1) to (last || columns > 1)
    }

    private fun tileTopMargin(position: Int): Int {
        if (columns > 1) return if (position < columns) 0 else TILE_COLUMN_GAP
        val prev = (position - 1 downTo 0).firstOrNull { settings[it].isVisible }
        return when {
            prev == null -> if (afterOtherContent) TILE_GROUP_GAP else 0
            // A header sits just above its own group, and well clear of the one before it.
            settings[position].type == 3 -> TILE_GROUP_GAP + 8f.px
            settings[prev].type == 3 -> 8f.px
            groupBreakBefore(position) -> TILE_GROUP_GAP
            else -> TILE_GAP
        }
    }

    /**
     * Whether the visible row at [position] begins a group. A hidden row that starts one hands
     * that over to the next row shown, so a group whose first row is hidden still stands apart.
     */
    private fun groupBreakBefore(position: Int): Boolean {
        val prev = (position - 1 downTo 0).firstOrNull { settings[it].isVisible } ?: return true
        return settings[prev].type == 3 || (prev + 1..position).any { settings[it].startsGroup }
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
        val header = settings.type == 3
        holder.itemView.visibility = if (settings.isVisible) View.VISIBLE else View.GONE
        holder.itemView.updateLayoutParams<RecyclerView.LayoutParams> {
            height = if (settings.isVisible) ViewGroup.LayoutParams.WRAP_CONTENT else 0
            // A hidden row takes no room at all: zero height alone left its margin behind, a gap in
            // the list wherever a row was hidden. Otherwise 24dp over a row and 6dp over a header
            // (2dp under it), as the rows' layouts had.
            topMargin = when {
                !settings.isVisible -> 0
                tiled -> tileTopMargin(position)
                settings.compact -> COMPACT_TOP_MARGIN
                header -> 6f.px
                else -> 24f.px
            }
            bottomMargin = if (header && settings.isVisible) 2f.px else 0
            if (tiled && columns > 1) {
                val column = position % columns
                marginStart = if (column > 0) TILE_COLUMN_GAP / 2 else 0
                marginEnd = if (column < columns - 1) TILE_COLUMN_GAP / 2 else 0
            }
        }
        holder.itemView.alpha = if (settings.isEnabled) 1f else 0.5f
        if (popIn && !header) setAnimation(holder.itemView.context, holder.itemView)
        settings.state.view = holder.itemView
        val (first, last) = if (tiled) groupEdges(position) else (false to false)
        holder.bound = RowHolder.Bound(settings, first, last)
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