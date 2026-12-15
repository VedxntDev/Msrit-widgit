package com.msrit.attendancewidget.data

import com.msrit.attendancewidget.domain.CourseAttendance
import com.msrit.attendancewidget.domain.PortalSnapshot
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.IOException
import java.util.concurrent.TimeUnit

sealed class PortalFetchResult {
    data class Success(val snapshot: PortalSnapshot) : PortalFetchResult()
    data class Error(val message: String, val isCaptchaRequired: Boolean = false) : PortalFetchResult()
}

/**
 * Direct client for MSRIT's Contineo Parent Portal (https://parents.msrit.edu/).
 *
 * Flow:
 * 1. Fetch https://parents.msrit.edu/webfiles/ to discover the active term portal URL.
 * 2. Load the term login page, inspect form fields & hidden tokens, and verify no CAPTCHA gate exists.
 * 3. POST USN + Date of Birth to authenticate and maintain session cookies.
 * 4. Parse the student's course-wise attendance table from the dashboard / attendance page.
 */
class ContineoClient {
    companion object {
        const val ENTRY_URL = "https://parents.msrit.edu/webfiles/"
        private val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
    }

    private class InMemoryCookieJar : CookieJar {
        private val cookieStore = mutableMapOf<String, List<Cookie>>()

        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val existing = cookieStore[url.host].orEmpty().associateBy { it.name }.toMutableMap()
            cookies.forEach { existing[it.name] = it }
            cookieStore[url.host] = existing.values.toList()
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            return cookieStore[url.host].orEmpty().filter { it.expiresAt >= System.currentTimeMillis() }
        }
    }

    private val client = OkHttpClient.Builder()
        .cookieJar(InMemoryCookieJar())
        .followRedirects(true)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    fun fetchAttendance(usn: String, dobIso: String, preferredTermUrl: String? = null): PortalFetchResult {
        val cleanUsn = usn.trim().uppercase()
        val cleanDob = dobIso.trim()
        if (cleanUsn.isEmpty() || cleanDob.isEmpty()) {
            return PortalFetchResult.Error("USN and Date of Birth are required.")
        }

        return try {
            val (termUrl, termLabel) = if (!preferredTermUrl.isNullOrBlank()) {
                preferredTermUrl to "Custom Term"
            } else {
                discoverLatestTermUrl() ?: return PortalFetchResult.Error(
                    "Could not discover active term portal on parents.msrit.edu."
                )
            }

            val loginDoc = fetchDocument(termUrl)
            if (hasCaptcha(loginDoc)) {
                return PortalFetchResult.Error(
                    "Portal currently requires a CAPTCHA. Open parents.msrit.edu in browser to verify.",
                    isCaptchaRequired = true
                )
            }

            val dashboardDoc = submitLoginForm(loginDoc, termUrl, cleanUsn, cleanDob)
                ?: return PortalFetchResult.Error("Login form not found on $termUrl")

            if (hasCaptcha(dashboardDoc)) {
                return PortalFetchResult.Error(
                    "CAPTCHA challenge returned after login attempt.",
                    isCaptchaRequired = true
                )
            }

            val bodyText = dashboardDoc.text()
            if (bodyText.contains("Invalid", ignoreCase = true) &&
                bodyText.contains("USN", ignoreCase = true)
            ) {
                return PortalFetchResult.Error("Invalid USN or Date of Birth.")
            }

            val courses = parseAttendanceFromDocument(dashboardDoc)
            if (courses.isEmpty()) {
                // Attempt navigating to an explicit attendance link if present on the dashboard
                val attendanceHref = dashboardDoc.select("a[href]")
                    .firstOrNull { a ->
                        val text = a.text()
                        val href = a.attr("href")
                        text.contains("Attendance", ignoreCase = true) ||
                            href.contains("attendance", ignoreCase = true)
                    }?.absUrl("href")

                val attendanceCourses = if (!attendanceHref.isNullOrBlank()) {
                    parseAttendanceFromDocument(fetchDocument(attendanceHref))
                } else {
                    emptyList()
                }

                if (attendanceCourses.isEmpty()) {
                    return PortalFetchResult.Error(
                        "Logged in, but no attendance table matched the expected Contineo layout."
                    )
                }

                return PortalFetchResult.Success(
                    PortalSnapshot(
                        studentName = extractStudentName(dashboardDoc, cleanUsn),
                        usn = cleanUsn,
                        termLabel = termLabel,
                        lastSyncedEpochMs = System.currentTimeMillis(),
                        isDemoData = false,
                        courses = attendanceCourses
                    )
                )
            }

            PortalFetchResult.Success(
                PortalSnapshot(
                    studentName = extractStudentName(dashboardDoc, cleanUsn),
                    usn = cleanUsn,
                    termLabel = termLabel,
                    lastSyncedEpochMs = System.currentTimeMillis(),
                    isDemoData = false,
                    courses = courses
                )
            )
        } catch (e: IOException) {
            PortalFetchResult.Error("Network/timeout error reaching parents.msrit.edu: ${e.message}")
        } catch (e: Exception) {
            PortalFetchResult.Error("Unexpected error: ${e.message}")
        }
    }

    private fun discoverLatestTermUrl(): Pair<String, String>? {
        val doc = fetchDocument(ENTRY_URL)
        val links = doc.select("a[href]")
            .map { it.absUrl("href") to it.text().trim() }
            .filter { (href, _) ->
                href.startsWith("https://parents.msrit.edu/") &&
                    href != ENTRY_URL &&
                    !href.endsWith("#")
            }

        // Prefer regular ODD or EVEN term links over supply/on-demand exam links
        val regularTerm = links.firstOrNull { (_, text) ->
            (text.contains("ODD TERM", ignoreCase = true) ||
                text.contains("EVEN TERM", ignoreCase = true)) &&
                !text.contains("SUPPLY", ignoreCase = true)
        }
        return regularTerm ?: links.firstOrNull()
    }

    private fun submitLoginForm(
        loginDoc: Document,
        baseUrl: String,
        usn: String,
        dobIso: String
    ): Document? {
        val form = loginDoc.selectFirst("form") ?: return null
        val actionUrl = form.absUrl("action").ifBlank { baseUrl }
        val formBuilder = FormBody.Builder()

        val dobParts = dobIso.split("-")
        val yyyy = dobParts.getOrNull(0).orEmpty()
        val mm = dobParts.getOrNull(1).orEmpty()
        val dd = dobParts.getOrNull(2).orEmpty()

        form.select("input").forEach { input ->
            val name = input.attr("name")
            if (name.isBlank()) return@forEach
            val type = input.attr("type").lowercase()
            val value = when {
                name.equals("username", ignoreCase = true) ||
                    name.equals("usn", ignoreCase = true) -> usn
                name.equals("passwd", ignoreCase = true) ||
                    name.equals("password", ignoreCase = true) ||
                    name.equals("dob", ignoreCase = true) -> dobIso
                name.equals("dd", ignoreCase = true) -> dd
                name.equals("mm", ignoreCase = true) -> mm
                name.equals("yyyy", ignoreCase = true) -> yyyy
                type == "hidden" -> input.attr("value")
                else -> input.attr("value")
            }
            formBuilder.add(name, value)
        }

        form.select("select").forEach { select ->
            val name = select.attr("name")
            if (name.isBlank()) return@forEach
            val matchedValue = when {
                name.equals("dd", ignoreCase = true) -> dd
                name.equals("mm", ignoreCase = true) -> mm
                name.equals("yyyy", ignoreCase = true) -> yyyy
                else -> select.selectFirst("option[selected]")?.attr("value")
                    ?: select.selectFirst("option")?.attr("value").orEmpty()
            }
            formBuilder.add(name, matchedValue)
        }

        val request = Request.Builder()
            .url(actionUrl)
            .header("User-Agent", USER_AGENT)
            .header("Referer", baseUrl)
            .post(formBuilder.build())
            .build()

        client.newCall(request).execute().use { response ->
            val html = response.body?.string().orEmpty()
            return Jsoup.parse(html, response.request.url.toString())
        }
    }

    private fun fetchDocument(url: String): Document {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .get()
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code} from $url")
            }
            val html = response.body?.string().orEmpty()
            return Jsoup.parse(html, response.request.url.toString())
        }
    }

    private fun hasCaptcha(doc: Document): Boolean {
        val html = doc.html()
        return html.contains("g-recaptcha", ignoreCase = true) ||
            html.contains("hcaptcha", ignoreCase = true) ||
            doc.select("input[name*=captcha i], img[src*=captcha i]").isNotEmpty()
    }

    private fun extractStudentName(doc: Document, fallbackUsn: String): String {
        val candidate = doc.selectFirst(".cn-student-name, .student-name, h3, h4")?.text()?.trim()
        return candidate?.takeIf { it.isNotBlank() && it.length < 60 } ?: fallbackUsn
    }

    fun parseAttendanceFromHtml(html: String, baseUrl: String = ENTRY_URL): List<CourseAttendance> {
        val doc = Jsoup.parse(html, baseUrl)
        return parseAttendanceFromDocument(doc)
    }

    /**
     * Parses Contineo attendance tables. Handles both:
     * - Separate columns: Course Code | Course Name | Attended | Conducted | %
     * - Combined fraction strings like "24/28" or "24 / 28"
     */
    internal fun parseAttendanceFromDocument(doc: Document): List<CourseAttendance> {
        val results = mutableListOf<CourseAttendance>()
        val fractionRegex = Regex("""(\d+)\s*/\s*(\d+)""")

        for (table in doc.select("table")) {
            for (row in table.select("tr")) {
                val cells = row.select("td").map { it.text().trim() }
                if (cells.size < 3) continue

                val code = cells[0].uppercase()
                if (!code.matches(Regex("""[A-Z0-9]{4,10}"""))) continue

                val name = cells[1].ifBlank { code }
                val fractionMatch = cells.firstNotNullOfOrNull { fractionRegex.find(it) }
                if (fractionMatch != null) {
                    val attended = fractionMatch.groupValues[1].toIntOrNull() ?: continue
                    val held = fractionMatch.groupValues[2].toIntOrNull() ?: continue
                    results.add(CourseAttendance(code, name, attended, held))
                    continue
                }

                // Fallback: look for two consecutive integer columns (attended, totalHeld)
                val intCells = cells.drop(2).mapNotNull { it.toIntOrNull() }
                if (intCells.size >= 2) {
                    val attended = intCells[0]
                    val held = intCells[1]
                    if (held >= attended && held > 0) {
                        results.add(CourseAttendance(code, name, attended, held))
                    }
                }
            }
        }
        return results.distinctBy { it.courseCode }
    }
}
