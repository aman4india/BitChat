package com.aman4india.backrow.data.nostr

import fr.acinq.secp256k1.Secp256k1
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

class KeyPair(val privateKey: ByteArray) {
    /** Without the leading sign byte, as Nostr writes public keys. */
    val publicKey: ByteArray = Secp256k1.pubKeyCompress(Secp256k1.pubkeyCreate(privateKey)).copyOfRange(1, 33)
    val publicHex: String = publicKey.toHex()

    companion object {
        fun generate(): KeyPair {
            while (true) randomBytes(32).let { if (Secp256k1.secKeyVerify(it)) return KeyPair(it) }
        }
    }
}

/** https://github.com/nostr-protocol/nips/blob/master/01.md */
data class NostrEvent(
    val pubkey: String,
    val createdAt: Long,
    val kind: Int,
    val tags: List<List<String>>,
    val content: String,
    val id: String = eventId(pubkey, createdAt, kind, tags, content),
    /** Empty for the innermost message, which is deliberately left unsigned. */
    val sig: String = ""
) {
    fun isAuthentic(): Boolean = runCatching {
        id == eventId(pubkey, createdAt, kind, tags, content) &&
            Secp256k1.verifySchnorr(sig.hexToBytes(), id.hexToBytes(), pubkey.hexToBytes())
    }.getOrDefault(false)

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("pubkey", pubkey)
        .put("created_at", createdAt)
        .put("kind", kind)
        .put("tags", JSONArray(tags.map { JSONArray(it) }))
        .put("content", content)
        .apply { if (sig.isNotEmpty()) put("sig", sig) }

    companion object {
        fun signed(keys: KeyPair, createdAt: Long, kind: Int, tags: List<List<String>>, content: String): NostrEvent {
            val unsigned = NostrEvent(keys.publicHex, createdAt, kind, tags, content)
            return unsigned.copy(
                sig = Secp256k1.signSchnorr(unsigned.id.hexToBytes(), keys.privateKey, randomBytes(32)).toHex()
            )
        }

        fun fromJson(json: JSONObject): NostrEvent {
            val tags = json.getJSONArray("tags")
            return NostrEvent(
                pubkey = json.getString("pubkey"),
                createdAt = json.getLong("created_at"),
                kind = json.getInt("kind"),
                tags = (0 until tags.length()).map { i ->
                    tags.getJSONArray(i).let { tag -> (0 until tag.length()).map(tag::getString) }
                },
                content = json.getString("content"),
                id = json.optString("id"),
                sig = json.optString("sig")
            )
        }
    }
}

private fun eventId(pubkey: String, createdAt: Long, kind: Int, tags: List<List<String>>, content: String): String {
    // The id is a hash of these exact characters, which JSONObject would escape differently.
    val serialized = buildString {
        append("[0,").appendQuoted(pubkey).append(',').append(createdAt).append(',').append(kind).append(",[")
        tags.forEachIndexed { i, tag ->
            if (i > 0) append(',')
            append('[')
            tag.forEachIndexed { j, value ->
                if (j > 0) append(',')
                appendQuoted(value)
            }
            append(']')
        }
        append("],").appendQuoted(content).append(']')
    }
    return MessageDigest.getInstance("SHA-256").digest(serialized.toByteArray()).toHex()
}

private fun StringBuilder.appendQuoted(value: String): StringBuilder {
    append('"')
    value.forEach { char ->
        when (char) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            '\b' -> append("\\b")
            '\u000C' -> append("\\f")
            else -> if (char < ' ') append("\\u%04x".format(char.code)) else append(char)
        }
    }
    return append('"')
}

internal fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

internal fun String.hexToBytes(): ByteArray {
    require(length % 2 == 0) { "Not hex" }
    return ByteArray(length / 2) { substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}

/** Whether this is a public key someone could really own, so that messages can be encrypted to it. */
fun isPublicKey(hex: String): Boolean = hex.length == 64 && hex.all { it in '0'..'9' || it in 'a'..'f' } &&
    runCatching { Secp256k1.pubkeyParse(byteArrayOf(2) + hex.hexToBytes()) }.isSuccess
