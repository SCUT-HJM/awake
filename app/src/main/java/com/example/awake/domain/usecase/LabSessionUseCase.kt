package com.example.awake.domain.usecase

import com.example.awake.data.local.CourseEntity
import com.example.awake.data.local.CourseSectionEntity
import com.example.awake.data.local.PeriodConfigEntity
import com.example.awake.data.repository.LocalTimetableRepository
import com.example.awake.data.repository.ReminderCoordinator
import com.example.awake.data.widget.parseTimetableDate
import com.example.awake.domain.model.CourseIdentity
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** 手动添加的时段在教务同步时保留。 */
private const val SOURCE = "MANUAL"

enum class SessionKind(val label: String, private val nameSuffix: String) {
    LAB("实验课", "（实验）"),
    EXAM("考试", "（考试）");

    fun courseName(sourceName: String): String {
        val name = sourceName.trim()
        return if (name.endsWith(nameSuffix)) name else name + nameSuffix
    }

    internal fun manualMasterKey(sourceName: String, teacher: String): String =
        CourseIdentity.masterKey(SOURCE, courseName(sourceName), null, teacher)
}

/** 一次按日期添加的安排，room 为空时课表上不显示地点。 */
data class LabSessionSpec(
    val date: LocalDate,
    val startPeriod: Int,
    val endPeriod: Int,
    val room: String = ""
)

/** 周次用于周课表索引，考试同时保留原始日期和时间。 */
data class LabSessionPlan(
    val date: LocalDate,
    val dayOfWeek: Int,
    val weekNumber: Int,
    val startPeriod: Int,
    val endPeriod: Int,
    val room: String,
    val exam: ExamSessionSpec? = null
)

data class LabSessionResult(
    val timetableId: Long,
    val courseId: Long,
    val sectionIds: List<Long>
)

/**
 * 把实验课和考试的「日期 + 节次」换算成课表的「星期 + 周次」。
 *
 * 纯函数，便于 JVM 单测；参数不合法时抛 IllegalArgumentException，message 可直接展示。
 * 课表起始日期按全应用约定表示第 1 周周一（与 ReminderPlanner、currentWeekOf 一致）。
 */
object LabSessionPlanner {
    /** 全应用统一的周次上限：课表编辑、周选择网格都按 30 周处理。 */
    const val MAX_WEEK = 30

    fun labCourseName(sourceName: String): String = SessionKind.LAB.courseName(sourceName)

    fun weekOf(startDate: LocalDate?, date: LocalDate): Int {
        val start = startDate ?: throw IllegalArgumentException("课表未设置起始日期，无法按日期安排时段")
        val days = ChronoUnit.DAYS.between(start, date)
        require(days >= 0) { "日期 $date 早于课表起始日期 $start" }
        val week = days / 7 + 1
        require(week <= MAX_WEEK) { "日期 $date 已超出第 $MAX_WEEK 周" }
        return week.toInt()
    }

    /**
     * 校验并换算全部条目。校验不通过时整体失败，调用方不会写入任何数据。
     * 完全重复的 (日期, 起始节次, 结束节次) 只保留一条。
     */
    fun plan(
        startDate: LocalDate?,
        maxPeriod: Int,
        specs: List<LabSessionSpec>
    ): List<LabSessionPlan> {
        if (specs.isEmpty()) throw IllegalArgumentException("至少要安排一个实验时段")
        if (maxPeriod < 1) throw IllegalArgumentException("课表没有可用的节次配置")

        val planned = mutableListOf<LabSessionPlan>()
        val seen = mutableSetOf<Triple<LocalDate, Int, Int>>()
        specs.forEach { spec ->
            if (spec.startPeriod !in 1..maxPeriod || spec.endPeriod !in 1..maxPeriod) {
                throw IllegalArgumentException("节次必须在 1-$maxPeriod 之间")
            }
            if (spec.startPeriod > spec.endPeriod) throw IllegalArgumentException("结束节次不能早于开始节次")

            val weekNumber = weekOf(startDate, spec.date)

            if (!seen.add(Triple(spec.date, spec.startPeriod, spec.endPeriod))) return@forEach
            planned += LabSessionPlan(
                date = spec.date,
                dayOfWeek = spec.date.dayOfWeek.value,
                weekNumber = weekNumber,
                startPeriod = spec.startPeriod,
                endPeriod = spec.endPeriod,
                room = spec.room.trim()
            )
        }
        return planned
    }
}

/**
 * 以现有课程为模板，按日期批量生成实验课或考试时段。
 *
 * - 每种安排各自使用独立的 MANUAL 课程，继承原课教师与颜色，教务同步时保留。
 * - 一次调用的全部条目先统一校验，再在一个事务里写入；任一条非法或写入失败都不落库。
 * - 写入成功、以及实际删除了时段时，会自动重排该课表的课前提醒。
 */
