package ru.attendance.tracker.ui.stats

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Summarize
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import ru.attendance.tracker.data.AbsenceNotification
import ru.attendance.tracker.data.AttendanceStatus
import ru.attendance.tracker.data.Group
import ru.attendance.tracker.data.Journal
import ru.attendance.tracker.data.JournalEntry
import ru.attendance.tracker.data.Risk
import ru.attendance.tracker.data.Student
import ru.attendance.tracker.data.Subject
import ru.attendance.tracker.data.WeeklySummary
import ru.attendance.tracker.data.attendancePercent
import ru.attendance.tracker.data.dateText
import ru.attendance.tracker.data.shortDateText
import ru.attendance.tracker.ui.common.AppCard
import ru.attendance.tracker.ui.common.Avatar
import ru.attendance.tracker.ui.common.Badge
import ru.attendance.tracker.ui.common.GroupChip
import ru.attendance.tracker.ui.common.NotificationBellButton
import ru.attendance.tracker.ui.common.OptionChip
import ru.attendance.tracker.ui.common.ProgressBar
import ru.attendance.tracker.ui.common.RefreshIconButton
import ru.attendance.tracker.ui.common.ScreenHeader
import ru.attendance.tracker.ui.common.ScreenPadding
import ru.attendance.tracker.ui.common.SegmentedControl
import ru.attendance.tracker.ui.common.avatarColors
import ru.attendance.tracker.ui.common.formatCalculatedAt
import ru.attendance.tracker.ui.common.formatRiskScore
import ru.attendance.tracker.ui.common.percentBarColor
import ru.attendance.tracker.ui.common.percentColor
import ru.attendance.tracker.ui.common.pressScale
import ru.attendance.tracker.ui.lessons.subjectStyle
import ru.attendance.tracker.ui.student.MarkHistoryRow
import ru.attendance.tracker.ui.theme.LocalAppColors

