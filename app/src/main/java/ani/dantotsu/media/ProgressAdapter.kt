package ani.dantotsu.media

import android.content.Context
import android.view.ViewGroup
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.lifecycle.MutableLiveData
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.currContext
import ani.dantotsu.snackString
import ani.dantotsu.ui.compose.Spinner
import ani.dantotsu.ui.compose.ViewCenterAlignment
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** The spinner at the end of a paged list, shown while there is a next page to load. */
class ProgressAdapter(searched: Boolean) :
    RecyclerView.Adapter<ProgressAdapter.ProgressViewHolder>() {
    val ready = MutableLiveData(searched)

    /** Whether the spinner shows; hidden, the row takes no room. */
    var visible by mutableStateOf(false)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = ProgressViewHolder(parent.context)

    override fun onBindViewHolder(holder: ProgressViewHolder, position: Int) {
        holder.show()
        if (ready.value == false) {
            ready.postValue(true)
        }
    }

    override fun getItemCount(): Int = 1

    inner class ProgressViewHolder(context: Context) : ComposeCardHolder(context, ViewGroup.LayoutParams.MATCH_PARENT) {
        fun show() = setRow {
            if (!visible) return@setRow
            // A double tap nudges it along, 100px each time, as the impatient deserve.
            val shift = remember { Animatable(0f) }
            val scope = rememberCoroutineScope()
            Box(Modifier.fillMaxWidth()) {
                Spinner(
                    Modifier
                        .align(ViewCenterAlignment)
                        .offset { IntOffset(shift.value.roundToInt(), 0) }
                        .pointerInput(Unit) {
                            detectTapGestures(onDoubleTap = {
                                snackString(currContext()?.getString(R.string.cant_wait))
                                scope.launch { shift.animateTo(shift.value + 100f, tween(300)) }
                            })
                        }
                )
            }
        }
    }
}
