package ani.dantotsu.media

import android.content.Intent
import ani.dantotsu.util.Logger
import android.os.Bundle
import android.os.SystemClock
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import ani.dantotsu.connections.mangaupdates.MUMediaDetailsActivity
import ani.dantotsu.copyToClipboard
import ani.dantotsu.others.CustomBottomDialog
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.viewText

class QuicklinksBottomSheetFragment : CustomBottomDialog() {
    companion object {
        fun newInstance(siteName: String, entries: ArrayList<ani.dantotsu.connections.malsync.QuicklinkEntry>): QuicklinksBottomSheetFragment {
            val f = QuicklinksBottomSheetFragment()
            val args = Bundle()
            args.putString("siteName", siteName)
            args.putSerializable("entries", entries)
            f.arguments = args
            return f
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val siteName = arguments?.getString("siteName") ?: ""
        val entries = arguments?.getSerializable("entries") as? ArrayList<ani.dantotsu.connections.malsync.QuicklinkEntry> ?: arrayListOf()

        setTitleText(siteName)

        entries.forEach { entry ->
            val titleText = entry.title ?: entry.identifier ?: entry.page ?: entry.url ?: siteName
            val url = (entry.url ?: entry.page)?.takeIf { it.isNotBlank() }
            addContent { EntryRow(titleText, url) }
        }
    }

    /**
     * An entry as its old TextView: 16sp, two lines at most. A tap opens it (a MangaUpdates series
     * in the app), at most once a second; a long press copies the link.
     */
    @Composable
    private fun EntryRow(title: String, url: String?) {
        val lastOpened = remember { longArrayOf(0L) }
        val clicks = if (url == null) Modifier else Modifier.combinedClickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onLongClick = { copyToClipboard(url) },
        ) {
            val now = SystemClock.elapsedRealtime()
            if (now - lastOpened[0] >= 1000) {
                lastOpened[0] = now
                open(url)
            }
        }
        BasicText(
            title,
            clicks
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            style = viewText(Fonts.poppins, 16.sp, LocalViewColors.current.textPrimary),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }

    private fun open(url: String) {
        try {
            val uri = url.toUri()
            val isMuSeries = uri.host == "www.mangaupdates.com" &&
                uri.pathSegments?.firstOrNull() == "series"
            if (isMuSeries) {
                startActivity(Intent(Intent.ACTION_VIEW, uri).apply {
                    setClass(requireContext(), MUMediaDetailsActivity::class.java)
                })
            } else {
                startActivity(Intent(Intent.ACTION_VIEW, uri))
            }
        } catch (e: Throwable) { Logger.log(e) }
    }
}
