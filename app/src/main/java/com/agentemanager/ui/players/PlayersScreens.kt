package com.agentemanager.ui.players

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.agentemanager.GameViewModel
import com.agentemanager.Screen
import com.agentemanager.core.model.Club
import com.agentemanager.core.model.League
import com.agentemanager.core.model.Player
import com.agentemanager.data.repo.ProspectFilter
import com.agentemanager.ui.components.*
import com.agentemanager.ui.theme.Palette

@Composable
fun ClientRow(p: Player, club: Club?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(p.fullName, style = MaterialTheme.typography.titleSmall)
            Text(
                "${p.position.short} · ${p.age} años · ${club?.name ?: "Sin equipo"}",
                style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 4.dp)) {
                if (p.injuredWeeks > 0) Tag("LESIÓN ${p.injuredWeeks}s", Palette.Red)
                if (p.clubId == null) Tag("LIBRE", Palette.Amber)
                else if (p.contractYearsLeft <= 1) Tag("CONTRATO ${p.contractYearsLeft}a", Palette.Amber)
                Tag("FORMA ${p.form}", levelColor(p.form))
                Tag("MORAL ${p.morale}", levelColor(p.morale))
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("${p.ca}", style = MaterialTheme.typography.titleMedium, color = Palette.Emerald)
            Text(if (p.paKnown) "PA ${p.pa}" else "PA ?", style = MaterialTheme.typography.labelMedium, color = Palette.TextMuted)
        }
    }
}

@Composable
fun ClientsScreen(vm: GameViewModel) {
    val clients by vm.clients.collectAsStateWithLifecycle()
    val clubs by vm.clubs.collectAsStateWithLifecycle()
    val agency by vm.agency.collectAsStateWithLifecycle()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text("Clientes", style = MaterialTheme.typography.headlineSmall)
            Text("${clients.size}/${agency?.maxClients ?: 0} plazas en tu oficina", style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
        }
        if (clients.isEmpty()) item { EmptyHint("Aún no representas a nadie.") }
        items(clients, key = { it.id }) { p ->
            SectionCard { ClientRow(p, clubs[p.clubId]) { vm.push(Screen.PlayerDetail(p.id)) } }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerDetailScreen(vm: GameViewModel, playerId: Long) {
    val clients by vm.clients.collectAsStateWithLifecycle()
    val clubs by vm.clubs.collectAsStateWithLifecycle()
    val agency by vm.agency.collectAsStateWithLifecycle()
    var loaded by remember { mutableStateOf<Player?>(null) }
    LaunchedEffect(playerId, clients) { loaded = clients.firstOrNull { it.id == playerId } ?: vm.player(playerId) }
    var leagues by remember { mutableStateOf<Map<Long, League>>(emptyMap()) }
    LaunchedEffect(Unit) { leagues = vm.leagues() }
    var showClubPicker by remember { mutableStateOf(false) }
    var confirmRelease by remember { mutableStateOf(false) }
    val p = loaded
    val a = agency

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(p?.fullName ?: "") },
            navigationIcon = { IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás") } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Palette.Background),
        )
        if (p == null || a == null) return@Column
        val club = clubs[p.clubId]
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionCard(title = "Ficha") {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Tag(p.position.display, Palette.Blue)
                    Tag(p.country.display, Palette.Slate)
                    Tag("${p.age} años", Palette.Slate)
                    if (p.isClient) Tag("CLIENTE", Palette.Emerald)
                }
                KeyValue("Club", club?.name ?: "Agente libre")
                club?.let { KeyValue("Liga", leagues[it.leagueId]?.name ?: "-") }
                KeyValue("Valor de mercado", money(p.marketValue), Palette.Emerald)
                KeyValue("Salario anual", money(p.salary))
                KeyValue("Contrato", if (p.clubId == null) "-" else "${p.contractYearsLeft} años")
                KeyValue("Cláusula", if (p.releaseClause > 0) money(p.releaseClause) else "-")
                if (p.isClient) KeyValue("Tu comisión", "${p.agentFeePct}% del salario")
                KeyValue("Minutos esta temporada", "${p.seasonMinutes}")
            }
            SectionCard(title = "Deportivo") {
                StatBar("Calidad actual (CA)", p.ca, 200, Palette.Emerald)
                if (p.paKnown) StatBar("Potencial (PA)", p.pa, 200, Palette.Violet) else KeyValue("Potencial (PA)", "Oculto · envía un ojeador", Palette.TextMuted)
                StatBar("Forma", p.form)
                StatBar("Moral", p.morale)
                StatBar("Relación con el míster", p.coachRelation)
                if (p.injuredWeeks > 0) KeyValue("Lesión", "${p.injuredWeeks} semanas", Palette.Red)
            }
            SectionCard(title = "Psicología y marca") {
                StatBar("Ambición", p.ambition, 20, Palette.Blue)
                StatBar("Lealtad", p.loyalty, 20, Palette.Blue)
                StatBar("Profesionalidad", p.professionalism, 20, levelColor(p.professionalism * 5))
                StatBar("Temperamento", p.temperament, 20, if (p.temperament > 14) Palette.Red else Palette.Slate)
                StatBar("Atractivo publicitario", p.marketability, 20, Palette.Amber)
                StatBar("Exposición mediática", p.mediaExposure)
            }
            if (p.isClient) {
                SectionCard(title = "Acciones") {
                    if (a.phase.isWindow) Text(
                        if (a.actionAvailable) "Tienes 1 acción principal hoy." else "Ya has usado la acción de hoy.",
                        style = MaterialTheme.typography.bodySmall, color = if (a.actionAvailable) Palette.Emerald else Palette.Amber,
                    )
                    Button(onClick = { showClubPicker = true }, enabled = a.phase.isWindow, modifier = Modifier.fillMaxWidth()) {
                        Text(if (a.phase.isWindow) "Ofrecer a un club" else "Ofrecer a un club (solo en mercado)")
                    }
                    OutlinedButton(onClick = { vm.startRenewal(p.id) }, enabled = p.clubId != null && p.contractYearsLeft <= 2, modifier = Modifier.fillMaxWidth()) {
                        Text("Negociar renovación")
                    }
                    OutlinedButton(onClick = { vm.scout(p.id) }, enabled = !p.paKnown && a.scouts > 0, modifier = Modifier.fillMaxWidth()) {
                        Text(if (a.scouts > 0) "Informe de ojeador (revela PA)" else "Informe de ojeador (contrata uno)")
                    }
                    TextButton(onClick = { confirmRelease = true }, modifier = Modifier.fillMaxWidth()) { Text("Desvincular de la agencia", color = Palette.Red) }
                }
            }
        }
    }

    if (showClubPicker && p != null) ClubPicker(vm, p) { clubId ->
        showClubPicker = false
        if (clubId != null) vm.offerPlayer(p.id, clubId)
    }
    if (confirmRelease && p != null) AlertDialog(
        onDismissRequest = { confirmRelease = false },
        containerColor = Palette.Surface,
        title = { Text("¿Desvincular a ${p.fullName}?") },
        text = { Text("Perderás sus comisiones y algo de reputación.") },
        confirmButton = { TextButton(onClick = { confirmRelease = false; vm.release(p.id) }) { Text("Desvincular", color = Palette.Red) } },
        dismissButton = { TextButton(onClick = { confirmRelease = false }) { Text("Cancelar") } },
    )
}

