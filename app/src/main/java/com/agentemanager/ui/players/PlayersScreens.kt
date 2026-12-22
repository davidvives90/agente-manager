package com.agentemanager.ui.players

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.agentemanager.GameViewModel
import com.agentemanager.Screen
import com.agentemanager.Tab
import com.agentemanager.core.engine.Economy
import com.agentemanager.core.engine.MarketingEngine
import com.agentemanager.core.engine.ScoutReport
import com.agentemanager.core.engine.ScoutingEngine
import com.agentemanager.core.engine.Trials
import com.agentemanager.core.model.*
import com.agentemanager.data.repo.GameRepository
import com.agentemanager.ui.components.*
import com.agentemanager.ui.theme.Palette

fun envColor(e: Environment) = when (e) {
    Environment.PROFESSIONAL -> Palette.Emerald
    Environment.FAMILY -> Palette.Blue
    Environment.SOLITARY -> Palette.Amber
    Environment.TOXIC -> Palette.Red
}

// ------------------------------------------------------------------ lenguaje natural para los multiplicadores

/** Traduce un multiplicador (1.0 = normal) a palabras y a un valor 0..100 para la barra. */
private fun multLabel(v: Double, low: String = "Baja", normal: String = "Normal", high: String = "Alta"): Pair<String, Int> = when {
    v >= 1.25 -> "Muy ${high.lowercase()}" to 95
    v >= 1.1 -> high to 75
    v > 0.9 -> normal to 50
    v > 0.7 -> low to 30
    else -> "Muy ${low.lowercase()}" to 10
}

/** Valores −1..+1 (lealtad, gusto por el extranjero…). */
private fun signedLabel(v: Double, low: String, high: String): Pair<String, Int> = when {
    v >= 0.6 -> "Muy ${high.lowercase()}" to 95
    v >= 0.2 -> high to 72
    v > -0.2 -> "Normal" to 50
    v > -0.6 -> low to 28
    else -> "Muy ${low.lowercase()}" to 8
}

private fun attr20(v: Int): Pair<String, Int> = when {
    v >= 16 -> "Muy alta" to 90
    v >= 12 -> "Alta" to 70
    v >= 8 -> "Normal" to 50
    v >= 5 -> "Baja" to 30
    else -> "Muy baja" to 12
}

@Composable
private fun TraitBar(label: String, value: Pair<String, Int>, goodHigh: Boolean = true) {
    val color = levelColor(if (goodHigh) value.second else 100 - value.second)
    StatBar(label, value.second, 100, color, value.first)
}

// ------------------------------------------------------------------ Cartera

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClientCard(p: Player, club: Club?, report: ScoutReport, load: Int, onMove: () -> Unit, onManage: () -> Unit, trialClub: String? = null) {
    val type = ClientType.of(p, club?.tier)
    SectionCard(onClick = onManage) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(p.fullName, style = MaterialTheme.typography.titleSmall)
                Text(
                    "${p.age} años · ${p.position.short} · " + (club?.let { "${it.name} · ${it.tier}ª Div." } ?: "Sin equipo") + if (p.onLoan) " · cedido" else "",
                    style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("CA ${p.ca}", style = MaterialTheme.typography.titleMedium, color = Palette.Emerald)
                Text("PA ${report.pa}", style = MaterialTheme.typography.labelMedium, color = Palette.Blue)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f)) { StatBar("Moral", p.morale) }
            Box(Modifier.weight(1f)) { StatBar("Forma", p.form) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (p.injuredWeeks > 0) Tag("LESIÓN ${p.injuredWeeks} SEM", Palette.Red)
            if (p.frozen) Tag("EN LA GRADA", Palette.Red)
            if (p.clubId == null) Tag("SIN EQUIPO", Palette.Amber)
            else if (p.contractYearsLeft <= 1 && p.preContractClubId == null) Tag("ÚLTIMO AÑO", Palette.Amber)
            if (p.preContractClubId != null) Tag("PRECONTRATO", Palette.Emerald)
            if (p.agentSatisfaction < 40) Tag("DESCONTENTO CONTIGO", Palette.Red)
            if (load > p.personality.mediaLoadCap) Tag("SOBRECARGA MEDIÁTICA", Palette.Amber)
            if (p.environment == Environment.TOXIC) Tag("ENTORNO TÓXICO", Palette.Red)
            if (p.calledUp) Tag("SELECCIÓN", Palette.Violet)
            trialClub?.let { Tag("LE QUIERE ${it.uppercase()}", Palette.Emerald) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onMove, modifier = Modifier.weight(1f)) { Text(if (type == ClientType.PROMESA) "Prueba / Ofrecer" else "Negociar / Mover") }
            OutlinedButton(onClick = onManage, modifier = Modifier.weight(1f)) { Text("Gestionar") }
        }
    }
}

