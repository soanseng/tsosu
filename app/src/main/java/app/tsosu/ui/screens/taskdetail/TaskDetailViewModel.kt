package app.tsosu.ui.screens.taskdetail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tsosu.domain.model.EnergyLevel
import app.tsosu.domain.model.Priority
import app.tsosu.domain.model.Project
import app.tsosu.domain.model.RoutineTime
import app.tsosu.domain.model.Task
import app.tsosu.domain.model.TaskStatus
import app.tsosu.domain.repository.ProjectRepository
import app.tsosu.domain.repository.TaskRepository
import app.tsosu.domain.usecase.UpdateTaskUseCase
import app.tsosu.notification.ReminderScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.atTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import javax.inject.Inject

data class TaskDetailState(
    val task: Task? = null,
    val title: String = "",
    val description: String = "",
    val status: TaskStatus = TaskStatus.TODO,
    val priority: Priority = Priority.NONE,
    val energyLevel: EnergyLevel = EnergyLevel.MEDIUM,
    val dueDate: LocalDateTime? = null,
    val scheduledDate: LocalDateTime? = null,
    val startDate: LocalDateTime? = null,
    val estimatedMinutes: Int = 0,
    val recurrenceRule: String? = null,
    val dependsOn: List<String> = emptyList(),
    val completions: List<LocalDate> = emptyList(),
    val reminderTime: LocalTime? = null,
    val routineTime: RoutineTime? = null,
    val tinyVersion: String? = null,
    val projectId: String? = null,
    val projects: List<Project> = emptyList(),
)

private fun TaskDetailState.isDraft(): Boolean =
    task != null && this != task.toDetailState(projects)

private fun Task.toDetailState(projects: List<Project>) = TaskDetailState(
    projects = projects,
    task = this,
    title = title,
    description = description,
    status = status,
    priority = priority,
    energyLevel = energyLevel,
    estimatedMinutes = estimatedMinutes ?: 0,
    dueDate = dueDate,
    scheduledDate = scheduledDate,
    startDate = startDate,
    recurrenceRule = recurrenceRule,
    completions = completions,
    dependsOn = dependsOn,
    reminderTime = reminderTime,
    routineTime = routineTime,
    tinyVersion = tinyVersion,
    projectId = projectId,
)

@HiltViewModel
class TaskDetailViewModel @Inject constructor(
    private val taskRepository: TaskRepository,
    private val updateTaskUseCase: UpdateTaskUseCase,
    private val reminderScheduler: ReminderScheduler,
    private val projectRepository: ProjectRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(TaskDetailState())
    val state: StateFlow<TaskDetailState> = _state.asStateFlow()
    private var loadJob: Job? = null

    init {
        viewModelScope.launch {
            projectRepository.getAllProjects().collect { projects ->
                _state.value = _state.value.copy(projects = projects)
            }
        }
    }

    fun loadTask(taskId: String) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.value = TaskDetailState(projects = _state.value.projects)
            taskRepository.getTask(taskId).filterNotNull().collect { task ->
                val current = _state.value
                // Room re-emits on every write to the table (a vault pull, a
                // toggle elsewhere); an unsaved draft must survive that.
                _state.value = if (current.isDraft()) {
                    current.copy(task = task, completions = task.completions)
                } else {
                    task.toDetailState(current.projects)
                }
            }
        }
    }

    /** Drops the draft and shows the stored task again. */
    fun discardChanges() {
        val current = _state.value
        val task = current.task ?: return
        _state.value = task.toDetailState(current.projects)
    }

    fun onTitleChange(value: String) {
        _state.value = _state.value.copy(title = value)
    }

    fun onDescriptionChange(value: String) {
        _state.value = _state.value.copy(description = value)
    }

    fun onStatusChange(value: TaskStatus) {
        _state.value = _state.value.copy(status = value)
    }

    fun onPriorityChange(value: Priority) {
        _state.value = _state.value.copy(priority = value)
    }

    fun onEnergyChange(value: EnergyLevel) {
        _state.value = _state.value.copy(energyLevel = value)
    }

    fun onEstimatedMinutesChange(value: Int) {
        _state.value = _state.value.copy(estimatedMinutes = value)
    }

    fun onDueDateChange(value: LocalDateTime?) {
        _state.value = _state.value.copy(dueDate = value)
    }

    fun onScheduledDateChange(value: LocalDateTime?) {
        _state.value = _state.value.copy(scheduledDate = value)
    }

    fun onStartDateChange(value: LocalDateTime?) {
        _state.value = _state.value.copy(startDate = value)
    }

    fun onRecurrenceRuleChange(value: String?) {
        _state.value = _state.value.copy(recurrenceRule = value)
    }

    fun onReminderTimeChange(value: LocalTime?) {
        _state.value = _state.value.copy(reminderTime = value)
    }

    fun onRoutineTimeChange(value: RoutineTime?) {
        _state.value = _state.value.copy(routineTime = value)
    }

    fun onCategoryChange(projectId: String?) {
        _state.value = _state.value.copy(projectId = projectId)
    }

    /**
     * Creates a category and selects it; a duplicate name reuses the existing
     * one. Lookup goes to the repository, not the UI-state snapshot — the
     * snapshot is empty until the collector emits, which minted duplicates.
     */
    fun createCategory(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val existing = projectRepository.getAllProjects().first()
                .firstOrNull { it.title.equals(trimmed, ignoreCase = true) }
            val project = existing
                ?: projectRepository.createProject(Project(title = trimmed)).getOrNull()
            if (project != null) {
                _state.value = _state.value.copy(projectId = project.id)
            }
        }
    }

    /**
     * What closing the sheet without Cancel must keep, or null when nothing
     * changed. A blanked title cannot be stored, so the old one stays.
     */
    fun unsavedDraft(): TaskDetailState? {
        val current = _state.value
        val task = current.task ?: return null
        val draft = if (current.title.isBlank()) current.copy(title = task.title) else current
        return draft.takeIf { it.isDraft() }
    }

    /**
     * Stores [draft], by default as it is right now; resolves to whether that
     * worked. Runs in the ViewModel's scope, so closing the sheet does not cancel it.
     */
    fun save(draft: TaskDetailState = _state.value): Deferred<Boolean> {
        val task = draft.task ?: return CompletableDeferred(false)
        return viewModelScope.async {
            val now = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
            val newStatus = draft.status
            val completedDate = if (newStatus.isDone) {
                task.completedDate ?: now
            } else {
                null
            }
            val cancelledDate = if (newStatus == TaskStatus.CANCELLED) {
                task.cancelledDate ?: now
            } else {
                null
            }

            // A rule with no date yet gets its first occurrence due today.
            val effectiveDueDate = draft.dueDate ?: draft.recurrenceRule?.let {
                Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date.atTime(0, 0)
            }
            val updated = task.copy(
                title = draft.title,
                description = draft.description,
                status = newStatus,
                priority = draft.priority,
                energyLevel = draft.energyLevel,
                estimatedMinutes = draft.estimatedMinutes.takeIf { it > 0 },
                dueDate = effectiveDueDate,
                recurrenceRule = draft.recurrenceRule,
                scheduledDate = draft.scheduledDate,
                startDate = draft.startDate,
                dependsOn = draft.dependsOn,
                reminderTime = draft.reminderTime,
                routineTime = draft.routineTime.takeIf { draft.recurrenceRule != null },
                projectId = draft.projectId,
                completedDate = completedDate,
                cancelledDate = cancelledDate,
            )
            updateTaskUseCase(updated)
                .onSuccess { reminderScheduler.schedule(updated) }
                .isSuccess
        }
    }
}
