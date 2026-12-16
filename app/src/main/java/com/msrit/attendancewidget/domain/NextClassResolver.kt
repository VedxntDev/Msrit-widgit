package com.msrit.attendancewidget.domain

import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * Finds the next scheduled class from the weekly timetable and attaches attendance skip-impact.
 */
object NextClassResolver {
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    fun resolveNextClass(
        now: LocalDateTime,
        timetable: List<TimetableSlot>,
        courses: List<CourseAttendance>,
        ongoingGraceMinutes: Long = 15L,
        targetPercent: Double = SkipImpactCalculator.DEFAULT_TARGET_PERCENT
    ): NextClassSummary? {
        if (timetable.isEmpty()) return null

        val courseByCode = courses.associateBy { it.courseCode.trim().uppercase() }
        val today = now.dayOfWeek
        val nowTime = now.toLocalTime()

        // 1. Check today's classes: either starting in the future, or started within grace window
        val todayCandidates = timetable
            .filter { it.dayOfWeek == today }
            .sortedBy { parseTime(it.startTime) }

        for (slot in todayCandidates) {
            val start = parseTime(slot.startTime)
            val end = parseTime(slot.endTime)
            val minutesSinceStart = Duration.between(start, nowTime).toMinutes()
            val isOngoingWithinGrace = nowTime >= start && nowTime < end && minutesSinceStart <= ongoingGraceMinutes

            if (start > nowTime || isOngoingWithinGrace) {
                val course = courseByCode[slot.courseCode.trim().uppercase()]
                val impact = course?.let {
                    SkipImpactCalculator.calculate(
                        attended = it.classesAttended,
                        totalHeld = it.totalClassesHeld,
                        classWeight = slot.classWeight,
                        targetPercent = targetPercent
                    )
                }
                return NextClassSummary(
                    slot = slot,
                    course = course,
                    skipImpact = impact,
                    isOngoing = isOngoingWithinGrace,
                    isToday = true,
                    minutesUntilStart = Duration.between(nowTime, start).toMinutes()
                )
            }
        }

        // 2. Otherwise look ahead up to 7 days for the next scheduled class
        for (offsetDays in 1L..7L) {
            val targetDate = now.toLocalDate().plusDays(offsetDays)
            val targetDay = targetDate.dayOfWeek
            val nextDaySlot = timetable
                .filter { it.dayOfWeek == targetDay }
                .minByOrNull { parseTime(it.startTime) }

            if (nextDaySlot != null) {
                val startDateTime = LocalDateTime.of(targetDate, parseTime(nextDaySlot.startTime))
                val course = courseByCode[nextDaySlot.courseCode.trim().uppercase()]
                val impact = course?.let {
                    SkipImpactCalculator.calculate(
                        attended = it.classesAttended,
                        totalHeld = it.totalClassesHeld,
                        classWeight = nextDaySlot.classWeight,
                        targetPercent = targetPercent
                    )
                }
                return NextClassSummary(
                    slot = nextDaySlot,
                    course = course,
                    skipImpact = impact,
                    isOngoing = false,
                    isToday = false,
                    minutesUntilStart = Duration.between(now, startDateTime).toMinutes()
                )
            }
        }

        return null
    }

    private fun parseTime(value: String): LocalTime = LocalTime.parse(value.trim(), timeFormatter)
}
