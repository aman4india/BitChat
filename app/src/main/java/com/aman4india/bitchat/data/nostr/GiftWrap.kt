package com.aman4india.bitchat.data.nostr

import org.json.JSONObject
import kotlin.random.Random

/**
 * Two layers around a message: a seal signed by the sender, inside a wrap signed by a key that is
 * used once and thrown away. Relays only see who the wrap is for.
 * https://github.com/nostr-protocol/nips/blob/master/59.md
 */
object GiftWrap {
    const val KIND_WRAP = 1059
    private const val KIND_SEAL = 13

    /** Not a chat kind that other Nostr apps know, because the content only means something to BitChat. */
    private const val KIND_BITCHAT = 21_420
    private const val DAY = 24 * 60 * 60L

    /** Wraps are dated up to this much in the past, to hide when they were really sent. */
    const val MAX_BACKDATE_SECONDS = 2 * DAY

    /** How long relays are asked to keep a message. */
    const val LIFETIME_SECONDS = 30 * DAY

    class Opened(val senderKey: String, val content: String)

    fun wrap(content: String, sender: KeyPair, recipientKey: String, now: Long = nowSeconds()): NostrEvent {
        val recipient = recipientKey.hexToBytes()
        val message = NostrEvent(sender.publicHex, now, KIND_BITCHAT, emptyList(), content)
        val seal = NostrEvent.signed(
            keys = sender,
            createdAt = backdated(now),
            kind = KIND_SEAL,
            tags = emptyList(),
            content = Nip44.encrypt(
                message.toJson().toString(),
                Nip44.conversationKey(sender.privateKey, recipient)
            )
        )
        val disposable = KeyPair.generate()
        val createdAt = backdated(now)
        return NostrEvent.signed(
            keys = disposable,
            createdAt = createdAt,
            kind = KIND_WRAP,
            tags = listOf(
                listOf("p", recipientKey),
                listOf("expiration", (createdAt + MAX_BACKDATE_SECONDS + LIFETIME_SECONDS).toString())
            ),
            content = Nip44.encrypt(
                seal.toJson().toString(),
                Nip44.conversationKey(disposable.privateKey, recipient)
            )
        )
    }

    /** Returns null for anything forged, damaged or not meant for [recipient]. */
    fun open(wrap: NostrEvent, recipient: KeyPair): Opened? = runCatching {
        require(wrap.kind == KIND_WRAP && wrap.isAuthentic())
        val seal = decryptEvent(wrap, recipient)
        require(seal.kind == KIND_SEAL && seal.tags.isEmpty() && seal.isAuthentic())
        val message = decryptEvent(seal, recipient)
        // The message itself is unsigned, so the seal's signature is what proves who wrote it.
        require(message.pubkey == seal.pubkey)
        Opened(seal.pubkey, message.content)
    }.getOrNull()

    private fun decryptEvent(event: NostrEvent, recipient: KeyPair): NostrEvent {
        val key = Nip44.conversationKey(recipient.privateKey, event.pubkey.hexToBytes())
        return NostrEvent.fromJson(JSONObject(Nip44.decrypt(event.content, key)))
    }

    private fun backdated(now: Long) = now - Random.nextLong(MAX_BACKDATE_SECONDS)
}

internal fun nowSeconds(): Long = System.currentTimeMillis() / 1000
