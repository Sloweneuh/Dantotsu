package ani.dantotsu.media.comments

import androidx.fragment.app.FragmentActivity
import ani.dantotsu.R
import ani.dantotsu.connections.comick.ComickApi
import ani.dantotsu.connections.comick.ComickSync
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaNameAdapter
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

/**
 * The comments on one chapter or episode, as the player and the reader offer them: one
 * [UnitCommentsSheet] with Dantotsu's own (the series' thread, labelled with that chapter or
 * episode) and Comick's (the chapter's own page there).
 */
object UnitComments {

    /** Dantotsu comments: switched on, and a series with a page of its own (extension-only has none). */
    fun dantotsuAvailable(media: Media) =
        media.id >= 0 && PrefManager.getVal<Int>(PrefName.CommentsEnabled) == 1

    fun comickAvailable(media: Media) =
        media.id >= 0 && PrefManager.getVal<Boolean>(PrefName.ComickEnabled)

    fun available(media: Media) = dantotsuAvailable(media) || comickAvailable(media)

    /**
     * Opens the sheet for chapter or episode [number], as the source names it ("54", "Ch. 54.5 -
     * Title"). Dantotsu's tags are whole numbers, so a part chapter goes under its whole one; with
     * [filterToUnit] its list opens showing only that one's. [height] is the sheet's, in pixels
     * (0 for most of the screen).
     */
    fun show(
        activity: FragmentActivity,
        media: Media,
        number: String?,
        isAnime: Boolean,
        height: Int = 0,
        filterToUnit: Boolean = true,
    ) {
        val fm = activity.supportFragmentManager
        if (fm.isStateSaved || fm.findFragmentByTag(UnitCommentsSheet.TAG) != null) return
        val value = parse(number)
        val formatted = value?.let(::format)
        UnitCommentsSheet.newInstance(
            mediaId = media.id,
            mediaName = media.mainName(),
            malId = media.idMAL,
            titles = listOfNotNull(media.name, media.nameRomaji, media.nameMAL),
            isAnime = isAnime,
            number = formatted,
            heading = formatted?.let {
                activity.getString(if (isAnime) R.string.episode_num else R.string.chapter_num, it)
            }.orEmpty(),
            tag = value?.toInt(),
            filterToUnit = filterToUnit,
            height = height,
            dantotsu = dantotsuAvailable(media),
            comick = comickAvailable(media),
        ).show(fm, UnitCommentsSheet.TAG)
    }

    /**
     * Chapter (or episode, which Comick keeps as a chapter row) [number] of an AniList series on
     * Comick: whether the series is there at all, and that one's HID. The series is the entry sync
     * already matched, when it has. Blocking network work; call off the main thread.
     */
    suspend fun findComickUnit(
        anilistId: Int,
        malId: Int?,
        titles: List<String>,
        isAnime: Boolean,
        number: String,
    ): Pair<Boolean, String?> {
        val value = number.toFloatOrNull() ?: return false to null
        val hids = ComickSync.resolveFromAnilist(isAnime, anilistId, malId, titles)
        // Several entries can be matched (a series split on Comick); the first that has it wins.
        val unitHid = hids.firstNotNullOfOrNull { hid ->
            if (isAnime) {
                ComickApi.getEpisodes(hid).firstOrNull { episode ->
                    episode.number()?.toFloatOrNull() == value
                }?.hid?.takeIf { it.isNotBlank() }
            } else {
                ComickApi.findChapterHid(hid, number)
            }
        }
        return hids.isNotEmpty() to unitHid
    }

    private fun parse(number: String?): Float? {
        val text = number?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        // Last, a part named by a letter stuck to its number ("54a"): its first number is the
        // whole chapter it's a split of.
        return text.toFloatOrNull() ?: MediaNameAdapter.findChapterNumber(text)
            ?: Regex("""\d+(\.\d+)?""").find(text)?.value?.toFloatOrNull()
    }

    /** As Comick writes chapter numbers: "54", "54.5". */
    private fun format(value: Float): String =
        if (value % 1f == 0f) value.toInt().toString() else value.toString()
}
