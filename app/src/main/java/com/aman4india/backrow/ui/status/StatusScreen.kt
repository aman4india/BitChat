@file:OptIn(ExperimentalMaterial3Api::class)

package com.aman4india.backrow.ui.status

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aman4india.backrow.domain.model.Status
import com.aman4india.backrow.ui.components.Avatar
import com.aman4india.backrow.ui.components.FieldTopBar
import com.aman4india.backrow.ui.components.arrivalSpring
import com.aman4india.backrow.ui.components.avatarColor
import com.aman4india.backrow.ui.components.formatAgo
import com.aman4india.backrow.ui.report.ReportSheet
import com.aman4india.backrow.ui.report.ReportTarget
import com.aman4india.backrow.ui.report.toReportTarget
import com.aman4india.backrow.ui.theme.backRow

@Composable
fun StatusScreen(onBack: () -> Unit, viewModel: StatusViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var reporting by rememberSaveable { mutableStateOf<ReportTarget?>(null) }
    StatusContent(state, onBack, viewModel::post, viewModel::delete, onReport = { reporting = it })
    reporting?.let { ReportSheet(it, onDismiss = { reporting = null }) }
}

@Composable
fun StatusContent(
    state: StatusState,
    onBack: () -> Unit,
    onPost: (String) -> Unit = {},
    onDelete: (String) -> Unit = {},
    onReport: (ReportTarget) -> Unit = {}
) {
    var composing by rememberSaveable { mutableStateOf(false) }
    var viewingUserId by rememberSaveable { mutableStateOf<String?>(null) }
    val threads = listOfNotNull(state.mine) + state.others
    val viewing = threads.find { it.userId == viewingUserId && it.statuses.isNotEmpty() }

    Box {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = { FieldTopBar("Status", onBack) },
            floatingActionButton = {
                ExtendedFloatingActionButton(
                    onClick = { composing = true },
                    icon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                    text = { Text("Post status", style = MaterialTheme.typography.labelLarge) },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            }
        ) { padding ->
            LazyColumn(
                contentPadding = PaddingValues(top = 12.dp, bottom = padding.calculateBottomPadding() + 96.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = padding.calculateTopPadding())
            ) {
                state.mine?.let { mine ->
                    item(key = "mine") {
                        StatusRow(mine) { if (mine.statuses.isEmpty()) composing = true else viewingUserId = mine.userId }
                    }
                }
                items(state.others, key = { it.userId }) { thread ->
                    StatusRow(thread, Modifier.animateItem()) { viewingUserId = thread.userId }
                }
                if (!state.isLoading && state.others.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            "When people in range post a status, it shows up here for a day.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 40.dp, vertical = 36.dp)
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = viewing != null,
            enter = scaleIn(arrivalSpring(), initialScale = 0.85f) + fadeIn(),
            exit = scaleOut(targetScale = 0.9f) + fadeOut()
        ) {
            // Keeps showing the last thread while the viewer animates out.
            var shown by remember { mutableStateOf(viewing) }
            if (viewing != null) shown = viewing
            shown?.let { thread ->
                StatusViewer(
                    thread,
                    onClose = { viewingUserId = null },
                    onDelete = onDelete,
                    onReport = {
                        viewingUserId = null
                        onReport(it.toReportTarget(thread.name))
                    }
                )
            }
        }
    }

    if (composing) {
        ComposeSheet(
            onPost = {
                onPost(it)
                composing = false
            },
            onDismiss = { composing = false }
        )
    }
}

@Composable
private fun StatusRow(thread: StatusThread, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 80.dp)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        val ring = MaterialTheme.colorScheme.primary
        Avatar(
            id = if (thread.isMine) "you" else thread.userId,
            name = thread.name,
            photoUri = thread.photoUri,
            size = 60.dp,
            modifier = Modifier.drawBehind { drawStatusRing(thread.statuses.size, ring) }
        )
        Column(Modifier.weight(1f)) {
            Text(if (thread.isMine) "Your status" else thread.name, style = MaterialTheme.typography.titleMedium)
            Text(
                text = thread.statuses.lastOrNull()?.let { formatAgo(it.createdAt) } ?: "Tap to post one",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** One arc for each status. */
private fun DrawScope.drawStatusRing(count: Int, color: Color) {
    if (count == 0) return
    val stroke = 2.5.dp.toPx()
    val gap = if (count == 1) 0f else minOf(12f, 180f / count)
    val sweep = 360f / count - gap
    repeat(count) { index ->
        drawArc(
            color = color,
            startAngle = -90f + gap / 2 + index * (sweep + gap),
            sweepAngle = sweep,
            useCenter = false,
            topLeft = Offset(stroke / 2, stroke / 2),
            size = Size(size.width - stroke, size.height - stroke),
            style = Stroke(stroke)
        )
    }
}

@Composable
private fun StatusViewer(thread: StatusThread, onClose: () -> Unit, onDelete: (String) -> Unit, onReport: (Status) -> Unit) {
    var index by rememberSaveable(thread.userId) { mutableIntStateOf(0) }
    val current = index.coerceAtMost(thread.statuses.lastIndex)
    val status = thread.statuses[current]
    val progress = remember { Animatable(0f) }
    var held by remember { mutableStateOf(false) }
    val close by rememberUpdatedState(onClose)
    val lastIndex by rememberUpdatedState(thread.statuses.lastIndex)

    fun next() = if (index < lastIndex) index++ else close()
    fun previous() {
        if (index > 0) index--
    }

    BackHandler(onBack = onClose)
    LaunchedEffect(status.id) { progress.snapTo(0f) }
    LaunchedEffect(status.id, held) {
        if (held) return@LaunchedEffect
        // Longer statuses stay up longer.
        val total = 3_000 + status.text.length * 45
        progress.animateTo(1f, tween((total * (1f - progress.value)).toInt(), easing = LinearEasing))
        next()
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(if (thread.isMine) MaterialTheme.backRow.field else avatarColor(thread.userId))
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        held = true
                        tryAwaitRelease()
                        held = false
                    },
                    onLongPress = {},
                    onTap = { if (it.x < size.width * 0.3f) previous() else next() }
                )
            }
            .semantics { onClick("Next status") { next(); true } }
            .systemBarsPadding()
    ) {
        Column {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                repeat(thread.statuses.size) { segment ->
                    Box(
                        Modifier
                            .weight(1f)
                            .height(4.dp)
                            .drawBehind {
                                val corner = CornerRadius(size.height / 2)
                                val filled = if (segment < current) 1f else if (segment == current) progress.value else 0f
                                drawRoundRect(Color.White.copy(alpha = 0.35f), cornerRadius = corner)
                                drawRoundRect(Color.White, size = Size(size.width * filled, size.height), cornerRadius = corner)
                            }
                    )
                }
            }
            Row(Modifier.padding(start = 20.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (thread.isMine) "Your status" else thread.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White
                    )
                    Text(formatAgo(status.createdAt), style = MaterialTheme.typography.bodySmall, color = Color.White)
                }
                if (thread.isMine) {
                    IconButton(onClick = { onDelete(status.id) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete status", tint = Color.White)
                    }
                } else {
                    IconButton(onClick = { onReport(status) }) {
                        Icon(Icons.Rounded.Flag, contentDescription = "Report status", tint = Color.White)
                    }
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
                }
            }
        }
        AnimatedContent(
            targetState = status,
            contentKey = Status::id,
            transitionSpec = { (scaleIn(initialScale = 0.92f) + fadeIn()) togetherWith fadeOut() },
            label = "status",
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(horizontal = 28.dp)
        ) {
            Text(
                it.text,
                style = if (it.text.length > 90) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.displaySmall,
                color = Color.White
            )
        }
    }
}

@Composable
private fun ComposeSheet(onPost: (String) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            Modifier
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("Post a status", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(Status.MAX_LENGTH) },
                label = { Text("What's happening around you?") },
                supportingText = { Text("People in range can see it for a day. ${Status.MAX_LENGTH - text.length} characters left.") },
                minLines = 3,
                shape = RoundedCornerShape(16.dp),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = { onPost(text) },
                enabled = text.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
            ) {
                Text("Post status")
            }
        }
    }
}
