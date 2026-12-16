package com.agentemanager.ui.negotiation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.agentemanager.GameViewModel
import com.agentemanager.core.engine.*
import com.agentemanager.data.repo.GameRepository
import com.agentemanager.ui.components.*
import com.agentemanager.ui.theme.Palette
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

/**
 * Sala de negociación en 3 frentes: club vendedor (desbloquear la salida), club comprador (oferta y contraoferta)
 * y jugador (satisfacción y cierre). Cuando los tres están en verde aparece «Firmar contrato y cobrar prima».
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
    LaunchedEffect(s?.round, s?.status, s?.patience, s?.buyerAgreed, s?.role, agency) { s?.let { ctx = vm.context(it) } }
    var front by rememberSaveable { mutableIntStateOf(-1) }
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }

    val club = s?.let { clubs[it.clubId] }
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Column {
                    Text(ctx?.player?.fullName ?: "Negociación", style = MaterialTheme.typography.titleMedium)
                    Text(
                        (s?.let { if (it.loanDeal) "Cesión" else if (it.preContract) "Precontrato" else it.kind.display } ?: "") + (club?.let { " · ${it.name}" } ?: ""),
                        style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted,
                    )
                }
            },
            navigationIcon = { IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás") } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Palette.Background),
        )
        val a = agency
        val c = ctx
        val r = repo
        if (s == null || a == null || c == null || r == null) return@Column
        val pct = r.playerOfferPct(s, c)
        // Frente por defecto: el primero que esté sin resolver
        val defaultFront = when {
            s.kind == NegotiationKind.TRANSFER && !s.sellerOk -> 0
            !s.buyerAgreed -> 1
            else -> 2
        }
        val current = if (front < 0) defaultFront else front
        val sellerName = c.currentClub?.name ?: "Club actual"

        // ---------------- cabecera: 3 frentes
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val sellerColor = when (s.sellerStatus) {
                SellerStatus.ACCEPTED, SellerStatus.NOT_APPLICABLE -> Palette.Emerald
                SellerStatus.NEGOTIATING -> Palette.Amber
                SellerStatus.BLOCKED -> Palette.Red
            }
            FrontChip("Vendedor", if (s.sellerOk) "✅ ${s.sellerStatus.display}" else s.sellerStatus.display, sellerColor, current == 0, Modifier.weight(1f)) { front = 0 }
            FrontChip("Comprador", if (s.buyerAgreed) "✅ Aceptado" else "Paciencia ${s.patience}", if (s.buyerAgreed) Palette.Emerald else if (s.patience < 30) Palette.Red else Palette.Amber, current == 1, Modifier.weight(1f)) { front = 1 }
            FrontChip("Jugador", "$pct%" + if (pct >= 75 || s.kind == NegotiationKind.RENEWAL) " ✅" else "", if (pct >= 75 || s.kind == NegotiationKind.RENEWAL) Palette.Emerald else if (pct >= 55) Palette.Amber else Palette.Red, current == 2, Modifier.weight(1f)) { front = 2 }
            FrontChip("Chat", "${s.messages.size}", Palette.Slate, current == 3, Modifier.weight(0.7f)) { front = 3 }
        }
        if (a.isDeadlineDay) Text(
            "DEADLINE DAY · ${a.hour}:00" + if (a.hour >= 23) " · riesgo de fax" else if (a.hour >= 18) " · pánico" else "",
            style = MaterialTheme.typography.labelSmall, color = if (a.hour >= 23) Palette.Red else Palette.Amber, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        s.messages.lastOrNull()?.let { m ->
            Text(m.text, style = MaterialTheme.typography.bodySmall, color = toneColor(m.tone), maxLines = 2, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp).clickable { front = 3 })
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (current) {
                0 -> SellerFront(vm, r, s, c, sellerName, busy) { confirm = it }
                1 -> BuyerFront(vm, r, s, c, a, busy) { confirm = it }
                2 -> PlayerFront(vm, r, s, c, pct, busy)
                else -> ChatLog(s, club?.name ?: "Club")
            }
        }

        // ---------------- barra de cierre
        Surface(color = Palette.Surface, tonalElevation = 3.dp) {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                when {
                    s.readyToSign -> {
                        val fee = Economy.signingFee(c.club.tier, s.clubOffer.salary, s.loanDeal) + s.agreedFee * Economy.TRANSFER_INTERMEDIARY_PCT / 100
                        Button(
                            onClick = { vm.negotiate(s.id, AgentMove.Sign) }, enabled = !busy,
                            colors = ButtonDefaults.buttonColors(containerColor = if (pct >= 75 || s.kind == NegotiationKind.RENEWAL) Palette.Emerald else Palette.Amber),
                            modifier = Modifier.fillMaxWidth().height(54.dp),
                        ) {
                            Text(
                                if (pct >= 75 || s.kind == NegotiationKind.RENEWAL) "FIRMAR CONTRATO Y COBRAR PRIMA (~${money(fee)})" else "FIRMAR (el jugador duda: habrá que convencerle)",
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    s.status == NegotiationStatus.PLAYER_DECISION -> Button(onClick = { front = 2 }, colors = ButtonDefaults.buttonColors(containerColor = Palette.Violet), modifier = Modifier.fillMaxWidth()) {
                        Text("Convence a ${c.player.firstName} →")
                    }
                    s.isLive -> Text(
                        when {
                            !s.sellerOk -> "Pendiente: desbloquear la salida con $sellerName."
                            !s.buyerAgreed -> "Pendiente: que ${c.club.name} acepte los términos."
                            else -> ""
                        },
                        style = MaterialTheme.typography.bodySmall, color = Palette.Amber,
                    )
                    else -> {
                        val (txt, col) = when (s.status) {
                            NegotiationStatus.AGREED -> "Firmado: ${NegotiationEngine.describe(s.clubOffer)}" to Palette.Emerald
                            NegotiationStatus.BROKEN_OFF -> "El club ha roto las negociaciones." to Palette.Red
                            NegotiationStatus.COLLAPSED -> when (s.collapseReason) {
                                "FAX" -> "El fax no llegó a tiempo. Operación caída."
                                "MEDICAL" -> "Reconocimiento médico fallido. Operación caída."
                                "FFP" -> "El Fair Play Financiero impide inscribirle."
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
    }
    confirm?.let { (t, act) -> ConfirmDialog("Confirmar", t, "Confirmar", danger = true, onConfirm = act, onDismiss = { confirm = null }) }
}

@Composable
private fun FrontChip(title: String, status: String, color: Color, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier.clip(shape).background(if (selected) color.copy(alpha = 0.18f) else Palette.Surface)
            .border(1.dp, color.copy(alpha = if (selected) 0.9f else 0.4f), shape).clickable(onClick = onClick).padding(8.dp),
    ) {
        Text(title.uppercase(), style = MaterialTheme.typography.labelSmall, color = Palette.TextMuted)
        Text(status, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1)
    }
}

// ------------------------------------------------------------------ Frente 1: club vendedor

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SellerFront(vm: GameViewModel, r: GameRepository, s: NegotiationState, c: NegotiationContext, seller: String, busy: Boolean, ask: (Pair<String, () -> Unit>) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (s.kind != NegotiationKind.TRANSFER) {
            SectionCard(title = "Club actual", accent = Palette.Emerald) {
                Text(
                    when {
                        s.kind == NegotiationKind.RENEWAL -> "Renovación: no hay club vendedor."
                        s.preContract -> "Precontrato: se va libre cuando acabe su contrato. Sin traspaso. ✅"
                        else -> "Agente libre: no hay traspaso. ✅"
                    }, style = MaterialTheme.typography.bodyMedium,
                )
            }
            return@Column
        }
        SectionCard(title = "Acuerdo con $seller", accent = if (s.sellerOk) Palette.Emerald else Palette.Amber) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Precio de salida", style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(if (s.loanDeal) "Cesión · 0 €" else money(s.effectiveAsk), style = MaterialTheme.typography.headlineSmall, color = if (s.sellerOk) Palette.Emerald else Palette.Amber)
                        if (s.effectiveAsk != s.sellerAsk && !s.loanDeal) Text(
                            "  ${money(s.sellerAsk)}", style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted, textDecoration = TextDecoration.LineThrough,
                        )
                    }
                }
                Tag((if (s.sellerOk) "✅ " else "") + s.sellerStatus.display.uppercase(), if (s.sellerOk) Palette.Emerald else if (s.sellerStatus == SellerStatus.NEGOTIATING) Palette.Amber else Palette.Red)
            }
            if (!s.loanDeal) {
                KeyValue("Oferta del comprador", money(s.buyerFeeOffer), if (s.buyerFeeOffer >= s.effectiveAsk) Palette.Emerald else Palette.Amber)
                StatBar("Cobertura del precio", ((s.buyerFeeOffer * 100) / s.effectiveAsk.coerceAtLeast(1)).toInt().coerceAtMost(100), 100, if (s.sellerOk) Palette.Emerald else Palette.Amber)
            } else KeyValue("Opción de compra", money(s.loanBuyOption), Palette.Blue)
            StatBar("Paciencia de $seller", s.sellerPatience)
        }
        if (!s.loanDeal && s.isOpen) {
            SectionCard(title = "Desbloquear la salida") {
                Text("Ceder % de futura venta (rebaja 15 / 30 / 45%)", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(10, 25, 40).forEach { pct ->
                        val m = AgentMove.SellOn(pct)
                        OutlinedButton(
                            onClick = { vm.negotiate(s.id, m) }, enabled = !busy && r.sellerMoveAvailable(s, m, c),
                            modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp),
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("$pct%", fontWeight = FontWeight.Bold)
                                Text(money(s.copy(sellOnOffered = pct).effectiveAsk), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
                ActionRow(
                    "Renuncia de primas del jugador", "−20%. Exige que confíe en ti (satisfacción ${c.player.agentSatisfaction}/65).",
                    enabled = !busy && r.sellerMoveAvailable(s, AgentMove.WaiveBonus, c) && c.player.agentSatisfaction > 65,
                ) { vm.negotiate(s.id, AgentMove.WaiveBonus) }
                ActionRow(
                    "Solicitar cesión (1 año)", if (r.loanAcceptable(s, c)) "0 € hoy, con opción de compra. $seller lo aceptaría." else "$seller lo ve como pieza importante: probablemente la rechace.",
                    enabled = !busy && r.sellerMoveAvailable(s, AgentMove.RequestLoan, c),
                ) { vm.negotiate(s.id, AgentMove.RequestLoan) }
                ActionRow(
                    "Forzar salida (transfer request)", "−30% de golpe, pero quema la paciencia y tu relación con $seller, y el jugador choca con su míster.",
                    enabled = !busy && r.sellerMoveAvailable(s, AgentMove.ForceExit, c), danger = true,
                ) { ask("${c.player.firstName} pedirá públicamente salir. $seller rebajará un 30%, pero tu relación con su directiva y la del jugador con su míster se resentirán." to { vm.negotiate(s.id, AgentMove.ForceExit) }) }
            }
            if (!s.sellerOk) Text(
                "Consejo: también puedes ir a «Comprador» y pedirle que suba su oferta o rebajar el sueldo para liberar dinero.",
                style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted,
            )
        }
    }
}

@Composable
private fun ActionRow(title: String, hint: String, enabled: Boolean, danger: Boolean = false, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth()) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = if (danger && enabled) Palette.Red else Color.Unspecified)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
        }
    }
}

// ------------------------------------------------------------------ Frente 2: club comprador

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BuyerFront(vm: GameViewModel, r: GameRepository, s: NegotiationState, c: NegotiationContext, a: com.agentemanager.core.model.Agency, busy: Boolean, ask: (Pair<String, () -> Unit>) -> Unit) {
    var draft by remember(s.id, s.round, s.buyerAgreed, s.role) { mutableStateOf(s.lastDemand ?: s.clubOffer) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionCard(title = "${c.club.name} · director ${s.directorStyle.display.lowercase()}", accent = if (s.buyerAgreed) Palette.Emerald else Palette.Amber) {
            StatBar("Paciencia", s.patience)
            val lev = r.leverage(s, c)
            StatBar("Tu apalancamiento", lev, 100, if (lev >= 60) Palette.Emerald else if (lev >= 35) Palette.Amber else Palette.Red)
            if (s.buyerAgreed) Text("✅ Han aceptado: ${NegotiationEngine.describe(s.clubOffer)}", style = MaterialTheme.typography.bodySmall, color = Palette.Emerald)
            if (s.flashOffer && s.isLive) Text("⏱ Oferta relámpago: si contraofertas, se van a por su plan B.", style = MaterialTheme.typography.bodySmall, color = Palette.Red)
            if (s.benchThreat && s.isLive) Text("⚠ Amenazan con mandarle a la grada si no hay acuerdo.", style = MaterialTheme.typography.bodySmall, color = Palette.Red)
            if (s.clubOffer.isTrapBonus) Text("⚠ Primas trampa: ${s.clubOffer.bonusProbability}% de cobrarlas.", style = MaterialTheme.typography.bodySmall, color = Palette.Amber)
        }
        if (s.kind == NegotiationKind.TRANSFER && !s.loanDeal && s.isOpen) SectionCard(title = "Traspaso que ofrece") {
            KeyValue("Oferta actual", money(s.buyerFeeOffer), if (s.sellerOk) Palette.Emerald else Palette.Amber)
            KeyValue("Pide el vendedor", money(s.effectiveAsk))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.negotiate(s.id, AgentMove.AskBuyerRaise) }, enabled = !busy && !s.sellerOk, modifier = Modifier.weight(1f)) { Text("Pedir que suba") }
                OutlinedButton(onClick = { vm.negotiate(s.id, AgentMove.SalaryForFee) }, enabled = !busy && r.salaryForFeeAvailable(s, c), modifier = Modifier.weight(1f)) { Text("−10% sueldo → traspaso") }
            }
        }
        if (s.isOpen) SectionCard(title = "Rol garantizado") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SquadRole.entries.forEach { role ->
                    val credible = r.roleCredible(role, c)
                    FilterChip(
                        selected = s.role == role, enabled = !busy,
                        onClick = { vm.negotiate(s.id, AgentMove.SetRole(role)) },
                        label = { Text((if (!credible) "🔒 " else "") + role.display, style = MaterialTheme.typography.labelSmall) },
                    )
                }
            }
            Text("Prometer más protagonismo compromete al club a pagar más traspaso y comisión, y gusta al jugador. Con 🔒 el director no se lo cree.", style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
        }
        if (s.isOpen) {
            SectionCard(title = "Términos personales") {
                if (!s.flashOffer) {
                    TermsEditor(draft, s.clubOffer) { draft = it }
                    Thermometer(r.greedRatio(s, draft, c.player), a.lawyers)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val d = draft
                            if (s.flashOffer) ask("Es una oferta relámpago: si contraofertas, la retiran." to { vm.negotiate(s.id, AgentMove.Demand(d)) })
                            else vm.negotiate(s.id, AgentMove.Demand(d))
                        },
                        enabled = !busy, modifier = Modifier.weight(1f),
                    ) { Text("Proponer") }
                    OutlinedButton(
                        onClick = { ask("Aceptar: ${NegotiationEngine.describe(s.clubOffer)}." to { vm.negotiate(s.id, AgentMove.AcceptOffer) }) },
                        enabled = !busy && !s.buyerAgreed, modifier = Modifier.weight(1f),
                    ) { Text("Aceptar su oferta") }
                }
                TextButton(onClick = { draft = s.clubOffer }) { Text("Copiar su oferta en el editor") }
            }
            SectionCard(title = "Tácticas de presión") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PressureTactic.entries.filter { it != PressureTactic.FORCE_TRANSFER_REQUEST }.forEach { t ->
                        val ok = r.tacticAvailable(s, t, c) && !busy
                        val ch = r.tacticChance(s, t, c)
                        AssistChip(
                            onClick = { ask("${t.display}: ${t.description}" + (ch?.let { "\n\nProbabilidad de éxito: ${(it * 100).toInt()}%." } ?: "") to { vm.negotiate(s.id, AgentMove.Tactic(t)) }) },
                            enabled = ok, label = { Text(t.display + (ch?.let { " · ${(it * 100).toInt()}%" } ?: "")) },
                            colors = AssistChipDefaults.assistChipColors(labelColor = Palette.Amber),
                        )
                    }
                }
            }
            TextButton(
                onClick = { ask("Levantarte de la mesa cierra la negociación y enfría la relación con el club." to { vm.negotiate(s.id, AgentMove.WalkAway) }) },
                enabled = !busy, modifier = Modifier.fillMaxWidth(),
            ) { Text("Levantarse de la mesa", color = Palette.Red) }
        }
    }
}

// ------------------------------------------------------------------ Frente 3: jugador

@Composable
private fun PlayerFront(vm: GameViewModel, r: GameRepository, s: NegotiationState, c: NegotiationContext, pct: Int, busy: Boolean) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionCard(title = "${c.player.fullName} · ${c.player.personality.display}", accent = if (pct >= 75) Palette.Emerald else Palette.Amber) {
            StatBar("Satisfacción con la oferta", pct, 100, if (pct >= 75) Palette.Emerald else if (pct >= 55) Palette.Amber else Palette.Red, "$pct% (firma sin dudar desde 75%)")
            Text(
                "Le influyen el salario y la prima, el prestigio del club, los minutos que tendrá (rol garantizado: ${s.role.display.lowercase()}), " +
                    "jugar en su país y su entorno (${c.player.environment.display.lowercase()}).",
                style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted,
            )
        }
        if (s.status == NegotiationStatus.PLAYER_DECISION) {
            Text("Elige un argumento (cada uno, una vez):", style = MaterialTheme.typography.titleSmall, color = Palette.Violet)
            PlayerArgument.entries.forEach { arg ->
                val ch = r.persuasionChance(s, arg, c)
                val used = arg in s.argumentsUsed
                OutlinedButton(onClick = { vm.negotiate(s.id, AgentMove.Persuade(arg)) }, enabled = !busy && !used, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth()) {
                        Row {
                            Text(arg.display, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            Text(if (used) "usado" else "${(ch * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = levelColor((ch * 100).toInt()))
                        }
                        Text("«${arg.pitch}»", style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
                    }
                }
            }
        } else if (s.isLive && pct < 75 && s.kind != NegotiationKind.RENEWAL) {
            SectionCard(title = "Cómo subir su satisfacción") {
                Text("• Pide más salario o prima de fichaje en «Comprador».", style = MaterialTheme.typography.bodySmall)
                Text("• Garantízale un rol mayor (titular o estrella).", style = MaterialTheme.typography.bodySmall)
                Text("• O firma igualmente e intenta convencerle con un argumento.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun ChatLog(s: NegotiationState, clubName: String) {
    val listState = rememberLazyListState()
    LaunchedEffect(s.messages.size) { if (s.messages.isNotEmpty()) listState.scrollToItem(s.messages.size - 1) }
    LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(s.messages.size) { i -> Bubble(s.messages[i], clubName) }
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
        if (t.performanceBonus > 0) IntStepper("Probabilidad realista de primas", t.bonusProbability, offer.bonusProbability, 5, 95, suffix = "%", step = 5) { onChange(t.copy(bonusProbability = it)) }
        MoneyStepper("Cláusula de rescisión", t.releaseClause, offer.releaseClause, lowerIsBetter = true) { onChange(t.copy(releaseClause = it)) }
        IntStepper("% futura venta", t.sellOnPct, offer.sellOnPct, 0, 30, suffix = "%") { onChange(t.copy(sellOnPct = it)) }
        IntStepper("Tu comisión", t.agentFeePct, offer.agentFeePct, 5, 15, suffix = "%") { onChange(t.copy(agentFeePct = it)) }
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
