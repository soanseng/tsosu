package app.tsosu.ui.screens.taskdetail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tsosu.domain.model.Task
import app.tsosu.domain.repository.TaskRepository
import app.tsosu.domain.usecase.DeleteTaskUseCase
import app.tsosu.notification.ReminderScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface TaskDeletionEvent {
    val task: Task

    /** [task] as it was, so the UI can offer to put it back. */
    data class Deleted(override val task: Task) : TaskDeletionEvent

    /** Withdraws the [Deleted] sent for the same task: it is still there. */
    data class Failed(override val task: Task) : TaskDeletionEvent
}

/** Single-task deletion with undo, shared by the list swipe, the row menu and the detail sheet. */
@HiltViewModel
class TaskDeletionViewModel @Inject constructor(
    private val taskRepository: TaskRepository,
    private val deleteTaskUseCase: DeleteTaskUseCase,
    private val reminderScheduler: ReminderScheduler,
) : ViewModel() {

    private val _events = MutableSharedFlow<TaskDeletionEvent>()
    val events = _events.asSharedFlow()

    /** The latest deletion — the only one the UI still offers to undo; true once it succeeded. */
    private var deletion: Deferred<Boolean>? = null

    fun delete(taskId: String) {
        deletion = viewModelScope.async {
            val task = taskRepository.getTask(taskId).first() ?: return@async false
            // Announce first: removing the vault note and the calendar event
            // can take seconds, and the undo offer must not wait for them.
            _events.emit(TaskDeletionEvent.Deleted(task))
            val succeeded = deleteTaskUseCase(taskId).isSuccess
            if (succeeded) {
                reminderScheduler.cancel(taskId)
                reminderScheduler.cancelStart(taskId)
            } else {
                _events.emit(TaskDeletionEvent.Failed(task))
            }
            succeeded
        }
    }

    fun undo(task: Task) {
        val pending = deletion ?: return
        viewModelScope.launch {
            // A deletion still in flight would remove the note and event
            // again; a failed one left the task alone, so nothing to restore.
            if (!pending.await()) return@launch
            deleteTaskUseCase.undo(task).onSuccess(reminderScheduler::schedule)
        }
    }
}
