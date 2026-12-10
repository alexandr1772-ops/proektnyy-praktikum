package ru.attendance.tracker.data

import java.time.LocalDate
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

internal object JournalJson {
    fun read(json: JSONObject) = Journal(
        groups = json.getJSONArray("groups").objects().map { Group(it.getInt("id"), it.getString("name")) },
        students = json.getJSONArray("students").objects().map {
            StudentRecord(it.getInt("id"), it.getString("full_name"), it.getInt("group_id"))
        },
        subjects = json.getJSONArray("subjects").objects().map {
            val name = it.getString("name")
            val kind = it.optString("kind")
            SubjectRecord(
                it.getInt("id"),
                name,
                SubjectKind.entries.firstOrNull { item -> item.name.equals(kind, true) } ?: inferSubjectKind(name),
            )
        },
        lessons = json.getJSONArray("lessons").objects().map {
            LessonRecord(
                it.getInt("id"),
                it.getInt("subject_id"),
                it.getInt("group_id"),
                LocalDate.parse(it.getString("date")),
                it.getString("start"),
                it.getString("end"),
                it.getInt("pair"),
            )
        },
        entries = json.getJSONArray("attendance").objects().map {
            JournalEntry(
                it.getInt("lesson_id"),
                Mark(
                    it.getInt("student_id"),
                    enumValue(it.getString("status")),
                    it.optionalString("note").orEmpty(),
                    it.optInt("id", 0),
                ),
            )
        },
        predictions = json.optJSONArray("predictions")?.objects().orEmpty().map(::readPrediction),
        nextId = json.optInt("next_id", 100),
    )

    fun write(journal: Journal) = jsonObject(
        "groups" to JSONArray(journal.groups.map(::group)),
        "students" to JSONArray(journal.students.map(::student)),
        "subjects" to JSONArray(journal.subjects.map(::subject)),
        "lessons" to JSONArray(journal.lessons.map(::lesson)),
        "attendance" to JSONArray(journal.entries.map { mark(it.mark).put("lesson_id", it.lessonId) }),
        "predictions" to JSONArray(journal.predictions.map(::prediction)),
        "next_id" to journal.nextId,
    )

    fun readPrediction(item: JSONObject): Prediction {
        val level = item.optionalString("risk_level") ?: item.getString("risk")
        val reasons = item.optJSONArray("reasons")?.let { array ->
            List(array.length()) { index -> array.optString(index) }.filter { it.isNotBlank() }
        }.orEmpty()
        val note = item.optionalString("note") ?: reasons.firstOrNull()
        val score = when {
            item.has("score") && !item.isNull("score") -> item.getDouble("score")
            item.has("risk_probability") && !item.isNull("risk_probability") -> item.getDouble("risk_probability")
            else -> null
        }
        return Prediction(
            studentId = item.getInt("student_id"),
            risk = enumValue(level),
            note = note,
            score = score,
            reasons = reasons.ifEmpty { listOfNotNull(note) },
            absences = if (item.has("absences") && !item.isNull("absences")) item.getInt("absences") else null,
            attendancePercent = if (item.has("attendance_percent") && !item.isNull("attendance_percent")) {
                item.getDouble("attendance_percent")
            } else null,
            calculatedAt = item.optionalString("calculated_at"),
            stale = item.optBoolean("stale", false),
        )
    }

    fun prediction(value: Prediction) = jsonObject(
        "student_id" to value.studentId,
        "risk_level" to value.risk.name.lowercase(Locale.ROOT),
        "reasons" to JSONArray(value.displayReasons),
        "stale" to value.stale,
    ).apply {
        value.note?.let { put("note", it) }
        value.score?.let { put("score", it) }
        value.absences?.let { put("absences", it) }
        value.attendancePercent?.let { put("attendance_percent", it) }
        value.calculatedAt?.let { put("calculated_at", it) }
    }

    fun group(value: Group) = jsonObject("id" to value.id, "name" to value.name)

    fun student(value: StudentRecord) =
        jsonObject("id" to value.id, "full_name" to value.fullName, "group_id" to value.groupId)

    fun subject(value: SubjectRecord) =
        jsonObject("id" to value.id, "name" to value.name, "kind" to value.kind.name.lowercase(Locale.ROOT))

    fun lesson(value: LessonRecord) = jsonObject(
        "id" to value.id, "subject_id" to value.subjectId, "group_id" to value.groupId,
        "date" to value.date.toString(), "start" to value.start, "end" to value.end, "pair" to value.pair,
    )

    fun mark(value: Mark) = jsonObject(
        "id" to value.id,
        "student_id" to value.studentId,
        "status" to value.status.name.lowercase(Locale.ROOT),
        "note" to value.note,
    )
}

internal fun jsonObject(vararg pairs: Pair<String, Any>) = JSONObject().apply {
    pairs.forEach { (key, value) -> put(key, value) }
}

internal fun JSONArray.objects() = List(length()) { index -> getJSONObject(index) }

internal fun JSONObject.optionalString(key: String): String? =
    if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

internal inline fun <reified T : Enum<T>> enumValue(value: String): T =
    enumValues<T>().firstOrNull { it.name.equals(value, true) }
        ?: throw JournalException("Сервер вернул неподдерживаемое значение: $value")
