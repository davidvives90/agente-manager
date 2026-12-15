package com.agentemanager.ui.world

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.agentemanager.GameViewModel
import com.agentemanager.core.engine.Achievements
import com.agentemanager.core.engine.Network
import com.agentemanager.core.engine.RivalEngine
import com.agentemanager.core.model.Club
import com.agentemanager.core.model.League
import com.agentemanager.ui.components.*
import com.agentemanager.ui.theme.Palette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Mundo y Red: clasificaciones, ranking de agencias, red de contactos (favores), logros y sala de trofeos. */
@Composable
fun WorldScreen(vm: GameViewModel) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        ScrollableTabRow(selectedTabIndex = tab, containerColor = Palette.Background, contentColor = Palette.Emerald, edgePadding = 8.dp) {
            listOf("Ligas", "Ranking", "Red", "Logros", "Trofeos").forEachIndexed { i, t ->
                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) })
            }
        }
        when (tab) {
            0 -> Standings(vm)
            1 -> Ranking(vm)
            2 -> NetworkTab(vm)
            3 -> AchievementsShowcase(vm)
            else -> Trophies(vm)
        }
    }
}

@Composable
private fun Standings(vm: GameViewModel) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    val clients by vm.clients.collectAsStateWithLifecycle()
    var data by remember { mutableStateOf<Map<League, List<Club>>>(emptyMap()) }
    LaunchedEffect(busy) { if (!busy) data = vm.standings() }
    var selected by rememberSaveable { mutableStateOf<Long?>(null) }
    val leagues = data.keys.sortedWith(compareBy({ it.country.ordinal }, { it.tier }))
    val sel = leagues.firstOrNull { it.id == selected } ?: leagues.firstOrNull()
    val myClubs = clients.mapNotNull { it.clubId }.toSet()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(leagues, key = { it.id }) { l -> FilterChip(selected = l == sel, onClick = { selected = l.id }, label = { Text("${l.country.flag} ${l.tier}ª") }) }
            }
        }
        sel?.let { l ->
            item { Text(l.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 8.dp)) }
            val rows = data[l].orEmpty()
            items(rows.size) { i ->
                val c = rows[i]
                val color = when {
                    c.id in myClubs -> Palette.Emerald
                    i < 4 && l.tier == 1 -> Palette.Blue
                    i >= rows.size - 3 && l.tier < 4 -> Palette.Red
                    else -> Palette.TextPrimary
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(28.dp), color = Palette.TextMuted)
                    Text(c.name, style = MaterialTheme.typography.bodySmall, color = color, modifier = Modifier.weight(1f))
                    Text("${c.played}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(28.dp), color = Palette.TextMuted)
                    Text("${c.goalDiff}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(36.dp), color = Palette.TextMuted)
                    Text("${c.points}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(32.dp), color = color)
                }
            }
        }
    }
}

@Composable
private fun Ranking(vm: GameViewModel) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    val rivals by vm.rivals.collectAsStateWithLifecycle()
    var rows by remember { mutableStateOf<List<RivalEngine.RankingRow>>(emptyList()) }
    LaunchedEffect(busy) { if (!busy) rows = vm.ranking() }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text("Ranking anual de agencias", style = MaterialTheme.typography.titleMedium)
            Text("Se decide en la gala de final de temporada. Top 3 cobra premio y reputación.", style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
        }
        items(rows.size) { i ->
            val r = rows[i]
            SectionCard(accent = if (r.isYou) Palette.Emerald else null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}º", style = MaterialTheme.typography.titleMedium, modifier = Modifier.width(40.dp), color = if (i < 3) Palette.Amber else Palette.TextMuted)
                    Column(Modifier.weight(1f)) {
                        Text(r.name, style = MaterialTheme.typography.titleSmall)
                        Text(r.boss, style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
                    }
                    Text(money(r.score), style = MaterialTheme.typography.labelMedium, color = Palette.Emerald)
                }
                rivals.firstOrNull { it.id == r.rivalId }?.let { rv ->
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Tag(rv.style.display.uppercase(), Palette.Slate)
                        Tag("REL ${rv.relation}", if (rv.relation >= 0) Palette.Emerald else Palette.Red)
                        if (rv.awards > 0) Tag("🏆 ${rv.awards}", Palette.Amber)
                    }
                }
            }
        }
    }
}

