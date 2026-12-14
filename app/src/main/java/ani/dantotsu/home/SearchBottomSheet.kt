package ani.dantotsu.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.R
import ani.dantotsu.isOnline
import ani.dantotsu.settings.quicktiles.SearchTiles
import ani.dantotsu.settings.quicktiles.TilePanel
import ani.dantotsu.settings.quicktiles.TilePanelState
import ani.dantotsu.settings.quicktiles.tileHostOf
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.ViewTheme
import ani.dantotsu.ui.compose.viewText

/**
 * Where to search. The same tile panel the quick-settings sheet uses, over [SearchTiles] — the
 * fixed column of buttons was the same nine for everyone, most of them never touched.
 */
class SearchBottomSheet : BottomSheetDialogFragment() {
    companion object {
        private const val ARG_QUERY = "query"
        private const val ARG_FROM_SHORTCUT = "fromShortcut"

        /** After this many looks the pin tip has done its job and stops appearing. */
        private const val PIN_HINT_LIMIT = 3

        fun newInstance(query: String? = null, fromShortcut: Boolean = false): SearchBottomSheet =
            SearchBottomSheet().apply {
                arguments = Bundle().apply {
                    putString(ARG_QUERY, query)
                    putBoolean(ARG_FROM_SHORTCUT, fromShortcut)
                }
            }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        // Read by whichever tile is tapped; see SearchTiles.pendingQuery.
        SearchTiles.pendingQuery = arguments?.getString(ARG_QUERY)

        // Opened from the launcher's Search shortcut: point out the long-press-to-pin gesture the
        // per-type shortcuts depend on, which nothing else on the sheet advertises. Shown a handful
        // of times, then never again.
        var pinHint = false
        if (savedInstanceState == null && arguments?.getBoolean(ARG_FROM_SHORTCUT) == true) {
            val shown = PrefManager.getVal<Int>(PrefName.SearchPinHintShown)
            if (shown < PIN_HINT_LIMIT) {
                pinHint = true
                PrefManager.setVal(PrefName.SearchPinHintShown, shown + 1)
            }
        }

        val offline = !isOnline(requireContext()) ||
                PrefManager.getVal<Boolean>(PrefName.OfflineMode)
        val panel = TilePanelState(SearchTiles, tileHostOf(requireActivity()) { dismiss() }, offline)
        return ComposeView(requireContext()).apply {
            setBackgroundResource(R.drawable.bottom_sheet_background)
            setContent {
                ViewTheme {
                    val colors = LocalViewColors.current
                    val scroll = rememberScrollState()
                    Column(
                        Modifier
                            .nestedScroll(rememberNestedScrollInteropConnection())
                            .verticalScroll(scroll)
                            .padding(top = 16.dp)
                    ) {
                        Text(
                            stringResource(R.string.search),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp),
                            style = viewText(Fonts.poppinsBold, 17.sp, colors.textPrimary),
                            textAlign = TextAlign.Center,
                        )
                        if (pinHint) {
                            Text(
                                stringResource(R.string.shortcut_search_pin_hint),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .alpha(0.7f)
                                    .padding(start = 24.dp, end = 24.dp, bottom = 10.dp),
                                style = viewText(Fonts.poppins, 12.sp, colors.textPrimary),
                                textAlign = TextAlign.Center,
                            )
                        }
                        TilePanel(panel, footerText = null, scroll = scroll)
                    }
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        SearchTiles.pendingQuery = null
    }
}
