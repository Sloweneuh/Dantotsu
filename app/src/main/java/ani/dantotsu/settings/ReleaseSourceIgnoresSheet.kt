package ani.dantotsu.settings

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.R
import ani.dantotsu.connections.ReleaseSourceIgnores
import ani.dantotsu.connections.ReleaseSourceIgnores.IgnoredSeries
import ani.dantotsu.connections.ReleaseSourceIgnores.Series
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.comick.ComickApi
import ani.dantotsu.databinding.BottomSheetRecyclerBinding
import ani.dantotsu.inAppIntentForLink
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.notifications.unread.UnreadCache
import ani.dantotsu.px
import ani.dantotsu.ui.compose.ComposeItem
import ani.dantotsu.ui.compose.CoverImage
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.ViewCenterVertically
import ani.dantotsu.ui.compose.themeColor
import ani.dantotsu.ui.compose.viewText
import ani.dantotsu.widgets.MuListCache
import com.xwray.groupie.GroupieAdapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Every series with a release progress source ignored, across all of them — the page-by-page sheet
 * ([ani.dantotsu.media.ReleaseSourcesSheet]) seen from above. Each ignored source is a chip; closing
 * it counts that source for the series again. A series goes when its last chip does.
 */
class ReleaseSourceIgnoresSheet : BottomSheetDialogFragment() {
    private var _binding: BottomSheetRecyclerBinding? = null
    private val binding get() = _binding!!
    private val adapter = GroupieAdapter()

    /** Told when the sheet closes, for a page that shows what these sources report. */
    var onDismissed: (() -> Unit)? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = BottomSheetRecyclerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.title.setText(R.string.release_sources_manage)
        binding.replyButton.visibility = View.GONE
        // See RepliesBottomDialog: animating this wrap_content list can crash RecyclerView.
        binding.repliesRecyclerView.itemAnimator = null
        binding.repliesRecyclerView.adapter = adapter
        binding.repliesRecyclerView.layoutManager = LinearLayoutManager(context)

