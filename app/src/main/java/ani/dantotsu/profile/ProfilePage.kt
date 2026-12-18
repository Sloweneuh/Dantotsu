package ani.dantotsu.profile

import android.annotation.SuppressLint
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LiveData
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.ProfileViewModel
import ani.dantotsu.connections.anilist.api.Query
import ani.dantotsu.media.Author
import ani.dantotsu.media.AuthorAdapter
import ani.dantotsu.media.Character
import ani.dantotsu.media.CharacterAdapter
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaAdaptor
import ani.dantotsu.media.MediaPanes
import ani.dantotsu.openOrCopyAnilistLink
import ani.dantotsu.ui.compose.AdapterBridge
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.SlideFrom
import ani.dantotsu.ui.compose.Spinner
import ani.dantotsu.ui.compose.ViewCenterAlignment
import ani.dantotsu.ui.compose.adapterItems
import ani.dantotsu.ui.compose.horizontalFadingEdges
import ani.dantotsu.ui.compose.rememberLayoutEntrance
import ani.dantotsu.ui.compose.slideIn
import ani.dantotsu.ui.compose.viewText
import ani.dantotsu.util.AniMarkdown.Companion.getFullAniHTML
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** A profile's Profile tab: the user's numbers, bio and favourites. */
class ProfilePage(
    private val activity: ProfileActivity,
    private val user: Query.UserProfile,
) {
    private val model = ViewModelProvider(activity)[ProfileViewModel::class.java]
    private val characters = CharacterAdapter(
        ArrayList(user.favourites?.characters?.nodes.orEmpty().map { Character(it.id, it.name.full, it.image.large, it.image.large, "", true) })
    )
    private val staff = AuthorAdapter(
        ArrayList(user.favourites?.staff?.nodes.orEmpty().map { Author(it.id, it.name.full, it.image.large, "") })
    )

    /** The bio, made once so switching tabs doesn't load it again. */
    @SuppressLint("SetJavaScriptEnabled")
    private val bio: WebView? = user.about?.let { about ->
        WebView(activity).apply {
            val padding = (16 * resources.displayMetrics.density).toInt()
            setPadding(padding, padding, padding, padding)
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            setInitialScale(1)
            loadDataWithBaseURL(
                null,
                getFullAniHTML(about, ContextCompat.getColor(activity, R.color.bg_opp)),
                "text/html; charset=utf-8",
                "UTF-8",
                null,
            )
            setBackgroundColor(ContextCompat.getColor(activity, android.R.color.transparent))
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    setBackgroundColor(ContextCompat.getColor(activity, android.R.color.transparent))
                }

                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    openOrCopyAnilistLink(request?.url.toString())
                    return true
                }
            }
        }
    }

    init {
        activity.lifecycleScope.launch(Dispatchers.IO) {
            model.setData(user.id)
        }
    }

    /** The tab came into view. */
    fun onShown() {}

    @Composable
    fun Content(modifier: Modifier = Modifier) {
        val bottom = with(LocalDensity.current) { activity.pageBottomPadding().toDp() }
        // A wide window's label-to-value rows would sit a screen apart; the cover rows use the width.
        // Kept at the start edge, in line with the section titles below.
        val capped = if (MediaPanes.isTwoPane(LocalConfiguration.current)) Modifier.widthIn(max = 840.dp) else Modifier
        Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = bottom)) {
            Column(capped.fillMaxWidth()) {
                Title(R.string.stats, top = 8.dp)
                Column(Modifier.padding(horizontal = 32.dp, vertical = 16.dp)) {
                    val anime = user.statistics.anime
                    val manga = user.statistics.manga
                    StatRow(R.string.episodes_watched, anime.episodesWatched.toString())
                    StatRow(R.string.days_watched, (anime.minutesWatched / (24 * 60)).toString())
                    StatRow(R.string.anime_mean_score, anime.meanScore.toString())
                    StatRow(R.string.chapters_read, manga.chaptersRead.toString())
                    StatRow(R.string.volume_read, manga.volumesRead.toString())
                    StatRow(R.string.manga_mean_score, manga.meanScore.toString())
                }
            }
            if (bio != null) Column(capped.fillMaxWidth()) {
                Title(R.string.about_me, top = 8.dp)
                AndroidView({ bio }, Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp).fillMaxWidth())
            }
            MediaFavourites(R.string.fav_anime, model.getAnimeFav())
            MediaFavourites(R.string.fav_manga, model.getMangaFav())
            if (characters.itemCount > 0) PeopleRow(R.string.fav_character, remember { AdapterBridge(characters) })
            if (staff.itemCount > 0) PeopleRow(R.string.fav_staff, remember { AdapterBridge(staff) })
        }
    }

    /** A section title: poppins bold 18sp, padded 8dp, 8dp in from the start. */
    @Composable
    private fun Title(label: Int, top: Dp = 0.dp, modifier: Modifier = Modifier) {
        Text(
            activity.getString(label),
            style = viewText(Fonts.poppinsBold, 18.sp, LocalViewColors.current.textPrimary),
            modifier = modifier.padding(start = 8.dp, top = top, end = 32.dp).padding(8.dp),
        )
    }

    /** A 24dp table row: the label dimmed, the number at the end. */
    @Composable
    private fun StatRow(label: Int, value: String) {
        val color = LocalViewColors.current.textPrimary
        Row(Modifier.fillMaxWidth().height(24.dp)) {
            Text(
                activity.getString(label),
                // The theme's Poppins in textStyle bold: a synthetic bold of the regular face.
                style = viewText(Fonts.poppins, 14.sp, color).copy(fontWeight = FontWeight.Bold),
                modifier = Modifier.alpha(0.58f),
            )
            Text(
                value,
                style = viewText(Fonts.poppinsBold, 14.sp, color).copy(textAlign = TextAlign.End),
                modifier = Modifier.weight(1f),
            )
        }
    }

    /**
     * Favourite anime or manga: a spinner until they load, then the title sliding up over the
     * covers sliding in; nothing at all when there are none.
     */
    @Composable
    private fun MediaFavourites(label: Int, favourites: LiveData<ArrayList<Media>>) {
        val list by favourites.observeAsState()
        val shown = list
        if (shown != null && shown.isEmpty()) return
        Column(Modifier.fillMaxWidth()) {
            Title(
                label,
                modifier = if (shown == null) Modifier.alpha(0f) else Modifier.slideIn(SlideFrom.BOTTOM),
            )
            if (shown == null) {
                Box(Modifier.fillMaxWidth().padding(90.dp), contentAlignment = ViewCenterAlignment) { Spinner() }
            } else {
                val bridge = remember(shown) { AdapterBridge(MediaAdaptor(0, shown, activity, fav = true)) }
                CoverRow(bridge)
            }
        }
    }

    @Composable
    private fun PeopleRow(label: Int, bridge: AdapterBridge<*>) {
        Column(Modifier.fillMaxWidth()) {
            Title(label, top = 8.dp)
            CoverRow(bridge)
        }
    }

    /** A horizontal row of [bridge]'s cards, 20dp in at each end, fading at its edges. */
    @Composable
    private fun CoverRow(bridge: AdapterBridge<*>) {
        val state = rememberLazyListState()
        val entrance = rememberLayoutEntrance()
        LazyRow(
            state = state,
            contentPadding = PaddingValues(horizontal = 20.dp),
            modifier = Modifier.fillMaxWidth().horizontalFadingEdges(state),
        ) {
            adapterItems(bridge, itemModifier = { Modifier.slideIn(entrance = entrance, index = it) })
        }
    }
}
