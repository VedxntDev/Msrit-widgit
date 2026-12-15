package com.msrit.attendancewidget.domain

import kotlin.math.ceil
import kotlin.math.floor

/**
 * Computes exact attendance percentages and MSRIT threshold buffers (85% standard, 75% minimum).
 */
object SkipImpactCalculator {
    const val MSRIT_STANDARD_TARGET = 0.85
    const val MSRIT_MINIMUM_TARGET = 0.75

    fun calculate(
        attended: Int,
        totalHeld: Int,
        classWeight: Int = 1
    ): SkipImpact {
        val weight = classWeight.coerceAtLeast(1)
        val safeTotal = totalHeld.coerceAtLeast(0)
        val safeAttended = attended.coerceIn(0, safeTotal)

        val currentPct = if (safeTotal == 0) 100.0 else (safeAttended * 100.0) / safeTotal
        val newTotal = safeTotal + weight
        val projectedSkip = (safeAttended * 100.0) / newTotal
        val projectedAttend = ((safeAttended + weight) * 100.0) / newTotal
        val delta = projectedSkip - currentPct

        val healthAfterSkip = when {
            projectedSkip >= 85.0 -> AttendanceHealth.SAFE
            projectedSkip >= 75.0 -> AttendanceHealth.BORDERLINE
            else -> AttendanceHealth.DANGER
        }

        val safeSkips85 = if (safeTotal == 0) {
            0
        } else {
            floor(((safeAttended / MSRIT_STANDARD_TARGET) - safeTotal) + 1e-9).toInt().coerceAtLeast(0)
        }

        return SkipImpact(
            currentPercentage = currentPct,
            projectedIfSkipped = projectedSkip,
            projectedIfAttended = projectedAttend,
            skipDelta = delta,
            healthAfterSkip = healthAfterSkip,
            safeSkipsRemainingAt85 = safeSkips85,
            classesNeededFor85 = classesNeededForTarget(safeAttended, safeTotal, MSRIT_STANDARD_TARGET),
            classesNeededFor75 = classesNeededForTarget(safeAttended, safeTotal, MSRIT_MINIMUM_TARGET)
        )
    }

    private fun classesNeededForTarget(attended: Int, totalHeld: Int, targetRatio: Double): Int {
        if (totalHeld == 0) return 0
        val currentRatio = attended.toDouble() / totalHeld
        if (currentRatio >= targetRatio) return 0
        val raw = ((targetRatio * totalHeld) - attended) / (1.0 - targetRatio)
        return ceil(raw - 1e-9).toInt().coerceAtLeast(0)
    }
}
