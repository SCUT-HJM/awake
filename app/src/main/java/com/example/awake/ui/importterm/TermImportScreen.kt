package com.example.awake.ui.importterm

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.awake.data.local.JnuCampus
import com.example.awake.data.widget.validTermDate
import com.example.awake.domain.model.SchoolCode
import com.example.awake.ui.components.TermStartField
import com.example.awake.ui.components.TimetableSyncReviewDialog
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

enum class ImportMethod { SCHOOL, JSON, BLANK }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TermImportScreen(
    viewModel: TermImportViewModel,
    onBack: () -> Unit,
    onDone: () -> Unit,
    onLogin: (String) -> Unit = {},
    onSwitchSchool: () -> Unit = {},
    initialMethod: ImportMethod = ImportMethod.SCHOOL
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showCustomTermDialog by remember { mutableStateOf(false) }
    var jsonText by remember { mutableStateOf("") }
    var blankLabel by rememberSaveable { mutableStateOf("") }
    var termMenuExpanded by remember { mutableStateOf(false) }
    var academicYearMenuExpanded by remember { mutableStateOf(false) }
    var semesterMenuExpanded by remember { mutableStateOf(false) }
    var campusMenuExpanded by remember { mutableStateOf(false) }
    val staged = state.terms.filter { it.selected }
    val focused = staged.firstOrNull { it.key == state.focusedTermKey } ?: staged.lastOrNull()
    var addingAnother by rememberSaveable(focused?.key, focused?.previewed) { mutableStateOf(false) }
    val showSources = focused == null || addingAnother
    var method by rememberSaveable(showSources) {
        mutableStateOf(if (focused == null) initialMethod else ImportMethod.SCHOOL)
    }
    val focus = LocalFocusManager.current
    val sourceList = rememberLazyListState()
    val reviewList = rememberLazyListState()
    LaunchedEffect(showSources, focused?.key) {
        focus.clearFocus()
        if (!showSources) reviewList.scrollToItem(0)
    }

    fun navigateBack() {
        when {
            showSources && focused == null && initialMethod != ImportMethod.SCHOOL -> onBack()
            showSources && method != ImportMethod.SCHOOL -> method = ImportMethod.SCHOOL
            addingAnother && focused != null -> addingAnother = false
            else -> onBack()
        }
    }
    BackHandler(enabled = state.busy || (showSources && method != ImportMethod.SCHOOL) || (addingAnother && focused != null)) {
        if (!state.busy) navigateBack()
    }

    // 从登录页返回也会重新进入此组合，重新检查会话并加载学年。
    if (showSources && method == ImportMethod.SCHOOL) {
        LaunchedEffect(state.isLoggedIn, state.selectedSchool) {
            viewModel.loadAcademicYears(force = true)
        }
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(when {
                    !showSources -> "核对待导入课表"
                    method == ImportMethod.JSON -> "JSON 导入"
                    method == ImportMethod.BLANK -> "新建空课表"
                    else -> "选择导入课表"
                }) },
                navigationIcon = {
                    IconButton(onClick = ::navigateBack, enabled = !state.busy) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    if (showSources && method == ImportMethod.SCHOOL) IconButton(onClick = { showCustomTermDialog = true }, enabled = !state.busy && state.previewingTermKey == null) {
                        Icon(Icons.Default.Add, contentDescription = "添加自定义学期")
                    }
                }
            )
        },
        bottomBar = {
            if (staged.isNotEmpty() || state.status != null) {
                ImportActionBar(
                    staged = staged,
                    status = state.status,
                    showSources = showSources,
                    busy = state.busy,
                    enabled = !state.busy && state.previewingTermKey == null,
                    onAction = { if (showSources) addingAnother = false else viewModel.import(onDone) }
                )
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxWidth().padding(padding),
            state = if (showSources) sourceList else reviewList,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (showSources) {
                if (method == ImportMethod.SCHOOL) {
                    item {
                        SchoolImportHeader(state, onSwitchSchool,
                            onLogin = { onLogin(state.selectedSchool.code) },
                            onRetry = { viewModel.loadAcademicYears(force = true) })
                    }
                    if (state.sessionStatus == SessionUiStatus.AVAILABLE) item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (state.selectedSchool == SchoolCode.JNU) {
                            SelectorField(
                                label = "校区 *",
                                value = state.selectedCampus?.displayName ?: "请选择校区",
                                expanded = campusMenuExpanded,
                                enabled = !state.busy && state.previewingTermKey == null,
                                onClick = { campusMenuExpanded = !campusMenuExpanded },
                                onDismiss = { campusMenuExpanded = false }
                            ) {
                                JnuCampus.entries.forEach { campus ->
                                    DropdownMenuItem(
                                        text = { Text(campus.displayName) },
                                        onClick = {
                                            campusMenuExpanded = false
                                            viewModel.selectCampus(campus)
                                        }
                                    )
                                }
                            }
                        }
                        AcademicTermSelector(
                            state = state,
                            academicYearExpanded = academicYearMenuExpanded,
                            semesterExpanded = semesterMenuExpanded,
                            enabled = !state.busy && !state.loadingAcademicYears,
                            onAcademicYearExpandedChange = { academicYearMenuExpanded = it },
                            onSemesterExpandedChange = { semesterMenuExpanded = it },
                            onAcademicYearSelected = {
                                academicYearMenuExpanded = false
                                viewModel.selectAcademicYear(it)
                            },
                            onSemesterSelected = {
                                semesterMenuExpanded = false
                                viewModel.selectSemester(it)
                            },
                            onFetch = viewModel::previewSelectedTerm,
                            onRefresh = { viewModel.loadAcademicYears(force = true) }
                        )
                        }
                    }
                    item { Text("其他导入方式", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    item {
                        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                            Column {
                                MethodRow(Icons.Default.Code, "JSON 导入", "使用别人分享的课表") { method = ImportMethod.JSON }
                                MethodRow(Icons.Default.CalendarToday, "新建空课表", "自己安排课程") { method = ImportMethod.BLANK }
                            }
                        }
                    }
                } else if (method == ImportMethod.JSON) item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "粘贴分享的 JSON 文本，解析后可核对课程。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = jsonText,
                            onValueChange = { jsonText = it },
                            enabled = !state.busy,
                            label = { Text("课表 JSON") },
                            minLines = 4,
                            maxLines = 8,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = { viewModel.stageJsonText(jsonText) },
                            enabled = !state.busy && state.previewingTermKey == null && jsonText.isNotBlank(),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("解析并核对课程") }
                    }
                } else item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "先填课表名称，导入后可在周视图点空白时段添加课程。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = blankLabel,
                            onValueChange = { blankLabel = it },
                            label = { Text("课表名称") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                viewModel.stageBlankTable(blankLabel)
                                blankLabel = ""
                            },
                            enabled = !state.busy && state.previewingTermKey == null && blankLabel.isNotBlank(),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("下一步，设置开学日期") }
                    }
                }
            } else {
                if (state.mode == ImportMode.OVERWRITE) {
                    item {
                        Text(
                            "将替换${state.overwriteTargetLabel?.let { "“$it”" } ?: "当前课表"}，提交前需要再次确认。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                item {
                    TermDropdownPicker(
                        terms = staged,
                        current = focused,
                        expanded = termMenuExpanded,
                        enabled = !state.busy && state.previewingTermKey == null,
                        onExpandedChange = { termMenuExpanded = it },
                        onSelect = viewModel::focusTerm,
                        onRemove = viewModel::removeCustomTerm
                    )
                }
                item(key = "review-${focused.key}") {
                    if (focused.isBlank) {
                        Text("这是一份空课表，导入后可在周视图添加课程。", style = MaterialTheme.typography.bodyMedium)
                    } else {
                        CourseSelectionSection(
                            term = focused,
                            enabled = !state.busy && state.previewingTermKey == null,
                            onRetry = { viewModel.previewTerm(focused.key) },
                            onToggleAll = { viewModel.toggleAllCourses(focused.key) },
                            onToggleCourse = { viewModel.toggleCourse(focused.key, it) }
                        )
                    }
                }
                item(key = "edit-${focused.key}") {
                    SelectedTermEditor(
                        term = focused,
                        enabled = !state.busy && state.previewingTermKey == null,
                        onLabelChange = { viewModel.setTermLabel(focused.key, it) },
                        onStartDateChange = { viewModel.setTermStartDate(focused.key, it) },
                        onDelete = { viewModel.removeCustomTerm(focused.key) }
                    )
                }
                item {
                    OutlinedButton(
                        onClick = { addingAnother = true },
                        enabled = !state.busy && state.previewingTermKey == null,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (state.mode == ImportMode.OVERWRITE) "重新选择课表" else "继续添加课表") }
                }
            }
        }
    }

    if (showCustomTermDialog) {
        CustomTermDialog(
            onDismiss = { showCustomTermDialog = false },
            onConfirm = { xnm, xqm, label, startDate ->
                if (viewModel.addCustomTerm(xnm, xqm, label, startDate)) showCustomTermDialog = false
            }
        )
    }

    state.pendingSyncConfirmation?.let { request ->
        TimetableSyncReviewDialog(
            request = request,
            confirmLabel = "确认导入",
            onDismiss = viewModel::cancelSyncConfirmation,
            onConfirm = { viewModel.confirmSyncConfirmation(onDone) }
        )
    }

    // 覆盖模式：执行前的“确认替换当前课表”弹窗（添加模式不再出现任何覆盖相关弹窗）。
    state.conflictTimetable?.let { existing ->
        val pendingLabel = state.pendingTerms.firstOrNull()?.label
        AlertDialog(
            onDismissRequest = { if (!state.busy) viewModel.dismissConflict() },
            title = { Text("确认替换当前课表") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("将用“${pendingLabel ?: existing.label}”替换当前课表“${existing.label}”，学期信息一并更新。")
                    if (state.pendingTerms.any { it.isJson }) {
                        Text(
                            "包含 JSON 导入项：按分享文本整表重建（不区分手动/同步课程）。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (state.pendingTerms.any { it.isBlank }) {
                        Text(
                            "空课表：将当前课表清空并改为新名称。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            "教务导入：只替换教务同步课程，手动添加的课程会保留。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                // 取消与确认同列排布，避免与底部按钮重叠。
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = { viewModel.confirmOverwrite(onDone) },
                        enabled = !state.busy,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("确认替换") }
                    TextButton(
                        onClick = viewModel::dismissConflict,
                        enabled = !state.busy,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("取消") }
                }
            }
        )
    }
}

