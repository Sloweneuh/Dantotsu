package eu.kanade.tachiyomi.animesource.model

import kotlinx.serialization.json.JsonObject
import java.io.Serializable

interface SEpisode : Serializable {

    var url: String

    var name: String

    var date_upload: Long

    var episode_number: Float

    var scanlator: String?

    var fillermark: Boolean

    var summary: String?

    var preview_url: String?

    /** Extension-owned data carried between calls. @since extensions-lib 17 */
    var memo: JsonObject

    fun copyFrom(other: SEpisode) {
        name = other.name
        url = other.url
        date_upload = other.date_upload
        episode_number = other.episode_number
        scanlator = other.scanlator
        fillermark = other.fillermark
        summary = other.summary
        preview_url = other.preview_url
        memo = other.memo
    }

    /** The episode number under the name the manga API uses, for extensions that share code with it. */
    var chapter_number: Float
        get() = episode_number
        set(value) {
            episode_number = value
        }

    companion object {
        fun create(): SEpisode {
            return SEpisodeImpl()
        }
    }
}
