package ani.dantotsu.media

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.ui.compose.CoverImage
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.ViewCenterVertically
import ani.dantotsu.ui.compose.themeColor
import ani.dantotsu.ui.compose.viewText
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.connections.chiaki.Chiaki
import ani.dantotsu.initActivity
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.compose.ListScreen
import ani.dantotsu.ui.compose.ListScreenState
import ani.dantotsu.ui.compose.ViewTheme
import ani.dantotsu.ui.compose.viewItemAnimation
import kotlinx.coroutines.launch

/**
 * The chiaki.site watch order for a franchise: every TV run, movie, OVA and special of it in the
 * order they're meant to be watched, which is not the order AniList's relation graph gives.
 *
 * Takes `malId` when AniList knows one and falls back to resolving it from `titles` (see
 * [Chiaki.resolveMalId]), so the caller never has to look one up before opening the screen.
 */
class WatchOrderActivity : AppCompatActivity() {
    private val screen = ListScreenState()
    private val entries = mutableStateListOf<Chiaki.WatchOrderEntry>()

    /** The entry for the media this screen was opened from, highlighted in the list. */
    private var currentMalId = -1
    private var currentAnilistId = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        screen.title = getString(R.string.watch_order)
        setContentView(ComposeView(this).apply {
            setContent {
                ViewTheme {
                    ListScreen(screen, onBack = { onBackPressedDispatcher.onBackPressed() }) {
                        itemsIndexed(entries) { position, entry ->
                            WatchOrderRow(entry, position, Modifier.then(viewItemAnimation()))
                        }
                    }
                }
            }
        })

        currentMalId = intent.getIntExtra("malId", -1)
        currentAnilistId = intent.getIntExtra("mediaId", -1)
        val titles = intent.getStringArrayListExtra("titles").orEmpty()
        val year = intent.getIntExtra("startYear", -1).takeIf { it > 0 }

        lifecycleScope.launch {
            // Chiaki is keyed by MAL id, so media AniList has no idMal for get one by title.
            val malId = currentMalId.takeIf { it > 0 } ?: Chiaki.resolveMalId(titles, year)
            if (malId != null) {
                currentMalId = malId
                entries.addAll(Chiaki.getWatchOrder(malId))
            }
            screen.loading = false
            if (entries.isEmpty()) screen.emptyText = getString(R.string.no_watch_order)
        }
    }

    /** One entry: its place in the order (marked when it's this media), cover, titles and details. */
    @Composable
    private fun WatchOrderRow(entry: Chiaki.WatchOrderEntry, position: Int, modifier: Modifier) {
        val text = LocalViewColors.current.onBackground
        // The entry this screen was opened from: worth marking, since a long franchise scrolls
        // well past it and "where am I in this" is half the reason to open a watch order.
        val isCurrent = entry.malId == currentMalId ||
                (entry.anilistId != null && entry.anilistId == currentAnilistId)
        Row(
            modifier
                .fillMaxWidth()
                .clickable { open(entry) }
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = ViewCenterVertically,
        ) {
            BasicText(
                (position + 1).toString(),
                Modifier.width(28.dp).alpha(if (isCurrent) 1f else 0.4f),
                style = viewText(Fonts.poppinsBold, 14.sp, if (isCurrent) LocalViewColors.current.primary else text)
                    .copy(textAlign = TextAlign.End),
            )
            Box(
                Modifier
                    .padding(start = 10.dp)
                    .shadow(4.dp, CoverCardShape)
                    .background(themeColor(android.R.attr.colorBackground), CoverCardShape)
                    .clip(CoverCardShape),
            ) {
                CoverImage(entry.imageUrl, null, Modifier.width(48.dp).height(72.dp), corner = 16.dp)
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                BasicText(
                    entry.title,
                    style = viewText(Fonts.poppinsSemiBold, 14.sp, text),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                entry.englishTitle?.let {
                    BasicText(
                        it,
                        Modifier.alpha(0.7f),
                        style = viewText(Fonts.poppins, 12.sp, text),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val meta = listOfNotNull(entry.meta, entry.rating).joinToString(" • ")
                if (meta.isNotEmpty()) {
                    BasicText(
                        meta,
                        Modifier.padding(top = 2.dp).alpha(0.5f),
                        style = viewText(Fonts.poppins, 11.sp, text),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    private fun open(entry: Chiaki.WatchOrderEntry) {
        val anilistId = entry.anilistId
        if (anilistId != null && anilistId > 0) {
            startActivity(Intent(this, MediaDetailsActivity::class.java).putExtra("mediaId", anilistId))
        } else {
            // chiaki has entries AniList doesn't; MAL is the id it is keyed by anyway.
            openLinkInBrowser("https://myanimelist.net/anime/${entry.malId}")
        }
    }
}

/** The cover's card: 8dp corners (its shadow's), round a 16dp-cornered cover. */
private val CoverCardShape = RoundedCornerShape(8.dp)
