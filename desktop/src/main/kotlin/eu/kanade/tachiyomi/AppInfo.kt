package eu.kanade.tachiyomi

import ani.dantotsu.desktop.DesktopApp

/** What extensions call (MangaDex puts the version in its User-Agent). */
@Suppress("UNUSED")
object AppInfo {
    fun getVersionCode(): Int = DesktopApp.VERSION_CODE

    fun getVersionName(): String = DesktopApp.VERSION_NAME

    fun getSupportedImageMimeTypes(): List<String> =
        listOf("image/jpeg", "image/png", "image/gif", "image/webp", "image/avif", "image/heif", "image/jxl")
}
