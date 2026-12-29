package com.aman4india.bitchat.ui.friend

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import kotlin.math.floor

/** Always dark on light, also in the dark theme, because many scanners can't read it inverted. */
@Composable
fun QrCode(text: String, modifier: Modifier = Modifier, color: Color = Color.Black) {
    val code = remember(text) { qrMatrix(text) }
    Canvas(modifier) {
        // Whole pixels, or thin lines show between the squares.
        val cell = floor(size.minDimension / code.width).coerceAtLeast(1f)
        val start = Offset((size.width - cell * code.width) / 2, (size.height - cell * code.height) / 2)
        for (y in 0 until code.height) for (x in 0 until code.width) {
            if (code[x, y]) drawRect(color, start + Offset(x * cell, y * cell), Size(cell, cell))
        }
    }
}

internal fun qrMatrix(text: String): BitMatrix = QRCodeWriter().encode(
    text,
    BarcodeFormat.QR_CODE,
    0,
    0,
    // The screen draws the empty border itself.
    mapOf(EncodeHintType.MARGIN to 0)
)
