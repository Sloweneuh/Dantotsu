package ani.dantotsu.others

import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import ani.dantotsu.ui.compose.ViewTextCenterAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.R
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.ViewTheme
import ani.dantotsu.ui.compose.themeColor
import ani.dantotsu.ui.compose.viewText

/**
 * A titled sheet over whatever is added to it, Views ([addView]) or Compose ([addContent]), in
 * the order added, then up to two outlined buttons. The whole sheet scrolls when it runs long.
 */
open class CustomBottomDialog : BottomSheetDialogFragment() {
    private val entries = mutableListOf<Any>()

    fun addView(view: View) {
        entries.add(view)
    }

    fun addContent(content: @Composable () -> Unit) {
        entries.add(content)
    }

    var title: String? = null
    fun setTitleText(string: String) {
        title = string
    }

    private var negativeText: String? = null
    private var negativeCallback: (() -> Unit)? = null
    fun setNegativeButton(text: String, callback: (() -> Unit)) {
        negativeText = text
        negativeCallback = callback
    }

    private var positiveText: String? = null
    private var positiveCallback: (() -> Unit)? = null
    fun setPositiveButton(text: String, callback: (() -> Unit)) {
        positiveText = text
        positiveCallback = callback
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        dialog?.window?.statusBarColor = Color.TRANSPARENT
        return ComposeView(inflater.context).apply {
            setBackgroundResource(R.drawable.bottom_sheet_background)
            setContent { ViewTheme { Sheet() } }
        }
    }

    @Suppress("UNCHECKED_CAST")
    @Composable
    private fun Sheet() {
        val colors = LocalViewColors.current
        Column(
            Modifier
                .fillMaxWidth()
                .nestedScroll(rememberNestedScrollInteropConnection())
                .verticalScroll(rememberScrollState())
        ) {
            BasicText(
                title.orEmpty(),
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                style = viewText(Fonts.poppinsSemiBold, 20.sp, colors.textPrimary).copy(textAlign = TextAlign.Center),
            )
            Divider()
            Column(Modifier.padding(horizontal = 32.dp)) {
                entries.forEach { entry ->
                    when (entry) {
                        // In a LinearLayout of its own, so its layout params (margins) still count.
                        is View -> AndroidView(
                            factory = { context ->
                                (entry.parent as? ViewGroup)?.removeView(entry)
                                LinearLayout(context).apply {
                                    orientation = LinearLayout.VERTICAL
                                    addView(entry)
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )

                        else -> (entry as @Composable () -> Unit)()
                    }
                }
            }
            Divider()
            // Its 8dp margins stay with no buttons, as the old row's did.
            Row(Modifier.fillMaxWidth().padding(8.dp)) {
                negativeText?.let { SheetButton(it) { negativeCallback?.invoke() } }
                positiveText?.let { SheetButton(it) { positiveCallback?.invoke() } }
            }
        }
    }

    /** A 1dp line of the theme's ?android:listDivider. */
    @Composable
    private fun Divider() {
        val context = LocalContext.current
        val divider = remember(context) {
            context.obtainStyledAttributes(intArrayOf(android.R.attr.listDivider)).run { getDrawable(0).also { recycle() } }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .drawBehind {
                    divider?.run {
                        setBounds(0, 0, size.width.toInt(), size.height.toInt())
                        draw(drawContext.canvas.nativeCanvas)
                    }
                }
        )
    }

    /** The old outlined Button: 56dp, 16dp corners, a colorPrimaryContainer edge, 16sp bold label. */
    @Composable
    private fun RowScope.SheetButton(text: String, onClick: () -> Unit) {
        val shape = RoundedCornerShape(16.dp)
        Box(
            Modifier
                .weight(1f)
                .padding(8.dp)
                .height(56.dp)
                .clip(shape)
                .border(1.dp, themeColor(com.google.android.material.R.attr.colorPrimaryContainer), shape)
                .clickable(onClick = onClick)
                .padding(8.dp),
            contentAlignment = ViewTextCenterAlignment,
        ) {
            // Full width and centred by the paragraph, so the label sits at the fractional offset
            // a TextView's gravity puts it at.
            BasicText(
                text,
                Modifier.fillMaxWidth(),
                style = viewText(
                    Fonts.poppinsBold, 16.sp, LocalViewColors.current.primary,
                    letterSpacing = 0.00714286.em,
                ).copy(textAlign = TextAlign.Center),
                maxLines = 1,
            )
        }
    }

    companion object {
        fun newInstance() = CustomBottomDialog()
    }
}
