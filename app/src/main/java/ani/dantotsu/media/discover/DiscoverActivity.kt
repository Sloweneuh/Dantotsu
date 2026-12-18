package ani.dantotsu.media.discover

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.MangaBakaSearchResults
import ani.dantotsu.initActivity
import ani.dantotsu.media.MangaBakaSearchFilterBottomSheet
import ani.dantotsu.snackString
import ani.dantotsu.statusBarHeight
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.compose.ButtonKind
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.MaterialButton
import ani.dantotsu.ui.compose.PatternBackground
import ani.dantotsu.ui.compose.Spinner
import ani.dantotsu.ui.compose.ViewCenterAlignment
import ani.dantotsu.ui.compose.ViewCenterHorizontally
import ani.dantotsu.ui.compose.ViewCenterVertically
import ani.dantotsu.ui.compose.ViewTheme
import ani.dantotsu.ui.compose.themeColor
import ani.dantotsu.ui.compose.viewText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Entry point of a discovery queue. Builds (or resumes) the [DiscoverySource]'s queue, then opens
 * its picks in queue mode on the source's own media page, under the queue bar. This screen only
 * covers what happens around that: building, readiness problems, and the end-of-queue summary
 * with "Start another queue".
 *
 * For a source with filters it also mirrors the site's two ways in: a start screen with the plain
 * queue and "Start filtered queue" (the search filter sheet, whose Apply builds the queue), and on
 * the summary, another queue with the same filters or an unfiltered one.
 */
class DiscoverActivity : AppCompatActivity(), MangaBakaSearchFilterBottomSheet.Host {
    private lateinit var source: DiscoverySource

    /** What the page shows in its middle: null while loading (the spinner). */
    private var message by mutableStateOf<Message?>(null)

    /** The status bar's height, which the top bar sits below. */
    private var topInset by mutableIntStateOf(0)

    /** A message screen: a title and body, the queue's filters, and up to four buttons. */
    private class Message(
        @StringRes val title: Int,
        val body: String,
        val filters: List<DiscoverySource.FilterLabel>,
        /** Drops a filter (by index) from its chip's close icon; null shows no close icons. */
        val onRemove: ((Int) -> Unit)?,
        @StringRes val primary: Int,
        val onPrimary: () -> Unit,
        val alt: Pair<Int, () -> Unit>?,
        val alt2: Pair<Int, () -> Unit>?,
    )

    /** What the filter sheet edits; Apply builds a queue from it. */
    override var mangaBakaFilters: MangaBakaSearchResults = MangaBakaDiscovery.decodeFilters(null)
        private set
    override val mangaBakaFilterApplyLabel = R.string.discover_start_queue
    override val mangaBakaManageFilters = false
    // The queue runs on the recommendations route, which doesn't take `exclude_user_library`.
    override val mangaBakaLibraryFilter = false
    /** Skips from the finished queue, for the queue the sheet is about to start. */
    private var pendingCarrySkipped: List<Long> = emptyList()

    private val queuePage = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        // Left early: the queue is saved, so leave with it rather than parking on a summary.
        if (result.resultCode != RESULT_OK) {
            finish()
            return@registerForActivityResult
        }
        lifecycleScope.launch {
            val queue = source.accountId()?.let { source.load(it) }
            if (queue == null) finish() else showComplete(queue)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        source = DiscoverySource.byId(intent.getStringExtra(DiscoverySource.EXTRA_SOURCE)) ?: MangaBakaDiscovery
        val page = ComposeView(this).apply { setContent { ViewTheme { Page() } } }
        setContentView(page)
        initActivity(this)
        topInset = statusBarHeight
        // A cold start from the quick tile may only have a guessed status bar height until now.
        ViewCompat.setOnApplyWindowInsetsListener(page) { _, insets ->
            val status = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            if (status > 0) {
                statusBarHeight = status
                topInset = status
            }
            insets
        }
        if (savedInstanceState != null) {
            savedInstanceState.getString(STATE_FILTERS)?.let { mangaBakaFilters = MangaBakaDiscovery.decodeFilters(it) }
            pendingCarrySkipped = savedInstanceState.getLongArray(STATE_CARRY)?.toList().orEmpty()
        }

        // Recreated (rotation, process death) with the queue page on top: it reports back here.
        if (savedInstanceState != null) return

        lifecycleScope.launch {
            showLoading()
            val account = source.accountId()
            if (account == null) {
                snackString(source.needsLoginMessage)
                finish()
                return@launch
            }
            val saved = source.load(account)
            when {
                saved == null && source.supportsFilters -> showStart()
                saved == null -> build(jitter = false)
                saved.isComplete -> showComplete(saved)
                else -> showResume(saved)
            }
        }
    }