/** Cartera: tarjetas con acciones directas y hueco para captar. */
@Composable
fun ClientsScreen(vm: GameViewModel) {
    val clients by vm.clients.collectAsStateWithLifecycle()
    val clubs by vm.clubs.collectAsStateWithLifecycle()
    val agency by vm.agency.collectAsStateWithLifecycle()
    val sponsors by vm.sponsors.collectAsStateWithLifecycle()
    val a = agency ?: return
    val loads = sponsors.groupBy { it.playerId }.mapValues { (_, l) -> MarketingEngine.weeklyLoad(l) }
    var moving by remember { mutableStateOf<Player?>(null) }
    val groups = clients.groupBy { ClientType.of(it, clubs[it.clubId]?.tier) }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Cartera", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                HelpIcon(
                    "Dos tipos de cliente",
                    "PROMESAS (≤ 20 años, sin club o en 3ª/4ª): el mercado no les afecta. Puedes trabajarlas todo el año: llevarlas a pruebas, ofrecerlas a clubes si están libres y buscarlas en torneos sub-19.\n\n" +
                        "PROFESIONALES: tienen su liga y su rutina. Se trabajan con los clubes (traspasos, cesiones y renovaciones en el mercado) y con sus entrenadores (minutos y confianza).\n\n" +
                        "Cada oficina tiene plazas de cada tipo. Una promesa que da el salto a 1ª/2ª pasa a profesional.",
                )
            }
            Text("Valor ${money(clients.sumOf { it.marketValue })} · comisiones ${money(clients.sumOf { Economy.monthlyClientCommission(it) })} cada 4 semanas", style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
        }
        ClientType.entries.forEach { type ->
            val list = groups[type].orEmpty()
            val max = a.slotsFor(type)
            item(key = "h_${type.name}") {
                SectionLabel("${type.short} · ${list.size}/$max", color = if (type == ClientType.PROMESA) Palette.Blue else Palette.Violet)
            }
            items(list, key = { it.id }) { p ->
                ClientCard(
                    p, clubs[p.clubId], ScoutingEngine.report(p, a), loads[p.id] ?: 0,
                    onMove = { moving = p }, onManage = { vm.open(Screen.PlayerDetail(p.id)) },
                    trialClub = p.trialClubId?.let { clubs[it]?.name },
                )
            }
            if (list.size < max) item(key = "add_${type.name}") {
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .border(1.5.dp, Palette.Emerald.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                        .clickable { vm.tab(Tab.MARKET) }.padding(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (type == ClientType.PROMESA) "+ Captar una promesa" else "+ Captar un profesional", style = MaterialTheme.typography.titleSmall, color = Palette.Emerald)
                        Text("${max - list.size} plaza${if (max - list.size > 1) "s" else ""} libre${if (max - list.size > 1) "s" else ""}", style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
    moving?.let { p -> MoveDialog(vm, p, a, onDismiss = { moving = null }) }
}

// ------------------------------------------------------------------ Ofrecer / mover

@Composable
fun MoveDialog(vm: GameViewModel, p: Player, a: Agency, onDismiss: () -> Unit, startInTrial: Boolean = false) {
    val repo by vm.repo.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val (kind, why) = repo?.offerMode(p, a) ?: (null to "")
    val canTrial = Trials.available(p, vm.clubs.value[p.clubId]?.tier)
    var trialMode by remember { mutableStateOf(canTrial && (startInTrial || kind == null)) }
    var list by remember { mutableStateOf<List<GameRepository.ClubOption>?>(null) }
    var trials by remember { mutableStateOf<List<Club>?>(null) }
    LaunchedEffect(p.id, kind) { if (kind != null) list = vm.suitableClubs(p) }
    LaunchedEffect(p.id, canTrial) { if (canTrial) trials = vm.trialClubs(p) }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Palette.Surface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(p.lastName, modifier = Modifier.weight(1f))
                HelpIcon(
                    "Mover a un jugador",
                    "Ofrecer: abre una negociación con el club que elijas. Los traspasos y cesiones solo con el mercado abierto; los jugadores libres y los precontratos (último año) en cualquier momento.\n\n" +
                        "Prueba (solo promesas, ${money(Trials.COST)}): el club ve al chaval entrenar. Si convence y está libre, le ofrecen contrato al momento; si tiene club, se lo apuntan y tendrás ventaja al ofrecérselo en el mercado.",
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (canTrial) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = !trialMode, onClick = { trialMode = false }, label = { Text("Ofrecer") })
                    FilterChip(selected = trialMode, onClick = { trialMode = true }, label = { Text("Prueba · ${money(Trials.COST)}") })
                }
                if (p.clubId != null && p.contractYearsLeft <= 2 && !trialMode) OutlinedButton(onClick = { onDismiss(); vm.startRenewal(p.id) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Text("Renovar con su club")
                }
                if (trialMode) {
                    val t = trials
                    if (t == null) CircularProgressIndicator(color = Palette.Emerald)
                    else if (t.isEmpty()) EmptyHint("Ningún club encaja ahora con su nivel.")
                    else LazyColumn(Modifier.heightIn(max = 380.dp)) {
                        items(t, key = { it.id }) { c ->
                            Row(
                                Modifier.fillMaxWidth().clickable(enabled = !busy && a.actionAvailable) { onDismiss(); vm.trial(p.id, c.id) }.padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(c.name, style = MaterialTheme.typography.titleSmall)
                                    Text("${c.country.display} · ${c.tier}ª", style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
                                }
                                if (p.trialClubId == c.id) Tag("YA LE QUIERE", Palette.Emerald)
                            }
                        }
                    }
                } else if (kind == null) Text(why, style = MaterialTheme.typography.bodySmall, color = Palette.Amber)
                if (!trialMode && kind != null) {
                    Text(why, style = MaterialTheme.typography.bodySmall, color = Palette.Emerald)
                    val l = list
                    if (l == null) CircularProgressIndicator(color = Palette.Emerald)
                    else LazyColumn(Modifier.heightIn(max = 380.dp)) {
                        items(l, key = { it.club.id }) { o ->
                            val c = o.club
                            val blocked = c.vetoesAgent || (!a.office.topClubsAccess && c.prestige >= 80)
                            Row(
                                Modifier.fillMaxWidth().clickable(enabled = !blocked && !busy) { onDismiss(); vm.offerPlayer(p.id, c.id) }.padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(c.name, style = MaterialTheme.typography.titleSmall, color = if (blocked) Palette.TextMuted else Palette.TextPrimary)
                                    Text(
                                        "${c.country.display} · ${c.tier}ª · director ${c.directorStyle.display.lowercase()}" + when {
                                            c.vetoesAgent -> " · te tiene vetado"
                                            !a.office.topClubsAccess && c.prestige >= 80 -> " · no atiende a una cafetería"
                                            else -> ""
                                        },
                                        style = MaterialTheme.typography.bodySmall, color = if (blocked) Palette.Red else Palette.TextMuted,
                                    )
                                }
                                if (p.trialClubId == c.id) Tag("LE QUIERE", Palette.Emerald)
                                else if (o.injuryNeed) Tag("BAJA EN SU PUESTO", Palette.Emerald)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {}, dismissButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}

// ------------------------------------------------------------------ Ficha

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerDetailScreen(vm: GameViewModel, playerId: Long) {
    val clients by vm.clients.collectAsStateWithLifecycle()
    val clubs by vm.clubs.collectAsStateWithLifecycle()
    val agency by vm.agency.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    var p by remember { mutableStateOf<Player?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(playerId, clients, refresh, busy) { if (!busy) p = vm.player(playerId) }
    val a = agency ?: return
    val player = p ?: return
    val club = clubs[player.clubId]
    val report = remember(player, a) { ScoutingEngine.report(player, a) }
    var tab by rememberSaveable { mutableIntStateOf(0) }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Column {
                    Text(player.fullName, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${player.age} años · ${player.position.display} · ${club?.let { "${it.name} (${it.tier}ª)" } ?: "Sin equipo"}",
                        style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted,
                    )
                }
            },
            navigationIcon = { IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Palette.Background),
        )
        if (!player.isClient) {
            ScoutingDetail(vm, player, club, report, a, busy) { refresh++ }
            return@Column
        }
        TabRow(selectedTabIndex = tab, containerColor = Palette.Background, contentColor = Palette.Emerald) {
            listOf("Contrato y mercado", "Psicología", "Carrera").forEachIndexed { i, t ->
                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t, style = MaterialTheme.typography.labelSmall) })
            }
        }
        when (tab) {
            0 -> ContractTab(vm, player, club, report, a, busy)
            1 -> PsychologyTab(vm, player, a, busy)
            else -> CareerTab(vm, player, clubs)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ContractTab(vm: GameViewModel, p: Player, club: Club?, report: ScoutReport, a: Agency, busy: Boolean) {
    val allSponsors by vm.sponsors.collectAsStateWithLifecycle()
    val deals = allSponsors.filter { it.playerId == p.id }
    var moving by remember { mutableStateOf(false) }
    var trialStart by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    val type = ClientType.of(p, club?.tier)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Rutina según el tipo de cliente
        SectionCard(
            title = type.display, accent = if (type == ClientType.PROMESA) Palette.Blue else Palette.Violet,
            help = if (type == ClientType.PROMESA)
                "Las promesas se trabajan todo el año: pruebas con clubes, ofrecerlas si están libres y charlas para mantenerlas motivadas."
            else "Los profesionales se mueven en el mercado (traspaso, cesión) y se cuidan con el míster: una reunión mejora su confianza y sus minutos.",
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (type == ClientType.PROMESA) {
                    Button(onClick = { trialStart = true; moving = true }, enabled = !busy && a.actionAvailable, modifier = Modifier.weight(1f)) { Text("Prueba") }
                    OutlinedButton(onClick = { trialStart = false; moving = true }, enabled = !busy, modifier = Modifier.weight(1f)) { Text("Ofrecer") }
                } else {
                    Button(onClick = { trialStart = false; moving = true }, enabled = !busy, modifier = Modifier.weight(1f)) { Text(if (a.phase.isWindow) "Ofrecer / Cesión" else "Ofrecer") }
                    OutlinedButton(onClick = { vm.coachMeeting(p.id) }, enabled = !busy && a.actionAvailable && p.clubId != null, modifier = Modifier.weight(1f)) { Text("Ver al míster") }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.startRenewal(p.id) }, enabled = !busy && p.clubId != null && p.contractYearsLeft <= 2, modifier = Modifier.weight(1f)) { Text("Renovar") }
                OutlinedButton(onClick = { vm.searchSponsor(p.id) }, enabled = !busy && a.actionAvailable, modifier = Modifier.weight(1f)) { Text("Patrocinador") }
            }
            p.trialClubId?.let { KeyValue("Le quiere tras la prueba", vm.clubs.value[it]?.name ?: "—", Palette.Emerald) }
        }

        SectionCard(title = "Contrato") {
            StatBar("Calidad actual (CA)", p.ca, 200, Palette.Emerald)
            RangeBar("Potencial estimado (PA)", report.pa.low, report.pa.high)
            KeyValue("Valor de mercado", money(p.marketValue), Palette.Emerald)
            if (p.clubId != null) {
                KeyValue("Salario", money(p.salary) + "/año")
                KeyValue("Contrato", "${p.contractYearsLeft} año${if (p.contractYearsLeft == 1) "" else "s"}")
                if (p.releaseClause > 0) KeyValue("Cláusula", money(p.releaseClause))
            }
            if (p.onLoan) KeyValue("Cesión", "vuelve a ${vm.clubs.value[p.loanParentClubId]?.name ?: "su club"}" + if (p.loanBuyOption > 0) " · opción ${money(p.loanBuyOption)}" else "", Palette.Blue)
            p.preContractClubId?.let { KeyValue("Precontrato", "${vm.clubs.value[it]?.name} · ${money(p.preContractSalary)}/año", Palette.Emerald) }
            KeyValue("Tu comisión", "${p.agentFeePct}% · ${money(Economy.monthlyClientCommission(p))} cada 4 semanas", Palette.Emerald)
        }

        SectionCard(title = "Patrocinios · carisma ${p.charisma}", accent = Palette.Violet) {
            val load = MarketingEngine.weeklyLoad(deals)
            StatBar("Carga mediática", load, p.personality.mediaLoadCap.coerceAtLeast(1) * 2,
                if (load > p.personality.mediaLoadCap) Palette.Red else Palette.Emerald, "$load h de ${p.personality.mediaLoadCap} h tolerables")
            if (deals.isEmpty()) EmptyHint("Sin contratos. Usa «Buscar patrocinador».")
            deals.forEach { d ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${d.brand} · ${d.category.display}", style = MaterialTheme.typography.titleSmall)
                        Text("${money(d.annualValue)}/año · ${d.yearsLeft} años · ${d.weeklyHours} h/sem", style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
                    }
                    TextButton(onClick = { confirm = "¿Rescindir el contrato con ${d.brand}?" to { vm.cancelSponsor(d) } }) { Text("Rescindir", color = Palette.Red) }
                }
            }
        }
        TextButton(onClick = { confirm = "¿Dejar de representar a ${p.fullName}? Pierdes su comisión y algo de reputación." to { vm.releaseClient(p.id) } }) {
            Text("Desvincular cliente", color = Palette.Red)
        }
    }
    if (moving) MoveDialog(vm, p, a, onDismiss = { moving = false }, startInTrial = trialStart)
    confirm?.let { (t, act) -> ConfirmDialog("Confirmar", t, "Confirmar", danger = true, onConfirm = act, onDismiss = { confirm = null }) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PsychologyTab(vm: GameViewModel, p: Player, a: Agency, busy: Boolean) {
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    val pe = p.personality
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (p.hasTutor) OutlinedButton(onClick = { vm.setTutor(p.id, false) }, enabled = !busy) { Text("Quitar tutor") }
            else Button(onClick = { vm.setTutor(p.id, true) }, enabled = !busy) { Text("Asignar tutor (${Economy.TUTOR_WEEKLY} €/sem)") }
            OutlinedButton(onClick = { vm.individualTalk(p.id) }, enabled = !busy && a.actionAvailable) { Text("Charla individual") }
            OutlinedButton(onClick = { vm.pressExclusive(p.id) }, enabled = !busy && a.actionAvailable) { Text("Filtrar a prensa") }
            if (a.favorsCoach > 0) OutlinedButton(onClick = { vm.useCoachFavor(p.id) }, enabled = !busy) { Text("Pedir minutos al míster") }
            if (p.environment == Environment.TOXIC || p.environment == Environment.SOLITARY)
                OutlinedButton(onClick = { confirm = "Aislarle de su entorno 10 semanas cuesta 8.000 € y baja algo su moral." to { vm.isolate(p.id) } }, enabled = !busy) { Text("Aislar del entorno") }
        }
        SectionCard(title = "Estado") {
            StatBar("Moral", p.morale); StatBar("Forma", p.form)
            StatBar("Relación con el míster", p.coachRelation); StatBar("Confianza en ti", p.agentSatisfaction)
        }
        SectionCard(title = "Personalidad: ${pe.display}", accent = Palette.Violet) {
            Text(pe.description, style = MaterialTheme.typography.bodySmall)
            TraitBar("Entrenamiento", multLabel(pe.training, "Flojo", "Normal", "Intenso"))
            TraitBar("Fidelidad al club", signedLabel(pe.loyalty, "Baja", "Alta"))
            TraitBar("Ambición", attr20(p.ambition))
            TraitBar("Profesionalidad", attr20(p.professionalism))
            TraitBar("Tirón comercial", multLabel(pe.marketing, "Bajo", "Normal", "Alto"))
            TraitBar("Riesgo de polémicas", multLabel(pe.crisisRisk, "Bajo", "Normal", "Alto"), goodHigh = false)
            TraitBar("Exigencia salarial", multLabel(pe.salaryDemand, "Baja", "Normal", "Alta"), goodHigh = false)
            TraitBar("Ganas de jugar fuera", signedLabel(pe.abroad, "Pocas", "Muchas"))
        }
        SectionCard(title = "Entorno: ${p.environment.display}", accent = envColor(p.environment)) {
            Text(p.environment.description, style = MaterialTheme.typography.bodySmall)
            if (p.hasTutor) Tag("CON TUTOR", Palette.Emerald)
            if (p.isolatedWeeks > 0) Tag("AISLADO ${p.isolatedWeeks} SEMANAS", Palette.Blue)
        }
    }
    confirm?.let { (t, act) -> ConfirmDialog("Confirmar", t, "Confirmar", danger = true, onConfirm = act, onDismiss = { confirm = null }) }
}

