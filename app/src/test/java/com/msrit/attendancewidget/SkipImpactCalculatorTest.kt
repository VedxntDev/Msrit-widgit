package com.msrit.attendancewidget

import com.msrit.attendancewidget.domain.AttendanceHealth
import com.msrit.attendancewidget.domain.CourseAttendance
import com.msrit.attendancewidget.domain.NextClassResolver
import com.msrit.attendancewidget.domain.SkipImpactCalculator
import com.msrit.attendancewidget.domain.TimetableSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDateTime

class SkipImpactCalculatorTest {

    @Test
    fun `skipping one class drops percentage accurately`() {
        // 22 / 28 = 78.57% -> skip 1 -> 22 / 29 = 75.86%
        val impact = SkipImpactCalculator.calculate(attended = 22, totalHeld = 28, classWeight = 1)
        assertEquals(78.57, impact.currentPercentage, 0.05)
        assertEquals(75.86, impact.projectedIfSkipped, 0.05)
        assertEquals(AttendanceHealth.BORDERLINE, impact.healthAfterSkip)
        assertEquals(12, impact.classesNeededFor85)
        assertEquals(0, impact.classesNeededFor75)
    }

    @Test
    fun `safe skips at 85 percent computed correctly`() {
        // 26 / 29 = 89.66% -> floor(26 / 0.85 - 29) = floor(30.58 - 29) = 1 safe skip
        val impact = SkipImpactCalculator.calculate(attended = 26, totalHeld = 29, classWeight = 1)
        assertEquals(1, impact.safeSkipsRemainingAt85)
        assertEquals(AttendanceHealth.SAFE, impact.healthAfterSkip)
    }

    @Test
    fun `next class resolver picks upcoming class today`() {
        val now = LocalDateTime.of(2026, 12, 15, 9, 30) // Tuesday 09:30
        val slots = listOf(
            TimetableSlot("t1", DayOfWeek.TUESDAY, "09:00", "09:55", "CS51", "LH-204"),
            TimetableSlot("t2", DayOfWeek.TUESDAY, "10:00", "10:55", "CS52", "LH-204")
        )
        val courses = listOf(CourseAttendance("CS52", "Computer Networks", 26, 29))

        val next = NextClassResolver.resolveNextClass(now, slots, courses, ongoingGraceMinutes = 15)
        assertNotNull(next)
        assertEquals("CS52", next!!.slot.courseCode)
        assertTrue(next.isToday)
        assertEquals(30L, next.minutesUntilStart)
    }
}
