package com.agentemanager.ui.inbox

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.agentemanager.GameViewModel
import com.agentemanager.Screen
import com.agentemanager.core.engine.GameEvent
import com.agentemanager.core.engine.NegotiationStatus
import com.agentemanager.core.engine.Tone
import com.agentemanager.ui.components.*
import com.agentemanager.ui.events.EventDialog
import com.agentemanager.ui.theme.Palette

/** Mensajes y negociaciones: bandeja dividida en Negociaciones activas, Prensa/Rumores y Dilemas de entorno/sponsors. */
@Composable
fun InboxScreen(vm: GameViewModel) {
    val events by vm.events.collectAsStateWithLifecycle()
    val negotiations by vm.negotiations.collectAsStateWithLifecycle()
    val closed by vm.closedNegotiations.collectAsStateWithLifecycle()
    val news by vm.news.collectAsStateWithLifecycle()
    val clients by vm.clients.collectAsStateWithLifecycle()
    val clubs by vm.clubs.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var open by remember { mutableStateOf<GameEvent?>(null) }
    val names = clients.associate { it.id to it.fullName }

    val press = events.filter { it.channel == "PRESS" }
    val dilemmas = events.filter { it.channel != "PRESS" }

    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab, containerColor = Palette.Background, contentColor = Palette.Emerald) {
            listOf("Negociaciones (${negotiations.size})", "Prensa (${press.size})", "Dilemas (${dilemmas.size})").forEachIndexed { i, t ->
                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t, style = MaterialTheme.typography.labelSmall) })
            }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (tab) {
                0 -> {
                    if (negotiations.isEmpty()) item { EmptyHint("Sin negociaciones abiertas. Ofrece a un cliente desde su ficha (solo con el mercado abierto) o negocia una renovación.") }
                    items(negotiations, key = { it.id }) { s ->
                        val accent = if (s.status == NegotiationStatus.PLAYER_DECISION) Palette.Violet else if (s.patience < 30) Palette.Red else Palette.Amber
                        SectionCard(title = "${s.kind.display} · ${s.status.display}", accent = accent, onClick = { vm.open(Screen.Negotiation(s.id)) }) {
                            Text("${names[s.playerId] ?: "Jugador"} ↔ ${clubs[s.clubId]?.name ?: "Club"}", style = MaterialTheme.typography.titleSmall)
                            StatBar("Paciencia del director (${s.directorStyle.display})", s.patience)
                            s.messages.lastOrNull()?.let { Text(it.text, style = MaterialTheme.typography.bodySmall, color = toneColor(it.tone), maxLines = 2) }
                        }
                    }
                    if (closed.isNotEmpty()) item { Text("CERRADAS", style = MaterialTheme.typography.labelSmall, color = Palette.TextMuted) }
                    items(closed.take(10), key = { "c${it.id}" }) { s ->
                        SectionCard(onClick = { vm.open(Screen.Negotiation(s.id)) }) {
                            Text("${s.kind.display} · ${clubs[s.clubId]?.name ?: ""}", style = MaterialTheme.typography.titleSmall)
                            Tag(s.status.display.uppercase(), if (s.status == NegotiationStatus.AGREED) Palette.Emerald else Palette.Red)
                        }
                    }
                }
                1 -> {
                    items(press, key = { it.id }) { e -> EventCard(e, names[e.playerId]) { open = e } }
                    item { Text("RUMORES Y TITULARES", style = MaterialTheme.typography.labelSmall, color = Palette.TextMuted) }
                    items(news.take(40), key = { "n${it.id}" }) { n ->
                        Column {
                            Text(n.stamp, style = MaterialTheme.typography.labelMedium, color = Palette.TextMuted)
                            Text(n.text, style = MaterialTheme.typography.bodySmall, color = toneColor(runCatching { Tone.valueOf(n.tone) }.getOrDefault(Tone.NEUTRAL)))
                        }
                    }
                }
                else -> {
                    if (dilemmas.isEmpty()) item { EmptyHint("Nada pendiente. Tus clientes y sus entornos están tranquilos… por ahora.") }
                    items(dilemmas, key = { it.id }) { e -> EventCard(e, names[e.playerId]) { open = e } }
                }
            }
        }
    }
    open?.let { e ->
        EventDialog(e, names[e.playerId], onChoose = { i -> open = null; vm.resolveEvent(e.id, i) }, onDismiss = { open = null })
    }
}

@Composable
private fun EventCard(e: GameEvent, playerName: String?, onClick: () -> Unit) {
    SectionCard(title = e.severity.name, accent = severityColor(e.severity), onClick = onClick) {
        Text(e.title, style = MaterialTheme.typography.titleSmall)
        if (playerName != null) Text(playerName, style = MaterialTheme.typography.labelSmall, color = Palette.TextMuted)
        Text(e.body, style = MaterialTheme.typography.bodySmall, maxLines = 3)
        Text(e.stamp, style = MaterialTheme.typography.labelMedium, color = Palette.TextMuted)
    }
}
