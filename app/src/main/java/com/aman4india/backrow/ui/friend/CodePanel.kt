package com.aman4india.backrow.ui.friend

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.aman4india.backrow.ui.theme.Ink
import com.aman4india.backrow.ui.theme.backRow
import com.journeyapps.barcodescanner.ScanOptions

/** A QR code on the blue header, with [caption] under it. Stays white until there is a [link]. */
@Composable
fun CodePanel(link: String, description: String, caption: @Composable () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.backRow.field, RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
            .padding(start = 40.dp, end = 40.dp, top = 12.dp, bottom = 28.dp)
    ) {
        Box(
            Modifier
                .widthIn(max = 280.dp)
                .aspectRatio(1f)
                .background(Color.White, RoundedCornerShape(24.dp))
                .padding(22.dp)
                .semantics { contentDescription = description }
        ) {
            if (link.isNotEmpty()) QrCode(link, Modifier.fillMaxSize(), Ink)
        }
        caption()
    }
}

@Composable
fun ButtonLabel(icon: ImageVector, text: String) {
    Icon(icon, contentDescription = null, modifier = Modifier.padding(end = 10.dp))
    Text(text, style = MaterialTheme.typography.labelLarge)
}

internal fun scanOptions(prompt: String): ScanOptions = ScanOptions()
    .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
    .setPrompt(prompt)
    .setBeepEnabled(false)
    .setCaptureActivity(ScanActivity::class.java)

internal fun Context.shareText(message: String) = startActivity(
    Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, message), null)
)

internal fun Context.clipboardText(): String {
    val clip = getSystemService(ClipboardManager::class.java).primaryClip
    return clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
}
