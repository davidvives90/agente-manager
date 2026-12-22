package com.agentemanager.core.engine

import com.agentemanager.core.model.*
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.random.Random

/** Todo lo que el motor necesita saber en cada turno, además del estado. */
data class NegotiationContext(
    val player: Player,
    val agency: Agency,
    /** Club con el que negocias (comprador o el actual en renovaciones) */
    val club: Club,
    /** Club actual del jugador (null si es libre) */
    val currentClub: Club?,
    /** Juvenil de tu agencia candidato a "operación puente" */
    val packageCandidate: Player? = null,
)

/**
 * Motor de negociación avanzada: Tensión, Paciencia y Apalancamiento.
 *
 * 1. LÍMITES OCULTOS del director (ClubLimits) =
 *      salarioJusto(CA, división) × necesidad × relación × reputación × carisma × deadline × entorno × ruido
 * 2. RATIO DE CODICIA de una propuesta = coste del paquete / presupuesto del club para esos años.
 *      coste = salario·años + prima + primas·años·P(objetivos) + comisión% · salario·años + oculta·1.3 + %futura venta
 * 3. PACIENCIA: cada ronda sin acuerdo cuesta
 *      (6 + 45·max(0, ratio−1) + 6·puntosInasumibles + 1.5·ronda) × estiloDirector × (1.3 − apalancamiento/100)
 *      × (1 − 0.08·abogados) × (0.75 si deadline) × (1.2 si te pilló un farol)
 * 4. APALANCAMIENTO (0..100) = 30 + 60·(necesidad−1) + 12·(2 − añosContrato en renovaciones) + forma/5 + reputación/5 + bonus tácticas
 *      Acelera la concesión del club y frena su pérdida de paciencia.
 * 5. Tácticas del agente y de la IA del club modifican límites, paciencia, relación, reputación y moralidad.
 * 6. Cuando el club dice sí en un traspaso/libre, tu cliente decide (PlayerDecision) y puede que tengas que convencerle.
 * 7. Deadline Day: pánico desde las 18:00 (+20–40% límites) y riesgo de fax entre las 23:00 y las 23:59 (15%).
 */
class NegotiationEngine(private val rng: Random = Random.Default) {

    // ================================================================= apertura

    fun open(
        id: Long,
        kind: NegotiationKind,
        player: Player,
        club: Club,
        sellingClub: Club?,
        agency: Agency,
        preContract: Boolean = false,
    ): NegotiationState {
        val need = clubNeed(player, club)
        val limits = computeLimits(player, club, kind, agency, need)
        val opening = openingOffer(player, kind, limits)
        val value = player.marketValue
        val sellerAsk = if (kind == NegotiationKind.TRANSFER && sellingClub != null) {
            val loyalBonus = if (player.personality == Personality.LOYAL) 1.15 else 1.0
            (value * (1.05 + player.contractYearsLeft * 0.08) * loyalBonus * rng.range(0.95, 1.15)).roundToLong()
        } else 0L
        val buyerMax = if (kind == NegotiationKind.TRANSFER) {
            min(club.transferBudget, (value * need * rng.range(0.9, 1.3) * if (agency.isDeadlineDay) 1.2 else 1.0).roundToLong())
        } else 0L
        // El comprador abre con una oferta de traspaso por debajo de lo que pide el vendedor
        val buyerOpening = if (kind == NegotiationKind.TRANSFER) min(buyerMax, (sellerAsk * rng.range(0.45, 0.7)).roundToLong()) else 0L
        val agent = agency.agent
        val distrust = if (club.prestige > 70) agent.background.traditionalClubDistrust else 0
        val patience = (60 + club.agentRelation / 4 + agency.reputation / 5 + agency.lawyers * 5 + (agent.negotiation - 5) * 2 - distrust)
            .coerceIn(25, 100)

        val intro = buildList {
            add(ChatMessage(Sender.SYSTEM, "${kind.display}: ${player.fullName} ↔ ${club.name} · Director ${club.directorStyle.display.lowercase()}"))
            add(ChatMessage(Sender.DIRECTOR, greeting(kind, player, club, need), if (need > 1.1) Tone.POSITIVE else Tone.NEUTRAL))
            add(ChatMessage(Sender.DIRECTOR, "Nuestra propuesta inicial: ${describe(opening)}"))
            if (kind == NegotiationKind.TRANSFER && sellingClub != null) {
                add(
                    ChatMessage(
                        Sender.SYSTEM,
                        "${sellingClub.name} pide ${money(sellerAsk)} por la salida; ${club.name} ofrece ${money(buyerOpening)}. " +
                            "Desbloquea la salida (futura venta, renuncia de primas, cesión o transfer request) o pide al comprador que suba.",
                        Tone.TENSE,
                    )
                )
            }
            if (preContract) add(ChatMessage(Sender.SYSTEM, "Precontrato: se incorporará cuando termine su contrato actual. Sin traspaso.", Tone.NEUTRAL))
            if (player.environment == Environment.TOXIC) add(ChatMessage(Sender.SYSTEM, "El entorno del jugador ya ha llamado al club por su cuenta. Eso complica las cosas.", Tone.TENSE))
            if (club.agentRelation < -30) add(ChatMessage(Sender.DIRECTOR, "Le seré sincero: no nos fiamos de usted.", Tone.HOSTILE))
        }

        val toxicPatience = if (player.environment == Environment.TOXIC) -10 else if (player.environment == Environment.PROFESSIONAL) 5 else 0
        return NegotiationState(
            id = id, kind = kind, playerId = player.id, clubId = club.id, sellingClubId = sellingClub?.id,
            limits = limits, clubOffer = opening, lastDemand = null, patience = (patience + toxicPatience).coerceIn(20, 100), round = 0,
            status = if (club.vetoesAgent) NegotiationStatus.BROKEN_OFF else NegotiationStatus.OPEN,
            messages = if (club.vetoesAgent) intro + ChatMessage(Sender.DIRECTOR, "Este club tiene vetada su agencia. No hay nada que hablar.", Tone.HOSTILE) else intro,
            sellerAsk = sellerAsk, buyerMaxFee = buyerMax, need = need, directorStyle = club.directorStyle,
            buyerFeeOffer = buyerOpening, preContract = preContract,
        )
    }

    fun clubNeed(player: Player, club: Club): Double {
        val diff = player.ca - club.squadQuality
        val form = (player.form - 60) / 200.0
        return (1.0 + diff / 60.0 + form).coerceIn(0.6, 1.4)
    }

