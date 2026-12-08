package mihon.core.common.extensions

import kotlinx.serialization.json.JsonObject

// Mirrors Aniyomi's core/common helper: lib-17 extensions call JsonObject.EMPTY,
// which is inlined, but the backing JsonObjectEmpty field has to exist at runtime.
val JsonObjectEmpty = JsonObject(emptyMap())

val JsonObjectEmptyBytes = byteArrayOf(0x7B, 0x7D)

val JsonObject.Companion.EMPTY: JsonObject
    inline get() = JsonObjectEmpty
