package ru.attendance.tracker.ui.risk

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.attendance.tracker.data.Group
import ru.attendance.tracker.data.Journal
import ru.attendance.tracker.data.Risk
import ru.attendance.tracker.data.Student
import ru.attendance.tracker.ui.common.AppCard
import ru.attendance.tracker.ui.common.Avatar
import ru.attendance.tracker.ui.common.Badge
import ru.attendance.tracker.ui.common.GroupChip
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
import ru.attendance.tracker.ui.theme.LocalAppColors

private const val SORT_BY_RISK = "По риску"
private const val SORT_BY_PERCENT = "По проценту"
private const val SORT_BY_NAME = "По имени"

private val RiskFilters = listOf("Все", "Высокий", "Средний", "Низкий")

/** «1 студент», «2 студента», «5 студентов». */
private fun studentsText(n: Int): String {
    val mod100 = n % 100
    val mod10 = n % 10
    val word = when {
        mod100 in 11..14 -> "студентов"
        mod10 == 1 -> "студент"
        mod10 in 2..4 -> "студента"
        else -> "студентов"
    }
    return "$n $word"
}

@Composable
fun RiskScreen(
    journal: Journal,
    group: Group,
    onGroupChange: (String) -> Unit,
    demo: Boolean,
    busy: Boolean = false,
    onRecalculate: (() -> Unit)? = null,
    onOpenStudent: (Int) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = LocalAppColors.current
    var sortRisk by rememberSaveable { mutableStateOf(SORT_BY_RISK) }
    var sortRest by rememberSaveable { mutableStateOf(SORT_BY_PERCENT) }
    var filterIndex by rememberSaveable { mutableIntStateOf(0) } // 0=Все, 1=Высокий, 2=Средний, 3=Низкий

    val students = remember(journal, group.id) { journal.studentCards(group.id) }
    val high = remember(students) { students.count { it.risk == Risk.High } }
    val medium = remember(students) { students.count { it.risk == Risk.Medium } }
    val low = remember(students) { students.count { it.risk == Risk.Low } }
    val anyStale = remember(students) { students.any { it.riskStale } }
    val latestTimestamp = remember(students) { students.mapNotNull { formatCalculatedAt(it.riskCalculatedAt) }.firstOrNull() }

    val atRiskSorted = remember(students, filterIndex, sortRisk) {
        val filtered = when (filterIndex) {
            1 -> students.filter { it.risk == Risk.High }
            2 -> students.filter { it.risk == Risk.Medium }
            3 -> emptyList()
            else -> students.filter { it.risk == Risk.High || it.risk == Risk.Medium }
        }
        when (sortRisk) {
            SORT_BY_RISK -> filtered.sortedWith(
                compareByDescending<Student> { it.riskScore ?: -1.0 }.thenBy { it.percent ?: 101 },
            )
            SORT_BY_PERCENT -> filtered.sortedBy { it.percent ?: 101 }
            else -> filtered.sortedBy { it.fullName }
        }
    }

    val restSorted = remember(students, filterIndex, sortRest) {
        val filtered = when (filterIndex) {
            3 -> students.filter { it.risk == Risk.Low }
            0 -> students.filter { it.risk == Risk.Low || it.risk == null }
            else -> emptyList()
        }
        when (sortRest) {
            SORT_BY_RISK -> filtered.sortedByDescending { it.riskScore ?: -1.0 }
            SORT_BY_PERCENT -> filtered.sortedByDescending { it.percent ?: -1 }
            else -> filtered.sortedBy { it.fullName }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        ScreenHeader(
            title = "Группа риска",
            subtitle = if (demo) "Демо-оценка с объяснением" else "ML-прогноз посещаемости",
            contextChip = {
                GroupChip(group.name, journal.groups.map { it.name }, onGroupChange)
            },
            trailing = {
                if (onRecalculate != null) {
                    RefreshIconButton(busy = busy, onClick = onRecalculate)
                }
            },
        )
        Spacer(Modifier.height(14.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = ScreenPadding, end = ScreenPadding, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (anyStale) {
                item(key = "stale_banner") {
                    val warnShape = RoundedCornerShape(15.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(warnShape)
                            .background(colors.warningSoft)
                            .border(1.dp, colors.warning.copy(alpha = 0.35f), warnShape)
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.WarningAmber, contentDescription = null, tint = colors.warningText, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Показан последний сохранённый расчёт",
                                color = colors.warningText,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                buildString {
                                    append("Модель временно недоступна")
                                    if (latestTimestamp != null) append(" • от $latestTimestamp")
                                },
                                color = colors.warningText,
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
            }

            // Лаконичная Bento-карточка сводки
            item(key = "summary_card") {
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("В зоне риска", color = colors.muted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = studentsText(high + medium),
                                color = colors.title,
                                fontSize = 26.sp,
                                letterSpacing = (-0.6).sp,
                                fontWeight = FontWeight.Bold,
                            )
                            if (latestTimestamp != null) {
                                Spacer(Modifier.height(2.dp))
                                Text("Расчёт от $latestTimestamp", color = colors.muted, fontSize = 12.sp)
                            }
                        }
                        Badge(
                            text = if (high > 0) "Высокий: $high" else "Без критических",
                            foreground = if (high > 0) colors.dangerText else colors.successText,
                            background = if (high > 0) colors.dangerSoft else colors.successSoft,
                        )
                    }
                    if (onRecalculate != null) {
                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = onRecalculate,
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth().height(44.dp),
                            shape = RoundedCornerShape(13.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.primary,
                                contentColor = colors.onPrimary,
                            ),
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (busy) "Пересчитываем…" else "Пересчитать риск", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // Три аккуратные Bento-плитки уровней (работают как быстрый фильтр)
            item(key = "metrics_row") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    RiskMetricTile(
                        dotColor = colors.danger,
                        value = high,
                        label = "Высокий",
                        selected = filterIndex == 1,
                        onClick = { filterIndex = if (filterIndex == 1) 0 else 1 },
                        modifier = Modifier.weight(1f),
                    )
                    RiskMetricTile(
                        dotColor = colors.warning,
                        value = medium,
                        label = "Средний",
                        selected = filterIndex == 2,
                        onClick = { filterIndex = if (filterIndex == 2) 0 else 2 },
                        modifier = Modifier.weight(1f),
                    )
                    RiskMetricTile(
                        dotColor = colors.primary,
                        value = low,
                        label = "Низкий",
                        selected = filterIndex == 3,
                        onClick = { filterIndex = if (filterIndex == 3) 0 else 3 },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            item(key = "filter_segmented") {
                SegmentedControl(
                    options = RiskFilters,
                    selectedIndex = filterIndex,
                    onSelect = { filterIndex = it },
                )
            }

            if (filterIndex != 3) {
                item(key = "at_risk_card") {
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "В зоне риска",
                                color = colors.title,
                                fontSize = 16.sp,
                                letterSpacing = (-0.3).sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f),
                            )
                            OptionChip(sortRisk, listOf(SORT_BY_RISK, SORT_BY_PERCENT, SORT_BY_NAME), { sortRisk = it })
                        }
                        Spacer(Modifier.height(6.dp))
                        if (atRiskSorted.isEmpty()) Text("В списке пока нет студентов", color = colors.muted, fontSize = 14.sp)
                        atRiskSorted.forEachIndexed { index, student ->
                            StudentRiskRow(index + 1, student, group.name, onClick = { onOpenStudent(student.id) })
                            if (index != atRiskSorted.lastIndex) {
                                Box(Modifier.fillMaxWidth().height(1.dp).background(colors.divider))
                            }
                        }
                    }
                }
            }

            if (filterIndex == 0 || filterIndex == 3) {
                item(key = "rest_card") {
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Остальные студенты",
                                color = colors.title,
                                fontSize = 16.sp,
                                letterSpacing = (-0.3).sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f),
                            )
                            OptionChip(sortRest, listOf(SORT_BY_PERCENT, SORT_BY_RISK, SORT_BY_NAME), { sortRest = it })
                        }
                        Spacer(Modifier.height(6.dp))
                        if (restSorted.isEmpty()) Text("В списке пока нет студентов", color = colors.muted, fontSize = 14.sp)
                        restSorted.forEachIndexed { index, student ->
                            StudentRiskRow(atRiskSorted.size + index + 1, student, group.name, onClick = { onOpenStudent(student.id) })
                            if (index != restSorted.lastIndex) {
                                Box(Modifier.fillMaxWidth().height(1.dp).background(colors.divider))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RiskMetricTile(
    dotColor: Color,
    value: Int,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val colors = LocalAppColors.current
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier
            .pressScale(onClick = onClick)
            .clip(shape)
            .background(colors.card)
            .border(if (selected) 1.5.dp else 1.dp, if (selected) dotColor else colors.cardBorder, shape)
            .padding(vertical = 12.dp, horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(dotColor))
            Spacer(Modifier.width(6.dp))
            Text("$value", color = colors.title, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(3.dp))
        Text(label, color = colors.muted, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StudentRiskRow(rank: Int, student: Student, group: String, onClick: () -> Unit) {
    val colors = LocalAppColors.current
    val (avatarBg, avatarFg) = avatarColors(student.id, student.risk ?: Risk.Low)
    val (badgeText, badgeFg, badgeBg) = when (student.risk) {
        Risk.High -> Triple("Высокий", colors.dangerText, colors.dangerSoft)
        Risk.Medium -> Triple("Средний", colors.warningText, colors.warningSoft)
        Risk.Low -> Triple("Низкий", colors.primary, colors.primary.copy(alpha = 0.1f))
        null -> Triple("Нет прогноза", colors.muted, colors.soft)
    }
    val barColor = when (student.risk) {
        Risk.High -> colors.danger
        Risk.Medium -> colors.warning
        Risk.Low, null -> student.percent?.let { percentBarColor(it) } ?: colors.track
    }
    val percentTextColor = if (student.risk == Risk.Low || student.risk == null) {
        student.percent?.let { percentColor(it) } ?: colors.muted
    } else barColor
    val scoreText = formatRiskScore(student.riskScore)
    val updatedText = formatCalculatedAt(student.riskCalculatedAt)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text("$rank", color = colors.muted, fontSize = 13.sp, modifier = Modifier.width(20.dp).padding(top = 10.dp))
        Avatar(student.initials, avatarBg, avatarFg, size = 40.dp)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(student.shortName, color = colors.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(
                    student.percent?.let { "$it%" } ?: "—",
                    color = percentTextColor,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = colors.placeholder, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.height(4.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Badge(badgeText, badgeFg, badgeBg)
                if (scoreText != null) {
                    Badge("score $scoreText", badgeFg, badgeBg.copy(alpha = 0.7f))
                }
                if (student.riskStale) {
                    Badge("кэш", colors.warningText, colors.warningSoft)
                }
                Text(group, color = colors.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp))
            }
            Spacer(Modifier.height(6.dp))
            student.percent?.let { ProgressBar(it / 100f, barColor, Modifier.fillMaxWidth(), 5.dp) }
            if (student.riskReasons.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    student.riskReasons.forEach { reason ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Filled.Info,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(reason, color = colors.label, fontSize = 12.5.sp, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
            if (updatedText != null) {
                Spacer(Modifier.height(4.dp))
                Text("Обновлено: $updatedText", color = colors.muted, fontSize = 11.sp)
            }
        }
    }
}