private const val SORT_BY_PERCENT = "По проценту"
private const val SORT_BY_NAME = "По имени"
private const val WEEKS_8 = "8 недель"
private const val WEEKS_4 = "4 недели"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(
    journal: Journal,
    group: Group,
    onGroupChange: (String) -> Unit,
    personal: Boolean,
    busy: Boolean = false,
    refreshGeneration: Int = 0,
    onOpenStudent: (Int) -> Unit = {},
    onRefresh: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAppColors.current
    var periodIndex by rememberSaveable { mutableIntStateOf(3) }
    var weeksRange by rememberSaveable { mutableStateOf(WEEKS_8) }
    var sort by rememberSaveable { mutableStateOf(SORT_BY_PERCENT) }
    var showAll by rememberSaveable { mutableStateOf(false) }
    var historyFilter by rememberSaveable { mutableIntStateOf(0) }
    var notificationsOpen by rememberSaveable { mutableStateOf(false) }

    var donutAnimatedForGen by rememberSaveable { mutableIntStateOf(-1) }
    var chartAnimatedForGen by rememberSaveable { mutableIntStateOf(-1) }

    val periods = remember { listOf("Неделя", "Месяц", "Семестр", "Все") }
    val today = remember { LocalDate.now() }

    val statsBundle = remember(journal, group.id, periodIndex, today) {
        val start = when (periodIndex) {
            0 -> today.minusDays(6)
            1 -> today.minusDays(29)
            2 -> today.minusMonths(6).plusDays(1)
            else -> null
        }
        val previousStart = when (periodIndex) {
            0 -> today.minusDays(13)
            1 -> today.minusDays(59)
            2 -> start?.minusMonths(6)
            else -> null
        }
        val marks = journal.groupEntries(group.id, start, today)
        val average = attendancePercent(marks)
        val previous = if (previousStart != null && start != null) {
            attendancePercent(journal.groupEntries(group.id, previousStart, start.minusDays(1)))
        } else null
        val delta = if (average != null && previous != null) average - previous else null
        val groupLessons = journal.lessons.filter { it.groupId == group.id }.groupBy { it.subjectId }
        val subjects = journal.subjects.mapNotNull { subject ->
            val lessons = groupLessons[subject.id] ?: return@mapNotNull null
            val ids = lessons.map { it.id }.toSet()
            Subject(subject.name, subject.kind, attendancePercent(marks.filter { it.lessonId in ids }))
        }
        val students = journal.studentCards(group.id, marks)
        StatsBundle(marks, average, delta, subjects, students)
    }

    val weeksData = remember(journal, group.id, weeksRange, today) {
        val count = if (weeksRange == WEEKS_8) 8 else 4
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val weeks = List(count) { monday.minusWeeks((count - 1 - it).toLong()) }
        val values = weeks.map { week ->
            attendancePercent(journal.groupEntries(group.id, week, minOf(today, week.plusDays(6))))
        }
        weeks to values
    }

    val personalStudent = if (personal) statsBundle.students.firstOrNull() else null
    val personalHistory = remember(journal, personalStudent?.id) {
        personalStudent?.let { journal.studentHistory(it.id) }.orEmpty()
    }
    val personalAbsentCount = remember(personalHistory) {
        personalHistory.count { it.status == AttendanceStatus.Absent }
    }
    val visiblePersonalHistory = remember(personalHistory, historyFilter) {
        val filtered = if (historyFilter == 1) personalHistory.filter { it.status == AttendanceStatus.Absent }
        else personalHistory
        filtered.take(20)
    }
    val weeklySummary = remember(journal, group.id, personal, today) {
        if (!personal) journal.weeklySummaries[group.id] ?: journal.buildWeeklySummary(group.id, today) else null
    }
    val sortedStudents = remember(statsBundle.students, sort) {
        if (sort == SORT_BY_PERCENT) statsBundle.students.sortedByDescending { it.percent ?: -1 }
        else statsBundle.students.sortedBy { it.fullName }
    }
    val visibleGroupStudents = remember(sortedStudents, showAll) {
        if (showAll) sortedStudents else sortedStudents.take(5)
    }

    Column(modifier = modifier.fillMaxSize()) {
        ScreenHeader(
            title = "Статистика",
            subtitle = if (personal) "Моя посещаемость • ${group.name}" else "Аналитика посещаемости",
            contextChip = if (!personal) {
                { GroupChip(group.name, journal.groups.map { it.name }, onGroupChange) }
            } else null,
            trailing = {
                if (personal) {
                    NotificationBellButton(
                        count = journal.notifications.size,
                        onClick = { notificationsOpen = true },
                    )
                }
                if (onRefresh != null) {
                    RefreshIconButton(busy = busy, onClick = onRefresh)
                }
            },
        )
        Spacer(Modifier.height(14.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = ScreenPadding, end = ScreenPadding, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "periods") {
                SegmentedControl(
                    options = periods,
                    selectedIndex = periodIndex,
                    onSelect = { periodIndex = it },
                )
            }

            item(key = "average") {
                AverageCard(
                    average = statsBundle.average,
                    delta = statsBundle.delta,
                    comparedTo = if (statsBundle.delta == null) "За выбранный период" else "к прошлому периоду",
                    title = if (personal) "Моя посещаемость" else "Средняя по группе",
                    animateFromZero = donutAnimatedForGen != refreshGeneration,
                    onFirstAnimationStarted = { donutAnimatedForGen = refreshGeneration },
                )
            }

            if (personal) {
                item(key = "personal_counters") {
                    val counts = remember(statsBundle.marks) {
                        Quad(
                            statsBundle.marks.count { it.mark.status == AttendanceStatus.Present },
                            statsBundle.marks.count { it.mark.status == AttendanceStatus.Absent },
                            statsBundle.marks.count { it.mark.status == AttendanceStatus.Late },
                            statsBundle.marks.count { it.mark.status == AttendanceStatus.Excused },
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        BentoStatTile("Был", counts.a, colors.success, Modifier.weight(1f))
                        BentoStatTile("Пропуск", counts.b, colors.danger, Modifier.weight(1f))
                        BentoStatTile("Опоздал", counts.c, colors.warning, Modifier.weight(1f))
                        BentoStatTile("Уваж.", counts.d, colors.primary, Modifier.weight(1f))
                    }
                }

                if (personalStudent != null && personalStudent.risk != null) {
                    item(key = "personal_risk") {
                        PersonalRiskSummaryCard(student = personalStudent)
                    }
                }
            }

            if (weeklySummary != null) {
                item(key = "weekly_summary") {
                    WeeklySummaryCard(summary = weeklySummary)
                }
            }

            item(key = "weeks_chart") {
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "По неделям",
                            color = colors.title,
                            fontSize = 16.sp,
                            letterSpacing = (-0.3).sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        OptionChip(weeksRange, listOf(WEEKS_8, WEEKS_4), { weeksRange = it })
                    }
                    Spacer(Modifier.height(14.dp))
                    val (weeks, values) = weeksData
                    if (values.any { it != null }) {
                        WeeksChart(
                            values = values,
                            weeks = weeks,
                            animateFromZero = chartAnimatedForGen != refreshGeneration,
                            onFirstAnimationStarted = { chartAnimatedForGen = refreshGeneration },
                        )
                    } else {
                        Text("За эти недели отметок нет", color = colors.muted, fontSize = 14.sp)
                    }
                }
            }

            item(key = "subjects") {
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "По предметам",
                        color = colors.title,
                        fontSize = 16.sp,
                        letterSpacing = (-0.3).sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(10.dp))
                    if (statsBundle.subjects.isEmpty()) Text("По предметам пока нет данных", color = colors.muted, fontSize = 14.sp)
                    statsBundle.subjects.forEachIndexed { index, subject ->
                        val (icon, tint, tile) = subjectStyle(subject.kind)
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(tile),
                                contentAlignment = Alignment.Center,
                            ) { Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp)) }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(subject.name, color = colors.title, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        subject.percent?.let { "$it%" } ?: "—",
                                        color = subject.percent?.let { percentColor(it) } ?: colors.muted,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                subject.percent?.let { ProgressBar(it / 100f, percentBarColor(it), Modifier.fillMaxWidth(), 5.dp) }
                            }
                        }
                        if (index != statsBundle.subjects.lastIndex) {
                            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.divider))
                        }
                    }
                }
            }

            if (personal && personalStudent != null) {
                item(key = "student_history_header") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Мои отметки",
                            color = colors.title,
                            fontSize = 17.sp,
                            letterSpacing = (-0.3).sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("Все (${personalHistory.size})", "Пропуски ($personalAbsentCount)").forEachIndexed { idx, label ->
                                val selected = historyFilter == idx
                                val bg by animateColorAsState(if (selected) colors.title else colors.soft, tween(180), label = "histBg")
                                val fg by animateColorAsState(if (selected) colors.card else colors.muted, tween(180), label = "histFg")
                                Text(
                                    text = label,
                                    color = fg,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    modifier = Modifier
                                        .pressScale { historyFilter = idx }
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(bg)
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }
                if (visiblePersonalHistory.isEmpty()) {
                    item(key = "student_history_empty") {
                        AppCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                if (historyFilter == 1) "Пропусков нет" else "Отметок пока нет",
                                color = colors.muted,
                                fontSize = 14.sp,
                            )
                        }
                    }
                } else {
                    itemsIndexed(
                        visiblePersonalHistory,
                        key = { _, item -> "mark_${item.lessonId}_${item.attendanceId}" },
                    ) { _, item ->
                        AppCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            contentPadding = 14.dp,
                        ) {
                            MarkHistoryRow(item)
                        }
                    }
                }
            } else {
                item(key = "group_students") {
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Студенты группы",
                                color = colors.title,
                                fontSize = 16.sp,
                                letterSpacing = (-0.3).sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f),
                            )
                            OptionChip(sort, listOf(SORT_BY_PERCENT, SORT_BY_NAME), { sort = it })
                        }
                        Spacer(Modifier.height(6.dp))
                        if (visibleGroupStudents.isEmpty()) Text("Данных о студентах пока нет", color = colors.muted)
                        visibleGroupStudents.forEachIndexed { index, student ->
                            val (bg, fg) = avatarColors(student.id, student.risk ?: Risk.Low)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenStudent(student.id) }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("${index + 1}", color = colors.muted, fontSize = 13.sp, modifier = Modifier.width(20.dp))
                                Avatar(student.initials, bg, fg, size = 38.dp)
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(student.shortName, color = colors.title, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            student.percent?.let { "$it%" } ?: "—",
                                            color = student.percent?.let { percentColor(it) } ?: colors.muted,
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    student.percent?.let { ProgressBar(it / 100f, percentBarColor(it), Modifier.fillMaxWidth(), 5.dp) }
                                }
                                Spacer(Modifier.width(6.dp))
                                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = colors.placeholder, modifier = Modifier.size(18.dp))
                            }
                            if (index != visibleGroupStudents.lastIndex) {
                                Box(Modifier.fillMaxWidth().height(1.dp).background(colors.divider))
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        if (sortedStudents.size > 5) {
                            Text(
                                text = if (showAll) "Свернуть" else "Показать всех (${sortedStudents.size})",
                                color = colors.primary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { showAll = !showAll }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    if (personal && notificationsOpen) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { notificationsOpen = false },
            sheetState = sheetState,
            containerColor = colors.background,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) {
            NotificationsSheetContent(notifications = journal.notifications)
        }
    }
}

