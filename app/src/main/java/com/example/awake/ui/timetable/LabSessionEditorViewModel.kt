package com.example.awake.ui.timetable

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.awake.data.local.PeriodConfigEntity
import com.example.awake.data.repository.LocalTimetableRepository
import com.example.awake.data.widget.parseTimetableDate
import com.example.awake.domain.usecase.ExamSessionSpec
import com.example.awake.domain.usecase.LabSessionPlanner
import com.example.awake.domain.usecase.LabSessionSpec
import com.example.awake.domain.usecase.LabSessionUseCase
import com.example.awake.domain.usecase.SessionKind
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal val weekdayLabels = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

data class LabEntryDraft(
    val date: LocalDate? = null,
    val startPeriod: Int = 1,
    val endPeriod: Int = 4,
    val room: String = "",
    val startTime: LocalTime? = null,
    val endTime: LocalTime? = null
) {
    val hasInvalidTimeRange: Boolean
        get() = startTime != null && endTime != null && endTime <= startTime
}

data class LabSessionEditorUiState(
    val sourceName: String = "",
    val sessionName: String = "",
    val startDate: LocalDate? = null,
    val periods: List<PeriodConfigEntity> = emptyList(),
    val entries: List<LabEntryDraft> = listOf(LabEntryDraft()),
    val loaded: Boolean = false,
    val busy: Boolean = false,
    val error: String? = null
)