    fun computeLimits(player: Player, club: Club, kind: NegotiationKind, agency: Agency, need: Double): ClubLimits {
        val fair = Valuation.fairSalary(player.ca, club.tier).toDouble()
        val agent = agency.agent
        val relation = 1.0 + club.agentRelation / 400.0
        val reputation = 1.0 + agency.reputation / 400.0
        val brand = 1.0 + (player.charisma - 50) / 300.0
        val deadline = if (agency.isDeadlineDay) 1.15 else 1.0
        val skill = 1.0 + (agent.negotiation - 5) / 100.0
        val env = 1.0 + player.environment.negotiation * 0.03
        var maxSalary = fair * need * relation * reputation * brand * deadline * skill * env * rng.range(0.95, 1.2)
        if (kind == NegotiationKind.RENEWAL) maxSalary = max(maxSalary, player.salary * 1.08)
        maxSalary = min(maxSalary, club.wageBudget * 0.35)
        maxSalary = max(maxSalary, player.salary * 0.9)

        val (minY, maxY) = when {
            player.age <= 23 -> 3 to 5
            player.age <= 29 -> 2 to 5
            player.age <= 32 -> 1 to 3
            else -> 1 to 2
        }
        val value = player.marketValue.toDouble()
        val clauseMult = when (club.tier) { 1 -> 3.0; 2 -> 2.2; 3 -> 1.8; else -> 1.5 } * (1.0 - agent.background.legal * 0.5)
        val maxHidden = if (club.prestige < 55) maxSalary * rng.range(0.0, 0.12) else 0.0
        // Libre: sin traspaso, el club puede pagar una prima de fichaje mucho mayor (efecto Bosman)
        val bonusMult = if (kind == NegotiationKind.FREE_AGENT) 1.2 else 0.3
        return ClubLimits(
            maxSalary = maxSalary.roundToLong(),
            minYears = minY, maxYears = maxY,
            maxSigningBonus = (maxSalary * bonusMult * need).roundToLong(),
            maxPerformanceBonus = (maxSalary * 0.25).roundToLong(),
            minReleaseClause = (value * clauseMult / need).roundToLong().coerceAtLeast(100_000),
            maxSellOnPct = if (player.age <= 21) 15 else if (player.age <= 25) 8 else 3,
            maxAgentFeePct = (6 + agency.reputation / 25).coerceAtMost(10),
            maxHiddenCommission = maxHidden.roundToLong(),
        )
    }

    private fun openingOffer(player: Player, kind: NegotiationKind, l: ClubLimits): Terms {
        val salary = when (kind) {
            NegotiationKind.RENEWAL -> max(player.salary + player.salary / 50, (l.maxSalary * 0.7).roundToLong())
            else -> (l.maxSalary * rng.range(0.6, 0.75)).roundToLong()
        }.coerceAtMost(l.maxSalary)
        return Terms(
            salary = salary,
            years = (l.minYears + l.maxYears + 1) / 2,
            signingBonus = (l.maxSigningBonus * 0.3).roundToLong(),
            performanceBonus = (l.maxPerformanceBonus * 0.4).roundToLong(),
            bonusProbability = 50,
            releaseClause = (l.minReleaseClause * 1.6).roundToLong(),
            sellOnPct = 0,
            // Comisión de partida razonable (5% mínimo): aceptar la oferta tal cual no debe arruinar al novato
            agentFeePct = (l.maxAgentFeePct - 2).coerceAtLeast(5).coerceAtMost(l.maxAgentFeePct),
            hiddenCommission = 0,
        )
    }

    // ================================================================= evaluación

    /** Coste total del paquete para el club (euros equivalentes). Las primas cuentan por su valor esperado. */
    fun packageCost(t: Terms, valueRef: Long): Double {
        val salaryTotal = t.salary.toDouble() * t.years
        return salaryTotal +
            t.signingBonus +
            t.performanceBonus * t.years * (t.bonusProbability / 100.0) +
            salaryTotal * t.agentFeePct / 100.0 +
            t.hiddenCommission * 1.3 +
            valueRef * t.sellOnPct / 100.0 * 0.5
    }

    /** Coste máximo que el club asumiría para esos años. */
    fun budgetFor(l: ClubLimits, years: Int, valueRef: Long): Double = packageCost(
        Terms(
            salary = l.maxSalary, years = years, signingBonus = l.maxSigningBonus,
            performanceBonus = l.maxPerformanceBonus, bonusProbability = 50, releaseClause = l.minReleaseClause,
            sellOnPct = l.maxSellOnPct / 2, agentFeePct = l.maxAgentFeePct, hiddenCommission = l.maxHiddenCommission / 2,
        ), valueRef,
    )

    fun hardViolations(t: Terms, l: ClubLimits): List<String> = buildList {
        if (t.years < l.minYears) add("quiere al menos ${l.minYears} años")
        if (t.years > l.maxYears) add("no firma más de ${l.maxYears} años")
        if (t.salary > l.maxSalary * 1.1) add("el salario se sale de nuestra escala")
        if (t.releaseClause < l.minReleaseClause * 0.6) add("esa cláusula es una invitación a que nos lo roben")
        if (t.sellOnPct > l.maxSellOnPct) add("el % de futura venta es inasumible")
        if (t.agentFeePct > l.maxAgentFeePct) add("su comisión es excesiva")
        if (t.hiddenCommission > l.maxHiddenCommission) {
            add(if (l.maxHiddenCommission == 0L) "este club no hace pagos por fuera" else "lo que pide por fuera es demasiado")
        }
    }

    fun greedRatio(state: NegotiationState, t: Terms, valueRef: Long): Double {
        val clausePenalty = if (t.releaseClause < state.limits.minReleaseClause)
            (state.limits.minReleaseClause - t.releaseClause).toDouble() / state.limits.minReleaseClause * 0.15 else 0.0
        return packageCost(t, valueRef) / budgetFor(state.limits, t.years, valueRef) + clausePenalty
    }

    /** Apalancamiento 0..100 del agente en esta mesa. */
    fun leverage(state: NegotiationState, ctx: NegotiationContext): Int {
        val p = ctx.player
        val contract = if (state.kind == NegotiationKind.RENEWAL) (2 - p.contractYearsLeft).coerceAtLeast(0) * 12 else 0
        val free = if (state.kind == NegotiationKind.FREE_AGENT) 8 else 0
        val raw = 30 + (state.need - 1.0) * 60 + contract + free + (p.form - 50) / 5 + ctx.agency.reputation / 5 + state.leverageBonus -
            (if (state.bluffCaught) 15 else 0) - (if (p.frozen) 20 else 0)
        return raw.roundToInt().coerceIn(0, 100)
    }

    // ================================================================= turnos

    fun apply(state0: NegotiationState, move: AgentMove, ctx: NegotiationContext): NegotiationState {
        if (!state0.isLive) return state0
        var state = applyPanic(state0, ctx)

        if (state.status == NegotiationStatus.PLAYER_DECISION) {
            return when (move) {
                is AgentMove.Persuade -> persuade(state, move.argument, ctx)
                AgentMove.WalkAway -> state.copy(
                    status = NegotiationStatus.WALKED_AWAY,
                    messages = state.messages + ChatMessage(Sender.AGENT, "Lo dejamos aquí. El jugador no está convencido.") +
                        ChatMessage(Sender.DIRECTOR, "Una pena. Iremos a por nuestro plan B.", Tone.TENSE),
                    clubRelationDelta = state.clubRelationDelta - 6,
                )
                else -> state.copy(messages = state.messages + ChatMessage(Sender.SYSTEM, "Primero tienes que convencer a tu cliente.", Tone.TENSE))
            }
        }

        when (move) {
            is AgentMove.SellOn, AgentMove.WaiveBonus, AgentMove.RequestLoan, AgentMove.ForceExit -> return sellerMove(state, move, ctx)
            AgentMove.Sign -> return signMove(state, ctx)
            else -> Unit
        }

        // Oferta relámpago: cualquier cosa que no sea aceptar hace que el club se retire
        if (state.flashOffer && move !is AgentMove.AcceptOffer) {
            val s = state.copy(
                status = NegotiationStatus.BROKEN_OFF, flashOffer = false,
                messages = state.messages + ChatMessage(Sender.DIRECTOR, "Le dije que era ahora o nunca. Hemos cerrado a nuestro plan B.", Tone.HOSTILE),
                clubRelationDelta = state.clubRelationDelta - 4,
            )
            return s
        }

        state = when (move) {
            is AgentMove.Demand -> demand(state, move.terms.clamp(), ctx)
            AgentMove.AcceptOffer -> acceptOffer(state.copy(flashOffer = false), ctx)
            AgentMove.WalkAway -> state.copy(
                status = NegotiationStatus.WALKED_AWAY,
                messages = state.messages + ChatMessage(Sender.AGENT, "Gracias por su tiempo. Escucharemos otras opciones.") +
                    ChatMessage(Sender.DIRECTOR, "Usted sabrá. La puerta no estará abierta siempre.", Tone.TENSE),
                clubRelationDelta = state.clubRelationDelta - 3,
            )
            is AgentMove.Tactic -> tactic(state, move.tactic, ctx)
            AgentMove.AskBuyerRaise -> askBuyerRaise(state, ctx)
            AgentMove.SalaryForFee -> salaryForFee(state, ctx)
            is AgentMove.SetRole -> setRole(state, move.role, ctx)
            else -> state
        }
        return state
    }

