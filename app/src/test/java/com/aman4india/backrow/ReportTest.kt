package com.aman4india.backrow

import android.app.Activity
import android.app.Application
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.aman4india.backrow.domain.model.DeliveryStatus
import com.aman4india.backrow.domain.model.MessageType
import com.aman4india.backrow.ui.conversation.MessageItem
import com.aman4india.backrow.ui.report.ReportReason
import com.aman4india.backrow.ui.report.ReportTarget
import com.aman4india.backrow.ui.report.emailReport
import com.aman4india.backrow.ui.report.reportText
import com.aman4india.backrow.ui.report.toReportTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ReportTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val activity = Robolectric.buildActivity(Activity::class.java).get()

    private fun message(content: String, type: MessageType) =
        MessageItem("m1", "p1", null, content, type, DeliveryStatus.READ, 1_700_000_000_000, false).toReportTarget("Priya")

    @Test
    fun `a report says who, what and why, but doesn't include files`() {
        val text = reportText(message("Pay me & win 100%\nनमस्ते", MessageType.TEXT), ReportReason.SPAM, " Twice ", "abcd", "1.0")
        for (part in listOf("Spam or scam", "Details: Twice", "Priya", "p1", "abcd", "2023-11-1", "Pay me & win 100%\nनमस्ते")) {
            assertTrue(part, part in text)
        }
        val photo = reportText(message("content://private/photo", MessageType.IMAGE), ReportReason.OTHER, "", null, "1.0")
        assertFalse("content://" in photo)
        assertTrue("The photo itself isn't included" in photo)
        assertFalse("sent" in reportText(ReportTarget("p1", "Priya"), ReportReason.OTHER, "", null, "1.0"))
    }

    @Test
    fun `the email arrives whole, whatever is in the message`() {
        val text = "50% off & more?\n#1 नमस्ते"
        activity.emailReport(text, "help@example.com")
        val email = shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_SENDTO, email.action)
        val address = email.dataString!!
        assertTrue(address.startsWith("mailto:help@example.com?subject=BackRow%20report&body="))
        assertEquals(text, Uri.decode(address.substringAfter("&body=")))
    }

    @Test
    fun `without an email app the report is copied`() {
        shadowOf(app).checkActivities(true)
        activity.emailReport("The report", "help@example.com")
        assertEquals("The report", app.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text)
    }
}
