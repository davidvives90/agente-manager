package com.agentemanager.ui.menu

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.agentemanager.GameViewModel
import com.agentemanager.core.model.AgentProfile
import com.agentemanager.core.model.Background
import com.agentemanager.core.model.Country
import com.agentemanager.ui.components.*
import com.agentemanager.ui.theme.Palette

/** Creador de agente: datos básicos, trasfondo (5 arquetipos), 10 puntos libres y bonus de legado. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AgentCreatorScreen(vm: GameViewModel, slot: Int, snackbar: SnackbarHostState) {
    BackHandler { vm.backToSlots() }
    val busy by vm.busy.collectAsStateWithLifecycle()
    val unlocked by vm.unlocked.collectAsStateWithLifecycle()

    var first by remember { mutableStateOf("") }
    var last by remember { mutableStateOf("") }
    var agencyName by remember { mutableStateOf("") }
    var country by remember { mutableStateOf(Country.SPAIN) }
    var age by remember { mutableFloatStateOf(32f) }
    var background by remember { mutableStateOf(Background.EX_PLAYER) }
    val points = remember { mutableStateMapOf("Negociación" to 0, "Scouting" to 0, "Marketing" to 0, "Gestión de crisis" to 0, "Red de contactos" to 0) }
    val left = AgentProfile.FREE_POINTS - points.values.sum()
    val titles = remember(unlocked) { vm.achievements.titles() }
    var title by remember { mutableStateOf("Novato") }
    var legacy by remember { mutableStateOf(true) }
    // Tutorial activado por defecto en la primera partida (sin logros todavía)
    var tutorial by remember { mutableStateOf(unlocked.isEmpty()) }
    val (legacyMoney, legacyRep) = vm.achievements.legacy()

    fun profile() = AgentProfile(
        firstName = first.trim().ifBlank { "Álex" }, lastName = last.trim().ifBlank { "Rivas" },
        nationality = country, age = age.toInt(), background = background,
        negotiation = AgentProfile.BASE + points.getValue("Negociación"),
        scouting = AgentProfile.BASE + points.getValue("Scouting"),
        marketing = AgentProfile.BASE + points.getValue("Marketing"),
        crisis = AgentProfile.BASE + points.getValue("Gestión de crisis"),
        network = AgentProfile.BASE + points.getValue("Red de contactos"),
        title = title,
    )

    Scaffold(containerColor = Palette.Background, snackbarHost = { SnackbarHost(snackbar) }) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { vm.backToSlots() }) { Text("← Ranuras") }
                Spacer(Modifier.weight(1f))
                Tag("RANURA $slot", Palette.Emerald)
            }
            Text("Crea a tu agente", style = MaterialTheme.typography.headlineSmall)

            SectionCard(title = "Datos básicos") {
                OutlinedTextField(first, { first = it }, label = { Text("Nombre") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(last, { last = it }, label = { Text("Apellido") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(agencyName, { agencyName = it }, label = { Text("Nombre de la agencia") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("Nacionalidad (idioma y bonus de scouting en su liga)", style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Country.entries.forEach { c -> FilterChip(selected = c == country, onClick = { country = c }, label = { Text(c.display) }) }
                }
                Text("Edad: ${age.toInt()} años", style = MaterialTheme.typography.titleSmall)
                Slider(age, { age = it }, valueRange = 25f..60f, steps = 34)
                val p = profile()
                Text(
                    when {
                        p.age < 32 -> "Joven: los clubes te respetan menos, pero conectas con los juveniles (+${(p.youthAffinity * 100).toInt()}% afinidad)."
                        p.age >= 45 -> "Veterano: +${p.veteranContacts} contactos iniciales, pero los jugadores te exigen más."
                        else -> "Edad media: equilibrio entre contactos (+${p.veteranContacts}) y cercanía con los jóvenes."
                    },
                    style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted,
                )
            }

            SectionCard(title = "Trasfondo profesional") {
                Background.entries.forEach { b ->
                    val sel = b == background
                    SectionCard(accent = if (sel) Palette.Emerald else null, onClick = { background = b }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = sel, onClick = { background = b })
                            Column(Modifier.weight(1f)) {
                                Text(b.display, style = MaterialTheme.typography.titleSmall)
                                Text(b.description, style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
                                Text("Capital inicial: ${money(b.startMoney)}", style = MaterialTheme.typography.labelMedium, color = Palette.Emerald)
                            }
                        }
                    }
                }
            }

            SectionCard(title = "Atributos · $left puntos libres", accent = if (left == 0) Palette.Emerald else Palette.Amber) {
                points.keys.toList().forEach { k ->
                    val v = points.getValue(k)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(k, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = { if (v > 0) points[k] = v - 1 }, enabled = v > 0, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(36.dp)) { Text("−") }
                        Text("${AgentProfile.BASE + v}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.width(40.dp), color = levelColor((AgentProfile.BASE + v) * 100 / AgentProfile.MAX))
                        OutlinedButton(
                            onClick = { if (left > 0 && AgentProfile.BASE + v < AgentProfile.MAX) points[k] = v + 1 },
                            enabled = left > 0 && AgentProfile.BASE + v < AgentProfile.MAX, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(36.dp),
                        ) { Text("+") }
                    }
                }
            }

            SectionCard(title = "Prestigio y legado") {
                Text("Título de perfil", style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    titles.distinct().forEach { t -> FilterChip(selected = t == title, onClick = { title = t }, label = { Text(t) }) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Bonus de legado", style = MaterialTheme.typography.titleSmall)
                        Text("${unlocked.size} logros → +${money(legacyMoney)} y +$legacyRep reputación", style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
                    }
                    Switch(legacy, { legacy = it }, enabled = legacyMoney > 0)
                }
            }

            SectionCard(help = "Empiezas sin clientes. El tutorial te guía paso a paso para fichar a tu primer futbolista, buscarle club y cerrar tu primera negociación. Puedes saltarlo en cualquier momento desde el Despacho.") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Tutorial guiado", style = MaterialTheme.typography.titleSmall)
                        Text("Aprende a fichar a tu primer jugador", style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
                    }
                    Switch(tutorial, { tutorial = it })
                }
            }

            Button(
                onClick = { vm.createGame(slot, agencyName, profile(), legacy && legacyMoney > 0, tutorial) },
                enabled = !busy && left == 0, modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text(if (busy) "Generando 5 países, 20 ligas y miles de jugadores…" else if (left > 0) "Reparte los $left puntos que faltan" else "Abrir la agencia") }
            Spacer(Modifier.height(24.dp))
        }
    }
}
