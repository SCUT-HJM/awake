package com.example.awake.ui.timetable

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MailOutline
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.awake.data.local.TimetableEntity
import com.example.awake.ui.components.TimetableSyncReviewDialog
import com.example.awake.ui.components.WeeklyTimetableGrid
import com.example.awake.ui.importterm.ImportMethod
import com.example.awake.ui.importterm.ImportMode
import com.example.awake.ui.theme.LocalDarkTheme
import com.example.awake.ui.theme.timetableBackground
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimetableScreen(
    viewModel: TimetableViewModel,
    auth: com.example.awake.data.remote.ScutAuthRepository,
    jnuAuth: com.example.awake.data.remote.JnuAuthRepository,
    onLogin: (String) -> Unit,
    onImport: (ImportMode, ImportMethod) -> Unit,
    onSettings: () -> Unit,
    onMessages: () -> Unit,
    hasUnreadMessages: Boolean,
    onCourse: (courseId: Long, sectionId: Long) -> Unit,
    onAddCourse: (timetableId: Long, dayOfWeek: Int, startPeriod: Int) -> Unit
) {
    val tables by viewModel.timetables.collectAsStateWithLifecycle()
    val selectedId by viewModel.selectedTimetableId.collectAsStateWithLifecycle()
    val selectedTimetable by viewModel.selectedTimetable.collectAsStateWithLifecycle()
    val week by viewModel.currentWeek.collectAsStateWithLifecycle()
    val courses by viewModel.courses.collectAsStateWithLifecycle()
    val coursesThroughEnd by viewModel.coursesThroughEnd.collectAsStateWithLifecycle()
    val adjacentWeekPages by viewModel.adjacentWeekPages.collectAsStateWithLifecycle()
    val showOtherWeeks by viewModel.showOtherWeeks.collectAsStateWithLifecycle()
    val periodsPerScreen by viewModel.periodsPerScreen.collectAsStateWithLifecycle()
    val showCourseName by viewModel.showCourseName.collectAsStateWithLifecycle()
    val showTeacher by viewModel.showTeacher.collectAsStateWithLifecycle()
    val showRoom by viewModel.showRoom.collectAsStateWithLifecycle()
    val periodConfigs by viewModel.periodConfigs.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val syncState by viewModel.syncState.collectAsStateWithLifecycle()
    val pendingSyncConfirm by viewModel.pendingSyncConfirm.collectAsStateWithLifecycle()
    val pendingTimetableConfirm by viewModel.pendingTimetableConfirm.collectAsStateWithLifecycle()
    // 登录状态只看进程内教务会话。退出登录必须立即生效，本地档案名不能兜底。
    val selectedSchoolCode = selectedTimetable?.schoolCode ?: "SCUT"
    val isLoggedIn = if (selectedSchoolCode == "JNU") {
        jnuAuth.isAuthenticated()
    } else {
        auth.isAuthenticated()
    }
    var showControlSheet by rememberSaveable { mutableStateOf(false) }
    var importMode by rememberSaveable { mutableStateOf<ImportMode?>(null) }
    val context = LocalContext.current

    // 学期开始之前或结束之后不标记“本周”。
    val actualCurrentWeek = remember(selectedTimetable, LocalDate.now()) {
        com.example.awake.data.widget.weekContainingToday(selectedTimetable)
    }
    // 查看本周时标记今天所在列（周一=1…周日=7），用于表头加深刻画。
    val todayDayOfWeek = if (actualCurrentWeek != null && week == actualCurrentWeek) {
        LocalDate.now().dayOfWeek.value
    } else {
        null
    }

    // 进入主界面且已有登录档案时自动检查会话并同步一次，用户仍可通过顶部按钮手动刷新。
    // 只按登录状态触发一次自动同步；切换课表时不能拿旧课表去刷新，否则会误弹确认。
    LaunchedEffect(isLoggedIn) {
        if (selectedId != null && isLoggedIn) viewModel.refresh()
    }

    // 从导入页/JSON 导入/演示创建返回时，对齐全局选中的课表（例如刚生成的演示课表）。
    LaunchedEffect(Unit) { viewModel.syncSelectionFromStore() }

    LaunchedEffect(message) {
        if (message != null && syncState == TimetableSyncState.SUCCESS) {
            kotlinx.coroutines.delay(2600)
            viewModel.clearMessage()
        }
    }

    Scaffold(containerColor = timetableBackground(LocalDarkTheme.current)) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = padding.calculateBottomPadding())
                .statusBarsPadding()
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                CompactTimetableHeader(
                    week = week,
                    label = selectedTimetable?.label,
                    isCurrentWeek = week == actualCurrentWeek,
                    onThisWeek = actualCurrentWeek?.takeIf { it != week }?.let { target -> { viewModel.selectWeek(target) } },
                    date = formatWeekDate(selectedTimetable, week),
                    onAddCourse = {
                        selectedId?.let { id ->
                            val period = periodConfigs.firstOrNull { !it.isEmpty }?.period ?: 1
                            onAddCourse(id, todayDayOfWeek ?: 1, period)
                        }
                    },
                    onCreateTimetable = { importMode = ImportMode.ADD },
                    onRefresh = viewModel::refresh,
                    refreshEnabled = syncState != TimetableSyncState.REFRESHING && selectedTimetable != null,
                    onMore = { showControlSheet = true },
                    onShare = {
                        viewModel.exportJson { json ->
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(
                                    Intent.EXTRA_SUBJECT,
                                    "${selectedTimetable?.label ?: "课表"} · Awake 分享"
                                )
                                putExtra(Intent.EXTRA_TEXT, json)
                            }
                            context.startActivity(Intent.createChooser(send, "分享课表 JSON"))
                        }
                    },
                    onSettings = onSettings,
                    onMessages = onMessages,
                    hasUnreadMessages = hasUnreadMessages
                )

                if (tables.isEmpty()) {
                    TimetableSources(
                        title = "还没有课表",
                        onChoose = { onImport(ImportMode.ADD, it) },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    SyncBanner(
                        state = syncState,
                        message = message,
                        onLogin = { onLogin(selectedSchoolCode) },
                        onRetry = viewModel::refresh,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                    val pageSet = adjacentWeekPages?.takeIf { it.current.week == week }
                    val currentPage = pageSet?.current
                    val previousPage = pageSet?.previous
                    val nextPage = pageSet?.next
                    WeeklyTimetableGrid(
                        // 当前页和相邻页同时渲染，拖动时下一页会跟手露出，而不是松手后突然切换。
                        courses = currentPage?.let { if (showOtherWeeks) it.coursesThroughEnd else it.currentCourses }
                            ?: if (showOtherWeeks) coursesThroughEnd else courses,
                        currentWeek = week,
                        totalWeeks = selectedTimetable?.totalWeeks ?: 30,
                        currentWeekCourseIds = currentPage?.currentCourseIds
                            ?: courses.mapTo(mutableSetOf()) { it.sectionId },
                        previousCourses = previousPage?.let {
                            if (showOtherWeeks) it.coursesThroughEnd else it.currentCourses
                        }.orEmpty(),
                        previousWeek = previousPage?.week ?: (week - 1),
                        previousWeekCourseIds = previousPage?.currentCourseIds.orEmpty(),
                        nextCourses = nextPage?.let {
                            if (showOtherWeeks) it.coursesThroughEnd else it.currentCourses
                        }.orEmpty(),
                        nextWeek = nextPage?.week ?: (week + 1),
                        nextWeekCourseIds = nextPage?.currentCourseIds.orEmpty(),
                        periodConfigs = periodConfigs,
                        periodsPerScreen = periodsPerScreen,
                        onCourseClick = onCourse,
                        onEmptyClick = { day, period ->
                            selectedId?.let { onAddCourse(it, day, period) }
                        },
                        onWeekSwipe = { delta -> viewModel.selectWeek(week + delta) },
                        todayDayOfWeek = todayDayOfWeek,
                        weekStartDate = com.example.awake.data.widget.parseTimetableDate(selectedTimetable?.startDate)
                            ?.plusWeeks((week - 1).coerceAtLeast(0).toLong()),
                        showCourseName = showCourseName,
                        showTeacher = showTeacher,
                        showRoom = showRoom,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp)
                    )
                }
            }
        }
    }
    if (showControlSheet) {
        ModalBottomSheet(
            onDismissRequest = { showControlSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            TimetableControlSheet(
                week = week,
                tables = tables,
                selectedId = selectedId,
                selectedTimetable = selectedTimetable,
                courseCount = courses.size,
                actualCurrentWeek = actualCurrentWeek,
                onWeekChange = viewModel::selectWeek,
                onTimetableChange = viewModel::selectTimetable,
                onRename = viewModel::renameTimetable,
                onEditStartDate = viewModel::updateStartDate,
                onDelete = viewModel::deleteTimetable,
                onCreateTimetable = {
                    showControlSheet = false
                    importMode = ImportMode.ADD
                },
                onOverwrite = {
                    showControlSheet = false
                    importMode = ImportMode.OVERWRITE
                },
                onClose = { showControlSheet = false }
            )
        }
    }

    if (pendingSyncConfirm) {
        AlertDialog(
            onDismissRequest = { viewModel.cancelSyncConfirm() },
            title = { Text("确认同步分享课表？") },
            text = {
                Text(
                    "该课表来自 JSON 分享（保存的是别人的课程）。刷新将把它替换为当前账号的教务课程" +
                        "（他人手动添加的课程会保留，与你的课程混排）。仅确认这一次，之后不再询问。"
                )
            },
            dismissButton = {
                TextButton(onClick = viewModel::cancelSyncConfirm) { Text("取消") }
            },
            confirmButton = {
                Button(onClick = viewModel::confirmSync) { Text("确认同步") }
            }
        )
    }

    pendingTimetableConfirm?.let { request ->
        TimetableSyncReviewDialog(
            request = request,
            confirmLabel = "确认同步",
            onDismiss = viewModel::cancelTimetableSyncConfirm,
            onConfirm = viewModel::confirmTimetableSync
        )
    }

    importMode?.let { mode ->
        ModalBottomSheet(
            onDismissRequest = { importMode = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            TimetableSources(
                title = if (mode == ImportMode.OVERWRITE) "覆盖「${selectedTimetable?.label}」" else "创建或导入课表",
                onChoose = { method ->
                    importMode = null
                    onImport(mode, method)
                }
            )
        }
    }
}

@Composable
private fun CompactTimetableHeader(
    week: Int,
    label: String?,
    isCurrentWeek: Boolean,
    onThisWeek: (() -> Unit)?,
    date: String?,
    onAddCourse: () -> Unit,
    onCreateTimetable: () -> Unit,
    onRefresh: () -> Unit,
    refreshEnabled: Boolean,
    onMore: () -> Unit,
    onShare: () -> Unit,
    onSettings: () -> Unit,
    onMessages: () -> Unit,
    hasUnreadMessages: Boolean
) {
    var addOpen by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f)
                .clickable(enabled = label != null, role = Role.Button, onClickLabel = "打开课表选项", onClick = onMore)
                .heightIn(min = 48.dp).padding(horizontal = 6.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (label == null) "Awake 课表" else "第 $week 周 · $label",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (label != null) Icon(Icons.Default.ExpandMore, contentDescription = "打开课表选项", modifier = Modifier.size(20.dp))
            }
            Text(
                text = date?.let { if (isCurrentWeek) "$it · 本周" else it } ?: "本地优先 · 离线可看",
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (isCurrentWeek) FontWeight.Medium else FontWeight.Normal,
                color = if (isCurrentWeek) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1
            )
        }
        if (onThisWeek != null) {
            TextButton(
                onClick = onThisWeek,
                modifier = Modifier.semantics { contentDescription = "回到本周" },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp)
            ) { Text("本周", maxLines = 1) }
        }
        if (label != null) {
            Box {
                IconButton(onClick = { addOpen = true }) {
                    Icon(Icons.Default.Add, contentDescription = "添加")
                }
                DropdownMenu(expanded = addOpen, onDismissRequest = { addOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("添加课程") },
                        onClick = {
                            addOpen = false
                            onAddCourse()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("创建或导入课表") },
                        onClick = {
                            addOpen = false
                            onCreateTimetable()
                        }
                    )
                }
            }
        }
        IconButton(onClick = onSettings) {
            Icon(Icons.Default.Settings, contentDescription = "设置")
        }
        Box {
            IconButton(
                onClick = { menuOpen = true },
                modifier = Modifier.semantics { if (hasUnreadMessages) stateDescription = "有未读更新消息" }
            ) {
                BadgedBox(badge = { if (hasUnreadMessages) Badge() }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "更多课表操作")
                }
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("消息") },
                    leadingIcon = { Icon(Icons.Default.MailOutline, null) },
                    trailingIcon = { if (hasUnreadMessages) Text("未读", color = MaterialTheme.colorScheme.primary) },
                    onClick = {
                        menuOpen = false
                        onMessages()
                    }
                )
                DropdownMenuItem(
                    text = { Text("刷新课表") }, leadingIcon = { Icon(Icons.Default.Refresh, null) },
                    enabled = refreshEnabled,
                    onClick = {
                        menuOpen = false
                        onRefresh()
                    }
                )
                DropdownMenuItem(
                    text = { Text("分享课表 JSON") }, leadingIcon = { Icon(Icons.Default.Share, null) },
                    enabled = refreshEnabled,
                    onClick = {
                        menuOpen = false
                        onShare()
                    }
                )
            }
        }
    }
}

