package com.example.awake.ui.timetable

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.awake.data.local.PeriodConfigEntity
import com.example.awake.data.repository.LocalTimetableRepository
import com.example.awake.data.widget.parseTimetableDate
import com.example.awake.domain.usecase.LabSessionPlanner
import com.example.awake.domain.usecase.LabSessionSpec
import com.example.awake.domain.usecase.LabSessionUseCase
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private val WEEKDAY_LABELS = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

/** 一组实验安排：具体日期 + 节次区间（+ 可选教室）。 */
data class LabEntryDraft(
    val date: LocalDate? = null,
    val startPeriod: Int = 1,
    val endPeriod: Int = 4,
    val room: String = ""
)

data class LabSessionEditorUiState(
    val sourceName: String = "",
    val labName: String = "",
    val startDate: LocalDate? = null,
    val periods: List<PeriodConfigEntity> = emptyList(),
    val entries: List<LabEntryDraft> = listOf(LabEntryDraft()),
    val loaded: Boolean = false,
    val busy: Boolean = false,
    val error: String? = null
)

/**
 * “添加实验课”界面：以一门现有课程为模板，按日期安排一组或多组实验课时段。
 * 落库交给 [LabSessionUseCase]（整体原子、自动重排提醒）。
 */
class LabSessionEditorViewModel(
    private val local: LocalTimetableRepository,
    private val useCase: LabSessionUseCase,
    private val courseId: Long
) : ViewModel() {
    private val _uiState = MutableStateFlow(LabSessionEditorUiState())
    val uiState: StateFlow<LabSessionEditorUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            try {
                val course = local.getCourseOrNull(courseId) ?: error("原课程不存在")
                val timetable = local.getTimetableOrNull(course.timetableId)
                    ?: error("原课程所属课表不存在")
                val periods = local.getPeriodConfigsFor(timetable).sortedBy { it.period }
                val maxPeriod = (periods.maxOfOrNull { it.period } ?: 0).coerceAtLeast(1)
                // 默认沿用原课第一个时段的节次，实验课通常就在那个时段里做。
                val section = local.getSectionsFor(courseId).firstOrNull()
                val start = section?.startPeriod?.coerceIn(1, maxPeriod) ?: 1
                val end = section?.endPeriod?.coerceIn(start, maxPeriod) ?: minOf(4, maxPeriod)
                _uiState.value = LabSessionEditorUiState(
                    sourceName = course.name,
                    labName = LabSessionPlanner.labCourseName(course.name),
                    startDate = parseTimetableDate(timetable.startDate),
                    periods = periods,
                    entries = listOf(LabEntryDraft(startPeriod = start, endPeriod = end)),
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

    fun setStartPeriod(index: Int, period: Int) = updateEntry(index) { entry ->
        entry.copy(startPeriod = period, endPeriod = maxOf(entry.endPeriod, period))
    }

    fun setEndPeriod(index: Int, period: Int) = updateEntry(index) { entry ->
        entry.copy(endPeriod = period, startPeriod = minOf(entry.startPeriod, period))
    }

    fun setRoom(index: Int, room: String) = updateEntry(index) { it.copy(room = room) }

    /** 新增一组时间，默认沿用上一组的节次，日期留空由用户选择。 */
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
        val plan = runCatching {
            LabSessionPlanner.plan(
                startDate = state.startDate,
                maxPeriod = state.maxPeriod,
                specs = listOf(entry.toSpec())
            )
        }.getOrNull()?.firstOrNull() ?: return "该日期不在本学期可排范围内"
        return "$date · 第 ${plan.weekNumber} 周 ${WEEKDAY_LABELS[plan.dayOfWeek - 1]}"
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
                val specs = state.entries.map { it.toSpec() }
                val result = useCase.add(courseId, specs)
                val firstWeek = LabSessionPlanner.plan(
                    startDate = state.startDate,
                    maxPeriod = state.maxPeriod,
                    specs = listOf(specs.first())
                ).first().weekNumber
                result.timetableId to firstWeek
            }.onSuccess { (timetableId, week) -> onDone(timetableId, week) }
                .onFailure { error ->
                    _uiState.value = _uiState.value.copy(
                        busy = false,
                        error = error.message ?: "添加实验课失败"
                    )
                }
        }
    }

    private val LabSessionEditorUiState.maxPeriod: Int
        get() = (periods.maxOfOrNull { it.period } ?: 0).coerceAtLeast(1)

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
    private val courseId: Long
) : androidx.lifecycle.ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        LabSessionEditorViewModel(local, useCase, courseId) as T
}
