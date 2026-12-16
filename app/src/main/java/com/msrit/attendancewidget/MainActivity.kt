package com.msrit.attendancewidget

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.serialization.json.Json
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.updateAll
import com.msrit.attendancewidget.data.AppRepository
import com.msrit.attendancewidget.data.ContineoClient
import com.msrit.attendancewidget.data.PortalFetchResult
import com.msrit.attendancewidget.domain.AttendanceHealth
import com.msrit.attendancewidget.domain.ChromePasteParser
import com.msrit.attendancewidget.domain.NextClassResolver
import com.msrit.attendancewidget.domain.PortalSnapshot
import com.msrit.attendancewidget.domain.SkipImpactCalculator
import com.msrit.attendancewidget.domain.TimetableSlot
import com.msrit.attendancewidget.widget.AttendanceWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.util.Locale
import java.util.UUID

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                MainScreen()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen() {
    val context = LocalContext.current
    val repo = remember { AppRepository(context) }
    val scope = rememberCoroutineScope()

    var selectedTab by remember { mutableIntStateOf(0) }
    var snapshot by remember { mutableStateOf(repo.getSnapshot()) }
    var timetable by remember { mutableStateOf(repo.getTimetable()) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("MSRIT Next Class Widget") }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Text("1") },
                    label = { Text("Next & Skip") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Text("2") },
                    label = { Text("Timetable") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Text("3") },
                    label = { Text("Portal") }
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp)
        ) {
            statusMessage?.let { msg ->
                Text(
                    text = msg,
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }

            when (selectedTab) {
                0 -> DashboardTab(
                    snapshot = snapshot,
                    timetable = timetable,
                    onUpdateSnapshot = { updated ->
                        snapshot = updated
                        repo.saveSnapshot(updated)
                        scope.launch { AttendanceWidget().updateAll(context) }
                    }
                )
                1 -> TimetableTab(
                    timetable = timetable,
                    onUpdate = { updated ->
                        timetable = updated
                        repo.saveTimetable(updated)
                        scope.launch { AttendanceWidget().updateAll(context) }
                    }
                )
                2 -> PortalLoginTab(
                    repo = repo,
                    onSynced = { newSnapshot, msg ->
                        snapshot = newSnapshot
                        statusMessage = msg
                        scope.launch { AttendanceWidget().updateAll(context) }
                    },
                    onError = { err -> statusMessage = err }
                )
            }
        }
    }
}

