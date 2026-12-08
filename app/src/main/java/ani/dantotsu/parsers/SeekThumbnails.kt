package ani.dantotsu.parsers

import android.graphics.Bitmap
import ani.dantotsu.util.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Seek-bar previews from sprite sheets: each frame is a rectangle of one sheet, shown from its
 * start time until the next frame's. Sheets load on demand, and only a few stay in memory
 * (a 1760×810 sheet is ~5.7 MB as a bitmap).
 */
class SeekThumbnails(
    frames: List<Frame>,
    private val sheetUrls: List<String>,
    private val loadSheet: suspend (String) -> Bitmap?,
) {
    class Frame(
        val sheet: Int,
        val timeMs: Long,
        val x: Int,
        val y: Int,
        val width: Int,
        val height: Int,
    )

    private val frames = frames.sortedBy { it.timeMs }
    private val sheets = object : LinkedHashMap<Int, Bitmap>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, Bitmap>) = size > MAX_SHEETS
    }
    private val failed = HashSet<Int>()
    private val loading = Mutex()

    val isEmpty: Boolean get() = frames.isEmpty()

    /** Width over height of a frame, for sizing the preview before one has loaded. */
    val aspectRatio: Float
        get() = frames.firstOrNull()?.takeIf { it.height > 0 }?.let { it.width.toFloat() / it.height } ?: (16f / 9f)

    private fun frameAt(positionMs: Long): Frame? = frames.lastOrNull { it.timeMs <= positionMs } ?: frames.firstOrNull()

    /** The preview for [positionMs] if its sheet is already loaded; no I/O. */
    fun cached(positionMs: Long): Bitmap? {
        val frame = frameAt(positionMs) ?: return null
        val sheet = synchronized(sheets) { sheets[frame.sheet] } ?: return null
        return crop(sheet, frame)
    }

    /** The preview for [positionMs], loading its sheet when needed. Call off the main thread. */
    suspend fun load(positionMs: Long): Bitmap? {
        val frame = frameAt(positionMs) ?: return null
        val sheet = sheet(frame.sheet) ?: return null
        return crop(sheet, frame)
    }

    /** Loads the first sheets ahead of the first scrub. */
    suspend fun preload(count: Int = 2) {
        frames.map { it.sheet }.distinct().take(count).forEach { sheet(it) }
    }

    private suspend fun sheet(index: Int): Bitmap? = loading.withLock {
        synchronized(sheets) { sheets[index] }?.let { return it }
        if (index in failed) return null
        val url = sheetUrls.getOrNull(index) ?: return null
        val bitmap = try {
            loadSheet(url)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Logger.log("Seek thumbnail sheet failed: ${e.message}")
            null
        }
        if (bitmap == null) failed += index else synchronized(sheets) { sheets[index] = bitmap }
        bitmap
    }

    private fun crop(sheet: Bitmap, frame: Frame): Bitmap? {
        val x = frame.x.coerceIn(0, sheet.width - 1)
        val y = frame.y.coerceIn(0, sheet.height - 1)
        val w = frame.width.coerceAtMost(sheet.width - x)
        val h = frame.height.coerceAtMost(sheet.height - y)
        if (w <= 0 || h <= 0) return null
        return Bitmap.createBitmap(sheet, x, y, w, h)
    }

    private companion object {
        const val MAX_SHEETS = 3
    }
}
