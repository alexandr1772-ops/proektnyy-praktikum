package ru.attendance.tracker.api

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.time.LocalDate
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.attendance.tracker.data.Account
import ru.attendance.tracker.data.AttendanceStatus
import ru.attendance.tracker.data.Change
import ru.attendance.tracker.data.DemoData
import ru.attendance.tracker.data.Group
import ru.attendance.tracker.data.JournalException
import ru.attendance.tracker.data.JournalJson
import ru.attendance.tracker.data.LessonRecord
import ru.attendance.tracker.data.Mark
import ru.attendance.tracker.data.Risk
import ru.attendance.tracker.data.Role

class ApiAttendanceRepositoryTest {
    @Test
    fun loginsAndLoadsStudentJournalNotificationsAndOwnRisk() = runBlocking {
        val today = LocalDate.now().toString()
        withRouter { method, path, _, _ ->
            when ("$method $path") {
                "POST /auth/login" -> Reply(
                    200,
                    """{"id":10,"login":"demo-student","full_name":"Иванов Иван","role":"student","access_token":"tok-1","token_type":"bearer","expires_in":28800}""",
                )
                "GET /groups" -> Reply(200, """[{"id":1,"name":"IS-21"}]""")
                "GET /students" -> Reply(200, """[{"id":1,"full_name":"Иванов Иван","group_id":1,"user_id":10}]""")
                "GET /subjects" -> Reply(200, """[{"id":1,"name":"Программирование"}]""")
                "GET /lessons" -> Reply(
                    200,
                    """[{"id":5,"subject_id":1,"group_id":1,"lesson_date":"$today","pair_number":2,"start_time":"10:45:00","end_time":"12:15:00"}]""",
                )
                "GET /lessons/5/attendance" -> Reply(
                    200,
                    """[{"id":42,"lesson_id":5,"student_id":1,"status":"absent","note":"Пропуск на демо","marked_by":2}]""",
                )
                "GET /risk?group_id=1&student_id=1" -> Reply(
                    200,
                    """[{"student_id":1,"full_name":"Иванов Иван","attendance_percent":58.33,"absences":10,"risk_level":"high","risk_probability":0.577,"score":0.577,"reasons":["Посещаемость: 58%","Максимальный ряд пропусков: 3"],"calculated_at":"2026-12-10T19:00:00Z","stale":false}]""",
                )
                "GET /notifications/absences" -> Reply(
                    200,
                    """[{"attendance_id":42,"lesson_id":5,"lesson_date":"$today","pair_number":2,"subject_name":"Программирование"}]""",
                )
                else -> Reply(404, """{"detail":"Unexpected $method $path"}""")
            }
        }.use { server ->
            val account = server.repository.login("demo-student", "secret")
            assertEquals(Role.Student, account.role)
            assertEquals("Иванов Иван", account.fullName)
            assertEquals(1, account.studentId)
            assertEquals(setOf(1), account.groupIds)

            val journal = server.repository.load(account)
            assertEquals(listOf(1), journal.students.map { it.id })
            assertEquals("10:45", journal.lessons.single().start)
            assertEquals(42, journal.marks(5).single().id)
            assertEquals(1, journal.notifications.size)
            assertEquals("Пропуск на демо", journal.notifications.single().note)
            val prediction = journal.predictions.single()
            assertEquals(Risk.High, prediction.risk)
            assertEquals(0.577, prediction.score!!, 0.0001)
            assertEquals(listOf("Посещаемость: 58%", "Максимальный ряд пропусков: 3"), prediction.displayReasons)
            assertFalse(prediction.stale)
            assertTrue(journal.weeklySummaries.isEmpty())
            assertTrue(server.calls.any { it.authorization == "Bearer tok-1" })
        }
    }

