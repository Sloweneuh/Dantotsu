package ani.dantotsu.media

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.Window
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.connections.anilist.AniMangaSearchResults
import ani.dantotsu.databinding.ActivityListBinding
import ani.dantotsu.media.user.ListPage
import ani.dantotsu.media.user.UserListFrame
import ani.dantotsu.media.user.UserListTab
import ani.dantotsu.getThemeColor
import ani.dantotsu.hideSystemBarsExtendView
import ani.dantotsu.settings.enableSettingsLongPress
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.themes.ThemeManager
import com.google.android.material.chip.Chip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CalendarActivity : AppCompatActivity(), AniMangaFilterHost {
    private lateinit var binding: ActivityListBinding
    private lateinit var frame: UserListFrame
    private val scope = lifecycleScope
    private var selectedTabIdx = 1
    private val model: OtherDetailsViewModel by viewModels()

    override val aniMangaResult: AniMangaSearchResults = AniMangaSearchResults(
        type = "ANIME",
        // Matches SearchActivity's own default: adult content isn't force-included just
        // because the account allows it, only when the user explicitly opts in below.
        isAdult = false,
        results = mutableListOf(),
        hasNextPage = false,
    )
    override val updateChips: () -> Unit = { updateFilterChips() }
    // Status/season/year-range don't meaningfully apply to an airing-right-now feed, and
    // hiding them means calendar presets aren't shaped like real anime-search presets —
    // keep them in their own bucket instead of mixing with search's saved filters.
    override val presetsType = "CALENDAR"
    override val supportsStatusSeasonYear = false

    override fun search() {
        scope.launch { model.loadCalendar(aniMangaResult) }
    }

    override fun onDestroy() {
        // Refresh.activity holds an entry per open screen; without this every visit leaves one.
        Refresh.activity.remove(this.hashCode())
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        ThemeManager(this).applyTheme()
        binding = ActivityListBinding.inflate(layoutInflater)

        val primaryColor = getThemeColor(com.google.android.material.R.attr.colorSurface)
        val primaryTextColor = getThemeColor(androidx.appcompat.R.attr.colorPrimary)

        window.statusBarColor = primaryColor
        window.navigationBarColor = primaryColor
        binding.listAppBar.setBackgroundColor(primaryColor)
        binding.listTitle.setTextColor(primaryTextColor)
        if (!(PrefManager.getVal(PrefName.ImmersiveMode) as Boolean)) {
            this.window.statusBarColor =
                ContextCompat.getColor(this, R.color.nav_bg_inv)
        } else {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            hideSystemBarsExtendView()
        }
        // Live insets rather than fitsSystemWindows (unreliable once WindowCompat.setDecorFitsSystemWindows
        // has been set false anywhere in this process, which every other activity's initActivity() does)
        // or the app's statusBarHeight global (this activity never calls initActivity(), and the global
        // is 0 on a genuine cold start regardless — a widget's header tap can now launch this directly).
        frame = UserListFrame(this, binding)
        ViewCompat.setOnApplyWindowInsetsListener(frame.view) { _, insets ->
            // displayCutout as well as systemBars: immersive mode hides the status bar, so systemBars
            // reports a zero top inset there and content would sit under the camera cutout. Taking both
            // gives the status bar's inset in normal mode and the cutout's in immersive, with no branch.
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            binding.settingsContainer.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                topMargin = bars.top
            }
            frame.bottomInset = bars.bottom
            insets
        }

        binding.listBack.enableSettingsLongPress()
        binding.listBack.setOnClickListener { onBackPressedDispatcher.onBackPressed() }

        binding.listTitle.setText(R.string.release_calendar)
        binding.listSort.visibility = View.GONE
        binding.random.visibility = View.GONE
        binding.search.visibility = View.GONE
        // Superseded by the "On list" tri-state filter in the filter sheet.
        binding.listed.visibility = View.GONE

        binding.filter.setOnClickListener {
            SearchFilterBottomDialog.newInstance().show(supportFragmentManager, "calendar_filter")
        }
        updateFilterChips()

        frame.onSettled = { selectedTabIdx = it }

        model.getCalendar().observe(this) {
            if (it != null) {
                binding.listProgressBar.visibility = View.GONE
                val keys = it.keys.toList()
                val values = it.values.toList()
                // Pages read their day's list from the view model, so a new set replaces them all.
                frame.clear()
                frame.setTabs(keys.indices.map { position ->
                    UserListTab("CAL:$position", "${keys[position]} (${values[position].size})") {
                        ListPage(this, position, true, null)
                    }
                }, selectedTabIdx)
            }
        }

        val live = Refresh.activity.getOrPut(this.hashCode()) { MutableLiveData(true) }
        live.observe(this) {
            if (it) {
                scope.launch {
                    withContext(Dispatchers.IO) { model.loadCalendar(aniMangaResult) }
                    live.postValue(false)
                }
            }
        }
    }

    private fun updateFilterChips() {
        binding.genreChipsGroup.removeAllViews()
        val chips = aniMangaResult.toChipList()
        if (chips.isEmpty()) {
            binding.genreChipsScrollView.visibility = View.GONE
            return
        }
        binding.genreChipsScrollView.visibility = View.VISIBLE
        chips.forEach { chip ->
            val chipView = Chip(this)
            chipView.text = chip.text.replace("_", " ")
            chipView.isCloseIconVisible = true
            chipView.chipBackgroundColor = ContextCompat.getColorStateList(this, R.color.chip_background_color)
            chipView.chipStrokeColor = ColorStateList.valueOf(
                getThemeColor(com.google.android.material.R.attr.colorPrimaryContainer)
            )
            chipView.setTextAppearance(R.style.Suffix)
            chipView.textSize = 14f
            val remove = {
                aniMangaResult.removeChip(chip)
                updateFilterChips()
                search()
            }
            chipView.setOnClickListener { remove() }
            chipView.setOnCloseIconClickListener { remove() }
            binding.genreChipsGroup.addView(chipView)
        }
    }
}
