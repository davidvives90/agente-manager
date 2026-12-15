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
import com.agentemanager.core.engine.MarketingEngine
import com.agentemanager.core.engine.ScoutReport
import com.agentemanager.core.engine.ScoutingEngine
import com.agentemanager.core.model.*
import com.agentemanager.ui.components.*
import com.agentemanager.ui.theme.Palette

fun envColor(e: Environment) = when (e) {
    Environment.PROFESSIONAL -> Palette.Emerald
    Environment.FAMILY -> Palette.Blue
    Environment.SOLITARY -> Palette.Amber
    Environment.TOXIC -> Palette.Red
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClientRow(p: Player, club: Club?, load: Int, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(p.fullName, style = MaterialTheme.typography.titleSmall)
            Text(
                "${p.position.short} · ${p.age} años · ${club?.name ?: "Sin equipo"} · ${p.personality.display}",
                style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 4.dp)) {
                Tag(p.environment.display.uppercase(), envColor(p.environment))
                if (p.injuredWeeks > 0) Tag("LESIÓN ${p.injuredWeeks}s", Palette.Red)
                if (p.frozen) Tag("GRADA", Palette.Red)
                if (p.clubId == null) Tag("LIBRE", Palette.Amber)
                else if (p.contractYearsLeft <= 1) Tag("CONTRATO ${p.contractYearsLeft}a", Palette.Amber)
                Tag("FORMA ${p.form}", levelColor(p.form))
                Tag("MORAL ${p.morale}", levelColor(p.morale))
                if (p.agentSatisfaction < 40) Tag("QUIERE IRSE", Palette.Red)
                if (load > p.personality.mediaLoadCap) Tag("SOBRECARGA MEDIÁTICA", Palette.Amber)
                if (p.calledUp) Tag("SELECCIÓN", Palette.Violet)
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("${p.ca}", style = MaterialTheme.typography.titleMedium, color = Palette.Emerald)
            Text("✦ ${p.charisma}", style = MaterialTheme.typography.labelMedium, color = Palette.Violet)
        }
    }
}

