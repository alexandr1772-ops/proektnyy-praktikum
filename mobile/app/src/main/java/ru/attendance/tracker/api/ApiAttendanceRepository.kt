package ru.attendance.tracker.api

import java.io.IOException
import java.net.URL
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import ru.attendance.tracker.data.AbsenceNotification
import ru.attendance.tracker.data.Account
import ru.attendance.tracker.data.AttendanceCsv
import ru.attendance.tracker.data.AttendanceRepository
import ru.attendance.tracker.data.AttendanceStatus
import ru.attendance.tracker.data.Change
import ru.attendance.tracker.data.Entity
import ru.attendance.tracker.data.Group
import ru.attendance.tracker.data.Journal
import ru.attendance.tracker.data.JournalEntry
import ru.attendance.tracker.data.JournalException
import ru.attendance.tracker.data.JournalJson
import ru.attendance.tracker.data.LessonRecord
import ru.attendance.tracker.data.Mark
import ru.attendance.tracker.data.Prediction
import ru.attendance.tracker.data.Role
import ru.attendance.tracker.data.StudentRecord
import ru.attendance.tracker.data.SubjectRecord
import ru.attendance.tracker.data.WeeklySummary
import ru.attendance.tracker.data.enumValue
import ru.attendance.tracker.data.inferSubjectKind
import ru.attendance.tracker.data.jsonObject
import ru.attendance.tracker.data.objects
import ru.attendance.tracker.data.optionalString

internal interface RiskCacheStore {
    fun read(groupId: Int): List<Prediction>
    fun write(groupId: Int, predictions: List<Prediction>)
}

internal class MemoryRiskCacheStore : RiskCacheStore {
    private val cache = mutableMapOf<Int, List<Prediction>>()

    @Synchronized
    override fun read(groupId: Int): List<Prediction> = cache[groupId].orEmpty()

    @Synchronized
    override fun write(groupId: Int, predictions: List<Prediction>) {
        cache[groupId] = predictions
    }
}

/**
 * Клиент реального FastAPI-бэкенда (backend/app/routes.py, registry.py, reporting.py).
 */
