package com.agentemanager.ui.events

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.agentemanager.core.engine.Effect
import com.agentemanager.core.engine.GameEvent
import com.agentemanager.ui.components.money
import com.agentemanager.ui.components.Tag
import com.agentemanager.ui.components.severityColor
import com.agentemanager.ui.theme.Palette

/** Dilema: el jugador elige y el simulador resuelve con probabilidades según el perfil del futbolista. */
@Composable
fun EventDialog(event: GameEvent, playerName: String?, onChoose: (Int) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.Surface,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Tag(event.severity.name, severityColor(event.severity))
                Text(event.title, style = MaterialTheme.typography.titleMedium)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (playerName != null) Text(playerName, style = MaterialTheme.typography.labelSmall, color = Palette.TextMuted)
                Text(event.body, style = MaterialTheme.typography.bodyMedium)
                event.choices.forEachIndexed { i, c ->
                    OutlinedButton(onClick = { onChoose(i) }, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth()) {
                            Text(c.label, style = MaterialTheme.typography.titleSmall)
                            effectSummary(c.success).takeIf { it.isNotBlank() }?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
                            }
                            if (c.successChance < 1.0) {
                                val pct = (c.successChance.coerceIn(0.0, 1.0) * 100).toInt()
                                Text(
                                    "Éxito estimado: $pct%",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (pct >= 65) Palette.Emerald else if (pct >= 40) Palette.Amber else Palette.Red,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Más tarde") } },
    )
}

/** Resumen numérico de las consecuencias de una opción (si sale bien). */
fun effectSummary(e: Effect): String = buildList {
    fun n(label: String, v: Int) { if (v != 0) add("$label ${if (v > 0) "+" else ""}$v") }
    n("Moral", e.morale); n("Forma", e.form); n("Míster", e.coachRelation); n("Carisma", e.charisma)
    n("Profesionalidad", e.professionalism); n("CA", e.caDelta); n("Reputación", e.reputation)
    n("Relación club", e.clubRelation); n("Satisfacción", e.satisfaction); n("Moralidad", e.morality)
    n("Favores míster", e.favorsCoach); n("Favores director", e.favorsDirector); n("Favores prensa", e.favorsPress)
    if (e.injuryWeeks > 0) add("Lesión ${e.injuryWeeks} sem")
    if (e.agencyMoney != 0L) add("Caja ${if (e.agencyMoney > 0) "+" else ""}${money(e.agencyMoney)}")
    if (e.playerIncome > 0) add("Ingresos jugador ${money(e.playerIncome)}")
    if (e.loan > 0) add("Préstamo ${money(e.loan)}")
    e.sponsorDeal?.let { add("Contrato ${it.brand} ${money(it.annualValue)}/año") }
    if (e.cancelSponsors) add("Rescinde patrocinios")
    if (e.tutor == true) add("Tutor (1.000 €/sem)")
    if (e.isolateWeeks > 0) add("Aislado ${e.isolateWeeks} sem")
    e.newEnvironment?.let { add("Entorno → ${it.display}") }
    if (e.leavesAgency) add("SE VA DE TU AGENCIA")
    if (e.signAsClient) add("Firma contigo")
}.joinToString(" · ")
