package com.msrit.attendancewidget

import com.msrit.attendancewidget.domain.AttendanceHealth
import com.msrit.attendancewidget.domain.ChromePasteParser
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
    fun `default 75 percent target computes can miss and percentage drop`() {
        // 22 / 28 = 78.57% -> skip 1 -> 22 / 29 = 75.86%
        // At 75% target: floor(22 / 0.75 - 28) = floor(29.33 - 28) = 1 class can be missed
        val impact = SkipImpactCalculator.calculate(attended = 22, totalHeld = 28, classWeight = 1)
        assertEquals(75.0, impact.targetPercentage, 0.01)
        assertEquals(78.57, impact.currentPercentage, 0.05)
        assertEquals(75.86, impact.projectedIfSkipped, 0.05)
        assertEquals(AttendanceHealth.BORDERLINE, impact.healthAfterSkip)
        assertEquals(1, impact.safeSkipsRemaining)
        assertEquals(0, impact.classesNeededForTarget)
    }

    @Test
    fun `below 75 percent computes must take classes accurately`() {
        // 18 / 28 = 64.29% -> need ceil((0.75 * 28 - 18) / 0.25) = ceil(3 / 0.25) = 12
        val impact = SkipImpactCalculator.calculate(attended = 18, totalHeld = 28, classWeight = 1)
        assertEquals(AttendanceHealth.DANGER, impact.healthAfterSkip)
        assertEquals(0, impact.safeSkipsRemaining)
        assertEquals(12, impact.classesNeededForTarget)
    }

    @Test
    fun `next class resolver picks upcoming class today`() {
        val now = LocalDateTime.of(2026, 12, 15, 9, 30)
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

    @Test
    fun `chrome paste parser extracts courses from copied table text`() {
        val raw = """
            CS51    Software Engineering    22/28   78.57%
            CS52    Computer Networks       26 29   89.66%
        """.trimIndent()
        val parsed = ChromePasteParser.parse(raw)
        assertEquals(2, parsed.size)
        assertEquals("CS51", parsed[0].courseCode)
        assertEquals(22, parsed[0].classesAttended)
        assertEquals(28, parsed[0].totalClassesHeld)
        assertEquals("CS52", parsed[1].courseCode)
        assertEquals(26, parsed[1].classesAttended)
        assertEquals(29, parsed[1].totalClassesHeld)
    }
}
