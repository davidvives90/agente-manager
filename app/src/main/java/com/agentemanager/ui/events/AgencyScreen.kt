package com.agentemanager.ui.events

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.agentemanager.GameViewModel
import com.agentemanager.core.engine.Economy
import com.agentemanager.ui.components.*
import com.agentemanager.ui.theme.Palette

/** Progresión de la agencia: oficina, personal y libro de operaciones. */
@Composable
fun AgencyScreen(vm: GameViewModel) {
    val agency by vm.agency.collectAsStateWithLifecycle()
    val contracts by vm.contracts.collectAsStateWithLifecycle()
    val clubs by vm.clubs.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val a = agency ?: return

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Agencia", style = MaterialTheme.typography.headlineSmall) }
        item {
            SectionCard(title = "Finanzas") {
                KeyValue("Caja", money(a.money), if (a.money >= 0) Palette.Emerald else Palette.Red)
                KeyValue("Gastos fijos / semana", money(Economy.weeklyCosts(a)), Palette.Amber)
                KeyValue("Comisión traspasos", "${Economy.TRANSFER_INTERMEDIARY_PCT}% del fee")
                KeyValue("Derechos de imagen", "${Economy.IMAGE_RIGHTS_PCT}% de patrocinios")
                StatBar("Reputación", a.reputation)
            }
        }
        item {
            SectionCard(title = "Personal") {
                KeyValue("Oficina", "Nivel ${a.officeLevel} · ${a.maxClients} clientes")
                KeyValue("Ojeadores", "${a.scouts}")
                KeyValue("Abogados deportivos", "${a.lawyers}")
                KeyValue("Marketing", "${a.marketers}")
            }
        }
        items(Economy.Upgrade.entries) { u ->
            val cost = Economy.upgradeCost(a, u)
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(u.display, style = MaterialTheme.typography.titleSmall)
                        Text(u.description, style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
                    }
                    Spacer(Modifier.width(8.dp))
                    if (cost == null) Tag("MÁX", Palette.Slate)
                    else Button(onClick = { vm.buy(u) }, enabled = !busy && a.money >= cost) { Text(money(cost)) }
                }
            }
        }
        item {
            SectionCard(title = "Libro de operaciones") {
                if (contracts.isEmpty()) EmptyHint("Aún no has cerrado ninguna operación.")
                contracts.forEach { c ->
                    Row(Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f)) {
                            Text("${clubs[c.clubId]?.name ?: "Club"} · ${c.kind}", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "T${c.season} · ${money(c.salary)}/año × ${c.years} · fee ${money(c.transferFee)}" +
                                    if (c.hiddenCommission > 0) " · pago oculto" else "",
                                style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted,
                            )
                        }
                        Text("+${money(c.agencyIncome)}", style = MaterialTheme.typography.labelMedium, color = Palette.Emerald)
                    }
                }
            }
        }
    }
}
