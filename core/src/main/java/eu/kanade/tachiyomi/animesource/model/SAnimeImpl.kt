package eu.kanade.tachiyomi.animesource.model

import eu.kanade.tachiyomi.source.model.UpdateStrategy
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import mihon.core.common.extensions.EMPTY

class SAnimeImpl : SAnime {

    override lateinit var url: String

    override lateinit var title: String

    override var artist: String? = null

    override var author: String? = null

    override var description: String? = null

    override var genre: String? = null

    override var status: Int = 0

    override var thumbnail_url: String? = null

    override var background_url: String? = null

    override var fetch_type: FetchType = FetchType.Episodes

    override var season_number: Double = -1.0

    override var initialized: Boolean = false

    override var update_strategy: UpdateStrategy = UpdateStrategy.ALWAYS_UPDATE

    // JsonObject isn't java.io.Serializable, and these objects get serialized with the
    // media, so keep the memo as JSON text and parse it back on first read.
    private var memoJson: String? = null

    @Transient
    private var memoCache: JsonObject? = null

    override var memo: JsonObject
        get() = memoCache
            ?: memoJson?.let { runCatching { Json.parseToJsonElement(it).jsonObject }.getOrNull() }
                ?.also { memoCache = it }
            ?: JsonObject.EMPTY
        set(value) {
            memoCache = value
            memoJson = if (value.isEmpty()) null else value.toString()
        }
}
