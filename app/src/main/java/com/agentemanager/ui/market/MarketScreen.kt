package com.agentemanager.ui.market

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.agentemanager.GameViewModel
import com.agentemanager.Screen
import com.agentemanager.core.engine.MarketAccess
import com.agentemanager.core.engine.ScoutingEngine
import com.agentemanager.data.repo.ScoutedPlayer
import com.agentemanager.ui.components.*
import com.agentemanager.ui.theme.Palette

/** Mercado y Scouting: filtros inteligentes, horquillas, lista de objetivos, radar de descontentos y torneos. */
@Composable
fun MarketScreen(vm: GameViewModel) {
    val agency by vm.agency.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    var filter by remember { mutableStateOf(ScoutingEngine.SmartFilter.YOUTH) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<ScoutedPlayer>?>(null) }
    var access by remember { mutableStateOf<MarketAccess?>(null) }
    LaunchedEffect(filter, query, busy) { if (!busy) { results = vm.search(filter, query); access = vm.marketAccess() } }
    val a = agency ?: return

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text("Mercado y scouting", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Departamento: ${a.scouts}★ · nunca ves la verdad exacta de un jugador ajeno; las horquillas se estrechan con nivel y seguimiento.",
                style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted,
            )
        }
        access?.let { acc ->
            item {
                SectionCard(title = "Tu radar · nivel ${acc.level}/4", accent = if (acc.level < 4) Palette.Amber else Palette.Emerald) {
                    Text(acc.label, style = MaterialTheme.typography.bodyMedium)
                    acc.nextUnlock?.let { Text("🔒 $it", style = MaterialTheme.typography.bodySmall, color = Palette.Amber) }
                }
            }
        }
        item {
            SectionCard(title = "Torneo sub-19", accent = Palette.Blue) {
                Text("5 promesas de categoría regional a tu lista; las que has visto en persona firman más fácil contigo. Puede salir una joya… o nada.", style = MaterialTheme.typography.bodySmall)
                val cost = ScoutingEngine.tournamentCost(a)
                Button(onClick = { vm.youthTournament() }, enabled = !busy && a.actionAvailable) { Text(if (cost == 0L) "Ir al torneo (vas tú, gratis)" else "Mandar ojeador (${money(cost)})") }
                if (!a.actionAvailable) Text("Sin acciones disponibles en este turno.", style = MaterialTheme.typography.bodySmall, color = Palette.Amber)
            }
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(ScoutingEngine.SmartFilter.entries) { f ->
                    FilterChip(selected = f == filter, onClick = { filter = f }, label = { Text(f.display) })
                }
            }
        }
        item {
            OutlinedTextField(query, { query = it }, label = { Text("Buscar jugador o club") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        if (filter == ScoutingEngine.SmartFilter.UNHAPPY) item {
            Text("Radar de poaching: estrellas descontentas con su agente actual.", style = MaterialTheme.typography.bodySmall, color = Palette.Amber)
        }
        val r = results
        if (r == null) item { CircularProgressIndicator(color = Palette.Emerald) }
        else if (r.isEmpty()) item { EmptyHint("Nadie encaja con este filtro.") }
        else items(r, key = { it.player.id }) { sp -> ScoutCard(sp) { vm.open(Screen.PlayerDetail(sp.player.id)) } }
    }
}

@Composable
private fun ScoutCard(sp: ScoutedPlayer, onClick: () -> Unit) {
    val p = sp.player
    SectionCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(p.fullName, style = MaterialTheme.typography.titleSmall)
                Text(
                    "${p.position.short} · ${p.age} años · ${sp.club?.let { "${it.name} (${it.tier}ª)" } ?: "Libre"}",
                    style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(stars(sp.report.stars), style = MaterialTheme.typography.labelMedium, color = Palette.Amber)
                Text(money(p.marketValue), style = MaterialTheme.typography.labelMedium, color = Palette.Emerald)
            }
        }
        RangeBar("CA", sp.report.ca.low, sp.report.ca.high, color = Palette.Emerald)
        RangeBar("PA", sp.report.pa.low, sp.report.pa.high)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (p.clubId != null && p.contractYearsLeft <= 1) Tag("CONTRATO ${p.contractYearsLeft}a", Palette.Amber)
            if (p.releaseClause in 1..(p.marketValue * 13 / 10)) Tag("CLÁUSULA ${money(p.releaseClause)}", Palette.Blue)
            if (p.rivalAgencyId != null) Tag(if (p.agentSatisfaction < 40) "DESCONTENTO CON SU AGENTE" else "CON AGENTE", if (p.agentSatisfaction < 40) Palette.Emerald else Palette.Slate)
            if (p.shortlisted) Tag("EN MI LISTA", Palette.Violet)
            sp.report.tags.take(2).forEach { Tag(it.uppercase(), if (it.contains("lesion", true) || it.contains("tóxico")) Palette.Red else Palette.Violet) }
        }
    }
}
