package com.aman4india.backrow.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.aman4india.backrow.ui.theme.backRow
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

data class RadarPeer(val id: String, val name: String, val isConnected: Boolean)

private val RadarHeight = 252.dp
private val PeerWidth = 76.dp
private val PeerAvatar = 50.dp
private const val INNER_RING = 0.54f
private const val OUTER_RING = 1f
private const val FIELD_EDGE = 1.26f
private const val MAX_INNER = 3
private const val MAX_OUTER = 4

/** How many people the radar has room for. */
const val RADAR_CAPACITY = MAX_INNER + MAX_OUTER

/**
 * Who is around, seen from this phone at the bottom centre. People in range sit on the outer ring
 * and move to the inner ring once connected. The rings run past the bottom edge, so the parent clips.
 */
@Composable
fun Radar(
    you: String,
    yourPhotoUri: String?,
    peers: List<RadarPeer>,
    isScanning: Boolean,
    onPeerClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.backRow
    val pulse = scanPulse(isScanning)
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(RadarHeight)
    ) {
        val centerInset = 30.dp
        val outerRadius = minOf(maxWidth / 2 - PeerWidth / 2 + 4.dp, RadarHeight - centerInset - PeerAvatar / 2 - 8.dp)

        Canvas(Modifier.matchParentSize()) {
            val center = Offset(size.width / 2, size.height - centerInset.toPx())
            val reach = outerRadius.toPx()
            listOf(INNER_RING, OUTER_RING, FIELD_EDGE).forEach { ring ->
                drawCircle(colors.fieldLine, reach * ring, center, style = Stroke(1.dp.toPx()))
            }
            drawRipples(center, reach * FIELD_EDGE, pulse, colors.onField)
        }

        val placed = remember(peers) { placeOnRings(peers) }
        placed.forEach { spot ->
            key(spot.peer.id) {
                RadarPerson(spot, outerRadius, centerInset, maxWidth, onPeerClick)
            }
        }

        Avatar(
            id = "you",
            name = you.ifBlank { "You" },
            photoUri = yourPhotoUri,
            size = 60.dp,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}

/** Three rings travelling outwards from [center], fading as they go. */
fun DrawScope.drawRipples(
    center: Offset,
    reach: Float,
    progress: State<Float>?,
    color: Color
) {
    if (progress == null) return
    repeat(3) { index ->
        val phase = (progress.value + index / 3f) % 1f
        drawCircle(
            color = color.copy(alpha = (1f - phase) * 0.16f),
            radius = reach * phase,
            center = center
        )
    }
}

/** Null when nothing should move, so an idle radar costs no frames. */
@Composable
fun scanPulse(active: Boolean): State<Float>? {
    if (!active || !animationsEnabled()) return null
    return rememberInfiniteTransition(label = "scan").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(4_800, easing = LinearEasing), RepeatMode.Restart),
        label = "scan pulse"
    )
}

internal data class RadarSpot(val peer: RadarPeer, val ring: Float, val degrees: Float)

internal fun placeOnRings(peers: List<RadarPeer>): List<RadarSpot> {
    // Ordering by id keeps everyone in the same place while others come and go.
    val (connected, nearby) = peers.sortedBy { it.id }.partition { it.isConnected }
    val inner = connected.take(MAX_INNER)
    val outer = (connected.drop(MAX_INNER) + nearby).take(MAX_OUTER)
    return spread(inner, INNER_RING, 28f, 152f) + spread(outer, OUTER_RING, 12f, 168f)
}

private fun spread(peers: List<RadarPeer>, ring: Float, from: Float, to: Float): List<RadarSpot> {
    val step = (to - from) / peers.size.coerceAtLeast(1)
    return peers.mapIndexed { index, peer -> RadarSpot(peer, ring, to - step * (index + 0.5f)) }
}

@Composable
private fun RadarPerson(
    spot: RadarSpot,
    outerRadius: Dp,
    centerInset: Dp,
    width: Dp,
    onClick: (String) -> Unit
) {
    val colors = MaterialTheme.backRow
    val ring by animateFloatAsState(spot.ring, arrivalSpring(), label = "ring")
    val degrees by animateFloatAsState(spot.degrees, arrivalSpring(), label = "angle")
    val arrival = remember { Animatable(0f) }
    LaunchedEffect(Unit) { arrival.animateTo(1f, arrivalSpring()) }

    val density = LocalDensity.current
    val peer = spot.peer
    val description = "${peer.name}, ${if (peer.isConnected) "connected" else "in range"}"
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .offset {
                with(density) {
                    val radians = degrees * PI.toFloat() / 180f
                    val radius = outerRadius.toPx() * ring
                    IntOffset(
                        x = (width.toPx() / 2 + radius * cos(radians) - PeerWidth.toPx() / 2).roundToInt(),
                        y = (RadarHeight.toPx() - centerInset.toPx() - radius * sin(radians) - PeerAvatar.toPx() / 2)
                            .roundToInt()
                    )
                }
            }
            .graphicsLayer {
                scaleX = arrival.value
                scaleY = arrival.value
                alpha = arrival.value.coerceIn(0f, 1f)
            }
            .width(PeerWidth)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false, color = colors.onField, radius = PeerWidth / 2)
            ) { onClick(peer.id) }
            .clearAndSetSemantics {
                contentDescription = description
                onClick("Open chat") { onClick(peer.id); true }
            }
    ) {
        Avatar(id = peer.id, name = peer.name, size = PeerAvatar, isLive = peer.isConnected)
        Text(
            text = peer.name.substringBefore(' '),
            style = MaterialTheme.typography.labelMedium,
            color = colors.onField,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
