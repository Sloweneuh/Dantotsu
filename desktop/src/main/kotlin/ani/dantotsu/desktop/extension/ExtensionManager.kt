package ani.dantotsu.desktop.extension

import ani.dantotsu.desktop.DesktopApp
import ani.dantotsu.desktop.source.CatalogSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

/** Extension APKs kept in the data folder, converted and loaded at start. */
object ExtensionManager {
    sealed interface Entry {
        val apk: File
    }

    class Loaded(val extension: LoadedExtension) : Entry {
        override val apk get() = extension.apk
        val sources: List<CatalogSource> = extension.sources.mapNotNull { CatalogSource.of(it, extension) }
    }

    class Failed(override val apk: File, val error: Throwable) : Entry

    class Loading(override val apk: File) : Entry

    private val apkDir get() = File(DesktopApp.dataDir, "extensions").apply { mkdirs() }
    private val jarDir get() = File(DesktopApp.dataDir, "extension-jars")

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()

    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    val entries: StateFlow<List<Entry>> = _entries

    val sources: List<CatalogSource>
        get() = _entries.value.filterIsInstance<Loaded>().flatMap { it.sources }

    fun loadAll() {
        val apks = apkDir.listFiles { f -> f.extension.equals("apk", true) }.orEmpty().sortedBy { it.name }
        _entries.value = apks.map { Loading(it) }
        apks.forEach { apk -> scope.launch { load(apk) } }
    }

    /** Copies [file] into the extension folder (replacing an older copy of the same package) and loads it. */
    fun install(file: File) {
        scope.launch {
            val target = File(apkDir, file.name)
            if (file.canonicalPath != target.canonicalPath) file.copyTo(target, overwrite = true)
            replace(target, Loading(target))
            val entry = load(target)
            // Same package under another file name: the new one wins.
            if (entry is Loaded) {
                _entries.value.filterIsInstance<Loaded>()
                    .filter { it.extension.pkg == entry.extension.pkg && it.apk != target }
                    .forEach { uninstall(it) }
            }
        }
    }

    fun uninstall(entry: Entry) {
        entry.apk.delete()
        _entries.update { list -> list.filter { it.apk != entry.apk } }
    }

    private suspend fun load(apk: File): Entry {
        // dex2jar is memory-hungry: convert one at a time.
        val entry = lock.withLock {
            try {
                Loaded(ExtensionJar.load(apk, jarDir))
            } catch (e: Throwable) {
                DesktopApp.log("Couldn't load ${apk.name}: $e")
                Failed(apk, e)
            }
        }
        replace(apk, entry)
        return entry
    }

    private fun replace(apk: File, entry: Entry) = _entries.update { list ->
        if (list.any { it.apk == apk }) list.map { if (it.apk == apk) entry else it }
        else (list + entry).sortedBy { it.apk.name }
    }
}
