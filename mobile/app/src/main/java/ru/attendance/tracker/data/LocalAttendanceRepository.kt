package ru.attendance.tracker.data

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.roundToInt

internal class LocalAttendanceRepository(
    initial: Journal = DemoData.initialJournal(),
    private val save: (Journal) -> Unit = {},
) : AttendanceRepository {
    override val label = "Демо-режим"
    override val isDemo = true
    private var journal = initial

    override suspend fun login(login: String, password: String): Account =
        DemoData.accounts.find { it.login.equals(login, ignoreCase = true) && password == DemoData.password }
            ?: throw JournalException("Неверный логин или пароль")

    override suspend fun load(account: Account): Journal = synchronized(this) {
        val visible = journal.visibleTo(account)
        val predictions = demoPredictions(visible)
        val today = LocalDate.now()
        val notifications = if (account.role == Role.Student) demoNotifications(visible, today) else emptyList()
        val summaries = if (account.role.isStaff) {
            visible.groups.mapNotNull { group ->
                visible.buildWeeklySummary(group.id, today)?.let { group.id to it }
            }.toMap()
        } else emptyMap()
        visible.copy(
            predictions = predictions,
            notifications = notifications,
            weeklySummaries = summaries,
        )
    }

    override suspend fun recalculateRisk(account: Account, groupId: Int): List<Prediction> = synchronized(this) {
        checkJournal(canRead(account, groupId), "Нет доступа к этой группе")
        val visible = journal.visibleTo(account)
        val studentIds = visible.students.filter { it.groupId == groupId }.map { it.id }.toSet()
        demoPredictions(visible).filter { it.studentId in studentIds }
    }

    override suspend fun weeklySummary(account: Account, groupId: Int, weekStart: LocalDate): WeeklySummary? = synchronized(this) {
        requireGroupAccess(account, groupId)
        journal.visibleTo(account).buildWeeklySummary(groupId, weekStart)
    }

    override suspend fun export(account: Account, groupId: Int): String = synchronized(this) {
        requireGroupAccess(account, groupId)
        AttendanceCsv.groupReport(journal, journal.groups.first { it.id == groupId })
    }

    override suspend fun change(account: Account, change: Change): String = synchronized(this) {
        checkJournal(account.role.isStaff, "Недостаточно прав")
        val (updated, message) = when (change) {
            is Change.SaveGroup -> saveGroup(account, change.value)
            is Change.SaveStudent -> saveStudent(account, change.value)
            is Change.SaveSubject -> saveSubject(account, change.value)
            is Change.SaveLesson -> saveLesson(account, change.value)
            is Change.Delete -> delete(account, change.entity, change.id)
            is Change.SaveMarks -> saveMarks(account, change)
            is Change.ImportStudents -> importStudents(account, change)
        }
        save(updated)
        journal = updated
        message
    }

    private fun canRead(account: Account, groupId: Int): Boolean = when (account.role) {
        Role.Admin -> true
        Role.Teacher, Role.Starosta -> groupId in account.groupIds
        Role.Student -> journal.students.any { it.id == account.studentId && it.groupId == groupId }
    }

    private fun requireGroupAccess(account: Account, groupId: Int) {
        checkJournal(account.role.isStaff && canRead(account, groupId), "Нет доступа к этой группе")
        checkJournal(journal.groups.any { it.id == groupId }, "Группа не найдена")
    }

    private fun requireAdmin(account: Account) {
        checkJournal(account.role == Role.Admin, "Это действие доступно администратору")
    }

    private fun saveGroup(account: Account, input: Group): Pair<Journal, String> {
        requireAdmin(account)
        val name = input.name.trim()
        checkJournal(name.isNotEmpty(), "Введите название группы")
        checkJournal(input.id == 0 || journal.groups.any { it.id == input.id }, "Группа не найдена")
        checkJournal(journal.groups.none { it.id != input.id && it.name.equals(name, true) }, "Такая группа уже есть")
        val value = Group(newId(input.id), name)
        return journal.copy(groups = journal.groups.replaceOrAdd(value) { it.id == value.id }, nextId = nextId(input.id)) to "Группа сохранена"
    }

    private fun saveStudent(account: Account, input: StudentRecord): Pair<Journal, String> {
        val existing = journal.students.find { it.id == input.id }
        checkJournal(input.id == 0 || existing != null, "Студент не найден")
        requireGroupAccess(account, input.groupId)
        if (existing != null) {
            requireGroupAccess(account, existing.groupId)
            checkJournal(existing.groupId == input.groupId || journal.entries.none { it.mark.studentId == input.id },
                "Перевод студента с отметками недоступен")
        }
        val name = normalizedName(input.fullName)
        checkJournal(name.isNotEmpty(), "Введите ФИО")
        checkJournal(journal.students.none {
            it.id != input.id && it.groupId == input.groupId && it.fullName.equals(name, true)
        }, "Студент с таким ФИО уже есть в группе")
        val value = input.copy(id = newId(input.id), fullName = name)
        return journal.copy(students = journal.students.replaceOrAdd(value) { it.id == value.id }, nextId = nextId(input.id)) to "Студент сохранён"
    }

    private fun saveSubject(account: Account, input: SubjectRecord): Pair<Journal, String> {
        requireAdmin(account)
        val name = input.name.trim()
        checkJournal(name.isNotEmpty(), "Введите название предмета")
        checkJournal(input.id == 0 || journal.subjects.any { it.id == input.id }, "Предмет не найден")
        checkJournal(journal.subjects.none { it.id != input.id && it.name.equals(name, true) }, "Такой предмет уже есть")
        val value = input.copy(id = newId(input.id), name = name)
        return journal.copy(subjects = journal.subjects.replaceOrAdd(value) { it.id == value.id }, nextId = nextId(input.id)) to "Предмет сохранён"
    }

    private fun saveLesson(account: Account, input: LessonRecord): Pair<Journal, String> {
        val existing = journal.lessons.find { it.id == input.id }
        checkJournal(input.id == 0 || existing != null, "Занятие не найдено")
        requireGroupAccess(account, input.groupId)
        if (existing != null) {
            requireGroupAccess(account, existing.groupId)
            checkJournal(existing.groupId == input.groupId || journal.marks(input.id).isEmpty(), "У занятия с отметками нельзя изменить группу")
        }
        checkJournal(journal.subjects.any { it.id == input.subjectId }, "Выберите предмет")
        val start = parseTime(input.start)
        val end = parseTime(input.end)
        checkJournal(end > start, "Время окончания должно быть позже начала")
        checkJournal(input.pair > 0, "Введите положительный номер пары")
        val value = input.copy(id = newId(input.id), start = start.toString(), end = end.toString())
        return journal.copy(lessons = journal.lessons.replaceOrAdd(value) { it.id == value.id }, nextId = nextId(input.id)) to "Занятие сохранено"
    }

    private fun delete(account: Account, entity: Entity, id: Int): Pair<Journal, String> {
        val result = when (entity) {
            Entity.Groups -> {
                requireAdmin(account)
                requireGroupAccess(account, id)
                checkJournal(journal.students.none { it.groupId == id } && journal.lessons.none { it.groupId == id },
                    "В группе ещё есть студенты или занятия")
                journal.copy(groups = journal.groups.filterNot { it.id == id })
            }
            Entity.Students -> {
                val student = journal.students.find { it.id == id } ?: throw JournalException("Студент не найден")
                requireGroupAccess(account, student.groupId)
                checkJournal(journal.entries.none { it.mark.studentId == id }, "У студента есть отметки")
                journal.copy(students = journal.students.filterNot { it.id == id })
            }
            Entity.Subjects -> {
                requireAdmin(account)
                checkJournal(journal.subjects.any { it.id == id }, "Предмет не найден")
                checkJournal(journal.lessons.none { it.subjectId == id }, "По этому предмету есть занятия")
                journal.copy(subjects = journal.subjects.filterNot { it.id == id })
            }
            Entity.Lessons -> {
                val lesson = journal.lessons.find { it.id == id } ?: throw JournalException("Занятие не найдено")
                requireGroupAccess(account, lesson.groupId)
                checkJournal(journal.marks(id).isEmpty(), "Занятие с отметками нельзя удалить")
                journal.copy(lessons = journal.lessons.filterNot { it.id == id })
            }
        }
        return result to "Удалено"
    }

    private fun saveMarks(account: Account, change: Change.SaveMarks): Pair<Journal, String> {
        val lesson = journal.lessons.find { it.id == change.lessonId } ?: throw JournalException("Занятие не найдено")
        requireGroupAccess(account, lesson.groupId)
        val groupStudents = journal.students.filter { it.groupId == lesson.groupId }.map { it.id }.toSet()
        val ids = change.marks.map { it.studentId }.toSet()
        checkJournal(ids.size == change.marks.size, "Дублирующаяся отметка студента")
        checkJournal(ids.isNotEmpty() && groupStudents.containsAll(ids), "Выберите студентов этой группы")
        val existingByStudent = journal.marks(lesson.id).associateBy { it.studentId }
        if (change.bulk) {
            checkJournal(existingByStudent.isEmpty(), "В журнале уже есть отметки. Используйте точечное редактирование")
            checkJournal(ids == groupStudents, "Для массовой отметки заполните всю группу")
        }
        var nextId = journal.nextId
        val remaining = journal.entries.filterNot { it.lessonId == lesson.id && it.mark.studentId in ids }
        val updated = change.marks.map { mark ->
            val markId = existingByStudent[mark.studentId]?.id?.takeIf { it > 0 } ?: mark.id.takeIf { it > 0 } ?: nextId++
            JournalEntry(lesson.id, mark.copy(id = markId, note = mark.note.trim()))
        }
        return journal.copy(entries = remaining + updated, nextId = nextId) to "Отметки сохранены"
    }

    private fun importStudents(account: Account, change: Change.ImportStudents): Pair<Journal, String> {
        requireGroupAccess(account, change.groupId)
        val names = AttendanceCsv.studentNames(change.csv).map(::normalizedName)
        val existing = journal.students.filter { it.groupId == change.groupId }.map { it.fullName.lowercase() }.toMutableSet()
        val fresh = names.filter { existing.add(it.lowercase()) }
        val students = fresh.mapIndexed { index, name -> StudentRecord(journal.nextId + index, name, change.groupId) }
        return journal.copy(students = journal.students + students, nextId = journal.nextId + students.size) to
            "Импортировано: ${students.size}. Пропущено дублей: ${names.size - students.size}"
    }

    private fun newId(id: Int) = if (id == 0) journal.nextId else id
    private fun nextId(id: Int) = if (id == 0) journal.nextId + 1 else journal.nextId
}

