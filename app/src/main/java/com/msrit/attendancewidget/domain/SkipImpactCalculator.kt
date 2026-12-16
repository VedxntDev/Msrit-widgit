package com.msrit.attendancewidget.domain

import kotlin.math.ceil
import kotlin.math.floor

/**
 * Computes attendance percentage impact and how many classes can be missed or must be taken
 * against the target threshold (default: 75%).
 */
object SkipImpactCalculator {
    const val DEFAULT_TARGET_PERCENT = 75.0

    fun calculate(
        attended: Int,
        totalHeld: Int,
        classWeight: Int = 1,
        targetPercent: Double = DEFAULT_TARGET_PERCENT
    ): SkipImpact {
        val weight = classWeight.coerceAtLeast(1)
        val safeTotal = totalHeld.coerceAtLeast(0)
        val safeAttended = attended.coerceIn(0, safeTotal)
        val targetRatio = (targetPercent / 100.0).coerceIn(0.01, 0.99)

        val currentPct = if (safeTotal == 0) 100.0 else (safeAttended * 100.0) / safeTotal
        val newTotal = safeTotal + weight
        val projectedSkip = (safeAttended * 100.0) / newTotal
        val projectedAttend = ((safeAttended + weight) * 100.0) / newTotal
        val delta = projectedSkip - currentPct

        val healthAfterSkip = when {
            projectedSkip >= targetPercent + 5.0 -> AttendanceHealth.SAFE
            projectedSkip >= targetPercent -> AttendanceHealth.BORDERLINE
            else -> AttendanceHealth.DANGER
        }

        val safeSkips = if (safeTotal == 0) {
            0
        } else {
            floor(((safeAttended / targetRatio) - safeTotal) + 1e-9).toInt().coerceAtLeast(0)
        }

        val classesNeeded = classesNeededForTarget(safeAttended, safeTotal, targetRatio)

        return SkipImpact(
            currentPercentage = currentPct,
            projectedIfSkipped = projectedSkip,
            projectedIfAttended = projectedAttend,
            skipDelta = delta,
            targetPercentage = targetPercent,
            healthAfterSkip = healthAfterSkip,
            safeSkipsRemaining = safeSkips,
            classesNeededForTarget = classesNeeded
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