@Composable
internal fun TimetableSources(
    title: String,
    onChoose: (ImportMethod) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            "选择一种方式，核对后再保存到本机。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        Button(onClick = { onChoose(ImportMethod.SCHOOL) }, modifier = Modifier.fillMaxWidth()) {
            Text("从教务导入")
        }
        OutlinedButton(onClick = { onChoose(ImportMethod.JSON) }, modifier = Modifier.fillMaxWidth()) {
            Text("粘贴分享课表")
        }
        OutlinedButton(onClick = { onChoose(ImportMethod.BLANK) }, modifier = Modifier.fillMaxWidth()) {
            Text("新建空课表")
        }
    }
}

@Composable
private fun SyncBanner(
    state: TimetableSyncState,
    message: String?,
    onLogin: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    when (state) {
        TimetableSyncState.IDLE -> Unit
        TimetableSyncState.REFRESHING -> StatusBanner("正在同步，旧课表仍可查看…", MaterialTheme.colorScheme.primary, showProgress = true, modifier = modifier)
        TimetableSyncState.SUCCESS -> message?.let { StatusBanner(it, MaterialTheme.colorScheme.primary, modifier = modifier) }
        TimetableSyncState.OFFLINE -> StatusBanner(
            "当前显示本地课表，网络不可用；重试不会覆盖旧数据。",
            MaterialTheme.colorScheme.tertiary,
            icon = Icons.Default.CloudOff,
            action = onRetry,
            modifier = modifier
        )
        TimetableSyncState.SESSION_EXPIRED -> StatusBanner(
            "登录会话已失效，请重新登录后再同步。",
            MaterialTheme.colorScheme.error,
            icon = Icons.Default.ErrorOutline,
            action = onLogin,
            actionLabel = "登录",
            modifier = modifier
        )
        TimetableSyncState.ERROR -> StatusBanner(
            message ?: "同步失败，已保留旧课表。",
            MaterialTheme.colorScheme.error,
            icon = Icons.Default.ErrorOutline,
            action = onRetry,
            modifier = modifier
        )
    }
}

@Composable
private fun StatusBanner(
    text: String,
    color: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    showProgress: Boolean = false,
    action: (() -> Unit)? = null,
    actionLabel: String = "重试",
    modifier: Modifier = Modifier
) {
    Surface(
        color = color.copy(alpha = 0.10f),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.fillMaxWidth(),
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (showProgress) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onSurface)
            }
            icon?.let { Icon(it, contentDescription = null, tint = color) }
            Text(
                text,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            action?.let { TextButton(onClick = it) { Text(actionLabel, color = MaterialTheme.colorScheme.onSurface) } }
        }
    }
}

private fun formatWeekDate(timetable: TimetableEntity?, week: Int): String? = runCatching {
    val start = com.example.awake.data.widget.parseTimetableDate(timetable?.startDate) ?: return null
    val date = start.plusWeeks((week - 1).coerceAtLeast(0).toLong())
    val end = date.plusDays(6)
    "${date.monthValue}/${date.dayOfMonth} – ${end.monthValue}/${end.dayOfMonth}"
}.getOrNull()
