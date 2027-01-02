package com.aman4india.backrow.domain.model

import android.net.Uri
import androidx.room.Entity
import androidx.room.PrimaryKey
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** The secret that lets people into a class. Short enough to read out or write on a board. */
object ClassCode {
    const val LENGTH = 9

    /** The most people in one class, so that the whole list still fits in one message to a relay. */
    const val MAX_MEMBERS = 80

    /** Without 0, O, 1, I and L, which look alike. */
    private const val ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"
    private const val ROUNDS = 100_000
    private val keys = ConcurrentHashMap<String, ByteArray>()

    fun create(): String = SecureRandom().let { random ->
        String(CharArray(LENGTH) { ALPHABET[random.nextInt(ALPHABET.length)] })
    }

    /** What someone typed, without spaces, dashes and lower case. Null unless it could be a code. */
    fun parse(text: String): String? = text.uppercase().filter { it.isLetterOrDigit() }
        .takeIf { code -> code.length == LENGTH && code.all { it in ALPHABET } }

    fun display(code: String): String = code.chunked(3).joinToString(" ")

    /** Slow on purpose: whoever records a proof could otherwise try every possible code against it. */
    fun key(code: String): ByteArray = keys.getOrPut(code) {
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(code.toCharArray(), "backrow-class".toByteArray(), ROUNDS, 256)).encoded
    }

    /** Shows that the owner of [relayKey] has the code, without giving the code away. */
    fun proof(code: String, userId: String, relayKey: String): String = hmac(key(code), "member $userId $relayKey")
}

/** Shortened to 16 bytes, which is still far too many to guess. */
internal fun hmac(key: ByteArray, text: String): String =
    Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }
        .doFinal(text.toByteArray()).take(16).joinToString("") { "%02x".format(it) }

/**
 * What a class's QR code or shared link says. [hostId] and [hostKey] are the member who shared it, whose
 * phone lets people in from far away. With only a typed [code], a classmate has to be nearby.
 */
data class ClassLink(val code: String, val name: String = "", val hostId: String? = null, val hostKey: String? = null) {
    override fun toString(): String = Uri.Builder().scheme("backrow").authority("class")
        .appendQueryParameter("n", name)
        .appendQueryParameter("i", hostId)
        .appendQueryParameter("k", hostKey)
        .appendQueryParameter("c", code)
        .build().toString()

    companion object {
        // Must match the manifest.
        private val LINK = Regex("backrow://class\\?\\S+", RegexOption.IGNORE_CASE)
        private val KEY = Regex("[0-9a-f]{64}")

        /** Finds a link anywhere in [text], or reads the whole of it as a typed code. */
        fun find(text: String): ClassLink? {
            val uri = Uri.parse(LINK.find(text)?.value ?: return ClassCode.parse(text)?.let { ClassLink(it) })
            // Cut to length, because a full stop or bracket typed after the link may be stuck to it.
            val code = ClassCode.parse(uri.getQueryParameter("c").orEmpty().take(ClassCode.LENGTH)) ?: return null
            val id = uri.getQueryParameter("i")?.takeIf(::isPermanentId)
            val key = uri.getQueryParameter("k")?.takeIf(KEY::matches)
            val hasHost = id != null && key != null
            return ClassLink(code, cleanClassName(uri.getQueryParameter("n").orEmpty()), id.takeIf { hasHost }, key.takeIf { hasHost })
        }
    }
}

const val MAX_CLASS_NAME_LENGTH = 40

internal fun cleanClassName(name: String): String =
    name.map { if (it.isISOControl()) ' ' else it }.joinToString("").trim().take(MAX_CLASS_NAME_LENGTH)

/** A class we have the code for, until a member's phone lets us in. */
@Entity(tableName = "class_joins")
data class ClassJoin(
    @PrimaryKey val code: String,
    /** Empty when the code was typed. */
    val name: String = "",
    val hostId: String? = null,
    val hostKey: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)
