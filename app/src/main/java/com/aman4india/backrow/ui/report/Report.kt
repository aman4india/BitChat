package com.aman4india.backrow.ui.report

import com.aman4india.backrow.domain.model.MessageType
import com.aman4india.backrow.domain.model.Status
import com.aman4india.backrow.ui.conversation.MessageItem
import java.io.Serializable
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** What is being reported: a person, or also something they sent. Serializable, so it survives rotation. */
data class ReportTarget(
    val userId: String,
    val name: String,
    /** Such as "text" or "photo". Null when only the person is reported. */
    val kind: String? = null,
    val text: String? = null,
    val sentAt: Long = 0
) : Serializable

fun MessageItem.toReportTarget(chatTitle: String) = ReportTarget(
    userId = senderId,
    name = senderName ?: chatTitle,
    kind = when (type) {
        MessageType.TEXT -> "text"
        MessageType.IMAGE -> "photo"
        MessageType.VIDEO -> "video"
        MessageType.AUDIO -> "audio message"
        else -> "file"
    },
    text = content.takeIf { type == MessageType.TEXT },
    sentAt = timestamp
)

fun Status.toReportTarget(name: String) = ReportTarget(userId, name, "status", text, createdAt)

enum class ReportReason(val label: String) {
    CHILD_SAFETY("Child abuse or exploitation"),
    HARASSMENT("Bullying, harassment or threats"),
    HATE("Hate speech"),
    SEXUAL("Unwanted sexual content"),
    SELF_HARM("Violence or self-harm"),
    IMPERSONATION("Pretending to be someone else"),
    SPAM("Spam or scam"),
    OTHER("Something else")
}

/** [key] is the person's public key. Unlike a name, others can't copy it and prove that it's theirs. */
fun reportText(target: ReportTarget, reason: ReportReason, details: String, key: String?, appVersion: String): String =
    buildString {
        appendLine("Reason: ${reason.label}")
        if (details.isNotBlank()) appendLine("Details: ${details.trim()}")
        appendLine()
        appendLine("Reported person: ${target.name}")
        appendLine("Id: ${target.userId}")
        if (key != null) appendLine("Key: $key")
        if (target.kind != null) {
            appendLine()
            val time = DateTimeFormatter.ISO_OFFSET_DATE_TIME
                .format(Instant.ofEpochMilli(target.sentAt / 1000 * 1000).atZone(ZoneId.systemDefault()))
            appendLine("Reported ${target.kind}, sent $time")
            if (target.text != null) appendLine(target.text) else appendLine("(The ${target.kind} itself isn't included.)")
        }
        appendLine()
        append("BackRow $appVersion")
    }
