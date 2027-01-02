package com.example.awake.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.awake.AppContainer
import com.example.awake.domain.usecase.ImportTimetableUseCase
import com.example.awake.domain.usecase.LabSessionUseCase
import com.example.awake.domain.usecase.SessionKind
import com.example.awake.domain.usecase.LoginUseCase
import com.example.awake.domain.usecase.ObserveTimetableUseCase
import com.example.awake.domain.usecase.RefreshTimetableUseCase
import com.example.awake.ui.auth.AuthScreen
import com.example.awake.ui.auth.AuthViewModel
import com.example.awake.ui.auth.AuthViewModelFactory
import com.example.awake.ui.auth.JnuLoginScreen
import com.example.awake.ui.importterm.ImportMethod
import com.example.awake.ui.importterm.ImportMode
import com.example.awake.ui.importterm.TermImportScreen
import com.example.awake.ui.importterm.TermImportViewModel
import com.example.awake.ui.importterm.TermImportViewModelFactory
import com.example.awake.ui.school.SchoolPickerScreen
import com.example.awake.ui.settings.SettingsScreen
import com.example.awake.ui.settings.UpdateMessagesScreen
import com.example.awake.ui.timetable.CourseDetailScreen
import com.example.awake.ui.timetable.CourseDetailViewModel
import com.example.awake.ui.timetable.CourseDetailViewModelFactory
import com.example.awake.ui.timetable.CourseEditorScreen
import com.example.awake.ui.timetable.CourseEditorViewModel
import com.example.awake.ui.timetable.CourseEditorViewModelFactory
import com.example.awake.ui.timetable.LabSessionEditorScreen
import com.example.awake.ui.timetable.LabSessionEditorViewModel
import com.example.awake.ui.timetable.LabSessionEditorViewModelFactory
import com.example.awake.ui.timetable.TimetableScreen
import com.example.awake.ui.timetable.TimetableViewModel
import com.example.awake.ui.timetable.TimetableViewModelFactory
import com.example.awake.data.widget.WidgetOpenRequest
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Composable
fun AppNavHost(
    container: AppContainer,
    widgetOpenRequest: StateFlow<WidgetOpenRequest?>,
    onWidgetOpenConsumed: () -> Unit
) {
    val navController = rememberNavController()
    val updates = container.updateManager
    val observe = ObserveTimetableUseCase(container.localRepository)
    val refresh = RefreshTimetableUseCase(container.scheduleRouter)
    val importer = ImportTimetableUseCase(container.localRepository, container.scheduleRouter)
    val login = LoginUseCase(container.authRepository, container.localRepository)
    val timetableVm: TimetableViewModel = viewModel(factory = TimetableViewModelFactory(
        observe, refresh, container.localRepository, container.reminderCoordinator,
        container.timetableSelectionStore, container.timetableDisplaySettingsStore, container.scheduleRouter,
        container.jsonTimetableStore
    ))
    val widgetRequest by widgetOpenRequest.collectAsState()
    LaunchedEffect(widgetRequest?.token) {
        val request = widgetRequest ?: return@LaunchedEffect
        timetableVm.openTimetableWeek(request.timetableId, request.week)
        navController.navigate(Routes.TIMETABLE) {
            launchSingleTop = true
            popUpTo(Routes.TIMETABLE) { inclusive = false }
        }
        onWidgetOpenConsumed()
    }
    NavHost(navController = navController, startDestination = Routes.TIMETABLE) {
        composable(Routes.TIMETABLE) {
            val unreadFlow = remember(updates) { updates.state.map { it.hasUnreadMessages }.distinctUntilChanged() }
            val hasUnreadMessages by unreadFlow.collectAsStateWithLifecycle(updates.state.value.hasUnreadMessages)
            TimetableScreen(
                viewModel = timetableVm,
                auth = container.authRepository,
                jnuAuth = container.jnuAuthRepository,
                onLogin = { school -> navController.navigate(Routes.login(school, "timetable")) },
                onImport = { mode, method ->
                    val action = if (mode == ImportMode.OVERWRITE) "overwrite" else "add"
                    navController.navigate(
                        if (method == ImportMethod.SCHOOL) Routes.schoolPicker(action)
                        else Routes.termImport(action, method = method)
                    )
                },
                onSettings = { navController.navigate(Routes.SETTINGS) },
                onMessages = { navController.navigate(Routes.MESSAGES) },
                hasUnreadMessages = hasUnreadMessages,
                onCourse = { courseId, sectionId -> navController.navigate(Routes.courseDetail(courseId, sectionId)) },
                onAddCourse = { timetableId, dayOfWeek, startPeriod ->
                    navController.navigate(Routes.courseEditor(timetableId, dayOfWeek, startPeriod))
                }
            )
        }
        composable(
            Routes.LOGIN,
            arguments = listOf(
                navArgument("school") { type = NavType.StringType; defaultValue = "SCUT" },
                navArgument("returnTo") { type = NavType.StringType; defaultValue = "import" }
            )
        ) { entry ->
            val school = entry.arguments?.getString("school") ?: "SCUT"
            val returnTo = entry.arguments?.getString("returnTo") ?: "import"
            val onLoginSuccess: () -> Unit = {
                if (returnTo == "timetable") {
                    navController.popBackStack(Routes.TIMETABLE, false)
                } else {
                    // 返回原导入页，保留覆盖目标、学校及待导入项。
                    navController.popBackStack()
                }
            }
            if (school == "JNU") {
                JnuLoginScreen(
                    auth = container.jnuAuthRepository,
                    onAuthenticated = onLoginSuccess,
                    onBack = navController::navigateUp
                )
            } else {
                val vm: AuthViewModel = viewModel(factory = AuthViewModelFactory(login, container.academicTermsCache))
                AuthScreen(vm, onLoginSuccess, navController::navigateUp)
            }
        }
        composable(
            Routes.SCHOOL_PICKER,
            arguments = listOf(navArgument("mode") { type = NavType.StringType; defaultValue = "add" })
        ) { entry ->
            val mode = entry.arguments?.getString("mode") ?: "add"
            SchoolPickerScreen(
                onBack = navController::navigateUp,
                onSchoolSelected = { school ->
                    navController.navigate(Routes.termImport(mode, school))
                }
            )
        }

        composable(
            Routes.TERM_IMPORT,
            arguments = listOf(
                navArgument("mode") { type = NavType.StringType; defaultValue = "add" },
                navArgument("school") { type = NavType.StringType; defaultValue = "SCUT" },
                navArgument("method") { type = NavType.StringType; defaultValue = ImportMethod.SCHOOL.name }
            )
        ) { entry ->
            val mode = entry.arguments?.getString("mode") ?: "add"
            val school = entry.arguments?.getString("school") ?: "SCUT"
            val initialSchool = if (school == "JNU") com.example.awake.domain.model.SchoolCode.JNU
            else com.example.awake.domain.model.SchoolCode.SCUT
            val importMode = if (mode == "overwrite") ImportMode.OVERWRITE else ImportMode.ADD
            val method = ImportMethod.entries.find { it.name == entry.arguments?.getString("method") }
                ?: ImportMethod.SCHOOL
            val vm: TermImportViewModel = viewModel(
                factory = TermImportViewModelFactory(
                    container.localRepository,
                    importer,
                    container.reminderCoordinator,
                    container.timetableSelectionStore,
                    container.scheduleRouter,
                    container.academicTermsCache,
                    container.authRepository,
                    container.jnuAuthRepository,
                    importMode,
                    container.jsonTimetableStore,
                    initialSchool
                )
            )
            TermImportScreen(
                vm,
                navController::navigateUp,
                onDone = { navController.popBackStack(Routes.TIMETABLE, false) },
                onLogin = { school -> navController.navigate(Routes.login(school)) },
                initialMethod = method,
                onSwitchSchool = {
                    if (method == ImportMethod.SCHOOL) navController.popBackStack()
                    else navController.navigate(Routes.schoolPicker(mode))
                }
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                local = container.localRepository,
                auth = container.authRepository,
                jnuAuth = container.jnuAuthRepository,
                reminderCoordinator = container.reminderCoordinator,
                selection = container.timetableSelectionStore,
                displaySettings = container.timetableDisplaySettingsStore,
                scheduleRouter = container.scheduleRouter,
                themeMode = container.themeModeFlow,
                onThemeModeChange = container::setThemeMode,
                onBack = { navController.popBackStack() },
                updateManager = updates,
                onMessages = { navController.navigate(Routes.MESSAGES) },
                onLogin = { school -> navController.navigate(Routes.login(school, "timetable")) }
            )
        }
        composable(Routes.MESSAGES) {
            val state by updates.state.collectAsStateWithLifecycle()
            UpdateMessagesScreen(
                state = state,
                onCheck = updates::checkUpdate,
                onMarkAllRead = updates::markMessagesRead,
                onDownload = updates::startDownload,
                onClose = { navController.popBackStack() }
            )
        }
        composable(
            Routes.COURSE_DETAIL,
            arguments = listOf(
                navArgument("courseId") { type = NavType.LongType },
                navArgument("sectionId") { type = NavType.LongType; defaultValue = -1L }
            )
        ) { entry ->
            val courseId = entry.arguments?.getLong("courseId") ?: return@composable
            val vm: CourseDetailViewModel = viewModel(factory = CourseDetailViewModelFactory(container.localRepository, container.reminderCoordinator, courseId))
            CourseDetailScreen(
                viewModel = vm,
                selectedSectionId = entry.arguments?.getLong("sectionId") ?: -1L,
                onBack = navController::navigateUp,
                onEditSection = { sectionId ->
                    navController.navigate(Routes.courseEditor(0L, 1, 1, sectionId = sectionId))
                },
                onAddSection = { timetableId, masterId ->
                    navController.navigate(Routes.courseEditor(timetableId, 1, 1, masterId = masterId))
                },
                onAddSession = { courseId, sectionId, kind ->
                    navController.navigate(Routes.sessionEditor(courseId, sectionId, kind))
                }
            )
        }
        composable(
            Routes.COURSE_EDITOR,
            arguments = listOf(
                navArgument("timetableId") { type = NavType.LongType },
                navArgument("dayOfWeek") { type = NavType.IntType },
                navArgument("startPeriod") { type = NavType.IntType },
                navArgument("sectionId") { type = NavType.LongType; defaultValue = -1L },
                navArgument("masterId") { type = NavType.LongType; defaultValue = -1L }
            )
        ) { entry ->
            // 编辑/详情添加模式下没有课表 id，从目标课程所属课表推断。
            val timetableIdFromRoute = entry.arguments?.getLong("timetableId") ?: -1L
            val dayOfWeek = entry.arguments?.getInt("dayOfWeek") ?: 1
            val startPeriod = entry.arguments?.getInt("startPeriod") ?: 1
            val sectionId = entry.arguments?.getLong("sectionId") ?: -1L
            val masterId = entry.arguments?.getLong("masterId") ?: -1L
            val vm: CourseEditorViewModel = viewModel(
                factory = CourseEditorViewModelFactory(
                    container.localRepository,
                    container.reminderCoordinator,
                    timetableIdFromRoute,
                    dayOfWeek,
                    startPeriod,
                    sectionId,
                    masterId
                )
            )
            CourseEditorScreen(
                viewModel = vm,
                onBack = navController::navigateUp,
                onDone = { navController.popBackStack(Routes.TIMETABLE, false) }
            )
        }
        composable(
            Routes.SESSION_EDITOR,
            arguments = listOf(
                navArgument("courseId") { type = NavType.LongType },
                navArgument("sectionId") { type = NavType.LongType; defaultValue = -1L },
                navArgument("kind") { type = NavType.StringType; defaultValue = SessionKind.LAB.name }
            )
        ) { entry ->
            val courseId = entry.arguments?.getLong("courseId") ?: return@composable
            val vm: LabSessionEditorViewModel = viewModel(
                factory = LabSessionEditorViewModelFactory(
                    container.localRepository,
                    LabSessionUseCase(container.localRepository, container.reminderCoordinator),
                    courseId,
                    entry.arguments?.getLong("sectionId") ?: -1L,
                    SessionKind.valueOf(entry.arguments?.getString("kind") ?: SessionKind.LAB.name)
                )
            )
            LabSessionEditorScreen(
                viewModel = vm,
                onBack = navController::navigateUp,
                onDone = { timetableId, week ->
                    // 回到课表并显示新安排的第一组时段。
                    timetableVm.openTimetableWeek(timetableId, week)
                    navController.popBackStack(Routes.TIMETABLE, false)
                }
            )
        }
    }

}
