package ani.dantotsu.media

import android.os.Bundle
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.GenresViewModel
import ani.dantotsu.initActivity
import ani.dantotsu.navBarHeight
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.statusBarHeight
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.Spinner
import ani.dantotsu.ui.compose.ViewTheme
import ani.dantotsu.ui.compose.verticalFadingEdges
import ani.dantotsu.ui.compose.viewText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

/** Every AniList genre as a card with a thumbnail, each opening a search for it. */
class GenreActivity : AppCompatActivity() {
    val model: GenresViewModel by viewModels()
    private val state = GenreListState()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        val type = intent.getStringExtra("type")
        setContentView(ComposeView(this).apply {
            setContent { ViewTheme { if (type != null) Screen(type) } }
        })
        if (type == null) return

        model.doneListener = { MainScope().launch { state.loading = false } }
        model.genres?.let {
            state.setAll(it)
            if (model.done) state.loading = false
        }
        lifecycleScope.launch(Dispatchers.IO) {
            model.loadGenres(Anilist.genres ?: loadLocalGenres() ?: arrayListOf()) {
                MainScope().launch { state.genres += it }
            }
        }
    }

    @Composable
    private fun Screen(type: String) {
        val density = LocalDensity.current
        val spans = genreSpanCount()
        val grid = rememberLazyGridState()
        Column(
            Modifier.padding(
                top = with(density) { statusBarHeight.toDp() },
                bottom = with(density) { navBarHeight.toDp() },
            )
        ) {
            BasicText(
                stringResource(R.string.genres),
                Modifier.fillMaxWidth().padding(start = 32.dp, top = 16.dp, end = 32.dp),
                style = viewText(Fonts.poppinsBold, 16.sp, LocalViewColors.current.textPrimary),
            )
            LazyVerticalGrid(
                ViewGridCells(spans),
                Modifier.weight(1f, fill = false).verticalFadingEdges(grid),
                state = grid,
                contentPadding = PaddingValues(horizontal = 16.dp),
            ) {
                items(state.genres, key = { it.first }) { (title, image) ->
                    GenreCard(title, image, 72.dp, onClick = { openGenre(type, title) })
                }
                if (state.loading) item(span = { GridItemSpan(maxLineSpan) }) {
                    Spinner(Modifier.fillMaxWidth().padding(32.dp))
                }
            }
        }
    }

    private fun loadLocalGenres(): ArrayList<String>? {
        val genres = PrefManager.getVal<Set<String>>(PrefName.GenresList).sorted()
        return if (genres.isEmpty()) null else ArrayList(genres)
    }
}
