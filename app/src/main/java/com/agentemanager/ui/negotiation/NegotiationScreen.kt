package com.agentemanager.ui.negotiation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.agentemanager.GameViewModel
import com.agentemanager.core.engine.*
import com.agentemanager.core.model.Player
import com.agentemanager.ui.components.*
import com.agentemanager.ui.theme.Palette
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NegotiationScreen(vm: GameViewModel, negotiationId: Long) {
    val state by vm.negotiation(negotiationId).collectAsStateWithLifecycle(initialValue = null)
    val clubs by vm.clubs.collectAsStateWithLifecycle()
    val agency by vm.agency.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    var player by remember { mutableStateOf<Player?>(null) }
    val s = state
    LaunchedEffect(s?.playerId, s?.round, s?.status) { s?.let { player = vm.player(it.playerId) } }

    // Propuesta en edición: parte de tu última petición o de la oferta del club
    var draft by remember { mutableStateOf<Terms?>(null) }
    LaunchedEffect(s?.round) { if (s != null) draft = s.lastDemand ?: s.clubOffer }
    var showEditor by remember { mutableStateOf(true) }
    var pendingTactic by remember { mutableStateOf<PressureTactic?>(null) }

    val club = s?.let { clubs[it.clubId] }
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Column {
                    Text(player?.fullName ?: "Negociación", style = MaterialTheme.typography.titleMedium)
                    Text(club?.name ?: "", style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
                }
            },
            navigationIcon = { IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás") } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Palette.Background),
        )
        if (s == null || agency == null) return@Column
        val a = agency!!

        // ---------------- cabecera de estado
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Tag(s.kind.display, Palette.Blue)
                Tag("RONDA ${s.round}", Palette.Slate)
                when (s.status) {
                    NegotiationStatus.OPEN -> Tag("EN CURSO", Palette.Amber)
                    NegotiationStatus.AGREED -> Tag("ACUERDO", Palette.Emerald)
                    NegotiationStatus.BROKEN_OFF -> Tag("ROTA", Palette.Red)
                    NegotiationStatus.WALKED_AWAY -> Tag("ABANDONADA", Palette.Slate)
                }
                if (a.isDeadlineDay) Tag("DEADLINE", Palette.Red)
            }
            StatBar("Paciencia del Director Deportivo", s.patience)
            if (s.kind == NegotiationKind.TRANSFER) {
                KeyValue(
                    "Traspaso entre clubes",
                    if (s.feeFeasible) "Encaminado · ~${money(s.agreedFee)}" else "Bloqueado · piden ${money(s.sellerAsk)}",
                    if (s.feeFeasible) Palette.Emerald else Palette.Red,
                )
            }
        }

        // ---------------- chat
        val listState = rememberLazyListState()
        LaunchedEffect(s.messages.size) { if (s.messages.isNotEmpty()) listState.animateScrollToItem(s.messages.size - 1) }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            state = listState,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(s.messages.size) { i -> Bubble(s.messages[i], club?.name ?: "Club") }
        }

        // ---------------- panel inferior
        if (s.isOpen) {
            Surface(color = Palette.Surface, tonalElevation = 2.dp) {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 430.dp).verticalScroll(rememberScrollState()).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Tácticas de presión
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(PressureTactic.entries) { t ->
                            val enabled = player != null && vm.tacticAvailable(s, t, player!!, a) && !busy
                            AssistChip(
                                onClick = { pendingTactic = t }, enabled = enabled,
                                label = { Text(t.display) },
                                colors = AssistChipDefaults.assistChipColors(labelColor = Palette.Amber),
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("TU PROPUESTA", style = MaterialTheme.typography.labelSmall, color = Palette.TextMuted, modifier = Modifier.weight(1f))
                        TextButton(onClick = { draft = s.clubOffer }) { Text("Copiar su oferta") }
                        TextButton(onClick = { showEditor = !showEditor }) { Text(if (showEditor) "Ocultar" else "Editar") }
                    }
                    val d = draft
                    if (showEditor && d != null) {
                        TermsEditor(d, s.clubOffer) { draft = it }
                        player?.let { p -> Thermometer(vm.greedRatio(s, d, p), a.lawyers) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { draft?.let { vm.negotiate(s.id, AgentMove.Demand(it)) } },
                            enabled = !busy && draft != null, modifier = Modifier.weight(1f),
                        ) { Text("Enviar propuesta") }
                        OutlinedButton(
                            onClick = { vm.negotiate(s.id, AgentMove.AcceptOffer) }, enabled = !busy, modifier = Modifier.weight(1f),
                        ) { Text("Aceptar su oferta") }
                    }
                    TextButton(onClick = { vm.negotiate(s.id, AgentMove.WalkAway) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        Text("Levantarse de la mesa", color = Palette.Red)
                    }
                }
            }
        } else {
            Surface(color = Palette.Surface) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val (txt, col) = when (s.status) {
                        NegotiationStatus.AGREED -> "Acuerdo cerrado: ${NegotiationEngine.describe(s.clubOffer)}" to Palette.Emerald
                        NegotiationStatus.BROKEN_OFF -> "El club ha roto las negociaciones." to Palette.Red
                        else -> "Negociación terminada sin acuerdo." to Palette.Slate
                    }
                    Text(txt, color = col, style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = { vm.back() }, modifier = Modifier.fillMaxWidth()) { Text("Volver") }
                }
            }
        }
    }

    pendingTactic?.let { t ->
        AlertDialog(
            onDismissRequest = { pendingTactic = null },
            containerColor = Palette.Surface,
            title = { Text(t.display) },
            text = { Text(t.description) },
            confirmButton = {
                TextButton(onClick = { pendingTactic = null; vm.negotiate(negotiationId, AgentMove.Tactic(t)) }) {
                    Text("Hacerlo", color = Palette.Amber)
                }
            },
            dismissButton = { TextButton(onClick = { pendingTactic = null }) { Text("Mejor no") } },
        )
    }
}

