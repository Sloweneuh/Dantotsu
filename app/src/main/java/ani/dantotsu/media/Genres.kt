package ani.dantotsu.media

import android.content.Context
import android.content.Intent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.compose.ui.platform.ComposeView
import ani.dantotsu.px
import ani.dantotsu.ui.compose.ViewTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.toast
import ani.dantotsu.ui.compose.CoverImage
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.Spinner
import ani.dantotsu.ui.compose.ViewCenterAlignment
import ani.dantotsu.ui.compose.viewText

/** The genres shown so far, each with its thumbnail, filled in as the AniList lookups come back. */
class GenreListState {
    val genres = mutableStateListOf<Pair<String, String>>()
    var loading by mutableStateOf(true)

    fun setAll(map: Map<String, String>) {
        genres.clear()
        genres += map.toList()
    }
}

/** How many genre cards fit across a screen: one per 156dp, as the grids always counted. */
fun Context.genreSpanCount(): Int =
    (resources.displayMetrics.run { widthPixels / density } / 156f).toInt().coerceAtLeast(1)

/**
 * A grid's column widths as a RecyclerView's GridLayoutManager cuts them: the remainder spread one
 * pixel at a time across the row rather than given to the first columns.
 */
fun gridSpanSizes(total: Int, spans: Int): List<Int> {
    val per = total / spans
    val remainder = total % spans
    var consumed = 0
    return List(spans) {
        var size = per
        consumed += remainder
        if (consumed > 0 && spans - consumed < remainder) {
            size += 1
            consumed -= spans
        }
        size
    }
}

/** [gridSpanSizes] as a lazy grid's columns. */
class ViewGridCells(private val spans: Int) : GridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> =
        gridSpanSizes(availableSize, spans)
}

/** Opens the search for [genre], as tapping its card does. */
fun Context.openGenre(type: String, genre: String) {
    startActivity(
        Intent(this, SearchActivity::class.java)
            .putExtra("type", type)
            .putExtra("genre", genre)
            .putExtra("sortBy", Anilist.sortBy[2])
            .putExtra("search", true)
            .also {
                if (genre.lowercase() == "hentai") {
                    if (!Anilist.adult) toast(getString(R.string.content_18))
                    it.putExtra("hentai", true)
                }
            }
    )
}

private val GenreShape = RoundedCornerShape(16.dp)
private val GenreScrim = Color.Black.copy(alpha = 0.6f)

/**
 * A genre's card: its thumbnail darkened, its name across it in white capitals, in an outlined
 * 16dp card with a margin of 8dp all round. [height] is the card's own, 46dp or 72dp on the page.
 */
@Composable
fun GenreCard(title: String, image: String?, height: Dp, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalViewColors.current
    Box(
        modifier
            .padding(8.dp)
            .fillMaxWidth()
            .height(height)
            .clip(GenreShape)
            .background(colors.surface)
            .clickable(onClick = onClick),
        contentAlignment = ViewCenterAlignment,
    ) {
        CoverImage(image, null, Modifier.fillMaxSize(), corner = 0.dp)
        Box(Modifier.fillMaxSize().background(GenreScrim))
        BasicText(
            title.uppercase(),
            Modifier.fillMaxWidth().padding(12.dp),
            style = viewText(Fonts.poppinsBold, 14.sp, Color.White).copy(textAlign = TextAlign.Center),
            overflow = TextOverflow.Ellipsis,
        )
        Box(Modifier.fillMaxSize().border(1.dp, colors.outlineVariant, GenreShape))
    }
}

/** A whole grid of [GenreCard]s, unscrolled, for a page that scrolls itself. */
@Composable
fun GenreGrid(type: String, genres: List<Pair<String, String>>, cardHeight: Dp, spans: Int, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Layout(
        content = {
            genres.forEach { (title, image) ->
                GenreCard(title, image, cardHeight, onClick = { context.openGenre(type, title) })
            }
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val widths = gridSpanSizes(constraints.maxWidth, spans)
        val placeables = measurables.mapIndexed { i, m ->
            val w = widths[i % spans]
            m.measure(constraints.copy(minWidth = w, maxWidth = w, minHeight = 0))
        }
        val rows = placeables.chunked(spans)
        val height = rows.sumOf { row -> row.maxOf { it.height } }
        layout(constraints.maxWidth, height) {
            var y = 0
            rows.forEach { row ->
                var x = 0
                row.forEachIndexed { i, p ->
                    p.place(x, y)
                    x += widths[i]
                }
                y += row.maxOf { it.height }
            }
        }
    }
}

/**
 * The genre section of a media's info page: its own genres' cards, all shown, under a title. The
 * title stays a TextView, as the info tabs find a section's title by its id to head and fold it.
 */
fun genreSection(context: Context, type: String, state: GenreListState): View =
    LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        addView(TextView(context).apply {
            id = R.id.itemTitle
            typeface = ResourcesCompat.getFont(context, R.font.poppins_bold)
            textSize = 16f
            setText(R.string.genres)
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            marginStart = 32f.px
            marginEnd = 32f.px
            topMargin = 16f.px
        })
        addView(ComposeView(context).apply {
            setContent {
                ViewTheme {
                    Column {
                        GenreGrid(type, state.genres, 46.dp, context.genreSpanCount(), Modifier.padding(horizontal = 16.dp))
                        if (state.loading) Spinner(Modifier.fillMaxWidth().padding(32.dp))
                    }
                }
            }
        })
    }
