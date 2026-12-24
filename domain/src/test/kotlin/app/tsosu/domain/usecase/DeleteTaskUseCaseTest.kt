package app.tsosu.domain.usecase

import app.tsosu.domain.model.Task
import app.tsosu.domain.repository.TaskRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DeleteTaskUseCaseTest {
    private val taskRepository = mockk<TaskRepository>()

    init {
        every { taskRepository.getTask(any()) } returns flowOf(null)
    }

    private val useCase = DeleteTaskUseCase(taskRepository)

    @Test
    fun `deletes task by id`() = runTest {
        coEvery { taskRepository.deleteTask(any()) } returns Result.success(Unit)

        val result = useCase("task-123")

        assertTrue(result.isSuccess)
        coVerify { taskRepository.deleteTask("task-123") }
    }

    @Test
    fun `propagates repository failure`() = runTest {
        val error = RuntimeException("not found")
        coEvery { taskRepository.deleteTask(any()) } returns Result.failure(error)

        val result = useCase("task-999")

        assertTrue(result.isFailure)
    }

    @Test
    fun `undo restores even a blank-titled task imported from the vault`() = runTest {
        val task = Task(id = "blank", title = "", description = "note")
        coEvery { taskRepository.createTask(any()) } answers { Result.success(firstArg()) }

        assertEquals(task, useCase.undo(task).getOrThrow())
        coVerify { taskRepository.createTask(task) }
    }
}
