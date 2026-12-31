package com.example.awake

import android.app.Application
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.webkit.WebView
import androidx.room.Room
import com.example.awake.data.local.AppDatabase
import com.example.awake.data.local.LegacyCourseImporter
import com.example.awake.data.local.PeriodConfigDefaults
import com.example.awake.data.mapper.ScutScheduleMapper
import com.example.awake.data.notification.AndroidReminderScheduler
import com.example.awake.data.notification.NotificationChannels
import com.example.awake.data.remote.CasWebViewCoordinator
import com.example.awake.data.remote.AcademicTermsCache
import com.example.awake.data.remote.SchoolAdapterRegistry
import com.example.awake.data.remote.ScutAuthRepository
import com.example.awake.data.remote.ScutJwClient
import com.example.awake.data.remote.SessionCookieStore
import com.example.awake.data.remote.JnuAuthRepository
import com.example.awake.data.remote.JnuJwClient
import com.example.awake.data.remote.JnuSessionStore
import com.example.awake.data.remote.JnuWebApiBridge
import com.example.awake.data.remote.JnuWebViewCoordinator
import com.example.awake.data.remote.LoginStudentIdCapture
import com.example.awake.data.remote.LoginStudentIdStore
import com.example.awake.data.repository.JnuScheduleRepository
import com.example.awake.data.repository.SchoolScheduleRouter
import com.example.awake.data.repository.LocalTimetableRepository
import com.example.awake.data.repository.ReminderCoordinator
import com.example.awake.data.repository.ReminderSettingsStore
import com.example.awake.data.repository.TimetableSelectionStore
import com.example.awake.data.repository.TimetableDisplaySettingsStore
import com.example.awake.data.repository.ThemeModeStore
import com.example.awake.data.repository.ScutScheduleRepository
import com.example.awake.data.widget.AwakeWidgetUpdater
import com.example.awake.data.widget.AwakeWidgetRefreshController
import com.example.awake.ui.theme.ThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class AwakeApplication : Application() {
    lateinit var container: AppContainer
        private set
    private lateinit var widgetRefreshController: AwakeWidgetRefreshController
    private var nightMode = Configuration.UI_MODE_NIGHT_UNDEFINED

    override fun onCreate() {
        super.onCreate()
        nightMode = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        if ((applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            WebView.setWebContentsDebuggingEnabled(true)
        }
        container = AppContainer(this)
        widgetRefreshController = AwakeWidgetRefreshController(this)
        widgetRefreshController.applySettings()
        NotificationChannels.ensureReminderChannel(this)
        container.applicationScope.launch {
            container.legacyImporter.expandMissingWeeks()
            container.reminderCoordinator.rescheduleSelected()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val newNightMode = newConfig.uiMode and Configuration.UI_MODE_NIGHT_MASK
        if (newNightMode == nightMode) return
        nightMode = newNightMode
        if (container.themeModeFlow.value == ThemeMode.SYSTEM) {
            AwakeWidgetUpdater.requestUpdate(this, resetToCurrentWeek = false)
        }
    }

    fun refreshWidgetRefreshController() {
        widgetRefreshController.applySettings()
    }
}

class AppContainer(context: android.content.Context) {
    private val appContext = context
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val updateManager = com.example.awake.data.update.AppUpdateManager(
        appContext,
        scope = applicationScope
    )
    val database: AppDatabase = Room.databaseBuilder(context, AppDatabase::class.java, "course.db")
        .addMigrations(AppDatabase.LEGACY_MIGRATION_2_3)
        .addMigrations(AppDatabase.MIGRATION_3_4)
        .addMigrations(AppDatabase.MIGRATION_4_5)
        .addMigrations(AppDatabase.MIGRATION_5_6)
        .addMigrations(AppDatabase.MIGRATION_6_7)
        .addMigrations(AppDatabase.MIGRATION_7_8)
        .addMigrations(AppDatabase.MIGRATION_8_9)
        .addMigrations(AppDatabase.MIGRATION_9_10)
        .addMigrations(AppDatabase.MIGRATION_10_11)
        .addMigrations(AppDatabase.MIGRATION_11_12)
        .addMigrations(AppDatabase.MIGRATION_12_13)
        .addMigrations(AppDatabase.MIGRATION_13_14)
        .addMigrations(AppDatabase.MIGRATION_14_15)
        .build()
    val cookieStore = SessionCookieStore()
    val academicTermsCache = AcademicTermsCache()
    private val loginStudentIds = LoginStudentIdStore(appContext)
    val casCoordinator = CasWebViewCoordinator(
        cookieStore,
        LoginStudentIdCapture(loginStudentIds, "SCUT") { host ->
            host == "scut.edu.cn" || host.endsWith(".scut.edu.cn")
        }
    )
    val authRepository = ScutAuthRepository(cookieStore, casCoordinator)
    val localRepository = LocalTimetableRepository(database, loginStudentIds::get)
    val reminderSettingsStore = ReminderSettingsStore(context)
    val timetableDisplaySettingsStore = TimetableDisplaySettingsStore(context)
    val timetableSelectionStore = TimetableSelectionStore(context)
    val reminderScheduler = AndroidReminderScheduler(context)
    private val themeModeStore = ThemeModeStore(context)

    /** 外观模式（跟随系统/浅色/深色），设置页修改后主界面即时生效并持久化。 */
    val themeModeFlow = MutableStateFlow(themeModeStore.read())

    fun setThemeMode(mode: ThemeMode) {
        themeModeStore.write(mode)
        themeModeFlow.value = mode
        // 主题深浅切换后立即刷新小组件（否则组件要等下一次数据刷新才会换配色）。
        AwakeWidgetUpdater.requestUpdate(appContext, resetToCurrentWeek = false)
    }
    val reminderCoordinator = ReminderCoordinator(localRepository, reminderScheduler, reminderSettingsStore, timetableSelectionStore)
    val jsonTimetableStore = com.example.awake.data.repository.JsonTimetableStore(context)
    val schoolAdapterRegistry = SchoolAdapterRegistry()
    val scutClient = ScutJwClient(cookieStore)
    val scutRepository = ScutScheduleRepository(
        local = localRepository,
        client = scutClient,
        mapper = ScutScheduleMapper(),
        adapters = schoolAdapterRegistry
    )
    val jnuSessionStore = JnuSessionStore()
    val jnuWebApi = JnuWebApiBridge(appContext)
    val jnuClient = JnuJwClient(jnuSessionStore, webApi = jnuWebApi)
    val jnuCoordinator = JnuWebViewCoordinator(
        jnuSessionStore,
        jnuWebApi,
        LoginStudentIdCapture(loginStudentIds, "JNU") { host ->
            host == "jnu.edu.cn" || host.endsWith(".jnu.edu.cn")
        }
    )
    val jnuAuthRepository = JnuAuthRepository(jnuCoordinator, jnuSessionStore)
    val jnuRepository = JnuScheduleRepository(
        localRepository,
        jnuClient,
        ScutScheduleMapper(),
        restoreSession = { jnuCoordinator.refreshFromCookieManager() }
    )
    val scheduleRouter = SchoolScheduleRouter(
        localRepository,
        mapOf(
            "SCUT" to scutRepository,
            "JNU" to jnuRepository
        )
    )
    val legacyImporter = LegacyCourseImporter(database)

    init {
        applicationScope.launch {
            val dao = database.periodConfigDao()
            // 只维护全局默认（timetableId = 0）；各课表的独立节次配置在设置页随课表保存。
            val current = dao.getDefaults()
            val defaults = PeriodConfigDefaults.entities()

            when {
                current.isEmpty() -> dao.insertAll(defaults)
                current.size >= 12 && current.take(12).all { config ->
                    val period = config.period.coerceIn(1, PeriodConfigDefaults.periodCount)
                    val oldStart = 8 * 60 + (period - 1) * 50 + if (period > 4) 10 else 0
                    val oldEnd = oldStart + 45
                    config.startTime == "%02d:%02d".format(oldStart / 60, oldStart % 60) &&
                        config.endTime == "%02d:%02d".format(oldEnd / 60, oldEnd % 60)
                } -> {
                    dao.insertAll(defaults)
                    dao.deleteDefaultAfter(PeriodConfigDefaults.periodCount)
                }
                else -> {
                    // 保留用户已经修改过的时间，只补齐缺失的默认节次并移除旧的第 12 节。
                    val existingPeriods = current.map { it.period }.toSet()
                    dao.insertAll(defaults.filterNot { it.period in existingPeriods })
                    dao.deleteDefaultAfter(PeriodConfigDefaults.periodCount)
                }
            }
        }
    }
}
