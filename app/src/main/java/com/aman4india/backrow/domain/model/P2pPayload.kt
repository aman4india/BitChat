package com.aman4india.backrow.domain.model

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
    BRIDGE,
    /** Shows which secrets we have to whoever has them too. See Handshake. Says nothing to anyone else. */
    PROOF,
    /** Asks a member to let us into a class, or tells the members that we are in. */
    CLASS_JOIN,
    /** Tells a member who still counts us in that we have left. */
    CLASS_LEAVE
}

data class P2pPayloadEnvelope(
    val kind: P2pPayloadKind,
    val messageId: String,
    val senderId: String,
    val receiverId: String? = null,
    val groupId: String? = null,
    val content: String? = null,
    val displayName: String? = null,
    val about: String? = null,
    val groupName: String? = null,
    /** Everyone in the group, so that a receiver can build a group it has not seen before. */
    val memberIds: List<String> = emptyList(),
    val createdBy: String? = null,
    /** The code of the class. Only ever sent to members, sealed or over a link they have proven. */
    val classCode: String? = null,
    /** Shows that the sender has the code. See ClassCode.proof. */
    val classProof: String? = null,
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
            .put("about", payload.about)
            .put("groupName", payload.groupName)
            .put("memberIds", JSONArray(payload.memberIds))
            .put("introductions", JSONArray(payload.introductions.map {
                JSONObject().put("id", it.id).put("name", it.name).put("relayKey", it.relayKey)
            }))
            .put("createdBy", payload.createdBy)
            .put("classCode", payload.classCode)
            .put("classProof", payload.classProof)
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
                about = json.optNullableString("about"),
                groupName = json.optNullableString("groupName"),
                memberIds = json.optJSONArray("memberIds").toStringList(),
                introductions = json.optJSONArray("introductions").toIntroductions(),
                createdBy = json.optNullableString("createdBy"),
                classCode = json.optNullableString("classCode"),
                classProof = json.optNullableString("classProof"),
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
