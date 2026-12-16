package com.agentemanager.ui.menu

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.agentemanager.GameViewModel
import com.agentemanager.data.save.SlotInfo
import com.agentemanager.ui.components.*
import com.agentemanager.ui.theme.Palette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Menú principal: 5 ranuras independientes con su tarjeta informativa y sus acciones. */
@Composable
fun SlotsScreen(vm: GameViewModel, snackbar: SnackbarHostState) {
    val cards by vm.slotCards.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val unlocked by vm.unlocked.collectAsStateWithLifecycle()

    var exportSlot by remember { mutableStateOf<Int?>(null) }
    var importSlot by remember { mutableStateOf<Int?>(null) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val s = exportSlot; if (uri != null && s != null) vm.exportSlot(s, uri); exportSlot = null
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val s = importSlot; if (uri != null && s != null) vm.importSlot(s, uri); importSlot = null
    }

    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    var confirm2 by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    var duplicateFrom by remember { mutableStateOf<Int?>(null) }

    Scaffold(containerColor = Palette.Background, snackbarHost = { SnackbarHost(snackbar) }) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            androidx.compose.foundation.Image(
                painter = androidx.compose.ui.res.painterResource(com.agentemanager.R.drawable.logo_agent_manager),
                contentDescription = "Agent Manager",
                modifier = Modifier.fillMaxWidth().heightIn(max = 140.dp)
            )
            Text("Elige una ranura", style = MaterialTheme.typography.headlineSmall)
            Text("${unlocked.size} logros globales desbloqueados", style = MaterialTheme.typography.bodySmall, color = Palette.Amber)
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Palette.Emerald)

            cards.forEach { (slot, info) ->
                SlotCard(
                    slot, info, enabled = !busy,
                    onLoad = { vm.loadSlot(slot) },
                    onNew = {
                        if (info == null) vm.startCreator(slot)
                        else confirm = "¿Sobrescribir la ranura $slot (${info.agencyName})?" to {
                            confirm2 = "Última confirmación: se borrará la partida de ${info.agentName} para siempre." to { vm.startCreator(slot) }
                        }
                    },
                    onDuplicate = { duplicateFrom = slot },
                    onExport = { exportSlot = slot; exporter.launch("agente-manager-ranura$slot.json") },
                    onImport = {
                        val go = { importSlot = slot; importer.launch(arrayOf("application/json", "application/octet-stream", "*/*")) }
                        if (info == null) go() else confirm = "Importar sobrescribirá la ranura $slot." to go
                    },
                    onRestore = { confirm = "¿Volver al turno anterior de la ranura $slot? Perderás el último avance." to { vm.restoreEmergency(slot) } },
                    onDelete = {
                        confirm = "¿Borrar la ranura $slot?" to { confirm2 = "Seguro: no se puede deshacer." to { vm.deleteSlot(slot) } }
                    },
                )
            }
            Text(
                "Las copias .json incluyen la partida completa: guárdalas en Descargas antes de actualizar el APK.",
                style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted,
            )
        }
    }

    confirm?.let { (text, action) ->
        ConfirmDialog("Confirmar", text, "Sí", danger = true, onConfirm = action, onDismiss = { confirm = null })
    }
    confirm2?.let { (text, action) ->
        ConfirmDialog("¿Seguro?", text, "Confirmar", danger = true, onConfirm = action, onDismiss = { confirm2 = null })
    }
    duplicateFrom?.let { from ->
        AlertDialog(
            onDismissRequest = { duplicateFrom = null }, containerColor = Palette.Surface,
            title = { Text("Duplicar ranura $from en…") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    cards.filter { it.first != from }.forEach { (to, info) ->
                        OutlinedButton(onClick = {
                            duplicateFrom = null
                            if (info == null) vm.duplicateSlot(from, to)
                            else confirm = "La ranura $to (${info.agencyName}) se sobrescribirá." to { vm.duplicateSlot(from, to) }
                        }, modifier = Modifier.fillMaxWidth()) { Text("Ranura $to · ${info?.agencyName ?: "vacía"}") }
                    }
                }
            },
            confirmButton = {}, dismissButton = { TextButton(onClick = { duplicateFrom = null }) { Text("Cancelar") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SlotCard(
    slot: Int, info: SlotInfo?, enabled: Boolean,
    onLoad: () -> Unit, onNew: () -> Unit, onDuplicate: () -> Unit, onExport: () -> Unit,
    onImport: () -> Unit, onRestore: () -> Unit, onDelete: () -> Unit,
) {
    SectionCard(title = "Ranura $slot", accent = if (info != null) Palette.Emerald else null, onClick = if (info != null && enabled) onLoad else null) {
        if (info == null) {
            EmptyHint("Vacía")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onNew, enabled = enabled) { Text("Nueva partida") }
                OutlinedButton(onClick = onImport, enabled = enabled) { Text("Importar .json") }
            }
        } else {
            Text(info.agencyName, style = MaterialTheme.typography.titleMedium)
            Text(info.agentName, style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
            Row(Modifier.fillMaxWidth()) {
                Metric("Temporada", "${info.season}", modifier = Modifier.weight(1f))
                Metric("Caja", money(info.money), if (info.money >= 0) Palette.Emerald else Palette.Red, Modifier.weight(1f))
                Metric("Clientes", "${info.clients}", modifier = Modifier.weight(1f))
                Metric("Prestigio", "${info.reputation}", modifier = Modifier.weight(1f))
            }
            KeyValue("Fecha en juego", info.dateLabel)
            KeyValue("Último guardado", SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(info.savedAt)))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Button(onClick = onLoad, enabled = enabled) { Text("Cargar") }
                OutlinedButton(onClick = onNew, enabled = enabled) { Text("Nueva") }
                OutlinedButton(onClick = onDuplicate, enabled = enabled) { Text("Duplicar") }
                OutlinedButton(onClick = onExport, enabled = enabled) { Text("Exportar") }
                OutlinedButton(onClick = onImport, enabled = enabled) { Text("Importar") }
                if (info.hasEmergency) OutlinedButton(onClick = onRestore, enabled = enabled) { Text("Turno anterior") }
                TextButton(onClick = onDelete, enabled = enabled) { Text("Borrar", color = Palette.Red) }
            }
        }
    }
}
