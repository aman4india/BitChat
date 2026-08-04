package com.aman4india.bitchat.domain.model

data class DiscoveryProfile(
    val name: String,
    val age: Int?,
    val about: String?
)

object DiscoveryProfileCodec {
    private const val prefix = "BC"

    fun encode(profile: DiscoveryProfile): String {
        val safeName = profile.name.replace("|", " ").trim().ifBlank { "BitChat User" }
        val safeAge = profile.age?.toString().orEmpty()
        val safeAbout = profile.about.orEmpty().replace("|", " ").take(24)
        return listOf(prefix, safeName, safeAge, safeAbout).joinToString("|")
    }

    fun decode(endpointName: String): DiscoveryProfile? {
        val parts = endpointName.split("|")
        if (parts.size < 2 || parts.firstOrNull() != prefix) return null
        val name = parts.getOrNull(1).orEmpty().ifBlank { "BitChat User" }
        val age = parts.getOrNull(2)?.toIntOrNull()
        val about = parts.getOrNull(3)?.ifBlank { null }
        return DiscoveryProfile(name = name, age = age, about = about)
    }
}