    /** Deadline Day a partir de las 18:00: los clubes con urgencias suben 20–40%, pero los nervios aceleran la tensión. */
    private fun applyPanic(s: NegotiationState, ctx: NegotiationContext): NegotiationState {
        val a = ctx.agency
        if (!a.isDeadlineDay || a.hour < 18 || s.panicApplied || !s.isOpen || s.need < 0.95) return s
        val f = rng.range(1.2, 1.4)
        return s.copy(
            panicApplied = true, limits = s.limits.scaled(f), buyerMaxFee = (s.buyerMaxFee * f).roundToLong(),
            buyerFeeOffer = min((s.buyerFeeOffer * f).roundToLong(), (s.buyerMaxFee * f).roundToLong()),
            patience = (s.patience - 5).coerceAtLeast(5),
            messages = s.messages + ChatMessage(Sender.SYSTEM, "Pánico de última hora: ${ctx.club.name} está dispuesto a pagar mucho más (+${((f - 1) * 100).roundToInt()}%).", Tone.TENSE),
        )
    }

    private fun acceptOffer(state: NegotiationState, ctx: NegotiationContext): NegotiationState {
        val s = state.copy(
            messages = state.messages + ChatMessage(Sender.AGENT, "Tenemos un acuerdo.") +
                ChatMessage(Sender.DIRECTOR, "Perfecto. Preparamos los papeles.", Tone.POSITIVE),
            clubRelationDelta = state.clubRelationDelta + 4,
            favorsDirectorDelta = state.favorsDirectorDelta + if (state.clubOffer.agentFeePct <= 4) 1 else 0,
            moralityDelta = state.moralityDelta + moralityOf(state.clubOffer),
        )
        return buyerSaidYes(s, state.clubOffer, ctx)
    }

    private fun demand(state: NegotiationState, t: Terms, ctx: NegotiationContext): NegotiationState {
        val valueRef = ctx.player.marketValue
        val ratio = greedRatio(state, t, valueRef)
        val hard = hardViolations(t, state.limits)
        val agentMsg = ChatMessage(Sender.AGENT, "Nuestra propuesta: ${describe(t)}")
        val round = state.round + 1

        if (ratio <= 1.0 && hard.isEmpty()) {
            val s = state.copy(
                round = round, lastDemand = t, clubOffer = t,
                messages = state.messages + agentMsg + ChatMessage(Sender.DIRECTOR, acceptLine(ratio), Tone.POSITIVE),
                clubRelationDelta = state.clubRelationDelta + if (ratio < 0.8) 6 else 2,
                reputationDelta = state.reputationDelta + if (ratio > 0.95) 1 else 0,
                favorsDirectorDelta = state.favorsDirectorDelta + if (t.agentFeePct <= 4) 1 else 0,
                moralityDelta = state.moralityDelta + moralityOf(t),
            )
            return buyerSaidYes(s, t, ctx)
        }

        val lev = leverage(state, ctx)
        val greed = (ratio - 1.0).coerceAtLeast(0.0)
        var loss = 6.0 + greed * 45.0 + hard.size * 6.0 + round * 1.5
        loss *= state.directorStyle.patienceLoss
        loss *= (1.3 - lev / 100.0).coerceIn(0.5, 1.3)
        loss *= (1.0 - ctx.agency.lawyers * 0.08).coerceAtLeast(0.6)
        if (ctx.agency.isDeadlineDay) loss *= if (ctx.agency.hour >= 18) 0.9 else 0.75
        if (state.bluffCaught) loss *= 1.2
        val patience = (state.patience - loss.roundToInt()).coerceAtLeast(0)

        if (patience <= 0) {
            return state.copy(
                round = round, lastDemand = t, patience = 0, status = NegotiationStatus.BROKEN_OFF,
                messages = state.messages + agentMsg + ChatMessage(Sender.DIRECTOR, "Se acabó. Nos está faltando al respeto. Damos por rotas las negociaciones.", Tone.HOSTILE),
                clubRelationDelta = state.clubRelationDelta - 12,
                reputationDelta = state.reputationDelta - 1,
                moralityDelta = state.moralityDelta - 2,
            )
        }

        val counter = counterOffer(state, t, round, ctx, lev)
        val reply = buildString {
            append(
                when {
                    greed > 0.6 -> "Eso está completamente fuera de mercado. "
                    greed > 0.25 -> "Nos pide demasiado. "
                    greed > 0.0 -> "Nos estamos acercando. "
                    else -> "El paquete encaja, pero hay detalles. "
                }
            )
            if (hard.isNotEmpty()) append("Además, ${hard.joinToString("; ")}. ")
            if (!state.sellerOk) append("Y el traspaso con su club sigue sin cerrarse. ")
            append("Contraoferta: ${describe(counter)}")
        }
        val tone = when {
            patience < 25 -> Tone.HOSTILE
            patience < 50 || greed > 0.4 -> Tone.TENSE
            else -> Tone.NEUTRAL
        }
        val s = state.copy(
            round = round, lastDemand = t, clubOffer = counter, patience = patience, buyerAgreed = false,
            messages = state.messages + agentMsg + ChatMessage(Sender.DIRECTOR, reply, tone),
        )
        return clubAiTurn(s, greed, ctx)
    }

    /** El club se acerca a la demanda sin superar nunca sus límites. */
    fun counterOffer(state: NegotiationState, t: Terms, round: Int, ctx: NegotiationContext, leverage: Int = 30): Terms {
        val l = state.limits
        val o = state.clubOffer
        var c = (0.3 + round * 0.07).coerceAtMost(0.75) * state.directorStyle.concession + leverage / 400.0
        if (ctx.agency.isDeadlineDay) c += 0.15
        c = c.coerceIn(0.1, 0.95)
        fun toward(from: Long, to: Long, cap: Long): Long = min(cap, from + ((to - from) * c).roundToLong()).coerceAtLeast(min(from, cap))
        return Terms(
            salary = toward(o.salary, t.salary, l.maxSalary),
            years = t.years.coerceIn(l.minYears, l.maxYears),
            signingBonus = toward(o.signingBonus, t.signingBonus, l.maxSigningBonus),
            performanceBonus = toward(o.performanceBonus, t.performanceBonus, l.maxPerformanceBonus),
            bonusProbability = (o.bonusProbability + ((t.bonusProbability - o.bonusProbability) * c).roundToInt()).coerceIn(1, 95),
            releaseClause = max(l.minReleaseClause, o.releaseClause - ((o.releaseClause - t.releaseClause).coerceAtLeast(0) * c).roundToLong()),
            sellOnPct = min(l.maxSellOnPct, o.sellOnPct + ((t.sellOnPct - o.sellOnPct).coerceAtLeast(0) * c).roundToInt()),
            agentFeePct = min(l.maxAgentFeePct, o.agentFeePct + ((t.agentFeePct - o.agentFeePct).coerceAtLeast(0) * c).roundToInt()),
            hiddenCommission = toward(o.hiddenCommission, t.hiddenCommission, l.maxHiddenCommission),
        )
    }

    // ================================================================= IA del director deportivo