internal class ApiAttendanceRepository(
    baseUrl: String,
    private val allowHttp: Boolean,
    private val riskCache: RiskCacheStore = MemoryRiskCacheStore(),
) : AttendanceRepository {
    override val label = "API ($baseUrl)"
    private val baseUrl = baseUrl.trim().trimEnd('/')
    private val client = OkHttpClient.Builder()
        .dispatcher(Dispatcher().apply {
            maxRequests = 64
            maxRequestsPerHost = 24
        })
        .connectionPool(ConnectionPool(16, 2, TimeUnit.MINUTES))
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .followRedirects(false)
        .build()

    override suspend fun login(login: String, password: String): Account {
        val reply = JSONObject(
            request(
                method = "POST",
                path = "/auth/login",
                body = jsonObject("login" to login, "password" to password).toString(),
            ),
        )
        val token = reply.optionalString("access_token")
            ?: throw JournalException("Сервер не вернул токен")
        val role: Role = enumValue(reply.getString("role"))
        val baseAccount = Account(
            login = reply.getString("login"),
            role = role,
            token = token,
            id = reply.optInt("id", 0),
            fullName = reply.optionalString("full_name").orEmpty(),
        )
        val groupIds = runCatching {
            JSONArray(request("GET", "/groups", baseAccount)).objects().map { it.getInt("id") }.toSet()
        }.getOrDefault(emptySet())
        val studentId = if (role == Role.Student) {
            runCatching {
                JSONArray(request("GET", "/students", baseAccount)).objects().firstOrNull()?.getInt("id")
            }.getOrNull()
        } else null
        return baseAccount.copy(groupIds = groupIds, studentId = studentId)
    }

    override suspend fun load(account: Account): Journal = coroutineScope {
        val groupsDeferred = async { JSONArray(request("GET", "/groups", account)).objects().map(::parseGroup) }
        val studentsDeferred = async { JSONArray(request("GET", "/students", account)).objects().map(::parseStudent) }
        val subjectsDeferred = async { JSONArray(request("GET", "/subjects", account)).objects().map(::parseSubject) }
        val lessonsDeferred = async { JSONArray(request("GET", "/lessons", account)).objects().map(::parseLesson) }

        val groups = groupsDeferred.await()
        val students = studentsDeferred.await()
        val subjects = subjectsDeferred.await()
        val lessons = lessonsDeferred.await()

        val effectiveAccount = account.copy(
            groupIds = if (account.role == Role.Admin || account.groupIds.isNotEmpty()) account.groupIds else groups.map { it.id }.toSet(),
            studentId = account.studentId ?: if (account.role == Role.Student) students.singleOrNull()?.id else null,
        )

        // Загружаем отметки по занятиям параллельно поверх общего ConnectionPool
        val entries = lessons.chunked(16).flatMap { batch ->
            batch.map { lesson ->
                async {
                    val rows = JSONArray(request("GET", "/lessons/${lesson.id}/attendance", effectiveAccount)).objects()
                    rows.map { row -> JournalEntry(lesson.id, parseMark(row)) }
                }
            }.awaitAll().flatten()
        }

        // Риск: при сбое модели или сетевой ошибке на /risk показываем последний сохранённый расчёт (stale=true)
        val predictions = groups.map { group ->
            async { fetchRiskWithFallback(effectiveAccount, group.id) }
        }.awaitAll().flatten()

        // Текстовая сводка по группе за текущую неделю (только для сотрудников)
        val today = LocalDate.now()
        val weeklySummaries = if (effectiveAccount.role.isStaff) {
            groups.map { group ->
                async {
                    runCatching { fetchWeeklySummary(effectiveAccount, group.id, today) }
                        .getOrNull()
                        ?.let { group.id to it }
                }
            }.awaitAll().filterNotNull().toMap()
        } else emptyMap()

        // Уведомления о пропусках (только для студента)
        val notifications = if (effectiveAccount.role == Role.Student) {
            val notesByAttendanceId = entries.associate { it.mark.id to it.mark.note }
            runCatching {
                JSONArray(request("GET", "/notifications/absences", effectiveAccount)).objects().map { row ->
                    val attendanceId = row.getInt("attendance_id")
                    AbsenceNotification(
                        attendanceId = attendanceId,
                        lessonId = row.getInt("lesson_id"),
                        lessonDate = LocalDate.parse(row.getString("lesson_date")),
                        pairNumber = row.getInt("pair_number"),
                        subjectName = row.getString("subject_name"),
                        note = notesByAttendanceId[attendanceId].orEmpty(),
                    )
                }
            }.getOrDefault(emptyList())
        } else emptyList()

        Journal(
            groups = groups,
            students = students,
            subjects = subjects,
            lessons = lessons,
            entries = entries,
            predictions = predictions,
            notifications = notifications,
            weeklySummaries = weeklySummaries,
        ).visibleTo(effectiveAccount)
    }

    override suspend fun recalculateRisk(account: Account, groupId: Int): List<Prediction> =
        fetchRiskWithFallback(account, groupId)

    override suspend fun weeklySummary(account: Account, groupId: Int, weekStart: LocalDate): WeeklySummary? {
        if (!account.role.isStaff) return null
        return fetchWeeklySummary(account, groupId, weekStart)
    }

    override suspend fun change(account: Account, change: Change): String = when (change) {
        is Change.SaveGroup -> save(
            account,
            Entity.Groups,
            change.value.id,
            jsonObject("name" to change.value.name.trim()),
        )
        is Change.SaveStudent -> save(
            account,
            Entity.Students,
            change.value.id,
            jsonObject("full_name" to change.value.fullName.trim(), "group_id" to change.value.groupId),
        )
        is Change.SaveSubject -> save(
            account,
            Entity.Subjects,
            change.value.id,
            jsonObject("name" to change.value.name.trim()),
        )
        is Change.SaveLesson -> save(
            account,
            Entity.Lessons,
            change.value.id,
            lessonPayload(change.value),
        )
        is Change.Delete -> {
            request("DELETE", "/${change.entity.path}/${change.id}", account)
            "Удалено"
        }
        is Change.SaveMarks -> {
            if (change.bulk) {
                val overrides = JSONArray(
                    change.marks
                        .filter { it.status != AttendanceStatus.Present || it.note.isNotBlank() }
                        .map { mark ->
                            jsonObject(
                                "student_id" to mark.studentId,
                                "status" to mark.status.name.lowercase(Locale.ROOT),
                            ).apply {
                                val trimmed = mark.note.trim()
                                put("note", if (trimmed.isEmpty()) JSONObject.NULL else trimmed)
                            }
                        },
                )
                request(
                    method = "POST",
                    path = "/lessons/${change.lessonId}/attendance/batch",
                    account = account,
                    body = jsonObject("overrides" to overrides).toString(),
                )
            } else {
                val mark = change.marks.single()
                val trimmedNote = mark.note.trim()
                val noteValue: Any = if (trimmedNote.isEmpty()) JSONObject.NULL else trimmedNote
                if (mark.id > 0) {
                    val payload = jsonObject(
                        "status" to mark.status.name.lowercase(Locale.ROOT),
                        "note" to noteValue,
                    )
                    request("PATCH", "/attendance/${mark.id}", account, payload.toString())
                } else {
                    val payload = jsonObject(
                        "lesson_id" to change.lessonId,
                        "student_id" to mark.studentId,
                        "status" to mark.status.name.lowercase(Locale.ROOT),
                        "note" to noteValue,
                    )
                    request("POST", "/attendance", account, payload.toString())
                }
            }
            "Отметки сохранены"
        }
        is Change.ImportStudents -> {
            val normalizedCsv = normalizeCsvForBackend(change.csv)
            val reply = request(
                method = "POST",
                path = "/groups/${change.groupId}/students/import",
                account = account,
                body = normalizedCsv,
                contentType = "text/csv; charset=utf-8",
            )
            if (reply.isBlank()) "Импорт завершён"
            else {
                val count = runCatching { JSONArray(reply).length() }.getOrNull()
                if (count != null) "Импортировано студентов: $count" else "Импорт завершён"
            }
        }
    }

    override suspend fun export(account: Account, groupId: Int): String =
        request("GET", "/groups/$groupId/attendance.csv", account, accept = "text/csv")

    private suspend fun fetchRiskWithFallback(account: Account, groupId: Int): List<Prediction> {
        val query = buildString {
            append("/risk?group_id=").append(groupId)
            if (account.role == Role.Student && account.studentId != null) {
                append("&student_id=").append(account.studentId)
            }
        }
        return try {
            val parsed = JSONArray(request("GET", query, account)).objects().map(JournalJson::readPrediction)
            if (parsed.isNotEmpty()) {
                riskCache.write(groupId, parsed)
            }
            parsed
        } catch (error: JournalException) {
            val cached = riskCache.read(groupId)
            if (cached.isNotEmpty()) cached.map { it.copy(stale = true) } else emptyList()
        }
    }

    private suspend fun fetchWeeklySummary(account: Account, groupId: Int, weekStart: LocalDate): WeeklySummary {
        val monday = weekStart.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val json = JSONObject(request("GET", "/stats/groups/$groupId/weekly-summary?week_start=$monday", account))
        return WeeklySummary(
            groupId = groupId,
            weekStart = LocalDate.parse(json.getString("week_start")),
            total = json.getInt("total"),
            present = json.getInt("present"),
            absent = json.getInt("absent"),
            late = json.getInt("late"),
            excused = json.getInt("excused"),
            attendancePercent = json.getDouble("attendance_percent"),
            summary = json.getString("summary"),
        )
    }

    private suspend fun save(account: Account, entity: Entity, id: Int, body: JSONObject): String {
        if (id == 0) {
            request("POST", "/${entity.path}", account, body.toString())
        } else {
            request("PUT", "/${entity.path}/$id", account, body.toString())
        }
        return "Сохранено"
    }

    private fun lessonPayload(lesson: LessonRecord) = jsonObject(
        "subject_id" to lesson.subjectId,
        "group_id" to lesson.groupId,
        "lesson_date" to lesson.date.toString(),
        "pair_number" to lesson.pair,
        "start_time" to formatTimeForApi(lesson.start),
        "end_time" to formatTimeForApi(lesson.end),
    )

    private fun parseGroup(json: JSONObject) = Group(json.getInt("id"), json.getString("name"))

    private fun parseStudent(json: JSONObject) =
        StudentRecord(json.getInt("id"), json.getString("full_name"), json.getInt("group_id"))

    private fun parseSubject(json: JSONObject): SubjectRecord {
        val name = json.getString("name")
        return SubjectRecord(json.getInt("id"), name, inferSubjectKind(name))
    }

    private fun parseLesson(json: JSONObject) = LessonRecord(
        id = json.getInt("id"),
        subjectId = json.getInt("subject_id"),
        groupId = json.getInt("group_id"),
        date = LocalDate.parse(json.getString("lesson_date")),
        start = normalizeTimeFromApi(json.getString("start_time")),
        end = normalizeTimeFromApi(json.getString("end_time")),
        pair = json.getInt("pair_number"),
    )

    private fun parseMark(json: JSONObject) = Mark(
        studentId = json.getInt("student_id"),
        status = enumValue(json.getString("status")),
        note = json.optionalString("note").orEmpty(),
        id = json.optInt("id", 0),
    )

    private fun normalizeTimeFromApi(value: String): String =
        if (value.length >= 5) value.substring(0, 5) else value

    private fun formatTimeForApi(value: String): String {
        val trimmed = value.trim()
        return if (trimmed.length == 5) "$trimmed:00" else trimmed
    }

    private fun normalizeCsvForBackend(rawCsv: String): String {
        val names = AttendanceCsv.studentNames(rawCsv)
        return buildString {
            append("full_name\n")
            names.forEach { name ->
                val escaped = if (name.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
                    "\"${name.replace("\"", "\"\"")}\""
                } else name
                append(escaped).append('\n')
            }
        }
    }

    private suspend fun request(
        method: String,
        path: String,
        account: Account? = null,
        body: String? = null,
        accept: String = "application/json",
        contentType: String = "application/json; charset=utf-8",
    ): String = withContext(Dispatchers.IO) {
        val url = runCatching { URL(baseUrl + path) }.getOrElse { throw JournalException("Проверьте адрес API") }
        if (url.host.isBlank() || !(url.protocol == "https" || (allowHttp && url.protocol == "http"))) {
            throw JournalException("Проверьте адрес API. Для обычной сборки нужен HTTPS")
        }
        val requestBody = when {
            body != null -> body.toRequestBody(contentType.toMediaType())
            method == "POST" || method == "PUT" || method == "PATCH" -> "".toRequestBody(contentType.toMediaType())
            else -> null
        }
        val request = Request.Builder()
            .url(url)
            .header("Accept", accept)
            .apply { account?.token?.let { header("Authorization", "Bearer $it") } }
            .method(method, requestBody)
            .build()
        try {
            client.newCall(request).execute().use { response ->
                val payload = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val detail = extractErrorDetail(payload)
                    throw JournalException(
                        detail ?: when (response.code) {
                            401 -> if (account == null) "Неверный логин или пароль" else "Сеанс истёк. Войдите снова"
                            403 -> "Недостаточно прав"
                            404 -> "API не нашёл ресурс"
                            409 -> "Запись уже существует или связана с другими данными"
                            422 -> "Сервер отклонил данные. Проверьте поля формы"
                            else -> "Сервер вернул ошибку (${response.code})"
                        },
                    )
                }
                payload
            }
        } catch (error: IOException) {
            throw JournalException("Не удалось связаться с сервером. Проверьте адрес и подключение")
        }
    }

    private fun extractErrorDetail(payload: String): String? {
        if (payload.isBlank()) return null
        val json = runCatching { JSONObject(payload) }.getOrNull() ?: return null
        return when (val detail = json.opt("detail")) {
            is String -> detail.takeIf { it.isNotBlank() }
            is JSONArray -> detail.optJSONObject(0)?.optionalString("msg")
            else -> null
        }
    }
}