/** Cartera: lista de representados con indicadores rápidos. */
@Composable
fun ClientsScreen(vm: GameViewModel) {
    val clients by vm.clients.collectAsStateWithLifecycle()
    val clubs by vm.clubs.collectAsStateWithLifecycle()
    val agency by vm.agency.collectAsStateWithLifecycle()
    val sponsors by vm.sponsors.collectAsStateWithLifecycle()
    val loads = sponsors.groupBy { it.playerId }.mapValues { (_, l) -> MarketingEngine.weeklyLoad(l) }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text("Cartera", style = MaterialTheme.typography.headlineSmall)
            Text(
                "${clients.size}/${agency?.maxClients ?: 0} plazas · valor total ${money(clients.sumOf { it.marketValue })}",
                style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted,
            )
        }
        if (clients.isEmpty()) item {
            SectionCard(title = "Sin clientes", accent = Palette.Amber) {
                EmptyHint("No representas a nadie. Ve a Mercado: los torneos juveniles y los libres son baratos, y los amateurs firman gratis.")
            }
        }
        items(clients, key = { it.id }) { p ->
            SectionCard { ClientRow(p, clubs[p.clubId], loads[p.id] ?: 0) { vm.open(Screen.PlayerDetail(p.id)) } }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PlayerDetailScreen(vm: GameViewModel, playerId: Long) {
    val clients by vm.clients.collectAsStateWithLifecycle()
    val clubs by vm.clubs.collectAsStateWithLifecycle()
    val agency by vm.agency.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val allSponsors by vm.sponsors.collectAsStateWithLifecycle()
    var p by remember { mutableStateOf<Player?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(playerId, clients, refresh, busy) { if (!busy) p = vm.player(playerId) }
    val a = agency ?: return
    val player = p ?: return
    val club = clubs[player.clubId]
    val report = remember(player, a) { ScoutingEngine.report(player, a) }
    val deals = allSponsors.filter { it.playerId == player.id }

    var picker by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    var poachFee by remember { mutableFloatStateOf(6f) }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(player.fullName) },
            navigationIcon = { IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Palette.Background),
        )
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionCard(title = "Ficha") {
                Text("${player.position.display} · ${player.age} años · ${player.country.display}", style = MaterialTheme.typography.bodyMedium)
                Text(club?.let { "${it.name} (${it.tier}ª div.)" } ?: "Sin equipo", style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
                if (player.isClient) {
                    StatBar("Calidad actual (CA)", player.ca, 200, Palette.Emerald)
                    RangeBar("Potencial estimado (PA)", report.pa.low, report.pa.high)
                    if (player.traitKnown && player.trait != HiddenTrait.NONE) Tag(player.trait.display.uppercase(), Palette.Amber)
                } else ScoutBlock(report)
                KeyValue("Valor de mercado", money(player.marketValue), Palette.Emerald)
                if (player.clubId != null) {
                    KeyValue("Salario", money(player.salary) + "/año")
                    KeyValue("Contrato", "${player.contractYearsLeft} años")
                    if (player.releaseClause > 0) KeyValue("Cláusula", money(player.releaseClause))
                }
                if (player.isClient) KeyValue("Tu comisión", "${player.agentFeePct}%")
            }

            SectionCard(title = "Personalidad · ${player.personality.display}", accent = Palette.Violet) {
                Text(player.personality.description, style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val pe = player.personality
                    Tag("ENTRENO ×${"%.2f".format(pe.training)}", Palette.Slate)
                    Tag("MARKETING ×${"%.2f".format(pe.marketing)}", Palette.Slate)
                    Tag("LEALTAD ×${"%.2f".format(pe.loyalty)}", Palette.Slate)
                    Tag("CRISIS ×${"%.2f".format(pe.crisisRisk)}", Palette.Slate)
                    Tag("SUELDO ×${"%.2f".format(pe.salaryDemand)}", Palette.Slate)
                }
            }

            SectionCard(title = "Entorno · ${player.environment.display}", accent = envColor(player.environment)) {
                Text(player.environment.description, style = MaterialTheme.typography.bodySmall)
                if (player.isClient) {
                    StatBar("Moral", player.morale); StatBar("Forma", player.form)
                    StatBar("Relación con el míster", player.coachRelation); StatBar("Satisfacción contigo", player.agentSatisfaction)
                    if (player.isolatedWeeks > 0) Tag("AISLADO ${player.isolatedWeeks} SEMANAS", Palette.Blue)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (player.hasTutor) OutlinedButton(onClick = { vm.setTutor(player.id, false) }, enabled = !busy) { Text("Quitar tutor") }
                        else OutlinedButton(onClick = { vm.setTutor(player.id, true) }, enabled = !busy) { Text("Poner tutor (1k/sem)") }
                        if (player.environment == Environment.TOXIC || player.environment == Environment.SOLITARY)
                            OutlinedButton(onClick = { confirm = "Aislarle de su entorno 10 semanas cuesta 8.000 € y baja algo su moral." to { vm.isolate(player.id) } }, enabled = !busy) { Text("Aislar del entorno") }
                    }
                }
            }

            if (player.isClient) {
                SectionCard(title = "Imagen y patrocinios · carisma ${player.charisma}", accent = Palette.Violet) {
                    StatBar("Atractivo mediático", player.charisma, 100, Palette.Violet)
                    val load = MarketingEngine.weeklyLoad(deals)
                    StatBar("Carga mediática semanal", load, player.personality.mediaLoadCap.coerceAtLeast(1) * 2,
                        if (load > player.personality.mediaLoadCap) Palette.Red else Palette.Emerald, "$load h / ${player.personality.mediaLoadCap} h")
                    if (load > player.personality.mediaLoadCap) Text("Más preocupado por su marca que por el balón: pierde forma cada semana.", style = MaterialTheme.typography.bodySmall, color = Palette.Red)
                    if (deals.isEmpty()) EmptyHint("Sin contratos. Llegan ofertas según su carisma y división.")
                    deals.forEach { d ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${d.brand} · ${d.category.display}", style = MaterialTheme.typography.titleSmall)
                                Text("${money(d.annualValue)}/año · ${d.yearsLeft} años · ${d.weeklyHours} h/sem${if (d.moralClause) " · cláusula moral" else ""}", style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
                            }
                            TextButton(onClick = { confirm = "¿Rescindir el contrato con ${d.brand}? Se pierde el dinero restante." to { vm.cancelSponsor(d) } }) { Text("Rescindir", color = Palette.Red) }
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { vm.pressExclusive(player.id) }, enabled = !busy) { Text("Dar exclusiva real (+favor prensa)") }
                        if (a.favorsPress > 0) OutlinedButton(onClick = { vm.usePressFavor(player.id) }, enabled = !busy) { Text("Pedir artículo favorable") }
                    }
                }

                SectionCard(title = "Temporada") {
                    KeyValue("Minutos", "${player.seasonMinutes}")
                    KeyValue("Goles", "${player.seasonGoals}")
                    KeyValue("Cliente desde", "Temporada ${player.clientSinceSeason}")
                    KeyValue("Veces vendido por tu agencia", "${player.timesSoldByAgency}")
                    if (a.favorsCoach > 0) OutlinedButton(onClick = { vm.useCoachFavor(player.id) }, enabled = !busy) { Text("Gastar favor: pedir minutos al míster") }
                }

                SectionCard(title = "Acciones") {
                    if (a.phase.isWindow) Button(onClick = { picker = true }, enabled = !busy && a.actionAvailable, modifier = Modifier.fillMaxWidth()) {
                        Text(if (player.clubId == null) "Buscarle equipo" else "Ofrecerlo a otro club")
                    }
                    if (player.clubId != null && player.contractYearsLeft <= 2)
                        OutlinedButton(onClick = { vm.startRenewal(player.id) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Negociar renovación") }
                    TextButton(onClick = { confirm = "¿Dejar de representar a ${player.fullName}? Pierdes su comisión y algo de reputación." to { vm.releaseClient(player.id) } }) {
                        Text("Desvincular cliente", color = Palette.Red)
                    }
                }
            } else {
                SectionCard(title = "Captación") {
                    val rivalId = player.rivalAgencyId
                    if (rivalId == null) {
                        Button(onClick = { vm.recruit(player.id) }, enabled = !busy && a.actionAvailable, modifier = Modifier.fillMaxWidth()) { Text("Ofrecerle representación") }
                    } else {
                        Text("Tiene agente (agencia rival). Satisfacción con él: ${player.agentSatisfaction}", style = MaterialTheme.typography.bodySmall, color = if (player.agentSatisfaction < 40) Palette.Emerald else Palette.TextMuted)
                        Text("Comisión que le ofreces: ${poachFee.toInt()}%", style = MaterialTheme.typography.titleSmall)
                        Slider(poachFee, { poachFee = it }, valueRange = 2f..10f, steps = 7)
                        Button(
                            onClick = { confirm = "Poaching: intentar que rompa con su agente por un ${poachFee.toInt()}% de comisión. La agencia rival se enterará." to { vm.poach(player.id, poachFee.toInt()) } },
                            enabled = !busy && a.actionAvailable, modifier = Modifier.fillMaxWidth(),
                        ) { Text("Intentar robarlo") }
                    }
                    OutlinedButton(onClick = { vm.follow(player.id); refresh++ }, enabled = !busy && a.actionAvailable, modifier = Modifier.fillMaxWidth()) {
                        Text("Mandar ojeador (${money(ScoutingEngine.followCost(player, club?.tier, a))})")
                    }
                    OutlinedButton(onClick = { vm.toggleShortlist(player.id); refresh++ }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        Text(if (player.shortlisted) "Quitar de mi lista" else "Añadir a mi lista")
                    }
                }
            }
        }
    }

    if (picker) ClubPicker(vm, player, onDismiss = { picker = false })
    confirm?.let { (t, act) -> ConfirmDialog("Confirmar", t, "Confirmar", danger = true, onConfirm = act, onDismiss = { confirm = null }) }
}

