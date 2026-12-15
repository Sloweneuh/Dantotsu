package ani.dantotsu.media.history

import android.os.Bundle
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.databinding.HistoryEmptyBinding
import ani.dantotsu.databinding.HistoryHeaderBinding
import ani.dantotsu.databinding.ItemHistoryBinding
import ani.dantotsu.databinding.ItemHistoryHeaderBinding
import ani.dantotsu.initActivity
import ani.dantotsu.loadImage
import ani.dantotsu.media.MediaPanes
import ani.dantotsu.media.MediaType
import ani.dantotsu.navBarHeight
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.compose.LayoutRow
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
    private lateinit var header: HistoryHeaderBinding
    private lateinit var headerLeaf: FrameLayout
    private lateinit var emptyLeaf: FrameLayout

    /** The rows shown; null until the first load, when the list shows with nothing in it. */
    private var rows by mutableStateOf<List<Row>?>(null)

    private sealed interface Row {
        val key: String

        data class Header(val label: String) : Row {
            override val key get() = "day:$label"
        }

        data class Item(val entry: WatchHistory.Entry) : Row {
            override val key get() = "${entry.type}:${entry.mediaId}"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        // Made here, not in composition, so each is set up once.
        headerLeaf = FrameLayout(this)
        header = HistoryHeaderBinding.inflate(layoutInflater, headerLeaf, true)
        emptyLeaf = FrameLayout(this)
        HistoryEmptyBinding.inflate(layoutInflater, emptyLeaf, true)
        header.historyBack.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        header.historyClear.setOnClickListener {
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
            AndroidView({ headerLeaf }, capped.fillMaxWidth())
            if (rows != null && rows.isEmpty()) {
                AndroidView({ emptyLeaf }, Modifier.weight(1f).fillMaxWidth())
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
                        is Row.Header -> LayoutRow(R.layout.item_history_header, row, Modifier.then(viewItemAnimation())) {
                            ItemHistoryHeaderBinding.bind(it).historyHeader.text = row.label
                        }
                        is Row.Item -> LayoutRow(R.layout.item_history, row, Modifier.then(viewItemAnimation())) {
                            bind(ItemHistoryBinding.bind(it), row.entry)
                        }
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
            header.historyClear.isVisible = entries.isNotEmpty()
            rows = rows(entries)
        }
    }

    private fun rows(entries: List<WatchHistory.Entry>): List<Row> {
        val out = ArrayList<Row>(entries.size + 8)
        var lastDay: String? = null
        for (entry in entries) {
            val day = dayLabel(entry.at)
            if (day != lastDay) {
                out += Row.Header(day)
                lastDay = day
            }
            out += Row.Item(entry)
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

    private fun bind(binding: ItemHistoryBinding, entry: WatchHistory.Entry) = with(binding) {
        historyCover.loadImage(entry.cover)
        historyTitle.text = entry.title
        historyItemLine.text = entry.itemLine(root.context)
        val type = getString(
            when (entry.type) {
                MediaType.ANIME -> R.string.anime
                MediaType.MANGA -> R.string.manga
                MediaType.NOVEL -> R.string.novel
            }
        )
        historyTime.text = "$type · ${DateFormat.getTimeFormat(root.context).format(Date(entry.at))}"
        historyItem.setOnClickListener { startActivity(entry.openIntent(root.context)) }
        historyRemove.setOnClickListener { remove(entry) }
    }
}
