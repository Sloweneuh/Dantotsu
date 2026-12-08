package ani.dantotsu.desktop.extension

import com.googlecode.d2j.dex.Dex2jar
import com.googlecode.d2j.reader.DexFileReader
import com.googlecode.d2j.reader.MultiDexFileReader
import com.googlecode.dex2jar.tools.BaksmaliBaseDexExceptionHandler
import eu.kanade.tachiyomi.animesource.AnimeSourceFactory
import eu.kanade.tachiyomi.source.SourceFactory
import net.dongliu.apk.parser.ApkFile
import org.w3c.dom.Element
import java.io.File
import java.net.URLClassLoader
import javax.xml.parsers.DocumentBuilderFactory

/** One extension APK turned into JVM classes and instantiated. */
class LoadedExtension(
    val apk: File,
    val pkg: String,
    val versionName: String,
    val isAnime: Boolean,
    val libVersion: String,
    val nsfw: Boolean,
    val name: String,
    val icon: ByteArray?,
    val sources: List<Any>,
    val convertMs: Long,
    val dexWarnings: Boolean,
    val constructorFixes: Int,
)

object ExtensionJar {
    /** dex2jar only converts code; extensions also read their APK's assets/ (e.g. MangaDex i18n). */
    private fun copyAssets(apk: File, jar: File) {
        java.util.zip.ZipFile(apk).use { zip ->
            val assets = zip.entries().asSequence().filter { it.name.startsWith("assets/") && !it.isDirectory }.toList()
            if (assets.isEmpty()) return
            java.nio.file.FileSystems.newFileSystem(jar.toPath()).use { fs ->
                assets.forEach { entry ->
                    val target = fs.getPath(entry.name)
                    java.nio.file.Files.createDirectories(target.parent)
                    zip.getInputStream(entry).use { java.nio.file.Files.copy(it, target) }
                }
            }
        }
    }

    private const val MANGA_CLASS = "tachiyomi.extension.class"
    private const val ANIME_CLASS = "tachiyomi.animeextension.class"

    fun load(apk: File, workDir: File): LoadedExtension {
        workDir.mkdirs()
        // Converted once per APK file (and converter version); later starts load the cached jar.
        val jar = File(workDir, "${apk.nameWithoutExtension}-${apk.length()}-${apk.lastModified()}-c$CONVERTER.jar")
        val start = System.currentTimeMillis()
        val handler = BaksmaliBaseDexExceptionHandler()
        var fixes = 0
        if (!jar.exists()) {
            val stale = Regex(Regex.escape(apk.nameWithoutExtension) + """-\d+-\d+-c\d+\.jar(\.tmp)?""")
            workDir.listFiles { f -> stale.matches(f.name) }?.forEach { it.delete() }
            // Into a temporary file first: a half-written jar must not pass for a converted one.
            val tmp = File(workDir, jar.name + ".tmp").apply { delete() }
            fixes = convert(apk, tmp, handler)
            check(tmp.renameTo(jar)) { "Couldn't write $jar" }
        }
        val convertMs = System.currentTimeMillis() - start

        // 2. Manifest metadata: package, version and the <meta-data> that names the source classes.
        data class Manifest(val pkg: String, val version: String, val label: String, val icon: ByteArray?, val meta: Map<String, String>)
        val (pkg, version, label, icon, meta) = ApkFile(apk).use { parsed ->
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(parsed.manifestXml.byteInputStream())
            val metaData = doc.getElementsByTagName("meta-data").let { nodes ->
                (0 until nodes.length).map { nodes.item(it) as Element }
                    .associate { it.getAttribute("android:name") to it.getAttribute("android:value") }
            }
            val icon = runCatching { parsed.allIcons.filterIsInstance<net.dongliu.apk.parser.bean.Icon>().filter { it.isFile }.maxByOrNull { it.density }?.data }.getOrNull()
            Manifest(parsed.apkMeta.packageName, parsed.apkMeta.versionName, parsed.apkMeta.label ?: parsed.apkMeta.packageName, icon, metaData)
        }
        val isAnime = ANIME_CLASS in meta
        val classNames = (meta[if (isAnime) ANIME_CLASS else MANGA_CLASS] ?: error("no source class in manifest"))
            .split(";").map { it.trim() }.filter { it.isNotEmpty() }
            .map { if (it.startsWith(".")) pkg + it else it }

        // 3. Load: the host's classes (source API, OkHttp, Android stand-ins) are the parent.
        val loader = URLClassLoader(arrayOf(jar.toURI().toURL()), ExtensionJar::class.java.classLoader)
        val sources = classNames.flatMap { name ->
            when (val obj = Class.forName(name, false, loader).getDeclaredConstructor().newInstance()) {
                is SourceFactory -> obj.createSources()
                is AnimeSourceFactory -> obj.createSources()
                else -> listOf(obj)
            }
        }

        return LoadedExtension(
            apk = apk,
            pkg = pkg,
            versionName = version,
            isAnime = isAnime,
            libVersion = version.substringBeforeLast('.'),
            nsfw = meta["tachiyomi.extension.nsfw"] == "1" || meta["tachiyomi.animeextension.nsfw"] == "1",
            name = label.removePrefix("Tachiyomi: ").removePrefix("Aniyomi: "),
            icon = icon,
            sources = sources,
            convertMs = convertMs,
            dexWarnings = handler.hasException(),
            constructorFixes = fixes,
        )
    }

    /** Bump when the conversion changes, so cached jars are rebuilt. */
    private const val CONVERTER = 1

    /** dex → JVM bytecode (same settings Suwayomi uses), then patch Android-only classes. */
    private fun convert(apk: File, jar: File, handler: BaksmaliBaseDexExceptionHandler): Int {
        val dexes = java.util.zip.ZipFile(apk).use { zip ->
            zip.entries().asSequence().filter { Regex("""classes\d*\.dex""").matches(it.name) }
                .sortedBy { it.name }.map { zip.getInputStream(it).readBytes() }.toList()
        }
        val fixed = dexes.map { DexFixes.restoreElidedConstructors(it) }
        Dex2jar.from(MultiDexFileReader(fixed.map { DexFileReader(it.dex) }))
            .withExceptionHandler(handler)
            .reUseReg(false)
            .topoLogicalSort()
            .skipDebug(true)
            .optimizeSynchronized(false)
            .printIR(false)
            .noCode(false)
            .skipExceptions(false)
            .dontSanitizeNames(true)
            .computeFrames(true)
            .to(jar.toPath())
        BytecodeEditor.fixAndroidClasses(jar.toPath())
        copyAssets(apk, jar)
        return fixed.sumOf { it.rewrittenCalls }
    }
}
