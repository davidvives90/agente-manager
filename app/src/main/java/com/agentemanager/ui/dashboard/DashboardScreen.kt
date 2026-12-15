package com.agentemanager.ui.dashboard

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.agentemanager.GameViewModel
import com.agentemanager.Screen
import com.agentemanager.core.engine.GameEvent
import com.agentemanager.core.engine.Tone
import com.agentemanager.core.model.GameCalendar
import com.agentemanager.ui.components.*
import com.agentemanager.ui.events.EventDialog
import com.agentemanager.ui.players.ClientRow
import com.agentemanager.ui.theme.Palette

@Composable
fun DashboardScreen(vm: GameViewModel) {
    val agency by vm.agency.collectAsStateWithLifecycle()
    val agencyEntity by vm.agencyEntity.collectAsStateWithLifecycle()
    val clients by vm.clients.collectAsStateWithLifecycle()
    val events by vm.events.collectAsStateWithLifecycle()
    val negotiations by vm.negotiations.collectAsStateWithLifecycle()
    val news by vm.news.collectAsStateWithLifecycle()
    val clubs by vm.clubs.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    var openEvent by remember { mutableStateOf<GameEvent?>(null) }

    val a = agency ?: return

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // ---- Cabecera
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(a.name, style = MaterialTheme.typography.headlineSmall)
                Text("${agencyEntity?.agentName ?: ""} · Temporada ${a.season}", style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Tag(a.phase.display, if (a.phase.isWindow) Palette.Amber else Palette.Blue)
                    Tag(GameCalendar.label(a), if (a.isDeadlineDay) Palette.Red else Palette.Slate)
                    if (a.phase.isWindow) {
                        if (a.actionAvailable) Tag("1 ACCIÓN DISPONIBLE", Palette.Emerald) else Tag("ACCIÓN USADA", Palette.TextMuted)
                    }
                }
            }
        }

        // ---- Métricas
        item {
            SectionCard {
                Row(Modifier.fillMaxWidth()) {
                    Metric("Caja", money(a.money), if (a.money >= 0) Palette.Emerald else Palette.Red, Modifier.weight(1f))
                    Metric("Clientes", "${clients.size}/${a.maxClients}", modifier = Modifier.weight(1f))
                    Metric("Oficina", "Nivel ${a.officeLevel}", modifier = Modifier.weight(1f))
                }
                StatBar("Reputación", a.reputation)
            }
        }

        // ---- Avanzar
        item {
            Button(
                onClick = vm::advance, enabled = !busy,
                modifier = Modifier.fillMaxWidth().height(54.dp),
                colors = ButtonDefaults.buttonColors(containerColor = if (a.isDeadlineDay) Palette.Red else Palette.Emerald),
            ) {
                Text(
                    when {
                        a.isDeadlineDay -> "Cerrar Deadline Day ▸"
                        a.phase.isWindow -> "Avanzar al día ${a.dayOrWeek + 1} ▸"
                        else -> "Simular semana ▸"
                    },
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        // ---- Bandeja de eventos
        item {
            SectionCard(title = "Bandeja de entrada", accent = if (events.isNotEmpty()) Palette.Amber else null, trailing = {
                if (events.isNotEmpty()) Tag("${events.size}", Palette.Amber)
            }) {
                if (events.isEmpty()) EmptyHint("Sin asuntos pendientes. Todo tranquilo… por ahora.")
                events.take(6).forEach { ev ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(8.dp).padding(0.dp)) {
                            Surface(color = severityColor(ev.severity), shape = MaterialTheme.shapes.extraSmall, modifier = Modifier.fillMaxSize()) {}
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(ev.title, style = MaterialTheme.typography.titleSmall)
                            Text(ev.stamp, style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
                        }
                        TextButton(onClick = { openEvent = ev }) { Text("Decidir") }
                    }
                }
                if (events.size > 6) EmptyHint("+${events.size - 6} más")
            }
        }

        // ---- Negociaciones abiertas
        if (negotiations.isNotEmpty()) item {
            SectionCard(title = "Negociaciones en curso", accent = Palette.Emerald) {
                negotiations.forEach { n ->
                    val p = clients.firstOrNull { it.id == n.playerId }
                    Column(Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${p?.fullName ?: "Jugador"} ↔ ${clubs[n.clubId]?.name ?: "Club"}", style = MaterialTheme.typography.titleSmall)
                                Text("${n.kind.display} · ronda ${n.round}", style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
                            }
                            TextButton(onClick = { vm.push(Screen.Negotiation(n.id)) }) { Text("Abrir") }
                        }
                        StatBar("Paciencia del DD", n.patience)
                    }
                }
            }
        }

        // ---- Clientes
        item {
            SectionCard(title = "Tu cartera", trailing = { TextButton(onClick = { vm.navigateRoot(Screen.Clients) }) { Text("Ver todo") } }) {
                if (clients.isEmpty()) EmptyHint("No tienes clientes. Ve al Mercado a captar talento.")
                clients.take(5).forEach { p -> ClientRow(p, clubs[p.clubId]) { vm.push(Screen.PlayerDetail(p.id)) } }
            }
        }

        // ---- Noticias
        item { Text("TELETIPO", style = MaterialTheme.typography.labelSmall, color = Palette.TextMuted) }
        items(news, key = { it.id }) { n ->
            Row(Modifier.fillMaxWidth()) {
                Text("●", color = toneColor(Tone.valueOf(n.tone)), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(n.text, style = MaterialTheme.typography.bodyMedium)
                    Text(n.stamp, style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
                }
            }
        }
    }

    openEvent?.let { ev ->
        EventDialog(
            event = ev,
            playerName = clients.firstOrNull { it.id == ev.playerId }?.fullName,
            onChoose = { idx -> vm.resolveEvent(ev.id, idx); openEvent = null },
            onDismiss = { openEvent = null },
        )
    }
}
