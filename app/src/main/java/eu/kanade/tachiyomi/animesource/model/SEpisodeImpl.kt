package eu.kanade.tachiyomi.animesource.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import mihon.core.common.extensions.EMPTY

class SEpisodeImpl : SEpisode {

    override lateinit var url: String

    override lateinit var name: String

    override var date_upload: Long = 0

    override var episode_number: Float = -1f

    override var scanlator: String? = null

    override var fillermark: Boolean = false

    override var summary: String? = null

    override var preview_url: String? = null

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
