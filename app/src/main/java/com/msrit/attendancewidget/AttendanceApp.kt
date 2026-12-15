package com.msrit.attendancewidget

import android.app.Application
import com.msrit.attendancewidget.sync.AttendanceSyncWorker

class AttendanceApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AttendanceSyncWorker.schedulePeriodic(this, intervalHours = 6L)
    }
}
