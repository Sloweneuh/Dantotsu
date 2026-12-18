package ani.dantotsu.media.history

import android.os.Bundle
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import ani.dantotsu.ui.compose.CoverImage
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.PatternMessage
import ani.dantotsu.ui.compose.TonalButton
import ani.dantotsu.ui.compose.ViewCenterAlignment
import ani.dantotsu.ui.compose.ViewCenterVertically
import ani.dantotsu.ui.compose.viewText
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.initActivity
import ani.dantotsu.media.MediaPanes
import ani.dantotsu.media.MediaType
import ani.dantotsu.navBarHeight
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.compose.ViewTheme
import ani.dantotsu.ui.compose.verticalFadingEdges
import ani.dantotsu.ui.compose.viewItemAnimation
import ani.dantotsu.util.customAlertDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Date

/**
 * The episodes and chapters last opened on this device, one row per media, grouped by day. A row
 * opens its media page; the cross on it forgets that one entry.
 */
class HistoryActivity : AppCompatActivity() {
    /** Whether there is anything to clear, which shows the header's Clear button. */
    private var clearable by mutableStateOf(false)

    /** The rows shown; null until the first load, when the list shows with nothing in it. */
    private var rows by mutableStateOf<List<Line>?>(null)

    private sealed interface Line {
        val key: String

        data class Header(val label: String) : Line {
            override val key get() = "day:$label"
        }

        data class Item(val entry: WatchHistory.Entry) : Line {
            override val key get() = "${entry.type}:${entry.mediaId}"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        setContentView(ComposeView(this).apply {
            setContent { ViewTheme { Screen() } }
        })
    }

    @Composable
    private fun Screen() {
        val density = LocalDensity.current
        // A wide window holds the page to a readable width, the empty state's pattern excepted.
        val capped = if (MediaPanes.isTwoPane(LocalConfiguration.current)) Modifier.widthIn(max = 840.dp) else Modifier
        val rows = rows
        Column(
            Modifier.fillMaxSize().padding(bottom = with(density) { navBarHeight.toDp() }),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Header(capped.fillMaxWidth())
            if (rows != null && rows.isEmpty()) {
                PatternMessage(
                    stringResource(R.string.history_empty),
                    R.drawable.ic_round_history_24,
                    Modifier.weight(1f).fillMaxWidth(),
                    font = Fonts.poppins,
                    size = 15.sp,
                    alpha = 0.6f,
                    margin = 26.dp,
                )
                return@Column
            }
            val state = rememberLazyListState()
            LazyColumn(
                capped
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 26.dp)
                    .verticalFadingEdges(state),
                state = state,
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                items(rows.orEmpty(), key = { it.key }) { row ->
                    when (row) {
                        is Line.Header -> Text(
                            row.label,
                            style = viewText(Fonts.poppinsBold, 14.sp, LocalViewColors.current.primary),
                            modifier = Modifier
                                .then(viewItemAnimation())
                                .fillMaxWidth()
                                .padding(top = 16.dp, bottom = 4.dp),
                        )
                        is Line.Item -> HistoryRow(row.entry, Modifier.then(viewItemAnimation()))
                    }
                }
            }
        }
    }

    // On every return, so an episode watched from here shows up at the top when coming back.
    override fun onResume() {
        super.onResume()
        reload()
    }

    private fun reload() {
        lifecycleScope.launch {
            val entries = withContext(Dispatchers.IO) { WatchHistory.entries() }
            clearable = entries.isNotEmpty()
            rows = rows(entries)
        }
    }

    private fun rows(entries: List<WatchHistory.Entry>): List<Line> {
        val out = ArrayList<Line>(entries.size + 8)
        var lastDay: String? = null
        for (entry in entries) {
            val day = dayLabel(entry.at)
            if (day != lastDay) {
                out += Line.Header(day)
                lastDay = day
            }
            out += Line.Item(entry)
        }
        return out
    }