@Composable
private fun DashboardTab(
    snapshot: PortalSnapshot,
    timetable: List<TimetableSlot>,
    onUpdateSnapshot: (PortalSnapshot) -> Unit
) {
    val nextClass = remember(snapshot, timetable) {
        NextClassResolver.resolveNextClass(
            now = LocalDateTime.now(),
            timetable = timetable,
            courses = snapshot.courses,
            targetPercent = snapshot.targetPercentage
        )
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1C2026)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "NEXT CLASS",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF9AA3AF)
                    )
                    Spacer(Modifier.height(4.dp))
                    if (nextClass == null) {
                        Text("No classes in your timetable yet.")
                    } else {
                        Text(
                            text = "${nextClass.course?.courseName ?: nextClass.slot.courseCode} · ${nextClass.slot.room}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${nextClass.slot.dayOfWeek.name.take(3)} ${nextClass.slot.startTime}–${nextClass.slot.endTime}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF9AA3AF)
                        )
                        Spacer(Modifier.height(8.dp))
                        nextClass.skipImpact?.let { impact ->
                            val actionText = if (impact.classesNeededForTarget > 0) {
                                "Must take ${impact.classesNeededForTarget} (for ${impact.targetPercentage.toInt()}%)"
                            } else {
                                "Can miss ${impact.safeSkipsRemaining} (at ${impact.targetPercentage.toInt()}%)"
                            }
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "Skip: %.1f%% → %.1f%% (%.1f%%) · %s",
                                    impact.currentPercentage,
                                    impact.projectedIfSkipped,
                                    impact.skipDelta,
                                    actionText
                                ),
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "All Courses (${snapshot.termLabel})",
                style = MaterialTheme.typography.titleSmall,
                color = Color(0xFF9AA3AF)
            )
        }

        items(snapshot.courses, key = { it.courseCode }) { course ->
            val impact = SkipImpactCalculator.calculate(
                attended = course.classesAttended,
                totalHeld = course.totalClassesHeld,
                targetPercent = snapshot.targetPercentage
            )
            val badgeColor = when (impact.healthAfterSkip) {
                AttendanceHealth.SAFE -> Color(0xFF34D399)
                AttendanceHealth.BORDERLINE -> Color(0xFFFBBF24)
                AttendanceHealth.DANGER -> Color(0xFFF87171)
            }
            val missOrTake = if (impact.classesNeededForTarget > 0) {
                "Must take ${impact.classesNeededForTarget}"
            } else {
                "Can miss ${impact.safeSkipsRemaining}"
            }
                Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${course.courseCode} · ${course.courseName}",
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = String.format(Locale.US, "%.1f%%", impact.currentPercentage),
                            color = badgeColor,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = String.format(
                            Locale.US,
                            "%d/%d · Skip: %.1f%% (%.1f%%) · %s",
                            course.classesAttended,
                            course.totalClassesHeld,
                            impact.projectedIfSkipped,
                            impact.skipDelta,
                            missOrTake
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF9AA3AF)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            val updated = snapshot.courses.map {
                                if (it.courseCode == course.courseCode) {
                                    it.copy(
                                        classesAttended = it.classesAttended + 1,
                                        totalClassesHeld = it.totalClassesHeld + 1
                                    )
                                } else it
                            }
                            onUpdateSnapshot(snapshot.copy(courses = updated, isDemoData = false))
                        }) { Text("+1 Attended") }
                        TextButton(onClick = {
                            val updated = snapshot.courses.map {
                                if (it.courseCode == course.courseCode) {
                                    it.copy(totalClassesHeld = it.totalClassesHeld + 1)
                                } else it
                            }
                            onUpdateSnapshot(snapshot.copy(courses = updated, isDemoData = false))
                        }) { Text("+1 Missed") }
                    }
                }
            }
        }
    }
}

@Composable
private fun TimetableTab(
    timetable: List<TimetableSlot>,
    onUpdate: (List<TimetableSlot>) -> Unit
) {
    var dayText by remember { mutableStateOf("MONDAY") }
    var startText by remember { mutableStateOf("09:00") }
    var endText by remember { mutableStateOf("09:55") }
    var codeText by remember { mutableStateOf("CS51") }
    var roomText by remember { mutableStateOf("LH-204") }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
                Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Add Timetable Slot", fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = dayText,
                            onValueChange = { dayText = it.uppercase() },
                            label = { Text("Day (e.g. MONDAY)") },
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = codeText,
                            onValueChange = { codeText = it.uppercase() },
                            label = { Text("Code") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = startText,
                            onValueChange = { startText = it },
                            label = { Text("Start HH:mm") },
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = endText,
                            onValueChange = { endText = it },
                            label = { Text("End HH:mm") },
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = roomText,
                            onValueChange = { roomText = it },
                            label = { Text("Room") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Button(
                        onClick = {
                            val day = runCatching { DayOfWeek.valueOf(dayText.trim()) }.getOrNull()
                            if (day != null && codeText.isNotBlank()) {
                                val newSlot = TimetableSlot(
                                    id = UUID.randomUUID().toString(),
                                    dayOfWeek = day,
                                    startTime = startText.trim(),
                                    endTime = endText.trim(),
                                    courseCode = codeText.trim().uppercase(),
                                    room = roomText.trim().ifBlank { "TBA" }
                                )
                                onUpdate(timetable + newSlot)
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Add Class Slot")
                    }
                }
            }
        }

        items(timetable, key = { it.id }) { slot ->
                Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("${slot.dayOfWeek.name} · ${slot.startTime}–${slot.endTime}", fontWeight = FontWeight.SemiBold)
                        Text("${slot.courseCode} · Room ${slot.room}", style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { onUpdate(timetable.filterNot { it.id == slot.id }) }) {
                        Text("Remove")
                    }
                }
            }
        }
    }
}