private fun normalizedName(name: String) = name.trim().replace(Regex("\\s+"), " ")

private fun parseTime(value: String): LocalTime {
    val text = value.trim()
    checkJournal(text.matches(Regex("[0-9]{2}:[0-9]{2}")), "Введите время в формате ЧЧ:ММ")
    return runCatching { LocalTime.parse(text) }.getOrElse { throw JournalException("Введите корректное время") }
}

private fun demoNotifications(data: Journal, today: LocalDate): List<AbsenceNotification> {
    val start = today.minusWeeks(8)
    val lessonById = data.lessons.associateBy { it.id }
    val subjectById = data.subjects.associateBy { it.id }
    return data.entries
        .filter { it.mark.status == AttendanceStatus.Absent }
        .mapNotNull { entry ->
            val lesson = lessonById[entry.lessonId] ?: return@mapNotNull null
            if (lesson.date.isBefore(start) || lesson.date.isAfter(today)) return@mapNotNull null
            AbsenceNotification(
                attendanceId = entry.mark.id,
                lessonId = lesson.id,
                lessonDate = lesson.date,
                pairNumber = lesson.pair,
                subjectName = subjectById[lesson.subjectId]?.name ?: "Предмет #${lesson.subjectId}",
                note = entry.mark.note,
            )
        }
        .sortedWith(compareByDescending<AbsenceNotification> { it.lessonDate }.thenByDescending { it.pairNumber }.thenByDescending { it.attendanceId })
}

