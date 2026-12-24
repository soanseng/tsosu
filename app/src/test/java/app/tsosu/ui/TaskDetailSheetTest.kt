package app.tsosu.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.tsosu.domain.model.Task
import app.tsosu.domain.repository.ProjectRepository
import app.tsosu.domain.repository.TaskRepository
import app.tsosu.domain.usecase.UpdateTaskUseCase
import app.tsosu.ui.screens.taskdetail.TaskDetailSheet
import app.tsosu.ui.screens.taskdetail.TaskDetailViewModel
import app.tsosu.ui.theme.TsosuTheme
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Short screen: the edit form is far taller than the sheet, as with a keyboard open. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h500dp-420dpi")
class TaskDetailSheetTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val stored = MutableStateFlow<Task?>(Task(id = "a", title = "Report", description = "Old note"))
    private var diskFull = false
    private val updateTask = mockk<UpdateTaskUseCase> {
        coEvery { this@mockk.invoke(any()) } answers {
            if (diskFull) {
                Result.failure(IllegalStateException("disk full"))
            } else {
                stored.value = firstArg()
                Result.success(firstArg())
            }
        }
    }
    private val viewModel = TaskDetailViewModel(
        mockk<TaskRepository> { every { getTask("a") } returns stored },
        updateTask,
        mockk(relaxed = true),
        mockk<ProjectRepository> { every { getAllProjects() } returns flowOf(emptyList()) },
    )
    private var open by mutableStateOf(true)
    private val deleted = mutableListOf<String>()

    private fun show() = composeRule.setContent {
        TsosuTheme(darkTheme = false) {
            if (open) {
                TaskDetailSheet(
                    taskId = "a",
                    onDismiss = { open = false },
                    onDelete = { deleted += it },
                    viewModel = viewModel,
                )
            }
        }
    }

    @Test
    fun tappingTheNoteAppendsAndSavesWithoutScrolling() {
        show()
        composeRule.onNodeWithText("Old note").performClick()
        val field = composeRule.onNode(hasSetTextAction() and hasText("Old note"))
        field.assertIsFocused()
        field.performTextInput(" plus more")
        composeRule.onNodeWithText("Save").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals("Old note plus more", stored.value!!.description)
        assertFalse(open)
    }

    @Test
    fun aFailedSaveKeepsTheSheetAndTheTextForARetry() {
        diskFull = true
        show()
        composeRule.onNodeWithText("Old note").performClick()
        composeRule.onNode(hasSetTextAction() and hasText("Old note")).performTextInput(" plus more")
        composeRule.onNodeWithText("Save").performClick()
        composeRule.waitForIdle()

        assertTrue(open)
        composeRule.onNodeWithText("Couldn't save", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Old note plus more").assertIsDisplayed()

        diskFull = false
        composeRule.onNodeWithText("Save").performClick()
        composeRule.waitForIdle()
        assertEquals("Old note plus more", stored.value!!.description)
        assertFalse(open)
    }

    @Test
    fun saveStaysVisibleAtTheBottomOfTheForm() {
        show()
        composeRule.onNodeWithText("Edit").performClick()
        composeRule.onNodeWithText("Reminder time").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Save").assertIsDisplayed()
    }

    @Test
    fun theSameTaskOpensAgainAfterSaving() {
        show()
        composeRule.onNodeWithText("Old note").performClick()
        composeRule.onNodeWithText("Save").performClick()
        composeRule.waitForIdle()
        assertFalse(open)

        open = true
        composeRule.waitForIdle()
        assertTrue(open)
        composeRule.onNodeWithText("Old note").assertIsDisplayed()
    }
}