@Composable
private fun AcademicTermSelector(
    state: TermImportUiState,
    academicYearExpanded: Boolean,
    semesterExpanded: Boolean,
    enabled: Boolean,
    onAcademicYearExpandedChange: (Boolean) -> Unit,
    onSemesterExpandedChange: (Boolean) -> Unit,
    onAcademicYearSelected: (Int) -> Unit,
    onSemesterSelected: (String) -> Unit,
    onFetch: () -> Unit,
    onRefresh: () -> Unit
) {
    val year = state.academicYears.firstOrNull { it.xnm == state.selectedAcademicYear }
    val semester = year?.semesters?.firstOrNull { it.xqm == state.selectedSemester }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = CardDefaults.outlinedCardBorder()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("添加学期课表", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "选择学年和学期，获取后加入待导入列表",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onRefresh, enabled = enabled) {
                    Icon(Icons.Default.Refresh, contentDescription = "重新读取学年列表")
                }
            }
            if (state.academicYears.isEmpty()) {
                Text(if (state.loadingAcademicYears) "正在读取学年…" else "暂无可用学年。可刷新列表或通过右上角添加学期。",
                    style = MaterialTheme.typography.bodyMedium)
                return@Column
            }
            SelectorField(
                label = "学年",
                value = year?.label ?: if (state.loadingAcademicYears) "正在读取…" else "暂未读取到学年",
                expanded = academicYearExpanded,
                enabled = enabled && state.academicYears.isNotEmpty(),
                onClick = { onAcademicYearExpandedChange(!academicYearExpanded) },
                onDismiss = { onAcademicYearExpandedChange(false) }
            ) {
                state.academicYears.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.label) },
                        onClick = { onAcademicYearSelected(option.xnm) }
                    )
                }
            }
            SelectorField(
                label = "学期",
                value = semester?.label ?: "请选择学期",
                expanded = semesterExpanded,
                enabled = enabled && year != null,
                onClick = { onSemesterExpandedChange(!semesterExpanded) },
                onDismiss = { onSemesterExpandedChange(false) }
            ) {
                year?.semesters?.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.label) },
                        onClick = { onSemesterSelected(option.xqm) }
                    )
                }
            }
            val campusReady = state.selectedSchool != SchoolCode.JNU || state.selectedCampus != null
            Button(
                onClick = onFetch,
                enabled = enabled && year != null && semester != null && state.previewingTermKey == null && campusReady,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (state.previewingTermKey != null) "正在获取课程…" else "获取并加入课程")
            }
            if (state.selectedSchool == SchoolCode.JNU && state.selectedCampus == null) {
                Text(
                    "暨南大学必须选择校区，用于匹配本部/番禺上课时间。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun SelectorField(
    label: String,
    value: String,
    expanded: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    onDismiss: () -> Unit,
    menuContent: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = enabled, onClick = onClick),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    if (expanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        value,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Icon(
                        if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = if (expanded) "收起${label}列表" else "展开${label}列表"
                    )
                }
            }
            if (expanded) {
                Dialog(onDismissRequest = onDismiss) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth(0.9f)
                            .heightIn(max = 420.dp),
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 6.dp
                    ) {
                        Column(
                            modifier = Modifier
                                .padding(vertical = 8.dp)
                                .heightIn(max = 404.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            menuContent()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TermDropdownPicker(
    terms: List<ImportTermOption>,
    current: ImportTermOption,
    expanded: Boolean,
    enabled: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onSelect: (String) -> Unit,
    onRemove: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "当前核对 · 共 ${terms.size} 份",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
        Box {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = enabled) { onExpandedChange(!expanded) },
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    if (expanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        current.label.ifBlank { current.title },
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Icon(
                        if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = if (expanded) "收起课表列表" else "展开课表列表"
                    )
                }
            }
            if (expanded) {
                Dialog(onDismissRequest = { onExpandedChange(false) }) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth(0.9f)
                            .heightIn(max = 420.dp),
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 6.dp
                    ) {
                        Column(
                            modifier = Modifier
                                .padding(vertical = 8.dp)
                                .heightIn(max = 404.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            terms.forEach { term ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(term.label.ifBlank { term.title }, style = MaterialTheme.typography.bodyLarge)
                                            Text(
                                                term.subtitle,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    },
                                    trailingIcon = {
                                        // 只有垃圾桶图标触发删除；点击行其余位置只切换查看焦点。
                                        IconButton(onClick = { onRemove(term.key) }) {
                                            Icon(Icons.Default.DeleteOutline, contentDescription = "删除暂存课表")
                                        }
                                    },
                                    onClick = { onSelect(term.key); onExpandedChange(false) }
                                )
                            }
                        }
                    }
                }
            }
        }
        Text(
            "展开可切换或移除暂存课表",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SelectedTermEditor(
    term: ImportTermOption,
    enabled: Boolean,
    onLabelChange: (String) -> Unit,
    onStartDateChange: (String) -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = CardDefaults.outlinedCardBorder()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(term.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(term.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = onDelete, enabled = enabled) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "删除暂存课表")
                }
            }
            OutlinedTextField(
                value = term.label,
                onValueChange = onLabelChange,
                isError = term.label.isBlank(),
                supportingText = if (term.label.isBlank()) ({ Text("请填写课表名称") }) else null,
                label = { Text("课表名称") },
                singleLine = true,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth()
            )
            TermStartField(term.startDate, onStartDateChange, enabled)
        }
    }
}