    private fun clubAiTurn(s: NegotiationState, greed: Double, ctx: NegotiationContext): NegotiationState {
        if (!s.isOpen) return s
        val style = s.directorStyle
        val chance = style.aggression * (if (greed > 0.2) 1.5 else 1.0) * (if (s.round >= 2) 1.2 else 0.6)
        if (rng.nextDouble() > chance) return s
        val p = ctx.player
        val options = buildList {
            if (s.kind == NegotiationKind.RENEWAL && p.contractYearsLeft <= 1 && s.round >= 2) add(ClubTactic.BENCH_THREAT)
            if (greed > 0.35 || s.tacticsUsed.size >= 2) add(ClubTactic.SMEAR_CAMPAIGN)
            if (s.round >= 2 && s.patience < 60) add(ClubTactic.FLASH_OFFER)
            add(ClubTactic.TRAP_BONUS)
        }.filter { it !in s.clubTacticsUsed }
        if (options.isEmpty()) return s
        val tactic = options[rng.nextInt(options.size)]
        val used = s.clubTacticsUsed + tactic
        return when (tactic) {
            ClubTactic.BENCH_THREAT -> s.copy(
                clubTacticsUsed = used, benchThreat = true,
                messages = s.messages + ChatMessage(
                    Sender.DIRECTOR,
                    "Se lo digo claro: si ${p.firstName} no renueva, no vuelve a jugar un minuto. Se pasará el año en la grada.",
                    Tone.HOSTILE,
                ),
            )
            ClubTactic.SMEAR_CAMPAIGN -> s.copy(
                clubTacticsUsed = used,
                reputationDelta = s.reputationDelta - 2, playerCharismaDelta = s.playerCharismaDelta - 4,
                satisfactionDelta = s.satisfactionDelta - 3,
                messages = s.messages + ChatMessage(
                    Sender.PRESS,
                    "Fuentes del club: \"${p.lastName} y su agente son unos peseteros; solo piensan en el dinero\".",
                    Tone.HOSTILE,
                ),
            )
            ClubTactic.FLASH_OFFER -> {
                val l = s.limits
                val sweet = s.clubOffer.copy(
                    salary = max(s.clubOffer.salary, (l.maxSalary * 0.92).roundToLong()),
                    signingBonus = max(s.clubOffer.signingBonus, (l.maxSigningBonus * 0.6).roundToLong()),
                )
                s.copy(
                    clubTacticsUsed = used, flashOffer = true, clubOffer = sweet,
                    messages = s.messages + ChatMessage(
                        Sender.DIRECTOR,
                        "Última oferta, y caduca en este turno: ${describe(sweet)}. Tómelo o déjelo: tenemos un plan B esperando.",
                        Tone.TENSE,
                    ),
                )
            }
            ClubTactic.TRAP_BONUS -> {
                val o = s.clubOffer
                val cut = (o.salary * 0.1).roundToLong()
                val trap = o.copy(
                    salary = o.salary - cut,
                    performanceBonus = min(s.limits.maxPerformanceBonus * 4, o.performanceBonus + cut * 4),
                    bonusProbability = rng.nextInt(4, 15),
                )
                val seesTrap = ctx.agency.lawyers > 0 || ctx.agency.agent.negotiation >= 10 || ctx.agency.agent.background == Background.LAWYER
                s.copy(
                    clubTacticsUsed = used, clubOffer = trap,
                    messages = s.messages + ChatMessage(
                        Sender.DIRECTOR,
                        "Hemos reestructurado: menos fijo pero primas muy generosas (${money(trap.performanceBonus)}/año) por objetivos. ¡Puede ganar más que nadie!",
                        Tone.NEUTRAL,
                    ) + if (seesTrap) listOf(
                        ChatMessage(Sender.SYSTEM, "⚠ Tu abogado avisa: variables trampa. Probabilidad real de cobrarlas: ${trap.bonusProbability}%.", Tone.TENSE)
                    ) else emptyList(),
                )
            }
        }
    }

    // ================================================================= el club dice sí → decide el jugador → firma

    /** El comprador acepta los términos personales. La firma la decide el agente con "Firmar" cuando los 3 frentes están en verde. */
    private fun buyerSaidYes(s: NegotiationState, t: Terms, ctx: NegotiationContext): NegotiationState {
        val next = s.copy(clubOffer = t, buyerAgreed = true)
        val pct = playerOfferPct(next, ctx)
        val line = when {
            !next.sellerOk -> "Acuerdo con ${ctx.club.name}. Falta cerrar la salida con su club actual."
            s.kind != NegotiationKind.RENEWAL && pct < 75 -> "Clubes de acuerdo. ${ctx.player.firstName} aún duda (${pct}%): mejora la oferta, garantízale un rol o convéncele al firmar."
            else -> "Todo en verde: puedes firmar el contrato."
        }
        return next.copy(messages = next.messages + ChatMessage(Sender.SYSTEM, line, if (next.sellerOk) Tone.POSITIVE else Tone.NEUTRAL))
    }

    /** Satisfacción del jugador con la oferta sobre la mesa, 0..100 (75 = firma sin dudar). */
    fun playerOfferPct(s: NegotiationState, ctx: NegotiationContext): Int {
        val p = ctx.player
        if (s.kind == NegotiationKind.RENEWAL) {
            val base = PlayerDecision.appeal(p, ctx.club, s.clubOffer, ctx.club) + s.role.playerAppeal
            return ((base * 100) + 30).roundToInt().coerceIn(0, 100)
        }
        var appeal = PlayerDecision.appeal(p, ctx.club, s.clubOffer, ctx.currentClub) + s.role.playerAppeal
        if (s.bonusWaived) appeal -= 0.03
        if (s.loanDeal) appeal += if (p.age <= 21) 0.05 else -0.05
        return ((appeal * 100) + 25).roundToInt().coerceIn(0, 100)
    }

    /** Frente 3: firmar. Con ≥75% firma; si no, toca convencerle. */
    private fun signMove(s: NegotiationState, ctx: NegotiationContext): NegotiationState {
        if (!s.isOpen) return s
        if (!s.readyToSign) return s.copy(
            messages = s.messages + ChatMessage(Sender.SYSTEM, if (!s.sellerOk) "Falta el acuerdo con el club vendedor." else "El comprador aún no ha aceptado los términos.", Tone.TENSE),
        )
        val pct = playerOfferPct(s, ctx)
        if (s.kind == NegotiationKind.RENEWAL || pct >= 75) return sign(s.copy(satisfactionDelta = s.satisfactionDelta + 4), ctx)
        val doubt = when {
            ctx.player.personality == Personality.HOMEBODY && ctx.club.country != ctx.player.country -> "¿Irme de mi país? No sé si mi familia lo aguantaría…"
            ctx.player.personality == Personality.AMBITIOUS -> "¿Ese club? Yo quiero dar un salto, no un paso lateral."
            ctx.player.personality == Personality.MERCENARY -> "¿Eso es todo lo que pagan? Esperaba mucho más."
            ctx.player.personality == Personality.ANXIOUS -> "Me da miedo la presión de ese vestuario…"
            ctx.player.personality == Personality.LOYAL -> "Este es mi club de toda la vida. No me veo con otra camiseta."
            else -> "No lo veo claro. ¿De verdad es lo mejor para mí?"
        }
        return s.copy(
            status = NegotiationStatus.PLAYER_DECISION,
            messages = s.messages + ChatMessage(Sender.PLAYER, "$doubt ($pct%)", Tone.TENSE) +
                ChatMessage(Sender.SYSTEM, "Convence a ${ctx.player.firstName} con un argumento.", Tone.NEUTRAL),
        )
    }

