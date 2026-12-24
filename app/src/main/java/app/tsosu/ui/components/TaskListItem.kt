package app.tsosu.ui.components

import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.tsosu.R
import app.tsosu.domain.model.Priority
import app.tsosu.domain.model.Task
import app.tsosu.domain.model.TaskStatus
import app.tsosu.ui.util.UxHintPreferences
import app.tsosu.ui.util.rememberHaptic
import app.tsosu.ui.util.descriptionExcerpt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

/** How far across the row a slow drag must travel before letting go commits it. */
private const val SWIPE_COMMIT_FRACTION = 0.4f

/** A swiped row still listed after this long was not changed: the action failed. */
private const val SWIPE_FAILED_AFTER_MS = 1_500L

/**
 * One task row. Passing [onDelete] turns on the swipes: left deletes, right
 * completes. Deleting is not confirmed here, so the caller must offer undo.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskListItem(
    task: Task,
    onToggleDone: (String) -> Unit,
    onStatusChange: (String, TaskStatus) -> Unit = { _, _ -> },
    onClick: (Task) -> Unit,
    onDelete: ((String) -> Unit)? = null,
    onSetFocus: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    if (onDelete == null) {
        TaskListItemContent(
            task = task,
            onToggleDone = onToggleDone,
            onStatusChange = onStatusChange,
            onClick = onClick,
            onDelete = null,
            onSetFocus = onSetFocus,
            modifier = modifier,
        )
        return
    }

    val haptic = rememberHaptic()
    val density = LocalDensity.current
    // Not saveable: a row brought back by undo must not return swiped away.
    // Keyed on updatedAt so a recurring task, which stays in the list after
    // being completed, settles back into place.
    val dismissState = remember(task.id, task.updatedAt) {
        SwipeToDismissBoxState(
            initialValue = SwipeToDismissBoxValue.Settled,
            density = density,
            positionalThreshold = { it * SWIPE_COMMIT_FRACTION },
        )
    }
    val currentOnToggleDone by rememberUpdatedState(onToggleDone)
    val currentOnDelete by rememberUpdatedState(onDelete)
    // Acts on the settled value: confirmValueChange can run twice per swipe,
    // which would toggle a task done and straight back.
    LaunchedEffect(dismissState, dismissState.currentValue) {
        when (dismissState.currentValue) {
            SwipeToDismissBoxValue.StartToEnd -> {
                haptic.confirm()
                currentOnToggleDone(task.id)
            }
            SwipeToDismissBoxValue.EndToStart -> {
                haptic.reject()
                currentOnDelete(task.id)
            }
            SwipeToDismissBoxValue.Settled -> return@LaunchedEffect
        }
        delay(SWIPE_FAILED_AFTER_MS)
        dismissState.reset()
    }

    SwipeToDismissBox(
        state = dismissState,
        modifier = modifier,
        backgroundContent = { SwipeBackground(dismissState) },
        enableDismissFromStartToEnd = !task.status.isTerminal,
        enableDismissFromEndToStart = true,
    ) {
        TaskListItemContent(
            task = task,
            onToggleDone = onToggleDone,
            onStatusChange = onStatusChange,
            onClick = onClick,
            onDelete = onDelete,
            onSetFocus = onSetFocus,
        )
    }
}

/** Names the action behind the row; takes its color once letting go would commit it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeBackground(state: SwipeToDismissBoxState) {
    val direction = state.dismissDirection
    if (direction == SwipeToDismissBoxValue.Settled) return

    val colors = MaterialTheme.colorScheme
    val deleting = direction == SwipeToDismissBoxValue.EndToStart
    val armed = state.targetValue == direction
    val containerColor by animateColorAsState(
        targetValue = when {
            !armed -> colors.surfaceContainerHighest
            deleting -> colors.error
            else -> colors.primaryContainer
        },
        label = "swipeContainer",
    )
    val contentColor = when {
        !armed -> colors.onSurfaceVariant
        deleting -> colors.onError
        else -> colors.onPrimaryContainer
    }
    Row(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(16.dp))
            .background(containerColor)
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(
            8.dp,
            if (deleting) Alignment.End else Alignment.Start,
        ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (deleting) Icons.Default.Delete else Icons.Default.Done,
            contentDescription = null,
            tint = contentColor,
        )
        Text(
            text = stringResource(
                if (deleting) R.string.task_detail_delete_action else R.string.swipe_done,
            ),
            style = MaterialTheme.typography.labelLarge,
            color = contentColor,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TaskListItemContent(
    task: Task,
    onToggleDone: (String) -> Unit,
    onStatusChange: (String, TaskStatus) -> Unit,
    onClick: (Task) -> Unit,
    onDelete: ((String) -> Unit)?,
    onSetFocus: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val haptic = rememberHaptic()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val uxHintPreferences = remember { UxHintPreferences(context) }
    val hintShown by uxHintPreferences.statusLongPressHintShown.collectAsState(initial = true)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    var showStatusMenu by remember { mutableStateOf(false) }
    var showActionMenu by remember { mutableStateOf(false) }

    val cornerRadius by animateDpAsState(
        targetValue = if (isPressed) 8.dp else 16.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "cornerRadius",
    )

    val targetColor = when {
        task.status.isTerminal -> MaterialTheme.colorScheme.secondaryContainer
        task.priority != Priority.NONE -> Color(task.priority.color).copy(alpha = 0.08f)
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val containerColor by animateColorAsState(
        targetValue = targetColor,
        label = "containerColor",
    )

    val overdue = isOverdue(task)
    val todayStr = stringResource(R.string.detail_today)
    val tomorrowStr = stringResource(R.string.detail_tomorrow)
    val noDateStr = stringResource(R.string.detail_no_date)

    Card(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    haptic.tick()
                    onClick(task)
                },
                onLongClick = {
                    haptic.longPress()
                    showActionMenu = true
                },
            ),
        shape = RoundedCornerShape(cornerRadius),
        colors = CardDefaults.cardColors(containerColor = containerColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusIconButton(
                status = task.status,
                onTap = {
                    if (!task.done) haptic.confirm() else haptic.tick()
                    onToggleDone(task.id)
                    if (!hintShown) {
                        Toast.makeText(
                            context,
                            context.getString(R.string.hint_long_press_status),
                            Toast.LENGTH_SHORT,
                        ).show()
                        scope.launch {
                            uxHintPreferences.markStatusLongPressHintShown()
                        }
                    }
                },
                onLongPress = {
                    haptic.longPress()
                    showStatusMenu = true
                },
            )

            DropdownMenu(
                expanded = showActionMenu,
                onDismissRequest = { showActionMenu = false },
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.task_view)) },
                    onClick = {
                        showActionMenu = false
                        haptic.tick()
                        onClick(task)
                    },
                )
                if (onSetFocus != null && !task.isFocus) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.task_set_focus_today)) },
                        onClick = {
                            showActionMenu = false
                            haptic.tick()
                            onSetFocus(task.id)
                        },
                    )
                }
                if (onDelete != null) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(R.string.task_detail_delete_action),
                                color = MaterialTheme.colorScheme.error,
                            )
                        },
                        onClick = {
                            showActionMenu = false
                            haptic.reject()
                            onDelete(task.id)
                        },
                    )
                }
            }

            DropdownMenu(
                expanded = showStatusMenu,
                onDismissRequest = { showStatusMenu = false },
            ) {
                TaskStatus.entries.forEach { status ->
                    DropdownMenuItem(
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = status.icon(),
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                    tint = status.iconTint(),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(status.displayName())
                            }
                        },
                        onClick = {
                            haptic.tick()
                            showStatusMenu = false
                            onStatusChange(task.id, status)
                        },
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = task.title,
                        style = MaterialTheme.typography.bodyLarge,
                        textDecoration = if (task.status.isTerminal) TextDecoration.LineThrough else null,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (overdue) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.detail_overdue),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onError,
                            modifier = Modifier
                                .background(
                                    MaterialTheme.colorScheme.error,
                                    RoundedCornerShape(4.dp),
                                )
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    }
                }
                val excerpt = remember(task.description) { descriptionExcerpt(task.description) }
                if (excerpt.isNotEmpty()) {
                    Text(
                        text = excerpt,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val details = buildDetailString(task, todayStr, tomorrowStr, noDateStr)
                if (details.isNotEmpty()) {
                    Text(
                        text = details,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (overdue) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                    )
                }
            }

            Spacer(Modifier.width(4.dp))

            Text(
                text = task.energyLevel.emoji,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StatusIconButton(
    status: TaskStatus,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .semantics { role = Role.Button }
            .combinedClickable(
                onClick = onTap,
                onLongClick = onLongPress,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = status.icon(),
            contentDescription = status.displayName(),
            tint = status.iconTint(),
            modifier = Modifier.size(24.dp),
        )
    }
}

fun TaskStatus.icon(): ImageVector = when (this) {
    TaskStatus.TODO -> Icons.Default.RadioButtonUnchecked
    TaskStatus.IN_PROGRESS -> Icons.Default.HourglassTop
    TaskStatus.ON_HOLD -> Icons.Default.PauseCircle
    TaskStatus.PLANNED -> Icons.Default.Schedule
    TaskStatus.DONE -> Icons.Default.CheckCircle
    TaskStatus.CANCELLED -> Icons.Default.Cancel
}

@Composable
fun TaskStatus.iconTint(): Color = when (this) {
    TaskStatus.TODO -> MaterialTheme.colorScheme.onSurfaceVariant
    TaskStatus.IN_PROGRESS -> MaterialTheme.colorScheme.primary
    TaskStatus.ON_HOLD -> MaterialTheme.colorScheme.tertiary
    TaskStatus.PLANNED -> MaterialTheme.colorScheme.secondary
    TaskStatus.DONE -> MaterialTheme.colorScheme.primary
    TaskStatus.CANCELLED -> MaterialTheme.colorScheme.error
}

@Composable
fun TaskStatus.displayName(): String = when (this) {
    TaskStatus.TODO -> stringResource(R.string.status_todo)
    TaskStatus.IN_PROGRESS -> stringResource(R.string.status_in_progress)
    TaskStatus.ON_HOLD -> stringResource(R.string.status_on_hold)
    TaskStatus.PLANNED -> stringResource(R.string.status_planned)
    TaskStatus.DONE -> stringResource(R.string.status_done)
    TaskStatus.CANCELLED -> stringResource(R.string.status_cancelled)
}

private fun buildDetailString(
    task: Task,
    todayStr: String,
    tomorrowStr: String,
    noDateStr: String,
): String {
    val parts = mutableListOf<String>()
    task.dueDate?.let { due ->
        val now = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
        val today = now.date
        val tomorrow = today.plus(1, DateTimeUnit.DAY)
        val dueDate = due.date
        parts += when (dueDate) {
            today -> todayStr
            tomorrow -> tomorrowStr
            else -> "${due.monthNumber}/${due.dayOfMonth}"
        }
    } ?: run {
        parts += noDateStr
    }
    task.estimatedMinutes?.let { min ->
        parts += "${min}m"
    }
    return parts.joinToString(" \u00B7 ")
}

private fun isOverdue(task: Task): Boolean {
    val due = task.dueDate ?: return false
    if (task.status.isTerminal) return false
    // Date-based: a task due today is never overdue, whatever the time —
    // Quick-Add habits default to today 00:00 and must not wear the pill.
    val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
    return due.date < today
}
