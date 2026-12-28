package com.ghostgramlabs.speakalert.ui.automation

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.ghostgramlabs.speakalert.automation.AutomationConfig
import com.ghostgramlabs.speakalert.automation.AutomationSyncWorker
import org.json.JSONObject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutomationScreen(onNavigateUp: () -> Unit) {
    val context = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf("") }
    val treePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
                AutomationConfig.saveTree(context, uri)
                message = "Carpeta configurada. Busco automation.json."
                AutomationSyncWorker.runNow(context)
            }.onFailure { message = "No pude guardar el acceso: ${it.message}" }
            refresh++
        }
    }
    val status = remember(refresh) { AutomationConfig.lastStatus(context) }
    val count = remember(refresh) { AutomationConfig.taskCount(context) }
    val folder = remember(refresh) { AutomationConfig.treeUri(context)?.lastPathSegment ?: "Sin carpeta seleccionada" }
    val tasks = remember(refresh) {
        runCatching {
            val array = JSONObject(AutomationConfig.savedJson(context)).optJSONArray("tasks")!!
            (0 until array.length()).map { array.getJSONObject(it) }
        }.getOrDefault(emptyList())
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Automatizaciones") },
                navigationIcon = {
                    IconButton(onClick = onNavigateUp) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Volver")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Sincronización de tareas", style = MaterialTheme.typography.titleMedium)
                        Text("Carpeta: $folder", style = MaterialTheme.typography.bodySmall)
                        Text("Revisión automática: cada 15 minutos aproximadamente.", style = MaterialTheme.typography.bodySmall)
                        Text(status, style = MaterialTheme.typography.bodyMedium)
                        if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.primary)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { treePicker.launch(null) }) {
                                Icon(Icons.Default.FolderOpen, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Elegir carpeta")
                            }
                            OutlinedButton(onClick = {
                                AutomationSyncWorker.runNow(context)
                                message = "Sincronización solicitada."
                            }) {
                                Icon(Icons.Default.Refresh, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Sincronizar")
                            }
                        }
                        Text("El archivo debe llamarse automation.json. Se importa como configuración completa: la lista nueva reemplaza la anterior.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            item {
                Text("Tareas configuradas ($count)", style = MaterialTheme.typography.titleLarge)
            }
            if (tasks.isEmpty()) {
                item { Text("Todavía no hay tareas importadas. Elegí una carpeta que contenga automation.json.") }
            } else {
                items(tasks, key = { it.optString("id") }) { task ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(task.optString("name", task.optString("id")), style = MaterialTheme.typography.titleMedium)
                            Text("ID: ${task.optString("id")}", style = MaterialTheme.typography.bodySmall)
                            Text("Acción: ${task.optString("action")}")
                            Text("Cada ${task.optLong("intervalMinutes")} minutos · ${if (task.optBoolean("enabled", true)) "Activa" else "Pausada"}", style = MaterialTheme.typography.bodySmall)
                            if (task.has("reminderId")) Text("Recordatorio: ${task.optLong("reminderId")}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}