private fun demoPredictions(data: Journal): List<Prediction> {
    val lessonById = data.lessons.associateBy { it.id }
    val timestamp = Instant.now().toString()
    return data.entries.groupBy { it.mark.studentId }.mapNotNull { (id, entries) ->
        val ordered = entries.sortedWith(
            compareBy<JournalEntry> { lessonById[it.lessonId]?.date ?: LocalDate.MIN }
                .thenBy { lessonById[it.lessonId]?.pair ?: 0 }
                .thenBy { it.lessonId },
        )
        if (ordered.isEmpty()) return@mapNotNull null
        var longestRun = 0
        var currentRun = 0
        for (entry in ordered) {
            if (entry.mark.status == AttendanceStatus.Absent) {
                currentRun++
                if (currentRun > longestRun) longestRun = currentRun
            } else {
                currentRun = 0
            }
        }
        val absences = ordered.count { it.mark.status == AttendanceStatus.Absent }
        val late = ordered.count { it.mark.status == AttendanceStatus.Late }
        val percent = attendancePercent(ordered) ?: 0
        val rawScore = ((100 - percent) / 100.0 * 0.65 + (longestRun.coerceAtMost(4) / 4.0) * 0.25 + (late.coerceAtMost(4) / 4.0) * 0.10)
            .coerceIn(0.02, 0.98)
        val score = (rawScore * 10000.0).roundToInt() / 10000.0
        val risk = when {
            longestRun >= 2 || score >= 0.5 -> Risk.High
            score >= 0.3 || late >= 2 -> Risk.Medium
            else -> Risk.Low
        }
        val reasons = buildList {
            if (longestRun > 0) add("Максимальный ряд пропусков: $longestRun")
            add("Посещаемость: $percent%")
            if (late > 0 && size < 2) add("Опоздания: $late")
        }.take(2)
        Prediction(
            studentId = id,
            risk = risk,
            note = reasons.firstOrNull(),
            score = score,
            reasons = reasons,
            absences = absences,
            attendancePercent = percent.toDouble(),
            calculatedAt = timestamp,
            stale = false,
        )
    }
}

private fun <T> List<T>.replaceOrAdd(value: T, matches: (T) -> Boolean): List<T> {
    val existing = indexOfFirst(matches)
    return if (existing < 0) this + value else toMutableList().apply { this[existing] = value }
}