class LabSessionEditorViewModel(
    private val local: LocalTimetableRepository,
    private val useCase: LabSessionUseCase,
    private val courseId: Long,
    private val selectedSectionId: Long = -1L,
    val kind: SessionKind = SessionKind.LAB
) : ViewModel() {
    private val _uiState = MutableStateFlow(LabSessionEditorUiState())
    val uiState: StateFlow<LabSessionEditorUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            try {
                val course = local.getCourseOrNull(courseId) ?: error("原课程不存在")
                val timetable = local.getTimetableOrNull(course.timetableId)
                    ?: error("原课程所属课表不存在")
                val periods = if (kind == SessionKind.LAB) {
                    local.getPeriodConfigsFor(timetable).filterNot { it.isEmpty }.sortedBy { it.period }
                } else emptyList()
                val sections = local.getSectionsFor(courseId)
                val entry = if (kind == SessionKind.LAB) {
                    require(periods.isNotEmpty()) { "课表还没有可用的上课节次" }
                    val section = sections.find { it.id == selectedSectionId } ?: sections.firstOrNull()
                    val start = periods.minBy { kotlin.math.abs(it.period - (section?.startPeriod ?: 1)) }.period
                    val end = periods.minBy { kotlin.math.abs(it.period - (section?.endPeriod ?: 4)) }.period
                    LabEntryDraft(startPeriod = start, endPeriod = maxOf(start, end))
                } else LabEntryDraft()
                _uiState.value = LabSessionEditorUiState(
                    sourceName = course.name,
                    sessionName = if (kind == SessionKind.EXAM && sections.any { it.examDate != null }) {
                        course.name
                    } else kind.courseName(course.name),
                    startDate = parseTimetableDate(timetable.startDate),
                    periods = periods,
                    entries = listOf(entry),
                    loaded = true
                )
            } catch (error: Throwable) {
                _uiState.value = _uiState.value.copy(
                    loaded = true,
                    error = error.message ?: "无法加载课程信息"
                )
            }
        }
    }

    fun setDate(index: Int, date: LocalDate) = updateEntry(index) { it.copy(date = date) }

    fun setStartTime(index: Int, time: LocalTime) = updateEntry(index) { it.copy(startTime = time) }

    fun setEndTime(index: Int, time: LocalTime) = updateEntry(index) { it.copy(endTime = time) }

    fun setStartPeriod(index: Int, period: Int) = updateEntry(index) { entry ->
        entry.copy(startPeriod = period, endPeriod = maxOf(entry.endPeriod, period))
    }

    fun setEndPeriod(index: Int, period: Int) = updateEntry(index) { entry ->
        entry.copy(endPeriod = period, startPeriod = minOf(entry.startPeriod, period))
    }

    fun setRoom(index: Int, room: String) = updateEntry(index) { it.copy(room = room) }

    /** 下一组沿用上一组的时段，重新选择日期和地点。 */
    fun addEntry() {
        val state = _uiState.value
        val last = state.entries.lastOrNull() ?: LabEntryDraft()
        _uiState.value = state.copy(
            entries = state.entries + last.copy(date = null, room = ""),
            error = null
        )
    }

    fun removeEntry(index: Int) {
        val state = _uiState.value
        if (state.entries.size <= 1 || index !in state.entries.indices) return
        _uiState.value = state.copy(
            entries = state.entries.filterIndexed { position, _ -> position != index },
            error = null
        )
    }

    /** 条目预览：日期换算成课表周次与星期；日期/开学时间缺失时给出提示文案。 */
    fun describe(entry: LabEntryDraft): String {
        val state = _uiState.value
        if (state.startDate == null) return "课表还没设置开学时间"
        val date = entry.date ?: return "点击选择日期"
        val week = runCatching { LabSessionPlanner.weekOf(state.startDate, date) }.getOrNull()
            ?: return "该日期不在本学期可排范围内"
        val day = "第 $week 周 · ${weekdayLabels[date.dayOfWeek.value - 1]}"
        return if (kind == SessionKind.EXAM) day else "$day · ${periodRange(entry.startPeriod, entry.endPeriod)}"
    }

    /** 保存：全部条目一次写入；成功后回传课表 id 与第一组所在周次，便于界面跳到那一周。 */
    fun save(onDone: (timetableId: Long, week: Int) -> Unit) {
        val state = _uiState.value
        if (state.busy) return
        val missingDate = state.entries.indexOfFirst { it.date == null }
        if (missingDate >= 0) {
            _uiState.value = state.copy(error = "第 ${missingDate + 1} 组还没选择日期")
            return
        }
        viewModelScope.launch {
            _uiState.value = state.copy(busy = true, error = null)
            runCatching {
                val firstWeek = LabSessionPlanner.weekOf(state.startDate, requireNotNull(state.entries.first().date))
                val result = when (kind) {
                    SessionKind.LAB -> useCase.add(courseId, state.entries.map { it.toSpec() })
                    SessionKind.EXAM -> useCase.addExams(courseId, state.entries.mapIndexed { index, entry ->
                        ExamSessionSpec(
                            date = requireNotNull(entry.date),
                            startTime = requireNotNull(entry.startTime) { "请选择第 ${index + 1} 组的开始时间" },
                            endTime = requireNotNull(entry.endTime) { "请选择第 ${index + 1} 组的结束时间" },
                            room = entry.room.trim()
                        )
                    })
                }
                result.timetableId to firstWeek
            }.onSuccess { (timetableId, week) -> onDone(timetableId, week) }
                .onFailure { error ->
                    _uiState.value = _uiState.value.copy(
                        busy = false,
                        error = error.message ?: "添加${kind.label}失败"
                    )
                }
        }
    }

    private fun LabEntryDraft.toSpec() = LabSessionSpec(
        date = date ?: error("未选择日期"),
        startPeriod = startPeriod,
        endPeriod = endPeriod,
        room = room.trim()
    )

    private fun updateEntry(index: Int, block: (LabEntryDraft) -> LabEntryDraft) {
        val state = _uiState.value
        if (index !in state.entries.indices) return
        _uiState.value = state.copy(
            entries = state.entries.mapIndexed { position, entry ->
                if (position == index) block(entry) else entry
            },
            error = null
        )
    }
}

class LabSessionEditorViewModelFactory(
    private val local: LocalTimetableRepository,
    private val useCase: LabSessionUseCase,
    private val courseId: Long,
    private val selectedSectionId: Long = -1L,
    private val kind: SessionKind = SessionKind.LAB
) : androidx.lifecycle.ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        LabSessionEditorViewModel(local, useCase, courseId, selectedSectionId, kind) as T
}
