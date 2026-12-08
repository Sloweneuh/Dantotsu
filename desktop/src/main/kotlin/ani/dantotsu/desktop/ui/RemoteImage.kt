package ani.dantotsu.desktop.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import ani.dantotsu.desktop.source.CatalogSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.jetbrains.skia.Image as SkiaImage

/** Decoded images, most recently used last. Covers are small; reader pages are dropped first by count. */
private object ImageCache {
    private const val MAX = 300
    private val map = object : LinkedHashMap<String, ImageBitmap>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>) = size > MAX
    }

    @Synchronized fun get(key: String) = map[key]

    @Synchronized fun put(key: String, image: ImageBitmap) {
        map[key] = image
    }
}

private val plainClient by lazy { OkHttpClient() }

fun decodeImage(bytes: ByteArray): ImageBitmap = SkiaImage.makeFromEncoded(bytes).toComposeImageBitmap()

/** Loads an image once per [key] with [load] (bytes), shows a placeholder meanwhile. */
@Composable
fun AsyncImage(
    key: String?,
    load: suspend () -> ByteArray,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    placeholder: @Composable () -> Unit = {},
) {
    var image by remember(key) { mutableStateOf(key?.let { ImageCache.get(it) }) }
    var failed by remember(key) { mutableStateOf(false) }
    if (key != null && image == null && !failed) {
        LaunchedEffect(key) {
            try {
                val decoded = withContext(Dispatchers.IO) { decodeImage(load()) }
                ImageCache.put(key, decoded)
                image = decoded
            } catch (e: Exception) {
                failed = true
            }
        }
    }
    val loaded = image
    if (loaded != null) {
        Image(loaded, contentDescription = null, modifier = modifier, contentScale = contentScale)
    } else {
        Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
            if (failed) Text("!", color = MaterialTheme.colorScheme.onSurfaceVariant) else placeholder()
        }
    }
}

/** A cover from a source, fetched with that source's client and headers (many sites check Referer). */
@Composable
fun CoverImage(source: CatalogSource, url: String?, modifier: Modifier = Modifier) = AsyncImage(
    key = url,
    load = {
        val client = source.client ?: plainClient
        client.newCall(source.imageRequest(url!!)).execute().use { it.body.bytes() }
    },
    modifier = modifier,
)
