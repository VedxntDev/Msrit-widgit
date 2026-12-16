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
            courses = snapshot.courses,
            targetPercent = snapshot.targetPercentage
        )

        provideContent {
            WidgetContent(summary = summary)
        }
    }
}

@Composable
private fun WidgetContent(summary: NextClassSummary?) {
    val bgCard = ColorProvider(Color(0xFF111316))
    val bgInner = ColorProvider(Color(0xFF1A1D22))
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
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (summary == null) {
            Box(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(bgInner)
                    .cornerRadius(14.dp)
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Tap to add timetable & attendance",
                    style = TextStyle(color = textMuted, fontSize = 13.sp)
                )
            }
            return@Column
        }

        // 1. Next Class: Name, Room, Time
        val courseTitle = summary.course?.courseName ?: summary.slot.courseCode
        val timingLabel = formatTimingLabel(summary)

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

        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${summary.slot.courseCode} · $timingLabel",
                style = TextStyle(color = textMuted, fontSize = 11.sp),
                modifier = GlanceModifier.defaultWeight()
            )
            Text(
                text = "↻",
                modifier = GlanceModifier
                    .padding(horizontal = 4.dp)
                    .clickable(actionRunCallback<RefreshWidgetAction>()),
                style = TextStyle(
                    color = accentBlue,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            )
        }

        Spacer(modifier = GlanceModifier.height(10.dp))

        // 2. Skip Impact + Can Miss / Must Take (default 75% target)
        val impact = summary.skipImpact
        if (impact == null) {
            Box(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .background(bgInner)
                    .cornerRadius(12.dp)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text(
                    text = "Tap to add attendance for ${summary.slot.courseCode}",
                    style = TextStyle(color = textMuted, fontSize = 12.sp)
                )
            }
        } else {
            val statusColor = when (impact.healthAfterSkip) {
                AttendanceHealth.SAFE -> ColorProvider(Color(0xFF34D399))
                AttendanceHealth.BORDERLINE -> ColorProvider(Color(0xFFFBBF24))
                AttendanceHealth.DANGER -> ColorProvider(Color(0xFFF87171))
            }
            val missOrTakeText = if (impact.classesNeededForTarget > 0) {
                "Must take ${impact.classesNeededForTarget}"
            } else {
                "Can miss ${impact.safeSkipsRemaining}"
            }

            Column(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .background(bgInner)
                    .cornerRadius(12.dp)
                    .padding(horizontal = 12.dp, vertical = 9.dp)
            ) {
                Text(
                    text = String.format(
                        Locale.US,
                        "Skip: %.1f%% → %.1f%% (%.1f%%)",
                        impact.currentPercentage,
                        impact.projectedIfSkipped,
                        impact.skipDelta
                    ),
                    style = TextStyle(
                        color = textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                )
                Spacer(modifier = GlanceModifier.height(3.dp))
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = missOrTakeText,
                        style = TextStyle(
                            color = statusColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Spacer(modifier = GlanceModifier.defaultWeight())
                    Text(
                        text = "Target ${impact.targetPercentage.toInt()}%",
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