@Composable
private fun Bubble(m: ChatMessage, clubName: String) {
    val shape = RoundedCornerShape(14.dp)
    when (m.sender) {
        Sender.SYSTEM, Sender.PRESS -> {
            val c = if (m.sender == Sender.PRESS) Palette.Amber else toneColor(m.tone)
            Text(
                (if (m.sender == Sender.PRESS) "📰 " else "") + m.text,
                style = MaterialTheme.typography.bodySmall, color = c, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            )
        }
        Sender.AGENT -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Text(
                m.text, style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.widthIn(max = 300.dp).clip(shape).background(Palette.EmeraldDark).padding(10.dp),
            )
        }
        Sender.DIRECTOR, Sender.PLAYER -> Row(Modifier.fillMaxWidth()) {
            val border: Color = if (m.sender == Sender.PLAYER) Palette.Violet else toneColor(m.tone)
            Column(
                Modifier.widthIn(max = 300.dp).clip(shape).background(Palette.SurfaceHigh)
                    .border(1.dp, border.copy(alpha = 0.6f), shape).padding(10.dp)
            ) {
                Text(
                    if (m.sender == Sender.PLAYER) "Jugador" else "Director Deportivo · $clubName",
                    style = MaterialTheme.typography.labelSmall, color = border,
                )
                Text(m.text, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

private fun niceStep(v: Long): Long {
    val base = max(v, 10_000L).toDouble()
    return 10.0.pow(kotlin.math.floor(log10(base)) - 1).toLong().coerceAtLeast(1_000)
}

@Composable
private fun TermsEditor(t: Terms, offer: Terms, onChange: (Terms) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        MoneyStepper("Salario anual", t.salary, offer.salary) { onChange(t.copy(salary = it)) }
        IntStepper("Años", t.years, offer.years, 1, 5) { onChange(t.copy(years = it)) }
        MoneyStepper("Prima de fichaje", t.signingBonus, offer.signingBonus) { onChange(t.copy(signingBonus = it)) }
        MoneyStepper("Primas por objetivos", t.performanceBonus, offer.performanceBonus) { onChange(t.copy(performanceBonus = it)) }
        MoneyStepper("Cláusula de rescisión", t.releaseClause, offer.releaseClause, lowerIsBetter = true) { onChange(t.copy(releaseClause = it)) }
        IntStepper("% futura venta", t.sellOnPct, offer.sellOnPct, 0, 30, suffix = "%") { onChange(t.copy(sellOnPct = it)) }
        IntStepper("Comisión agente", t.agentFeePct, offer.agentFeePct, 0, 15, suffix = "%") { onChange(t.copy(agentFeePct = it)) }
        MoneyStepper("Comisión oculta", t.hiddenCommission, offer.hiddenCommission, danger = true) { onChange(t.copy(hiddenCommission = it)) }
    }
}

@Composable
private fun StepperRow(label: String, valueText: String, color: Color, hint: String?, onMinus: () -> Unit, onPlus: () -> Unit, onMinusBig: (() -> Unit)? = null, onPlusBig: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(valueText, style = MaterialTheme.typography.labelMedium, color = color, fontWeight = FontWeight.Bold)
                if (hint != null) Text("  $hint", style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
            }
        }
        if (onMinusBig != null) SmallBtn("«", onMinusBig)
        SmallBtn("−", onMinus)
        SmallBtn("+", onPlus)
        if (onPlusBig != null) SmallBtn("»", onPlusBig)
    }
}

@Composable
private fun SmallBtn(text: String, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick, contentPadding = PaddingValues(0.dp),
        modifier = Modifier.padding(start = 4.dp).size(width = 38.dp, height = 32.dp),
    ) { Text(text) }
}