        val all = ReleaseSourceIgnores.ignoredSeries()
        if (all.none { it.series.title == null }) {
            render(all)
            return
        }
        binding.repliesRefresh.visibility = View.VISIBLE
        val context = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            val named = withContext(Dispatchers.IO) { named(context, all) }
            if (_binding == null) return@launch
            binding.repliesRefresh.visibility = View.GONE
            render(named)
        }
    }

    /**
     * Fills in the series ignored before names were kept, or on a device that didn't keep them:
     * AniList from its API, MangaUpdates from the lists on this device.
     */
    private suspend fun named(context: Context, all: List<IgnoredSeries>): List<IgnoredSeries> {
        val unnamed = all.filter { it.series.title == null }.map { it.series.target }.toSet()
        val found = HashMap<String, Series>()
        val anilistIds = unnamed.mapNotNull(ReleaseSourceIgnores::anilistIdOf)
        runCatching { Anilist.query.getMediaBatch(anilistIds) }.getOrNull()?.forEach { media ->
            val target = ReleaseSourceIgnores.anilist(media.id)
            found[target] = Series(target, media.userPreferredName, media.cover)
        }
        if (unnamed.any { ReleaseSourceIgnores.muKeyOf(it) != null }) {
            val known = MuListCache.load(context) + UnreadCache.cachedMuMedia() +
                UnreadCache.rawComick().mapNotNull { it.muMedia }
            known.forEach { mu ->
                val target = ReleaseSourceIgnores.mu(mu.id)
                if (target in unnamed && mu.title != null) {
                    found[target] = Series(target, mu.title, mu.coverUrl, mu.id)
                }
            }
        }
        ReleaseSourceIgnores.rememberSeries(found.values)
        return all.map { ignored ->
            found[ignored.series.target]?.let { ignored.copy(series = it) } ?: ignored
        }
    }

    private fun render(all: List<IgnoredSeries>) {
        if (all.isEmpty()) {
            showEmpty()
            return
        }
        all.sortedBy { (it.series.title ?: it.series.target).lowercase() }.forEach { ignored ->
            adapter.add(SeriesItem(ignored))
        }
    }

    private fun showEmpty() {
        binding.root.addView(TextView(requireContext()).apply {
            setText(R.string.release_sources_manage_empty)
            alpha = 0.75f
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            setPadding(24f.px, 16f.px, 24f.px, 32f.px)
        })
    }

    override fun onDismiss(dialog: android.content.DialogInterface) {
        super.onDismiss(dialog)
        onDismissed?.invoke()
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    private inner class SeriesItem(ignored: IgnoredSeries) : ComposeItem() {
        private val series = ignored.series
        private val providers = ignored.providers.toMutableStateList()
        private val groups = ignored.groups.toMutableStateList()

        /** The old item_release_source_series row: cover, then the name over a chip per ignored source. */
        @Composable
        override fun Content() {
            val context = LocalContext.current
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { open(context) }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = ViewCenterVertically,
            ) {
                CoverImage(series.cover, null, Modifier.size(56.dp, 80.dp), corner = 8.dp)
                Column(Modifier.padding(start = 16.dp).weight(1f)) {
                    BasicText(
                        series.title ?: stringResource(
                            R.string.release_sources_unknown_series, series.target.substringAfter(':')
                        ),
                        style = viewText(Fonts.poppinsSemiBold, 14.sp, LocalViewColors.current.textPrimary),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    // A ChipGroup: 8dp between chips, none between rows of their 48dp touch targets.
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        providers.forEach { provider ->
                            SourceChip(stringResource(provider.title)) { restore(provider) }
                        }
                        groups.forEach { group ->
                            SourceChip(
                                stringResource(
                                    R.string.release_source_comick_group,
                                    ReleaseSourceIgnores.groupTitle(context, group),
                                )
                            ) { restoreGroup(group) }
                        }
                    }
                }
            }
        }

        private fun restore(provider: ReleaseSourceIgnores.Provider) {
            ReleaseSourceIgnores.setIgnored(provider, series.target, false)
            providers -= provider
            removedOne()
        }

        private fun restoreGroup(group: String) {
            ReleaseSourceIgnores.setComickGroupIgnored(series.target, group, false)
            groups -= group
            removedOne()
        }

        private fun removedOne() {
            if (providers.isEmpty() && groups.isEmpty()) {
                adapter.remove(this)
                if (adapter.itemCount == 0 && _binding != null) showEmpty()
            }
        }

        private fun open(context: Context) {
            val intent = ReleaseSourceIgnores.anilistIdOf(series.target)?.let {
                Intent(context, MediaDetailsActivity::class.java).putExtra("mediaId", it)
            } ?: series.muSeriesId?.let {
                inAppIntentForLink(context, "https://www.mangaupdates.com/series/${it.toString(36)}")
            } ?: ReleaseSourceIgnores.comickHidOf(series.target)?.let {
                inAppIntentForLink(context, ComickApi.webUrl(it))
            }
            intent?.let(context::startActivity)
        }
    }
}

/**
 * Material's default (assist) Chip with its close icon, as a View ChipGroup laid it: 32dp inside a
 * 48dp touch target, colorSurface under a 1dp colorOutline edge. A tap anywhere on it, close icon
 * included, calls [onClose].
 */
@Composable
private fun SourceChip(text: String, onClose: () -> Unit) {
    val colors = LocalViewColors.current
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier
            .clickable(interaction, null, onClick = onClose)
            .semantics(mergeDescendants = true) {}
            .padding(vertical = 8.dp)
    ) {
        val style = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp,
            letterSpacing = 0.1.sp,
            color = colors.onSurface,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
        )
        Row(
            Modifier
                .height(32.dp)
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, themeColor(com.google.android.material.R.attr.colorOutline), shape)
                .indication(interaction, ripple())
                .padding(start = 16.dp, end = 8.dp),
            verticalAlignment = ViewCenterVertically,
        ) {
            BasicText(text, style = style, maxLines = 1)
            // 7dp, not the style's 8: measured, the View chip is its label's rounded-up width + 49dp.
            Image(
                painterResource(com.google.android.material.R.drawable.ic_m3_chip_close),
                stringResource(R.string.release_source_track),
                Modifier.padding(start = 7.dp).size(18.dp),
                colorFilter = ColorFilter.tint(colors.onSurfaceVariant),
            )
        }
    }
}
