package com.msuite.todo

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.msuite.todo.domain.Task
import com.msuite.todo.resources.Res
import com.msuite.todo.resources.ic_check
import com.msuite.todo.resources.mark_done
import com.msuite.todo.resources.mark_undone
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** How long ticking a task plays before it moves to the done section. */
internal const val COMPLETE_MILLIS = 450
private const val DONE_ALPHA = 0.5f
private const val STRIKE_WIDTH = 1.5f
private const val UNSTARRED_ALPHA = 0.8f

/**
 * An open task shows a circle; ticking it fills the circle, strikes the title through and pales the row, while
 * [onDone] waits [COMPLETE_MILLIS] before moving it to the done section. A done task shows only a check mark.
 */
@Composable
internal fun TaskRow(
    task: Task,
    handle: Modifier,
    onOpen: () -> Unit,
    onDone: (Boolean) -> Unit,
    onStar: (Boolean) -> Unit,
) {
    var completing by remember(task.id, task.done) { mutableStateOf(false) }
    val progress by animateFloatAsState(
        if (task.done || completing) 1f else 0f,
        if (completing) tween(COMPLETE_MILLIS) else snap(),
    )
    Row(
        handle.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 12.dp, vertical = 6.dp)
            .graphicsLayer { alpha = 1f - progress * (1f - DONE_ALPHA) },
        verticalAlignment = Alignment.Top,
    ) {
        DoneToggle(task.done, filled = completing) {
            if (task.done) {
                onDone(false)
            } else if (!completing) {
                completing = true
                onDone(true)
            }
        }
        Column(Modifier.weight(1f).padding(vertical = 12.dp)) {
            StruckText(task.title, progress)
            if (task.notes.isNotBlank()) {
                Text(
                    task.notes,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            task.due?.let { Text(dueDateText(it), style = MaterialTheme.typography.labelMedium) }
        }
        StarButton(task.starred, UNSTARRED_ALPHA, onStar)
    }
}

@Composable
private fun DoneToggle(done: Boolean, filled: Boolean, onToggle: () -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    val label = stringResource(if (done) Res.string.mark_undone else Res.string.mark_done)
    IconButton(onClick = onToggle) {
        if (done) {
            Icon(painterResource(Res.drawable.ic_check), label, tint = primary)
        } else {
            Box(
                Modifier.size(22.dp).clip(CircleShape).background(if (filled) primary else Color.Transparent)
                    .border(2.dp, primary, CircleShape).semantics { contentDescription = label },
                contentAlignment = Alignment.Center,
            ) {
                if (filled) {
                    Icon(
                        painterResource(Res.drawable.ic_check),
                        null,
                        Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
        }
    }
}

/** [text] struck through over the first [progress] of its length, line after line. */
@Composable
private fun StruckText(text: String, progress: Float) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val color = MaterialTheme.colorScheme.onSurface
    Text(
        text,
        Modifier.drawWithContent {
            drawContent()
            val lines = layout ?: return@drawWithContent
            var left = (0 until lines.lineCount).sumOf {
                (lines.getLineRight(it) - lines.getLineLeft(it)).toDouble()
            }.toFloat() * progress
            for (line in 0 until lines.lineCount) {
                if (left <= 0f) break
                val start = lines.getLineLeft(line)
                val length = minOf(left, lines.getLineRight(line) - start)
                val y = (lines.getLineTop(line) + lines.getLineBottom(line)) / 2
                drawLine(color, Offset(start, y), Offset(start + length, y), STRIKE_WIDTH.dp.toPx())
                left -= length
            }
        },
        style = MaterialTheme.typography.bodyLarge,
        onTextLayout = { layout = it },
    )
}
