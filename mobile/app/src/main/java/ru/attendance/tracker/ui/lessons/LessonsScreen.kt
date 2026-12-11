package ru.attendance.tracker.ui.lessons

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.outlined.School
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import ru.attendance.tracker.data.AttendanceStatus
import ru.attendance.tracker.data.Group
import ru.attendance.tracker.data.Journal
import ru.attendance.tracker.data.Lesson
import ru.attendance.tracker.data.Student
import ru.attendance.tracker.data.SubjectKind
import ru.attendance.tracker.data.shortDateText
import ru.attendance.tracker.ui.common.AppCard
import ru.attendance.tracker.ui.common.GroupChip
import ru.attendance.tracker.ui.common.HeaderIconButton
import ru.attendance.tracker.ui.common.ProgressBar
import ru.attendance.tracker.ui.common.RefreshIconButton
import ru.attendance.tracker.ui.common.ScreenHeader
import ru.attendance.tracker.ui.common.ScreenPadding
import ru.attendance.tracker.ui.common.SegmentedControl
import ru.attendance.tracker.ui.common.pressScale
import ru.attendance.tracker.ui.theme.AppColors
import ru.attendance.tracker.ui.theme.LocalAppColors

private val compactDateFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("ru"))

/** Значок и цвета плитки предмета. */
@Composable
fun subjectStyle(kind: SubjectKind): Triple<ImageVector, Color, Color> {
    val colors = LocalAppColors.current
    return when (kind) {
        SubjectKind.Database -> Triple(Icons.Filled.Storage, colors.primary, colors.primary.copy(alpha = if (colors.isDark) 0.16f else 0.10f))
        SubjectKind.Programming -> Triple(Icons.Filled.Code, colors.successText, colors.successSoft)
        SubjectKind.Other -> Triple(Icons.Outlined.School, colors.primary, colors.primary.copy(alpha = if (colors.isDark) 0.16f else 0.10f))
        SubjectKind.Math -> Triple(Icons.Filled.Calculate, colors.orange, colors.orangeSoft)
    }
}

private fun statusCellColors(status: AttendanceStatus?, colors: AppColors): Pair<Color, Color> = when (status) {
    AttendanceStatus.Present -> colors.successSoft to colors.successText
    AttendanceStatus.Absent -> colors.dangerSoft to colors.dangerText
    AttendanceStatus.Late -> colors.warningSoft to colors.warningText
    AttendanceStatus.Excused -> colors.primary.copy(alpha = if (colors.isDark) 0.18f else 0.10f) to colors.primary
    null -> colors.chipOff to colors.muted
}