@Immutable
private data class StatsBundle(
    val marks: List<JournalEntry>,
    val average: Int?,
    val delta: Int?,
    val subjects: List<Subject>,
    val students: List<Student>,
)

@Composable
private fun BentoStatTile(label: String, value: Int, dotColor: Color, modifier: Modifier = Modifier) {
    val colors = LocalAppColors.current
    val shape = RoundedCornerShape(15.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(colors.card)
            .border(1.dp, colors.cardBorder, shape)
            .padding(vertical = 10.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Spacer(Modifier.height(6.dp))
        Text("$value", color = colors.title, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(1.dp))
        Text(label, color = colors.muted, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun NotificationsSheetContent(notifications: List<AbsenceNotification>) {
    val colors = LocalAppColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = ScreenPadding)
            .padding(bottom = 24.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Уведомления",
                color = colors.title,
                fontSize = 22.sp,
                letterSpacing = (-0.5).sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            if (notifications.isNotEmpty()) {
                Badge("${notifications.size}", colors.dangerText, colors.dangerSoft)
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = if (notifications.isEmpty()) "Пропусков за последние 8 недель нет"
            else "Зафиксированные пропуски за последние 8 недель",
            color = colors.muted,
            fontSize = 13.5.sp,
        )
        Spacer(Modifier.height(14.dp))

        if (notifications.isEmpty()) {
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(colors.successSoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = colors.successText, modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Всё отлично!", color = colors.title, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text("У вас нет пропусков за выбранный период", color = colors.muted, fontSize = 13.sp)
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                itemsIndexed(notifications, key = { _, item -> item.attendanceId }) { index, item ->
                    AppCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        contentPadding = 14.dp,
                    ) {
                        Row(verticalAlignment = Alignment.Top) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 5.dp)
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (index == 0) colors.danger else colors.danger.copy(alpha = 0.4f)),
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = item.subjectName,
                                        color = colors.title,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (index == 0) {
                                        Badge("Последний", colors.dangerText, colors.dangerSoft)
                                    }
                                }
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = "${dateText(item.lessonDate)} • ${item.pairNumber} пара",
                                    color = colors.muted,
                                    fontSize = 13.sp,
                                )
                                if (item.note.isNotBlank()) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = item.note,
                                        color = colors.label,
                                        fontSize = 13.sp,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(colors.soft)
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonalRiskSummaryCard(student: Student) {
    val colors = LocalAppColors.current
    val (badgeText, badgeFg, badgeBg, barColor) = when (student.risk) {
        Risk.High -> Quad("Высокий риск", colors.dangerText, colors.dangerSoft, colors.danger)
        Risk.Medium -> Quad("Средний риск", colors.warningText, colors.warningSoft, colors.warning)
        Risk.Low -> Quad("Низкий риск", colors.primary, colors.primary.copy(alpha = 0.1f), colors.primary)
        null -> return
    }
    val scoreText = formatRiskScore(student.riskScore)
    val updatedText = formatCalculatedAt(student.riskCalculatedAt)

    AppCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Мой статус риска",
                color = colors.title,
                fontSize = 16.sp,
                letterSpacing = (-0.3).sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Badge(badgeText, badgeFg, badgeBg)
        }
        if (scoreText != null && student.riskScore != null) {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Оценка модели (ML)", color = colors.muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text("$scoreText / 1.00", color = badgeFg, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(6.dp))
            ProgressBar(student.riskScore.toFloat(), barColor, Modifier.fillMaxWidth(), 5.dp)
        }
        if (student.riskReasons.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                student.riskReasons.forEach { reason ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.soft)
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.Info, contentDescription = null, tint = colors.primary, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(reason, color = colors.title, fontSize = 13.sp)
                    }
                }
            }
        }
        if (student.riskStale) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.WarningAmber, contentDescription = null, tint = colors.warningText, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(6.dp))
                Text("Показан последний сохранённый расчёт", color = colors.warningText, fontSize = 12.sp)
            }
        }
        if (updatedText != null) {
            Spacer(Modifier.height(6.dp))
            Text("Обновлено: $updatedText", color = colors.muted, fontSize = 11.sp)
        }
    }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

