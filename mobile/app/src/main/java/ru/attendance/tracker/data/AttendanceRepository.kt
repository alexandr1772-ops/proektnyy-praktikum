package ru.attendance.tracker.data

import androidx.compose.runtime.Immutable
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlin.math.roundToInt

enum class Role(val label: String) {
    Admin("Администратор"),
    Teacher("Преподаватель"),
    Starosta("Староста"),
    Student("Студент"),
    ;

    val isStaff: Boolean get() = this != Student
}

@Immutable
data class Account(
    val login: String,
    val role: Role,
    val groupIds: Set<Int> = emptySet(),
    val studentId: Int? = null,
    val token: String? = null,
    val id: Int = 0,
    val fullName: String = "",
)

@Immutable
data class Group(val id: Int = 0, val name: String)
@Immutable
data class StudentRecord(val id: Int = 0, val fullName: String, val groupId: Int)
@Immutable
data class SubjectRecord(val id: Int = 0, val name: String, val kind: SubjectKind = inferSubjectKind(name))
@Immutable
data class LessonRecord(
    val id: Int = 0,
    val subjectId: Int,
    val groupId: Int,
    val date: LocalDate,
    val start: String,
    val end: String,
    val pair: Int,
)

@Immutable
data class Mark(
    val studentId: Int,
    val status: AttendanceStatus,
    val note: String = "",
    val id: Int = 0,
)

@Immutable
data class JournalEntry(val lessonId: Int, val mark: Mark)

@Immutable
data class Prediction(
    val studentId: Int,
    val risk: Risk,
    val note: String? = null,
    val score: Double? = null,
    val reasons: List<String> = listOfNotNull(note),
    val absences: Int? = null,
    val attendancePercent: Double? = null,
    val calculatedAt: String? = null,
    val stale: Boolean = false,
) {
    val displayReasons: List<String>
        get() = reasons.ifEmpty { listOfNotNull(note) }
}

@Immutable
data class AbsenceNotification(
    val attendanceId: Int,
    val lessonId: Int,
    val lessonDate: LocalDate,
    val pairNumber: Int,
    val subjectName: String,
    val note: String = "",
)

@Immutable
data class WeeklySummary(
    val groupId: Int,
    val weekStart: LocalDate,
    val total: Int,
    val present: Int,
    val absent: Int,
    val late: Int,
    val excused: Int,
    val attendancePercent: Double,
    val summary: String,
)

@Immutable
data class StudentMarkDetail(
    val attendanceId: Int,
    val lessonId: Int,
    val date: LocalDate,
    val pair: Int,
    val start: String,
    val end: String,
    val subjectName: String,
    val subjectKind: SubjectKind,
    val status: AttendanceStatus,
    val note: String,
)

enum class Entity(val label: String, val path: String) {
    Groups("Группы", "groups"), Students("Студенты", "students"),
    Subjects("Предметы", "subjects"), Lessons("Занятия", "lessons"),
}

sealed interface Change {
    data class SaveGroup(val value: Group) : Change
    data class SaveStudent(val value: StudentRecord) : Change
    data class SaveSubject(val value: SubjectRecord) : Change
    data class SaveLesson(val value: LessonRecord) : Change
    data class Delete(val entity: Entity, val id: Int) : Change
    data class SaveMarks(val lessonId: Int, val marks: List<Mark>, val bulk: Boolean) : Change
    data class ImportStudents(val groupId: Int, val csv: String) : Change
}

