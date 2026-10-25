package com.example.awake.domain.usecase

import com.example.awake.data.local.CourseEntity
import com.example.awake.data.local.CourseSectionEntity
import com.example.awake.data.repository.LocalTimetableRepository
import com.example.awake.data.repository.ReminderCoordinator
import com.example.awake.data.widget.parseTimetableDate
import com.example.awake.domain.model.CourseIdentity
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** 一次实验课安排：具体日期 + 节次区间；room 为空时课表上不显示地点。 */
data class LabSessionSpec(
    val date: LocalDate,
    val startPeriod: Int,
    val endPeriod: Int,
    val room: String = ""
)

/** 换算后的实验课时段：星期与周次由课表起始日期推导，课表本身只存「星期 + 周次」。 */
data class LabSessionPlan(
    val date: LocalDate,
    val dayOfWeek: Int,
    val weekNumber: Int,
    val startPeriod: Int,
    val endPeriod: Int,
    val room: String
)

data class LabSessionResult(
    val timetableId: Long,
    val courseId: Long,
    val sectionIds: List<Long>
)

/**
 * 实验课规划器：把「日期 + 节次」换算成课表的「星期 + 周次」。
 *
 * 纯函数，便于 JVM 单测；参数不合法时抛 IllegalArgumentException，message 可直接展示。
 * 课表起始日期按全应用约定表示第 1 周周一（与 ReminderPlanner、currentWeekOf 一致）。
 */
object LabSessionPlanner {
    /** 全应用统一的周次上限：课表编辑、周选择网格都按 30 周处理。 */
    const val MAX_WEEK = 30

    private const val NAME_SUFFIX = "（实验）"