@Composable
private fun CareerTab(vm: GameViewModel, p: Player, clubs: Map<Long, Club>) {
    val contracts by vm.contracts.collectAsStateWithLifecycle()
    val mine = contracts.filter { it.playerId == p.id }
    val history = p.careerLog.split(';').filter { it.isNotBlank() }.mapNotNull {
        val parts = it.split('|'); if (parts.size == 3) Triple(parts[0], parts[1], parts[2].toLongOrNull() ?: 0L) else null
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            SectionCard(title = "Esta temporada") {
                Row(Modifier.fillMaxWidth()) {
                    Metric("Minutos", "${p.seasonMinutes}", modifier = Modifier.weight(1f))
                    Metric("Goles", "${p.seasonGoals}", Palette.Emerald, Modifier.weight(1f))
                    Metric("Carisma", "${p.charisma}", Palette.Violet, Modifier.weight(1f))
                }
                KeyValue("Cliente desde", "Temporada ${p.clientSinceSeason}")
                KeyValue("Veces vendido por tu agencia", "${p.timesSoldByAgency}")
            }
        }
        item {
            SectionCard(title = "Evolución del valor") {
                val points = history.map { it.first to it.third } + ("Hoy" to p.marketValue)
                val max = points.maxOf { it.second }.coerceAtLeast(1)
                points.forEach { (season, v) ->
                    StatBar(if (season == "Hoy") "Hoy" else "Temporada $season", (v * 100 / max).toInt(), 100, Palette.Emerald, money(v))
                }
            }
        }
        item {
            SectionCard(title = "Historial de clubes") {
                if (history.isEmpty()) EmptyHint("Primera temporada contigo en ${clubs[p.clubId]?.name ?: "el mercado"}.")
                history.forEach { (season, clubName, _) -> KeyValue("Temporada $season", clubName) }
            }
        }
        if (mine.isNotEmpty()) item {
            SectionCard(title = "Contratos firmados contigo") {
                mine.forEach { c -> KeyValue("T${c.season} · ${clubs[c.clubId]?.name ?: ""}", "${money(c.salary)}/año · ${c.years}a") }
            }
        }
    }
}

