package dev.osianj.gazette.engine

import kotlinx.serialization.json.Json

/** Stable JSON form of an [EditionLayout], stored with each edition snapshot. */
object EditionCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    fun encode(layout: EditionLayout): String = json.encodeToString(EditionLayout.serializer(), layout)

    fun decode(text: String): EditionLayout = json.decodeFromString(EditionLayout.serializer(), text)
}