    /** 实验课名：原名加「（实验）」，原名已带后缀时不重复追加。 */
    fun labCourseName(sourceName: String): String {
        val name = sourceName.trim()
        return if (name.endsWith(NAME_SUFFIX)) name else name + NAME_SUFFIX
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
        val start = startDate ?: throw IllegalArgumentException("课表未设置起始日期，无法按日期安排实验课")
        if (maxPeriod < 1) throw IllegalArgumentException("课表没有可用的节次配置")

        val planned = mutableListOf<LabSessionPlan>()
        val seen = mutableSetOf<Triple<LocalDate, Int, Int>>()
        specs.forEach { spec ->
            if (spec.startPeriod !in 1..maxPeriod || spec.endPeriod !in 1..maxPeriod) {
                throw IllegalArgumentException("节次必须在 1-$maxPeriod 之间")
            }
            if (spec.startPeriod > spec.endPeriod) throw IllegalArgumentException("结束节次不能早于开始节次")

            val days = ChronoUnit.DAYS.between(start, spec.date)
            if (days < 0) throw IllegalArgumentException("日期 ${spec.date} 早于课表起始日期 $start")
            val weekNumber = (days / 7L).toInt() + 1
            if (weekNumber > MAX_WEEK) throw IllegalArgumentException("日期 ${spec.date} 已超出第 $MAX_WEEK 周")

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
 * 实验课接口：以现有课程为模板，按日期批量生成实验课时段。
 *
 * - 实验课是独立的 MANUAL 课程记录（名称加「（实验）」、继承原课教师与颜色），
 *   教务同步只清理非 MANUAL 课程，因此刷新课表不会影响它。
 * - 一次调用的全部条目先统一校验，再在一个事务里写入；任一条非法或写入失败都不落库。
 * - 写入成功、以及实际删除了时段时，会自动重排该课表的课前提醒。
 */
class LabSessionUseCase(
    private val local: LocalTimetableRepository,
    private val reminderCoordinator: ReminderCoordinator
) {
    /**
     * 以 [sourceCourseId] 为模板添加实验课。
     *
     * 例如“机器学习”在 10-28 上午和下午各一组：
     * `add(courseId, listOf(LabSessionSpec(LocalDate.of(2026, 10, 28), 1, 4), LabSessionSpec(LocalDate.of(2026, 10, 28), 5, 8)))`
     */
    suspend fun add(sourceCourseId: Long, specs: List<LabSessionSpec>): LabSessionResult {
        val source = local.getCourseOrNull(sourceCourseId) ?: throw IllegalArgumentException("原课程不存在")
        val timetable = local.getTimetableOrNull(source.timetableId)
            ?: throw IllegalArgumentException("原课程所属课表不存在")
        // 先完成全部校验与换算，避免半成功状态。
        val plans = LabSessionPlanner.plan(
            startDate = parseTimetableDate(timetable.startDate),
            maxPeriod = local.getPeriodConfigsFor(timetable).maxOfOrNull { it.period } ?: 0,
            specs = specs
        )

        val labName = LabSessionPlanner.labCourseName(source.name)
        val teacher = source.teacher
        val masterKey = CourseIdentity.masterKey(SOURCE, labName, null, teacher)
        val sectionIds = local.inTransaction {
            // 提醒按课表总周数展开；延后的实验课必须同时扩展学期范围。
            val latest = local.getTimetable(timetable.id)
            val lastWeek = plans.maxOf { it.weekNumber }
            if (lastWeek > latest.totalWeeks) {
                local.updateTimetable(latest.copy(totalWeeks = lastWeek))
            }
            plans.map { plan ->
                val periods = "${plan.startPeriod}-${plan.endPeriod}"
                val weekText = plan.weekNumber.toString()
                local.insertOrReplaceSectionExact(
                    course = CourseEntity(
                        timetableId = timetable.id,
                        source = SOURCE,
                        remoteKey = masterKey,
                        name = labName,
                        teacher = teacher,
                        color = source.color
                    ),
                    section = CourseSectionEntity(
                        courseId = 0,
                        source = SOURCE,
                        remoteKey = CourseIdentity.sectionKey(
                            SOURCE, labName, teacher, plan.room, plan.dayOfWeek,
                            periods, weekText, null
                        ),
                        dayOfWeek = plan.dayOfWeek,
                        startPeriod = plan.startPeriod,
                        endPeriod = plan.endPeriod,
                        room = plan.room,
                        teacher = teacher,
                        rawWeekText = weekText
                    ),
                    weeks = setOf(plan.weekNumber)
                )
            }
        }
        reminderCoordinator.reschedule(timetable.id)
        return LabSessionResult(
            timetableId = timetable.id,
            courseId = local.findMasterIdOrNull(timetable.id, SOURCE, masterKey)
                ?: error("实验课主记录写入失败"),
            sectionIds = sectionIds
        )
    }

    /**
     * 删除 [sourceCourseId] 对应实验课在 [date] 当天的全部时段，返回删除条数。
     * 实验课没有剩余时段时一并删除主记录；当天本来就没有实验课时返回 0。
     */
    suspend fun remove(sourceCourseId: Long, date: LocalDate): Int {
        val source = local.getCourseOrNull(sourceCourseId) ?: throw IllegalArgumentException("原课程不存在")
        val timetable = local.getTimetableOrNull(source.timetableId)
            ?: throw IllegalArgumentException("原课程所属课表不存在")
        val startDate = parseTimetableDate(timetable.startDate)
            ?: throw IllegalArgumentException("课表未设置起始日期，无法按日期删除实验课")

        val labName = LabSessionPlanner.labCourseName(source.name)
        val masterKey = CourseIdentity.masterKey(SOURCE, labName, null, source.teacher)
        val labCourseId = local.findMasterIdOrNull(timetable.id, SOURCE, masterKey) ?: return 0

        val days = ChronoUnit.DAYS.between(startDate, date)
        if (days < 0) throw IllegalArgumentException("日期 $date 早于课表起始日期 $startDate")
        val weekNumber = (days / 7L).toInt() + 1
        val dayOfWeek = date.dayOfWeek.value

        val removed = local.inTransaction {
            var count = 0
            local.getSectionsFor(labCourseId).forEach { section ->
                val matches = section.dayOfWeek == dayOfWeek &&
                    local.getWeeksFor(section.id).contains(weekNumber)
                if (matches) {
                    local.deleteSection(section.id)
                    count++
                }
            }
            count
        }
        if (removed > 0) reminderCoordinator.reschedule(timetable.id)
        return removed
    }

    private companion object {
        /** 实验课与手动课程共用 MANUAL 来源，从而避开教务同步的整删清理。 */
        const val SOURCE = "MANUAL"
    }
}
