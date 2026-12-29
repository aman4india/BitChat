package com.aman4india.bitchat.domain.model

import org.json.JSONArray
import org.json.JSONObject

enum class P2pPayloadKind {
    DIRECT_MESSAGE,
    DIRECT_MEDIA_FILE_META,
    GROUP_MESSAGE,
    DELIVERY_ACK,
    READ_ACK,
    PROFILE_SHARE,
    GROUP_SYNC,
    STATUS,
    /** Asks someone whose link we opened to add us too. */
    FRIEND_REQUEST,
    FRIEND_ACCEPT,
    /** A sealed message for someone else, to be passed on. */
    BRIDGE
}

data class P2pPayloadEnvelope(
    val kind: P2pPayloadKind,
    val messageId: String,
    val senderId: String,
    val receiverId: String? = null,
    val groupId: String? = null,
    val content: String? = null,
    val displayName: String? = null,
    val age: Int? = null,
    val about: String? = null,
    val groupName: String? = null,
    /** Everyone in the group, so that a receiver can build a group it has not seen before. */
    val memberIds: List<String> = emptyList(),
    /** How to reach group members the receiver may never have met. */
    val introductions: List<Introduction> = emptyList(),
    /** The sender's public key for messages over the internet. */
    val relayKey: String? = null,
    /** The secret from the receiver's link, which proves they gave it out. */
    val invite: String? = null,
    /** How many phones have carried a bridged message so far. */
    val hops: Int = 0,
    /** When carriers should give up on a bridged message. */
    val expiresAt: Long = 0L,
    val fileToken: String? = null,
    val fileName: String? = null,
    val mimeType: String? = null,
    val messageType: MessageType = MessageType.TEXT,
    val timestamp: Long = System.currentTimeMillis()
)

data class Introduction(val id: String, val name: String, val relayKey: String)

object P2pPayloadCodec {
    fun encode(payload: P2pPayloadEnvelope): String {
        val json = JSONObject()
            .put("kind", payload.kind.name)
            .put("messageId", payload.messageId)
            .put("senderId", payload.senderId)
            .put("receiverId", payload.receiverId)
            .put("groupId", payload.groupId)
            .put("content", payload.content)
            .put("displayName", payload.displayName)
            .put("age", payload.age)
            .put("about", payload.about)
            .put("groupName", payload.groupName)
            .put("memberIds", JSONArray(payload.memberIds))
            .put("introductions", JSONArray(payload.introductions.map {
                JSONObject().put("id", it.id).put("name", it.name).put("relayKey", it.relayKey)
            }))
            .put("relayKey", payload.relayKey)
            .put("invite", payload.invite)
            .put("hops", payload.hops)
            .put("expiresAt", payload.expiresAt)
            .put("fileToken", payload.fileToken)
            .put("fileName", payload.fileName)
            .put("mimeType", payload.mimeType)
            .put("messageType", payload.messageType.name)
            .put("timestamp", payload.timestamp)
        return json.toString()
    }

    fun decode(raw: String): P2pPayloadEnvelope? {
        return runCatching {
            val json = JSONObject(raw)
            P2pPayloadEnvelope(
                kind = P2pPayloadKind.valueOf(json.getString("kind")),
                messageId = json.getString("messageId"),
                senderId = json.getString("senderId"),
                receiverId = json.optNullableString("receiverId"),
                groupId = json.optNullableString("groupId"),
                content = json.optNullableString("content"),
                displayName = json.optNullableString("displayName"),
                age = if (json.isNull("age")) null else json.optInt("age"),
                about = json.optNullableString("about"),
                groupName = json.optNullableString("groupName"),
                memberIds = json.optJSONArray("memberIds").toStringList(),
                introductions = json.optJSONArray("introductions").toIntroductions(),
                relayKey = json.optNullableString("relayKey"),
                invite = json.optNullableString("invite"),
                hops = json.optInt("hops"),
                expiresAt = json.optLong("expiresAt"),
                fileToken = json.optNullableString("fileToken"),
                fileName = json.optNullableString("fileName"),
                mimeType = json.optNullableString("mimeType"),
                messageType = MessageType.valueOf(json.optString("messageType", MessageType.TEXT.name)),
                timestamp = json.optLong("timestamp", System.currentTimeMillis())
            )
        }.getOrNull()
    }
}

private fun JSONObject.optNullableString(key: String): String? {
    if (isNull(key)) return null
    return optString(key).takeIf { it.isNotBlank() && it != "null" }
}

private fun JSONArray?.toIntroductions(): List<Introduction> {
    if (this == null) return emptyList()
    return (0 until length()).mapNotNull { optJSONObject(it) }
        .map { Introduction(it.optString("id"), it.optString("name"), it.optString("relayKey")) }
}

private fun JSONArray?.toStringList(): List<String> {
    if (this == null) return emptyList()
    return (0 until length()).map { optString(it) }.filter { it.isNotBlank() }
}
