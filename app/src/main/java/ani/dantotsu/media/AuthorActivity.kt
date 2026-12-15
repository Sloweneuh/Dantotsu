package ani.dantotsu.media

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.math.MathUtils.clamp
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import ani.dantotsu.EmptyAdapter
import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.AnilistMutations
import ani.dantotsu.databinding.ActivityCharacterBinding
import ani.dantotsu.initActivity
import ani.dantotsu.loadImage
import ani.dantotsu.navBarHeight
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.others.ImageViewDialog
import ani.dantotsu.others.SpoilerPlugin
import ani.dantotsu.others.getSerialized
import ani.dantotsu.px
import ani.dantotsu.settings.bindQuickSettings
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.statusBarHeight
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.compose.AdapterBridge
import ani.dantotsu.ui.compose.adapterItems
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import com.google.android.material.appbar.AppBarLayout
import io.noties.markwon.Markwon
import io.noties.markwon.SoftBreakAddsNewLinePlugin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

class AuthorActivity : AppCompatActivity() {
    private lateinit var binding: ActivityCharacterBinding
    private lateinit var frame: PersonPageFrame
    private val scope = lifecycleScope
    private val model: OtherDetailsViewModel by viewModels()
    private lateinit var author: Author
    private var loaded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        ThemeManager(this).applyTheme()
        binding = ActivityCharacterBinding.inflate(layoutInflater)
        setContentView(binding.root)

        initActivity(this)
        if (PrefManager.getVal(PrefName.ImmersiveMode)) this.window.statusBarColor =
            ContextCompat.getColor(this, R.color.transparent)

        frame = PersonPageFrame(this, binding)
        binding.characterTitle.isSelected = true

        binding.quickSettings.bindQuickSettings(this)

        binding.characterClose.setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }

        author = intent.getSerialized("author") ?: return
        binding.characterTitle.text = author.name
        binding.characterCoverImage.loadImage(author.image)
        binding.characterCoverImage.setOnLongClickListener {
            ImageViewDialog.newInstance(
                this,
                author.name,
                author.image
            )
        }
        val link = "https://anilist.co/staff/${author.id}"
        binding.characterShare.setOnClickListener {
            val i = Intent(Intent.ACTION_SEND)
            i.type = "text/plain"
            i.putExtra(Intent.EXTRA_TEXT, link)
            startActivity(Intent.createChooser(i, author.name))
        }
        binding.characterShare.setOnLongClickListener {
            openLinkInBrowser(link)
            true
        }
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                author.isFav =
                    Anilist.query.isUserFav(AnilistMutations.FavType.STAFF, author.id)
            }
            withContext(Dispatchers.Main) {
                binding.characterFav.setImageResource(
                    if (author.isFav) R.drawable.ic_round_favorite_24 else R.drawable.ic_round_favorite_outline_24
                )
            }
        }
        binding.characterFav.setOnClickListener {
            scope.launch {
                lifecycleScope.launch {
                    if (Anilist.mutation.toggleFav(AnilistMutations.FavType.CHARACTER, author.id)) {
                        author.isFav = !author.isFav
                        binding.characterFav.setImageResource(
                            if (author.isFav) R.drawable.ic_round_favorite_24 else R.drawable.ic_round_favorite_outline_24
                        )
                    } else {
                        snackString(R.string.failed_toggle_favourite)
                    }
                }
            }
        }
        model.getAuthor().observe(this) {
            if (it != null) {
                author = it
                loaded = true
                frame.loaded = true
                val desc = createDesc(author)
                val markWon = Markwon.builder(this).usePlugin(SoftBreakAddsNewLinePlugin.create())
                    .usePlugin(SpoilerPlugin()).build()
                markWon.setMarkdown(binding.authorCharacterDesc, desc)
                val map = author.yearMedia
                frame.grid = if (map.isNullOrEmpty()) null else {
                    val sections = map.map { (year, medias) ->
                        AdapterBridge(TitleAdapter("$year (${medias.size})")) to
                                AdapterBridge(MediaAdaptor(0, medias, this, true))
                    }
                    val rows: LazyGridScope.() -> Unit = {
                        sections.forEachIndexed { index, (title, media) ->
                            adapterItems(title, key = { "title$index" }, span = { GridItemSpan(maxLineSpan) })
                            adapterItems(media, key = { "media$index-$it" })
                        }
                    }
                    rows
                }

                binding.authorCharactersRecycler.visibility = View.VISIBLE
                binding.AuthorCharactersText.visibility = View.VISIBLE
                binding.authorCharactersRecycler.adapter =
                    CharacterAdapter(author.character ?: arrayListOf())
                binding.authorCharactersRecycler.layoutManager =
                    LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
                if (author.character.isNullOrEmpty()) {
                    binding.authorCharactersRecycler.visibility = View.GONE
                    binding.AuthorCharactersText.visibility = View.GONE
                }
            }
        }
        val live = Refresh.activity.getOrPut(this.hashCode()) { MutableLiveData(true) }
        live.observe(this) {
            if (it) {
                scope.launch {
                    withContext(Dispatchers.IO) { model.loadAuthor(author) }
                    live.postValue(false)
                }
            }
        }
    }

    private fun createDesc(author: Author): String {
        val age = if (author.age != null) "${getString(R.string.age)} ${author.age}" else ""
        val yearsActive =
            if (author.yearsActive != null) "${getString(R.string.years_active)} ${author.yearsActive}" else ""
        val dob =
            if (author.dateOfBirth != null) "${getString(R.string.birthday)} ${author.dateOfBirth}" else ""
        val homeTown =
            if (author.homeTown != null) "${getString(R.string.hometown)} ${author.homeTown}" else ""
        val height =
            if (author.height != null) "${getString(R.string.height)} ${author.height}" else ""
        val dod =
            if (author.dateOfDeath != null) "${getString(R.string.date_of_death)} ${author.dateOfDeath}" else ""

        return "$age $yearsActive $dob $homeTown $height $dod"
    }


    override fun onDestroy() {
        if (Refresh.activity.containsKey(this.hashCode())) {
            Refresh.activity.remove(this.hashCode())
        }
        super.onDestroy()
    }
}
