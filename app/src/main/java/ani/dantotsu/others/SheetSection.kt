package ani.dantotsu.others

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.withStyledAttributes
import androidx.core.view.updateLayoutParams
import ani.dantotsu.R
import ani.dantotsu.px
import ani.dantotsu.settings.CollapsibleCard
import ani.dantotsu.settings.SectionHeader
import ani.dantotsu.settings.SectionHeaderPadding
import ani.dantotsu.ui.compose.ViewTheme

/**
 * A collapsible group of controls in a sheet: the settings screens' card (header, fill, motion),
 * drawn in Compose, around the controls the layout puts in it.
 *
 * The layout's children, and anything added from code, go into [body], which the card shows while
 * open. Opening an [accordion] section closes the others at its level, and a section inside
 * another's body is a sub-section without chrome of its own.
 */
class SheetSection @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {

    /** What the card holds. */
    val body = LinearLayout(context).apply { orientation = VERTICAL }

    private var open by mutableStateOf(false)
    private var title by mutableStateOf("")
    private var summary by mutableStateOf<String?>(null)
    private var icon by mutableStateOf(0)
    private var nested by mutableStateOf(false)

    /** Whether opening this card closes its siblings; see the `accordion` attribute. */
    var accordion: Boolean = false

    /** Whether the card insets itself from its parent; see the `cardInset` attribute. */
    private var cardInset: Boolean = true

    /**
     * Run just before the card opens: a card can fill its body then rather than up front (a long
     * filter list, built only for the sections actually opened).
     */
    var beforeExpand: (() -> Unit)? = null

    /** What the card holds, in a line, for its header while closed; see [summarizeWhenClosed]. */
    private var summaryProvider: (() -> CharSequence?)? = null

    private val card = ComposeView(context)

    /**
     * Where the body waits, hidden, while the card isn't showing it. A holder of its own rather
     * than this view: the card first composes as this view attaches its children, and taking the
     * body out of the list being attached then broke the attaching.
     */
    private val parking = FrameLayout(context).apply { visibility = GONE }

    init {
        context.withStyledAttributes(attrs, R.styleable.SheetSection) {
            open = getBoolean(R.styleable.SheetSection_isExpanded, false)
            title = getText(R.styleable.SheetSection_title)?.toString().orEmpty()
            summary = getText(R.styleable.SheetSection_summary)?.toString()
            icon = getResourceId(R.styleable.SheetSection_icon, 0)
            cardInset = getBoolean(R.styleable.SheetSection_cardInset, cardInset)
            accordion = getBoolean(R.styleable.SheetSection_accordion, accordion)
        }
        orientation = VERTICAL
        // The card spaces its own contents; padding a layout gives the section (as it gave the old
        // View card, which overwrote it too) would only add a gap under the card.
        setPadding(0, 0, 0, 0)
        super.addView(card, -1, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        super.addView(parking, -1, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        park()
        card.setContent { ViewTheme { Card() } }
    }

    @Composable
    private fun Card() {
        CollapsibleCard(
            open = open,
            onToggle = ::toggle,
            anchors = null,
            anchorKey = "",
            headerModifier = SectionHeaderPadding,
            chevronGap = 8.dp,
            nested = nested,
            header = { tint -> SectionHeader(icon, title, summary, tint) },
        ) {
            // A card's own padding under its contents; a sub-section has none of its own.
            Column(Modifier.fillMaxWidth().padding(bottom = if (nested) 0.dp else 10.dp)) {
                AndroidView(
                    factory = {
                        // The same body every time the card opens, its controls already bound.
                        (body.parent as? ViewGroup)?.removeView(body)
                        body
                    },
                    modifier = Modifier.fillMaxWidth(),
                    onRelease = { post { park() } },
                )
            }
        }
    }

    /**
     * Keeps the body under this view, hidden, while the card isn't showing it: a view binding finds
     * the layout's controls by walking the views, so they must be in the tree from inflation on.
     */
    private fun park() {
        if (body.parent != null) return
        parking.addView(body, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    // The layout's children, and views added from code, are the body's.
    override fun addView(child: View, index: Int, params: ViewGroup.LayoutParams) {
        if (child === card || child === parking) super.addView(child, index, params) else body.addView(child, index, params)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        nested = enclosingSection() != null
        if (!nested && cardInset) updateLayoutParams<MarginLayoutParams> {
            topMargin = CARD_GAP
            marginStart = CARD_INSET
            marginEnd = CARD_INSET
        }
    }

    private fun toggle() {
        if (!open) beforeExpand?.invoke()
        open = !open
        refreshSummary()
        if (open && accordion) closeSiblings()
    }

    /**
     * Closes the open accordion cards at this one's level: the other top-level cards on the
     * screen, or for a sub-section, the other sub-sections of its card. By level rather than by
     * parent, as a screen may split its cards across containers.
     */
    private fun closeSiblings() {
        val owner = enclosingSection()
        val scope = owner?.body ?: (rootView as? ViewGroup) ?: return
        fun visit(group: ViewGroup) {
            for (i in 0 until group.childCount) {
                val child = group.getChildAt(i)
                if (child is SheetSection) {
                    if (child !== this && child.accordion && child.open && child.enclosingSection() === owner) {
                        child.open = false
                        child.refreshSummary()
                    }
                    // Sub-sections belong to their own card's level, not this one's.
                    continue
                }
                if (child is ViewGroup) visit(child)
            }
        }
        visit(scope)
    }

    /** The card this one is a sub-section of, or null for a top-level card. */
    private fun enclosingSection(): SheetSection? {
        var p = parent
        while (p != null) {
            if (p is SheetSection) return p
            p = p.parent
        }
        return null
    }

    /** The same card built from code, for sections that only exist at runtime. It sits flush in its parent. */
    fun setHeader(title: CharSequence, iconRes: Int = 0) {
        cardInset = false
        this.title = title.toString()
        icon = iconRes
    }

    /** Renames the card — for a title that depends on what it's about. */
    fun setTitle(title: CharSequence) {
        this.title = title.toString()
    }

    /** Changes the line under the title; blank hides it. For a section that sums up its content. */
    fun setSummary(text: CharSequence?) {
        summary = text?.toString()
    }

    /**
     * Sums the card up under its title while it is closed, so what is set in it shows without
     * opening it; open, the controls say it themselves and the line is hidden rather than left to
     * go stale. Call [refreshSummary] when the controls change from outside the card, as a reset.
     */
    fun summarizeWhenClosed(summary: () -> CharSequence?) {
        summaryProvider = summary
        refreshSummary()
    }

    fun refreshSummary() {
        val provider = summaryProvider ?: return
        setSummary(if (open) null else provider())
    }

    companion object {
        /** The gap above a card, as the settings sections' cards. */
        private val CARD_GAP get() = 10f.px

        /** The horizontal inset the settings lists use, so cards line up across screens. */
        private val CARD_INSET get() = 24f.px
    }
}
