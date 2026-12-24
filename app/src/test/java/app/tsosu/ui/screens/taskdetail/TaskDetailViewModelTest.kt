package app.tsosu.ui.screens.taskdetail

import app.tsosu.domain.model.Task
import app.tsosu.domain.repository.ProjectRepository
import app.tsosu.domain.repository.TaskRepository
import app.tsosu.domain.usecase.UpdateTaskUseCase
import app.tsosu.notification.ReminderScheduler
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.Instant
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TaskDetailViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val stored = MutableStateFlow<Task?>(
        Task(id = "a", title = "報告", description = "舊筆記", updatedAt = Instant.fromEpochMilliseconds(1)),
    )
    private val repository = mockk<TaskRepository> { every { getTask("a") } returns stored }
    private val projects = mockk<ProjectRepository> { every { getAllProjects() } returns flowOf(emptyList()) }

    @BeforeEach
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = TaskDetailViewModel(
        repository,
        mockk<UpdateTaskUseCase>(),
        mockk<ReminderScheduler>(relaxed = true),
        projects,
    )

    @Test
    fun `a background write does not wipe notes being typed`() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.loadTask("a")
        advanceUntilIdle()

        viewModel.onDescriptionChange("舊筆記，加一句")
        stored.value = stored.value!!.copy(updatedAt = Instant.fromEpochMilliseconds(2))
        advanceUntilIdle()

        assertEquals("舊筆記，加一句", viewModel.state.value.description)

        viewModel.discardChanges()
        assertEquals("舊筆記", viewModel.state.value.description)
    }

    @Test
    fun `closing keeps edits, but not after Cancel or when nothing changed`() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.loadTask("a")
        advanceUntilIdle()
        assertNull(viewModel.unsavedDraft())

        viewModel.onDescriptionChange("新筆記")
        assertEquals("新筆記", viewModel.unsavedDraft()?.description)

        viewModel.discardChanges()
        assertNull(viewModel.unsavedDraft())
    }

    @Test
    fun `closing with a blanked title keeps the old title and the other edits`() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.loadTask("a")
        advanceUntilIdle()

        viewModel.onTitleChange(" ")
        assertNull(viewModel.unsavedDraft())

        viewModel.onDescriptionChange("新筆記")
        val draft = viewModel.unsavedDraft()!!
        assertEquals("報告", draft.title)
        assertEquals("新筆記", draft.description)
    }

    @Test
    fun `without a draft an outside edit shows up`() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.loadTask("a")
        advanceUntilIdle()

        stored.value = stored.value!!.copy(description = "Obsidian 改的")
        advanceUntilIdle()

        assertEquals("Obsidian 改的", viewModel.state.value.description)
    }
}
