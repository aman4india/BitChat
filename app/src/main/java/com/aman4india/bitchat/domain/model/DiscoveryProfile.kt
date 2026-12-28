package com.aman4india.bitchat.domain.model

const val DEFAULT_DISPLAY_NAME = "BitChat User"

data class DiscoveryProfile(
    val name: String,
    val age: Int?,
    val about: String?,
    /** The peer's permanent id. Absent when they keep their profile private. */
    val userId: String? = null
)

/**
 * Packs a profile into a Nearby endpoint name. Nearby rejects endpoint info above 131 bytes, so
 * every field has a byte budget; names in Indic scripts take three bytes per character.
 */
object DiscoveryProfileCodec {
    private const val PREFIX = "BC"
    private const val MAX_NAME_BYTES = 48
    private const val MAX_ABOUT_BYTES = 30
    private const val MAX_ID_BYTES = 36

    fun encode(profile: DiscoveryProfile): String {
        val name = profile.name.clean(MAX_NAME_BYTES).ifBlank { DEFAULT_DISPLAY_NAME }
        val age = profile.age?.takeIf { it in 1..999 }?.toString().orEmpty()
        val about = profile.about.orEmpty().clean(MAX_ABOUT_BYTES)
        val id = profile.userId.orEmpty().clean(MAX_ID_BYTES)
        return listOf(PREFIX, name, age, about, id).joinToString("|")
    }

    fun decode(endpointName: String): DiscoveryProfile? {
        val parts = endpointName.split("|")
        if (parts.size < 2 || parts.first() != PREFIX) return null
        return DiscoveryProfile(
            name = parts[1].ifBlank { DEFAULT_DISPLAY_NAME },
            age = parts.getOrNull(2)?.toIntOrNull(),
            about = parts.getOrNull(3)?.ifBlank { null },
            userId = parts.getOrNull(4)?.ifBlank { null }
        )
    }

    private fun String.clean(maxBytes: Int): String =
        replace("|", " ").replace("\n", " ").trim().takeUtf8Bytes(maxBytes).trim()
}

/** Longest prefix that fits in [maxBytes] of UTF-8 without splitting a character. */
internal fun String.takeUtf8Bytes(maxBytes: Int): String {
    var bytes = 0
    var index = 0
    while (index < length) {
        val codePoint = codePointAt(index)
        bytes += when {
            codePoint < 0x80 -> 1
            codePoint < 0x800 -> 2
            codePoint < 0x10000 -> 3
            else -> 4
        }
        if (bytes > maxBytes) break
        index += Character.charCount(codePoint)
    }
    return substring(0, index)
}