@Composable
private fun WeeklySummaryCard(summary: WeeklySummary) {
    val colors = LocalAppColors.current
    val weekEnd = summary.weekStart.plusDays(6)
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Summarize, contentDescription = null, tint = colors.primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                "Сводка за неделю",
                color = colors.title,
                fontSize = 15.5.sp,
                letterSpacing = (-0.2).sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${shortDateText(summary.weekStart)}–${shortDateText(weekEnd)}",
                color = colors.muted,
                fontSize = 12.sp,
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(summary.summary, color = colors.label, fontSize = 13.5.sp, lineHeight = 19.sp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AverageCard(
    average: Int?,
    delta: Int?,
    comparedTo: String,
    title: String,
    animateFromZero: Boolean,
    onFirstAnimationStarted: () -> Unit,
) {
    val colors = LocalAppColors.current
    val animatedAverage by animateIntAsState(
        targetValue = average ?: 0,
        animationSpec = tween(360, easing = FastOutSlowInEasing),
        label = "avgPercent",
    )

    AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 18.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = colors.muted, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(2.dp))
                Text(
                    if (average != null) "$animatedAverage%" else "—",
                    color = colors.title,
                    fontSize = 40.sp,
                    letterSpacing = (-1.5).sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                FlowRow(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (delta != null && delta != 0) {
                        val up = delta > 0
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (up) colors.successSoft else colors.dangerSoft)
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                if (up) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
                                null,
                                tint = if (up) colors.successText else colors.dangerText,
                                modifier = Modifier.size(13.dp),
                            )
                            Spacer(Modifier.width(2.dp))
                            Text(
                                (if (up) "+" else "–") + "${kotlin.math.abs(delta)}%",
                                color = if (up) colors.successText else colors.dangerText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    Text(comparedTo, color = colors.muted, fontSize = 12.5.sp)
                }
            }
            Spacer(Modifier.width(12.dp))
            if (average != null) {
                Donut(
                    percent = average,
                    displayedPercent = animatedAverage,
                    animateFromZero = animateFromZero,
                    onFirstAnimationStarted = onFirstAnimationStarted,
                )
            }
        }
    }
}

