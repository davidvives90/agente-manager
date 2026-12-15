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
import com.agentemanager.ui.components.*
import com.agentemanager.ui.theme.Palette
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

/**
 * Negociación: duelo psicológico Agente ↔ Director Deportivo ↔ Jugador.
 * Cabecera con Paciencia (tensión), Apalancamiento y estilo del director; chat; tácticas de presión con su
 * probabilidad; editor de términos; y, si el club dice sí, convencer a tu propio cliente.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NegotiationScreen(vm: GameViewModel, negotiationId: Long) {
    val state by remember(negotiationId) { vm.negotiation(negotiationId) }.collectAsStateWithLifecycle(initialValue = null)
    val clubs by vm.clubs.collectAsStateWithLifecycle()
    val agency by vm.agency.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val repo by vm.repo.collectAsStateWithLifecycle()
    var ctx by remember { mutableStateOf<NegotiationContext?>(null) }
    val s = state
    LaunchedEffect(s?.round, s?.status, s?.patience, agency) { s?.let { ctx = vm.context(it) } }

    var draft by remember { mutableStateOf<Terms?>(null) }
    LaunchedEffect(s?.id, s?.round) { if (s != null) draft = s.lastDemand ?: s.clubOffer }
    var showEditor by remember { mutableStateOf(true) }
    var pendingTactic by remember { mutableStateOf<PressureTactic?>(null) }
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }

    val club = s?.let { clubs[it.clubId] }
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Column {
                    Text(ctx?.player?.fullName ?: "Negociación", style = MaterialTheme.typography.titleMedium)
                    Text(club?.let { "${it.name} · DD ${it.directorStyle.display}" } ?: "", style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
                }
            },
            navigationIcon = { IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás") } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Palette.Background),
        )
        val a = agency
        val c = ctx
        val r = repo
        if (s == null || a == null || c == null || r == null) return@Column

        // ---------------- cabecera de estado: tensión, apalancamiento, reloj
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Tag(s.kind.display.uppercase(), Palette.Blue)
                Tag("RONDA ${s.round}", Palette.Slate)
                Tag(s.status.display.uppercase(), when (s.status) {
                    NegotiationStatus.AGREED -> Palette.Emerald
                    NegotiationStatus.OPEN -> Palette.Amber
                    NegotiationStatus.PLAYER_DECISION -> Palette.Violet
                    else -> Palette.Red
                })
                if (a.isDeadlineDay) Tag("${a.hour}:00", if (a.hour >= 23) Palette.Red else Palette.Amber)
            }
            StatBar("Paciencia del director (${s.directorStyle.display})", s.patience)
            val lev = r.leverage(s, c)
            StatBar("Tu apalancamiento", lev, 100, if (lev >= 60) Palette.Emerald else if (lev >= 35) Palette.Amber else Palette.Red)
            if (s.kind == NegotiationKind.TRANSFER) KeyValue(
                "Traspaso entre clubes",
                if (s.feeFeasible) "Encaminado · ~${money(s.agreedFee)}" else "Bloqueado · piden ${money(s.sellerAsk)}",
                if (s.feeFeasible) Palette.Emerald else Palette.Red,
            )
            if (s.flashOffer && s.isLive) Text("⏱ OFERTA RELÁMPAGO: tómalo o déjalo. Si contraofertas, se van a por su Plan B.", style = MaterialTheme.typography.bodySmall, color = Palette.Red)
            if (s.benchThreat && s.isLive) Text("⚠ Amenazan con mandarle a la grada si no hay acuerdo.", style = MaterialTheme.typography.bodySmall, color = Palette.Red)
            if (s.clubOffer.isTrapBonus) Text(
                "⚠ Variables trampa: ${money(s.clubOffer.performanceBonus)} en primas con ${s.clubOffer.bonusProbability}% de cumplirse (valor real ${money(s.clubOffer.expectedBonus)}).",
                style = MaterialTheme.typography.bodySmall, color = Palette.Amber,
            )
        }

        // ---------------- chat
        val listState = rememberLazyListState()
        LaunchedEffect(s.messages.size) { if (s.messages.isNotEmpty()) listState.animateScrollToItem(s.messages.size - 1) }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(), state = listState,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
        ) { items(s.messages.size) { i -> Bubble(s.messages[i], club?.name ?: "Club") } }

        // ---------------- panel inferior
        when (s.status) {
            NegotiationStatus.OPEN -> Surface(color = Palette.Surface, tonalElevation = 2.dp) {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState()).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("TÁCTICAS DE PRESIÓN", style = MaterialTheme.typography.labelSmall, color = Palette.TextMuted)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(PressureTactic.entries) { t ->
                            val ok = r.tacticAvailable(s, t, c) && !busy
                            val ch = r.tacticChance(s, t, c)
                            AssistChip(
                                onClick = { pendingTactic = t }, enabled = ok,
                                label = { Text(t.display + (ch?.let { " · ${(it * 100).toInt()}%" } ?: "")) },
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
                    if (showEditor && d != null && !s.flashOffer) {
                        TermsEditor(d, s.clubOffer) { draft = it }
                        Thermometer(r.greedRatio(s, d, c.player), a.lawyers)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                val dd = draft ?: return@Button
                                if (s.flashOffer) confirm = "Es una oferta relámpago: si contraofertas, retiran la oferta y van a por su Plan B." to { vm.negotiate(s.id, AgentMove.Demand(dd)) }
                                else vm.negotiate(s.id, AgentMove.Demand(dd))
                            },
                            enabled = !busy && draft != null, modifier = Modifier.weight(1f),
                        ) { Text("Enviar propuesta") }
                        OutlinedButton(
                            onClick = { confirm = "Aceptar: ${NegotiationEngine.describe(s.clubOffer)}. Es vinculante." to { vm.negotiate(s.id, AgentMove.AcceptOffer) } },
                            enabled = !busy, modifier = Modifier.weight(1f),
                        ) { Text("Aceptar su oferta") }
                    }
                    TextButton(
                        onClick = { confirm = "Levantarte de la mesa cierra la negociación y enfría la relación con el club." to { vm.negotiate(s.id, AgentMove.WalkAway) } },
                        enabled = !busy, modifier = Modifier.fillMaxWidth(),
                    ) { Text("Levantarse de la mesa", color = Palette.Red) }
                }
            }
            NegotiationStatus.PLAYER_DECISION -> Surface(color = Palette.Surface, tonalElevation = 2.dp) {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState()).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("El club acepta. Ahora convence a ${c.player.firstName} (${c.player.personality.display}, entorno ${c.player.environment.display.lowercase()}).", style = MaterialTheme.typography.titleSmall, color = Palette.Violet)
                    PlayerArgument.entries.forEach { arg ->
                        val ch = r.persuasionChance(s, arg, c)
                        OutlinedButton(onClick = { vm.negotiate(s.id, AgentMove.Persuade(arg)) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth()) {
                                Row {
                                    Text(arg.display, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                    Text("${(ch * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = levelColor((ch * 100).toInt()))
                                }
                                Text("«${arg.pitch}»", style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
                            }
                        }
                    }
                    TextButton(onClick = { confirm = "Renunciar a la operación." to { vm.negotiate(s.id, AgentMove.WalkAway) } }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        Text("Dejarlo estar", color = Palette.Red)
                    }
                }
            }
            else -> Surface(color = Palette.Surface) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val (txt, col) = when (s.status) {
                        NegotiationStatus.AGREED -> "Acuerdo cerrado: ${NegotiationEngine.describe(s.clubOffer)}" to Palette.Emerald
                        NegotiationStatus.BROKEN_OFF -> "El club ha roto las negociaciones." to Palette.Red
                        NegotiationStatus.COLLAPSED -> when (s.collapseReason) {
                            "FAX" -> "El fax no llegó a tiempo. Operación caída y jugador bloqueado hasta la próxima ventana."
                            "MEDICAL" -> "Reconocimiento médico fallido. Operación caída."
                            "FFP" -> "El Fair Play Financiero impide inscribirle. Operación caída."
                            else -> "La operación se ha caído en el último momento."
                        } to Palette.Red
                        else -> "Negociación terminada sin acuerdo." to Palette.Slate
                    }
                    Text(txt, color = col, style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = { vm.back() }, modifier = Modifier.fillMaxWidth()) { Text("Volver") }
                }
            }
        }
    }

    pendingTactic?.let { t ->
        val ch = ctx?.let { c -> repo?.tacticChance(state ?: return@let null, t, c) }
        ConfirmDialog(
            t.display,
            t.description + (ch?.let { "\n\nProbabilidad estimada de éxito: ${(it * 100).toInt()}%." } ?: "") + "\n\nNo se puede deshacer.",
            "Hacerlo", danger = true,
            onConfirm = { vm.negotiate(negotiationId, AgentMove.Tactic(t)) }, onDismiss = { pendingTactic = null },
        )
    }
    confirm?.let { (t, act) -> ConfirmDialog("Confirmar", t, "Confirmar", danger = true, onConfirm = act, onDismiss = { confirm = null }) }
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
        if (t.performanceBonus > 0) IntStepper("Probabilidad realista de primas", t.bonusProbability, offer.bonusProbability, 5, 95, suffix = "%", step = 5) { onChange(t.copy(bonusProbability = it)) }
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
private fun IntStepper(label: String, value: Int, offer: Int, min: Int, maxV: Int, suffix: String = "", step: Int = 1, onChange: (Int) -> Unit) {
    StepperRow(
        label, "$value$suffix", if (value == offer) Palette.TextPrimary else Palette.Emerald,
        if (value != offer) "(club: $offer$suffix)" else null,
        onMinus = { onChange((value - step).coerceIn(min, maxV)) }, onPlus = { onChange((value + step).coerceIn(min, maxV)) },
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
