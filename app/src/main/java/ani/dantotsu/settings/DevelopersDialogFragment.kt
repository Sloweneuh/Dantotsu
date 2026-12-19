package ani.dantotsu.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.R
import ani.dantotsu.connections.github.Contributors
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.ui.compose.CoverImage
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.ViewTheme
import ani.dantotsu.ui.compose.cardViewColor
import ani.dantotsu.ui.compose.popIn
import ani.dantotsu.ui.compose.themeColor
import ani.dantotsu.ui.compose.verticalFadingEdges
import ani.dantotsu.ui.compose.viewText

class DevelopersDialogFragment : BottomSheetDialogFragment() {

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = ComposeView(inflater.context).apply {
        setBackgroundResource(R.drawable.bottom_sheet_background)
        setContent { ViewTheme { Sheet() } }
    }

    @Composable
    private fun Sheet() {
        val colors = LocalViewColors.current
        val developers = remember { Contributors().getContributors() }
        Column(Modifier.fillMaxWidth()) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 14.dp)
                    .size(32.dp, 4.dp)
                    .background(colors.primary, RoundedCornerShape(2.dp)),
            )
            BasicText(
                stringResource(R.string.devs),
                Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .wrapContentHeight(Alignment.Bottom),
                style = viewText(Fonts.poppins, 20.sp, colors.textPrimary)
                    .copy(fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
            )
            BasicText(
                stringResource(R.string.devs_disclaimer),
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .alpha(0.7f),
                style = viewText(Fonts.poppins, 12.sp, colors.textPrimary).copy(textAlign = TextAlign.Center),
            )
            val state = rememberLazyListState()
            LazyColumn(
                Modifier
                    .nestedScroll(rememberNestedScrollInteropConnection())
                    .verticalFadingEdges(state),
                state = state,
                contentPadding = PaddingValues(16.dp),
            ) {
                items(developers) { DeveloperCard(it) }
            }
        }
    }

    /** The old item_developer CardView: round avatar, then the name over the role, top-aligned. */
    @Composable
    private fun DeveloperCard(dev: Developer) {
        val colors = LocalViewColors.current
        val card = cardViewColor()
        Row(
            Modifier
                .popIn(dev.url)
                .padding(8.dp)
                .fillMaxWidth()
                .shadow(2.dp, RoundedCornerShape(16.dp), clip = false)
                .background(card, RoundedCornerShape(16.dp))
                .clickable(remember { MutableInteractionSource() }, null) { openLinkInBrowser(dev.url) }
                .padding(16.dp),
        ) {
            Box(
                Modifier
                    .size(64.dp)
                    .shadow(2.dp, RoundedCornerShape(32.dp), clip = false)
                    .background(card, RoundedCornerShape(32.dp)),
            ) {
                CoverImage(dev.pfp, null, Modifier.size(64.dp), corner = 32.dp, scale = ImageView.ScaleType.FIT_CENTER)
            }
            Column(Modifier.padding(start = 16.dp)) {
                BasicText(
                    dev.name,
                    style = viewText(Fonts.poppinsBold, 14.sp, themeColor(com.google.android.material.R.attr.colorSecondary)),
                )
                BasicText(
                    dev.role,
                    style = viewText(Fonts.poppinsSemiBold, 14.sp, colors.textPrimary),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
