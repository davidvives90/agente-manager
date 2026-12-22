package com.agentemanager.ui.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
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
import com.agentemanager.Tab
import com.agentemanager.core.engine.Economy
import com.agentemanager.core.engine.MarketingEngine
import com.agentemanager.core.engine.Roadmap
import com.agentemanager.core.engine.Tone
import com.agentemanager.core.engine.Tutorial
import com.agentemanager.core.model.GameCalendar
import com.agentemanager.ui.components.*
import com.agentemanager.ui.theme.Palette

/** Despacho: finanzas, alertas urgentes, reloj de temporada/mercado, botón de avanzar y mejoras de agencia. */
@Composable
fun DashboardScreen(vm: GameViewModel) {
    val agency by vm.agency.collectAsStateWithLifecycle()
    val entity by vm.agencyEntity.collectAsStateWithLifecycle()
    val clients by vm.clients.collectAsStateWithLifecycle()
    val events by vm.events.collectAsStateWithLifecycle()
    val negotiations by vm.negotiations.collectAsStateWithLifecycle()
    val news by vm.news.collectAsStateWithLifecycle()
    val sponsors by vm.sponsors.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val a = agency ?: return
    var confirmAdvance by remember { mutableStateOf(false) }
    var confirmExit by remember { mutableStateOf(false) }
    var upgrade by remember { mutableStateOf<Economy.Upgrade?>(null) }

    val weeklyCost = Economy.weeklyCosts(a, clients.count { it.hasTutor })
    val weeklyImage = MarketingEngine.agencyCut(sponsors.sumOf { MarketingEngine.weeklyIncome(it) }, a)
    val crises = events.count { it.severity.name == "CRISIS" }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(a.name, style = MaterialTheme.typography.headlineSmall)
                    Text("${a.agent.fullName} · «${a.agent.title}» · ${a.office.display}", style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
                }
                TextButton(onClick = { confirmExit = true }) { Text("Ranuras", color = Palette.TextMuted) }
            }
        }
        // ---- Tutorial (primera partida)
        Tutorial.step(a.tutorialStep)?.let { step ->
            item {
                SectionCard(title = "Tutorial · paso ${step.number} de ${Tutorial.total}", accent = Palette.Emerald) {
                    Text(step.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(step.text, style = MaterialTheme.typography.bodyMedium)
                    LinearProgressIndicator(
                        progress = { step.number / Tutorial.total.toFloat() }, color = Palette.Emerald,
                        trackColor = Palette.SurfaceHigh, modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = {
                            when (step.target) {
                                Roadmap.Target.MARKET -> vm.tab(Tab.MARKET)
                                Roadmap.Target.CLIENTS -> vm.tab(Tab.CLIENTS)
                                Roadmap.Target.INBOX -> negotiations.firstOrNull()?.let { vm.open(Screen.Negotiation(it.id)) } ?: vm.tab(Tab.INBOX)
                                else -> vm.tutorialNext()
                            }
                        }, enabled = !busy) { Text(step.button) }
                        TextButton(onClick = { vm.skipTutorial() }) { Text("Saltar tutorial", color = Palette.TextMuted) }
                    }
                }
            }
        }
        // ---- Hoja de ruta: 1–3 tareas accionables
        if (a.tutorialStep == 0) item {
            val clubs by vm.clubs.collectAsStateWithLifecycle()
            val tasks = Roadmap.tasks(a, clients, clubs, events.size, crises, negotiations)
            SectionCard(
                title = "Hoja de ruta", accent = Palette.Violet,
                help = "Las 1–3 cosas más importantes ahora mismo, por orden de urgencia. Toca una para ir directo a donde se resuelve.",
            ) {
                tasks.forEachIndexed { i, t ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Palette.SurfaceHigh)
                            .clickable {
                                when (t.target) {
                                    Roadmap.Target.MARKET -> vm.tab(Tab.MARKET)
                                    Roadmap.Target.CLIENTS -> vm.tab(Tab.CLIENTS)
                                    Roadmap.Target.INBOX -> vm.tab(Tab.INBOX)
                                    Roadmap.Target.PLAYER -> t.id?.let { vm.open(Screen.PlayerDetail(it)) }
                                    Roadmap.Target.NEGOTIATION -> t.id?.let { vm.open(Screen.Negotiation(it)) }
                                    Roadmap.Target.ADVANCE -> vm.advance()
                                    Roadmap.Target.UPGRADES -> upgrade = Economy.Upgrade.OFFICE
                                }
                            }.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("${i + 1}", style = MaterialTheme.typography.titleMedium, color = if (t.urgent) Palette.Amber else Palette.Violet, modifier = Modifier.width(24.dp))
                        Text(t.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text("›", style = MaterialTheme.typography.titleMedium, color = Palette.TextMuted)
                    }
                }
            }
        }
        // ---- Reloj
        item {
            val accent = when {
                a.isDeadlineDay && a.hour >= 23 -> Palette.Red
                a.isDeadlineDay -> Palette.Amber
                a.phase.isWindow -> Palette.Emerald
                else -> Palette.Blue
            }
            SectionCard(
                title = "Temporada ${a.season} · ${a.phase.display}", accent = accent,
                help = "Mercado abierto: 15 días, 1 acción al día (2 con jet). El día 15 es Deadline Day y el tiempo se mide en horas: oferta 2 h, ronda o táctica 1 h, viaje 3 h.\n\n" +
                    "Temporada: 3 acciones por semana. Con el mercado cerrado puedes fichar libres, llevar promesas a pruebas, ir a torneos sub-19, hablar con entrenadores, renovar y firmar precontratos en los últimos 6 meses.",
            ) {
                Text(GameCalendar.label(a), style = MaterialTheme.typography.headlineSmall, color = accent)
                when {
                    a.isDeadlineDay -> {
                        StatBar("Reloj (08:00 → 24:00)", a.hour - 8, 16, accent, "${a.hour}:00")
                        Text(
                            when {
                                a.hour >= 23 -> "Zona del fax: 15% de que una operación cerrada ahora no llegue a tiempo."
                                a.hour >= 18 -> "Pánico: los clubes con urgencias suben sus ofertas un 20–40%, pero se cometen más errores."
                                else -> "Deadline Day: cada movimiento gasta horas."
                            }, style = MaterialTheme.typography.bodySmall, color = accent,
                        )
                    }
                    a.phase.isWindow -> Text("Acciones hoy: ${a.actionsLeft}/${a.actionsPerDay}", style = MaterialTheme.typography.bodyMedium, color = Palette.TextMuted)
                    else -> Text("Acciones esta semana: ${a.actionsLeft}/${a.actionsFor(a.phase)}", style = MaterialTheme.typography.bodyMedium, color = Palette.TextMuted)
                }
                Button(
                    onClick = { if (events.any { it.severity.name == "CRISIS" }) confirmAdvance = true else vm.advance() },
                    enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp),
                ) { Text(if (a.phase.isWindow) "Avanzar día ▸" else "Avanzar semana ▸", fontWeight = FontWeight.Bold) }
            }
        }
        // ---- Finanzas
        item {
            SectionCard(
                title = "Finanzas", accent = if (a.money < 0) Palette.Red else Palette.Emerald,
                help = "Ganas dinero con: la prima de firma de cada contrato (al momento), tu % del traspaso, tu % del sueldo de cada cliente (se cobra cada 4 semanas) y tu parte de sus patrocinios (cada semana).\n\n" +
                    "Gastas en: alquiler de la oficina, personal (ojeadores, abogados, marketing), tutores y viajes. Si la caja se queda en rojo muchas semanas, cierras.",
            ) {
                Row(Modifier.fillMaxWidth()) {
                    Metric("Caja", money(a.money), if (a.money >= 0) Palette.Emerald else Palette.Red, Modifier.weight(1f))
                    Metric("Temporada", money(a.seasonIncome), Palette.Emerald, Modifier.weight(1f))
                }
                KeyValue("Gastos / semana", "−" + money(weeklyCost), Palette.Amber)
                val monthly = clients.sumOf { Economy.monthlyClientCommission(it) }
                if (weeklyImage > 0) KeyValue("Imagen / semana", "+" + money(weeklyImage), Palette.Emerald)
                if (monthly > 0) KeyValue("Comisiones / 4 semanas", "+" + money(monthly), Palette.Emerald)
                if (a.loan > 0) KeyValue("Préstamo pendiente (1%/sem)", money(a.loan), Palette.Red)
                if (a.money < 20_000) OutlinedButton(onClick = { vm.requestLoan() }, enabled = !busy) { Text("Pedir préstamo al banco") }
            }
        }
        // ---- Estatus
        item {
            SectionCard(
                title = "Estatus",
                help = "Reputación: abre puertas a clubes y jugadores mejores (y amplía el mercado que ves).\n\n" +
                    "Moralidad: Protector atrae a familias y promesas; Tiburón cobra más rápido pero los clubes te cogen manía.\n\n" +
                    "Favores (míster · director · prensa): se ganan con cenas y exclusivas y se gastan para conseguir minutos, levantar vetos o tapar escándalos.",
            ) {
                StatBar("Reputación", a.reputation)
                StatBar(
                    "Moralidad · ${a.moralityLabel}", a.morality + 100, 200,
                    if (a.morality >= 0) Palette.Emerald else Palette.Red, "${a.morality}",
                )
                Row(Modifier.fillMaxWidth()) {
                    Metric("Clientes", "${clients.size}/${a.maxClients}", modifier = Modifier.weight(1f))
                    Metric("Favores", "${a.favorsCoach}·${a.favorsDirector}·${a.favorsPress}", Palette.Violet, Modifier.weight(1f))
                    Metric("Ojeadores", "${a.scouts}★", Palette.Blue, Modifier.weight(1f))
                }
            }
        }
        // ---- Alertas
        if (events.isNotEmpty() || negotiations.isNotEmpty()) item {
            SectionCard(title = "Urgente", accent = if (crises > 0) Palette.Red else Palette.Amber, onClick = { vm.tab(Tab.INBOX) }) {
                if (negotiations.isNotEmpty()) Text("${negotiations.size} negociaciones abiertas", style = MaterialTheme.typography.titleSmall)
                if (events.isNotEmpty()) Text("${events.size} mensajes pendientes${if (crises > 0) " · $crises crisis" else ""}", style = MaterialTheme.typography.titleSmall, color = if (crises > 0) Palette.Red else Palette.TextPrimary)
                events.take(3).forEach { e -> Text("• ${e.title}", style = MaterialTheme.typography.bodySmall, color = severityColor(e.severity)) }
            }
        }
        val alerts = clients.filter { it.contractYearsLeft <= 1 || it.clubId == null || it.frozen || it.agentSatisfaction < 35 || it.morale < 30 }
        if (alerts.isNotEmpty()) item {
            SectionCard(title = "Clientes que necesitan atención", accent = Palette.Amber) {
                alerts.take(5).forEach { p ->
                    val why = when {
                        p.clubId == null -> "sin equipo"
                        p.frozen -> "apartado en la grada"
                        p.agentSatisfaction < 35 -> "descontento contigo (${p.agentSatisfaction})"
                        p.morale < 30 -> "moral por los suelos"
                        else -> "último año de contrato"
                    }
                    TextButton(onClick = { vm.open(Screen.PlayerDetail(p.id)) }) { Text("${p.fullName}: $why", color = Palette.Amber) }
                }
            }
        }
        // ---- Mejoras
        item {
            SectionCard(
                title = "Mejoras de agencia",
                help = Economy.Upgrade.entries.joinToString("\n\n") { "${it.display}: ${it.description}" },
            ) {
                Economy.Upgrade.entries.forEach { u ->
                    val cost = Economy.upgradeCost(a, u)
                    val locked = Economy.upgradeLockedReason(a, u)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(u.display, style = MaterialTheme.typography.titleSmall)
                            if (locked != null) Text(locked, style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
                        }
                        if (cost != null && locked == null) OutlinedButton(onClick = { upgrade = u }, enabled = !busy && a.money >= cost) { Text(money(cost)) }
                        else if (cost == null) Tag("MÁX", Palette.Emerald)
                    }
                }
            }
        }
        // ---- Noticias
        item { Text("ÚLTIMAS NOTICIAS", style = MaterialTheme.typography.labelSmall, color = Palette.TextMuted) }
        items(news.take(15), key = { it.id }) { n ->
            Row {
                Text(n.stamp, style = MaterialTheme.typography.labelMedium, color = Palette.TextMuted, modifier = Modifier.width(110.dp))
                Text(n.text, style = MaterialTheme.typography.bodySmall, color = toneColor(runCatching { Tone.valueOf(n.tone) }.getOrDefault(Tone.NEUTRAL)))
            }
        }
        item { Text("Ingresos de imagen esta temporada: ${money(entity?.imageRightsSeason ?: 0)}", style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted) }
    }

    if (confirmAdvance) ConfirmDialog(
        "Hay crisis sin resolver", "Si avanzas, las crisis pendientes seguirán ahí y pueden empeorar. ¿Avanzar igualmente?",
        "Avanzar", danger = true, onConfirm = { vm.advance() }, onDismiss = { confirmAdvance = false },
    )
    if (confirmExit) ConfirmDialog(
        "Volver al menú", "La partida está guardada automáticamente. ¿Volver a las ranuras?", "Salir",
        onConfirm = { vm.exitToMenu() }, onDismiss = { confirmExit = false },
    )
    upgrade?.let { u ->
        ConfirmDialog(
            u.display, "${u.description}\n\nCoste: ${money(Economy.upgradeCost(a, u) ?: 0)}. No se puede deshacer.", "Comprar",
            onConfirm = { vm.buyUpgrade(u) }, onDismiss = { upgrade = null },
        )
    }
}
