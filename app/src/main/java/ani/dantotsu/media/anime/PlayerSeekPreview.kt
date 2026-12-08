package ani.dantotsu.media.anime

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import androidx.core.content.res.ResourcesCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.ui.TimeBar
import ani.dantotsu.R
import ani.dantotsu.parsers.SeekThumbnails
import ani.dantotsu.parsers.Video
import ani.dantotsu.parsers.VideoExtractor
import ani.dantotsu.util.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Formatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The frame preview above the seek bar while it's dragged, for sources that supply seek
 * thumbnails (ext lib 17's getVideoThumbnails). Nothing shows for any other video.
 */
@UnstableApi
class PlayerSeekPreview(
    private val activity: AppCompatActivity,
    /** The controller's root, which the preview card is added to. */
    private val root: FrameLayout,
    private val timeBar: View,
    private val durationMs: () -> Long,
) : TimeBar.OnScrubListener {

    private var thumbnails: SeekThumbnails? = null
    private var loadJob: Job? = null
    private var frameJob: Job? = null
    private var scrubbing = false
    private var lastPosition = 0L

    private val density = activity.resources.displayMetrics.density
    private fun dp(value: Int) = (value * density).roundToInt()

    private val image = ImageView(activity).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        setBackgroundColor(Color.BLACK)
    }
    private val time = TextView(activity).apply {
        setTextColor(Color.WHITE)
        textSize = 13f
        gravity = Gravity.CENTER
        typeface = ResourcesCompat.getFont(activity, R.font.poppins_bold) ?: Typeface.DEFAULT_BOLD
        setPadding(0, dp(2), 0, dp(4))
    }
    private val card = CardView(activity).apply {
        radius = dp(8).toFloat()
        cardElevation = 0f
        setCardBackgroundColor(Color.parseColor("#C8000000"))
        visibility = View.GONE
        addView(LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            addView(image, LinearLayout.LayoutParams(PREVIEW_WIDTH_DP.let(::dp), dp(90)))
            addView(time, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        })
    }

    private val timeBuilder = StringBuilder()
    private val timeFormatter = Formatter(timeBuilder, Locale.getDefault())

    init {
        root.addView(
            card,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        (timeBar as TimeBar).addListener(this)
    }

    /** Loads the previews for the video now playing; clears them when it has none. */
    fun load(extractor: VideoExtractor?, video: Video?) {
        loadJob?.cancel()
        frameJob?.cancel()
        thumbnails = null
        hide()
        if (extractor == null || video == null) return
        loadJob = activity.lifecycleScope.launch(Dispatchers.IO) {
            val loaded = try {
                extractor.seekThumbnails(video)?.takeUnless { it.isEmpty }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Logger.log("Seek thumbnails failed: ${e.message}")
                null
            } ?: return@launch
            withContext(Dispatchers.Main) {
                thumbnails = loaded
                val width = dp(PREVIEW_WIDTH_DP)
                image.layoutParams = image.layoutParams.apply {
                    this.width = width
                    height = (width / loaded.aspectRatio).roundToInt()
                }
            }
            loaded.preload()
        }
    }

    override fun onScrubStart(timeBar: TimeBar, position: Long) {
        scrubbing = true
        show(position)
    }

    override fun onScrubMove(timeBar: TimeBar, position: Long) {
        show(position)
    }

    override fun onScrubStop(timeBar: TimeBar, position: Long, canceled: Boolean) {
        scrubbing = false
        hide()
    }

    private fun show(position: Long) {
        val thumbs = thumbnails ?: return
        lastPosition = position
        time.text = Util.getStringForTime(timeBuilder, timeFormatter, position)
        val cached = thumbs.cached(position)
        if (cached != null) {
            image.setImageBitmap(cached)
        } else if (frameJob?.isActive != true) {
            // One sheet at a time; once it's in, show whatever position the thumb has reached.
            frameJob = activity.lifecycleScope.launch(Dispatchers.IO) {
                thumbs.load(position)
                withContext(Dispatchers.Main) {
                    if (scrubbing && thumbnails === thumbs) thumbs.cached(lastPosition)?.let(::setFrame)
                }
            }
        }
        card.visibility = View.VISIBLE
        place(position)
    }

    private fun setFrame(bitmap: Bitmap) = image.setImageBitmap(bitmap)

    /** Centres the card over the thumb's position, kept inside the screen, just above the bar. */
    private fun place(position: Long) {
        val duration = durationMs().takeIf { it > 0 } ?: return
        val rootLoc = IntArray(2).also(root::getLocationInWindow)
        val barLoc = IntArray(2).also(timeBar::getLocationInWindow)
        val barStart = barLoc[0] - rootLoc[0] + timeBar.paddingLeft
        val barWidth = timeBar.width - timeBar.paddingLeft - timeBar.paddingRight
        val fraction = (position.toFloat() / duration).coerceIn(0f, 1f)
        if (card.width == 0) card.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val cardWidth = card.width.takeIf { it > 0 } ?: card.measuredWidth
        val cardHeight = card.height.takeIf { it > 0 } ?: card.measuredHeight
        val margin = dp(8)
        card.translationX = (barStart + barWidth * fraction - cardWidth / 2f)
            .coerceIn(margin.toFloat(), (root.width - cardWidth - margin).toFloat().coerceAtLeast(margin.toFloat()))
        card.translationY = (barLoc[1] - rootLoc[1] - cardHeight - margin).toFloat()
    }

    private fun hide() {
        card.visibility = View.GONE
        image.setImageDrawable(null)
    }

    private companion object {
        const val PREVIEW_WIDTH_DP = 160
    }
}
