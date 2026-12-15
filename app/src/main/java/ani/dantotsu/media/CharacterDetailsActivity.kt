package ani.dantotsu.media

import ani.dantotsu.blurImage
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.math.MathUtils.clamp
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.GridLayoutManager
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
import com.google.android.material.appbar.AppBarLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

class CharacterDetailsActivity : AppCompatActivity() {
    private lateinit var binding: ActivityCharacterBinding
    private lateinit var frame: PersonPageFrame
    private val scope = lifecycleScope
    private val model: OtherDetailsViewModel by viewModels()
    private lateinit var character: Character
    private var loaded = false

    override fun onDestroy() {
        // Refresh.activity holds an entry per open screen; without this every visit leaves one.
        Refresh.activity.remove(this.hashCode())
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        ThemeManager(this).applyTheme()
        binding = ActivityCharacterBinding.inflate(layoutInflater)
        setContentView(binding.root)

        initActivity(this)
        if (PrefManager.getVal(PrefName.ImmersiveMode)) this.window.statusBarColor =
            ContextCompat.getColor(this, R.color.transparent)

        val banner =
            if (PrefManager.getVal(PrefName.BannerAnimations)) binding.characterBanner else binding.characterBannerNoKen
        frame = PersonPageFrame(this, binding)
        binding.characterTitle.isSelected = true
        binding.quickSettings.bindQuickSettings(this)

        binding.characterClose.setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }

        binding.authorCharactersRecycler.isVisible = false
        binding.AuthorCharactersText.isVisible = false
        binding.authorCharacterDesc.isVisible = false

        character = intent.getSerialized("character") ?: return
        binding.characterTitle.text = character.name
        blurImage(banner, character.banner)
        binding.characterCoverImage.loadImage(character.image)
        binding.characterCoverImage.setOnLongClickListener {
            ImageViewDialog.newInstance(
                this,
                character.name,
                character.image
            )
        }
        val link = "https://anilist.co/character/${character.id}"
        binding.characterShare.setOnClickListener {
            val i = Intent(Intent.ACTION_SEND)
            i.type = "text/plain"
            i.putExtra(Intent.EXTRA_TEXT, link)
            startActivity(Intent.createChooser(i, character.name))
        }
        binding.characterShare.setOnLongClickListener {
            openLinkInBrowser(link)
            true
        }
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                character.isFav =
                    Anilist.query.isUserFav(AnilistMutations.FavType.CHARACTER, character.id)
            }
            withContext(Dispatchers.Main) {
                binding.characterFav.setImageResource(
                    if (character.isFav) R.drawable.ic_round_favorite_24 else R.drawable.ic_round_favorite_outline_24
                )
            }
        }
        binding.characterFav.setOnClickListener {
            lifecycleScope.launch {
                if (Anilist.mutation.toggleFav(AnilistMutations.FavType.CHARACTER, character.id)) {
                    character.isFav = !character.isFav
                    binding.characterFav.setImageResource(
                        if (character.isFav) R.drawable.ic_round_favorite_24 else R.drawable.ic_round_favorite_outline_24
                    )
                } else {
                    snackString(R.string.failed_toggle_favourite)
                }
            }
        }
        model.getCharacter().observe(this) {
            if (it != null && !loaded) {
                character = it
                loaded = true
                frame.loaded = true

                val roles = character.roles
                if (roles != null) {
                    val details = AdapterBridge(CharacterDetailsAdapter(character, this))
                    val media = AdapterBridge(MediaAdaptor(0, roles, this, matchParent = true))
                    frame.grid = {
                        adapterItems(details, key = { "details" }, span = { GridItemSpan(maxLineSpan) })
                        adapterItems(media, key = { "media$it" })
                    }
                }
            }
        }

        val live = Refresh.activity.getOrPut(this.hashCode()) { MutableLiveData(true) }
        live.observe(this) {
            scope.launch(Dispatchers.IO) {
                model.loadCharacter(character)
            }
        }
    }

}
