package ani.dantotsu.desktop.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/** Desktop layout: a navigation rail on the left (no bottom bar), pages to its right. */
@Composable
fun AppScreen(navigator: Navigator) {
    val animeBrowse = remember { BrowseModel(anime = true) }
    val mangaBrowse = remember { BrowseModel(anime = false) }
    val root = navigator.stack.first()

    Surface(color = MaterialTheme.colorScheme.background) {
        Row(Modifier.fillMaxSize()) {
            NavigationRail(Modifier.fillMaxHeight().padding(vertical = 8.dp)) {
                fun item(screen: Screen, icon: ImageVector, label: String): @Composable () -> Unit = {
                    NavigationRailItem(
                        selected = root == screen,
                        onClick = { navigator.root(screen) },
                        icon = { Icon(icon, contentDescription = null) },
                        label = { Text(label) },
                    )
                }
                item(Screen.Browse(anime = true), Icons.Default.Movie, "Anime")()
                item(Screen.Browse(anime = false), Icons.AutoMirrored.Filled.MenuBook, "Manga")()
                Spacer(Modifier.weight(1f))
                item(Screen.Downloads, Icons.Default.Download, "Downloads")()
                item(Screen.Extensions, Icons.Default.Extension, "Extensions")()
                item(Screen.Settings, Icons.Default.Settings, "Settings")()
            }
            Box(Modifier.weight(1f).fillMaxHeight()) {
                when (val screen = navigator.current) {
                    is Screen.Browse -> BrowseScreen(if (screen.anime) animeBrowse else mangaBrowse, navigator)
                    Screen.Extensions -> ExtensionsScreen()
                    Screen.Downloads -> DownloadsScreen()
                    Screen.Settings -> SettingsScreen()
                    is Screen.Media -> MediaScreen(screen, navigator)
                    is Screen.Reader -> ReaderScreen(screen, navigator)
                }
            }
        }
    }
}