@Composable
fun ScoutBlock(r: ScoutReport) {
    RangeBar("Calidad (CA)", r.ca.low, r.ca.high, color = Palette.Emerald)
    RangeBar("Potencial (PA)", r.pa.low, r.pa.high)
    Row {
        Text(stars(r.stars), style = MaterialTheme.typography.titleMedium, color = Palette.Amber, modifier = Modifier.weight(1f))
        Text("Confianza ${r.confidence}%", style = MaterialTheme.typography.labelMedium, color = levelColor(r.confidence))
    }
    r.traitHint?.let { Tag(it.uppercase(), Palette.Amber) }
}

@Composable
private fun ClubPicker(vm: GameViewModel, p: Player, onDismiss: () -> Unit) {
    var list by remember { mutableStateOf<List<Club>?>(null) }
    val agency by vm.agency.collectAsStateWithLifecycle()
    LaunchedEffect(p.id) { list = vm.suitableClubs(p) }
    val a = agency ?: return
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Palette.Surface,
        title = { Text("¿A qué club lo ofreces?") },
        text = {
            val l = list
            if (l == null) CircularProgressIndicator(color = Palette.Emerald)
            else LazyColumn(Modifier.heightIn(max = 460.dp)) {
                items(l, key = { it.id }) { c ->
                    val blocked = c.vetoesAgent || (!a.office.topClubsAccess && c.prestige >= 80)
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = !blocked) { onDismiss(); vm.offerPlayer(p.id, c.id) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(c.name, style = MaterialTheme.typography.titleSmall, color = if (blocked) Palette.TextMuted else Palette.TextPrimary)
                            Text(
                                "${c.country.display} · ${c.tier}ª · DD ${c.directorStyle.display}" + when {
                                    c.vetoesAgent -> " · TE TIENE VETADO"
                                    !a.office.topClubsAccess && c.prestige >= 80 -> " · no atiende a una cafetería"
                                    else -> ""
                                },
                                style = MaterialTheme.typography.bodySmall, color = if (blocked) Palette.Red else Palette.TextMuted,
                            )
                        }
                        Tag("REL ${c.agentRelation}", if (c.agentRelation >= 0) Palette.Emerald else Palette.Red)
                    }
                }
            }
        },
        confirmButton = {}, dismissButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}