class LabSessionUseCase(
    private val local: LocalTimetableRepository,
    private val reminderCoordinator: ReminderCoordinator
) {
    /**
     * 以 [sourceCourseId] 为模板添加实验课时段。
     *
     * 例如“机器学习”在 10-28 上午和下午各一组：
     * `add(courseId, listOf(LabSessionSpec(LocalDate.of(2026, 10, 28), 1, 4), LabSessionSpec(LocalDate.of(2026, 10, 28), 5, 8)))`
     */
    suspend fun add(
        sourceCourseId: Long,
        specs: List<LabSessionSpec>
    ): LabSessionResult = addSessions(sourceCourseId, SessionKind.LAB) { start, periods ->
        LabSessionPlanner.plan(start, periods.maxOfOrNull { it.period } ?: 0, specs)
    }

    suspend fun addExams(sourceCourseId: Long, specs: List<ExamSessionSpec>): LabSessionResult =
        addSessions(sourceCourseId, SessionKind.EXAM) { start, periods ->
            require(specs.isNotEmpty()) { "至少要安排一个考试时段" }
            specs.distinctBy { Triple(it.date, it.startTime, it.endTime) }.map { exam ->
                val range = exam.displayPeriods(periods)
                LabSessionPlan(
                    exam.date, exam.date.dayOfWeek.value, LabSessionPlanner.weekOf(start, exam.date),
                    range.first, range.last, exam.room.trim(), exam
                )
            }
        }

    private suspend fun addSessions(
        sourceCourseId: Long,
        kind: SessionKind,
        planSessions: (LocalDate?, List<PeriodConfigEntity>) -> List<LabSessionPlan>
    ): LabSessionResult {
        val result = local.inTransaction {
            val source = local.getCourseOrNull(sourceCourseId) ?: throw IllegalArgumentException("原课程不存在")
            val timetable = local.getTimetable(source.timetableId)
            val plans = planSessions(parseTimetableDate(timetable.startDate), local.getPeriodConfigsFor(timetable))
            val sessionName = kind.courseName(source.name)
            val teacher = source.teacher
            val masterKey = sessionMasterKey(source, kind)
            // 提醒按课表总周数展开，延后的安排必须同时扩展学期范围。
            val lastWeek = plans.maxOf { it.weekNumber }
            if (lastWeek > timetable.totalWeeks) {
                local.updateTimetable(timetable.copy(totalWeeks = lastWeek))
            }
            val sectionIds = plans.map { plan ->
                val periods = "${plan.startPeriod}-${plan.endPeriod}"
                val weekText = plan.weekNumber.toString()
                val remoteKey = plan.exam?.let {
                    CourseIdentity.examKey(it.date.toString(), it.startTime.toString(), it.endTime.toString())
                } ?: CourseIdentity.sectionKey(SOURCE, sessionName, teacher, plan.room, plan.dayOfWeek, periods, weekText, null)
                local.insertOrReplaceSectionExact(
                    course = CourseEntity(
                        timetableId = timetable.id,
                        source = SOURCE,
                        remoteKey = masterKey,
                        name = sessionName,
                        teacher = teacher,
                        color = source.color
                    ),
                    section = CourseSectionEntity(
                        courseId = 0,
                        source = SOURCE,
                        remoteKey = remoteKey,
                        dayOfWeek = plan.dayOfWeek,
                        startPeriod = plan.startPeriod,
                        endPeriod = plan.endPeriod,
                        room = plan.room,
                        teacher = teacher,
                        rawWeekText = weekText,
                        examDate = plan.exam?.date?.toString(),
                        exactStartTime = plan.exam?.startTime?.toString(),
                        exactEndTime = plan.exam?.endTime?.toString()
                    ),
                    weeks = setOf(plan.weekNumber)
                )
            }
            LabSessionResult(
                timetableId = timetable.id,
                courseId = local.findMasterIdOrNull(timetable.id, SOURCE, masterKey)
                    ?: error("${kind.label}主记录写入失败"),
                sectionIds = sectionIds
            )
        }
        reminderCoordinator.reschedule(result.timetableId)
        return result
    }

    /**
     * 删除 [sourceCourseId] 对应的 [kind] 在 [date] 当天的全部时段，返回删除条数。
     * 没有剩余时段时一并删除主记录。
     */
    suspend fun remove(sourceCourseId: Long, date: LocalDate, kind: SessionKind = SessionKind.LAB): Int {
        val source = local.getCourseOrNull(sourceCourseId) ?: throw IllegalArgumentException("原课程不存在")
        val removed = local.inTransaction {
            val masterKey = sessionMasterKey(source, kind)
            val sessionCourseId = local.findMasterIdOrNull(source.timetableId, SOURCE, masterKey)
                ?: return@inTransaction 0
            val sections = local.getSectionsFor(sessionCourseId)
            val selected = when (kind) {
                SessionKind.EXAM -> sections.filter { it.examDate == date.toString() }
                SessionKind.LAB -> {
                    val start = parseTimetableDate(local.getTimetable(source.timetableId).startDate)
                    val week = LabSessionPlanner.weekOf(start, date)
                    sections.filter { it.dayOfWeek == date.dayOfWeek.value && week in local.getWeeksFor(it.id) }
                }
            }
            selected.forEach { local.deleteSection(it.id) }
            selected.size
        }
        if (removed > 0) reminderCoordinator.reschedule(source.timetableId)
        return removed
    }

    private suspend fun sessionMasterKey(source: CourseEntity, kind: SessionKind): String {
        if (kind == SessionKind.EXAM && source.source == SOURCE && local.getSectionsFor(source.id).any { it.examDate != null }) {
            return source.remoteKey
        }
        return kind.manualMasterKey(source.name, source.teacher)
    }
}
