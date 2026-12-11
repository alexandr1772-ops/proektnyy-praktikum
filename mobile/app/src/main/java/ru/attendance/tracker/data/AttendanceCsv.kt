package ru.attendance.tracker.data

internal object AttendanceCsv {
    fun studentNames(csv: String): List<String> {
        val source = csv.removePrefix("\uFEFF")
        val header = source.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        val delimiter = if (';' in header) ';' else ','
        val rows = parse(source, delimiter)
        checkJournal(rows.isNotEmpty(), "CSV-файл пуст")
        val nameIndex = rows.first().indexOfFirst {
            it.trim().lowercase() in setOf("full_name", "name", "фио")
        }
        checkJournal(nameIndex >= 0, "В CSV нужна колонка full_name или ФИО")
        val names = rows.drop(1).mapIndexed { i, row ->
            val name = row.getOrNull(nameIndex)?.trim().orEmpty()
            checkJournal(row.size == rows.first().size && name.isNotBlank(), "Проверьте строку ${i + 2} в CSV")
            name
        }
        checkJournal(names.isNotEmpty(), "В CSV нет студентов")
        return names
    }

    private fun parse(source: String, delimiter: Char): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var closedQuote = false
        var index = 0

        fun finishCell() {
            row.add(cell.toString())
            cell.clear()
            closedQuote = false
        }

        fun finishRow() {
            finishCell()
            if (row.any { it.isNotBlank() }) rows.add(row.toList())
            row.clear()
        }

        while (index < source.length) {
            val char = source[index++]
            if (quoted) {
                if (char != '"') {
                    cell.append(char)
                } else if (source.getOrNull(index) == '"') {
                    cell.append('"')
                    index++
                } else {
                    quoted = false
                    closedQuote = true
                }
                continue
            }
            when (char) {
                delimiter -> finishCell()
                '\n', '\r' -> {
                    if (char == '\r' && source.getOrNull(index) == '\n') index++
                    finishRow()
                }
                '"' -> {
                    checkJournal(cell.isEmpty() && !closedQuote, "Некорректные кавычки в CSV")
                    quoted = true
                }
                else -> {
                    checkJournal(!closedQuote, "После кавычек в CSV ожидается разделитель")
                    cell.append(char)
                }
            }
        }
        checkJournal(!quoted, "В CSV есть незакрытые кавычки")
        finishRow()
        return rows
    }

    fun groupReport(data: Journal, group: Group): String = buildString {
        append('\uFEFF')
        append("group,date,subject,student,status,note\r\n")
        val lessons = data.lessons.filter { it.groupId == group.id }.sortedBy { it.date }
        val students = data.students.associateBy { it.id }
        val subjects = data.subjects.associateBy { it.id }
        lessons.forEach { lesson ->
            data.marks(lesson.id).forEach { mark ->
                val fields = listOf(
                    group.name, lesson.date.toString(), subjects.getValue(lesson.subjectId).name,
                    students.getValue(mark.studentId).fullName, mark.status.name.lowercase(), mark.note,
                )
                append(fields.joinToString(",") { csvCell(it) }).append("\r\n")
            }
        }
    }

    private fun csvCell(value: String): String {
        val plain = value.trimStart()
        val safe = if (value.firstOrNull() in listOf('\t', '\r', '\n') ||
            plain.firstOrNull() in listOf('=', '+', '-', '@')
        ) "'$value" else value
        return "\"" + safe.replace("\"", "\"\"") + "\""
    }
}
