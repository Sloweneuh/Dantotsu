package ani.dantotsu.media

import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.connections.animethemes.AnimeThemeTrack
import ani.dantotsu.ui.compose.ComposeItem
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.ViewCenterVertically
import ani.dantotsu.ui.compose.themeColor
import ani.dantotsu.ui.compose.viewText

/**
 * One opening/ending in the info tab's theme list: label, song, artists, and a line of the
 * details that differ between them. Tapping anywhere plays it.
 */
class AnimeThemeAdapter(
    private val track: AnimeThemeTrack,
    private val onPlay: (AnimeThemeTrack) -> Unit
) : ComposeItem() {

    /** When the row was last tapped: taps within a second of it are dropped, as before. */
    private var lastClick = 0L

    @Composable
    override fun Content() {
        val context = LocalContext.current
        val text = LocalViewColors.current.textPrimary
        // The row shows the first cut's details; the rest are one tap away in the sheet.
        val version = track.versions.firstOrNull()
        val meta = listOfNotNull(
            track.group,
            version?.episodesLabel(context),
            version?.videos?.firstOrNull()?.label(context),
            if (track.versions.size > 1)
                context.getString(R.string.theme_version_count, track.versions.size) else null
        )
        // Spoiler and NSFW belong on the row, not behind a tap: they are the reason someone
        // would decide *not* to open it. Scoped to the cut they apply to, because a theme whose
        // third version spoils one episode is not a spoiler theme.
        val flags = listOfNotNull(
            flag(context, R.string.spoiler_tag, R.string.theme_flag_eps, track) { it.spoiler },
            flag(context, R.string.adult_tags, R.string.theme_flag_eps, track) { it.nsfw }
        )
        Row(
            Modifier
                .fillMaxWidth()
                .clickable {
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastClick >= 1000) {
                        lastClick = now
                        onPlay(track)
                    }
                }
                .padding(horizontal = 4.dp, vertical = 10.dp),
            verticalAlignment = ViewCenterVertically,
        ) {
            BasicText(
                track.slug,
                Modifier.width(56.dp),
                style = viewText(Fonts.poppinsBold, 13.sp, text).copy(textAlign = TextAlign.Center),
            )
            Column(Modifier.weight(1f).padding(start = 8.dp)) {
                BasicText(
                    track.song ?: track.slug,
                    style = viewText(Fonts.poppinsSemiBold, 14.sp, text),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (track.artists.isNotEmpty()) {
                    BasicText(
                        track.artists.joinToString(", "),
                        Modifier.alpha(0.75f),
                        style = viewText(Fonts.poppins, 12.sp, text),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row {
                    // Loud on purpose: a spoiler theme is one you want flagged before you tap it.
                    if (flags.isNotEmpty()) {
                        BasicText(
                            flags.joinToString(" · "),
                            Modifier.padding(end = 6.dp),
                            style = viewText(Fonts.poppinsBold, 11.sp, themeColor(androidx.appcompat.R.attr.colorError)),
                        )
                    }
                    if (meta.isNotEmpty()) {
                        BasicText(
                            meta.joinToString(" · "),
                            Modifier.weight(1f).alpha(0.6f),
                            style = viewText(Fonts.poppins, 11.sp, text),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Image(
                painterResource(R.drawable.ic_round_play_circle_24),
                null,
                Modifier.padding(start = 8.dp).size(32.dp),
                colorFilter = ColorFilter.tint(themeColor(androidx.appcompat.R.attr.colorControlNormal)),
            )
        }
    }

    /**
     * "Spoiler" when every cut of the theme carries it, "Spoiler: eps 28" when only some do.
     */
    private fun flag(
        context: android.content.Context,
        labelRes: Int,
        scopedRes: Int,
        track: AnimeThemeTrack,
        predicate: (ani.dantotsu.connections.animethemes.AnimeThemeVersion) -> Boolean
    ): String? {
        val flagged = track.versions.filter(predicate)
        if (flagged.isEmpty()) return null
        val label = context.getString(labelRes)
        if (flagged.size == track.versions.size) return label
        val episodes = flagged.mapNotNull { it.episodesLabel(context) }.joinToString(", ")
        return if (episodes.isBlank()) label
        else context.getString(scopedRes, label, episodes)
    }
}