    @Test
    fun fallsBackToCachedRiskWhenModelEndpointFails() = runBlocking {
        var riskFails = false
        val cache = MemoryRiskCacheStore()
        withRouter(cache) { method, path, _, _ ->
            when {
                "$method $path" == "GET /risk?group_id=1" && !riskFails -> Reply(
                    200,
                    """[{"student_id":1,"full_name":"Иванов Иван","attendance_percent":62.5,"absences":9,"risk_level":"medium","risk_probability":0.4917,"score":0.4917,"reasons":["Посещаемость: 63%"],"calculated_at":"2026-12-10T18:00:00Z","stale":false}]""",
                )
                "$method $path" == "GET /risk?group_id=1" && riskFails -> Reply(
                    503,
                    """{"detail":"ML unavailable"}""",
                )
                else -> Reply(404)
            }
        }.use { server ->
            val teacher = Account("demo-teacher", Role.Teacher, setOf(1), token = "tok-t")
            val fresh = server.repository.recalculateRisk(teacher, 1)
            assertEquals(1, fresh.size)
            assertFalse(fresh.single().stale)
            assertEquals(Risk.Medium, fresh.single().risk)

            riskFails = true
            val fallback = server.repository.recalculateRisk(teacher, 1)
            assertEquals(1, fallback.size)
            assertTrue(fallback.single().stale)
            assertEquals(0.4917, fallback.single().score!!, 0.0001)
            assertEquals(listOf("Посещаемость: 63%"), fallback.single().displayReasons)
        }
    }

    @Test
    fun sendsBatchOverridesPointCreatePatchAndHandlesConflict() = runBlocking {
        var batchCount = 0
        withRouter { method, path, _, _ ->
            when ("$method $path") {
                "POST /lessons/2/attendance/batch" -> {
                    batchCount++
                    if (batchCount == 1) Reply(201, "[]")
                    else Reply(409, """{"detail":"По занятию уже есть отметки. Измените их точечно"}""")
                }
                "POST /attendance" -> Reply(201, """{"id":99,"lesson_id":2,"student_id":2,"status":"late","note":"10 мин","marked_by":1}""")
                "PATCH /attendance/99" -> Reply(200, """{"id":99,"lesson_id":2,"student_id":2,"status":"absent","note":null,"marked_by":1}""")
                else -> Reply(404)
            }
        }.use { server ->
            val account = Account("admin", Role.Admin, token = "tok-a")
            val marks = listOf(Mark(1, AttendanceStatus.Present), Mark(2, AttendanceStatus.Late, "10 мин"))
            server.repository.change(account, Change.SaveMarks(2, marks, bulk = true))
            server.repository.change(account, Change.SaveMarks(2, listOf(Mark(2, AttendanceStatus.Late, "10 мин", id = 0)), bulk = false))
            server.repository.change(account, Change.SaveMarks(2, listOf(Mark(2, AttendanceStatus.Absent, "", id = 99)), bulk = false))
            val conflict = runCatching {
                server.repository.change(account, Change.SaveMarks(2, marks, bulk = true))
            }.exceptionOrNull()
            assertTrue(conflict is JournalException)
            assertEquals("По занятию уже есть отметки. Измените их точечно", conflict?.message)

            val calls = server.calls.toList()
            val batchBody = JSONObject(calls[0].body)
            assertEquals(1, batchBody.getJSONArray("overrides").length())
            assertEquals(2, batchBody.getJSONArray("overrides").getJSONObject(0).getInt("student_id"))

            assertEquals("POST /attendance", calls[1].methodAndPath)
            assertEquals("late", JSONObject(calls[1].body).getString("status"))

            assertEquals("PATCH /attendance/99", calls[2].methodAndPath)
            assertEquals("absent", JSONObject(calls[2].body).getString("status"))
            assertTrue(JSONObject(calls[2].body).isNull("note"))
        }
    }