    fun persuasionChance(s: NegotiationState, arg: PlayerArgument, ctx: NegotiationContext): Double {
        if (arg in s.argumentsUsed) return 0.0
        val appeal = (playerOfferPct(s, ctx) - 25) / 100.0
        return PlayerDecision.chanceFrom(appeal, arg, ctx.player, ctx.club, ctx.currentClub, ctx.agency.agent)
    }

    private fun persuade(s: NegotiationState, arg: PlayerArgument, ctx: NegotiationContext): NegotiationState {
        val appeal = (playerOfferPct(s, ctx) - 25) / 100.0
        val chance = persuasionChance(s, arg, ctx)
        val pitch = ChatMessage(Sender.AGENT, arg.pitch)
        return if (rng.nextDouble() < chance) {
            sign(
                s.copy(
                    argumentsUsed = s.argumentsUsed + arg,
                    messages = s.messages + pitch + ChatMessage(Sender.PLAYER, "Vale… confío en ti. Firmo.", Tone.POSITIVE),
                    satisfactionDelta = s.satisfactionDelta + PlayerDecision.satisfactionAfter(arg, appeal),
                    moralityDelta = s.moralityDelta + if (arg == PlayerArgument.MONEY && appeal < 0.4) -3 else 0,
                ),
                ctx,
            )
        } else {
            // No rompe la operación: vuelve a la mesa para mejorar la oferta o probar otro argumento
            s.copy(
                status = NegotiationStatus.OPEN, argumentsUsed = s.argumentsUsed + arg,
                messages = s.messages + pitch + ChatMessage(Sender.PLAYER, "No me convence. Así no firmo.", Tone.HOSTILE) +
                    ChatMessage(Sender.SYSTEM, "Mejora la oferta (salario, rol, prima) o vuelve a intentarlo con otro argumento.", Tone.NEUTRAL),
                satisfactionDelta = s.satisfactionDelta - 4,
            )
        }
    }

    // ================================================================= frente 1: club vendedor

    /** ¿Aceptaría el club vendedor una cesión de un año? Juveniles, divisiones bajas o suplentes. */
    fun loanAcceptable(s: NegotiationState, ctx: NegotiationContext): Boolean {
        val seller = ctx.currentClub ?: return false
        val p = ctx.player
        return s.kind == NegotiationKind.TRANSFER && (p.age <= 21 || p.ca < seller.squadQuality - 3)
    }

    fun sellerMoveAvailable(s: NegotiationState, move: AgentMove, ctx: NegotiationContext): Boolean {
        if (!s.isOpen || s.kind != NegotiationKind.TRANSFER || s.loanDeal || s.sellerPatience <= 0) return false
        return when (move) {
            is AgentMove.SellOn -> move.pct > s.sellOnOffered
            AgentMove.WaiveBonus -> !s.bonusWaived
            AgentMove.RequestLoan -> true
            AgentMove.ForceExit -> !s.transferRequested
            else -> false
        }
    }

    private fun sellerMove(s: NegotiationState, move: AgentMove, ctx: NegotiationContext): NegotiationState {
        val seller = ctx.currentClub?.name ?: "El club vendedor"
        if (!sellerMoveAvailable(s, move, ctx)) return s.copy(
            messages = s.messages + ChatMessage(Sender.SYSTEM, if (s.sellerPatience <= 0) "$seller no quiere oír más propuestas." else "Esa opción ya no está disponible.", Tone.TENSE),
        )
        val p = ctx.player
        val next = when (move) {
            is AgentMove.SellOn -> s.copy(
                sellOnOffered = move.pct, sellerPatience = (s.sellerPatience - 6).coerceAtLeast(0),
                patience = (s.patience - 2).coerceAtLeast(1),
                messages = s.messages + ChatMessage(Sender.AGENT, "Le cedemos un ${move.pct}% de una futura venta a $seller.") +
                    ChatMessage(Sender.SYSTEM, "$seller rebaja su precio a ${money(s.copy(sellOnOffered = move.pct).effectiveAsk)}.", Tone.POSITIVE),
            )
            AgentMove.WaiveBonus -> if (p.agentSatisfaction > 65) s.copy(
                bonusWaived = true, sellerPatience = (s.sellerPatience - 4).coerceAtLeast(0),
                satisfactionDelta = s.satisfactionDelta - 4, playerMoraleDelta = s.playerMoraleDelta - 2,
                messages = s.messages + ChatMessage(Sender.PLAYER, "Si eso me abre la puerta, renuncio a las primas pendientes.", Tone.NEUTRAL) +
                    ChatMessage(Sender.SYSTEM, "$seller rebaja su precio a ${money(s.copy(bonusWaived = true).effectiveAsk)}.", Tone.POSITIVE),
            ) else s.copy(
                messages = s.messages + ChatMessage(Sender.PLAYER, "¿Renunciar a mis primas? No confío tanto en ti todavía (satisfacción ${p.agentSatisfaction}/65).", Tone.TENSE),
            )
            AgentMove.RequestLoan -> if (loanAcceptable(s, ctx)) s.copy(
                loanDeal = true, loanBuyOption = (s.sellerAsk * 1.15).roundToLong(), sellerPatience = (s.sellerPatience - 5).coerceAtLeast(0),
                messages = s.messages + ChatMessage(Sender.AGENT, "Proponemos una cesión de un año con opción de compra.") +
                    ChatMessage(Sender.SYSTEM, "$seller acepta la cesión: 0 € hoy, opción de compra de ${money((s.sellerAsk * 1.15).roundToLong())}.", Tone.POSITIVE),
            ) else s.copy(
                sellerPatience = (s.sellerPatience - 10).coerceAtLeast(0),
                messages = s.messages + ChatMessage(Sender.SYSTEM, "$seller rechaza la cesión: lo considera pieza importante. Prueba con futura venta o rebajas.", Tone.TENSE),
            )
            AgentMove.ForceExit -> s.copy(
                transferRequested = true, sellerPatience = (s.sellerPatience - 30).coerceAtLeast(0),
                sellerRelationDelta = s.sellerRelationDelta - 20, reputationDelta = s.reputationDelta - 1,
                playerCoachDelta = s.playerCoachDelta - 25, moralityDelta = s.moralityDelta - 4, playerMoraleDelta = s.playerMoraleDelta - 3,
                messages = s.messages + ChatMessage(Sender.PLAYER, "He pedido el transfer. Quiero salir.", Tone.TENSE) +
                    ChatMessage(Sender.PRESS, "${p.fullName} pide públicamente salir de $seller.", Tone.HOSTILE) +
                    ChatMessage(Sender.SYSTEM, "$seller, molesto, baja el precio a ${money(s.copy(transferRequested = true).effectiveAsk)}.", Tone.NEUTRAL),
            )
            else -> s
        }
        return next.announceClubsAgreed(s, ctx)
    }

    private fun NegotiationState.announceClubsAgreed(before: NegotiationState, ctx: NegotiationContext): NegotiationState =
        if (!before.sellerOk && sellerOk && kind == NegotiationKind.TRANSFER) copy(
            messages = messages + ChatMessage(
                Sender.SYSTEM,
                if (loanDeal) "✅ Salida desbloqueada por cesión." else "✅ Clubes de acuerdo: traspaso de ${money(effectiveAsk)}.",
                Tone.POSITIVE,
            ),
        ) else this

    // ================================================================= frente 2: club comprador

