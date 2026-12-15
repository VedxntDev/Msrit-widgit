package com.msrit.attendancewidget.data

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.msrit.attendancewidget.domain.CourseAttendance
import com.msrit.attendancewidget.domain.PortalSnapshot
import com.msrit.attendancewidget.domain.TimetableSlot
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.DayOfWeek

data class UserCredentials(
    val usn: String,
    val dobIso: String
)

class AppRepository(private val context: Context) {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }

    private val snapshotFile: File
        get() = File(context.filesDir, "portal_snapshot.json")

    private val timetableFile: File
        get() = File(context.filesDir, "timetable.json")

    private val encryptedPrefs by lazy {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "msrit_secure_prefs",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    fun getCredentials(): UserCredentials? {
        val usn = encryptedPrefs.getString("usn", null).orEmpty()
        val dob = encryptedPrefs.getString("dob", null).orEmpty()
        return if (usn.isNotBlank() && dob.isNotBlank()) UserCredentials(usn, dob) else null
    }

    fun saveCredentials(usn: String, dobIso: String) {
        encryptedPrefs.edit()
            .putString("usn", usn.trim().uppercase())
            .putString("dob", dobIso.trim())
            .apply()
    }

    fun clearCredentials() {
        encryptedPrefs.edit().remove("usn").remove("dob").apply()
    }

    fun getSnapshot(): PortalSnapshot {
        if (snapshotFile.exists()) {
            runCatching {
                return json.decodeFromString<PortalSnapshot>(snapshotFile.readText())
            }
        }
        return demoSnapshot()
    }

    fun saveSnapshot(snapshot: PortalSnapshot) {
        snapshotFile.writeText(json.encodeToString(snapshot))
    }

    fun getTimetable(): List<TimetableSlot> {
        if (timetableFile.exists()) {
            runCatching {
                return json.decodeFromString<List<TimetableSlot>>(timetableFile.readText())
            }
        }
        return demoTimetable()
    }

    fun saveTimetable(slots: List<TimetableSlot>) {
        timetableFile.writeText(json.encodeToString(slots))
    }

    fun demoSnapshot(): PortalSnapshot = PortalSnapshot(
        studentName = "Demo Student (MSRIT)",
        usn = "1MS23CS001",
        termLabel = "ODD TERM 2026-2027 (Demo)",
        lastSyncedEpochMs = System.currentTimeMillis(),
        isDemoData = true,
        courses = listOf(
            CourseAttendance("CS51", "Software Engineering", 22, 28),
            CourseAttendance("CS52", "Computer Networks", 26, 29),
            CourseAttendance("CS53", "Database Management Systems", 20, 27),
            CourseAttendance("CS54", "Theory of Computation", 24, 28),
            CourseAttendance("CSL55", "DBMS Lab", 10, 11)
        )
    )

    fun demoTimetable(): List<TimetableSlot> = listOf(
        TimetableSlot("mon-1", DayOfWeek.MONDAY, "09:00", "09:55", "CS51", "LH-204", 1),
        TimetableSlot("mon-2", DayOfWeek.MONDAY, "10:00", "10:55", "CS52", "LH-204", 1),
        TimetableSlot("mon-3", DayOfWeek.MONDAY, "11:15", "12:10", "CS53", "LH-301", 1),
        TimetableSlot("tue-1", DayOfWeek.TUESDAY, "09:00", "09:55", "CS53", "LH-301", 1),
        TimetableSlot("tue-2", DayOfWeek.TUESDAY, "10:00", "10:55", "CS54", "LH-204", 1),
        TimetableSlot("tue-3", DayOfWeek.TUESDAY, "14:00", "16:30", "CSL55", "DES-Lab 2", 2),
        TimetableSlot("wed-1", DayOfWeek.WEDNESDAY, "09:00", "09:55", "CS52", "LH-204", 1),
        TimetableSlot("wed-2", DayOfWeek.WEDNESDAY, "10:00", "10:55", "CS51", "LH-204", 1),
        TimetableSlot("thu-1", DayOfWeek.THURSDAY, "09:00", "09:55", "CS54", "LH-204", 1),
        TimetableSlot("thu-2", DayOfWeek.THURSDAY, "11:15", "12:10", "CS53", "LH-301", 1),
        TimetableSlot("fri-1", DayOfWeek.FRIDAY, "09:00", "09:55", "CS51", "LH-204", 1),
        TimetableSlot("fri-2", DayOfWeek.FRIDAY, "10:00", "10:55", "CS52", "LH-204", 1)
    )
}