    private fun openQueue(queue: DiscoveryQueue) {
        val first = queue.next() ?: return showComplete(queue)
        showLoading()
        queuePage.launch(source.queuePageIntent(this, first))
    }

    private suspend fun build(jitter: Boolean, carrySkipped: List<Long> = emptyList(), filters: String? = null) {
        showLoading()
        val result = withContext(Dispatchers.IO) {
            source.build(this@DiscoverActivity, jitter, carrySkipped, filters)
        }
        when (result) {
            is DiscoveryBuildResult.Ready -> openQueue(result.queue)
            is DiscoveryBuildResult.ColdStart -> showMessage(
                result.title, result.body, R.string.discover_retry,
            ) { build(jitter, carrySkipped, filters) }
            DiscoveryBuildResult.ProfileStale -> showMessage(
                R.string.discover_profile_stale_title,
                getString(R.string.discover_profile_stale_body),
                R.string.discover_retry,
            ) { build(jitter, carrySkipped, filters) }
            // Filtered down to nothing: the way out is looser filters, or none.
            DiscoveryBuildResult.Empty -> if (filters != null) {
                showMessage(
                    R.string.discover_empty_title,
                    getString(R.string.discover_filtered_empty_body),
                    R.string.discover_change_filters,
                    filters = filters,
                    // Nothing was built, so a looser set is simply tried straight away.
                    onFiltersEdited = { lifecycleScope.launch { build(jitter, carrySkipped, it) } },
                    alt2 = R.string.discover_start_unfiltered to { build(jitter = true, carrySkipped) },
                ) { editFilters(filters, carrySkipped) }
            } else showMessage(
                R.string.discover_empty_title,
                getString(R.string.discover_empty_body),
                R.string.discover_retry,
            ) { build(jitter = true) }
            DiscoveryBuildResult.Failed -> showMessage(
                R.string.discover_failed_title,
                getString(source.failedBody),
                R.string.discover_retry,
            ) { build(jitter, carrySkipped, filters) }
        }
    }

    /**
     * A queue left part-way, as the site's "Pick up where you left off": carry on, or drop it for a
     * new one (same filters, or changed ones). A new queue replaces it once built.
     */
    private fun showResume(queue: DiscoveryQueue, filters: String? = queue.filters) {
        val skipped = queue.skippedIds()
        showMessage(
            R.string.discover_resume_title,
            getString(R.string.discover_resume_body, queue.items.count { it.action == null }),
            R.string.discover_resume,
            filters = filters,
            // What a new queue would use; resuming carries on with the queue as it was built.
            onFiltersEdited = { showResume(queue, it) },
            alt = if (!source.supportsFilters) null
            else (if (filters != null) R.string.discover_change_filters else R.string.discover_start_filtered) to
                { editFilters(filters, skipped) },
            alt2 = R.string.discover_start_fresh to { build(jitter = true, carrySkipped = skipped, filters = filters) },
        ) { openQueue(queue) }
    }

    /** No queue yet: the plain queue, or set filters first. */
    private fun showStart() {
        showMessage(
            R.string.discover_start_title,
            getString(R.string.discover_start_body),
            R.string.discover_start,
            alt = R.string.discover_start_filtered to { editFilters(null, emptyList()) },
        ) { build(jitter = false) }
    }

    /** Opens the filter sheet on [filters]; its Apply ("Start queue") builds the queue. */
    private fun editFilters(filters: String?, carrySkipped: List<Long>) {
        mangaBakaFilters = MangaBakaDiscovery.decodeFilters(filters)
        pendingCarrySkipped = carrySkipped
        MangaBakaSearchFilterBottomSheet.newInstance().show(supportFragmentManager, "discover_filters")
    }

