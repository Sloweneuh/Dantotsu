package ani.dantotsu.desktop

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class DesktopSettings(
    /** mpv executable; blank = look it up on PATH. */
    val mpvPath: String = "",
    /** ffmpeg executable; blank = look it up on PATH. */
    val ffmpegPath: String = "",
    /** Where downloads go; blank = Videos/Dantotsu. */
    val downloadDir: String = "",
    val showNsfw: Boolean = false,
)

object Settings {
    private val file get() = File(DesktopApp.dataDir, "settings.json")
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }

    private val _state = MutableStateFlow(
        runCatching { json.decodeFromString<DesktopSettings>(file.readText()) }.getOrDefault(DesktopSettings()),
    )
    val state: StateFlow<DesktopSettings> = _state
    val value get() = _state.value

    fun update(change: (DesktopSettings) -> DesktopSettings) {
        _state.value = change(_state.value)
        file.writeText(json.encodeToString(DesktopSettings.serializer(), _state.value))
    }

    val downloadDir: File
        get() = value.downloadDir.takeIf { it.isNotBlank() }?.let(::File)
            ?: File(System.getProperty("user.home"), "Videos/Dantotsu")

    /** [configured] if set, else [name] found on PATH (with .exe on Windows), else null. */
    fun executable(configured: String, name: String): File? {
        configured.takeIf { it.isNotBlank() }?.let { return File(it).takeIf(File::canExecute) }
        val names = if (System.getProperty("os.name").startsWith("Windows")) listOf("$name.exe", "$name.com") else listOf(name)
        return System.getenv("PATH").orEmpty().split(File.pathSeparator)
            .flatMap { dir -> names.map { File(dir, it) } }
            .firstOrNull { it.isFile && it.canExecute() }
    }
}
