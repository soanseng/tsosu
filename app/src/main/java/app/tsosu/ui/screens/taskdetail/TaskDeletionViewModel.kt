package app.tsosu.ui.screens.taskdetail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tsosu.domain.model.Task
import app.tsosu.domain.repository.TaskRepository
import app.tsosu.domain.usecase.DeleteTaskUseCase
import app.tsosu.notification.ReminderScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Single-task deletion with undo, shared by the list swipe, the row menu and the detail sheet. */
@HiltViewModel
class TaskDeletionViewModel @Inject constructor(
    private val taskRepository: TaskRepository,
    private val deleteTaskUseCase: DeleteTaskUseCase,
    private val reminderScheduler: ReminderScheduler,
) : ViewModel() {

    private val _deleted = MutableSharedFlow<Task>()

    /** Each deleted task as it was, so the UI can offer to put it back. */
    val deleted = _deleted.asSharedFlow()

    private var deletion: Job? = null

    fun delete(taskId: String) {
        val previous = deletion
        deletion = viewModelScope.launch {
            val task = taskRepository.getTask(taskId).first() ?: return@launch
            // Announce first: removing the vault note and the calendar event
            // can take seconds, and the undo offer must not wait for them.
            _deleted.emit(task)
            deleteTaskUseCase(taskId)
            reminderScheduler.cancel(taskId)
            reminderScheduler.cancelStart(taskId)
            previous?.join()
        }
    }

    fun undo(task: Task) {
        val pending = deletion
        viewModelScope.launch {
            // A deletion still in flight would remove the note and event again.
            pending?.join()
            deleteTaskUseCase.undo(task).onSuccess(reminderScheduler::schedule)
        }
    }
}
