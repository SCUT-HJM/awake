package com.example.awake.ui.navigation

import com.example.awake.domain.usecase.SessionKind
import com.example.awake.ui.importterm.ImportMethod

object Routes {
    const val TIMETABLE = "timetable"
    const val SCHOOL_PICKER = "school-picker/{mode}"
    const val LOGIN = "login?school={school}&returnTo={returnTo}"
    const val TERM_IMPORT = "term-import?mode={mode}&school={school}&method={method}"
    const val SETTINGS = "settings"
    const val MESSAGES = "messages"
    const val COURSE_DETAIL = "course-detail/{courseId}?sectionId={sectionId}"
    const val COURSE_EDITOR =
        "course-editor/{timetableId}/{dayOfWeek}/{startPeriod}?sectionId={sectionId}&masterId={masterId}"
    const val SESSION_EDITOR = "lab-editor/{courseId}?sectionId={sectionId}&kind={kind}"

    /** 学校选择页；mode 会透传给后续导入页。 */
    fun schoolPicker(mode: String) = "school-picker/$mode"

    /** 导入页模式：add = 添加新课表（可多选，一律新建）；overwrite = 覆盖当前课表（单选）。 */
    fun termImport(mode: String, school: String = "SCUT", method: ImportMethod = ImportMethod.SCHOOL) =
        "term-import?mode=$mode&school=$school&method=${method.name}"

    fun login(school: String = "SCUT", returnTo: String = "import") =
        "login?school=$school&returnTo=$returnTo"

    fun courseDetail(courseId: Long, sectionId: Long) = "course-detail/$courseId?sectionId=$sectionId"

    fun sessionEditor(courseId: Long, sectionId: Long, kind: SessionKind) =
        "lab-editor/$courseId?sectionId=$sectionId&kind=${kind.name}"

    fun courseEditor(
        timetableId: Long,
        dayOfWeek: Int,
        startPeriod: Int,
        sectionId: Long = -1L,
        masterId: Long = -1L
    ) = "course-editor/$timetableId/$dayOfWeek/$startPeriod?sectionId=$sectionId&masterId=$masterId"
}