@Composable
private fun PortalLoginTab(
    repo: AppRepository,
    onSynced: (PortalSnapshot, String) -> Unit,
    onError: (String) -> Unit
) {
    val existing = remember { repo.getCredentials() }
    var usn by remember { mutableStateOf(existing?.usn.orEmpty()) }
    var dob by remember { mutableStateOf(existing?.dobIso.orEmpty()) }
    var isLoading by remember { mutableStateOf(false) }
    var showWebView by remember { mutableStateOf(false) }
    var manualCode by remember { mutableStateOf("") }
    var manualName by remember { mutableStateOf("") }
    var manualAttended by remember { mutableStateOf("") }
    var manualTotal by remember { mutableStateOf("") }
    var pasteText by remember { mutableStateOf("") }
    var targetPct by remember { mutableStateOf(repo.getSnapshot().targetPercentage) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    if (showWebView) {
        PortalWebViewCapture(
            usn = usn,
            onCaptured = { snapshot ->
                repo.saveSnapshot(snapshot)
                showWebView = false
                onSynced(snapshot, "Synced ${snapshot.courses.size} courses from Portal WebView")
            },
            onCancel = { showWebView = false },
            onError = onError
        )
        return
    }

    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Sync from parents.msrit.edu",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Credentials are stored encrypted on-device and sent only to parents.msrit.edu.",
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFF9AA3AF)
        )
        OutlinedTextField(
            value = usn,
            onValueChange = { usn = it.uppercase() },
            label = { Text("USN (e.g. 1MS23CS001)") },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = dob,
            onValueChange = { dob = it },
            label = { Text("Date of Birth (YYYY-MM-DD)") },
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            enabled = !isLoading,
            onClick = {
                isLoading = true
                scope.launch {
                    repo.saveCredentials(usn, dob)
                    val result = withContext(Dispatchers.IO) {
                        ContineoClient().fetchAttendance(usn, dob)
                    }
                    isLoading = false
                    when (result) {
                        is PortalFetchResult.Success -> {
                            repo.saveSnapshot(result.snapshot)
                            onSynced(result.snapshot, "Synced ${result.snapshot.courses.size} courses from parents.msrit.edu")
                        }
                        is PortalFetchResult.Error -> {
                            onError(result.message)
                            if (result.isCaptchaRequired) {
                                showWebView = true
                            }
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (isLoading) "Syncing..." else "Save & Sync Now")
        }

        Button(
            onClick = {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://parents.msrit.edu/"))
                context.startActivity(intent)
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Open parents.msrit.edu in Chrome")
        }

        OutlinedButton(
            onClick = { showWebView = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Open In-App WebView")
        }

        OutlinedButton(
            onClick = {
                repo.clearCredentials()
                val demo = repo.demoSnapshot()
                repo.saveSnapshot(demo)
                onSynced(demo, "Loaded Demo Mode data")
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Use Demo Data")
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = {
                    targetPct = 75.0
                    val updated = repo.getSnapshot().copy(targetPercentage = 75.0)
                    repo.saveSnapshot(updated)
                    onSynced(updated, "Target set to 75% (default)")
                },
                modifier = Modifier.weight(1f)
            ) {
                Text(if (targetPct == 75.0) "✓ Target 75%" else "Target 75%")
            }
            OutlinedButton(
                onClick = {
                    targetPct = 85.0
                    val updated = repo.getSnapshot().copy(targetPercentage = 85.0)
                    repo.saveSnapshot(updated)
                    onSynced(updated, "Target set to 85% (MSRIT standard)")
                },
                modifier = Modifier.weight(1f)
            ) {
                Text(if (targetPct == 85.0) "✓ Target 85%" else "Target 85%")
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Bulk Import: Paste from Chrome", fontWeight = FontWeight.Bold)
                Text(
                    text = "Open parents.msrit.edu in Chrome, select & copy your attendance table, and paste it here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF9AA3AF)
                )
                OutlinedTextField(
                    value = pasteText,
                    onValueChange = { pasteText = it },
                    label = { Text("Paste copied attendance text") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 4
                )
                Button(
                    onClick = {
                        val parsed = ChromePasteParser.parse(pasteText)
                        if (parsed.isNotEmpty()) {
                            val updated = repo.getSnapshot().copy(
                                isDemoData = false,
                                termLabel = "Chrome Paste Sync",
                                lastSyncedEpochMs = System.currentTimeMillis(),
                                targetPercentage = targetPct,
                                courses = parsed
                            )
                            repo.saveSnapshot(updated)
                            pasteText = ""
                            onSynced(updated, "Imported ${parsed.size} courses from Chrome text")
                        } else {
                            onError("Could not find course codes + counts (e.g. CS51 ... 22/28).")
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Import Pasted Courses")
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Manual Course Entry (from Chrome)", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = manualCode,
                        onValueChange = { manualCode = it.uppercase() },
                        label = { Text("Code (CS51)") },
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = manualName,
                        onValueChange = { manualName = it },
                        label = { Text("Course Name") },
                        modifier = Modifier.weight(1.5f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = manualAttended,
                        onValueChange = { manualAttended = it },
                        label = { Text("Attended") },
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = manualTotal,
                        onValueChange = { manualTotal = it },
                        label = { Text("Total Held") },
                        modifier = Modifier.weight(1f)
                    )
                }
                Button(
                    onClick = {
                        val code = manualCode.trim().uppercase()
                        val att = manualAttended.trim().toIntOrNull()
                        val tot = manualTotal.trim().toIntOrNull()
                        if (code.isNotBlank() && att != null && tot != null && tot > 0 && att in 0..tot) {
                            val current = repo.getSnapshot()
                            val updatedCourses = current.courses.filterNot { it.courseCode.equals(code, ignoreCase = true) } +
                                com.msrit.attendancewidget.domain.CourseAttendance(
                                    courseCode = code,
                                    courseName = manualName.trim().ifBlank { code },
                                    classesAttended = att,
                                    totalClassesHeld = tot
                                )
                            val updatedSnapshot = current.copy(
                                isDemoData = false,
                                termLabel = "Manual / Chrome Sync",
                                lastSyncedEpochMs = System.currentTimeMillis(),
                                courses = updatedCourses
                            )
                            repo.saveSnapshot(updatedSnapshot)
                            manualCode = ""
                            manualName = ""
                            manualAttended = ""
                            manualTotal = ""
                            onSynced(updatedSnapshot, "Saved $code ($att/$tot)")
                        } else {
                            onError("Enter valid Code, Attended, and Total Held (Attended <= Total).")
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Save Course Attendance")
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun PortalWebViewCapture(
    usn: String,
    onCaptured: (PortalSnapshot) -> Unit,
    onCancel: () -> Unit,
    onError: (String) -> Unit
) {
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var statusText by remember { mutableStateOf("Log in & complete the CAPTCHA below, then tap Capture.") }

    fun extractFromWebView(view: WebView?, manual: Boolean) {
        if (view == null) return
        val currentUrl = view.url ?: ContineoClient.ENTRY_URL
        view.evaluateJavascript("document.documentElement.outerHTML") { rawJson ->
            val html = runCatching { Json.decodeFromString<String>(rawJson) }.getOrNull().orEmpty()
            if (html.isBlank()) {
                if (manual) onError("Page HTML is empty. Wait for the page to finish loading.")
                return@evaluateJavascript
            }
            val courses = ContineoClient().parseAttendanceFromHtml(html, currentUrl)
            if (courses.isNotEmpty()) {
                onCaptured(
                    PortalSnapshot(
                        studentName = usn.ifBlank { "MSRIT Student" },
                        usn = usn.ifBlank { "MSRIT" },
                        termLabel = "Live Portal Sync",
                        lastSyncedEpochMs = System.currentTimeMillis(),
                        isDemoData = false,
                        courses = courses
                    )
                )
            } else if (manual) {
                statusText = "No attendance table found on this page yet. Navigate to your attendance view first."
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TextButton(onClick = onCancel) {
                Text("Back")
            }
            Button(onClick = { extractFromWebView(webViewRef, manual = true) }) {
                Text("Capture Attendance")
            }
        }
        Text(
            text = statusText,
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFF9AA3AF),
            modifier = Modifier.padding(bottom = 8.dp)
        )
        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            factory = { ctx ->
                WebView(ctx).apply {
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.setSupportMultipleWindows(false)
                    settings.userAgentString = settings.userAgentString.replace("; wv", "")
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: android.webkit.WebResourceRequest?
                        ): Boolean = false

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            extractFromWebView(view, manual = false)
                        }
                    }
                    loadUrl(ContineoClient.ENTRY_URL)
                    webViewRef = this
                }
            }
        )
    }
}
