package com.aman4india.bitchat.data.nostr

import android.util.Base64
import fr.acinq.secp256k1.Secp256k1
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * The encryption Nostr uses for private messages, version 2:
 * https://github.com/nostr-protocol/nips/blob/master/44.md. Checked against its official test vectors.
 */
object Nip44 {
    private const val VERSION: Byte = 2
    private const val NONCE_BYTES = 32
    private const val MAC_BYTES = 32

    /** The format allows more, but this is the most that relays and phones comfortably handle. */
    const val MAX_PLAINTEXT_BYTES = 65_535
    private const val MAX_PAYLOAD_CHARS = 90_000

    fun conversationKey(privateKey: ByteArray, publicKey: ByteArray): ByteArray {
        require(publicKey.size == 32 && Secp256k1.secKeyVerify(privateKey)) { "Invalid key" }
        // Nostr keys leave out the sign of y, and always mean the even one.
        val shared = Secp256k1.pubKeyTweakMul(byteArrayOf(2) + publicKey, privateKey)
        return hmac("nip44-v2".toByteArray(), Secp256k1.pubKeyCompress(shared).copyOfRange(1, 33))
    }

    fun encrypt(plaintext: String, conversationKey: ByteArray, nonce: ByteArray = randomBytes(NONCE_BYTES)): String {
        val keys = MessageKeys(conversationKey, nonce)
        val ciphertext = chaCha20(keys.chachaKey, keys.chachaNonce, pad(plaintext.toByteArray()))
        val mac = hmac(keys.hmacKey, nonce + ciphertext)
        return Base64.encodeToString(byteArrayOf(VERSION) + nonce + ciphertext + mac, Base64.NO_WRAP)
    }

    /** Throws if the message was altered or was not meant for this key. */
    fun decrypt(payload: String, conversationKey: ByteArray): String {
        require(payload.length in 132..MAX_PAYLOAD_CHARS && payload[0] != '#') { "Unsupported payload" }
        val data = Base64.decode(payload, Base64.NO_WRAP)
        require(data.size >= 99 && data[0] == VERSION) { "Unsupported payload" }
        val nonce = data.copyOfRange(1, 1 + NONCE_BYTES)
        val ciphertext = data.copyOfRange(1 + NONCE_BYTES, data.size - MAC_BYTES)
        val keys = MessageKeys(conversationKey, nonce)
        val expected = hmac(keys.hmacKey, nonce + ciphertext)
        require(MessageDigest.isEqual(expected, data.copyOfRange(data.size - MAC_BYTES, data.size))) { "Invalid MAC" }
        return unpad(chaCha20(keys.chachaKey, keys.chachaNonce, ciphertext))
    }

    internal class MessageKeys(conversationKey: ByteArray, nonce: ByteArray) {
        private val bytes: ByteArray

        init {
            require(conversationKey.size == 32 && nonce.size == NONCE_BYTES)
            val first = hmac(conversationKey, nonce + 1)
            val second = hmac(conversationKey, first + nonce + 2)
            bytes = first + second + hmac(conversationKey, second + nonce + 3)
        }

        val chachaKey = bytes.copyOfRange(0, 32)
        val chachaNonce = bytes.copyOfRange(32, 44)
        val hmacKey = bytes.copyOfRange(44, 76)
    }

    /** Rounds lengths up, so that the size of a message gives little away. */
    internal fun paddedLength(length: Int): Int {
        if (length <= 32) return 32
        val nextPower = Integer.highestOneBit(length - 1) shl 1
        val chunk = if (nextPower <= 256) 32 else nextPower / 8
        return chunk * ((length - 1) / chunk + 1)
    }

    private fun pad(plain: ByteArray): ByteArray {
        require(plain.size in 1..MAX_PLAINTEXT_BYTES) { "Message is empty or too long" }
        return ByteBuffer.allocate(2 + paddedLength(plain.size)).putShort(plain.size.toShort()).put(plain).array()
    }

    private fun unpad(padded: ByteArray): String {
        val length = ByteBuffer.wrap(padded).short.toInt() and 0xFFFF
        require(length > 0 && padded.size == 2 + paddedLength(length)) { "Invalid padding" }
        return String(padded, 2, length, Charsets.UTF_8)
    }
}

internal fun randomBytes(count: Int): ByteArray = ByteArray(count).also { SecureRandom().nextBytes(it) }

internal fun hmac(key: ByteArray, data: ByteArray): ByteArray =
    Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(data)

/** RFC 8439, with the counter starting at 0. Android only ships this cipher from version 9. */
internal fun chaCha20(key: ByteArray, nonce: ByteArray, data: ByteArray): ByteArray {
    val input = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN)
        .put("expand 32-byte k".toByteArray()).put(key).putInt(0).put(nonce)
    val state = IntArray(16) { input.getInt(it * 4) }
    val block = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN)
    val output = data.copyOf()
    for (offset in output.indices step 64) {
        val x = state.copyOf()
        repeat(10) {
            quarterRound(x, 0, 4, 8, 12)
            quarterRound(x, 1, 5, 9, 13)
            quarterRound(x, 2, 6, 10, 14)
            quarterRound(x, 3, 7, 11, 15)
            quarterRound(x, 0, 5, 10, 15)
            quarterRound(x, 1, 6, 11, 12)
            quarterRound(x, 2, 7, 8, 13)
            quarterRound(x, 3, 4, 9, 14)
        }
        for (i in x.indices) block.putInt(i * 4, x[i] + state[i])
        for (i in offset until minOf(offset + 64, output.size)) {
            output[i] = (output[i].toInt() xor block.get(i - offset).toInt()).toByte()
        }
        state[12]++
    }
    return output
}

private fun quarterRound(x: IntArray, a: Int, b: Int, c: Int, d: Int) {
    x[a] += x[b]; x[d] = (x[d] xor x[a]).rotateLeft(16)
    x[c] += x[d]; x[b] = (x[b] xor x[c]).rotateLeft(12)
    x[a] += x[b]; x[d] = (x[d] xor x[a]).rotateLeft(8)
    x[c] += x[d]; x[b] = (x[b] xor x[c]).rotateLeft(7)
}
