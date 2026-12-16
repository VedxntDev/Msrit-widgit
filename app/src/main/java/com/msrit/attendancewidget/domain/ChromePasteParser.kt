package com.msrit.attendancewidget.domain

/**
 * Parses plain text copied by the user from parents.msrit.edu in Chrome.
 * Supports common Contineo formats:
 * - "CS51 Software Engineering 22/28 79%"
 * - "CS51\tSoftware Engineering\t22\t28\t78.57%"
 */
object ChromePasteParser {
    private val codeRegex = Regex("""\b([A-Z]{2,5}\d{2,4}[A-Z]?)\b""")
    private val fractionRegex = Regex("""\b(\d{1,3})\s*/\s*(\d{1,3})\b""")
    private val intTokenRegex = Regex("""^\d{1,3}$""")

    fun parse(rawText: String): List<CourseAttendance> {
        val results = mutableListOf<CourseAttendance>()
        val lines = rawText.lines().map { it.trim() }.filter { it.isNotBlank() }

        for (line in lines) {
            val codeMatch = codeRegex.find(line.uppercase()) ?: continue
            val code = codeMatch.groupValues[1]

            val frac = fractionRegex.find(line)
            if (frac != null) {
                val att = frac.groupValues[1].toIntOrNull() ?: continue
                val tot = frac.groupValues[2].toIntOrNull() ?: continue
                if (tot > 0 && att in 0..tot) {
                    val name = extractName(line, code, frac.value)
                    results.add(CourseAttendance(code, name, att, tot))
                    continue
                }
            }

            // Fallback: tab/space separated integers (attended, total)
            val tokens = line.split(Regex("""\s+"""))
            val intPairs = tokens.filter { intTokenRegex.matches(it) }.mapNotNull { it.toIntOrNull() }
            if (intPairs.size >= 2) {
                val att = intPairs[0]
                val tot = intPairs[1]
                if (tot > 0 && att in 0..tot) {
                    val name = extractName(line, code, "$att $tot")
                    results.add(CourseAttendance(code, name, att, tot))
                }
            }
        }
        return results.distinctBy { it.courseCode }
    }

    private fun extractName(line: String, code: String, countFragment: String): String {
        val cleaned = line
            .replace(code, "", ignoreCase = true)
            .replace(countFragment, "")
            .replace(Regex("""\d+(\.\d+)?\s*%"""), "")
            .replace(Regex("""[\t|]+"""), " ")
            .replace(Regex("""\s{2,}"""), " ")
            .trim()
        return cleaned.ifBlank { code }
    }
}
