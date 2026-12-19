package ani.dantotsu.media

import android.content.Context
import android.view.ViewGroup
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.viewText

/** A single heading row: bold, centred, 32dp clear of everything round it. */
class TitleAdapter(private val text: String) :
    RecyclerView.Adapter<TitleAdapter.TitleViewHolder>() {

    class TitleViewHolder(context: Context) : ComposeCardHolder(context, ViewGroup.LayoutParams.MATCH_PARENT) {
        fun show(text: String) = setRow {
            BasicText(
                text,
                Modifier
                    .fillMaxWidth()
                    .padding(32.dp),
                style = viewText(Fonts.poppinsBold, 20.sp, LocalViewColors.current.textPrimary)
                    .copy(textAlign = TextAlign.Center),
            )
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = TitleViewHolder(parent.context)

    override fun onBindViewHolder(holder: TitleViewHolder, position: Int) = holder.show(text)

    override fun getItemCount(): Int = 1
}