    private fun dayLabel(at: Long): String {
        val then = Calendar.getInstance().apply { timeInMillis = at }
        val now = Calendar.getInstance()
        val sameYear = then.get(Calendar.YEAR) == now.get(Calendar.YEAR)
        val days = now.get(Calendar.DAY_OF_YEAR) - then.get(Calendar.DAY_OF_YEAR)
        return when {
            sameYear && days == 0 -> getString(R.string.today)
            sameYear && days == 1 -> getString(R.string.yesterday)
            else -> DateUtils.formatDateTime(
                this, at,
                DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY or
                    (if (sameYear) DateUtils.FORMAT_NO_YEAR else DateUtils.FORMAT_SHOW_YEAR)
            )
        }
    }

    private fun remove(entry: WatchHistory.Entry) {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { WatchHistory.remove(entry) }
            reload()
        }
    }

    /** The back chip, then the title with Clear beside it. */
    @Composable
    private fun Header(modifier: Modifier) {
        val colors = LocalViewColors.current
        Column(modifier) {
            // The old back button: a 64dp square, its arrow at its own size in the middle, no ripple.
            Box(
                Modifier
                    .padding(start = 16.dp, top = 32.dp)
                    .size(64.dp)
                    .clickable(
                        remember { MutableInteractionSource() },
                        indication = null,
                        onClickLabel = stringResource(R.string.back),
                    ) { onBackPressedDispatcher.onBackPressed() },
                contentAlignment = ViewCenterAlignment,
            ) {
                Icon(
                    painterResource(R.drawable.ic_round_arrow_back_ios_new_24),
                    stringResource(R.string.back),
                    Modifier.size(24.dp),
                    tint = colors.onBackground,
                )
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 26.dp), verticalAlignment = ViewCenterVertically) {
                Text(
                    stringResource(R.string.history),
                    style = viewText(Fonts.poppinsBold, 28.sp, colors.textPrimary),
                    modifier = Modifier.weight(1f).padding(start = 6.dp, top = 32.dp, bottom = 32.dp),
                )
                if (clearable) TonalButton(
                    stringResource(R.string.clear_history),
                    R.drawable.ic_round_delete_sweep_outline_24,
                    onClick = ::confirmClear,
                )
            }
        }
    }

    private fun confirmClear() {
        customAlertDialog().apply {
            setTitle(R.string.clear_history)
            setMessage(R.string.history_clear_confirm)
            setPosButton(R.string.clear_all) {
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) { WatchHistory.clear() }
                    reload()
                }
            }
            setNegButton(R.string.cancel)
            show()
        }
    }

    /** One entry: its cover, title, what was opened and when, and a cross that forgets it. */
    @Composable
    private fun HistoryRow(entry: WatchHistory.Entry, modifier: Modifier) {
        val context = LocalContext.current
        val text = LocalViewColors.current.textPrimary
        val type = stringResource(
            when (entry.type) {
                MediaType.ANIME -> R.string.anime
                MediaType.MANGA -> R.string.manga
                MediaType.NOVEL -> R.string.novel
            }
        )
        Row(
            modifier
                .fillMaxWidth()
                .clickable { startActivity(entry.openIntent(context)) }
                .padding(vertical = 8.dp),
            verticalAlignment = ViewCenterVertically,
        ) {
            CoverImage(entry.cover, null, Modifier.size(52.dp, 74.dp), corner = 8.dp)
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                Text(
                    entry.title,
                    style = viewText(Fonts.poppinsBold, 15.sp, text),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    entry.itemLine(context),
                    style = viewText(Fonts.poppins, 13.sp, text),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.alpha(0.75f),
                )
                Text(
                    "$type · ${DateFormat.getTimeFormat(context).format(Date(entry.at))}",
                    style = viewText(Fonts.poppins, 12.sp, text),
                    modifier = Modifier.alpha(0.55f),
                )
            }
            Box(
                Modifier
                    .size(44.dp)
                    .clickable(
                        remember { MutableInteractionSource() },
                        ripple(bounded = false),
                        onClickLabel = stringResource(R.string.history_remove),
                    ) { remove(entry) },
                contentAlignment = ViewCenterAlignment,
            ) {
                Icon(
                    painterResource(R.drawable.ic_round_close_24),
                    stringResource(R.string.history_remove),
                    Modifier.size(24.dp),
                    tint = LocalViewColors.current.onBackground,
                )
            }
        }
    }
}
