package com.aman4india.bitchat.domain.model

import android.net.Uri

/**
 * What a QR code or shared link says about its owner. [invite] is a secret that lets the owner's phone
 * accept whoever opens the link, while ignoring strangers who only know the public [key].
 */
data class FriendLink(val id: String, val name: String, val key: String, val invite: String) {
    override fun toString(): String = Uri.Builder().scheme(SCHEME).authority(HOST)
        .appendQueryParameter("n", name.cleanName())
        .appendQueryParameter("i", id)
        .appendQueryParameter("k", key)
        .appendQueryParameter("c", invite)
        .build().toString()

    companion object {
        // Has no website behind it, so the link is a scheme of its own. Must match the manifest.
        private const val SCHEME = "bitchat-friend"
        private const val HOST = "add"
        private val LINK = Regex("$SCHEME://$HOST\\?\\S+", RegexOption.IGNORE_CASE)
        private val KEY = Regex("[0-9a-f]{64}")
        private val INVITE = Regex("^[0-9a-f]{32}")

        /** Finds the link anywhere in [text], such as in a whole message copied from another app. */
        fun find(text: String): FriendLink? {
            val uri = Uri.parse(LINK.find(text)?.value ?: return null)
            val id = uri.getQueryParameter("i")?.takeIf(::isPermanentId) ?: return null
            val key = uri.getQueryParameter("k")?.takeIf(KEY::matches) ?: return null
            // The last part, so a full stop or bracket typed after the link may be stuck to it.
            val invite = INVITE.find(uri.getQueryParameter("c").orEmpty())?.value ?: return null
            return FriendLink(id, uri.getQueryParameter("n").orEmpty().cleanName(), key, invite)
        }
    }
}

enum class AddFriendResult { ADDED, ALREADY_FRIENDS, YOURSELF, DIFFERENT_KEY, INVALID }

/** Tells the ids people keep from the short ones Nearby hands out for each visit. */
internal fun isPermanentId(id: String): Boolean =
    id.length in 16..64 && id.all { it.isLetterOrDigit() || it == '-' || it == '_' }

/** Names from other phones must not be able to fake a second line or fill the screen. */
internal fun String.cleanName(): String =
    map { if (it.isISOControl()) ' ' else it }.joinToString("").trim().take(MAX_NAME_LENGTH).ifBlank { DEFAULT_DISPLAY_NAME }

private const val MAX_NAME_LENGTH = 40
