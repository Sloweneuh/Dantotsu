package ani.dantotsu.settings

import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.Fragment
import ani.dantotsu.R
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.ViewTheme
import ani.dantotsu.ui.compose.viewText
import com.google.android.material.color.MaterialColors

/**
 * A bottom sheet drawn in Compose, as the sheets' XML drew them: the sheet's rounded surface, the
 * drag handle and [title], then [content], 16dp in from the sides. It scrolls with the sheet's drag
 * (the interop connection hands the sheet the scroll it doesn't use, as NestedScrollView did).
 */
fun Fragment.composeSheet(title: String, content: @Composable ColumnScope.() -> Unit): View =
    // The dialog's context, not the activity's: the sheet's theme is the dialog's (a switch's
    // thumb, for one, is coloured by it).
    ComposeView(layoutInflater.context).apply {
        setBackgroundResource(R.drawable.bottom_sheet_background)
        setContent {
            ViewTheme {
                Column(
                    Modifier
                        .nestedScroll(rememberNestedScrollInteropConnection())
                        .verticalScroll(rememberScrollState())
                        .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
                ) {
                    SheetTitle(title)
                    content()
                }
            }
        }
    }

/** The drag handle and the sheet's title. */
@Composable
private fun ColumnScope.SheetTitle(title: String) {
    val colors = LocalViewColors.current
    Box(
        Modifier
            .align(ViewCenterHorizontally)
            .padding(top = 14.dp)
            .size(32.dp, 4.dp)
            .alpha(0.4f)
            .background(colors.onSurfaceVariant, RoundedCornerShape(2.dp)),
    )
    Text(
        title,
        style = viewText(Fonts.poppinsBold, 20.sp, colors.onSurface),
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp).padding(horizontal = 4.dp),
    )
}

/** One of a settings sheet's groups: a card of settings rows, [rows] built as [SettingsRowsState] builds them. */
fun sheetGroup(title: String, icon: Int, rows: (refresh: () -> Unit) -> List<Settings>) = SettingsGroup(
    key = title,
    title = title,
    icon = icon,
    parts = listOf(RowsPart(SettingsRowsState(rows), inset = 16.dp, bottom = 8.dp)),
    persist = false,
)

/**
 * A settings sheet — the readers' and the player's: [groups] of rows, one open at a time, the
 * first open to start with; then [after], rows outside any group.
 */
fun Fragment.settingsSheet(
    title: String,
    groups: List<SettingsGroup>,
    after: SettingsRowsState? = null,
): View {
    val state = SettingsGroupsState(
        groups, scope = "sheet", restore = false,
        initiallyOpen = setOfNotNull(groups.firstOrNull()?.key),
    )
    return composeSheet(title) {
        SettingsGroupCards(state, anchors = null, firstGap = 8.dp, gap = 12.dp)
        if (after != null) {
            SettingsRowList(after.rows, Modifier.padding(horizontal = 16.dp).padding(top = 8.dp))
        }
    }
}

/**
 * A form's group of fields, as [ani.dantotsu.others.FormSection] draws it: the settings tile's fill,
 * 24dp corners, a section header that never opens or shuts (no chevron, not a button), then
 * [content], 16dp in from the sides and above the bottom.
 */
@Composable
fun FormCard(icon: Int, title: String, summary: String?, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val colors = LocalViewColors.current
    // The closed look of a section card: primary-washed tile, primary icon.
    val tint = CardTint(
        Color(MaterialColors.compositeARGBWithAlpha(colors.primary.toArgb(), 36)),
        colors.primary,
    )
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(colors.tile)
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 12.dp), verticalAlignment = ViewCenter) {
            SectionHeader(icon, title, summary, tint)
        }
        content()
    }
}