    private fun askBuyerRaise(s: NegotiationState, ctx: NegotiationContext): NegotiationState {
        if (s.kind != NegotiationKind.TRANSFER || s.loanDeal) return s
        val ask = ChatMessage(Sender.AGENT, "Su oferta de traspaso no llega. Necesito que haga un esfuerzo.")
        if (s.buyerFeeOffer >= s.buyerMaxFee) {
            return s.copy(
                patience = (s.patience - 6).coerceAtLeast(0),
                messages = s.messages + ask + ChatMessage(Sender.DIRECTOR, "No podemos subir más. Si quiere, rebaje el sueldo del chico y liberamos dinero para el traspaso.", Tone.TENSE),
            ).breakIfExhausted()
        }
        val lev = leverage(s, ctx)
        val step = max(1_000L, ((s.buyerMaxFee - s.buyerFeeOffer) * (0.35 + lev / 250.0)).roundToLong())
        val offer = min(s.buyerMaxFee, s.buyerFeeOffer + step)
        val next = s.copy(
            buyerFeeOffer = offer, patience = (s.patience - 5 - s.round / 2).coerceAtLeast(1),
            messages = s.messages + ask + ChatMessage(Sender.DIRECTOR, "Está bien. Subimos a ${money(offer)} por el traspaso.", Tone.NEUTRAL),
        )
        return next.announceClubsAgreed(s, ctx)
    }

    /** Rebajar un 10% el sueldo pedido libera dinero del comprador para el traspaso. */
    fun salaryForFeeAvailable(s: NegotiationState, ctx: NegotiationContext): Boolean =
        s.isOpen && s.kind == NegotiationKind.TRANSFER && !s.loanDeal && !s.sellerOk &&
            (s.lastDemand ?: s.clubOffer).salary * 0.9 >= ctx.player.salary * 0.7

    private fun salaryForFee(s: NegotiationState, ctx: NegotiationContext): NegotiationState {
        if (!salaryForFeeAvailable(s, ctx)) return s.copy(messages = s.messages + ChatMessage(Sender.SYSTEM, "No hay margen para rebajar más el sueldo.", Tone.TENSE))
        val base = s.lastDemand ?: s.clubOffer
        val cut = (base.salary * 0.1).roundToLong()
        val freed = (cut * base.years * 0.8).roundToLong()
        val maxFee = s.buyerMaxFee + freed
        val next = s.copy(
            lastDemand = base.copy(salary = base.salary - cut),
            clubOffer = s.clubOffer.copy(salary = min(s.clubOffer.salary, base.salary - cut)),
            buyerMaxFee = maxFee, buyerFeeOffer = min(maxFee, s.buyerFeeOffer + freed),
            playerMoraleDelta = s.playerMoraleDelta - 2,
            messages = s.messages + ChatMessage(Sender.AGENT, "Rebajamos el sueldo a ${money(base.salary - cut)}/año si ese dinero va al traspaso.") +
                ChatMessage(Sender.DIRECTOR, "Así sí. Subimos el traspaso a ${money(min(maxFee, s.buyerFeeOffer + freed))}.", Tone.POSITIVE),
        )
        return next.announceClubsAgreed(s, ctx)
    }

    fun roleCredible(role: SquadRole, ctx: NegotiationContext) = ctx.player.ca >= ctx.club.squadQuality + role.caMargin

    private fun setRole(s: NegotiationState, role: SquadRole, ctx: NegotiationContext): NegotiationState {
        if (role == s.role) return s
        if (!roleCredible(role, ctx)) return s.copy(
            patience = (s.patience - 8).coerceAtLeast(0),
            messages = s.messages + ChatMessage(Sender.AGENT, "Queremos que se le garantice el rol de ${role.display.lowercase()}.") +
                ChatMessage(Sender.DIRECTOR, "Con su nivel actual no podemos prometer eso.", Tone.TENSE),
        ).breakIfExhausted()
        val fee = (1 + role.feeBoost) / (1 + s.role.feeBoost)
        val sal = (1 + role.feeBoost / 2) / (1 + s.role.feeBoost / 2)
        val l = s.limits.copy(
            maxSalary = (s.limits.maxSalary * sal).roundToLong(),
            maxAgentFeePct = (s.limits.maxAgentFeePct + role.agentFeeBonus - s.role.agentFeeBonus).coerceIn(3, 15),
        )
        return s.copy(
            role = role, limits = l, buyerMaxFee = (s.buyerMaxFee * fee).roundToLong(), buyerAgreed = false,
            patience = (s.patience - 3).coerceAtLeast(1),
            messages = s.messages + ChatMessage(Sender.AGENT, "Queremos el rol de ${role.display.lowercase()} por contrato.") +
                ChatMessage(Sender.DIRECTOR, if (role.ordinal > s.role.ordinal) "De acuerdo. Si va a ser importante, invertiremos más en él." else "Entendido, sin garantías de minutos.", Tone.POSITIVE),
        )
    }

    /** Firma: aquí entran el fax del Deadline Day y los cisnes negros (médico, Fair Play Financiero). */
    private fun sign(s: NegotiationState, ctx: NegotiationContext): NegotiationState {
        val a = ctx.agency
        if (s.kind != NegotiationKind.RENEWAL) {
            if (a.isDeadlineDay && a.hour >= 23 && rng.nextDouble() < 0.15) {
                return s.copy(
                    status = NegotiationStatus.COLLAPSED, collapseReason = "FAX",
                    messages = s.messages + ChatMessage(Sender.SYSTEM, "23:59. El fax no llega a tiempo a la federación. La operación se cae.", Tone.HOSTILE),
                    playerMoraleDelta = s.playerMoraleDelta - 20, satisfactionDelta = s.satisfactionDelta - 10,
                )
            }
            val glass = ctx.player.trait == HiddenTrait.GLASS
            if (rng.nextDouble() < (if (glass) 0.12 else 0.02) + if (ctx.player.injuredWeeks > 0) 0.25 else 0.0) {
                return s.copy(
                    status = NegotiationStatus.COLLAPSED, collapseReason = "MEDICAL",
                    messages = s.messages + ChatMessage(Sender.SYSTEM, "Cisne negro: el reconocimiento médico detecta una lesión grave. ${ctx.club.name} se echa atrás.", Tone.HOSTILE),
                    playerMoraleDelta = s.playerMoraleDelta - 15,
                )
            }
            if (ctx.club.tier == 1 && s.agreedFee > ctx.club.transferBudget * 0.8 && rng.nextDouble() < 0.25) {
                return s.copy(
                    status = NegotiationStatus.COLLAPSED, collapseReason = "FFP",
                    messages = s.messages + ChatMessage(Sender.SYSTEM, "Cisne negro: la liga bloquea la inscripción por Fair Play Financiero.", Tone.HOSTILE),
                    playerMoraleDelta = s.playerMoraleDelta - 12,
                )
            }
        }
        return s.copy(
            status = NegotiationStatus.AGREED,
            playerMoraleDelta = s.playerMoraleDelta + playerSatisfaction(ctx.player, s.clubOffer),
        )
    }

    // ================================================================= tácticas del agente

    fun tacticAvailable(state: NegotiationState, tactic: PressureTactic, ctx: NegotiationContext): Boolean {
        if (!state.isOpen || tactic in state.tacticsUsed) return false
        val p = ctx.player
        val a = ctx.agency
        return when (tactic) {
            PressureTactic.LEAK_FAKE_INTEREST -> true
            PressureTactic.THREATEN_FREE_EXIT -> state.kind == NegotiationKind.RENEWAL && p.contractYearsLeft <= 1
            PressureTactic.FORCE_TRANSFER_REQUEST -> false // ahora es "Forzar salida" en el frente del club vendedor
            PressureTactic.PACKAGE_DEAL -> state.kind != NegotiationKind.RENEWAL && ctx.packageCandidate != null
            PressureTactic.STRATEGIC_CLAUSE -> true
            PressureTactic.DEADLINE_ULTIMATUM -> a.phase.isWindow && a.dayOrWeek >= 12
            PressureTactic.CALL_FAVOR -> a.favorsDirector > 0
            PressureTactic.VIP_BOX -> a.vipBox
        }
    }

