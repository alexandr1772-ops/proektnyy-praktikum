package ru.attendance.tracker.ui.main

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GppMaybe
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.GppMaybe
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.attendance.tracker.data.Account
import ru.attendance.tracker.data.AttendanceRepository
import ru.attendance.tracker.data.Change
import ru.attendance.tracker.data.Journal
import ru.attendance.tracker.data.JournalException
import ru.attendance.tracker.data.Role
import ru.attendance.tracker.ui.attendance.AttendanceScreen
import ru.attendance.tracker.ui.lessons.LessonsScreen
import ru.attendance.tracker.ui.manage.ManageScreen
import ru.attendance.tracker.ui.profile.ProfileScreen
import ru.attendance.tracker.ui.risk.RiskScreen
import ru.attendance.tracker.ui.stats.StatsScreen
import ru.attendance.tracker.ui.student.StudentDetailScreen
import ru.attendance.tracker.ui.theme.LocalAppColors

private enum class Tab(val title: String, val selected: ImageVector, val unselected: ImageVector) {
    Lessons("Занятия", Icons.Filled.CalendarMonth, Icons.Outlined.CalendarMonth),
    Stats("Статистика", Icons.Filled.BarChart, Icons.Outlined.BarChart),
    Risk("Риск", Icons.Filled.GppMaybe, Icons.Outlined.GppMaybe),
    Manage("Данные", Icons.Filled.Folder, Icons.Outlined.Folder),
    Profile("Профиль", Icons.Filled.Person, Icons.Outlined.Person),
}

