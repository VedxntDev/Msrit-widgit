package com.msrit.attendancewidget.sync

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.msrit.attendancewidget.data.AppRepository
import com.msrit.attendancewidget.data.ContineoClient
import com.msrit.attendancewidget.data.PortalFetchResult
import com.msrit.attendancewidget.widget.AttendanceWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

class AttendanceSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val repo = AppRepository(applicationContext)
        val creds = repo.getCredentials()

        if (creds != null) {
            val client = ContineoClient()
            when (val result = client.fetchAttendance(creds.usn, creds.dobIso)) {
                is PortalFetchResult.Success -> repo.saveSnapshot(result.snapshot)
                is PortalFetchResult.Error -> {
                    // Keep last cached snapshot; only retry on transient network errors
                    if (!result.isCaptchaRequired && runAttemptCount < 2) {
                        return@withContext Result.retry()
                    }
                }
            }
        }

        // Refresh widget UI regardless so Next Class & countdown stay current
        AttendanceWidget().updateAll(applicationContext)
        Result.success()
    }

    companion object {
        private const val PERIODIC_WORK_NAME = "msrit_attendance_periodic_sync"
        private const val IMMEDIATE_WORK_NAME = "msrit_attendance_immediate_sync"

        fun schedulePeriodic(context: Context, intervalHours: Long = 6L) {
            val request = PeriodicWorkRequestBuilder<AttendanceSyncWorker>(
                intervalHours.coerceAtLeast(1L),
                TimeUnit.HOURS
            ).build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }

        fun enqueueImmediate(context: Context) {
            val request = OneTimeWorkRequestBuilder<AttendanceSyncWorker>().build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }
}