@Composable
fun LessonsScreen(
    journal: Journal,
    group: Group,
    onGroupChange: (String) -> Unit,
    onOpenLesson: (Lesson) -> Unit,
    busy: Boolean = false,
    onOpenStudent: (Int) -> Unit = {},
    onRefresh: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAppColors.current
    var mode by rememberSaveable { mutableIntStateOf(0) } // 0 = Список, 1 = Сетка недели
    var weekOffset by rememberSaveable { mutableIntStateOf(0) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }

    val total = remember(journal, group.id) { journal.students.count { it.groupId == group.id } }
    val lessons = remember(journal, group.id, query) {
        val trimmed = query.trim()
        journal.lessonCards(group.id).filter { trimmed.isEmpty() || it.subject.name.contains(trimmed, ignoreCase = true) }
    }
    val markedCounts = remember(journal, lessons) {
        lessons.associate { it.id to journal.marks(it.id).size }
    }

    Column(modifier = modifier.fillMaxSize()) {
        ScreenHeader(
            title = "Занятия",
            subtitle = if (mode == 0) "Расписание • ${lessons.size}" else "Журнал по неделям",
            contextChip = {
                GroupChip(group = group.name, groups = journal.groups.map { it.name }, onSelect = onGroupChange)
            },
            trailing = {
                if (onRefresh != null) {
                    RefreshIconButton(busy = busy, onClick = onRefresh)
                }
                if (mode == 0) {
                    HeaderIconButton(
                        icon = Icons.Filled.Search,
                        contentDescription = "Поиск",
                        active = searchOpen,
                        onClick = {
                            searchOpen = !searchOpen
                            if (!searchOpen) query = ""
                        },
                    )
                }
            },
        )

        Spacer(Modifier.height(14.dp))
        SegmentedControl(
            options = listOf("Список", "Сетка недели"),
            selectedIndex = mode,
            onSelect = { mode = it },
            modifier = Modifier.padding(horizontal = ScreenPadding),
        )

        AnimatedVisibility(
            visible = mode == 0 && searchOpen,
            enter = expandVertically(tween(200)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(180)) + fadeOut(tween(140)),
        ) {
            Row(
                modifier = Modifier
                    .padding(start = ScreenPadding, end = ScreenPadding, top = 12.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(13.dp))
                    .background(colors.card)
                    .border(1.dp, colors.cardBorder, RoundedCornerShape(13.dp))
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Search, contentDescription = null, tint = colors.placeholder, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(10.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) Text("Поиск по предметам", color = colors.placeholder, fontSize = 14.sp)
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(color = colors.input, fontSize = 14.sp),
                        cursorBrush = SolidColor(colors.primary),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        AnimatedContent(
            targetState = mode,
            transitionSpec = {
                fadeIn(tween(180, easing = FastOutSlowInEasing)) togetherWith fadeOut(tween(130))
            },
            modifier = Modifier.weight(1f),
            label = "lessonsMode",
        ) { currentMode ->
            if (currentMode == 0) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = ScreenPadding, end = ScreenPadding, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (lessons.isEmpty()) {
                        item(key = "empty") {
                            AppCard(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    if (query.isBlank()) "В этой группе пока нет занятий" else "Ничего не найдено",
                                    color = colors.muted,
                                    fontSize = 14.sp,
                                )
                            }
                        }
                    }
                    items(lessons, key = { it.id }) { lesson ->
                        LessonCard(lesson, marked = markedCounts[lesson.id] ?: 0, total = total) {
                            onOpenLesson(lesson)
                        }
                    }
                }
            } else {
                val monday = remember(weekOffset) {
                    LocalDate.now()
                        .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                        .plusWeeks(weekOffset.toLong())
                }
                WeeklyJournalGrid(
                    journal = journal,
                    group = group,
                    weekStart = monday,
                    onPrevWeek = { weekOffset -= 1 },
                    onNextWeek = { weekOffset += 1 },
                    onResetWeek = { weekOffset = 0 },
                    onOpenLesson = onOpenLesson,
                    onOpenStudent = onOpenStudent,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeeklyJournalGrid(
    journal: Journal,
    group: Group,
    weekStart: LocalDate,
    onPrevWeek: () -> Unit,
    onNextWeek: () -> Unit,
    onResetWeek: () -> Unit,
    onOpenLesson: (Lesson) -> Unit,
    onOpenStudent: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAppColors.current
    val weekEnd = weekStart.plusDays(6)
    val gridData = remember(journal, group.id, weekStart) {
        val weekLessons = journal.weekLessons(group.id, weekStart)
        val students = journal.studentCards(group.id).sortedBy { it.fullName }
        val marksByLesson = weekLessons.associate { lesson ->
            lesson.id to journal.marks(lesson.id).associateBy { it.studentId }
        }
        Triple(weekLessons, students, marksByLesson)
    }
    val (weekLessons, students, marksByLesson) = gridData

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 10.dp) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .pressScale(onClick = onPrevWeek)
                        .clip(RoundedCornerShape(11.dp))
                        .background(colors.soft),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.ChevronLeft, contentDescription = "Предыдущая неделя", tint = colors.title)
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onResetWeek)
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = "${shortDateText(weekStart)} – ${shortDateText(weekEnd)}",
                        color = colors.title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Занятий на неделе: ${weekLessons.size}",
                        color = colors.muted,
                        fontSize = 12.sp,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .pressScale(onClick = onNextWeek)
                        .clip(RoundedCornerShape(11.dp))
                        .background(colors.soft),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.ChevronRight, contentDescription = "Следующая неделя", tint = colors.title)
                }
            }
        }

        if (weekLessons.isEmpty()) {
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "На этой неделе занятий нет. Переключите неделю стрелками выше.",
                    color = colors.muted,
                    fontSize = 14.sp,
                )
            }
        } else if (students.isEmpty()) {
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Text("В группе пока нет студентов", color = colors.muted, fontSize = 14.sp)
            }
        } else {
            AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 12.dp) {
                Text(
                    "Нажмите на столбец пары для отметки или на студента для карточки",
                    color = colors.muted,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.width(124.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text("Студент", color = colors.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        students.forEach { student ->
                            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.divider))
                            StudentGridNameCell(student = student, onClick = { onOpenStudent(student.id) })
                        }
                    }

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        weekLessons.forEach { lesson ->
                            val lessonMarks = marksByLesson[lesson.id].orEmpty()
                            Column(
                                modifier = Modifier.width(64.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(54.dp)
                                        .pressScale { onOpenLesson(lesson) }
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(colors.soft)
                                        .padding(horizontal = 4.dp, vertical = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    Text(
                                        text = shortDateText(lesson.date),
                                        color = colors.primary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                    )
                                    Text(
                                        text = "${lesson.pair} пара",
                                        color = colors.title,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                    )
                                    Text(
                                        text = lesson.subject.name,
                                        color = colors.muted,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                                students.forEach { student ->
                                    Box(Modifier.fillMaxWidth().height(1.dp).background(colors.divider))
                                    val mark = lessonMarks[student.id]
                                    val (cellBg, cellFg) = statusCellColors(mark?.status, colors)
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(44.dp)
                                            .padding(vertical = 4.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(cellBg)
                                            .clickable { onOpenLesson(lesson) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = mark?.status?.shortCode ?: "—",
                                            color = cellFg,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AttendanceStatus.entries.forEach { status ->
                        val (bg, fg) = statusCellColors(status, colors)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(bg),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(status.shortCode, color = fg, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.width(4.dp))
                            Text(status.label, color = colors.muted, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun StudentGridNameCell(student: Student, onClick: () -> Unit) {
    val colors = LocalAppColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clickable(onClick = onClick)
            .padding(end = 6.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = student.shortName,
            color = colors.title,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = student.percent?.let { "$it%" } ?: "—",
            color = colors.muted,
            fontSize = 11.sp,
        )
    }
}

@Composable
private fun LessonCard(lesson: Lesson, marked: Int, total: Int, onClick: () -> Unit) {
    val colors = LocalAppColors.current
    val (icon, tint, tile) = subjectStyle(lesson.subject.kind)
    val fraction = if (total == 0) 0f else marked / total.toFloat()
    val complete = total > 0 && marked == total
    val today = remember { LocalDate.now() }
    val dayLabel = when (lesson.date) {
        today -> "Сегодня"
        today.minusDays(1) -> "Вчера"
        else -> lesson.date.format(compactDateFormatter)
    }
    val barColor = when {
        marked == 0 -> colors.track
        complete -> colors.success
        fraction >= 0.7f -> colors.primary
        else -> colors.orange
    }
    val pillBg = when {
        complete -> colors.successSoft
        marked == 0 -> colors.soft
        else -> colors.warningSoft
    }
    val pillFg = when {
        complete -> colors.successText
        marked == 0 -> colors.muted
        else -> colors.warningText
    }

    AppCard(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        contentPadding = 14.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(tile),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = lesson.subject.name,
                    color = colors.title,
                    fontSize = 16.sp,
                    letterSpacing = (-0.3).sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "$dayLabel · ${lesson.pair} пара · ${lesson.start}–${lesson.end}",
                    color = colors.muted,
                    fontSize = 12.sp,
                    letterSpacing = (-0.1).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(9.dp))
                    .background(pillBg)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (complete) {
                    Icon(Icons.Filled.Check, contentDescription = null, tint = pillFg, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(3.dp))
                }
                Text(
                    text = "$marked/$total",
                    color = pillFg,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        ProgressBar(fraction = fraction, color = barColor, modifier = Modifier.fillMaxWidth(), height = 4.dp)
    }
}
