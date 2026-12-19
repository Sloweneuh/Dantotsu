package eu.kanade.tachiyomi.network.interceptor

import okhttp3.Interceptor
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.buffer
import okio.source
import org.brotli.dec.BrotliInputStream

/**
 * Adds Brotli to what a request accepts, at the network layer, and decodes Brotli responses there.
 *
 * Gzip stays OkHttp's: the BridgeInterceptor in front of this asked for `gzip` itself, so it still
 * un-gzips a gzip response on the way back. Everything above the network layer (every application
 * interceptor, an extension's included) only ever sees a decoded body.
 *
 * okhttp-brotli's BrotliInterceptor at the application layer did not give that: it set the header
 * before the extension's interceptors ran, so the Bridge left decoding to it, and an extension
 * interceptor that read a response body itself (MangaFire reading its home page for the script it
 * signs requests with) got compressed bytes.
 */
object BrotliNetworkInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        // Only widen what the Bridge asked for: a caller's own Accept-Encoding is theirs to decode.
        if (!request.header("Accept-Encoding").equals("gzip", ignoreCase = true)) {
            return chain.proceed(request)
        }
        val response = chain.proceed(
            request.newBuilder().header("Accept-Encoding", "br,gzip").build(),
        )
        if (!response.header("Content-Encoding").equals("br", ignoreCase = true)) return response
        val body = response.body
        val decoded = BrotliInputStream(body.byteStream()).source().buffer()
        return response.newBuilder()
            .removeHeader("Content-Encoding")
            .removeHeader("Content-Length")
            .body(decoded.asResponseBody(body.contentType(), -1))
            .build()
    }
}
