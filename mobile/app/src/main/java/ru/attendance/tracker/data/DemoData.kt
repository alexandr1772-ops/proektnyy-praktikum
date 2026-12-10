package ru.attendance.tracker.data

import androidx.compose.runtime.Immutable
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class AttendanceStatus(val label: String, val shortCode: String) {
    Present("Присутствует", "П"),
    Absent("Отсутствует", "Н"),
    Late("Опоздал", "О"),
    Excused("Уважительная", "У"),
}

enum class Risk { High, Medium, Low }
enum class SubjectKind { Database, Programming, Math, Other }

@Immutable
data class Student(
    val id: Int,
    val fullName: String,
    val percent: Int?,
    val risk: Risk? = null,
    val riskNote: String? = null,
    val riskScore: Double? = null,
    val riskReasons: List<String> = listOfNotNull(riskNote),
    val riskCalculatedAt: String? = null,
    val riskStale: Boolean = false,
    val absences: Int = 0,
) {
    private val nameParts get() = fullName.split(Regex("\\s+"))
    val initials: String get() = nameParts.take(2).joinToString("") { it.take(1) }
    val shortName: String get() = (nameParts.take(1) + nameParts.drop(1).map { it.take(1) + "." }).joinToString(" ")
}

@Immutable
data class Subject(val name: String, val kind: SubjectKind, val percent: Int?)
@Immutable
data class Lesson(
    val id: Int,
    val subject: Subject,
    val group: String,
    val start: String,
    val end: String,
    val pair: Int,
    val date: LocalDate,
)

fun dateText(date: LocalDate): String =
    date.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.forLanguageTag("ru")))

fun shortDateText(date: LocalDate): String =
    date.format(DateTimeFormatter.ofPattern("dd.MM", Locale.forLanguageTag("ru")))

internal object DemoData {
    const val password = "1234"
    val accounts = listOf(
        Account("admin", Role.Admin, fullName = "Администратор"),
        Account("teacher", Role.Teacher, setOf(1), fullName = "Преподаватель ИС-21"),
        Account("starosta", Role.Starosta, setOf(1), fullName = "Староста ИС-21"),
        Account("student", Role.Student, studentId = 1, fullName = "Иванов Иван Иванович"),
    )

    fun initialJournal(today: LocalDate = LocalDate.now()): Journal {
        val groups = listOf(Group(1, "ИС-21"), Group(2, "ИС-22"))
        val students = listOf(
            StudentRecord(1, "Иванов Иван Иванович", 1),
            StudentRecord(2, "Петров Пётр Сергеевич", 1),
            StudentRecord(3, "Смирнова Анна Олеговна", 1),
            StudentRecord(4, "Кузнецова Мария Андреевна", 1),
            StudentRecord(5, "Соколова Дарья Игоревна", 2),
            StudentRecord(6, "Белов Александр Сергеевич", 2),
        )
        val subjects = listOf(
            SubjectRecord(1, "Базы данных", SubjectKind.Database),
            SubjectRecord(2, "Программирование", SubjectKind.Programming),
            SubjectRecord(3, "Математика", SubjectKind.Math),
        )
        val lessons = listOf(
            LessonRecord(1, 1, 1, today.minusDays(1), "08:30", "10:00", 1),
            LessonRecord(2, 2, 1, today, "10:10", "11:40", 2),
            LessonRecord(3, 3, 2, today, "12:10", "13:40", 3),
            LessonRecord(4, 2, 1, today.minusWeeks(1), "10:10", "11:40", 2),
        )
        val history = listOf(
            JournalEntry(1, Mark(1, AttendanceStatus.Present, id = 1)),
            JournalEntry(1, Mark(2, AttendanceStatus.Late, "На 10 минут", id = 2)),
            JournalEntry(1, Mark(3, AttendanceStatus.Absent, "Без причины", id = 3)),
            JournalEntry(1, Mark(4, AttendanceStatus.Excused, id = 4)),
            JournalEntry(4, Mark(1, AttendanceStatus.Present, id = 5)),
            JournalEntry(4, Mark(2, AttendanceStatus.Present, id = 6)),
            JournalEntry(4, Mark(3, AttendanceStatus.Absent, id = 7)),
        )
        return Journal(groups, students, subjects, lessons, history)
    }
}
