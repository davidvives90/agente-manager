package com.agentemanager.ui.events

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.agentemanager.core.engine.GameEvent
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
