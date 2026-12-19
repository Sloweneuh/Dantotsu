package ani.dantotsu.ui.compose

import android.content.Context
import android.util.AttributeSet
import androidx.annotation.DrawableRes
import androidx.annotation.IdRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import android.content.res.TypedArray
import android.widget.FrameLayout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ani.dantotsu.R

/**
 * [AnimatedTabBar] for layouts and screens still built from Views, with the parts of
 * AnimatedBottomBar's API they used: tabs added in code, selectTabAt (which, as there, tells the
 * listener too when it moves the selection), badges, and a wrap height of 64dp.
 */
class AnimatedTabBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    class Tab(@DrawableRes val icon: Int, val title: String, @IdRes val id: Int = -1)

    interface OnTabSelectListener {
        fun onTabSelected(lastIndex: Int, lastTab: Tab?, newIndex: Int, newTab: Tab)
        fun onTabReselected(index: Int, tab: Tab) {}
    }

    private var tabs by mutableStateOf(emptyList<Tab>())
    private var badges by mutableStateOf(emptyMap<Int, String>())

    /** -1 until something is selected, as the library had it: no tab shows its title until then. */
    var selectedIndex by mutableIntStateOf(-1)
        private set

    private var listener: OnTabSelectListener? = null


    private val vertical: Boolean
    private val indicatorAtBottom: Boolean
    private val indicatorMargin: Dp
    private val squareIndicator: Boolean
    private val indicatorColor: Color
    private val iconColor: Color
    private val duration: Int

    init {
        val a = context.obtainStyledAttributes(attrs, R.styleable.AnimatedTabBarView, defStyleAttr, 0)
        vertical = a.getBoolean(R.styleable.AnimatedTabBarView_tabBarVertical, false)
        indicatorAtBottom = a.getBoolean(R.styleable.AnimatedTabBarView_tabBarIndicatorAtBottom, false)
        indicatorMargin = (a.getDimension(R.styleable.AnimatedTabBarView_tabBarIndicatorMargin, 0f) /
            resources.displayMetrics.density).dp
        squareIndicator = a.getBoolean(R.styleable.AnimatedTabBarView_tabBarSquareIndicator, false)
        indicatorColor = a.colorOrUnspecified(R.styleable.AnimatedTabBarView_tabBarIndicatorColor)
        iconColor = a.colorOrUnspecified(R.styleable.AnimatedTabBarView_tabBarIconColor)
        duration = a.getInt(R.styleable.AnimatedTabBarView_tabBarAnimationDuration, 400)
        a.recycle()
        // A child, so the View's padding (the system bar inset callers give it) keeps the tabs
        // clear of what it pads, and so this can measure itself as the library's bar did.
        addView(
            ComposeView(context).apply { setContent { Bar() } },
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
        )
    }

    val tabCount: Int get() = tabs.size

    fun createTab(@DrawableRes icon: Int, title: String, @IdRes id: Int = -1) = Tab(icon, title, id)

    fun createTab(@DrawableRes icon: Int, @StringRes title: Int, @IdRes id: Int = -1) =
        Tab(icon, context.getString(title), id)

    fun addTab(tab: Tab) {
        tabs = tabs + tab
    }

    /** Takes the tab out; the selection, if past it, moves down with its tab, as the library's did. */
    fun removeTabAt(index: Int) {
        if (index !in tabs.indices) return
        tabs = tabs.filterIndexed { i, _ -> i != index }
        badges = badges.filterKeys { it != index }.mapKeys { (i, _) -> if (i > index) i - 1 else i }
        if (selectedIndex == index) selectedIndex = -1 else if (selectedIndex > index) selectedIndex--
    }

    fun setOnTabSelectListener(listener: OnTabSelectListener) {
        this.listener = listener
    }

    fun selectTabAt(index: Int) {
        val tab = tabs.getOrNull(index) ?: return
        if (index == selectedIndex) {
            listener?.onTabReselected(index, tab)
            return
        }
        val last = selectedIndex
        selectedIndex = index
        listener?.onTabSelected(last, tabs.getOrNull(last), index, tab)
    }

    fun setBadgeAtTabIndex(index: Int, text: String) {
        badges = badges + (index to text)
    }

    fun clearBadgeAtTabIndex(index: Int) {
        badges = badges - index
    }

    @Composable
    private fun Bar() {
        ViewTheme {
            AnimatedTabBar(
                tabs.mapIndexed { i, tab -> TabBarItem(tab.icon, tab.title, badges[i]) },
                selectedIndex,
                onSelect = ::selectTabAt,
                modifier = Modifier.fillMaxSize(),
                vertical = vertical,
                indicatorAtBottom = indicatorAtBottom,
                indicatorMargin = indicatorMargin,
                iconColor = iconColor,
                indicatorColor = indicatorColor,
                roundIndicator = !squareIndicator,
                duration = duration,
            )
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // Measured unbounded (setBaseline does), the library's bar came to its parent's width and
        // 64dp tall; the composition can't lay out unbounded tabs.
        val bar = (64 * resources.displayMetrics.density).toInt()
        val wrap = bar + if (vertical) paddingLeft + paddingRight else paddingTop + paddingBottom
        val width = when (MeasureSpec.getMode(widthMeasureSpec)) {
            MeasureSpec.UNSPECIFIED -> MeasureSpec.makeMeasureSpec(
                if (vertical) wrap else resources.displayMetrics.widthPixels, MeasureSpec.EXACTLY,
            )
            MeasureSpec.AT_MOST -> if (vertical) {
                MeasureSpec.makeMeasureSpec(minOf(wrap, MeasureSpec.getSize(widthMeasureSpec)), MeasureSpec.EXACTLY)
            } else MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.EXACTLY)
            else -> widthMeasureSpec
        }
        val height = when (MeasureSpec.getMode(heightMeasureSpec)) {
            MeasureSpec.UNSPECIFIED -> MeasureSpec.makeMeasureSpec(
                if (vertical) resources.displayMetrics.heightPixels else wrap, MeasureSpec.EXACTLY,
            )
            MeasureSpec.AT_MOST -> if (vertical) {
                MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(heightMeasureSpec), MeasureSpec.EXACTLY)
            } else MeasureSpec.makeMeasureSpec(minOf(wrap, MeasureSpec.getSize(heightMeasureSpec)), MeasureSpec.EXACTLY)
            else -> heightMeasureSpec
        }
        super.onMeasure(width, height)
    }
}

private fun TypedArray.colorOrUnspecified(index: Int): Color =
    if (hasValue(index)) Color(getColor(index, 0)) else Color.Unspecified