// ------------------------------------------------------------------ Ficha de scouting (no representado)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScoutingDetail(vm: GameViewModel, p: Player, club: Club?, report: ScoutReport, a: Agency, busy: Boolean, onChanged: () -> Unit) {
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    var poachFee by remember { mutableFloatStateOf(6f) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionCard(title = "Informe del ojeador") {
            ScoutBlock(report)
            KeyValue("Valor de mercado", money(p.marketValue), Palette.Emerald)
            if (p.clubId != null) KeyValue("Contrato", "${p.contractYearsLeft} años · ${money(p.salary)}/año")
            Text("Las horquillas se estrechan cada semana que lo tengas en tu lista.", style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
        }
        SectionCard(title = "Captación") {
            if (p.rivalAgencyId == null) {
                Text("Probabilidad estimada de que firme: ${(Economy.recruitChance(p, a) * 100).toInt()}%", style = MaterialTheme.typography.bodySmall, color = levelColor((Economy.recruitChance(p, a) * 100).toInt()))
                Button(onClick = { vm.recruit(p.id) }, enabled = !busy && a.actionAvailable, modifier = Modifier.fillMaxWidth()) { Text("Ofrecerle representación") }
            } else {
                Text("Tiene agente (agencia rival). Satisfacción con él: ${p.agentSatisfaction}", style = MaterialTheme.typography.bodySmall, color = if (p.agentSatisfaction < 40) Palette.Emerald else Palette.TextMuted)
                Text("Comisión que le ofreces: ${poachFee.toInt()}%", style = MaterialTheme.typography.titleSmall)
                Slider(poachFee, { poachFee = it }, valueRange = 2f..10f, steps = 7)
                Button(
                    onClick = { confirm = "Intentar que rompa con su agente por un ${poachFee.toInt()}% de comisión. La agencia rival se enterará." to { vm.poach(p.id, poachFee.toInt()) } },
                    enabled = !busy && a.actionAvailable, modifier = Modifier.fillMaxWidth(),
                ) { Text("Intentar robarlo") }
            }
            OutlinedButton(onClick = { vm.follow(p.id); onChanged() }, enabled = !busy && a.actionAvailable, modifier = Modifier.fillMaxWidth()) {
                Text("Mandar ojeador (${money(ScoutingEngine.followCost(p, club?.tier, a))})")
            }
            OutlinedButton(onClick = { vm.toggleShortlist(p.id); onChanged() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text(if (p.shortlisted) "Quitar de mi lista" else "Añadir a mi lista (seguimiento semanal)")
            }
        }
    }
    confirm?.let { (t, act) -> ConfirmDialog("Confirmar", t, "Confirmar", danger = true, onConfirm = act, onDismiss = { confirm = null }) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScoutBlock(r: ScoutReport) {
    RangeBar("Calidad (CA)", r.ca.low, r.ca.high, color = Palette.Emerald)
    RangeBar("Potencial (PA)", r.pa.low, r.pa.high)
    Row {
        Text(stars(r.stars), style = MaterialTheme.typography.titleMedium, color = Palette.Amber, modifier = Modifier.weight(1f))
        Text("Confianza ${r.confidence}%", style = MaterialTheme.typography.labelMedium, color = levelColor(r.confidence))
    }
    if (r.tags.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        r.tags.forEach { Tag(it.uppercase(), if (it.contains("lesion", true) || it.contains("tóxico") || it.contains("conflictivo")) Palette.Red else Palette.Violet) }
    }
}