@Composable
private fun Donut(
    percent: Int,
    displayedPercent: Int,
    animateFromZero: Boolean,
    onFirstAnimationStarted: () -> Unit,
) {
    val colors = LocalAppColors.current
    val track = colors.track
    val ringColor = percentBarColor(percent)
    val targetSweep = 360f * percent / 100f
    val sweep = remember { Animatable(if (animateFromZero) 0f else targetSweep) }

    LaunchedEffect(targetSweep, animateFromZero) {
        if (animateFromZero) {
            onFirstAnimationStarted()
            sweep.snapTo(0f)
            sweep.animateTo(targetSweep, tween(580, easing = FastOutSlowInEasing))
        } else {
            sweep.animateTo(targetSweep, tween(340, easing = FastOutSlowInEasing))
        }
    }

    Box(modifier = Modifier.size(84.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 9.dp.toPx()
            val inset = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(track, -90f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
            drawArc(ringColor, -90f, sweep.value, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Text(
            text = "$displayedPercent%",
            color = colors.title,
            fontSize = 18.sp,
            letterSpacing = (-0.5).sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun WeeksChart(
    values: List<Int?>,
    weeks: List<LocalDate>,
    animateFromZero: Boolean,
    onFirstAnimationStarted: () -> Unit,
) {
    val colors = LocalAppColors.current
    val measurer = rememberTextMeasurer()
    val small = with(LocalDensity.current) { 10.5.dp.toSp() }
    val axisStyle = remember(colors.muted, small) { TextStyle(color = colors.muted, fontSize = small) }
    val valueStyle = remember(colors.label, small) { TextStyle(color = colors.label, fontSize = small, fontWeight = FontWeight.SemiBold) }
    val grid = colors.divider
    val barTop = colors.primary.copy(alpha = 0.78f)
    val barBottom = colors.primary

    val yMarkLayouts = remember(measurer, axisStyle) {
        listOf(0, 25, 50, 75, 100).map { mark -> mark to measurer.measure("$mark%", axisStyle) }
    }
    val weekLayouts = remember(measurer, weeks, axisStyle) {
        weeks.map { week -> measurer.measure("${week.dayOfMonth}.${week.monthValue}", axisStyle) }
    }
    val valueLayouts = remember(measurer, values, valueStyle) {
        values.map { value -> value?.let { measurer.measure("$it%", valueStyle) } }
    }

    val progress = remember { Animatable(if (animateFromZero) 0f else 1f) }
    LaunchedEffect(animateFromZero) {
        if (animateFromZero) {
            onFirstAnimationStarted()
            progress.snapTo(0f)
            progress.animateTo(1f, tween(460, easing = FastOutSlowInEasing))
        } else {
            progress.snapTo(1f)
        }
    }

    Canvas(modifier = Modifier.fillMaxWidth().height(180.dp)) {
        val leftPad = 36.dp.toPx()
        val bottomPad = 24.dp.toPx()
        val topPad = 18.dp.toPx()
        val chartW = size.width - leftPad
        val chartH = size.height - bottomPad - topPad
        val bottomY = topPad + chartH
        val radius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
        val p = progress.value

        yMarkLayouts.forEach { (mark, layout) ->
            val y = bottomY - chartH * mark / 100f
            drawLine(grid, Offset(leftPad, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
            drawText(layout, topLeft = Offset(0f, y - layout.size.height / 2f))
        }

        val slot = chartW / values.size
        val barW = slot * 0.56f
        val barBrush = Brush.verticalGradient(listOf(barTop, barBottom), startY = topPad, endY = bottomY)
        values.forEachIndexed { index, value ->
            val left = leftPad + slot * index + (slot - barW) / 2
            val weekLayout = weekLayouts[index]
            drawText(weekLayout, topLeft = Offset(left + (barW - weekLayout.size.width) / 2, bottomY + 6.dp.toPx()))
            if (value == null) return@forEachIndexed
            val h = chartH * value / 100f * p
            val top = bottomY - h
            drawRoundRect(
                brush = barBrush,
                topLeft = Offset(left, top),
                size = Size(barW, h),
                cornerRadius = radius,
            )
            if (p > 0.75f) {
                valueLayouts[index]?.let { layout ->
                    drawText(layout, topLeft = Offset(left + (barW - layout.size.width) / 2, top - layout.size.height - 3.dp.toPx()))
                }
            }
        }
    }
}
