@file:OptIn(ExperimentalFoundationApi::class)

package com.aman4india.backrow.ui.conversation

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.webkit.MimeTypeMap
import android.widget.MediaController
import android.widget.Toast
import android.widget.VideoView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.aman4india.backrow.data.media.MediaStorage
import com.aman4india.backrow.domain.model.MessageType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun MediaContent(content: String, type: MessageType, modifier: Modifier = Modifier) {
    if (content.isBlank()) {
        Text("This attachment is no longer available", style = MaterialTheme.typography.bodyMedium, modifier = modifier)
        return
    }
    when (type) {
        MessageType.TEXT -> Unit
        MessageType.IMAGE -> ImageContent(content, modifier)
        MessageType.VIDEO -> VideoContent(content, modifier)
        MessageType.AUDIO -> AudioContent(content, modifier)
        MessageType.FILE -> FileContent(content, modifier)
    }
}

@Composable
private fun ImageContent(content: String, modifier: Modifier) {
    var expanded by remember { mutableStateOf(false) }
    AsyncImage(
        model = content,
        contentDescription = "Photo",
        contentScale = ContentScale.Crop,
        modifier = modifier
            .width(248.dp)
            .aspectRatio(4f / 3f)
            .clip(MediaShape)
            .background(Color.Black.copy(alpha = 0.12f))
            .combinedClickable(onClickLabel = "View photo", onLongClick = LocalLongPress.current) { expanded = true }
    )
    if (expanded) {
        FullScreen(onClose = { expanded = false }) {
            AsyncImage(content, contentDescription = "Photo", modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun VideoContent(content: String, modifier: Modifier) {
    val context = LocalContext.current
    var playing by remember { mutableStateOf(false) }
    var frame by remember(content) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(content) { frame = firstFrame(context, content) }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .width(248.dp)
            .aspectRatio(4f / 3f)
            .clip(MediaShape)
            .background(Color(0xFF14163A))
            .combinedClickable(onClickLabel = "Play video", onLongClick = LocalLongPress.current) { playing = true }
    ) {
        frame?.let {
            Image(it.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Icon(
            Icons.Rounded.PlayArrow,
            contentDescription = "Video",
            tint = Color(0xFF14163A),
            modifier = Modifier
                .size(52.dp)
                .background(Color.White, CircleShape)
                .padding(10.dp)
        )
    }
    if (playing) {
        FullScreen(onClose = { playing = false }) {
            AndroidView(
                factory = { viewContext ->
                    VideoView(viewContext).apply {
                        setMediaController(MediaController(viewContext).also { it.setAnchorView(this) })
                        setOnPreparedListener { start() }
                        setVideoURI(Uri.parse(content))
                    }
                },
                onRelease = { it.stopPlayback() },
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
            )
        }
    }
}

private suspend fun firstFrame(context: Context, uri: String): Bitmap? = withContext(Dispatchers.IO) {
    runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, Uri.parse(uri))
            retriever.getFrameAtTime(0)
        } finally {
            retriever.release()
        }
    }.getOrNull()
}

@Composable
private fun FullScreen(onClose: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .systemBarsPadding()
        ) {
            content()
            IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopEnd)) {
                Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
            }
        }
    }
}

@Composable
private fun AudioContent(content: String, modifier: Modifier) {
    val context = LocalContext.current
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }

    DisposableEffect(content) {
        onDispose {
            player?.release()
            player = null
        }
    }
    LaunchedEffect(isPlaying) {
        while (isPlaying) {
            player?.let { progress = it.currentPosition / it.duration.coerceAtLeast(1).toFloat() }
            delay(100)
        }
    }

    fun toggle() {
        val current = player
        if (current == null) {
            // Prepared off the main thread; playback starts when it's ready.
            val created = MediaPlayer()
            runCatching {
                created.setDataSource(context, Uri.parse(content))
                created.setOnPreparedListener { it.start(); isPlaying = true }
                created.setOnCompletionListener { isPlaying = false; progress = 0f }
                created.setOnErrorListener { failed, _, _ ->
                    failed.release()
                    player = null
                    isPlaying = false
                    context.toast("This audio can't be played")
                    true
                }
                created.prepareAsync()
                player = created
            }.onFailure {
                created.release()
                context.toast("This audio can't be played")
            }
        } else if (isPlaying) {
            current.pause()
            isPlaying = false
        } else {
            current.start()
            isPlaying = true
        }
    }

    val color = LocalContentColor.current
    val shown by animateFloatAsState(progress, tween(100, easing = LinearEasing), label = "audio progress")
    Row(
        modifier = modifier.width(248.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        IconButton(onClick = ::toggle) {
            AnimatedContent(
                isPlaying,
                transitionSpec = { scaleIn() togetherWith scaleOut() },
                label = "play or pause"
            ) { playing ->
                Icon(
                    if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (playing) "Pause audio" else "Play audio",
                    modifier = Modifier.size(30.dp)
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(end = 10.dp)) {
            Text(
                MediaStorage.originalName(content),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .drawBehind {
                        val corner = CornerRadius(size.height / 2)
                        drawRoundRect(color.copy(alpha = 0.28f), cornerRadius = corner)
                        drawRoundRect(color, size = Size(size.width * shown, size.height), cornerRadius = corner)
                    }
            )
        }
    }
}

@Composable
private fun FileContent(content: String, modifier: Modifier) {
    val context = LocalContext.current
    Row(
        modifier = modifier
            .clip(MediaShape)
            .combinedClickable(onClickLabel = "Open file", onLongClick = LocalLongPress.current) { context.openFile(content) }
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(Icons.Rounded.Description, contentDescription = "File", modifier = Modifier.size(28.dp))
        Text(
            MediaStorage.originalName(content),
            style = MaterialTheme.typography.titleSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private val MediaShape = RoundedCornerShape(14.dp)

private fun Context.openFile(content: String) {
    val uri = Uri.parse(content)
    val mime = MimeTypeMap.getSingleton()
        .getMimeTypeFromExtension(uri.lastPathSegment.orEmpty().substringAfterLast('.', "").lowercase())
    val shared = runCatching { FileProvider.getUriForFile(this, "$packageName.files", File(uri.path.orEmpty())) }
        .getOrNull() ?: return toast("This file is no longer available")
    try {
        startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(shared, mime ?: "*/*")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        )
    } catch (_: ActivityNotFoundException) {
        toast("No app on this phone can open this file")
    }
}

private fun Context.toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