    /** Probabilidad de éxito mostrada en la UI (cuando aplica). */
    fun tacticChance(state: NegotiationState, tactic: PressureTactic, ctx: NegotiationContext): Double? {
        val p = ctx.player
        val a = ctx.agency
        return when (tactic) {
            PressureTactic.LEAK_FAKE_INTEREST -> (0.25 + a.reputation / 200.0 + p.charisma / 250.0 + (a.agent.negotiation - 5) / 60.0 +
                (p.form - 50) / 200.0 - state.directorStyle.bluffDetection * 0.5 +
                (if (p.environment == Environment.TOXIC) -0.1 else 0.0) + (if (a.favorsPress > 0) 0.1 else 0.0)).coerceIn(0.05, 0.9)
            PressureTactic.THREATEN_FREE_EXIT -> (0.55 + leverage(state, ctx) / 200.0 - (if (state.directorStyle == DirectorStyle.HARDLINER) 0.2 else 0.0) -
                (if (p.personality == Personality.LOYAL) 0.3 else 0.0)).coerceIn(0.05, 0.95)
            PressureTactic.FORCE_TRANSFER_REQUEST -> rebellionWillingness(p)
            PressureTactic.PACKAGE_DEAL -> (0.3 + (state.need - 1.0) * 1.5 + ctx.club.agentRelation / 200.0).coerceIn(0.05, 0.9)
            PressureTactic.DEADLINE_ULTIMATUM -> if (state.need >= 1.05) 0.85 else if (a.isDeadlineDay) 0.6 else 0.3
            else -> null
        }
    }

    fun rebellionWillingness(p: Player): Double {
        val pers = when (p.personality) {
            Personality.MERCENARY, Personality.AMBITIOUS, Personality.VOLATILE, Personality.REBEL -> 0.3
            Personality.LOYAL, Personality.MODEL_PRO, Personality.SHY, Personality.ANXIOUS -> -0.4
            Personality.INFLUENCEABLE -> if (p.environment == Environment.TOXIC) 0.3 else 0.0
            else -> 0.0
        }
        val env = if (p.environment == Environment.TOXIC) 0.2 else if (p.environment == Environment.FAMILY) -0.1 else 0.0
        return (0.5 + (p.ambition - 10) / 20.0 - p.professionalism / 40.0 + pers + env + (p.agentSatisfaction - 50) / 200.0).coerceIn(0.05, 0.95)
    }

    private fun tactic(state: NegotiationState, tactic: PressureTactic, ctx: NegotiationContext): NegotiationState {
        if (!tacticAvailable(state, tactic, ctx)) {
            return state.copy(messages = state.messages + ChatMessage(Sender.SYSTEM, "No puedes usar \"${tactic.display}\" ahora.", Tone.TENSE))
        }
        val p = ctx.player
        val used = state.tacticsUsed + tactic
        val chance = tacticChance(state, tactic, ctx) ?: 1.0
        val ok = rng.nextDouble() < chance
        return when (tactic) {
            PressureTactic.LEAK_FAKE_INTEREST -> if (ok) state.copy(
                tacticsUsed = used, limits = state.limits.scaled(1.12), patience = (state.patience - 8).coerceAtLeast(1),
                buyerMaxFee = (state.buyerMaxFee * 1.1).roundToLong(), leverageBonus = state.leverageBonus + 15,
                favorsPressDelta = state.favorsPressDelta - if (ctx.agency.favorsPress > 0) 1 else 0,
                moralityDelta = state.moralityDelta - 3,
                messages = state.messages +
                    ChatMessage(Sender.PRESS, "ÚLTIMA HORA: un gigante europeo pregunta por ${p.fullName}.", Tone.POSITIVE) +
                    ChatMessage(Sender.DIRECTOR, "He visto la prensa. No queremos perderlo… podemos hacer un esfuerzo.", Tone.TENSE),
                clubRelationDelta = state.clubRelationDelta - 3,
            ) else state.copy(
                tacticsUsed = used, patience = (state.patience - 25).coerceAtLeast(0), bluffCaught = true,
                messages = state.messages +
                    ChatMessage(Sender.PRESS, "El supuesto club interesado desmiente cualquier contacto por ${p.fullName}.", Tone.HOSTILE) +
                    ChatMessage(Sender.DIRECTOR, "¿De verdad pensaba que íbamos a creernos eso? Me decepciona.", Tone.HOSTILE),
                clubRelationDelta = state.clubRelationDelta - 12, reputationDelta = state.reputationDelta - 2,
                moralityDelta = state.moralityDelta - 6,
            ).breakIfExhausted()

            PressureTactic.THREATEN_FREE_EXIT -> if (ok) state.copy(
                tacticsUsed = used, limits = state.limits.scaled(1.2), patience = (state.patience - 15).coerceAtLeast(1),
                leverageBonus = state.leverageBonus + 20, moralityDelta = state.moralityDelta - 5,
                messages = state.messages +
                    ChatMessage(Sender.AGENT, "Si no hay un esfuerzo real, ${p.firstName} se irá libre en junio y cobrará la prima de fichaje en otro sitio.", Tone.TENSE) +
                    ChatMessage(Sender.DIRECTOR, "Eso es un chantaje… pero no podemos perderlo a coste cero.", Tone.TENSE),
                clubRelationDelta = state.clubRelationDelta - 15,
                playerMoraleDelta = state.playerMoraleDelta - if (p.personality == Personality.LOYAL) 6 else 0,
            ) else state.copy(
                tacticsUsed = used, patience = (state.patience - 20).coerceAtLeast(0), benchThreat = true,
                clubTacticsUsed = state.clubTacticsUsed + ClubTactic.BENCH_THREAT,
                messages = state.messages +
                    ChatMessage(Sender.AGENT, "Si no hay un esfuerzo real, ${p.firstName} se irá libre en junio.", Tone.TENSE) +
                    ChatMessage(Sender.DIRECTOR, "¿Libre? Perfecto. Hasta junio se sentará en la grada. A ver cuánto vale entonces.", Tone.HOSTILE),
                clubRelationDelta = state.clubRelationDelta - 15, moralityDelta = state.moralityDelta - 5,
            ).breakIfExhausted()

            PressureTactic.FORCE_TRANSFER_REQUEST -> if (ok) {
                val f = rng.range(0.65, 0.8)
                state.copy(
                    tacticsUsed = used, sellerAsk = (state.sellerAsk * f).roundToLong(),
                    messages = state.messages +
                        ChatMessage(Sender.PLAYER, "He pedido el transfer. No volveré a entrenar hasta que me dejen salir.", Tone.TENSE) +
                        ChatMessage(Sender.PRESS, "${p.fullName} se declara en rebeldía y exige su salida.", Tone.HOSTILE) +
                        ChatMessage(Sender.SYSTEM, "El club vendedor rebaja su precio a ${money((state.sellerAsk * f).roundToLong())}.", Tone.NEUTRAL),
                    sellerRelationDelta = state.sellerRelationDelta - 25, playerCoachDelta = state.playerCoachDelta - 35,
                    reputationDelta = state.reputationDelta - 1, moralityDelta = state.moralityDelta - 8,
                    playerCharismaDelta = state.playerCharismaDelta + if (p.personality == Personality.REBEL) 3 else -5,
                    playerMoraleDelta = state.playerMoraleDelta - if (p.professionalism > 14) 8 else 0,
                )
            } else state.copy(
                tacticsUsed = used, satisfactionDelta = state.satisfactionDelta - 10,
                messages = state.messages + ChatMessage(Sender.PLAYER, "¿Que deje de entrenar? Ni hablar. Yo no hago esas cosas.", Tone.HOSTILE),
            )

            PressureTactic.PACKAGE_DEAL -> {
                val kid = ctx.packageCandidate!!
                if (ok) state.copy(
                    tacticsUsed = used, packagePlayerId = kid.id, limits = state.limits.scaled(1.08), leverageBonus = state.leverageBonus + 8,
                    messages = state.messages +
                        ChatMessage(Sender.AGENT, "Le cierro a ${p.lastName}, pero en el paquete va ${kid.fullName}, uno de mis juveniles.") +
                        ChatMessage(Sender.DIRECTOR, "Hecho. Si es la condición para tener a ${p.lastName}, el chaval viene también.", Tone.POSITIVE),
                ) else state.copy(
                    tacticsUsed = used, patience = (state.patience - 12).coerceAtLeast(0),
                    messages = state.messages +
                        ChatMessage(Sender.AGENT, "Le cierro a ${p.lastName}, pero en el paquete va ${kid.fullName}.") +
                        ChatMessage(Sender.DIRECTOR, "No somos una guardería. Hablemos solo de ${p.lastName}.", Tone.TENSE),
                ).breakIfExhausted()
            }

            PressureTactic.STRATEGIC_CLAUSE -> {
                val l = state.limits.copy(
                    maxSalary = (state.limits.maxSalary * 0.88).roundToLong(),
                    minReleaseClause = (state.limits.minReleaseClause * 0.45).roundToLong(),
                )
                val offer = state.clubOffer.copy(
                    salary = min(state.clubOffer.salary, l.maxSalary),
                    releaseClause = (l.minReleaseClause * 1.1).roundToLong(),
                )
                state.copy(
                    tacticsUsed = used, limits = l, clubOffer = offer, strategicClause = true,
                    patience = (state.patience + 5).coerceAtMost(100),
                    messages = state.messages +
                        ChatMessage(Sender.AGENT, "Rebajamos el fijo si la cláusula es asequible. Todos ganamos.") +
                        ChatMessage(Sender.DIRECTOR, "Interesante… Le ofrezco ${describe(offer)}", Tone.POSITIVE),
                )
            }

            PressureTactic.DEADLINE_ULTIMATUM -> if (ok) state.copy(
                tacticsUsed = used, limits = state.limits.scaled(1.08), patience = (state.patience - 20).coerceAtLeast(1),
                buyerMaxFee = (state.buyerMaxFee * 1.08).roundToLong(), leverageBonus = state.leverageBonus + 10,
                messages = state.messages +
                    ChatMessage(Sender.AGENT, "O cerramos hoy, o mañana firma con otro.", Tone.TENSE) +
                    ChatMessage(Sender.DIRECTOR, "Está bien, está bien. Déjeme hablar con el presidente. Subimos.", Tone.TENSE),
                clubRelationDelta = state.clubRelationDelta - 5,
            ) else state.copy(
                tacticsUsed = used, patience = (state.patience - 35).coerceAtLeast(0),
                messages = state.messages +
                    ChatMessage(Sender.AGENT, "O cerramos hoy, o mañana firma con otro.", Tone.TENSE) +
                    ChatMessage(Sender.DIRECTOR, "Pues que firme con otro. No nos dejamos presionar.", Tone.HOSTILE),
                clubRelationDelta = state.clubRelationDelta - 8,
            ).breakIfExhausted()

            PressureTactic.CALL_FAVOR -> state.copy(
                tacticsUsed = used, patience = (state.patience + 25).coerceAtMost(100), favorsDirectorDelta = state.favorsDirectorDelta - 1,
                clubRelationDelta = state.clubRelationDelta + 5,
                messages = state.messages +
                    ChatMessage(Sender.AGENT, "¿Te acuerdas de lo del verano pasado? Hoy te pido que me escuches.") +
                    ChatMessage(Sender.DIRECTOR, "Te debo una, es verdad. Vamos a hacerlo fácil.", Tone.POSITIVE),
            )

            PressureTactic.VIP_BOX -> state.copy(
                tacticsUsed = used, limits = state.limits.scaled(1.06), patience = (state.patience + 10).coerceAtMost(100),
                messages = state.messages +
                    ChatMessage(Sender.SYSTEM, "Cena en tu palco VIP con el presidente de ${ctx.club.name}.") +
                    ChatMessage(Sender.DIRECTOR, "El presidente me ha pedido que hagamos un esfuerzo. Hablemos.", Tone.POSITIVE),
            )
        }
    }

