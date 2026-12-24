package app.tsosu.ui.screens.taskdetail

import app.tsosu.domain.model.Task
import app.tsosu.domain.repository.TaskRepository
import app.tsosu.domain.usecase.DeleteTaskUseCase
import app.tsosu.notification.ReminderScheduler
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TaskDeletionViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = mockk<TaskRepository>()
    private val deleteTask = mockk<DeleteTaskUseCase>()
    private val scheduler = mockk<ReminderScheduler>(relaxed = true)
    private val task = Task(id = "a", title = "買牛奶", description = "全脂")

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        every { repository.getTask("a") } returns flowOf(task)
        coEvery { deleteTask.undo(any()) } answers { Result.success(firstArg()) }
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `undo is offered while the vault is still busy and restores only afterwards`() = runTest(dispatcher) {
        val vaultDone = CompletableDeferred<Unit>()
        coEvery { deleteTask("a") } coAnswers {
            vaultDone.await()
            Result.success(Unit)
        }
        val viewModel = TaskDeletionViewModel(repository, deleteTask, scheduler)
        val events = mutableListOf<TaskDeletionEvent>()
        val collector = launch { viewModel.events.collect { events += it } }
        advanceUntilIdle()

        viewModel.delete("a")
        advanceUntilIdle()
        assertEquals(listOf(TaskDeletionEvent.Deleted(task)), events)

        viewModel.undo(task)
        advanceUntilIdle()
        // Restoring now would let the pending deletion remove the note again.
        coVerify(exactly = 0) { deleteTask.undo(any()) }

        vaultDone.complete(Unit)
        advanceUntilIdle()
        coVerify(exactly = 1) { deleteTask.undo(task) }
        verify { scheduler.cancel("a") }
        verify { scheduler.schedule(task) }
        collector.cancel()
    }

    @Test
    fun `a failed delete withdraws the offer and an early undo restores nothing`() = runTest(dispatcher) {
        val outcome = CompletableDeferred<Result<Unit>>()
        coEvery { deleteTask("a") } coAnswers { outcome.await() }
        val viewModel = TaskDeletionViewModel(repository, deleteTask, scheduler)
        val events = mutableListOf<TaskDeletionEvent>()
        val collector = launch { viewModel.events.collect { events += it } }
        advanceUntilIdle()

        viewModel.delete("a")
        advanceUntilIdle()
        viewModel.undo(task)
        outcome.complete(Result.failure(IllegalStateException("disk full")))
        advanceUntilIdle()

        assertEquals(
            listOf(TaskDeletionEvent.Deleted(task), TaskDeletionEvent.Failed(task)),
            events,
        )
        coVerify(exactly = 0) { deleteTask.undo(any()) }
        // The task is still there, so its reminder must be too.
        verify(exactly = 0) { scheduler.cancel(any()) }
        collector.cancel()
    }
}