@Immutable
data class Journal(
    val groups: List<Group> = emptyList(),
    val students: List<StudentRecord> = emptyList(),
    val subjects: List<SubjectRecord> = emptyList(),
    val lessons: List<LessonRecord> = emptyList(),
    val entries: List<JournalEntry> = emptyList(),
    val predictions: List<Prediction> = emptyList(),
    val notifications: List<AbsenceNotification> = emptyList(),
    val weeklySummaries: Map<Int, WeeklySummary> = emptyMap(),
    val nextId: Int = 100,
) {
    fun visibleTo(account: Account): Journal {
        if (account.role == Role.Admin) return copy(notifications = emptyList())
        val personal = account.role == Role.Student
        val effectiveStudentId = if (personal) {
            account.studentId ?: students.singleOrNull()?.id
        } else null
        val personalGroup = if (personal) {
            students.find { it.id == effectiveStudentId }?.groupId ?: groups.singleOrNull()?.id
        } else null
        val allowedGroups = groups.filter {
            if (personal) it.id == personalGroup
            else account.groupIds.isEmpty() || it.id in account.groupIds
        }
        val groupIds = allowedGroups.map { it.id }.toSet()
        val allowedLessons = lessons.filter { it.groupId in groupIds }
        val lessonIds = allowedLessons.map { it.id }.toSet()
        val allowedStudents = students.filter {
            it.groupId in groupIds && (!personal || it.id == effectiveStudentId)
        }
        val studentIds = allowedStudents.map { it.id }.toSet()
        val allowedEntries = entries.filter { it.lessonId in lessonIds && it.mark.studentId in studentIds }
        val allowedSubjects = if (personal) {
            val ids = allowedLessons.map { it.subjectId }.toSet()
            subjects.filter { it.id in ids }
        } else subjects
        return copy(
            groups = allowedGroups,
            students = allowedStudents,
            subjects = allowedSubjects,
            lessons = allowedLessons,
            entries = allowedEntries,
            predictions = predictions.filter { it.studentId in studentIds },
            notifications = if (personal) notifications else emptyList(),
            weeklySummaries = if (personal) emptyMap() else weeklySummaries.filterKeys { it in groupIds },
        )
    }

    fun marks(lessonId: Int): List<Mark> = entries.filter { it.lessonId == lessonId }.map { it.mark }

    fun lessonCards(groupId: Int): List<Lesson> = lessons.filter { it.groupId == groupId }
        .sortedWith(compareByDescending<LessonRecord> { it.date }.thenBy { it.pair }.thenBy { it.start })
        .mapNotNull { lesson ->
            val subject = subjects.find { it.id == lesson.subjectId } ?: return@mapNotNull null
            val group = groups.find { it.id == lesson.groupId } ?: return@mapNotNull null
            Lesson(lesson.id, Subject(subject.name, subject.kind, null), group.name, lesson.start, lesson.end, lesson.pair, lesson.date)
        }

    fun weekLessons(groupId: Int, weekStart: LocalDate): List<Lesson> {
        val monday = weekStart.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val sunday = monday.plusDays(6)
        return lessons.filter { it.groupId == groupId && !it.date.isBefore(monday) && !it.date.isAfter(sunday) }
            .sortedWith(compareBy<LessonRecord> { it.date }.thenBy { it.pair }.thenBy { it.start })
            .mapNotNull { lesson ->
                val subject = subjects.find { it.id == lesson.subjectId } ?: return@mapNotNull null
                val group = groups.find { it.id == lesson.groupId } ?: return@mapNotNull null
                Lesson(lesson.id, Subject(subject.name, subject.kind, null), group.name, lesson.start, lesson.end, lesson.pair, lesson.date)
            }
    }

    fun groupEntries(groupId: Int, start: LocalDate? = null, end: LocalDate? = null): List<JournalEntry> {
        val ids = lessons.filter { lesson ->
            lesson.groupId == groupId && (start == null || lesson.date >= start) && (end == null || lesson.date <= end)
        }.map { it.id }.toSet()
        return entries.filter { it.lessonId in ids }
    }

    fun studentCards(groupId: Int, marks: List<JournalEntry> = groupEntries(groupId)): List<Student> {
        val byStudent = marks.groupBy { it.mark.studentId }
        val riskByStudent = predictions.associateBy { it.studentId }
        return students.filter { it.groupId == groupId || it.id in byStudent }.map { student ->
            val studentMarks = byStudent[student.id].orEmpty()
            val risk = riskByStudent[student.id]
            Student(
                id = student.id,
                fullName = student.fullName,
                percent = attendancePercent(studentMarks),
                risk = risk?.risk,
                riskNote = risk?.displayReasons?.firstOrNull(),
                riskScore = risk?.score,
                riskReasons = risk?.displayReasons.orEmpty(),
                riskCalculatedAt = risk?.calculatedAt,
                riskStale = risk?.stale == true,
                absences = risk?.absences ?: studentMarks.count { it.mark.status == AttendanceStatus.Absent },
            )
        }
    }

    fun studentHistory(studentId: Int): List<StudentMarkDetail> {
        val lessonById = lessons.associateBy { it.id }
        val subjectById = subjects.associateBy { it.id }
        return entries
            .filter { it.mark.studentId == studentId }
            .mapNotNull { entry ->
                val lesson = lessonById[entry.lessonId] ?: return@mapNotNull null
                val subject = subjectById[lesson.subjectId]
                StudentMarkDetail(
                    attendanceId = entry.mark.id,
                    lessonId = lesson.id,
                    date = lesson.date,
                    pair = lesson.pair,
                    start = lesson.start,
                    end = lesson.end,
                    subjectName = subject?.name ?: "Предмет #${lesson.subjectId}",
                    subjectKind = subject?.kind ?: SubjectKind.Other,
                    status = entry.mark.status,
                    note = entry.mark.note,
                )
            }
            .sortedWith(compareByDescending<StudentMarkDetail> { it.date }.thenByDescending { it.pair }.thenByDescending { it.lessonId })
    }

    fun buildWeeklySummary(groupId: Int, weekStart: LocalDate): WeeklySummary? {
        val group = groups.find { it.id == groupId } ?: return null
        val monday = weekStart.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val sunday = monday.plusDays(6)
        val weekEntries = groupEntries(groupId, monday, sunday)
        val total = weekEntries.size
        val present = weekEntries.count { it.mark.status == AttendanceStatus.Present }
        val absent = weekEntries.count { it.mark.status == AttendanceStatus.Absent }
        val late = weekEntries.count { it.mark.status == AttendanceStatus.Late }
        val excused = weekEntries.count { it.mark.status == AttendanceStatus.Excused }
        val percent = if (total == 0) 0.0 else ((present + late) * 10000.0 / total).roundToInt() / 100.0
        val percentStr = if (percent % 1.0 == 0.0) percent.toInt().toString() else percent.toString()
        val text = if (total > 0) {
            "Группа ${group.name}. Посещаемость: $percentStr%. Пропусков: $absent, опозданий: $late. Всего отметок: $total."
        } else {
            "Группа ${group.name}. За неделю отметок нет."
        }
        return WeeklySummary(groupId, monday, total, present, absent, late, excused, percent, text)
    }
}