@Composable
private fun ClubPicker(vm: GameViewModel, p: Player, onResult: (Long?) -> Unit) {
    var options by remember { mutableStateOf<List<Club>?>(null) }
    LaunchedEffect(p.id) { options = vm.suitableClubs(p) }
    AlertDialog(
        onDismissRequest = { onResult(null) },
        containerColor = Palette.Surface,
        title = { Text("Ofrecer a ${p.lastName}") },
        text = {
            val list = options
            if (list == null) CircularProgressIndicator()
            else if (list.isEmpty()) Text("Ningún club encaja con su nivel.")
            else LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(list, key = { it.id }) { c ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onResult(c.id) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(c.name, style = MaterialTheme.typography.titleSmall)
                            Text("${c.country.display} · División ${c.tier} · nivel ${c.squadQuality}", style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
                        }
                        if (c.vetoesAgent) Tag("VETO", Palette.Red)
                        else Tag(
                            if (c.agentRelation >= 0) "+${c.agentRelation}" else "${c.agentRelation}",
                            if (c.agentRelation >= 10) Palette.Emerald else if (c.agentRelation <= -20) Palette.Red else Palette.Slate,
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = { onResult(null) }) { Text("Cancelar") } },
    )
}

@Composable
fun MarketScreen(vm: GameViewModel) {
    var filter by remember { mutableStateOf(ProspectFilter.YOUTH) }
    var list by remember { mutableStateOf<List<Player>>(emptyList()) }
    var refresh by remember { mutableIntStateOf(0) }
    val clubs by vm.clubs.collectAsStateWithLifecycle()
    val agency by vm.agency.collectAsStateWithLifecycle()
    val clients by vm.clients.collectAsStateWithLifecycle()
    LaunchedEffect(filter, refresh, clients.size) { list = vm.prospects(filter) }
    val a = agency ?: return

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text("Mercado de talento", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Captar a un jugador cuesta la acción del día en mercado. Probabilidad según tu reputación y su lealtad.",
                style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                ProspectFilter.entries.forEach { f -> FilterChip(selected = f == filter, onClick = { filter = f }, label = { Text(f.display) }) }
            }
        }
        items(list, key = { it.id }) { p ->
            SectionCard {
                ClientRow(p, clubs[p.clubId]) { vm.push(Screen.PlayerDetail(p.id)) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val chance = (com.agentemanager.core.engine.Economy.recruitChance(p, a) * 100).toInt()
                    Button(onClick = { vm.recruit(p.id); refresh++ }, modifier = Modifier.weight(1f)) { Text("Captar · $chance%") }
                    OutlinedButton(onClick = { vm.scout(p.id); refresh++ }, enabled = !p.paKnown && a.scouts > 0, modifier = Modifier.weight(1f)) { Text("Ojear") }
                }
            }
        }
    }
}
