package com.ghostgramlabs.speakalert.alarm

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ghostgramlabs.speakalert.VoiceReminderApp
import com.ghostgramlabs.speakalert.data.backup.ReminderBackupManager
import com.ghostgramlabs.speakalert.util.FileLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Keeps a rolling, app-private ZIP snapshot of active reminders and their audio.
 * WorkManager owns persistence across process death and device reboot.
 */
class SpeakAlertAutoBackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val app = applicationContext as VoiceReminderApp
            val reminders = app.container.reminderRepository.getAllActiveReminders()
            val destination = File(
                applicationContext.filesDir,
                "automation/speakalert-autobackup.zip"
            )
            val count = ReminderBackupManager.exportToFile(
                applicationContext,
                destination,
                reminders
            )
            FileLogger.log("AUTOMATION: Automatic backup completed; reminders=$count, bytes=${destination.length()}")
            Result.success()
        } catch (error: Exception) {
            FileLogger.logError("AUTOMATION", "Automatic backup failed", error)
            Result.retry()
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "speakalert_automatic_backup"

        /** Default: run every two hours. WorkManager's minimum periodic interval is 15 minutes. */
        fun ensureScheduled(context: Context) {
            val request = PeriodicWorkRequestBuilder<SpeakAlertAutoBackupWorker>(
                2, TimeUnit.HOURS
            )
                .setInitialDelay(2, TimeUnit.HOURS)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
