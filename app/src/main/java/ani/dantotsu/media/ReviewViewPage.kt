package ani.dantotsu.media

import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import ani.dantotsu.R
import ani.dantotsu.databinding.ReviewViewHeaderBinding
import ani.dantotsu.databinding.ReviewViewVotesBinding
import ani.dantotsu.navBarHeight
import ani.dantotsu.settings.enableSettingsLongPress
import ani.dantotsu.statusBarHeight
import ani.dantotsu.ui.compose.ViewTheme
import ani.dantotsu.util.AniMarkdown
import ani.dantotsu.util.Logger

/**
 * One review read in full, shared by the AniList, MAL and Comick review pages: the author's row
 * with a back arrow, the review's text, then its votes. Set the views up, then call [show].
 */
class ReviewViewPage(private val activity: AppCompatActivity) {
    // Made here, not in composition, so each is set up once.
    private val headerLeaf = FrameLayout(activity)
    private val votesLeaf = FrameLayout(activity)
    val header = ReviewViewHeaderBinding.inflate(activity.layoutInflater, headerLeaf, true)
    val votes = ReviewViewVotesBinding.inflate(activity.layoutInflater, votesLeaf, true)
    val body = WebView(activity).apply {
        val pad = (16 * activity.resources.displayMetrics.density).toInt()
        setPadding(pad, pad, pad, pad)
        isNestedScrollingEnabled = true
        textAlignment = View.TEXT_ALIGNMENT_TEXT_START
    }

    init {
        try {
            header.closeButton.enableSettingsLongPress()
            header.closeButton.setOnClickListener { activity.finish() }
        } catch (e: Throwable) {
            Logger.log(e)
        }
    }

    /** Shows [markdown] in AniList's markup, links left inert. */
    fun loadBody(markdown: String) = with(body) {
        settings.loadWithOverviewMode = true
        settings.useWideViewPort = true
        setInitialScale(1)
        val transparent = ContextCompat.getColor(activity, android.R.color.transparent)
        val html = AniMarkdown.getFullAniHTML(markdown, ContextCompat.getColor(activity, R.color.bg_opp))
        loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
        setBackgroundColor(transparent)
        setLayerType(View.LAYER_TYPE_HARDWARE, null)
        webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                setBackgroundColor(transparent)
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?) = true
        }
    }

    /** Hides the votes, for reviews that can't be voted on here. */
    fun hideVotes() {
        votes.upvote.visibility = View.GONE
        votes.downvote.visibility = View.GONE
        votes.voteCount.visibility = View.GONE
        votes.voteText.visibility = View.GONE
    }

    fun show() {
        activity.setContentView(ComposeView(activity).apply {
            setContent {
                ViewTheme {
                    val density = LocalDensity.current
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        AndroidView(
                            { headerLeaf },
                            Modifier.fillMaxWidth().padding(top = with(density) { statusBarHeight.toDp() })
                        )
                        AndroidView({ body }, Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp).fillMaxWidth())
                        AndroidView(
                            { votesLeaf },
                            Modifier
                                .align(Alignment.CenterHorizontally)
                                .padding(top = 32.dp, bottom = 32.dp + with(density) { navBarHeight.toDp() })
                        )
                    }
                }
            }
        })
    }
}
