package com.ghostgramlabs.speakalert.automation

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.ghostgramlabs.speakalert.alarm.ReminderConditionGate
import com.ghostgramlabs.speakalert.data.backup.ReminderBackupManager
import com.ghostgramlabs.speakalert.data.model.ReminderEntity
import com.ghostgramlabs.speakalert.VoiceReminderApp
import org.json.JSONObject
import org.json.JSONArray
import java.io.File
import java.util.concurrent.TimeUnit

object AutomationConfig {
    private const val PREFS = "speakalert_automation"
    private const val KEY_TREE = "config_tree_uri"
    private const val KEY_JSON = "config_json"
    private const val KEY_SYNCED = "last_sync"
    private const val KEY_STATUS = "last_status"

    fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun treeUri(context: Context): Uri? = prefs(context).getString(KEY_TREE, null)?.let(Uri::parse)
    fun saveTree(context: Context, uri: Uri) {
        prefs(context).edit().putString(KEY_TREE, uri.toString()).apply()
    }
    fun savedJson(context: Context): String = prefs(context).getString(KEY_JSON, """{"version":1,"tasks":[]}""")!!
    fun lastSync(context: Context): Long = prefs(context).getLong(KEY_SYNCED, 0L)
    fun lastStatus(context: Context): String = prefs(context).getString(KEY_STATUS, "Todavía no se importó ninguna configuración")!!
    fun setStatus(context: Context, status: String) {
        prefs(context).edit().putString(KEY_STATUS, status).putLong(KEY_SYNCED, System.currentTimeMillis()).apply()
    }

    fun importFromFolder(context: Context): String {
        val uri = treeUri(context) ?: return "Elegí primero una carpeta de configuración."
        val folder = DocumentFile.fromTreeUri(context, uri) ?: return "No se puede abrir la carpeta elegida."
        val file = folder.findFile("automation.json") ?: return "No encontré automation.json en la carpeta."
        val raw = context.contentResolver.openInputStream(file.uri)?.bufferedReader()?.use { it.readText() }
            ?: return "No pude leer automation.json."
        val root = JSONObject(raw)
        require(root.optInt("version", -1) == 1) { "Versión JSON no compatible. Se esperaba version=1." }
        val tasks = root.optJSONArray("tasks") ?: throw IllegalArgumentException("Falta el array tasks.")
        val ids = mutableSetOf<String>()
        for (i in 0 until tasks.length()) {
            val task = tasks.getJSONObject(i)
            val id = task.optString("id")
            require(id.isNotBlank() && ids.add(id)) { "Cada tarea necesita un id único." }
            require(task.optBoolean("enabled", true).not() || task.optString("action") in
                setOf("SET_REMINDER_SATISFIED", "CLEAR_REMINDER_SATISFIED", "BACKUP_ACTIVE_REMINDERS", "CREATE_REMINDER")) {
                "Acción no reconocida en tarea $id."
            }
            require(task.optLong("intervalMinutes", 0L) >= 15L) { "La tarea $id necesita intervalMinutes de 15 o más." }
            if (task.optString("action") == "CREATE_REMINDER") {
                require(task.optLong("triggerAt", 0L) > 0L) { "La tarea $id necesita triggerAt en milisegundos Unix." }
                require(task.optString("text").isNotBlank()) { "La tarea $id necesita text." }
            }
            if (task.optString("action").contains("REMINDER") && task.optString("action") != "CREATE_REMINDER") {
                require(task.optLong("reminderId", -1L) > 0L) { "La tarea $id necesita un reminderId válido." }
            }
        }
        // Replace is deliberate: this file is a complete desired-state manifest, not a patch.
        prefs(context).edit().putString(KEY_JSON, root.toString()).apply()
        setStatus(context, "Configuración importada: ${tasks.length()} tareas.")
        return "Importadas ${tasks.length()} tareas. La configuración anterior fue reemplazada."
    }

    fun taskCount(context: Context): Int =
        runCatching { JSONObject(savedJson(context)).optJSONArray("tasks")?.length() ?: 0 }.getOrDefault(0)

    suspend fun runDueTasks(context: Context): Int {
        val tasks = JSONObject(savedJson(context)).optJSONArray("tasks") ?: JSONArray()
        val p = prefs(context)
        val now = System.currentTimeMillis()
        var ran = 0
        for (i in 0 until tasks.length()) {
            val task = tasks.getJSONObject(i)
            if (!task.optBoolean("enabled", true)) continue
            val id = task.getString("id")
            val interval = task.getLong("intervalMinutes")
            val last = p.getLong("task_last_$id", 0L)
            if (now - last < TimeUnit.MINUTES.toMillis(interval)) continue
            when (task.getString("action")) {
                "SET_REMINDER_SATISFIED" ->
                    ReminderConditionGate.setSatisfied(context, task.getLong("reminderId"), true)
                "CLEAR_REMINDER_SATISFIED" ->
                    ReminderConditionGate.setSatisfied(context, task.getLong("reminderId"), false)
                "BACKUP_ACTIVE_REMINDERS" -> {
                    val app = context.applicationContext as VoiceReminderApp
                    val reminders = app.container.reminderRepository.getAllActiveReminders()
                    val dest = File(context.filesDir, "automation/speakalert-autobackup.zip")
                    ReminderBackupManager.exportToFile(context, dest, reminders)
                }
                "CREATE_REMINDER" -> {
                    val triggerAt = task.getLong("triggerAt")
                    val onceKey = "created_${id}_$triggerAt"
                    if (!p.getBoolean(onceKey, false)) {
                        require(triggerAt > now - TimeUnit.MINUTES.toMillis(5)) {
                            "La tarea $id tiene una fecha demasiado antigua."
                        }
                        val app = context.applicationContext as VoiceReminderApp
                        val title = task.optString("title").ifBlank { task.optString("text").take(60) }
                        val reminderId = app.container.reminderRepository.insertReminder(
                            ReminderEntity(
                                title = title,
                                reminderText = task.getString("text"),
                                nextTriggerAt = triggerAt
                            )
                        )
                        val created = app.container.reminderRepository.getReminder(reminderId)
                            ?: throw IllegalStateException("No pude recuperar el recordatorio creado.")
                        app.container.alarmScheduler.schedule(created)
                        p.edit().putBoolean(onceKey, true).apply()
                    }
                }
            }
            p.edit().putLong("task_last_$id", now).apply()
            ran++
        }
        return ran
    }
}
