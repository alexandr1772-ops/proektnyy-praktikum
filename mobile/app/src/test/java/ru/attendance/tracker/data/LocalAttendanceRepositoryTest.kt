package ru.attendance.tracker.data

import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalAttendanceRepositoryTest {
    private val today = LocalDate.of(2026, 11, 23)
    private val initial = DemoData.initialJournal(today)
    private val repo = LocalAttendanceRepository(initial)
    private val admin = Account("admin", Role.Admin, fullName = "Администратор")
    private val teacher = Account("teacher", Role.Teacher, setOf(1), fullName = "Преподаватель ИС-21")
    private val starosta = Account("starosta", Role.Starosta, setOf(1), fullName = "Староста ИС-21")
    private val student = Account("student", Role.Student, studentId = 1, fullName = "Иванов Иван Иванович")

    @Test
    fun createsGroupStudentsSubjectAndLessonThenMarksAndCorrectsTwoStudents() = runBlocking {
        repo.change(admin, Change.SaveGroup(Group(name = "ИС-23")))
        val groupId = repo.load(admin).groups.last().id
        repo.change(admin, Change.SaveStudent(StudentRecord(fullName = "Первый Студент", groupId = groupId)))
        repo.change(admin, Change.SaveStudent(StudentRecord(fullName = "Второй Студент", groupId = groupId)))
        repo.change(admin, Change.SaveSubject(SubjectRecord(name = "Физика")))
        val draft = repo.load(admin)
        val subjectId = draft.subjects.last().id
        repo.change(admin, Change.SaveLesson(LessonRecord(
            subjectId = subjectId, groupId = groupId, date = today, start = "08:30", end = "10:00", pair = 1,
        )))
        val lessonId = repo.load(admin).lessons.last().id
        val (first, second) = draft.students.filter { it.groupId == groupId }.map { it.id }
        repo.change(admin, Change.SaveMarks(lessonId, listOf(
            Mark(first, AttendanceStatus.Present),
            Mark(second, AttendanceStatus.Present),
        ), bulk = true))
        assertEquals(100, attendancePercent(repo.load(admin).groupEntries(groupId)))
        repo.change(admin, Change.SaveMarks(lessonId, listOf(Mark(first, AttendanceStatus.Absent, "Пропуск")), bulk = false))
        repo.change(admin, Change.SaveMarks(lessonId, listOf(Mark(second, AttendanceStatus.Late, "10 минут")), bulk = false))
        val final = repo.load(admin)
        assertEquals(50, attendancePercent(final.groupEntries(groupId)))
        assertEquals(listOf(0, 100), final.studentCards(groupId).map { it.percent })
        assertEquals("10 минут", final.marks(lessonId).last().note)
    }

    @Test
    fun rejectsDuplicateStudentInBatchWithoutPartialSave() = runBlocking {
        val mark = Mark(1, AttendanceStatus.Present)
        assertRejected("Дублирующаяся отметка студента") {
            repo.change(admin, Change.SaveMarks(2, listOf(mark, mark), bulk = true))
        }
        assertTrue(repo.load(admin).marks(2).isEmpty())
    }

    @Test
    fun rejectsRepeatBulkSaveAndPreservesOriginalEntries() = runBlocking {
        val present = initial.students.filter { it.groupId == 1 }.map { Mark(it.id, AttendanceStatus.Present) }
        repo.change(teacher, Change.SaveMarks(2, present, bulk = true))
        assertRejected("В журнале уже есть отметки. Используйте точечное редактирование") {
            repo.change(teacher, Change.SaveMarks(2, present.map { it.copy(status = AttendanceStatus.Absent) }, bulk = true))
        }
        assertEquals(present.map { it.studentId to it.status }, repo.load(admin).marks(2).map { it.studentId to it.status })
    }

    @Test
    fun rejectsIncompleteBulkOrForeignStudent() = runBlocking {
        assertRejected("Для массовой отметки заполните всю группу") {
            repo.change(teacher, Change.SaveMarks(2, listOf(Mark(1, AttendanceStatus.Present)), bulk = true))
        }
        assertRejected("Выберите студентов этой группы") {
            repo.change(teacher, Change.SaveMarks(2, listOf(Mark(5, AttendanceStatus.Present)), bulk = false))
        }
        assertTrue(repo.load(admin).marks(2).isEmpty())
    }

    @Test
    fun protectsLessonWithMarksAndAllowsDeletingUnmarkedLesson() = runBlocking {
        assertRejected("Занятие с отметками нельзя удалить") {
            repo.change(admin, Change.Delete(Entity.Lessons, 1))
        }
        repo.change(admin, Change.Delete(Entity.Lessons, 2))
        assertEquals(listOf(1, 3, 4), repo.load(admin).lessons.map { it.id })
    }

    @Test
    fun supportsEditingRecordsAndDeletingUnusedRecords() = runBlocking {
        repo.change(admin, Change.SaveGroup(Group(2, "ИС-24")))
        repo.change(admin, Change.SaveStudent(StudentRecord(6, "Белов Роман", 2)))
        repo.change(admin, Change.SaveSubject(SubjectRecord(3, "Алгебра")))
        val lesson = initial.lessons.first { it.id == 3 }
        repo.change(admin, Change.SaveLesson(lesson.copy(pair = 5)))
        val data = repo.load(admin)
        assertEquals("ИС-24", data.groups.find { it.id == 2 }?.name)
        assertEquals("Белов Роман", data.students.find { it.id == 6 }?.fullName)
        assertEquals("Алгебра", data.subjects.find { it.id == 3 }?.name)
        assertEquals(5, data.lessons.find { it.id == 3 }?.pair)
        repo.change(admin, Change.Delete(Entity.Lessons, 3))
        repo.change(admin, Change.Delete(Entity.Students, 5))
        repo.change(admin, Change.Delete(Entity.Students, 6))
        repo.change(admin, Change.Delete(Entity.Subjects, 3))
        repo.change(admin, Change.Delete(Entity.Groups, 2))
        assertFalse(repo.load(admin).groups.any { it.id == 2 })
    }

    @Test
    fun filtersRolesAndRejectsForeignGroupRequests() = runBlocking {
        assertEquals(admin, repo.login("admin", "1234"))
        assertEquals(listOf(1), repo.load(teacher).groups.map { it.id })
        assertEquals(listOf(1), repo.load(starosta).groups.map { it.id })
        val studentJournal = repo.load(student)
        assertEquals(listOf(1), studentJournal.students.map { it.id })
        assertTrue(studentJournal.entries.all { it.mark.studentId == 1 })
        assertTrue(studentJournal.predictions.all { it.studentId == 1 })
        assertTrue(studentJournal.weeklySummaries.isEmpty())
        assertRejected("Нет доступа к этой группе") { repo.export(teacher, 2) }
        assertRejected("Нет доступа к этой группе") { repo.export(student, 1) }
        assertRejected("Недостаточно прав") { repo.change(student, Change.Delete(Entity.Lessons, 1)) }
        assertRejected("Неверный логин или пароль") { repo.login("teacher", "wrong") }
    }

    @Test
    fun importsQuotedAndUnicodeNamesAndSkipsDuplicates() = runBlocking {
        val input = "\uFEFFФИО;extra\r\n\"Орлов, Пётр\";ok\r\nИванов Иван Иванович;old\r\n\"Орлов, Пётр\";duplicate\r\n"
        assertEquals("Импортировано: 1. Пропущено дублей: 2", repo.change(admin, Change.ImportStudents(1, input)))
        assertEquals("Орлов, Пётр", repo.load(admin).students.last().fullName)
    }

    @Test
    fun rejectsMalformedImportWithoutPartialSave() = runBlocking {
        assertRejected("В CSV есть незакрытые кавычки") {
            repo.change(admin, Change.ImportStudents(1, "full_name\nНовый Студент\n\"незакрыто"))
        }
        assertEquals(initial.students, repo.load(admin).students)
    }

    @Test
    fun exportsOnlySelectedGroupEscapesNotesAndNeutralizesSpreadsheetFormulas() = runBlocking {
        repo.change(
            admin,
            Change.SaveMarks(3, listOf(Mark(5, AttendanceStatus.Present, "=1+1, \"цитата\"")), bulk = false),
        )
        val csv = repo.export(admin, 2)
        assertTrue(csv.startsWith("\uFEFFgroup,date,subject,student,status,note"))
        assertTrue(csv.contains("\"ИС-22\""))
        assertTrue(csv.contains("\"'=1+1, \"\"цитата\"\"\""))
        assertFalse(csv.contains("ИС-21"))
    }

    @Test
    fun includesExcusedInDenominatorAndCountsLateAsPresentMatchingBackend() {
        val marks = listOf(AttendanceStatus.Present, AttendanceStatus.Late, AttendanceStatus.Absent, AttendanceStatus.Excused)
            .mapIndexed { index, status -> JournalEntry(1, Mark(index + 1, status)) }
        assertEquals(50, attendancePercent(marks))
        assertEquals(0, attendancePercent(marks.takeLast(1)))
        assertNull(attendancePercent(emptyList()))
    }

    @Test
    fun retainsLastStateWhenPersistenceFails() = runBlocking {
        val broken = LocalAttendanceRepository(initial) { throw JournalException("Ошибка записи") }
        assertRejected("Ошибка записи") { broken.change(admin, Change.SaveGroup(Group(name = "Новая группа"))) }
        assertEquals(initial.groups, broken.load(admin).groups)
    }

    @Test
    fun reportsDemoRiskWithScoreReasonsWeeklySummaryAndStudentNotifications() = runBlocking {
        val liveRepo = LocalAttendanceRepository(DemoData.initialJournal(LocalDate.now()))
        val adminJournal = liveRepo.load(admin)
        val prediction = adminJournal.predictions.single { it.studentId == 3 }
        assertEquals(Risk.High, prediction.risk)
        assertNotNull(prediction.score)
        assertTrue(prediction.score!! in 0.0..1.0)
        assertTrue(prediction.displayReasons.any { "Максимальный ряд пропусков: 2" in it })
        assertNotNull(adminJournal.weeklySummaries[1])

        // Ставим пропуск студенту 1 на сегодняшнем занятии 2 и проверяем появление уведомления
        liveRepo.change(teacher, Change.SaveMarks(2, listOf(Mark(1, AttendanceStatus.Absent, "Пропуск на демо")), bulk = false))
        val studentJournal = liveRepo.load(student)
        assertEquals(1, studentJournal.notifications.size)
        assertEquals(2, studentJournal.notifications.single().lessonId)
        assertEquals("Пропуск на демо", studentJournal.notifications.single().note)
        assertTrue(studentJournal.studentHistory(1).any { it.status == AttendanceStatus.Absent })
        assertTrue(adminJournal.weekLessons(1, LocalDate.now()).isNotEmpty())
    }

    private suspend fun assertRejected(expected: String, action: suspend () -> Unit) {
        try {
            action()
            throw AssertionError("Expected JournalException: $expected")
        } catch (error: JournalException) {
            assertEquals(expected, error.message)
        }
    }
}