    @Test
    fun exchangesCreateLessonImportCsvExportAndWeeklySummary() = runBlocking {
        val exportCsv = "date,group,pair_number,subject,student,status,note\n2026-12-10,IS-21,2,Программирование,Иванов Иван,absent,\n"
        withRouter { method, path, _, _ ->
            when {
                "$method $path" == "POST /groups" -> Reply(201, """{"id":3,"name":"IS-23"}""")
                "$method $path" == "POST /lessons" -> Reply(201, """{"id":8,"subject_id":1,"group_id":1,"lesson_date":"2026-12-10","pair_number":2,"start_time":"10:45:00","end_time":"12:15:00"}""")
                "$method $path" == "POST /groups/1/students/import" -> Reply(201, """[{"id":50,"full_name":"Новый Студент","group_id":1,"user_id":null}]""")
                "$method $path" == "GET /groups/1/attendance.csv" -> Reply(200, exportCsv)
                method == "GET" && path.startsWith("/stats/groups/1/weekly-summary") -> Reply(
                    200,
                    """{"week_start":"2026-12-07","summary":"Группа IS-21. Посещаемость: 80%.","total":10,"present":7,"absent":2,"late":1,"excused":0,"attendance_percent":80.0}""",
                )
                else -> Reply(404)
            }
        }.use { server ->
            val account = Account("admin", Role.Admin, token = "tok-a")
            server.repository.change(account, Change.SaveGroup(Group(name = "IS-23")))
            server.repository.change(
                account,
                Change.SaveLesson(LessonRecord(0, 1, 1, LocalDate.of(2026, 12, 10), "10:45", "12:15", 2)),
            )
            assertEquals(
                "Импортировано студентов: 1",
                server.repository.change(account, Change.ImportStudents(1, "ФИО\nНовый Студент\n")),
            )
            assertEquals(exportCsv, server.repository.export(account, 1))
            val summary = server.repository.weeklySummary(account, 1, LocalDate.of(2026, 12, 10))
            assertNotNull(summary)
            assertEquals("Группа IS-21. Посещаемость: 80%.", summary?.summary)

            val calls = server.calls.toList()
            val lessonJson = JSONObject(calls[1].body)
            assertEquals("2026-12-10", lessonJson.getString("lesson_date"))
            assertEquals("10:45:00", lessonJson.getString("start_time"))
            assertEquals(2, lessonJson.getInt("pair_number"))

            assertTrue(calls[2].contentType?.startsWith("text/csv") == true)
            assertEquals("full_name\nНовый Студент\n", calls[2].body)
            assertEquals("text/csv", calls[3].accept)
        }
    }

    @Test
    fun roundTripsTheLocalJournalIncludingIdentifiersAndPredictions() {
        val demo = DemoData.initialJournal().copy(nextId = 300)
        assertEquals(demo, JournalJson.read(JSONObject(JournalJson.write(demo).toString())))
    }

    private fun withRouter(
        cache: RiskCacheStore = MemoryRiskCacheStore(),
        handler: (method: String, path: String, headers: Map<String, String>, body: String) -> Reply,
    ): TestServer {
        val calls = ConcurrentLinkedQueue<Call>()
        val server = ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"))
        val worker = thread(isDaemon = true, name = "attendance-http-test") {
            while (!server.isClosed) {
                val client = runCatching { server.accept() }.getOrNull() ?: break
                thread(isDaemon = true) {
                    client.use { socket ->
                        socket.soTimeout = 5000
                        val input = BufferedInputStream(socket.getInputStream())
                        val requestLine = input.httpLine()
                        if (requestLine.isBlank()) return@use
                        val parts = requestLine.split(' ')
                        val method = parts[0]
                        val path = parts[1]
                        val headers = mutableMapOf<String, String>()
                        var line = input.httpLine()
                        while (line.isNotEmpty()) {
                            headers[line.substringBefore(':').lowercase()] = line.substringAfter(':').trim()
                            line = input.httpLine()
                        }
                        val length = headers["content-length"]?.toInt() ?: 0
                        val body = input.readNBytes(length).toString(Charsets.UTF_8)
                        calls.add(Call("$method $path", body, headers["authorization"], headers["accept"], headers["content-type"]))
                        val response = handler(method, path, headers, body)
                        val bytes = response.body.toByteArray(Charsets.UTF_8)
                        val header = "HTTP/1.1 ${response.status} Test\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                        socket.getOutputStream().apply {
                            write(header.toByteArray(Charsets.US_ASCII))
                            write(bytes)
                            flush()
                        }
                    }
                }
            }
        }
        val repo = ApiAttendanceRepository("http://127.0.0.1:${server.localPort}", allowHttp = true, riskCache = cache)
        return TestServer(server, worker, repo, calls)
    }

    private class TestServer(
        private val socket: ServerSocket,
        private val worker: Thread,
        val repository: ApiAttendanceRepository,
        val calls: ConcurrentLinkedQueue<Call>,
    ) : AutoCloseable {
        override fun close() {
            socket.close()
            worker.join(2000)
        }
    }

    private fun BufferedInputStream.httpLine(): String {
        val line = ByteArrayOutputStream()
        while (true) {
            val value = read()
            if (value < 0 || value == '\n'.code) break
            if (value != '\r'.code) line.write(value)
        }
        return line.toString(Charsets.US_ASCII.name())
    }

    private data class Reply(val status: Int, val body: String = "")
    private data class Call(
        val methodAndPath: String,
        val body: String,
        val authorization: String?,
        val accept: String?,
        val contentType: String?,
    )
}