    override fun onMangaBakaFiltersChanged() {
        val filters = MangaBakaDiscovery.encodeFilters(mangaBakaFilters)
        val carry = pendingCarrySkipped
        // New filters start from their best matches; the re-roll is for "another" queue.
        lifecycleScope.launch { build(jitter = false, carrySkipped = carry, filters = filters) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        MangaBakaDiscovery.encodeFilters(mangaBakaFilters)?.let { outState.putString(STATE_FILTERS, it) }
        outState.putLongArray(STATE_CARRY, pendingCarrySkipped.toLongArray())
    }

    /**
     * Another queue with the same filters (as the site does), plus, where the source has filters,
     * changing them or dropping them for an unfiltered queue.
     */
    private fun showComplete(queue: DiscoveryQueue, filters: String? = queue.filters) {
        val skipped = queue.skippedIds()
        showMessage(
            R.string.discover_complete_title,
            getString(
                R.string.discover_complete_body,
                queue.count(DiscoveryQueue.Action.ADDED),
                queue.count(DiscoveryQueue.Action.HIDDEN),
                queue.count(DiscoveryQueue.Action.SKIPPED),
            ),
            R.string.discover_start_another,
            filters = filters,
            onFiltersEdited = { showComplete(queue, it) },
            alt = if (!source.supportsFilters) null
            else (if (filters != null) R.string.discover_change_filters else R.string.discover_start_filtered) to
                { editFilters(filters, skipped) },
            alt2 = if (filters == null) null
            else R.string.discover_start_unfiltered to { build(jitter = true, carrySkipped = skipped) },
        ) { build(jitter = true, carrySkipped = skipped, filters = filters) }
    }

    private fun showMessage(
        @StringRes title: Int,
        body: String,
        @StringRes primary: Int,
        filters: String? = null,
        /** Given [filters] less a chip's filter when its close icon is tapped; no close icons without it. */
        onFiltersEdited: ((String?) -> Unit)? = null,
        alt: Pair<Int, suspend () -> Unit>? = null,
        alt2: Pair<Int, suspend () -> Unit>? = null,
        onPrimary: suspend () -> Unit,
    ) {
        fun launch(action: suspend () -> Unit): () -> Unit = { lifecycleScope.launch { action() } }
        message = Message(
            title = title,
            body = body,
            filters = source.describeFilters(filters),
            onRemove = if (filters != null && onFiltersEdited != null) {
                { index -> onFiltersEdited(source.removeFilter(filters, index)) }
            } else null,
            primary = primary,
            onPrimary = launch(onPrimary),
            alt = alt?.let { it.first to launch(it.second) },
            alt2 = alt2?.let { it.first to launch(it.second) },
        )
    }

    private fun showLoading() {
        message = null
    }

    /** The drifting compass behind everything, the close bar on top, the spinner or message in the middle. */
    @Composable
    private fun Page() {
        val colors = LocalViewColors.current
        val density = LocalDensity.current
        Box(Modifier.fillMaxSize().background(themeColor(android.R.attr.colorBackground))) {
            PatternBackground(R.drawable.ic_round_explore_24, Modifier.matchParentSize())
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 16.dp + with(density) { topInset.toDp() }),
                verticalAlignment = ViewCenterVertically,
            ) {
                val back = stringResource(R.string.back)
                Box(
                    Modifier
                        .size(32.dp)
                        .shadow(2.dp, CircleShape)
                        .background(colorResource(R.color.nav_bg), CircleShape)
                        .clickable(remember { MutableInteractionSource() }, null) { finish() }
                        .semantics { contentDescription = back },
                    contentAlignment = ViewCenterAlignment,
                ) {
                    Icon(painterResource(R.drawable.ic_round_close_24), null, Modifier.size(24.dp), tint = colors.onBackground)
                }
                Text(
                    stringResource(
                        if (source == AniListAnimeDiscovery) R.string.quick_tile_discover_anime
                        else R.string.quick_tile_discover_manga
                    ),
                    style = viewText(Fonts.poppinsBold, 18.sp, colors.onBackground),
                    modifier = Modifier.weight(1f).padding(start = 16.dp),
                )
            }
            val shown = message
            if (shown == null) {
                Spinner(Modifier.align(ViewCenterAlignment))
            } else {
                MessageView(shown, Modifier.align(ViewCenterAlignment).fillMaxWidth())
            }
        }
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun MessageView(message: Message, modifier: Modifier) {
        val colors = LocalViewColors.current
        Column(modifier.padding(32.dp), horizontalAlignment = ViewCenterHorizontally) {
            Icon(painterResource(R.drawable.ic_manga_discover), null, Modifier.size(48.dp), tint = colors.primary)
            Text(
                stringResource(message.title),
                style = viewText(Fonts.poppinsBold, 18.sp, colors.onBackground).copy(textAlign = TextAlign.Center),
                modifier = Modifier.padding(top = 16.dp),
            )
            Text(
                message.body,
                style = viewText(Fonts.poppins, 14.sp, colors.onBackground).copy(textAlign = TextAlign.Center),
                modifier = Modifier.padding(top = 8.dp).alpha(0.8f),
            )
            if (message.filters.isNotEmpty()) {
                FlowRow(
                    Modifier.fillMaxWidth().padding(top = 16.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    message.filters.forEachIndexed { index, label ->
                        FilterChip(label, message.onRemove?.let { remove -> { remove(index) } })
                    }
                }
            }
            MaterialButton(
                stringResource(message.primary), ButtonKind.FILLED, message.onPrimary,
                Modifier.padding(top = 24.dp), font = Fonts.poppinsBold,
            )
            message.alt?.let { (label, action) ->
                MaterialButton(
                    stringResource(label), ButtonKind.TONAL, action, Modifier.padding(top = 8.dp),
                    icon = R.drawable.ic_round_filter_alt_24, font = Fonts.poppinsBold,
                )
            }
            message.alt2?.let { (label, action) ->
                MaterialButton(
                    stringResource(label), ButtonKind.OUTLINED, action, Modifier.padding(top = 8.dp),
                    font = Fonts.poppinsBold,
                )
            }
            MaterialButton(stringResource(R.string.discover_done), ButtonKind.TEXT, ::finish, font = Fonts.poppinsBold)
        }
    }

    /**
     * One of the queue's filters, as the filter sheet draws it: green for a value it includes, the
     * error colours for one it excludes; with [onRemove], a close icon that drops it.
     */
    @Composable
    private fun FilterChip(label: DiscoverySource.FilterLabel, onRemove: (() -> Unit)?) {
        val (fill, text) = if (label.excluded) {
            themeColor(com.google.android.material.R.attr.colorErrorContainer) to
                themeColor(com.google.android.material.R.attr.colorOnErrorContainer)
        } else {
            colorResource(R.color.filter_chip_include_bg) to colorResource(R.color.filter_chip_include_text)
        }
        val shape = RoundedCornerShape(8.dp)
        // A Material chip: 32dp, inside the 48dp its touch target takes, 4dp apart, 2dp between rows.
        Row(
            Modifier
                .padding(horizontal = 4.dp, vertical = 2.dp)
                .padding(vertical = 8.dp)
                .height(32.dp)
                .clip(shape)
                .background(fill)
                .border(1.dp, themeColor(com.google.android.material.R.attr.colorPrimaryContainer), shape)
                .padding(start = 12.dp, end = if (onRemove != null) 6.dp else 12.dp),
            verticalAlignment = ViewCenterVertically,
        ) {
            Text(label.text, style = viewText(Fonts.poppinsBold, 14.sp, text))
            if (onRemove != null) {
                val description = stringResource(R.string.discover_remove_filter, label.text)
                Spacer(Modifier.width(8.dp))
                Icon(
                    painterResource(R.drawable.ic_round_close_24),
                    description,
                    Modifier
                        .size(18.dp)
                        .clickable(remember { MutableInteractionSource() }, null, onClick = onRemove),
                    tint = text,
                )
            }
        }
    }

    companion object {
        private const val STATE_FILTERS = "discover_filters"
        private const val STATE_CARRY = "discover_carry_skipped"

        fun intent(context: Context, source: DiscoverySource): Intent =
            Intent(context, DiscoverActivity::class.java).putExtra(DiscoverySource.EXTRA_SOURCE, source.id)
    }
}
