package com.msrit.attendancewidget.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.msrit.attendancewidget.MainActivity
import com.msrit.attendancewidget.data.AppRepository
import com.msrit.attendancewidget.domain.AttendanceHealth
import com.msrit.attendancewidget.domain.NextClassResolver
import com.msrit.attendancewidget.domain.NextClassSummary
import com.msrit.attendancewidget.sync.AttendanceSyncWorker
import java.time.LocalDateTime
import java.time.format.TextStyle as JavaTextStyle
import java.util.Locale

class AttendanceWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = AttendanceWidget()
}

class RefreshWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        AttendanceSyncWorker.enqueueImmediate(context)
        AttendanceWidget().update(context, glanceId)
    }
}

class AttendanceWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = AppRepository(context)
        val snapshot = repo.getSnapshot()
        val timetable = repo.getTimetable()
        val summary = NextClassResolver.resolveNextClass(
            now = LocalDateTime.now(),
            timetable = timetable,
            courses = snapshot.courses
        )

        provideContent {
            WidgetContent(summary = summary, isDemo = snapshot.isDemoData)
        }
    }
}

@Composable
private fun WidgetContent(summary: NextClassSummary?, isDemo: Boolean) {
    val bgCard = ColorProvider(Color(0xFF121417))
    val bgSubCard = ColorProvider(Color(0xFF1C2026))
    val textPrimary = ColorProvider(Color(0xFFF3F5F7))
    val textMuted = ColorProvider(Color(0xFF9AA3AF))
    val accentBlue = ColorProvider(Color(0xFF60A5FA))

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(bgCard)
            .cornerRadius(20.dp)
            .padding(14.dp)
            .clickable(actionStartActivity<MainActivity>()),
        verticalAlignment = Alignment.Top
    ) {
        // Header row
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isDemo) "MSRIT · DEMO" else "MSRIT · NEXT CLASS",
                style = TextStyle(
                    color = textMuted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            )
            Spacer(modifier = GlanceModifier.defaultWeight())
            Text(
                text = "↻ Refresh",
                modifier = GlanceModifier
                    .padding(horizontal = 6.dp, vertical = 2.dp)
                    .clickable(actionRunCallback<RefreshWidgetAction>()),
                style = TextStyle(
                    color = accentBlue,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            )
        }

        Spacer(modifier = GlanceModifier.height(8.dp))

        if (summary == null) {
            Box(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(bgSubCard)
                    .cornerRadius(14.dp)
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No classes in timetable. Tap to add.",
                    style = TextStyle(color = textMuted, fontSize = 13.sp)
                )
            }
            return@Column
        }

        // 1. WHERE'S MY NEXT CLASS?
        val courseTitle = summary.course?.courseName ?: summary.slot.courseCode
        val timingLabel = formatTimingLabel(summary)

        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .background(bgSubCard)
                .cornerRadius(12.dp)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = courseTitle,
                    maxLines = 1,
                    style = TextStyle(
                        color = textPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    modifier = GlanceModifier.defaultWeight()
                )
                Spacer(modifier = GlanceModifier.width(8.dp))
                Text(
                    text = summary.slot.room,
                    style = TextStyle(
                        color = accentBlue,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                )
            }
            Spacer(modifier = GlanceModifier.height(2.dp))
            Text(
                text = "${summary.slot.courseCode} · $timingLabel",
                style = TextStyle(color = textMuted, fontSize = 11.sp)
            )
        }

        Spacer(modifier = GlanceModifier.height(8.dp))

        // 2. IF I SKIP IT, WHAT HAPPENS TO MY ATTENDANCE?
        val impact = summary.skipImpact
        if (impact == null) {
            Text(
                text = "Sync parents.msrit.edu to see skip impact",
                style = TextStyle(color = textMuted, fontSize = 12.sp)
            )
        } else {
            val statusColor = when (impact.healthAfterSkip) {
                AttendanceHealth.SAFE -> ColorProvider(Color(0xFF34D399))
                AttendanceHealth.BORDERLINE -> ColorProvider(Color(0xFFFBBF24))
                AttendanceHealth.DANGER -> ColorProvider(Color(0xFFF87171))
            }
            val statusLabel = when (impact.healthAfterSkip) {
                AttendanceHealth.SAFE -> "SAFE (≥85%)"
                AttendanceHealth.BORDERLINE -> "BORDERLINE (75–85%)"
                AttendanceHealth.DANGER -> "DANGER (<75%)"
            }
            val actionHint = when {
                impact.safeSkipsRemainingAt85 > 0 ->
                    "Can skip ${impact.safeSkipsRemainingAt85} more"
                impact.classesNeededFor85 > 0 ->
                    "Attend ${impact.classesNeededFor85} for 85%"
                else -> "At 85% edge"
            }

            Column(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .background(bgSubCard)
                    .cornerRadius(12.dp)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = String.format(
                            Locale.US,
                            "If skipped: %.1f%% → %.1f%% (%.1f%%)",
                            impact.currentPercentage,
                            impact.projectedIfSkipped,
                            impact.skipDelta
                        ),
                        style = TextStyle(
                            color = textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        modifier = GlanceModifier.defaultWeight()
                    )
                }
                Spacer(modifier = GlanceModifier.height(3.dp))
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = statusLabel,
                        style = TextStyle(
                            color = statusColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Spacer(modifier = GlanceModifier.defaultWeight())
                    Text(
                        text = actionHint,
                        style = TextStyle(color = textMuted, fontSize = 11.sp)
                    )
                }
            }
        }
    }
}

private fun formatTimingLabel(summary: NextClassSummary): String {
    val slot = summary.slot
    return when {
        summary.isOngoing -> "Now (${slot.startTime}–${slot.endTime})"
        summary.isToday && summary.minutesUntilStart < 60 ->
            "in ${summary.minutesUntilStart}m (${slot.startTime})"
        summary.isToday -> {
            val hrs = summary.minutesUntilStart / 60
            val mins = summary.minutesUntilStart % 60
            "in ${hrs}h ${mins}m (${slot.startTime})"
        }
        else -> {
            val dayName = slot.dayOfWeek.getDisplayName(JavaTextStyle.SHORT, Locale.US)
            "$dayName · ${slot.startTime}"
        }
    }
}
