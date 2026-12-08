package ani.dantotsu.desktop

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import ani.dantotsu.desktop.extension.ExtensionManager
import ani.dantotsu.desktop.ui.AppScreen
import ani.dantotsu.desktop.ui.DantotsuTheme
import ani.dantotsu.desktop.ui.Navigator
import ani.dantotsu.desktop.ui.Screen

fun main() {
    DesktopApp.init()
    ExtensionManager.loadAll()
    application {
        val navigator = androidx.compose.runtime.remember { Navigator(Screen.Browse(anime = true)) }
        Window(
            onCloseRequest = ::exitApplication,
            title = "Dantotsu",
            state = rememberWindowState(size = DpSize(1280.dp, 820.dp)),
            // Mouse back button arrives as Alt+Left on Windows; Escape and Backspace go back too.
            onPreviewKeyEvent = { e ->
                e.type == KeyEventType.KeyDown &&
                    (e.key == Key.Escape || (e.isAltPressed && e.key == Key.DirectionLeft)) &&
                    navigator.back()
            },
        ) {
            DantotsuTheme { AppScreen(navigator) }
        }
    }
}
