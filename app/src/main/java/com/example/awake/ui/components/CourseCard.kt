package com.example.awake.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.awake.data.local.CourseSlotEntity
import com.example.awake.ui.theme.LocalDarkTheme
import com.example.awake.ui.theme.awakeColorScheme
import com.example.awake.ui.theme.timetableBackground

data class CoursePalette(
    val background: Color,
    val accent: Color
)

@Composable
fun CourseCard(course: CourseSlotEntity, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val palette = paletteForAccent(course.color, LocalDarkTheme.current)
    val accent = palette.accent
    Surface(
        modifier = modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        tonalElevation = 1.dp,
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(modifier = Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                modifier = Modifier
                    .width(5.dp)
                    .height(58.dp)
                    .background(accent, RoundedCornerShape(4.dp))
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(course.name.ifBlank { "未命名课程" }, style = MaterialTheme.typography.titleMedium)
                if (course.teacher.isNotBlank()) Text(course.teacher, style = MaterialTheme.typography.bodySmall)
                if (course.room.isNotBlank()) Text(course.room, style = MaterialTheme.typography.bodySmall)
                Text("第${course.startPeriod}-${course.endPeriod}节 · ${course.rawWeekText}", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
internal fun WeekGridCourseCard(
    course: CourseSlotEntity,
    range: TimetableRange,
    columnWidth: Dp,
    laneIndex: Int = 0,
    laneCount: Int = 1,
    isCurrentWeek: Boolean = true,
    currentWeek: Int = 1,
    totalWeeks: Int = 30,
    palette: CoursePalette? = null,
    showCourseName: Boolean = true,
    showTeacher: Boolean = true,
    showRoom: Boolean = true,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val dark = LocalDarkTheme.current
    val exam = course.examDate != null
    val colors = cardColors(palette ?: paletteForAccent(course.color, dark), dark, exam, isCurrentWeek)
    val height = if (exam) range.height else (range.height - 5.dp).coerceAtLeast(minOf(28.dp, range.height))
    val compact = laneCount > 1
    val laneWidth = (columnWidth / laneCount).coerceAtLeast(1.dp)
    val inset = if (compact) 1.dp else 2.dp
    val shape = RoundedCornerShape(8.dp)
    val outline = if (exam) Modifier.examOutline(colors.border) else Modifier.border(1.dp, colors.border, shape)
    val density = LocalDensity.current
    val measure = rememberTextMeasurer()
    val lineHeight = if (compact) 11.sp else 13.sp
    val heading = TextStyle(
        fontSize = if (compact) 9.sp else 11.sp, lineHeight = lineHeight, fontWeight = FontWeight.Bold,
        color = colors.text, textAlign = TextAlign.Center, letterSpacing = 0.sp
    )
    val detail = heading.copy(fontSize = if (compact) 8.sp else 10.sp, fontWeight = FontWeight.Normal)
    val widthPx = with(density) { (laneWidth - inset * 4).roundToPx() } - 1
    val verticalPadding = if (exam) 2.dp else 4.dp
    // 字体回退可能会把中文行高撑大，按排版结果分配行数。
    val linePx = remember(measure, heading, detail) {
        maxOf(
            measure.measure("课", style = heading).size.height,
            measure.measure("考", style = detail).size.height,
            measure.measure("09:00", style = detail).size.height
        )
    }
    val heightPx = with(density) { (height - verticalPadding * 2).roundToPx() }
    val locationStyle = remember(measure, widthPx, detail, compact, density) {
        // 七列同屏并排时，先压缩数字的字宽，给时钟和房号保留完整的一行。
        val numeric = if (compact) {
            detail.copy(fontSize = with(density) { minOf(8.sp.toDp(), 9.5.dp).toSp() })
        } else detail
        val fullWidth = measure.measure(if (compact) "00:00" else "A0000", style = numeric).size.width
        val scale = ((widthPx - 4f) / fullWidth.coerceAtLeast(1)).coerceIn(0.52f, 1f)
        numeric.copy(textGeometricTransform = TextGeometricTransform(scaleX = scale))
    }
    val name = (if (exam) course.name.removeSuffix("（考试）") else course.name)
        .ifBlank { "未命名" }.takeIf { showCourseName }
    val room = course.room.takeIf { showRoom && it.isNotBlank() }
    val teacher = course.teacher.takeIf { showTeacher && it.isNotBlank() }
    val content = remember(course, heightPx, linePx, measure, widthPx, heading, locationStyle, name, room, teacher, isCurrentWeek, currentWeek, totalWeeks) {
        fun fits(text: String, style: TextStyle) =
            measure.measure(AnnotatedString(text), style = style, maxLines = 1, softWrap = false).size.width <= widthPx
        val clocksFit = exam && course.exactStartTime?.let { fits(it, locationStyle) } == true &&
            course.exactEndTime?.let { fits(it, locationStyle) } == true
        val clockPx = if (clocksFit) measure.measure("09:00", style = locationStyle).size.height else linePx
        gridCardText(
            cardLineBudget(heightPx, linePx, clockPx, clocksFit), name, room, teacher, exam, course.exactStartTime, course.exactEndTime, isCurrentWeek,
            weekParityLabel(course.rawWeekText, currentWeek, totalWeeks),
            fitsTitle = { fits(it, heading) }, fitsDetail = { fits(it, detail) },
            fitsLocation = { fits(it, locationStyle) }
        )
    }
    Box(
        modifier = modifier
            .offset(x = laneWidth * laneIndex, y = range.top)
            .width(laneWidth)
            .height(height)
            .padding(horizontal = inset, vertical = if (exam) 0.dp else 2.dp)
            .clip(shape)
            .background(colors.fill)
            .then(outline)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = inset, vertical = 2.dp)
            .semantics {
                contentDescription = listOfNotNull(
                    name,
                    if (exam) "考试，${course.examDate}，${course.exactStartTime}–${course.exactEndTime}"
                    else "第${course.startPeriod}到${course.endPeriod}节",
                    room, teacher, "非本周课程".takeUnless { isCurrentWeek }
                ).joinToString("，")
            },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            content.badge?.let { Text(it, style = detail, maxLines = 1) }
            content.title.forEach { Text(it, style = heading, maxLines = 1) }
            content.start?.let { Text(it, style = locationStyle, maxLines = 1) }
            content.end?.let { Text(it, style = locationStyle, maxLines = 1) }
            content.room?.let { Text(it, style = locationStyle, maxLines = 1) }
            content.teacher?.let { Text(it, style = detail.copy(fontSize = if (compact) 8.sp else 9.sp), maxLines = 1) }
        }
    }
}

internal data class GridCardColors(val fill: Color, val border: Color, val text: Color)

internal fun cardColors(palette: CoursePalette, dark: Boolean, exam: Boolean, current: Boolean): GridCardColors {
    val theme = awakeColorScheme(dark)
    val fill = palette.background
    val border = if (exam) theme.tertiary else lerp(fill, palette.accent, 0.75f)
    if (current) return GridCardColors(fill, border, theme.onSurface)
    val paper = timetableBackground(dark)
    return GridCardColors(
        lerp(paper, fill, 0.32f), lerp(paper, border, 0.48f),
        if (dark) Color(0xFFB3BCD2) else Color(0xFF535D75)
    )
}

internal fun Modifier.examOutline(color: Color): Modifier = drawWithCache {
    val width = 2.dp.toPx()
    val inset = width / 2
    val radius = CornerRadius((size.minDimension / 2 - inset).coerceIn(0f, 8.dp.toPx() - inset))
    val stroke = Stroke(width = width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 2.dp.toPx())))
    onDrawWithContent {
        drawContent()
        drawRoundRect(
            color = color,
            topLeft = Offset(inset, inset),
            size = Size((size.width - width).coerceAtLeast(0f), (size.height - width).coerceAtLeast(0f)),
            cornerRadius = radius,
            style = stroke
        )
    }
}