private sealed interface ScreenDestination {
    data object Loading : ScreenDestination
    data object Error : ScreenDestination
    data class LessonDetail(val id: Int) : ScreenDestination
    data class StudentDetail(val id: Int) : ScreenDestination
    data class MainTab(val tab: Tab) : ScreenDestination
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MainScreen(
    repository: AttendanceRepository,
    account: Account,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAppColors.current
    val scope = rememberCoroutineScope()
    val messages = remember { SnackbarHostState() }
    val personal = account.role == Role.Student
    val tabs = remember(personal) { if (personal) listOf(Tab.Stats, Tab.Profile) else Tab.entries }
    val firstTab = tabs.first()
    var tab by rememberSaveable(account.login) { mutableStateOf(firstTab) }
    var groupId by rememberSaveable(account.login) { mutableStateOf<Int?>(null) }
    var openLessonId by rememberSaveable(account.login) { mutableStateOf<Int?>(null) }
    var openStudentId by rememberSaveable(account.login) { mutableStateOf<Int?>(null) }
    var journal by remember { mutableStateOf<Journal?>(null) }
    var busy by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var refreshGeneration by rememberSaveable(account.login) { mutableIntStateOf(0) }

    fun notify(message: String) {
        scope.launch { messages.showSnackbar(message) }
    }

    fun perform(operation: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                operation()
            } finally {
                busy = false
            }
        }
    }

    suspend fun load(): Journal = withContext(Dispatchers.IO) { repository.load(account) }

    fun refresh(showToast: Boolean = false) = perform {
        try {
            journal = load()
            loadError = null
            if (showToast) {
                refreshGeneration += 1
                notify("Данные обновлены")
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            loadError = error.userMessage("Не удалось загрузить журнал")
        }
    }

    fun recalculateRisk(targetGroupId: Int) = perform {
        val current = journal ?: return@perform
        try {
            val updated = withContext(Dispatchers.IO) { repository.recalculateRisk(account, targetGroupId) }
            val groupStudentIds = current.students.filter { it.groupId == targetGroupId }.map { it.id }.toSet()
            val merged = current.predictions.filterNot { it.studentId in groupStudentIds } + updated
            journal = current.copy(predictions = merged)
            if (updated.any { it.stale }) {
                notify("Модель недоступна — показан последний сохранённый расчёт")
            } else {
                notify("Прогноз риска обновлён")
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            notify(error.userMessage("Не удалось пересчитать риск"))
        }
    }

    fun submit(change: suspend () -> Change, done: (String?) -> Unit = { error -> error?.let(::notify) }) {
        perform {
            val edit = try {
                val input = change()
                withContext(Dispatchers.IO) { repository.change(account, input) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                done(error.userMessage("Не удалось выполнить действие"))
                return@perform
            }
            done(null)
            try {
                journal = load()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                loadError = "Изменение сохранено. Обновите журнал, чтобы продолжить"
            }
            notify(edit)
        }
    }

    LaunchedEffect(repository, account) { refresh() }

    val data = journal
    val group = remember(data, groupId) {
        data?.groups?.firstOrNull { it.id == groupId } ?: data?.groups?.firstOrNull()
    }
    val openLesson = remember(data, group, openLessonId, personal) {
        if (!personal && group != null && data != null && openLessonId != null) {
            data.lessonCards(group.id).firstOrNull { it.id == openLessonId }
        } else null
    }
    val openStudent = remember(data, group, openStudentId, personal) {
        if (!personal && group != null && data != null && openStudentId != null) {
            data.studentCards(group.id).firstOrNull { it.id == openStudentId }
        } else null
    }
    val selectGroup: (String) -> Unit = { name ->
        groupId = data?.groups?.firstOrNull { it.name == name }?.id
        openLessonId = null
        openStudentId = null
    }

    val destination: ScreenDestination = when {
        loadError != null -> ScreenDestination.Error
        data == null -> ScreenDestination.Loading
        openLesson != null && group != null -> ScreenDestination.LessonDetail(openLesson.id)
        openStudent != null && group != null -> ScreenDestination.StudentDetail(openStudent.id)
        else -> ScreenDestination.MainTab(tab)
    }

    BackHandler(enabled = openLessonId != null) { if (!busy) openLessonId = null }
    BackHandler(enabled = openLessonId == null && openStudentId != null) { if (!busy) openStudentId = null }
    BackHandler(enabled = openLessonId == null && openStudentId == null && tab != firstTab) { if (!busy) tab = firstTab }

    Box(modifier = modifier.fillMaxSize().background(colors.background)) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).imePadding()) {
                AnimatedContent(
                    targetState = destination,
                    transitionSpec = {
                        val enteringDetail = targetState is ScreenDestination.LessonDetail || targetState is ScreenDestination.StudentDetail
                        val leavingDetail = initialState is ScreenDestination.LessonDetail || initialState is ScreenDestination.StudentDetail
                        when {
                            enteringDetail -> {
                                (slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { it / 4 } + fadeIn(tween(200))) togetherWith
                                    (fadeOut(tween(150)))
                            }
                            leavingDetail -> {
                                fadeIn(tween(200)) togetherWith
                                    (slideOutHorizontally(tween(220, easing = FastOutSlowInEasing)) { it / 4 } + fadeOut(tween(180)))
                            }
                            else -> {
                                fadeIn(tween(190, easing = FastOutSlowInEasing)) togetherWith fadeOut(tween(130))
                            }
                        }
                    },
                    label = "mainScreenNav",
                ) { dest ->
                    when (dest) {
                        ScreenDestination.Error -> Column(Modifier.statusBarsPadding().padding(20.dp)) {
                            Text(loadError.orEmpty(), color = colors.dangerText)
                            Spacer(Modifier.height(12.dp))
                            Button(onClick = { refresh() }, enabled = !busy) { Text("Обновить журнал") }
                            TextButton(onClick = onLogout, enabled = !busy) { Text("Выйти") }
                        }
                        ScreenDestination.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(color = colors.primary, strokeWidth = 3.dp)
                                Spacer(Modifier.height(12.dp))
                                Text("Загрузка журнала…", color = colors.muted, fontSize = 14.sp)
                            }
                        }
                        is ScreenDestination.LessonDetail -> if (openLesson != null && group != null && data != null) {
                            AttendanceScreen(
                                lesson = openLesson,
                                students = data.studentCards(group.id),
                                marks = data.marks(openLesson.id),
                                busy = busy,
                                onBack = { if (!busy) openLessonId = null },
                                onSave = { change, done -> submit({ change }, done) },
                            )
                        }
                        is ScreenDestination.StudentDetail -> if (openStudent != null && group != null && data != null) {
                            StudentDetailScreen(
                                journal = data,
                                group = group,
                                student = openStudent,
                                onBack = { if (!busy) openStudentId = null },
                            )
                        }
                        is ScreenDestination.MainTab -> if (data != null) {
                            when (dest.tab) {
                                Tab.Lessons -> if (group != null) {
                                    LessonsScreen(
                                        journal = data,
                                        group = group,
                                        onGroupChange = selectGroup,
                                        onOpenLesson = { openLessonId = it.id },
                                        busy = busy,
                                        onOpenStudent = { openStudentId = it },
                                        onRefresh = { refresh(showToast = true) },
                                    )
                                } else {
                                    Column(Modifier.statusBarsPadding().padding(16.dp)) {
                                        Text("Нет доступных групп", color = colors.title)
                                        if (account.role == Role.Admin) {
                                            TextButton(onClick = { tab = Tab.Manage }) { Text("Открыть группы") }
                                        }
                                    }
                                }
                                Tab.Stats -> if (group != null) StatsScreen(
                                    journal = data,
                                    group = group,
                                    onGroupChange = selectGroup,
                                    personal = personal,
                                    busy = busy,
                                    refreshGeneration = refreshGeneration,
                                    onOpenStudent = { openStudentId = it },
                                    onRefresh = { refresh(showToast = true) },
                                ) else Text("Нет данных о посещаемости", Modifier.statusBarsPadding().padding(16.dp))
                                Tab.Risk -> if (group != null) RiskScreen(
                                    journal = data,
                                    group = group,
                                    onGroupChange = selectGroup,
                                    demo = repository.isDemo,
                                    busy = busy,
                                    onRecalculate = { recalculateRisk(group.id) },
                                    onOpenStudent = { openStudentId = it },
                                ) else Text("Нет данных для прогноза", Modifier.statusBarsPadding().padding(16.dp))
                                Tab.Manage -> ManageScreen(
                                    data, group, account.role, busy, selectGroup,
                                    onChange = { change, done -> submit({ change }, done) },
                                    onImport = { read -> submit(read) },
                                    onExport = { id, write ->
                                        perform {
                                            try {
                                                write(withContext(Dispatchers.IO) { repository.export(account, id) })
                                                notify("Отчёт CSV сохранён")
                                            } catch (error: CancellationException) {
                                                throw error
                                            } catch (error: Exception) {
                                                notify(error.userMessage("Не удалось сохранить отчёт CSV"))
                                            }
                                        }
                                    },
                                )
                                Tab.Profile -> ProfileScreen(account, data, group, repository.label, onLogout = onLogout)
                            }
                        }
                    }
                }
            }

            if (busy && data != null) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (!WindowInsets.isImeVisible) {
                BottomBar(tabs, tab) {
                    if (!busy) {
                        openLessonId = null
                        openStudentId = null
                        tab = it
                    }
                }
            }
        }
        SnackbarHost(
            hostState = messages,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 68.dp),
        )
    }
}

