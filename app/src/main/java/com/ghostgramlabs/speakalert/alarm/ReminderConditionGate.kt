package com.ghostgramlabs.speakalert.alarm

import android.content.Context
import java.io.File

/**
 * File-based condition hook for silent/conditional reminders.
 *
 * If filesDir/automation/skip_<reminderId>.flag exists, that reminder is considered externally
 * satisfied and its alert is suppressed. A future task editor/importer can manage these flags
 * without changing the alarm engine or storing audio placeholders.
 */
object ReminderConditionGate {
    fun isSatisfied(context: Context, reminderId: Long): Boolean {
        val marker = File(
            context.filesDir,
            "automation/skip_${reminderId}.flag"
        )
        return marker.isFile
    }

    fun setSatisfied(context: Context, reminderId: Long, satisfied: Boolean) {
        val marker = File(context.filesDir, "automation/skip_${reminderId}.flag")
        if (satisfied) {
            marker.parentFile?.mkdirs()
            marker.writeText("satisfiedAt=${System.currentTimeMillis()}\\n")
        } else {
            marker.delete()
        }
    }

    fun markerPath(context: Context, reminderId: Long): String =
        File(context.filesDir, "automation/skip_${reminderId}.flag").absolutePath
}
