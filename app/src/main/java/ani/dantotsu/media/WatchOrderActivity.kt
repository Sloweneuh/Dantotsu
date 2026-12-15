package ani.dantotsu.media

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.connections.chiaki.Chiaki
import ani.dantotsu.getThemeColor
import ani.dantotsu.initActivity
import ani.dantotsu.loadImage
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.compose.LayoutRow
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
                            LayoutRow(R.layout.item_watch_order, entry, Modifier.then(viewItemAnimation())) {
                                bind(it, entry, position)
                            }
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

    private fun bind(view: View, entry: Chiaki.WatchOrderEntry, position: Int) {
        val positionText = view.findViewById<TextView>(R.id.watchOrderPosition)
        val cover = view.findViewById<ImageView>(R.id.watchOrderCover)
        val title = view.findViewById<TextView>(R.id.watchOrderTitle)
        val subtitle = view.findViewById<TextView>(R.id.watchOrderSubtitle)
        val metaText = view.findViewById<TextView>(R.id.watchOrderMeta)
        positionText.text = (position + 1).toString()
        title.text = entry.title
        subtitle.isVisible = entry.englishTitle != null
        subtitle.text = entry.englishTitle

        val meta = listOfNotNull(entry.meta, entry.rating).joinToString(" • ")
        metaText.isVisible = meta.isNotEmpty()
        metaText.text = meta

        cover.loadImage(entry.imageUrl)

        // The entry this screen was opened from: worth marking, since a long franchise scrolls
        // well past it and "where am I in this" is half the reason to open a watch order.
        val isCurrent = entry.malId == currentMalId ||
                (entry.anilistId != null && entry.anilistId == currentAnilistId)
        positionText.setTextColor(
            getThemeColor(
                if (isCurrent) androidx.appcompat.R.attr.colorPrimary
                else com.google.android.material.R.attr.colorOnBackground
            )
        )
        positionText.alpha = if (isCurrent) 1f else 0.4f

        view.setOnClickListener {
            val anilistId = entry.anilistId
            if (anilistId != null && anilistId > 0) {
                startActivity(
                    Intent(this, MediaDetailsActivity::class.java)
                        .putExtra("mediaId", anilistId)
                )
            } else {
                // chiaki has entries AniList doesn't; MAL is the id it is keyed by anyway.
                openLinkInBrowser("https://myanimelist.net/anime/${entry.malId}")
            }
        }
    }
}