private fun Exception.userMessage(fallback: String): String =
    if (this is JournalException) message ?: fallback else fallback

@Composable
private fun BottomBar(tabs: List<Tab>, selected: Tab, onSelect: (Tab) -> Unit) {
    val colors = LocalAppColors.current
    val haptic = LocalHapticFeedback.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.navBar),
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.divider))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 4.dp, vertical = 6.dp),
        ) {
            tabs.forEach { tab ->
                val isSelected = tab == selected
                val capsuleBg by animateColorAsState(
                    if (isSelected) colors.primary.copy(alpha = if (colors.isDark) 0.18f else 0.10f) else Color.Transparent,
                    tween(200, easing = FastOutSlowInEasing),
                    label = "tabCapsule",
                )
                val tint by animateColorAsState(
                    if (isSelected) colors.primary else colors.muted,
                    tween(180),
                    label = "tabTint",
                )
                val iconScale by animateFloatAsState(
                    if (isSelected) 1.06f else 1f,
                    spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                    label = "tabScale",
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            if (!isSelected) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(tab)
                        }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 48.dp, height = 30.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(capsuleBg),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (isSelected) tab.selected else tab.unselected,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier
                                .size(22.dp)
                                .graphicsLayer {
                                    scaleX = iconScale
                                    scaleY = iconScale
                                },
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = tab.title,
                        color = tint,
                        fontSize = 10.5.sp,
                        letterSpacing = (-0.2).sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip,
                    )
                }
            }
        }
    }
}
