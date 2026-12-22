package com.agentemanager.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.agentemanager.core.engine.NegotiationEngine
import com.agentemanager.core.engine.Severity
import com.agentemanager.core.engine.Tone
import com.agentemanager.ui.theme.Palette

fun money(v: Long): String = if (v < 0) "−" + NegotiationEngine.money(-v) else NegotiationEngine.money(v)

fun toneColor(t: Tone): Color = when (t) {
    Tone.POSITIVE -> Palette.Emerald
    Tone.NEUTRAL -> Palette.Slate
    Tone.TENSE -> Palette.Amber
    Tone.HOSTILE -> Palette.Red
}

fun severityColor(s: Severity): Color = when (s) {
    Severity.INFO -> Palette.Blue
    Severity.OPPORTUNITY -> Palette.Emerald
    Severity.WARNING -> Palette.Amber
    Severity.CRISIS -> Palette.Red
}

/** Color "semáforo" para valores 0..100 (alto = bueno). */
fun levelColor(v: Int): Color = when {
    v >= 65 -> Palette.Emerald
    v >= 35 -> Palette.Amber
    else -> Palette.Red
}

@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    accent: Color? = null,
    onClick: (() -> Unit)? = null,
    /** Explicación escondida tras un icono «?» en la cabecera. */
    help: String? = null,
    trailing: @Composable (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Palette.Surface)
            .border(1.dp, accent?.copy(alpha = 0.45f) ?: Palette.Outline, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (title != null || trailing != null || help != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (title != null) Text(
                    title.uppercase(), style = MaterialTheme.typography.labelSmall,
                    color = accent ?: Palette.TextMuted, modifier = Modifier.weight(1f),
                ) else Spacer(Modifier.weight(1f))
                trailing?.invoke()
                if (help != null) HelpIcon(title ?: "Ayuda", help)
            }
        }
        content()
    }
}

/** Icono «?» discreto: la explicación larga solo aparece si el jugador la pide. */
@Composable
fun HelpIcon(title: String, text: String) {
    var open by remember { mutableStateOf(false) }
    Box(
        Modifier.padding(start = 6.dp).size(22.dp).clip(RoundedCornerShape(11.dp))
            .border(1.dp, Palette.Outline, RoundedCornerShape(11.dp))
            .clickable { open = true },
        contentAlignment = Alignment.Center,
    ) { Text("?", style = MaterialTheme.typography.labelMedium, color = Palette.TextMuted, fontWeight = FontWeight.Bold) }
    if (open) AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(title) },
        text = { Text(text, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = { TextButton(onClick = { open = false }) { Text("Entendido") } },
    )
}

/** Título de bloque con ayuda opcional, para listas sin tarjeta. */
@Composable
fun SectionLabel(text: String, help: String? = null, color: Color = Palette.TextMuted) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text.uppercase(), style = MaterialTheme.typography.labelSmall, color = color, modifier = Modifier.weight(1f))
        if (help != null) HelpIcon(text, help)
    }
}

@Composable
fun Tag(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = color,
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 7.dp, vertical = 3.dp),
    )
}

/** Barra de progreso etiquetada (0..max). */
@Composable
fun StatBar(label: String, value: Int, max: Int = 100, color: Color = levelColor(value * 100 / max), valueText: String = "$value") {
    Column(Modifier.fillMaxWidth()) {
        Row {
            Text(label, style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted, modifier = Modifier.weight(1f))
            Text(valueText, style = MaterialTheme.typography.labelMedium, color = color)
        }
        Spacer(Modifier.height(3.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Palette.SurfaceHigh)
        ) {
            Box(
                Modifier
                    .fillMaxWidth((value.toFloat() / max).coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(3.dp))
                    .background(color)
            )
        }
    }
}

@Composable
fun KeyValue(key: String, value: String, valueColor: Color = Palette.TextPrimary) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(key, style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.labelMedium, color = valueColor, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun Metric(label: String, value: String, color: Color = Palette.TextPrimary, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = Palette.TextMuted)
        Text(value, style = MaterialTheme.typography.titleMedium, color = color)
    }
}

@Composable
fun EmptyHint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted, modifier = Modifier.padding(vertical = 4.dp))
}

/** Modal de confirmación para acciones irreversibles (ultimátums, aceptar ofertas, despedir clientes…). */
@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirm: String,
    danger: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.Surface,
        title = { Text(title, style = MaterialTheme.typography.titleMedium) },
        text = { Text(text, style = MaterialTheme.typography.bodyMedium, color = Palette.TextPrimary) },
        confirmButton = {
            Button(
                onClick = { onConfirm(); onDismiss() },
                colors = ButtonDefaults.buttonColors(containerColor = if (danger) Palette.Red else Palette.Emerald),
            ) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar", color = Palette.TextMuted) } },
    )
}

/** Barra de horquilla de scouting: rango visible (low..high) sobre una escala 0..200. */
@Composable
fun RangeBar(label: String, low: Int, high: Int, max: Int = 200, color: Color = Palette.Blue) {
    Column(Modifier.fillMaxWidth()) {
        Row {
            Text(label, style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted, modifier = Modifier.weight(1f))
            Text(if (low == high) "$low" else "$low – $high", style = MaterialTheme.typography.labelMedium, color = color)
        }
        Spacer(Modifier.height(3.dp))
        BoxWithConstraints(
            Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(Palette.SurfaceHigh)
        ) {
            val start = maxWidth * (low.toFloat() / max).coerceIn(0f, 1f)
            val width = (maxWidth * ((high - low).coerceAtLeast(1).toFloat() / max)).coerceAtLeast(4.dp)
            Box(
                Modifier.offset(x = start).width(width).fillMaxHeight()
                    .clip(RoundedCornerShape(4.dp)).background(color.copy(alpha = 0.85f))
            )
        }
    }
}

fun stars(v: Double): String {
    val full = v.toInt()
    val half = v - full >= 0.5
    return "★".repeat(full) + (if (half) "½" else "") + "☆".repeat((5 - full - if (half) 1 else 0).coerceAtLeast(0))
}