/**
 * 由课程主记录存储的颜色（accent）派生卡片配色。
 * 浅色模式：背景取同一色相的低饱和浅色；深色模式：取低明度深色，
 * 保证主题文字色（浅色下深字 / 深色下白字）在两种背景上都可读。
 */
internal fun paletteForAccent(color: Int, dark: Boolean = false): CoursePalette {
    val (hue, _, _) = rgbToHsv(color)
    return if (dark) {
        CoursePalette(
            background = Color.hsv(hue, saturation = 0.28f, value = 0.36f),
            accent = Color.hsv(hue, saturation = 0.80f, value = 0.90f)
        )
    } else {
        CoursePalette(
            background = Color.hsv(hue, saturation = 0.20f, value = 1.0f),
            accent = Color.hsv(hue, saturation = 0.72f, value = 0.78f)
        )
    }
}

/**
 * 为当前课表中的课程构建颜色映射：键为课程主记录 id。
 * 同一门课（所有时段）天然共享同一份存储颜色。
 */
internal fun buildCoursePaletteMap(courses: List<CourseSlotEntity>, dark: Boolean = false): Map<Long, CoursePalette> =
    courses.associate { it.courseId to paletteForAccent(it.color, dark) }

private fun rgbToHsv(color: Int): Triple<Float, Float, Float> {
    val r = (color shr 16 and 0xFF) / 255f
    val g = (color shr 8 and 0xFF) / 255f
    val b = (color and 0xFF) / 255f
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val delta = max - min
    val hue = when {
        delta <= 0f -> 0f
        max == r -> 60f * (((g - b) / delta) % 6f)
        max == g -> 60f * ((b - r) / delta + 2f)
        else -> 60f * ((r - g) / delta + 4f)
    }.let { if (it < 0f) it + 360f else it }
    val saturation = if (max <= 0f) 0f else delta / max
    return Triple(hue, saturation, max)
}

/**
 * 只在当前周落入带单双周标记的那一段时显示标签。
 *
 * 例如“1-3周(单),4-14周”在第 1～3 周显示“单周”，进入第 4 周后不再显示标签，
 * 不把整门课笼统地标成“分段”或“教务同步”。这里按区间判断，不按单双周过滤，
 * 因此第 2 周看到第 1～3 周的半透明课程时仍能看到“单周”提示。
 */
internal fun weekParityLabel(raw: String, currentWeek: Int, totalWeeks: Int = 30): String? {
    val normalized = raw
        .replace('（', '(')
        .replace('）', ')')
        .replace('—', '-')
        .replace('~', '-')
        .replace('至', '-')
        .replace('到', '-')
        .lowercase()
    val tokens = normalized.split(',', '，', '、', ';', '；', '|', '/')
    return tokens.firstNotNullOfOrNull { token ->
        val parity = when {
            token.contains("单") || token.contains("odd") -> "单周"
            token.contains("双") || token.contains("even") -> "双周"
            else -> null
        } ?: return@firstNotNullOfOrNull null

        val weeks = Regex("\\d+").findAll(token).mapNotNull { it.value.toIntOrNull() }.toList()
        val start = weeks.firstOrNull() ?: 1
        val end = weeks.getOrNull(1) ?: start.takeIf { weeks.isNotEmpty() } ?: totalWeeks
        if (currentWeek in start..end) parity else null
    }
}