    private fun NegotiationState.breakIfExhausted(): NegotiationState =
        if (patience <= 0) copy(
            status = NegotiationStatus.BROKEN_OFF,
            messages = messages + ChatMessage(Sender.DIRECTOR, "No hay nada más que hablar.", Tone.HOSTILE),
            clubRelationDelta = clubRelationDelta - 8,
        ) else this

    // ================================================================= utilidades

    /** Pedir comisiones ocultas o abusivas te hace más "tiburón"; comisiones bajas, más "protector". */
    fun moralityOf(t: Terms): Int =
        (if (t.hiddenCommission > 0) -8 else 0) + (if (t.agentFeePct >= 10) -3 else 0) + (if (t.agentFeePct <= 4) 3 else 0)

    fun playerSatisfaction(player: Player, t: Terms): Int {
        val expected = player.salary * (1.0 + player.ambition / 40.0) * player.personality.salaryDemand
        val ratio = if (expected <= 0) 1.5 else (t.salary + t.expectedBonus) / expected
        return when {
            ratio >= 1.4 -> 15
            ratio >= 1.1 -> 8
            ratio >= 0.95 -> 2
            else -> -8
        }
    }

    private fun greeting(kind: NegotiationKind, p: Player, c: Club, need: Double) = when (kind) {
        NegotiationKind.RENEWAL -> "Queremos que ${p.firstName} siga siendo parte del proyecto de ${c.name}."
        NegotiationKind.FREE_AGENT -> "Sabemos que ${p.lastName} está libre. Podría encajar en ${c.name}."
        NegotiationKind.TRANSFER -> if (need > 1.1) "En ${c.name} seguimos a ${p.lastName} desde hace meses. Es prioritario para el míster."
        else "Nos interesa ${p.lastName} como opción de rotación. Hablemos."
    }

    private fun acceptLine(ratio: Double) = when {
        ratio > 0.97 -> "Nos ha llevado al límite… pero aceptamos."
        ratio > 0.85 -> "Es una propuesta razonable. Trato hecho."
        else -> "Aceptamos encantados. ¿Seguro que no quiere pedir más? (risas)"
    }

    companion object {
        fun money(v: Long): String = when {
            v >= 1_000_000 -> String.format(java.util.Locale.US, "%.1f M€", v / 1_000_000.0)
            v >= 1_000 -> "${v / 1_000} k€"
            else -> "$v €"
        }

        fun describe(t: Terms) = buildString {
            append("${money(t.salary)}/año · ${t.years} años")
            if (t.signingBonus > 0) append(" · prima ${money(t.signingBonus)}")
            if (t.performanceBonus > 0) append(" · objetivos ${money(t.performanceBonus)}")
            append(" · cláusula ${money(t.releaseClause)}")
            if (t.sellOnPct > 0) append(" · ${t.sellOnPct}% futura venta")
            append(" · comisión ${t.agentFeePct}%")
            if (t.hiddenCommission > 0) append(" · \"gastos de gestión\" ${money(t.hiddenCommission)}")
        }
    }
}

internal fun Random.range(a: Double, b: Double) = a + nextDouble() * (b - a)
