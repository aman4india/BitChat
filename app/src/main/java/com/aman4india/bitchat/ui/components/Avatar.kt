package com.aman4india.bitchat.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.aman4india.bitchat.ui.theme.AvatarColors
import com.aman4india.bitchat.ui.theme.bitChat

fun avatarColor(id: String): Color = AvatarColors[Math.floorMod(id.hashCode(), AvatarColors.size)]

fun initials(name: String): String {
    val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return words.take(2).joinToString("") { it.substring(0, Character.charCount(it.codePointAt(0))) }.uppercase()
}

/**
 * A person or group. The marigold ring draws itself on when [isLive], meaning there is an open
 * link to that phone. Decorative: whoever uses it puts the name next to it.
 */
@Composable
fun Avatar(
    id: String,
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    photoUri: String? = null,
    isGroup: Boolean = false,
    isLive: Boolean = false
) {
    val ring by animateFloatAsState(if (isLive) 1f else 0f, arrivalSpring(), label = "live ring")
    val live = MaterialTheme.bitChat.live
    Box(
        modifier = modifier
            .size(size)
            .drawBehind {
                if (ring <= 0f) return@drawBehind
                val stroke = 2.5.dp.toPx()
                drawArc(
                    color = live,
                    startAngle = -90f,
                    sweepAngle = 360f * ring.coerceAtMost(1f),
                    useCenter = false,
                    topLeft = Offset(stroke / 2, stroke / 2),
                    size = Size(this.size.width - stroke, this.size.height - stroke),
                    style = Stroke(stroke)
                )
            }
            .padding(4.dp)
            .clip(CircleShape)
            .background(avatarColor(id)),
        contentAlignment = Alignment.Center
    ) {
        if (isGroup) {
            Icon(
                Icons.Rounded.Group,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(size * 0.46f)
            )
        } else {
            // Sized from the circle, not the reader's font size, so it always fits.
            val fontSize = with(LocalDensity.current) { (size * 0.34f).toSp() }
            Text(
                text = initials(name),
                color = Color.White,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = fontSize, fontWeight = FontWeight.Bold),
                maxLines = 1
            )
        }
        if (photoUri != null) {
            AsyncImage(
                model = photoUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