@Composable
private fun MoneyStepper(label: String, value: Long, offer: Long, lowerIsBetter: Boolean = false, danger: Boolean = false, onChange: (Long) -> Unit) {
    val step = niceStep(max(value, offer))
    val better = if (lowerIsBetter) value < offer else value > offer
    val color = when {
        danger && value > 0 -> Palette.Red
        value == offer -> Palette.TextPrimary
        better -> Palette.Emerald
        else -> Palette.Amber
    }
    StepperRow(
        label, money(value), color, if (value != offer) "(club: ${money(offer)})" else null,
        onMinus = { onChange((value - step).coerceAtLeast(0)) }, onPlus = { onChange(value + step) },
        onMinusBig = { onChange((value - step * 10).coerceAtLeast(0)) }, onPlusBig = { onChange(value + step * 10) },
    )
}

@Composable
private fun IntStepper(label: String, value: Int, offer: Int, min: Int, maxV: Int, suffix: String = "", onChange: (Int) -> Unit) {
    StepperRow(
        label, "$value$suffix", if (value == offer) Palette.TextPrimary else Palette.Emerald,
        if (value != offer) "(club: $offer$suffix)" else null,
        onMinus = { onChange((value - 1).coerceIn(min, maxV)) }, onPlus = { onChange((value + 1).coerceIn(min, maxV)) },
    )
}

/** "Lectura" del DD: con abogados en plantilla sabes cuánto estás tensando la cuerda. */
@Composable
private fun Thermometer(ratio: Double, lawyers: Int) {
    if (lawyers == 0) {
        Text("Contrata un abogado deportivo para leer las reacciones del director.", style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
        return
    }
    val (label, color) = when {
        ratio <= 0.85 -> "Se lo quitarán de las manos (te quedas corto)" to Palette.Blue
        ratio <= 1.0 -> "Dentro de sus márgenes" to Palette.Emerald
        ratio <= 1.25 -> "Ambicioso: perderá algo de paciencia" to Palette.Amber
        else -> "Abusivo: riesgo de ruptura" to Palette.Red
    }
    val pct = (ratio.coerceIn(0.0, 2.0) * 50).toInt()
    StatBar("Lectura del abogado", pct, 100, color, label)
}
