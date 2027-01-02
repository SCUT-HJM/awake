package com.example.awake.data.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ScaleXSpan
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.awake.AwakeApplication
import com.example.awake.R
import com.example.awake.data.local.CourseSlotEntity
import com.example.awake.data.local.PeriodConfigDefaults
import com.example.awake.data.local.PeriodConfigEntity
import com.example.awake.data.repository.TimetableDisplaySettingsStore
import com.example.awake.ui.components.PositionedCourse
import com.example.awake.ui.components.TimetableRange
import com.example.awake.ui.components.cardLineBudget
import com.example.awake.ui.components.gridCardText
import com.example.awake.ui.components.isCourseInWeek
import com.example.awake.ui.components.weekParityLabel
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/** ListView 按时间分段渲染，每个分段内的卡片按主界面坐标排布。 */
class AwakeWidgetListService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1)
        return WeekRowsFactory(applicationContext, widgetId)
    }

    private class WeekRowsFactory(
        private val context: Context,
        private val widgetId: Int
    ) : RemoteViewsFactory {
        private data class Week(
            val timetableId: Long,
            val number: Int,
            val totalWeeks: Int,
            val currentSectionIds: Set<Long>,
            val periods: Map<Int, PeriodConfigEntity>,
            val showCourseName: Boolean,
            val showTeacher: Boolean,
            val showRoom: Boolean,
            val palette: WidgetPalette,
            val dayWidthPx: Float,
            val segments: List<WidgetGridSegment>
        ) {
            fun openIntent() = Intent()
                .putExtra(WidgetNavigation.EXTRA_TIMETABLE_ID, timetableId)
                .putExtra(WidgetNavigation.EXTRA_WEEK, number)
        }

        @Volatile
        private var week: Week? = null

        override fun onCreate() = Unit

        @Synchronized
        override fun onDataSetChanged() {
            val app = context.applicationContext as? AwakeApplication ?: return
            week = runBlocking(Dispatchers.IO) {
                runCatching { loadWeek(app) }.getOrElse { week }
            }
        }

        private suspend fun loadWeek(app: AwakeApplication): Week? {
            val local = app.container.localRepository
            val prefs = AwakeWidgetPrefs(context)
            val timetable = prefs.timetableId(widgetId)?.let { local.getTimetableOrNull(it) }
                ?: app.container.timetableSelectionStore.read()?.let { local.getTimetableOrNull(it) }
                ?: local.getFirstTimetable()
                ?: return null
            val totalWeeks = timetable.totalWeeks.coerceIn(1, 30)
            val number = prefs.week(widgetId).takeIf { it in 1..totalWeeks }
                ?: currentWeekOf(timetable)?.coerceAtMost(totalWeeks) ?: 1
            val settings = TimetableDisplaySettingsStore(context)
            val periods = local.getPeriodConfigsFor(timetable)
                .ifEmpty(PeriodConfigDefaults::entities).associateBy { it.period }
            val current = local.observeCourses(timetable.id, number).first()
            val courses = if (settings.showOtherWeeks.value) {
                local.observeCoursesThroughEnd(timetable.id, number).first()
            } else {
                current
            }
            val currentIds = current.mapTo(mutableSetOf()) { it.sectionId }
            val dimensions = widgetDimensions(context, widgetId)
            val rowHeight = dimensions.rowHeight(context.resources.configuration.fontScale)
            return Week(
                timetableId = timetable.id,
                number = number,
                totalWeeks = totalWeeks,
                currentSectionIds = currentIds,
                periods = periods,
                showCourseName = settings.showCourseName.value,
                showTeacher = settings.showTeacher.value,
                showRoom = settings.showRoom.value,
                palette = WidgetPalette.from(context),
                // 两侧各 10dp 内边距，节次栏 32dp，与 widget_timetable.xml 一致。
                dayWidthPx = pixels((dimensions.width - 52).coerceAtLeast(7).dp) / 7f,
                segments = buildWidgetWeekSegments(periods, courses, number, totalWeeks, currentIds, rowHeight)
            )
        }

        override fun getCount(): Int = week?.segments?.size ?: 0

        override fun getViewAt(position: Int): RemoteViews? {
            val week = week ?: return null
            val band = week.segments.getOrNull(position) ?: return null
            val views = remoteViews(R.layout.widget_grid_band)
            views.setViewPadding(R.id.widget_grid_band_height, 0, 0, 0, heightPx(band.range))
            views.setOnClickFillInIntent(R.id.widget_grid_band, week.openIntent())

            views.removeAllViews(R.id.widget_grid_labels)
            for (row in band.periods) {
                val config = week.periods[row.period]
                if (config?.isEmpty == true) continue
                val label = remoteViews(R.layout.widget_grid_period)
                label.setViewPadding(R.id.widget_grid_period, 0, offsetPx(row.range.top, band), 0, 0)
                label.setTextViewText(R.id.widget_grid_period_number, row.period.toString())
                label.setTextViewText(R.id.widget_grid_period_time, config?.let { "${it.startTime}\n${it.endTime}" })
                label.setTextColor(R.id.widget_grid_period_number, week.palette.textPrimary)
                label.setTextColor(R.id.widget_grid_period_time, week.palette.textSecondary)
                views.addView(R.id.widget_grid_labels, label)
            }

            views.removeAllViews(R.id.widget_grid_recesses)
            for (recess in band.recesses) {
                val stripe = remoteViews(R.layout.widget_grid_recess)
                stripe.setViewPadding(R.id.widget_grid_recess, 0, offsetPx(recess.range.top, band), 0, 0)
                stripe.setTextViewText(R.id.widget_grid_recess_label, recess.label)
                stripe.setTextColor(R.id.widget_grid_recess_label, week.palette.textSecondary)
                stripe.setInt(
                    R.id.widget_grid_recess_label, "setBackgroundColor", week.palette.emptyPeriodBackground
                )
                views.addView(R.id.widget_grid_recesses, stripe)
            }

            val byDay = band.courses.groupBy { it.block.course.dayOfWeek }
            dayIds.forEachIndexed { index, dayId ->
                views.removeAllViews(dayId)
                val groups = byDay[index + 1].orEmpty().groupBy { it.groupTop }
                for (group in groups.values) {
                    // 每组使用自己的等宽列，前后两组可以有不同的列数。
                    val layer = remoteViews(R.layout.widget_grid_layer)
                    val byLane = group.groupBy { it.laneIndex }
                    for (laneIndex in 0 until group.first().laneCount) {
                        val lane = remoteViews(R.layout.widget_grid_lane)
                        for (placement in byLane[laneIndex].orEmpty()) {
                            lane.addView(R.id.widget_grid_lane, card(week, band, placement))
                        }
                        layer.addView(R.id.widget_grid_layer, lane)
                    }
                    views.addView(dayId, layer)
                }
            }
            return views
        }

        private fun card(week: Week, band: WidgetGridSegment, placement: PositionedCourse): RemoteViews {
            val (course, range) = placement.block
            val exam = course.examDate != null
            val height = if (exam) range.height else (range.height - 5.dp).coerceAtLeast(minOf(28.dp, range.height))
            val verticalInset = if (exam) 0.dp else minOf(2.dp, height / 4f)
            val face = TimetableRange(range.top + verticalInset, range.top + height - verticalInset)
            val horizontalInset = pixels(if (placement.laneCount == 1) 3.dp else 1.dp)
            val isCurrent = isCourseInWeek(course, week.number, week.totalWeeks, week.currentSectionIds)
            val colors = week.palette.card(course.color, exam, isCurrent)
            val name = when {
                !week.showCourseName -> null
                exam -> course.name.removeSuffix("（考试）").takeIf(String::isNotBlank)
                else -> course.name.ifBlank { "未命名" }
            }
            return widgetCardViews(context, colors, exam).apply {
                setViewPadding(
                    R.id.widget_grid_card_position, horizontalInset, offsetPx(face.top, band), horizontalInset, 0
                )
                setViewPadding(R.id.widget_grid_card_height, 0, 0, 0, heightPx(face))
                val available = week.dayWidthPx / placement.laneCount - 2 * (horizontalInset + pixels(1.dp))
                bindCardText(week, course, name, heightPx(face), available, isCurrent, colors.text)
                setContentDescription(R.id.widget_grid_card_face, buildString {
                    if (name != null) append("${name}，")
                    if (exam) append("考试，${course.examDate}，${course.exactStartTime}–${course.exactEndTime}")
                    else append("第${course.startPeriod}到${course.endPeriod}节")
                    if (week.showRoom && course.room.isNotBlank()) append("，${course.room}")
                    if (week.showTeacher && course.teacher.isNotBlank()) append("，${course.teacher}")
                    if (!isCurrent) append("，非本周课程")
                })
                setOnClickFillInIntent(R.id.widget_grid_card_face, week.openIntent())
            }
        }

        private fun RemoteViews.bindCardText(
            week: Week,
            course: CourseSlotEntity,
            name: String?,
            heightPx: Int,
            widthPx: Float,
            current: Boolean,
            color: Int
        ) {
            val metrics = context.resources.displayMetrics
            fun sp(value: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, metrics)
            val compact = widthPx < sp(26f)
            val titleSize = if (compact) 8.5f else 10f
            val detailSize = if (compact) 8f else 9f
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD; textSize = sp(titleSize) }
            val detail = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = sp(detailSize) }
            val digits = Paint(detail).apply {
                typeface = Typeface.create("sans-serif-condensed", Typeface.NORMAL)
                textScaleX = 0.9f
            }
            // RemoteViews 可传递 ScaleXSpan。测量与最终渲染共用缩放值，数字不换行、不截断。
            val digitScale = ((widthPx - 2) / digits.measureText("00:00")).coerceIn(0.58f, 1f)
            digits.textScaleX *= digitScale
            val clocksFit = course.examDate != null &&
                listOf(course.exactStartTime, course.exactEndTime).all { !it.isNullOrBlank() && digits.measureText(it) <= widthPx - 1 }
            val lines = cardLineBudget(
                heightPx - pixels(5.dp), maxOf(paint.fontSpacing, sp(titleSize) * 1.45f).roundToInt(),
                digits.fontSpacing.roundToInt(), clocksFit
            )
            val text = gridCardText(
                lines, name, course.room.takeIf { week.showRoom }, course.teacher.takeIf { week.showTeacher },
                course.examDate != null, course.exactStartTime, course.exactEndTime, current,
                weekParityLabel(course.rawWeekText, week.number, week.totalWeeks),
                fitsTitle = { paint.measureText(it) <= widthPx - 1 },
                fitsDetail = { detail.measureText(it) <= widthPx - 1 },
                fitsLocation = { digits.measureText(it) <= widthPx - 1 }
            )
            fun condensed(value: String?): CharSequence? {
                if (value.isNullOrBlank() || digitScale == 1f) return value
                return SpannableString(value).apply {
                    setSpan(ScaleXSpan(digitScale), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
            fun bind(id: Int, value: CharSequence?, size: Float = detailSize) {
                bindText(id, value, color)
                setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_SP, size)
            }
            bind(R.id.widget_grid_card_badge, text.badge)
            bind(R.id.widget_grid_card_name, text.title.takeIf { it.isNotEmpty() }?.joinToString("\n"), titleSize)
            bind(R.id.widget_grid_card_start, condensed(text.start))
            bind(R.id.widget_grid_card_end, condensed(text.end))
            bind(R.id.widget_grid_card_room, condensed(text.room))
            bind(R.id.widget_grid_card_details, text.teacher, 8f)
            setInt(R.id.widget_grid_card_name, "setMaxLines", text.title.size.coerceAtLeast(1))
            setInt(R.id.widget_grid_card_details, "setMaxLines", 1)
        }

        private fun RemoteViews.bindText(id: Int, text: CharSequence?, color: Int) {
            setViewVisibility(id, if (text == null) View.GONE else View.VISIBLE)
            if (text != null) {
                setTextViewText(id, text)
                setTextColor(id, color)
            }
        }

        private fun remoteViews(layout: Int) = RemoteViews(context.packageName, layout)
        private fun pixels(dp: Dp) = (dp.value * context.resources.displayMetrics.density).roundToInt()
        private fun offsetPx(top: Dp, band: WidgetGridSegment) = pixels(top) - pixels(band.range.top)
        private fun heightPx(range: TimetableRange) = (pixels(range.bottom) - pixels(range.top)).coerceAtLeast(1)

        override fun getViewTypeCount(): Int = 1
        override fun getItemId(position: Int): Long = position.toLong()
        override fun hasStableIds(): Boolean = true
        override fun getLoadingView(): RemoteViews? = null
        override fun onDestroy() = Unit

        private val dayIds = intArrayOf(
            R.id.widget_grid_day_1, R.id.widget_grid_day_2, R.id.widget_grid_day_3, R.id.widget_grid_day_4,
            R.id.widget_grid_day_5, R.id.widget_grid_day_6, R.id.widget_grid_day_7
        )
    }
}

internal fun widgetCardViews(context: Context, colors: WidgetPalette.CardColors, exam: Boolean): RemoteViews =
    RemoteViews(context.packageName, R.layout.widget_grid_card).apply {
        val outline = if (exam) R.drawable.widget_grid_exam_outline else R.drawable.widget_grid_course_outline
        val fill = R.id.widget_grid_card_fill
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // 清掉桌面可能复用的旧底图，直接给每个 View 设置底色，避免共享图片滤镜。
            setImageViewResource(fill, 0)
            setInt(fill, "setBackgroundColor", colors.fill)
            setViewOutlinePreferredRadius(fill, 8f, TypedValue.COMPLEX_UNIT_DIP)
        } else {
            // 旧版 RemoteViews 不支持设置圆角轮廓，逐卡加载独立的圆角底图再染色。
            setImageViewResource(fill, R.drawable.widget_grid_card_fill)
            setInt(fill, "setColorFilter", colors.fill)
        }
        setImageViewResource(R.id.widget_grid_card_outline, outline)
        setInt(R.id.widget_grid_card_outline, "setColorFilter", colors.border)
    }
