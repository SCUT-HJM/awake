package com.example.awake.ui.components

/** 只改变卡片显示。详情、读屏和分享继续使用原始地点。 */
private val roomNumber = Regex("""(?:^|[\s·,，/]|[楼栋馆区部室])([A-Za-z]{0,3}[-]?\d{3,5}[A-Za-z]?(?:-\d{1,3})?)(?:教室|室)?$""")
private val teachingBuilding = Regex("""^第([一二三四五六七八九十]{1,3})教学楼$""")
private val campus = Regex("""^(?:校本部|本部校区|番禺校区|五山校区|大学城校区)[\s·,，-]*""")
private val spaces = Regex("""\s+""")

internal fun shortLocation(raw: String, fits: (String) -> Boolean): String {
    val text = raw.trim().replace(spaces, " ")
    if (fits(text)) return text
    val number = roomNumber.find(text)?.groupValues?.get(1)
    if (number != null) {
        val local = text.replaceFirst(campus, "")
        if (fits(local)) return local
        if (fits(number)) {
            val building = local.substringBeforeLast(number).trim()
            if (building.isNotEmpty() && fits(building + number)) return building + number
            val numeral = teachingBuilding.matchEntire(building)?.groupValues?.get(1)
            if (numeral != null && fits("${numeral}教 $number")) return "${numeral}教 $number"
            return number
        }
        // 不能从不完整的房号判断教室。保留完整地点给详情和读屏。
        return ""
    }
    return text.ellipsize(fits, middle = true)
}

private fun String.ellipsize(fits: (String) -> Boolean, middle: Boolean = false): String {
    if (fits(this)) return this
    // 卡片最多显示数个字，避免在很长的导入文本上逐字回退。
    for (n in minOf(length - 1, 32) downTo 1) {
        val tail = if (middle) n / 2 else 0
        val head = take(n - tail).trimEnd()
        val suffix = takeLast(tail)
        if (head.lastOrNull()?.isHighSurrogate() == true || suffix.firstOrNull()?.isLowSurrogate() == true) continue
        val candidate = head + "…" + suffix
        if (fits(candidate)) return candidate
    }
    return if (fits("…")) "…" else ""
}

private val word = Regex("""[A-Za-z0-9]+|[^\s]""")

internal fun titleRows(raw: String, limit: Int, fits: (String) -> Boolean): List<String> {
    if (limit <= 0 || raw.isBlank()) return emptyList()
    val text = raw.trim().replace(spaces, " ")
    if (fits(text)) return listOf(text)
    val rows = mutableListOf<String>()
    var line = ""
    var previousEnd = 0
    for (part in word.findAll(text)) {
        val token = part.value
        val separator = if (previousEnd < part.range.first && line.isNotEmpty()) " " else ""
        previousEnd = part.range.last + 1
        val candidate = line + separator + token
        if (fits(candidate)) {
            line = candidate
        } else {
            if (line.isNotEmpty()) {
                if (rows.size == limit - 1) {
                    val shortened = (line + "…").ellipsize(fits)
                    if (shortened != "…") line = shortened
                    break
                }
                rows += line
            }
            // 超过整列宽度的英文单词缩写到一行，不把尾字母挤到下一行。
            line = token.ellipsize(fits)
        }
    }
    if (line.length == 1 && rows.isNotEmpty()) {
        val last = rows.last()
        if (last.length >= 3 && last.last() in '一'..'鿿' && line.first() in '一'..'鿿' && fits(last.last() + line)) {
            rows[rows.lastIndex] = last.dropLast(1)
            line = last.last() + line
        }
    }
    if (line.isNotEmpty()) rows += line
    if ("…" in rows && text.all { it.isLetter() && it.code < 128 || it == ' ' }) {
        // 例如半列中连 “M…” 都放不下时，用首字母 ML，避免一整行只有省略号。
        val initials = text.split(' ').joinToString("") { it.take(1).uppercase() }
        if (initials.length > 1 && fits(initials)) return listOf(initials)
        if (initials.length in 2..limit && initials.all { fits(it.toString()) }) {
            return initials.map { it.toString() }
        }
    }
    return rows
}

internal data class GridCardText(
    val badge: String? = null,
    val title: List<String> = emptyList(),
    val start: String? = null,
    val end: String? = null,
    val room: String? = null,
    val teacher: String? = null
)

/** 数字行常比中文标题行矮，按两行完整时刻的实际高度回收可用空间。 */
internal fun cardLineBudget(heightPx: Int, titlePx: Int, clockPx: Int, fitsBothClocks: Boolean): Int {
    val line = titlePx.coerceAtLeast(1)
    val lines = heightPx / line
    if (lines < 5 || !fitsBothClocks) return lines
    return 2 + (heightPx - 2 * clockPx.coerceIn(1, line)) / line
}

/** Compose 和 RemoteViews 按同一优先级分配可用行数。时刻必须整段放得下。 */
internal fun gridCardText(
    lines: Int,
    title: String?,
    room: String?,
    teacher: String?,
    exam: Boolean,
    start: String?,
    end: String?,
    current: Boolean,
    parity: String?,
    fitsTitle: (String) -> Boolean,
    fitsDetail: (String) -> Boolean,
    fitsLocation: (String) -> Boolean = fitsDetail
): GridCardText {
    if (lines < 1) return GridCardText()
    var left = lines
    fun reserve(value: String?): String? {
        if (left <= 0 || value.isNullOrBlank()) return null
        left--
        return value
    }
    val examLabel = if (exam) reserve("考") else null
    val clock = if (exam) reserve(start?.takeIf(fitsLocation)) else null
    val minimum = if (!title.isNullOrBlank() && left > 0) 1 else 0
    left -= minimum
    val location = reserve(room?.takeIf { it.isNotBlank() }?.let { shortLocation(it, fitsLocation) })
    val status = if (exam) examLabel else reserve(
        (if (!current) "非本周" else parity)?.takeIf(fitsDetail)
    )
    // 科目至少能用两行时，优先于结束时间；再短的考试也先保留开考时间和地点。
    val titleLimit = if (clock != null && left >= 2 && end?.let(fitsLocation) == true) left - 1 else left
    val name = titleRows(title.orEmpty(), minOf(4, minimum + titleLimit), fitsTitle)
    left -= name.size - minimum
    val finish = if (clock != null) reserve(end?.takeIf(fitsLocation)) else null
    // 考试、非本周和长课名的卡片少放一行；只开启教师时仍保留可见信息。
    val showTeacher = title.isNullOrBlank() || (current && !exam && title.length < 6)
    val instructor = if (showTeacher && left > 0) reserve(teacher?.trim()?.takeIf(fitsDetail)) else null
    return GridCardText(status, name, clock, finish, location, instructor)
}
