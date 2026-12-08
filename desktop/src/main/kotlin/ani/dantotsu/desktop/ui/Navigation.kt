package ani.dantotsu.desktop.ui

import androidx.compose.runtime.mutableStateListOf
import ani.dantotsu.desktop.source.CatalogSource
import ani.dantotsu.desktop.source.Details
import ani.dantotsu.desktop.source.Entry

sealed interface Screen {
    data class Browse(val anime: Boolean) : Screen
    data object Extensions : Screen
    data object Downloads : Screen
    data object Settings : Screen
    data class Media(val source: CatalogSource, val entry: Entry) : Screen
    data class Reader(val source: CatalogSource.Manga, val details: Details, val index: Int) : Screen
}

/** Top-level destinations replace the stack; pages opened from them push onto it. */
class Navigator(start: Screen) {
    val stack = mutableStateListOf(start)
    val current get() = stack.last()

    fun root(screen: Screen) {
        stack.clear()
        stack.add(screen)
    }

    fun push(screen: Screen) {
        stack.add(screen)
    }

    fun replace(screen: Screen) {
        stack[stack.lastIndex] = screen
    }

    fun back(): Boolean {
        if (stack.size <= 1) return false
        stack.removeAt(stack.lastIndex)
        return true
    }
}