/**
 * Правило статистики согласовано с бэкендом (reporting.py):
 * Процент = (present + late) / (present + absent + late + excused) * 100.
 */
fun attendancePercent(entries: List<JournalEntry>): Int? {
    if (entries.isEmpty()) return null
    val present = entries.count {
        it.mark.status == AttendanceStatus.Present || it.mark.status == AttendanceStatus.Late
    }
    return (100.0 * present / entries.size).roundToInt()
}

fun inferSubjectKind(name: String): SubjectKind {
    val lower = name.lowercase()
    return when {
        "баз" in lower || "sql" in lower || "данн" in lower -> SubjectKind.Database
        "програм" in lower || "код" in lower || "алгоритм" in lower || "java" in lower || "python" in lower -> SubjectKind.Programming
        "матем" in lower || "алгебр" in lower || "анализ" in lower || "физик" in lower -> SubjectKind.Math
        else -> SubjectKind.Other
    }
}

interface AttendanceRepository {
    val label: String
    val isDemo: Boolean get() = false
    suspend fun login(login: String, password: String): Account
    suspend fun load(account: Account): Journal
    suspend fun change(account: Account, change: Change): String
    suspend fun export(account: Account, groupId: Int): String
    suspend fun recalculateRisk(account: Account, groupId: Int): List<Prediction> =
        load(account).predictions
    suspend fun weeklySummary(account: Account, groupId: Int, weekStart: LocalDate): WeeklySummary? =
        load(account).weeklySummaries[groupId]
}

class JournalException(message: String) : IllegalArgumentException(message)

internal fun checkJournal(condition: Boolean, message: String) {
    if (!condition) throw JournalException(message)
}
