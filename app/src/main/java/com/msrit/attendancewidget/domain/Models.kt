package com.msrit.attendancewidget.domain

import kotlinx.serialization.Serializable
import java.time.DayOfWeek

@Serializable
data class CourseAttendance(
    val courseCode: String,
    val courseName: String,
    val classesAttended: Int,
    val totalClassesHeld: Int
) {
    val percentage: Double
        get() = if (totalClassesHeld <= 0) 100.0 else (classesAttended * 100.0) / totalClassesHeld
}

@Serializable
data class TimetableSlot(
    val id: String,
    val dayOfWeek: DayOfWeek,
    val startTime: String, // HH:mm (24h), e.g. "09:00"
    val endTime: String,   // HH:mm (24h), e.g. "09:55"
    val courseCode: String,
    val room: String,
    val classWeight: Int = 1 // 1 for 1h lecture, 2 or 3 for labs
)

enum class AttendanceHealth {
    SAFE,       // >= 85% (MSRIT standard)
    BORDERLINE, // 75% .. <85% (condonation zone)
    DANGER      // < 75% (below minimum)
}

data class SkipImpact(
    val currentPercentage: Double,
    val projectedIfSkipped: Double,
    val projectedIfAttended: Double,
    val skipDelta: Double,
    val healthAfterSkip: AttendanceHealth,
    val safeSkipsRemainingAt85: Int,
    val classesNeededFor85: Int,
    val classesNeededFor75: Int
)

data class NextClassSummary(
    val slot: TimetableSlot,
    val course: CourseAttendance?,
    val skipImpact: SkipImpact?,
    val isOngoing: Boolean,
    val isToday: Boolean,
    val minutesUntilStart: Long
)

@Serializable
data class PortalSnapshot(
    val studentName: String = "",
    val usn: String = "",
    val termLabel: String = "",
    val lastSyncedEpochMs: Long = 0L,
    val isDemoData: Boolean = false,
    val courses: List<CourseAttendance> = emptyList()
)
