package ani.dantotsu.parsers

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.settings.ExtensionIcon
import ani.dantotsu.ui.compose.ComposeItem
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.Spinner
import ani.dantotsu.ui.compose.ViewCenterVertically
import ani.dantotsu.ui.compose.themeColor
import ani.dantotsu.ui.compose.viewText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One extension on the test screen: its icon and name, then a line per step of the test as it ends. */
class ExtensionTestItem(
    private var extensionType: String,
    private var testType: String,
    private var extension: BaseParser,
    private var searchString: String
) : ComposeItem() {
    private var job: Job? = null
    private var isRunning by mutableStateOf(false)
    /** Bumped on the main thread once a step's result is in, so the lines are read again. */
    private var version by mutableIntStateOf(0)
    private var pingResult: Triple<Int, Int?, String>? = null
    private var searchResultData: TestResult = TestResult()
    private var episodeResultData: TestResult = TestResult()
    private var serverResultData: TestResult = TestResult()

    @Composable
    override fun Content() {
        val colors = LocalViewColors.current
        val context = LocalContext.current
        version
        Column(
            Modifier
                .fillMaxWidth()
                .background(colors.surface)
                .padding(vertical = 10.dp)
        ) {
            Row(verticalAlignment = ViewCenterVertically) {
                Spacer(Modifier.width(10.dp))
                ExtensionIcon(3.dp) { it.setImageDrawable(extension.icon) }
                BasicText(
                    extension.name,
                    Modifier.padding(start = 10.dp).weight(1f),
                    style = viewText(Fonts.poppinsSemiBold, 15.sp, colors.textPrimary),
                )
            }
            Column(Modifier.padding(top = 10.dp)) {
                val primary = colors.primary
                val error = themeColor(androidx.appcompat.R.attr.colorError)
                listOfNotNull(
                    pingLine(context, primary, error, colors.textPrimary),
                    searchLine(context, primary, error),
                    episodeLine(context, primary, error),
                    serverLine(context, primary, error),
                ).forEach { ResultLine(it) }
            }
            if (isRunning) Spinner(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(vertical = 10.dp)
            )
        }
    }

    private class Line(val text: String, @DrawableRes val icon: Int, val color: Color)

    /** A result TextView as the old layout had: its icon 10dp before the text, both centred. */
    @Composable
    private fun ResultLine(line: Line) {
        Row(
            Modifier.padding(start = 10.dp, top = 10.dp),
            verticalAlignment = ViewCenterVertically,
        ) {
            Image(
                painterResource(line.icon),
                null,
                Modifier.size(24.dp),
                colorFilter = ColorFilter.tint(themeColor(androidx.appcompat.R.attr.colorControlNormal)),
            )
            Spacer(Modifier.width(10.dp))
            BasicText(line.text, style = viewText(Fonts.poppinsSemiBold, 13.sp, line.color))
        }
    }

    fun cancelJob() {
        job?.cancel()
        job = null
        isRunning = false
    }

    fun startTest() {
        pingResult = null
        searchResultData = TestResult()
        episodeResultData = TestResult()
        serverResultData = TestResult()
        isRunning = true
        version++
        job?.cancel()
        job = Job()
        CoroutineScope(Dispatchers.IO + job!!).launch {
            when (extensionType) {
                "anime" -> {
                    val extension = extension as AnimeParser
                    runAnimeTest(extension)
                }

                "manga" -> {
                    val extension = extension as MangaParser
                    runMangaTest(extension)
                }

                "novel" -> {
                    val extension = extension as NovelParser
                    runNovelTest(extension)
                }
            }
        }
    }

    private suspend fun runAnimeTest(extension: AnimeParser) {
        if (testType == "ping") {
            pingResult = extension.ping()
            refresh()
            done()
            return
        }
        val searchStart = System.currentTimeMillis()
        val searchResult = extension.search(searchString)
        searchResultData.time = (System.currentTimeMillis() - searchStart).toInt()
        searchResultData.size = searchResult.size
        refresh()
        if (searchResultData.size == 0 || testType == "basic") {
            done()
            return
        }
        val episodeResultTime = System.currentTimeMillis()
        val episodeResult = extension.loadEpisodes("", null, searchResult.first().sAnime!!)
        episodeResultData.time = (System.currentTimeMillis() - episodeResultTime).toInt()
        episodeResultData.size = episodeResult.size
        refresh()
        if (episodeResultData.size == 0) {
            done()
            return
        }
        val serverResultTime = System.currentTimeMillis()
        val serverResult = extension.loadVideoServers("", null, episodeResult.first().sEpisode!!)
        serverResultData.time = (System.currentTimeMillis() - serverResultTime).toInt()
        serverResultData.size = serverResult.size
        refresh()

        done()
    }

    private suspend fun runMangaTest(extension: MangaParser) {
        if (testType == "ping") {
            pingResult = extension.ping()
            refresh()
            done()
            return
        }
        val searchStart = System.currentTimeMillis()
        val searchResult = extension.search(searchString)
        searchResultData.time = (System.currentTimeMillis() - searchStart).toInt()
        searchResultData.size = searchResult.size
        refresh()
        if (searchResultData.size == 0 || testType == "basic") {
            done()
            return
        }
        val episodeResultStart = System.currentTimeMillis()
        val chapterResult = extension.loadChapters("", null, searchResult.first().sManga!!)
        episodeResultData.time = (System.currentTimeMillis() - episodeResultStart).toInt()
        episodeResultData.size = chapterResult.size
        refresh()
        if (episodeResultData.size == 0) {
            done()
            return
        }
        val serverResultStart = System.currentTimeMillis()
        val serverResult = extension.loadImages("", chapterResult.first().sChapter)
        serverResultData.time = (System.currentTimeMillis() - serverResultStart).toInt()
        serverResultData.size = serverResult.size
        refresh()

        done()
    }

    private suspend fun runNovelTest(extension: NovelParser) {
        if (testType == "ping") {
            refresh()
            done()
            return
        }
        val searchStart = System.currentTimeMillis()
        val searchResult = extension.search(searchString)
        searchResultData.time = (System.currentTimeMillis() - searchStart).toInt()
        searchResultData.size = searchResult.size
        refresh()
        if (searchResultData.size == 0 || testType == "basic") {
            done()
            return
        }
        val chapterResultTime = System.currentTimeMillis()
        val chapterResult = extension.loadBook(searchResult.first().link, null)
        episodeResultData.time = (System.currentTimeMillis() - chapterResultTime).toInt()
        episodeResultData.size = chapterResult.links.size
        refresh()

        done()
    }

    private suspend fun refresh() {
        withContext(Dispatchers.Main) { version++ }
    }

    private suspend fun done() {
        withContext(Dispatchers.Main) {
            isRunning = false
        }
    }

    private fun pingLine(context: Context, primary: Color, error: Color, plain: Color): Line? {
        // Novels have no ping: the line says so whatever the test.
        if (extensionType == "novel") {
            return Line(context.getString(R.string.test_not_supported), R.drawable.ic_round_info_24, plain)
        }
        val (code, time, message) = pingResult ?: return null
        if (code == 200) {
            return Line(
                context.getString(R.string.ping_success, time.toString()),
                R.drawable.ic_round_check_circle_outline_24, primary,
            )
        }
        return Line(
            context.getString(R.string.ping_error, code.toString(), message),
            R.drawable.ic_round_cancel_outline_24, error,
        )
    }

    private fun searchLine(context: Context, primary: Color, error: Color): Line? {
        if (searchResultData.time == 0) return null
        if (searchResultData.size == 0) {
            return Line(
                context.getString(R.string.title_search_test, context.getString(R.string.no_results_found)),
                R.drawable.ic_round_cancel_outline_24, error,
            )
        }
        val found = context.getString(R.string.results_found, searchResultData.size.toString())
        return Line(
            context.getString(R.string.title_search_test, found) + "\n${searchResultData.time}ms",
            R.drawable.ic_round_check_circle_outline_24, primary,
        )
    }

    private fun episodeLine(context: Context, primary: Color, error: Color): Line? {
        if (episodeResultData.time == 0) return null
        val title = when (extensionType) {
            "anime" -> R.string.episode_search_test
            "manga" -> R.string.chapter_search_test
            else -> R.string.book_search_test
        }
        if (episodeResultData.size == 0) {
            return Line(
                context.getString(title, context.getString(R.string.no_results_found)),
                R.drawable.ic_round_cancel_outline_24, error,
            )
        }
        val found = context.getString(R.string.results_found, episodeResultData.size.toString())
        return Line(
            context.getString(title, found) + "\n${episodeResultData.time}ms",
            R.drawable.ic_round_check_circle_outline_24, primary,
        )
    }

    private fun serverLine(context: Context, primary: Color, error: Color): Line? {
        if (extensionType == "novel" || serverResultData.time == 0) return null
        val title = if (extensionType == "anime") R.string.video_search_test else R.string.image_search_test
        if (serverResultData.size == 0) {
            return Line(
                context.getString(title, context.getString(R.string.no_results_found)) +
                    "\n${serverResultData.time}ms",
                R.drawable.ic_round_cancel_outline_24, error,
            )
        }
        return Line(
            context.getString(title, context.getString(R.string.results_found, serverResultData.size.toString())),
            R.drawable.ic_round_check_circle_outline_24, primary,
        )
    }

    data class TestResult(
        var size: Int = 0,
        var time: Int = 0,
    )
}
