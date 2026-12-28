package com.ghostgramlabs.speakalert.automation

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ghostgramlabs.speakalert.util.FileLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

class AutomationSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val importMessage = AutomationConfig.importFromFolder(applicationContext)
            val ran = AutomationConfig.runDueTasks(applicationContext)
            AutomationConfig.setStatus(applicationContext, "$importMessage Ejecuciones silenciosas: $ran.")
            FileLogger.log("AUTOMATION: $importMessage; ran=$ran")
            Result.success()
        } catch (e: IllegalArgumentException) {
            AutomationConfig.setStatus(applicationContext, "Configuración rechazada: ${e.message}")
            FileLogger.logError("AUTOMATION", "Configuration rejected", e)
            Result.success()
        } catch (e: Exception) {
            FileLogger.logError("AUTOMATION", "Automation sync failed", e)
            Result.retry()
        }
    }

    companion object {
        private const val WORK_NAME = "speakalert_automation_sync"
        fun ensureScheduled(context: Context) {
            val request = PeriodicWorkRequestBuilder<AutomationSyncWorker>(15, TimeUnit.MINUTES).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request
            )
        }
        fun runNow(context: Context) {
            WorkManager.getInstance(context).enqueue(
                androidx.work.OneTimeWorkRequestBuilder<AutomationSyncWorker>().build()
            )
        }
    }
}
