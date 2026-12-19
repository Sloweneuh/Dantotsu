package ani.dantotsu.settings

import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ripple
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.currContext
import ani.dantotsu.initActivity
import ani.dantotsu.media.MediaPanes
import ani.dantotsu.others.CustomBottomDialog
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.ForwardArrow
import ani.dantotsu.ui.compose.popIn
import ani.dantotsu.ui.compose.themeColor
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.verticalFadingEdges
import ani.dantotsu.ui.compose.viewText
import io.noties.markwon.Markwon
import io.noties.markwon.SoftBreakAddsNewLinePlugin

class FAQActivity : AppCompatActivity() {
    private val faqs by lazy {
        listOf(

            Triple(
                R.drawable.ic_round_help_24,
                currContext()?.getString(R.string.question_1) ?: "",
                currContext()?.getString(R.string.answer_1) ?: ""
            ),
            Triple(
                R.drawable.ic_round_auto_awesome_24,
                currContext()?.getString(R.string.question_2) ?: "",
                currContext()?.getString(R.string.answer_2) ?: ""
            ),
            Triple(
                R.drawable.ic_round_auto_awesome_24,
                currContext()?.getString(R.string.question_17) ?: "",
                currContext()?.getString(R.string.answer_17) ?: ""
            ),
            Triple(
                R.drawable.ic_round_download_24,
                currContext()?.getString(R.string.question_3) ?: "",
                currContext()?.getString(R.string.answer_3) ?: ""
            ),
            Triple(
                R.drawable.ic_round_help_24,
                currContext()?.getString(R.string.question_16) ?: "",
                currContext()?.getString(R.string.answer_16) ?: ""
            ),
            Triple(
                R.drawable.ic_round_dns_24,
                currContext()?.getString(R.string.question_4) ?: "",
                currContext()?.getString(R.string.answer_4) ?: ""
            ),
            Triple(
                R.drawable.ic_round_screen_lock_portrait_24,
                currContext()?.getString(R.string.question_5) ?: "",
                currContext()?.getString(R.string.answer_5) ?: ""
            ),
            Triple(
                R.drawable.ic_anilist,
                currContext()?.getString(R.string.question_18) ?: "",
                currContext()?.getString(R.string.answer_18) ?: ""
            ),
            Triple(
                R.drawable.ic_anilist,
                currContext()?.getString(R.string.question_6) ?: "",
                currContext()?.getString(R.string.answer_6) ?: ""
            ),
            Triple(
                R.drawable.ic_round_movie_filter_24,
                currContext()?.getString(R.string.question_7) ?: "",
                currContext()?.getString(R.string.answer_7) ?: ""
            ),
            Triple(
                R.drawable.ic_magnet,
                currContext()?.getString(R.string.question_19) ?: "",
                currContext()?.getString(R.string.answer_19) ?: ""
            ),
            Triple(
                R.drawable.ic_round_lock_open_outline_24,
                currContext()?.getString(R.string.question_9) ?: "",
                currContext()?.getString(R.string.answer_9) ?: ""
            ),
            Triple(
                R.drawable.ic_round_smart_button_24,
                currContext()?.getString(R.string.question_10) ?: "",
                currContext()?.getString(R.string.answer_10) ?: ""
            ),
            Triple(
                R.drawable.ic_round_smart_button_24,
                currContext()?.getString(R.string.question_11) ?: "",
                currContext()?.getString(R.string.answer_11) ?: ""
            ),
            Triple(
                R.drawable.ic_round_info_24,
                currContext()?.getString(R.string.question_12) ?: "",
                currContext()?.getString(R.string.answer_12) ?: ""
            ),
            Triple(
                R.drawable.ic_round_help_24,
                currContext()?.getString(R.string.question_13) ?: "",
                currContext()?.getString(R.string.answer_13) ?: ""
            ),
            Triple(
                R.drawable.ic_round_art_track_outline_24,
                currContext()?.getString(R.string.question_14) ?: "",
                currContext()?.getString(R.string.answer_14) ?: ""
            ),
            Triple(
                R.drawable.ic_round_video_settings_24,
                currContext()?.getString(R.string.question_15) ?: "",
                currContext()?.getString(R.string.answer_15) ?: ""
            )
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        setPageContent { FaqPage() }
    }

    /**
     * The settings pages' header, fixed, over the questions, which scroll under it with faded
     * edges; held to 840dp in a wide window. A question opens its answer in a sheet.
     */
    @Composable
    private fun FaqPage() {
        val capped = if (MediaPanes.isTwoPane(LocalConfiguration.current)) Modifier.widthIn(max = 840.dp) else Modifier
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(capped.fillMaxWidth()) {
                Box(Modifier.padding(start = 16.dp, top = 32.dp)) {
                    HeaderButton(R.drawable.ic_round_arrow_back_ios_new_24, stringResource(R.string.back)) {
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = ViewCenter) {
                    Text(
                        stringResource(R.string.faq),
                        style = viewText(Fonts.poppinsBold, 28.sp, LocalViewColors.current.textPrimary),
                        modifier = Modifier.weight(1f).padding(vertical = 32.dp),
                    )
                    PageIcon(
                        this@FAQActivity, R.drawable.ic_round_quiz_outline_24,
                        Modifier.padding(horizontal = 24.dp).size(48.dp),
                    )
                }
            }
            val list = rememberLazyListState()
            LazyColumn(
                capped.fillMaxWidth().weight(1f).verticalFadingEdges(list),
                state = list,
                contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 64.dp),
            ) {
                items(faqs) { faq -> Question(faq) }
            }
        }
    }

    /**
     * A question, as its old Button drew it: the icon 32dp in, the question 16dp after, the ui_bg
     * arrow at the end (its ripple the only press feedback, as the Button had no other).
     */
    @Composable
    private fun Question(faq: Triple<Int, String, String>) {
        val colors = LocalViewColors.current
        val context = LocalContext.current
        // The Button's colorSecondary tint never took: its ui_bg came out in the accent.
        val accent = colors.primary
        val interaction = remember { MutableInteractionSource() }
        Box(
            Modifier
                .popIn(faq.second)
                .fillMaxWidth()
                .height(64.dp)
                .clickable(interaction, null) { showAnswer(context, faq) },
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 22.dp)
                    .width(48.dp)
                    .fillMaxHeight()
                    .indication(interaction, ripple(bounded = false, radius = 20.dp, color = accent)),
            )
            ForwardArrow(accent, Modifier.align(Alignment.CenterEnd).padding(end = 32.dp))
            Row(
                Modifier
                    .fillMaxSize()
                    .padding(start = 32.dp, end = 64.dp),
                verticalAlignment = ViewCenter,
            ) {
                Image(
                    painterResource(faq.first),
                    null,
                    Modifier.size(24.dp),
                    colorFilter = ColorFilter.tint(themeColor(androidx.appcompat.R.attr.colorControlNormal)),
                )
                Text(
                    faq.second,
                    style = viewText(Fonts.poppinsBold, 14.sp, colors.onBackground, letterSpacing = 0.1.sp),
                    modifier = Modifier.padding(start = 16.dp),
                )
            }
        }
    }

    private fun showAnswer(context: android.content.Context, faq: Triple<Int, String, String>) {
        CustomBottomDialog.newInstance().apply {
            setTitleText(faq.second)
            addView(
                TextView(context).apply {
                    val markWon = Markwon.builder(context)
                        .usePlugin(SoftBreakAddsNewLinePlugin.create()).build()
                    markWon.setMarkdown(this, faq.third)
                }
            )
        }.show(supportFragmentManager, "dialog")
    }
}
