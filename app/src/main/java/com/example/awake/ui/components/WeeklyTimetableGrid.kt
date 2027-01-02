package com.example.awake.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.awake.data.local.CourseSlotEntity
import com.example.awake.data.local.PeriodConfigDefaults
import com.example.awake.data.local.PeriodConfigEntity
import com.example.awake.ui.theme.LocalDarkTheme
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private val GridBackground = Color.Transparent
private val EmptyPeriodBackgroundLight = Color(0xFFE1E7F5)
private val EmptyPeriodBackgroundDark = Color(0xFF2B2930)
private val TimeColumnWidth: Dp
    @Composable get() = with(LocalDensity.current) { (9.sp.toDp() * 3.2f + 3.dp).coerceIn(34.dp, 54.dp) }
private val DefaultRowHeight = 54.dp
private val MinRowHeight = 44.dp
private val MaxRowHeight = 120.dp

private data class WeekGridData(
    val week: Int,
    val courses: List<CourseSlotEntity>,
    val currentSectionIds: Set<Long>,
    val todayDayOfWeek: Int? = null
)

/** 紧凑周视图：7 个星期列始终铺满屏幕，避免默认横向滚动导致一次只能看见 2~3 天。 */
@Composable
fun WeeklyTimetableGrid(
    courses: List<CourseSlotEntity>,
    currentWeek: Int,
    currentWeekCourseIds: Set<Long> = courses.map { it.sectionId }.toSet(),
    totalWeeks: Int = 30,
    previousCourses: List<CourseSlotEntity> = emptyList(),
    previousWeek: Int = currentWeek - 1,
    previousWeekCourseIds: Set<Long> = emptySet(),
    nextCourses: List<CourseSlotEntity> = emptyList(),
    nextWeek: Int = currentWeek + 1,
    nextWeekCourseIds: Set<Long> = emptySet(),
    periodConfigs: List<PeriodConfigEntity> = emptyList(),
    periodsPerScreen: Int = PeriodConfigDefaults.periodCount,
    onCourseClick: (courseId: Long, sectionId: Long) -> Unit,
    onEmptyClick: (dayOfWeek: Int, startPeriod: Int) -> Unit,
    onWeekSwipe: (Int) -> Unit = {},
    /** 当前周为本周时传入今天（周一=1…周日=7），用于把今天的表头加深刻画；查看其他周时为 null。 */
    todayDayOfWeek: Int? = null,
    /** 本周第一天的日期（周一）；传入后表头数字显示实际日期号，未传时兜底显示星期序号。 */
    weekStartDate: LocalDate? = null,
    showCourseName: Boolean = true,
    showTeacher: Boolean = true,
    showRoom: Boolean = true,
    modifier: Modifier = Modifier
) {
    val vertical = rememberScrollState()
    val pageOffset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dayNames = listOf("一", "二", "三", "四", "五", "六", "日")
    val periodByNumber = remember(periodConfigs) {
        periodConfigs.ifEmpty(PeriodConfigDefaults::entities).associateBy { it.period }
    }
    val pages = listOf(
        WeekGridData(previousWeek, previousCourses, previousWeekCourseIds),
        WeekGridData(currentWeek, courses, currentWeekCourseIds, todayDayOfWeek),
        WeekGridData(nextWeek, nextCourses, nextWeekCourseIds)
    )
    val darkTheme = LocalDarkTheme.current
    val paletteByCourse = remember(courses, previousCourses, nextCourses, darkTheme) {
        buildCoursePaletteMap(courses + previousCourses + nextCourses, darkTheme)
    }

    // 保留教务原始节次号，为没有时间配置的普通课程也保留对应行。
    val totalPeriodCount = maxOf(
        periodByNumber.keys.maxOrNull() ?: 0,
        pages.asSequence().flatMap { it.courses.asSequence() }
            .filter { it.examDate == null }.maxOfOrNull { it.endPeriod } ?: 0
    ).coerceAtLeast(PeriodConfigDefaults.periodCount)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .background(GridBackground, MaterialTheme.shapes.large)
            .clipToBounds()
            .padding(horizontal = 2.dp, vertical = 4.dp)
    ) {
        // 课表区域由外层 weight 提供可用高度。periodsPerScreen 只控制一屏期望展示的节次数，
        // 用来推算纵向行高；所有节次始终渲染，超出部分可上下滚动。
        // 显式引用 BoxWithConstraintsScope，规避 UnusedBoxWithConstraintsScope 的 lint 误报。
        // Android 大字体非线性缩放，分别按每一行的字号计算高度。
        val headerHeight = with(density) { 17.sp.toDp() + 21.sp.toDp() + 6.dp }
        val minimum = with(density) {
            (16.sp.toDp() + 11.sp.toDp() * 2 + 8.dp).coerceAtLeast(MinRowHeight)
        }
        val rowHeight = if (this@BoxWithConstraints.maxHeight != Dp.Infinity && this@BoxWithConstraints.maxHeight > 0.dp) {
            ((this@BoxWithConstraints.maxHeight - headerHeight - 2.dp) / periodsPerScreen)
                .coerceIn(minimum, maxOf(minimum, MaxRowHeight))
        } else {
            DefaultRowHeight
        }
        val pageWidth = this@BoxWithConstraints.maxWidth
        val pageWidthPx = with(density) { pageWidth.toPx() }
        val axis = remember(periodByNumber, totalPeriodCount, rowHeight) {
            buildTimetableTimeAxis(periodByNumber, totalPeriodCount, rowHeight)
        }
        val examsByPage = remember(pages, axis, totalWeeks) {
            pages.map { page -> axis.examBlocks(page.courses, page.week, totalWeeks, page.currentSectionIds) }
        }
        // 末节后仍可滚动查看考试，左侧节次列沿用固定高度。
        val bodyHeights = examsByPage.map { exams -> maxOf(axis.height, exams.maxOfOrNull { it.range.bottom } ?: 0.dp) }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(currentWeek, pageWidthPx) {
                    detectHorizontalDragGestures(
                        onDragStart = {
                            scope.launch { pageOffset.stop() }
                        },
                        onHorizontalDrag = { change, amount ->
                            change.consume()
                            val bounded = (pageOffset.value + amount)
                                .coerceIn(-pageWidthPx, pageWidthPx)
                            scope.launch { pageOffset.snapTo(bounded) }
                        },
                        onDragEnd = {
                            val threshold = pageWidthPx * 0.22f
                            val direction = when {
                                pageOffset.value <= -threshold && currentWeek < 30 -> 1
                                pageOffset.value >= threshold && currentWeek > 1 -> -1
                                else -> 0
                            }
                            scope.launch {
                                if (direction == 0) {
                                    pageOffset.animateTo(0f, tween(durationMillis = 180))
                                } else {
                                    // 松手后继续滑到屏幕外，随后切换周次并把新页面归位。
                                    pageOffset.animateTo(
                                        -direction * pageWidthPx,
                                        tween(durationMillis = 220)
                                    )
                                    // 先把动画页归位，再更新周次；否则更新状态的重组可能在
                                    // pageOffset 仍为 -pageWidth 时把“下一周页面”留在当前视口。
                                    pageOffset.snapTo(0f)
                                    onWeekSwipe(direction)
                                }
                            }
                        },
                        onDragCancel = {
                            scope.launch {
                                pageOffset.animateTo(0f, tween(durationMillis = 180))
                            }
                        }
                    )
                }
        ) {
            // 日期和内容共用横向偏移，只有内容区域参与纵向滚动。
            Box(Modifier.fillMaxWidth().height(headerHeight).clipToBounds()) {
                pages.forEachIndexed { index, page ->
                    WeekHeader(
                        dayNames, weekStartDate?.plusWeeks((page.week - currentWeek).toLong()),
                        page.todayDayOfWeek,
                        Modifier.fillMaxSize()
                            .offset { IntOffset(((index - 1) * pageWidthPx + pageOffset.value).roundToInt(), 0) }
                            .then(if (index == 1) Modifier else Modifier.clearAndSetSemantics {})
                    )
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(vertical)) {
                Box(Modifier.fillMaxWidth().height(bodyHeights[1]).clipToBounds()) {
                    pages.forEachIndexed { index, page ->
                        // 相邻周只用于拖动预览，读屏定位到当前周。
                        val pageSemantics = if (index == 1) Modifier else Modifier.clearAndSetSemantics {}
                        WeekGridPage(
                            modifier = Modifier
                                .requiredWidth(pageWidth)
                                .wrapContentHeight(Alignment.Top, unbounded = true)
                                .height(bodyHeights[index])
                                .offset { IntOffset(((index - 1) * pageWidthPx + pageOffset.value).roundToInt(), 0) }
                                .then(pageSemantics),
                            page = page,
                            totalWeeks = totalWeeks,
                            periodByNumber = periodByNumber,
                            axis = axis,
                            exams = examsByPage[index],
                            bodyHeight = bodyHeights[index],
                            dayNames = dayNames,
                            paletteByCourse = paletteByCourse,

                            showCourseName = showCourseName,
                            showTeacher = showTeacher,
                            showRoom = showRoom,
                            onCourseClick = onCourseClick,
                            onEmptyClick = onEmptyClick
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekHeader(days: List<String>, monday: LocalDate?, today: Int?, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val dateSize = with(LocalDensity.current) { 21.sp.toDp().coerceAtLeast(21.dp) }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text("节次", Modifier.width(TimeColumnWidth), style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant)
        days.forEachIndexed { index, label ->
            val active = today == index + 1
            val date = monday?.plusDays(index.toLong())
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(label, fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 17.sp,
                    color = if (active) scheme.primary else scheme.onSurface)
                Box(
                    Modifier.size(dateSize).background(if (active) scheme.primary else Color.Transparent, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = date?.dayOfMonth?.toString().orEmpty(),
                        color = if (active) scheme.onPrimary else scheme.onSurfaceVariant,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 11.sp, lineHeight = 14.sp,
                        modifier = if (active) Modifier.semantics { contentDescription = "今天，周$label" } else Modifier
                    )
                }
            }
        }
    }
}

@Composable
private fun WeekGridPage(
    modifier: Modifier,
    page: WeekGridData,
    totalWeeks: Int,
    periodByNumber: Map<Int, PeriodConfigEntity>,
    axis: TimetableTimeAxis,
    exams: List<GridCourse>,
    bodyHeight: Dp,
    dayNames: List<String>,
    paletteByCourse: Map<Long, CoursePalette>,
    showCourseName: Boolean,
    showTeacher: Boolean,
    showRoom: Boolean,
    onCourseClick: (courseId: Long, sectionId: Long) -> Unit,
    onEmptyClick: (dayOfWeek: Int, startPeriod: Int) -> Unit
) {
    BoxWithConstraints(modifier = modifier) {
        val dayColumnWidth = ((this@BoxWithConstraints.maxWidth - TimeColumnWidth) / dayNames.size).coerceAtLeast(1.dp)
        val recesses = remember(axis, periodByNumber) { axis.recesses(periodByNumber) }
        recesses.forEach { (label, range) ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = TimeColumnWidth)
                    .offset(y = range.top)
                    .height(range.height)
                    .background(
                        if (LocalDarkTheme.current) {
                            EmptyPeriodBackgroundDark
                        } else {
                            EmptyPeriodBackgroundLight
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    maxLines = 1,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.width(TimeColumnWidth)) {
                Box(modifier = Modifier.height(axis.height).fillMaxWidth()) {
                    axis.rows.forEach { row ->
                        val period = row.period
                        val config = periodByNumber[period]
                        if (config?.isEmpty == true) return@forEach
                        Box(
                            modifier = Modifier
                                .offset(y = row.range.top)
                                .height(row.range.height)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.TopStart
                        ) {
                            Column(modifier = Modifier.padding(start = 2.dp, top = 4.dp)) {
                                Text(
                                    text = period.toString(),
                                    style = MaterialTheme.typography.labelMedium.copy(lineHeight = 16.sp),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                config?.let { listOf(it.startTime, it.endTime) }?.forEach { text ->
                                    Text(
                                        text = text,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 9.sp, lineHeight = 11.sp, letterSpacing = 0.sp
                                        ),
                                        maxLines = 1,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }

            dayNames.forEachIndexed { index, name ->
                val day = index + 1
                val dayCourses = page.courses.filter { it.dayOfWeek == day }
                Column(modifier = Modifier.width(dayColumnWidth)) {
                    Box(
                        modifier = Modifier.height(bodyHeight).fillMaxWidth()
                    ) {
                        axis.periods.forEach { (period, range) ->
                            if (periodByNumber[period]?.isEmpty == true) return@forEach
                            Box(
                                modifier = Modifier
                                    .offset(y = range.top)
                                    .height(range.height)
                                    .fillMaxWidth()
                                    .clickable { onEmptyClick(day, period) }
                                    .semantics {
                                        contentDescription = "周${name}第${period}节空白时段，点击添加课程"
                                    }
                            )
                        }
                        val regular = axis.regularBlocks(dayCourses, page.week)
                        val dayExams = exams.filter { it.course.dayOfWeek == day }
                        layoutDayCourses(regular + dayExams).forEach { (block, laneIndex, laneCount) ->
                            val course = block.course
                            WeekGridCourseCard(
                                course = course,
                                range = block.range,
                                columnWidth = dayColumnWidth,
                                laneIndex = laneIndex,
                                laneCount = laneCount,
                                isCurrentWeek = isCourseInWeek(
                                    course = course,
                                    week = page.week,
                                    totalWeeks = totalWeeks,
                                    fallbackSectionIds = page.currentSectionIds
                                ),
                                currentWeek = page.week,
                                totalWeeks = totalWeeks,
                                palette = paletteByCourse[course.courseId],
                                showCourseName = showCourseName,
                                showTeacher = showTeacher,
                                showRoom = showRoom,
                                onClick = { onCourseClick(course.courseId, course.sectionId) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GridLegend(modifier: Modifier = Modifier) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        LegendItem(Color(0xFFE78FB3), "手动")
        LegendItem(Color(0xFF8C79C9), "单/双周")
        LegendItem(MaterialTheme.colorScheme.tertiary, "考试", dashed = true)
    }
}

@Composable
private fun LegendItem(color: Color, text: String, dashed: Boolean = false) {
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = if (dashed) {
                Modifier.width(12.dp).height(10.dp).examOutline(color)
            } else {
                Modifier.width(8.dp).height(8.dp).background(color, MaterialTheme.shapes.small)
            }
        )
        Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
