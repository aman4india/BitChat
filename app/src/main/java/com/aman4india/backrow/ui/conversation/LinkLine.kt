package com.aman4india.backrow.ui.conversation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.unit.dp
import com.aman4india.backrow.ui.components.animationsEnabled
import com.aman4india.backrow.ui.theme.backRow

/**
 * The connection to the other phone, drawn along the bottom of the chat header. It is open in the
 * middle while they are out of range, runs as dashes while connecting, and closes into a solid
 * marigold line once messages can flow. The header says the same in words.
 */
@Composable
fun LinkLine(link: LinkState, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.backRow
    val reach by animateFloatAsState(
        targetValue = when (link) {
            LinkState.OUT_OF_RANGE -> 0.22f
            LinkState.IN_RANGE -> 0.4f
            LinkState.CONNECTING -> 0.46f
            LinkState.CONNECTED -> 0.5f
        },
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 120f),
        label = "reach"
    )
    val color by animateColorAsState(
        if (link == LinkState.CONNECTED) colors.live else colors.onField.copy(alpha = 0.45f),
        tween(500),
        label = "link colour"
    )
    val march = if (link == LinkState.CONNECTING && animationsEnabled()) {
        rememberInfiniteTransition(label = "connecting").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(500, easing = LinearEasing)),
            label = "march"
        )
    } else {
        null
    }

    Canvas(
        modifier
            .fillMaxWidth()
            .background(colors.field)
            .height(3.dp)
    ) {
        val y = size.height / 2
        val dash = 10.dp.toPx()
        val effect = if (link == LinkState.CONNECTING) {
            PathEffect.dashPathEffect(floatArrayOf(dash, dash), -(march?.value ?: 0f) * dash * 2)
        } else {
            null
        }
        val stroke = size.height
        drawLine(color, Offset(0f, y), Offset(size.width * reach, y), stroke, pathEffect = effect)
        drawLine(color, Offset(size.width, y), Offset(size.width * (1f - reach), y), stroke, pathEffect = effect)
    }
}
