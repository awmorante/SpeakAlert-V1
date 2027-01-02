package com.ghostgramlabs.speakalert.automation

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.ghostgramlabs.speakalert.VoiceReminderApp
import com.ghostgramlabs.speakalert.alarm.ReminderConditionGate
import com.ghostgramlabs.speakalert.data.backup.ReminderBackupManager
import com.ghostgramlabs.speakalert.data.model.ReminderEntity
import com.ghostgramlabs.speakalert.domain.RecurrenceUtils
import com.ghostgramlabs.speakalert.domain.models.MissedPolicy
import com.ghostgramlabs.speakalert.domain.models.RecurrenceType
import com.ghostgramlabs.speakalert.util.FileLogger
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.CancellationException
import java.util.concurrent.TimeUnit

object AutomationConfig {
    private const val PREFS = "speakalert_automation"
    private const val KEY_TREE = "config_tree_uri"
    private const val KEY_JSON = "config_json"
    private const val KEY_SYNCED = "last_sync"
    private const val KEY_STATUS = "last_status"

    private val supportedActions = setOf(
        "SET_REMINDER_SATISFIED",
        "CLEAR_REMINDER_SATISFIED",
        "BACKUP_ACTIVE_REMINDERS",
        "CREATE_REMINDER",
        "UPDATE_REMINDER",
        "DELETE_REMINDER",
        "COMPLETE_REMINDER"
    )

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
            val action = task.optString("action")
            require(id.isNotBlank() && ids.add(id)) { "Cada tarea necesita un id único." }
            require(action in supportedActions) { "Acción no reconocida en tarea $id." }
            require(task.optLong("intervalMinutes", 0L) >= 15L) {
                "La tarea $id necesita intervalMinutes de 15 o más."
            }
            when (action) {
                "CREATE_REMINDER" -> validateReminder(task, id, requireTrigger = true)
                "UPDATE_REMINDER" -> {
                    require(task.optLong("reminderId", -1L) > 0L) { "La tarea $id necesita reminderId." }
                    validateReminder(task, id, requireTrigger = false)
                }
                "DELETE_REMINDER", "COMPLETE_REMINDER",
                "SET_REMINDER_SATISFIED", "CLEAR_REMINDER_SATISFIED" ->
                    require(task.optLong("reminderId", -1L) > 0L) { "La tarea $id necesita reminderId." }
            }
        }
        // This file is a complete desired-state manifest, not a patch.
        prefs(context).edit().putString(KEY_JSON, root.toString()).apply()
        setStatus(context, "Configuración importada: ${tasks.length()} tareas.")
        return "Importadas ${tasks.length()} tareas. La configuración anterior fue reemplazada."
    }

    private fun validateReminder(task: JSONObject, id: String, requireTrigger: Boolean) {
        if (requireTrigger) {
            require(task.optLong("triggerAt", 0L) > 0L) {
                "La tarea $id necesita triggerAt en milisegundos Unix."
            }
        }
        if (task.has("text")) {
            require(task.optString("text").isNotBlank()) { "La tarea $id tiene text vacío." }
        }
        if (requireTrigger) {
            require(task.optString("text").isNotBlank() || task.optString("audioFile").isNotBlank()) {
                "La tarea $id necesita text o audioFile."
            }
        }
        if (task.has("audioFile")) {
            require(task.optString("audioFile").isNotBlank()) { "audioFile no puede estar vacío en tarea $id." }
        }
        if (task.has("recurrenceType")) {
            val type = runCatching { RecurrenceType.valueOf(task.getString("recurrenceType")) }
                .getOrElse { throw IllegalArgumentException("recurrenceType inválido en tarea $id.") }
            if (type != RecurrenceType.NONE && type != RecurrenceType.DAILY && type != RecurrenceType.YEARLY) {
                require(task.has("recurrence") || task.has("recurrenceJson")) {
                    "La tarea $id necesita recurrence para $type."
                }
            }
        }
        if (task.has("followUpCheckMinutes")) {
            require(task.optInt("followUpCheckMinutes", 0) >= 0) {
                "followUpCheckMinutes no puede ser negativo en tarea $id."
            }
        }
    }

    fun taskCount(context: Context): Int =
        runCatching { JSONObject(savedJson(context)).optJSONArray("tasks")?.length() ?: 0 }.getOrDefault(0)

    private fun recurrenceJson(task: JSONObject, fallback: String? = null): String? {
        val value = when {
            task.has("recurrence") -> task.opt("recurrence")
            task.has("recurrenceJson") -> task.opt("recurrenceJson")
            else -> return fallback
        }
        return when (value) {
            null, JSONObject.NULL -> null
            is JSONObject, is JSONArray -> value.toString()
            is String -> value.takeIf { it.isNotBlank() }
            else -> throw IllegalArgumentException("recurrence debe ser un objeto JSON.")
        }
    }

    private fun recurrenceType(task: JSONObject, fallback: RecurrenceType = RecurrenceType.NONE): RecurrenceType =
        if (task.has("recurrenceType")) RecurrenceType.valueOf(task.getString("recurrenceType")) else fallback

    private fun missedPolicy(task: JSONObject, fallback: MissedPolicy = MissedPolicy.SKIP_TO_NEXT): MissedPolicy =
        if (task.has("missedPolicy")) MissedPolicy.valueOf(task.getString("missedPolicy")) else fallback

    private fun buildReminder(
        context: Context,
        task: JSONObject,
        existing: ReminderEntity? = null
    ): ReminderEntity {
        val triggerAt = if (task.has("triggerAt")) task.getLong("triggerAt") else
            existing?.nextTriggerAt ?: throw IllegalArgumentException("Falta triggerAt.")
        val text = if (task.has("text")) task.optString("text").takeIf { it.isNotBlank() } else existing?.reminderText
        val title = if (task.has("title")) task.optString("title").takeIf { it.isNotBlank() } else existing?.title
        val type = recurrenceType(task, existing?.recurrenceType ?: RecurrenceType.NONE)
        val json = recurrenceJson(task, existing?.recurrenceJson)
        val policy = missedPolicy(task, existing?.missedPolicy ?: MissedPolicy.SKIP_TO_NEXT)
        val followUp = if (task.has("followUpCheckMinutes")) task.optInt("followUpCheckMinutes") else
            existing?.followUpCheckMinutes ?: 0
        val loop = if (task.has("loopPlayback")) task.optBoolean("loopPlayback") else
            existing?.loopPlayback ?: false

        var audioPath = existing?.audioPath
        if (task.optBoolean("clearAudio", false)) audioPath = null
        if (task.has("audioFile")) {
            val folderUri = treeUri(context) ?: throw IllegalArgumentException("No hay carpeta configurada.")
            val folder = DocumentFile.fromTreeUri(context, folderUri)
                ?: throw IllegalArgumentException("No puedo abrir la carpeta configurada.")
            val audio = folder.findFile(task.getString("audioFile"))
                ?: throw IllegalArgumentException("No encontré el audio ${task.getString("audioFile")} en la carpeta.")
            require(audio.isFile) { "audioFile debe señalar un archivo, no una carpeta." }
            audioPath = audio.uri.toString()
        }
        require(!text.isNullOrBlank() || !audioPath.isNullOrBlank()) { "El recordatorio necesita texto o audio." }
        require(triggerAt > 0L) { "triggerAt debe ser una fecha válida." }
        if (type != RecurrenceType.NONE) {
            if (type == RecurrenceType.WEEKLY || type == RecurrenceType.MONTHLY || type == RecurrenceType.CUSTOM) {
                require(!json.isNullOrBlank() && RecurrenceUtils.fromJson(type, json) != null) {
                    "La regla recurrence no es válida para $type."
                }
            }
        }
        var finalTrigger = triggerAt
        if (type != RecurrenceType.NONE) {
            val draft = ReminderEntity(
                nextTriggerAt = triggerAt,
                recurrenceType = type,
                recurrenceJson = json
            )
            val base = if (triggerAt > System.currentTimeMillis()) triggerAt - 1L else System.currentTimeMillis()
            finalTrigger = RecurrenceUtils.computeNextTrigger(draft, base)
                ?: throw IllegalArgumentException("No pude calcular la próxima fecha para la recurrencia.")
        } else {
            require(triggerAt > System.currentTimeMillis() - TimeUnit.MINUTES.toMillis(5)) {
                "La fecha del recordatorio ya pasó."
            }
        }

        return (existing ?: ReminderEntity(nextTriggerAt = finalTrigger)).copy(
            title = title,
            reminderText = text,
            audioPath = audioPath,
            nextTriggerAt = finalTrigger,
            recurrenceType = type,
            recurrenceJson = json,
            missedPolicy = policy,
            loopPlayback = loop,
            followUpCheckMinutes = followUp,
            snoozeUntil = null,
            isCompleted = false,
            completedAt = null
        )
    }

    suspend fun runDueTasks(context: Context): Int {
        val tasks = JSONObject(savedJson(context)).optJSONArray("tasks") ?: JSONArray()
        val p = prefs(context)
        val now = System.currentTimeMillis()
        val app = context.applicationContext as VoiceReminderApp
        var ran = 0
        val failures = mutableListOf<String>()
        for (i in 0 until tasks.length()) {
            val task = tasks.getJSONObject(i)
            if (!task.optBoolean("enabled", true)) continue
            val id = task.getString("id")
            val action = task.getString("action")
            val interval = task.getLong("intervalMinutes")
            val taskHash = task.toString().hashCode().toString()
            val last = p.getLong("task_last_$id", 0L)
            val oldHash = p.getString("task_hash_$id", null)
            val isOneShotMutation = action in setOf(
                "CREATE_REMINDER", "UPDATE_REMINDER", "DELETE_REMINDER", "COMPLETE_REMINDER"
            )
            if (isOneShotMutation) {
                if (oldHash == taskHash) continue
            } else if (now - last < TimeUnit.MINUTES.toMillis(interval)) {
                continue
            }

            // Una tarea con error no debe frenar a las que vienen después.
            try {
                when (action) {
                    "SET_REMINDER_SATISFIED" ->
                        ReminderConditionGate.setSatisfied(context, task.getLong("reminderId"), true)
                    "CLEAR_REMINDER_SATISFIED" ->
                        ReminderConditionGate.setSatisfied(context, task.getLong("reminderId"), false)
                    "BACKUP_ACTIVE_REMINDERS" -> {
                        val reminders = app.container.reminderRepository.getAllActiveReminders()
                        val dest = File(context.filesDir, "automation/speakalert-autobackup.zip")
                        ReminderBackupManager.exportToFile(context, dest, reminders)
                    }
                    "CREATE_REMINDER" -> {
                        val createdIdKey = "created_reminder_$id"
                        val previousId = p.getLong(createdIdKey, 0L)
                        if (previousId > 0L) {
                            val existing = app.container.reminderRepository.getReminder(previousId)
                            if (existing != null) {
                                val updated = buildReminder(context, task, existing)
                                app.container.reminderRepository.updateReminder(updated)
                                app.container.alarmScheduler.schedule(updated)
                            } else {
                                val created = buildReminder(context, task)
                                val newId = app.container.reminderRepository.insertReminder(created)
                                app.container.reminderRepository.getReminder(newId)?.let {
                                    app.container.alarmScheduler.schedule(it)
                                }
                                p.edit().putLong(createdIdKey, newId).apply()
                            }
                        } else {
                            val created = buildReminder(context, task)
                            val newId = app.container.reminderRepository.insertReminder(created)
                            app.container.reminderRepository.getReminder(newId)?.let {
                                app.container.alarmScheduler.schedule(it)
                            }
                            p.edit().putLong(createdIdKey, newId).apply()
                        }
                    }
                    "UPDATE_REMINDER" -> {
                        val reminderId = task.getLong("reminderId")
                        val existing = app.container.reminderRepository.getReminder(reminderId)
                            ?: throw IllegalArgumentException("No existe el recordatorio $reminderId.")
                        val updated = buildReminder(context, task, existing)
                        app.container.reminderRepository.updateReminder(updated)
                        app.container.alarmScheduler.schedule(updated)
                    }
                    "DELETE_REMINDER" -> {
                        val reminderId = task.getLong("reminderId")
                        app.container.reminderRepository.getReminder(reminderId)?.let {
                            app.container.alarmScheduler.cancel(it)
                            app.container.reminderRepository.deleteReminder(it)
                        }
                    }
                    "COMPLETE_REMINDER" -> {
                        val reminderId = task.getLong("reminderId")
                        app.container.reminderRepository.getReminder(reminderId)?.let {
                            app.container.alarmScheduler.cancel(it)
                            app.container.reminderRepository.updateReminder(
                                it.copy(isCompleted = true, completedAt = now, snoozeUntil = null)
                            )
                        }
                    }
                }

                p.edit()
                    .putLong("task_last_$id", now)
                    .putString("task_hash_$id", taskHash)
                    .apply()
                ran++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failures += "$id: ${e.message}"
                FileLogger.logError("AUTOMATION", "Task $id failed", e)
            }
        }
        if (failures.isNotEmpty()) {
            throw IllegalArgumentException("Tareas con error: ${failures.joinToString("; ")}")
        }
        return ran
    }
}