@Composable
private fun CustomTermDialog(
    onDismiss: () -> Unit,
    onConfirm: (xnm: String, xqm: String, label: String, startDate: String) -> Unit
) {
    var xnm by remember { mutableStateOf(LocalDateHolder.defaultYear()) }
    var xqm by remember { mutableStateOf("3") }
    var label by remember { mutableStateOf("") }
    var startDate by remember { mutableStateOf(LocalDateHolder.defaultMonday()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加自定义学期") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("填写学校教务系统对应的学年起始年和学期码。")
                OutlinedTextField(xnm, { xnm = it.filter(Char::isDigit) }, label = { Text("学年起始年（xnm）") }, singleLine = true)
                OutlinedTextField(xqm, { xqm = it.filter(Char::isDigit) }, label = { Text("学期码（xqm）") }, singleLine = true)
                OutlinedTextField(label, { label = it }, label = { Text("课表名称") }, singleLine = true)
                TermStartField(startDate, { startDate = it })
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
        confirmButton = { Button(enabled = validTermDate(startDate) != null, onClick = { onConfirm(xnm, xqm, label, startDate) }) { Text("添加") } }
    )
}

private object LocalDateHolder {
    fun defaultYear(): String = LocalDate.now().let { if (it.monthValue >= 8) it.year else it.year - 1 }.toString()
    fun defaultMonday(): String = LocalDate.now().with(TemporalAdjusters.nextOrSame(java.time.DayOfWeek.MONDAY)).toString()
}

@Composable
private fun SchoolImportHeader(state: TermImportUiState, onSwitch: () -> Unit, onLogin: () -> Unit, onRetry: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("教务系统导入", style = MaterialTheme.typography.labelLarge)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(state.selectedSchool.displayName, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = onSwitch, enabled = !state.busy && state.previewingTermKey == null) { Text("切换学校") }
            }
            when (state.sessionStatus) {
                SessionUiStatus.AVAILABLE -> Unit
                SessionUiStatus.NETWORK_ERROR, SessionUiStatus.SERVER_ERROR -> {
                    Text("暂时连不上教务系统，请稍后重试。", style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = onRetry, enabled = !state.loadingAcademicYears, modifier = Modifier.fillMaxWidth()) { Text("重新连接") }
                    if (!state.isLoggedIn) TextButton(onClick = onLogin) { Text("前往学校登录") }
                }
                else -> {
                    if (state.sessionStatus == SessionUiStatus.CHECKING && state.isLoggedIn) {
                        Text("正在检查登录状态…", style = MaterialTheme.typography.bodyMedium)
                    } else {
                        Text("登录后可选择学期，导入教务课表。", style = MaterialTheme.typography.bodyMedium)
                        Button(onClick = onLogin, modifier = Modifier.fillMaxWidth()) { Text("前往学校登录") }
                    }
                }
            }
        }
    }
}

@Composable
private fun MethodRow(icon: ImageVector, title: String, summary: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
    }
}
