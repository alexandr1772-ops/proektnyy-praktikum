package ru.attendance.tracker.ui.student

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBackIosNew
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.attendance.tracker.data.AttendanceStatus
import ru.attendance.tracker.data.Group
import ru.attendance.tracker.data.Journal
import ru.attendance.tracker.data.Risk
import ru.attendance.tracker.data.Student
import ru.attendance.tracker.data.StudentMarkDetail
import ru.attendance.tracker.data.dateText
import ru.attendance.tracker.ui.common.AppCard
import ru.attendance.tracker.ui.common.Avatar
import ru.attendance.tracker.ui.common.Badge
import ru.attendance.tracker.ui.common.ProgressBar
import ru.attendance.tracker.ui.common.ScreenPadding
import ru.attendance.tracker.ui.common.avatarColors
import ru.attendance.tracker.ui.common.formatCalculatedAt
import ru.attendance.tracker.ui.common.formatRiskScore
import ru.attendance.tracker.ui.common.percentBarColor
import ru.attendance.tracker.ui.common.percentColor
import ru.attendance.tracker.ui.common.pressScale
import ru.attendance.tracker.ui.theme.LocalAppColors

@Composable
fun StudentDetailScreen(
    journal: Journal,
    group: Group,
    student: Student,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAppColors.current
    var filter by rememberSaveable(student.id) { mutableIntStateOf(0) }
    val history = remember(journal, student.id) { journal.studentHistory(student.id) }
    val visibleHistory = remember(history, filter) {
        if (filter == 1) history.filter { it.status == AttendanceStatus.Absent } else history
    }

    val presentCount = remember(history) { history.count { it.status == AttendanceStatus.Present } }
    val absentCount = remember(history) { history.count { it.status == AttendanceStatus.Absent } }
    val lateCount = remember(history) { history.count { it.status == AttendanceStatus.Late } }
    val excusedCount = remember(history) { history.count { it.status == AttendanceStatus.Excused } }

    val (avatarBg, avatarFg) = avatarColors(student.id, student.risk ?: Risk.Low)

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(start = 8.dp, end = ScreenPadding, top = 8.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(48.dp).pressScale(onClick = onBack).clip(CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.ArrowBackIosNew, contentDescription = "Назад", tint = colors.title, modifier = Modifier.size(22.dp))
            }
            Text("Карточка студента", color = colors.title, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = ScreenPadding, end = ScreenPadding, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "profile") {
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(student.initials, avatarBg, avatarFg, size = 56.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(student.fullName, color = colors.title, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(2.dp))
                            Text("Группа ${group.name}", color = colors.muted, fontSize = 14.sp)
                        }
                        Text(
                            text = student.percent?.let { "$it%" } ?: "—",
                            color = student.percent?.let { percentColor(it) } ?: colors.muted,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    student.percent?.let {
                        Spacer(Modifier.height(12.dp))
                        ProgressBar(it / 100f, percentBarColor(it), Modifier.fillMaxWidth(), 8.dp)
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        CounterTile("Был", presentCount, colors.successText, colors.successSoft, Modifier.weight(1f))
                        CounterTile("Пропуск", absentCount, colors.dangerText, colors.dangerSoft, Modifier.weight(1f))
                        CounterTile("Опоздал", lateCount, colors.warningText, colors.warningSoft, Modifier.weight(1f))
                        CounterTile("Уваж.", excusedCount, colors.primary, colors.soft, Modifier.weight(1f))
                    }
                }
            }

            item(key = "risk") {
                StudentRiskCard(student = student)
            }

            item(key = "history") {
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "История занятий",
                            color = colors.title,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterPill("Все (${history.size})", filter == 0) { filter = 0 }
                            FilterPill("Пропуски ($absentCount)", filter == 1) { filter = 1 }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    if (visibleHistory.isEmpty()) {
                        Text(
                            if (filter == 1) "Пропусков пока нет" else "Отметок по занятиям пока нет",
                            color = colors.muted,
                            fontSize = 14.sp,
                        )
                    }
                    visibleHistory.forEachIndexed { index, item ->
                        MarkHistoryRow(item)
                        if (index != visibleHistory.lastIndex) {
                            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.divider))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudentRiskCard(student: Student) {
    val colors = LocalAppColors.current
    val (badgeText, badgeFg, badgeBg) = when (student.risk) {
        Risk.High -> Triple("Высокий риск", colors.dangerText, colors.dangerSoft)
        Risk.Medium -> Triple("Средний риск", colors.warningText, colors.warningSoft)
        Risk.Low -> Triple("Низкий риск", colors.primary, colors.soft)
        null -> Triple("Нет прогноза", colors.muted, colors.chipOff)
    }
    val barColor = when (student.risk) {
        Risk.High -> colors.danger
        Risk.Medium -> colors.warning
        else -> colors.primary
    }
    val scoreText = formatRiskScore(student.riskScore)
    val updatedText = formatCalculatedAt(student.riskCalculatedAt)

    AppCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Прогноз риска (ML)",
                color = colors.title,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Badge(badgeText, badgeFg, badgeBg)
        }
        if (scoreText != null && student.riskScore != null) {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Оценка риска (score)", color = colors.muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text("$scoreText / 1.00", color = badgeFg, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(6.dp))
            ProgressBar(student.riskScore.toFloat(), barColor, Modifier.fillMaxWidth(), 6.dp)
        }
        if (student.riskReasons.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text("Причины прогноза:", color = colors.label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                student.riskReasons.forEach { reason ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.soft)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.Info, contentDescription = null, tint = colors.primary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(reason, color = colors.title, fontSize = 13.sp)
                    }
                }
            }
        }
        if (student.riskStale) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.warningSoft)
                    .border(1.dp, colors.warning.copy(alpha = 0.3f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.WarningAmber, contentDescription = null, tint = colors.warningText, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    "Показан последний сохранённый расчёт (модель временно недоступна)",
                    color = colors.warningText,
                    fontSize = 12.sp,
                )
            }
        }
        if (updatedText != null) {
            Spacer(Modifier.height(8.dp))
            Text("Расчёт от $updatedText", color = colors.muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun CounterTile(label: String, value: Int, fg: Color, bg: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .padding(vertical = 8.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("$value", color = fg, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(label, color = fg, fontSize = 11.sp, maxLines = 1)
    }
}

@Composable
private fun FilterPill(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = LocalAppColors.current
    val bg by animateColorAsState(if (selected) colors.primary else colors.soft, tween(200), label = "pillBg")
    val fg by animateColorAsState(if (selected) colors.onPrimary else colors.title, tween(200), label = "pillFg")
    Text(
        text = label,
        color = fg,
        fontSize = 12.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        modifier = Modifier
            .pressScale(onClick = onClick)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

@Composable
fun MarkHistoryRow(item: StudentMarkDetail) {
    val colors = LocalAppColors.current
    val (fg, bg) = when (item.status) {
        AttendanceStatus.Present -> colors.successText to colors.successSoft
        AttendanceStatus.Absent -> colors.dangerText to colors.dangerSoft
        AttendanceStatus.Late -> colors.warningText to colors.warningSoft
        AttendanceStatus.Excused -> colors.primary to colors.soft
    }
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(item.subjectName, color = colors.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(2.dp))
                Text(
                    "${dateText(item.date)} • ${item.pair} пара (${item.start}–${item.end})",
                    color = colors.muted,
                    fontSize = 12.sp,
                )
            }
            Spacer(Modifier.width(8.dp))
            Badge(item.status.label, fg, bg)
        }
        if (item.note.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text("Примечание: ${item.note}", color = colors.label, fontSize = 13.sp)
        }
    }
}