@Composable
private fun NetworkTab(vm: GameViewModel) {
    val agency by vm.agency.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    var vetoed by remember { mutableStateOf<List<Club>>(emptyList()) }
    LaunchedEffect(busy) { if (!busy) vetoed = vm.vetoed() }
    val a = agency ?: return
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            SectionCard(title = "Puntos de favor · quid pro quo", accent = Palette.Violet) {
                Row(Modifier.fillMaxWidth()) {
                    Metric("Entrenadores", "${a.favorsCoach}", Palette.Violet, Modifier.weight(1f))
                    Metric("Directores", "${a.favorsDirector}", Palette.Violet, Modifier.weight(1f))
                    Metric("Periodistas", "${a.favorsPress}", Palette.Violet, Modifier.weight(1f))
                }
                Text(
                    "Ganas favores aceptando comisiones bajas, dando exclusivas reales o cenando con entrenadores. " +
                        "Los gastas pidiendo minutos (ficha del jugador), artículos favorables o desbloqueando clubes que te vetaron.",
                    style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted,
                )
                OutlinedButton(onClick = { vm.dinnerWithCoach() }, enabled = !busy && a.actionAvailable) {
                    Text("Cena con un entrenador (${money(Network.DINNER_COST)}, ${(Network.dinnerChance(a) * 100).toInt()}%)")
                }
            }
        }
        item {
            SectionCard(title = "Clubes que te han vetado", accent = Palette.Red) {
                if (vetoed.isEmpty()) EmptyHint("Ninguno. Todo el mundo te coge el teléfono.")
                vetoed.take(20).forEach { c ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${c.name} (${c.agentRelation})", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        if (a.favorsDirector > 0) TextButton(onClick = { vm.useDirectorFavor(c.id) }, enabled = !busy) { Text("Gastar favor") }
                    }
                }
            }
        }
    }
}

@Composable
private fun AchievementsShowcase(vm: GameViewModel) {
    val unlocked by vm.unlocked.collectAsStateWithLifecycle()
    val agency by vm.agency.collectAsStateWithLifecycle()
    val fmt = remember { SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()) }
    val byCat = Achievements.all.groupBy { it.category }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text("Vitrina de logros", style = MaterialTheme.typography.titleMedium)
            Text("${unlocked.size}/${Achievements.all.size} · compartidos entre todas tus partidas", style = MaterialTheme.typography.bodySmall, color = Palette.Amber)
            StatBar("Progreso", unlocked.size, Achievements.all.size, Palette.Amber, "${unlocked.size}/${Achievements.all.size}")
            val titles = vm.achievements.titles()
            agency?.let { a ->
                Text("Tu título: «${a.agent.title}»", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(titles.distinct()) { t -> FilterChip(selected = t == a.agent.title, onClick = { vm.setTitle(t) }, label = { Text(t) }) }
                }
            }
        }
        byCat.forEach { (cat, list) ->
            item { Text(cat.display.uppercase(), style = MaterialTheme.typography.labelSmall, color = Palette.TextMuted, modifier = Modifier.padding(top = 8.dp)) }
            items(list, key = { it.id }) { ach ->
                val at = unlocked[ach.id]
                SectionCard(accent = if (at != null) Palette.Amber else null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (at != null) "🏆" else "🔒", modifier = Modifier.width(32.dp))
                        Column(Modifier.weight(1f)) {
                            Text(ach.title, style = MaterialTheme.typography.titleSmall, color = if (at != null) Palette.TextPrimary else Palette.TextMuted)
                            Text(ach.description, style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
                            Text("Recompensa: título «${ach.rewardTitle}»", style = MaterialTheme.typography.labelSmall, color = Palette.Violet)
                        }
                        if (at != null) Text(fmt.format(Date(at)), style = MaterialTheme.typography.labelMedium, color = Palette.Amber)
                    }
                }
            }
        }
    }
}

@Composable
private fun Trophies(vm: GameViewModel) {
    val trophies by vm.trophies.collectAsStateWithLifecycle()
    val contracts by vm.contracts.collectAsStateWithLifecycle()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text("Sala de trofeos", style = MaterialTheme.typography.titleMedium) }
        if (trophies.isEmpty()) item { EmptyHint("Aún vacía. Los títulos de tus clientes, Balones de Oro y galas aparecerán aquí.") }
        items(trophies, key = { it.id }) { t ->
            SectionCard(accent = Palette.Amber) {
                Text("T${t.season} · ${t.title}", style = MaterialTheme.typography.titleSmall)
                Text(t.detail, style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
            }
        }
        item { Text("HISTORIAL DE OPERACIONES", style = MaterialTheme.typography.labelSmall, color = Palette.TextMuted, modifier = Modifier.padding(top = 12.dp)) }
        items(contracts, key = { "c${it.id}" }) { c ->
            Row {
                Column(Modifier.weight(1f)) {
                    Text("T${c.season} · ${c.playerName}", style = MaterialTheme.typography.bodySmall)
                    Text("${c.kind} · ${money(c.salary)}/año · ${c.years} años" + if (c.transferFee > 0) " · traspaso ${money(c.transferFee)}" else "", style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
                }
                Text("+" + money(c.agencyIncome), style = MaterialTheme.typography.labelMedium, color = Palette.Emerald)
            }
        }
    }
}
