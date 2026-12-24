package app.tsosu.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.tsosu.domain.model.Task
import app.tsosu.domain.model.TaskStatus
import app.tsosu.ui.components.TaskListItem
import app.tsosu.ui.theme.TsosuTheme
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.datetime.Instant
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = RobolectricDeviceQualifiers.Pixel6)
class TaskListItemSwipeTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var task by mutableStateOf(
        Task(id = "a", title = "Buy milk", updatedAt = Instant.fromEpochMilliseconds(1)),
    )
    private var present by mutableStateOf(true)
    private val toggled = mutableListOf<String>()
    private val deleted = mutableListOf<String>()

    private fun show(swipeable: Boolean = true) = composeRule.setContent {
        TsosuTheme(darkTheme = false) {
            if (present) {
                TaskListItem(
                    task = task,
                    onToggleDone = { toggled += it },
                    onClick = {},
                    onDelete = if (swipeable) ({ deleted += it }) else null,
                )
            }
        }
    }

    private val row get() = composeRule.onNodeWithText("Buy milk")

    @Test
    fun swipingLeftDeletesOnceAndUndoBringsTheRowBackInPlace() {
        show()
        composeRule.onRoot().performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        assertEquals(listOf("a"), deleted)
        assertEquals(emptyList<String>(), toggled)

        present = false
        composeRule.waitForIdle()
        present = true
        row.assertIsDisplayed()
        assertEquals(listOf("a"), deleted)
    }

    @Test
    fun aRowWhoseDeleteFailedComesBackInsteadOfStayingBlank() {
        show()
        composeRule.onRoot().performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        row.assertIsNotDisplayed()

        composeRule.mainClock.advanceTimeBy(3_000)
        composeRule.waitForIdle()
        row.assertIsDisplayed()
        assertEquals(listOf("a"), deleted)
    }

    @Test
    fun swipingRightCompletesOnceAndARecurringRowSettlesBack() {
        show()
        composeRule.onRoot().performTouchInput { swipeRight() }
        composeRule.waitForIdle()
        assertEquals(listOf("a"), toggled)

        task = task.copy(updatedAt = Instant.fromEpochMilliseconds(2))
        row.assertIsDisplayed()
        assertEquals(listOf("a"), toggled)
        assertEquals(emptyList<String>(), deleted)
    }

    @Test
    fun aShortSlowDragCommitsNothing() {
        show()
        composeRule.onRoot().performTouchInput {
            swipe(center, center.copy(x = center.x - width * 0.25f), durationMillis = 3_000)
        }
        composeRule.waitForIdle()
        assertEquals(emptyList<String>(), deleted)
        row.assertIsDisplayed()
    }

    @Test
    fun aFinishedTaskCannotBeReopenedByAStraySwipe() {
        task = task.copy(status = TaskStatus.DONE)
        show()
        composeRule.onRoot().performTouchInput { swipeRight() }
        composeRule.waitForIdle()
        assertEquals(emptyList<String>(), toggled)
    }

    @Test
    fun rowsWithoutDeleteDoNotSwipe() {
        show(swipeable = false)
        composeRule.onRoot().performTouchInput { swipeLeft() }
        composeRule.onRoot().performTouchInput { swipeRight() }
        composeRule.waitForIdle()
        assertEquals(emptyList<String>(), deleted + toggled)
    }

    @Test
    fun longPressMenuDeletesWithoutTheGesture() {
        show()
        row.performTouchInput { longClick() }
        composeRule.onNodeWithText("Delete").performClick()
        assertEquals(listOf("a"), deleted)
    }

    @Test
    fun armedSwipeShowsTheAction() {
        show()
        composeRule.onRoot().performTouchInput {
            down(center)
            repeat(10) { moveBy(androidx.compose.ui.geometry.Offset(-width * 0.047f, 0f)) }
        }
        composeRule.onNodeWithText("Delete").assertIsDisplayed()
        composeRule.onRoot().captureRoboImage()
    }
}
