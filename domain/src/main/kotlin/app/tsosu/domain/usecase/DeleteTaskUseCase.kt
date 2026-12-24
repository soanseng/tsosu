package app.tsosu.domain.usecase

import app.tsosu.domain.model.Task
import app.tsosu.domain.repository.TaskRepository
import kotlinx.coroutines.flow.first

class DeleteTaskUseCase(
    private val taskRepository: TaskRepository,
    private val calendarCoordinator: TaskCalendarCoordinator? = null,
) {
    suspend operator fun invoke(taskId: String): Result<Unit> {
        val task = taskRepository.getTask(taskId).first()
        val result = taskRepository.deleteTask(taskId)
        if (result.isSuccess) {
            task?.let { calendarCoordinator?.removeEvent(it) }
        }
        return result
    }

    /**
     * Puts a deleted [task] back under its old id, calendar event included.
     * Unlike creating, a blank title is accepted: the vault can import one.
     */
    suspend fun undo(task: Task): Result<Task> =
        taskRepository.createTask(task).map { restored ->
            if (restored.status.isTerminal) {
                restored
            } else {
                calendarCoordinator?.syncTask(restored) ?: restored
            }
        }
}
