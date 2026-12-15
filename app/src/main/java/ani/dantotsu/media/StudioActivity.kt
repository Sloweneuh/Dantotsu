package ani.dantotsu.media

import android.os.Bundle
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.databinding.StudioHeaderBinding
import ani.dantotsu.initActivity
import ani.dantotsu.navBarHeight
import ani.dantotsu.others.MaterialProgressBar
import ani.dantotsu.others.getSerialized
import ani.dantotsu.settings.bindQuickSettings
import ani.dantotsu.statusBarHeight
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.compose.AdapterBridge
import ani.dantotsu.ui.compose.ViewGridCells
import ani.dantotsu.ui.compose.ViewTheme
import ani.dantotsu.ui.compose.adapterItems
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A studio's media, a grid per year under the year's title. */
class StudioActivity : AppCompatActivity() {
    private val scope = lifecycleScope
    private val model: OtherDetailsViewModel by viewModels()
    private var studio: Studio? = null
    private var loaded by mutableStateOf(false)

    /** Each year's title and media, as the old ConcatAdapter held them. */
    private var sections by mutableStateOf<List<Pair<AdapterBridge<*>, AdapterBridge<*>>>>(emptyList())
    private lateinit var header: FrameLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        ThemeManager(this).applyTheme()
        initActivity(this)
        this.window.statusBarColor = ContextCompat.getColor(this, R.color.nav_bg)

        studio = intent.getSerialized("studio")

        // Made here, not in composition, so the marquee and chips are set up once.
        header = FrameLayout(this)
        StudioHeaderBinding.inflate(layoutInflater, header, true).apply {
            studioTitle.isSelected = true
            studioTitle.text = studio?.name
            quickSettings.bindQuickSettings(this@StudioActivity)
            studioClose.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        }
        header.layoutParams = ViewGroup.LayoutParams(-1, -2)

        setContentView(ComposeView(this).apply {
            setContent { ViewTheme { Screen() } }
        })

        model.getStudio().observe(this) {
            if (it != null) {
                studio = it
                loaded = true
                val map = it.yearMedia ?: return@observe
                sections = map.map { (year, medias) ->
                    AdapterBridge(TitleAdapter("$year (${medias.size})")) to
                            AdapterBridge(MediaAdaptor(0, medias, this, true))
                }
            }
        }
        val live = Refresh.activity.getOrPut(this.hashCode()) { MutableLiveData(true) }
        live.observe(this) {
            if (it) {
                scope.launch {
                    if (studio != null)
                        withContext(Dispatchers.IO) { model.loadStudio(studio!!) }
                    live.postValue(false)
                }
            }
        }
    }

    @Composable
    private fun Screen() {
        val density = LocalDensity.current
        val screenWidth = resources.displayMetrics.run { widthPixels / density.density }
        Column(Modifier.fillMaxSize().padding(top = with(density) { statusBarHeight.toDp() })) {
            AndroidView(factory = { header }, modifier = Modifier.fillMaxWidth())
            if (!loaded) {
                AndroidView(
                    factory = { MaterialProgressBar(it) },
                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                )
            } else LazyVerticalGrid(
                columns = ViewGridCells((screenWidth / 124f).toInt()),
                contentPadding = PaddingValues(
                    top = 16.dp,
                    bottom = 64.dp + with(density) { navBarHeight.toDp() },
                ),
                modifier = Modifier.fillMaxSize(),
            ) {
                sections.forEachIndexed { index, (title, media) ->
                    adapterItems(title, key = { "title$index" }, span = { GridItemSpan(maxLineSpan) })
                    adapterItems(media, key = { "media$index-$it" })
                }
            }
        }
    }

    override fun onDestroy() {
        if (Refresh.activity.containsKey(this.hashCode())) {
            Refresh.activity.remove(this.hashCode())
        }
        super.onDestroy()
    }
}
