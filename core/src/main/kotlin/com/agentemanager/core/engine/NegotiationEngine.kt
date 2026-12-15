package com.agentemanager.core.engine

import com.agentemanager.core.model.Agency
import com.agentemanager.core.model.Club
import com.agentemanager.core.model.Player
import com.agentemanager.core.model.Valuation
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.random.Random

/**
 * Motor de negociación. Puro Kotlin, sin dependencias de Android: se puede testear en JVM.
 *
 * Modelo: el Director Deportivo (DD) tiene unos límites ocultos ([ClubLimits]) calculados a partir del
 * valor del jugador, la necesidad deportiva del club, su presupuesto, tu reputación y tu relación con el club.
 * Cada exigencia del agente se puntúa como "paquete" (coste total para el club). Si cabe en sus límites, acepta.
 * Si no, pierde paciencia en proporción a tu codicia y contraoferta acercándose a tu petición sin pasar sus límites.
 * Las tácticas de presión modifican los límites a cambio de paciencia, relación y reputación.
 */
class NegotiationEngine(private val rng: Random = Random.Default) {

    // ---------------------------------------------------------------- apertura

    fun open(
        id: Long,
        kind: NegotiationKind,
        player: Player,
        club: Club,
        sellingClub: Club?,
        agency: Agency,
        lawyerLevel: Int = agency.lawyers,
    ): NegotiationState {
        val need = clubNeed(player, club)
        val limits = computeLimits(player, club, kind, agency, need)
        val opening = openingOffer(player, club, kind, limits)
        val value = player.marketValue
        val sellerAsk = if (kind == NegotiationKind.TRANSFER && sellingClub != null) {
            (value * (1.05 + player.contractYearsLeft * 0.08) * rng.range(0.95, 1.15)).roundToLong()
        } else 0L
        val buyerMax = if (kind == NegotiationKind.TRANSFER) {
            min(club.transferBudget, (value * need * rng.range(0.9, 1.3) * if (agency.isDeadlineDay) 1.2 else 1.0).roundToLong())
        } else 0L
        val patience = (60 + club.agentRelation / 4 + agency.reputation / 5 + lawyerLevel * 5).coerceIn(25, 100)

        val intro = buildList {
            add(ChatMessage(Sender.SYSTEM, "${kind.display}: ${player.fullName} ↔ ${club.name}"))
            add(ChatMessage(Sender.DIRECTOR, greeting(kind, player, club, need), if (need > 1.1) Tone.POSITIVE else Tone.NEUTRAL))
            add(ChatMessage(Sender.DIRECTOR, "Nuestra propuesta inicial: ${describe(opening)}"))
            if (kind == NegotiationKind.TRANSFER && sellingClub != null) {
                val feasible = buyerMax >= sellerAsk
                add(
                    ChatMessage(
                        Sender.SYSTEM,
                        "${sellingClub.name} pide ${money(sellerAsk)} por el traspaso. " +
                            if (feasible) "Los clubes están en sintonía." else "Hay distancia entre clubes: el comprador no llega.",
                        if (feasible) Tone.NEUTRAL else Tone.TENSE,
                    )
                )
            }
            if (club.agentRelation < -30) add(ChatMessage(Sender.DIRECTOR, "Le seré sincero: no nos fiamos de usted.", Tone.HOSTILE))
        }

        return NegotiationState(
            id = id, kind = kind, playerId = player.id, clubId = club.id, sellingClubId = sellingClub?.id,
            limits = limits, clubOffer = opening, lastDemand = null, patience = patience, round = 0,
            status = if (club.vetoesAgent) NegotiationStatus.BROKEN_OFF else NegotiationStatus.OPEN,
            messages = if (club.vetoesAgent) intro + ChatMessage(Sender.DIRECTOR, "Este club tiene vetada su agencia. No hay nada que hablar.", Tone.HOSTILE) else intro,
            sellerAsk = sellerAsk, buyerMaxFee = buyerMax, need = need,
        )
    }

    fun clubNeed(player: Player, club: Club): Double {
        val diff = player.ca - club.squadQuality
        val base = 1.0 + diff / 60.0
        return base.coerceIn(0.6, 1.4)
    }

    fun computeLimits(player: Player, club: Club, kind: NegotiationKind, agency: Agency, need: Double): ClubLimits {
        val fair = Valuation.fairSalary(player.ca, club.tier).toDouble()
        val relation = 1.0 + club.agentRelation / 400.0
        val reputation = 1.0 + agency.reputation / 400.0
        val brand = 1.0 + (player.marketability - 10) / 60.0
        val deadline = if (agency.isDeadlineDay) 1.15 else 1.0
        var maxSalary = fair * need * relation * reputation * brand * deadline * rng.range(0.95, 1.2)
        if (kind == NegotiationKind.RENEWAL) maxSalary = max(maxSalary, player.salary * 1.08)
        maxSalary = min(maxSalary, club.wageBudget * 0.35)
        maxSalary = max(maxSalary, player.salary * 0.9) // nunca menos de lo que cobra, salvo budget

        val (minY, maxY) = when {
            player.age <= 23 -> 3 to 5
            player.age <= 29 -> 2 to 5
            player.age <= 32 -> 1 to 3
            else -> 1 to 2
        }
        val value = player.marketValue.toDouble()
        val clauseMult = when (club.tier) { 1 -> 3.0; 2 -> 2.2; 3 -> 1.8; else -> 1.5 }
        val maxHidden = if (club.prestige < 55) maxSalary * rng.range(0.0, 0.12) else 0.0
        return ClubLimits(
            maxSalary = maxSalary.roundToLong(),
            minYears = minY, maxYears = maxY,
            maxSigningBonus = (maxSalary * 0.3 * need).roundToLong(),
            maxPerformanceBonus = (maxSalary * 0.25).roundToLong(),
            minReleaseClause = (value * clauseMult / need).roundToLong().coerceAtLeast(100_000),
            maxSellOnPct = if (player.age <= 21) 15 else if (player.age <= 25) 8 else 3,
            maxAgentFeePct = (6 + agency.reputation / 25).coerceAtMost(10),
            maxHiddenCommission = maxHidden.roundToLong(),
        )
    }

    private fun openingOffer(player: Player, club: Club, kind: NegotiationKind, l: ClubLimits): Terms {
        val salary = when (kind) {
            NegotiationKind.RENEWAL -> max(player.salary + player.salary / 50, (l.maxSalary * 0.7).roundToLong())
            else -> (l.maxSalary * rng.range(0.6, 0.75)).roundToLong()
        }.coerceAtMost(l.maxSalary)
        return Terms(
            salary = salary,
            years = (l.minYears + l.maxYears + 1) / 2,
            signingBonus = (l.maxSigningBonus * 0.3).roundToLong(),
            performanceBonus = (l.maxPerformanceBonus * 0.4).roundToLong(),
            releaseClause = (l.minReleaseClause * 1.6).roundToLong(),
            sellOnPct = 0,
            agentFeePct = (l.maxAgentFeePct - 3).coerceAtLeast(3),
            hiddenCommission = 0,
        )
    }

    // ---------------------------------------------------------------- evaluación

    /** Coste total del paquete para el club (euros equivalentes). */
    fun packageCost(t: Terms, valueRef: Long): Double {
        val salaryTotal = t.salary.toDouble() * t.years
        return salaryTotal +
            t.signingBonus +
            t.performanceBonus * t.years * 0.5 +
            salaryTotal * t.agentFeePct / 100.0 +
            t.hiddenCommission * 1.3 +
            valueRef * t.sellOnPct / 100.0 * 0.5
    }

    /** Coste máximo que el club asumiría para esos años. */
    fun budgetFor(l: ClubLimits, years: Int, valueRef: Long): Double = packageCost(
        Terms(
            salary = l.maxSalary, years = years, signingBonus = l.maxSigningBonus,
            performanceBonus = l.maxPerformanceBonus, releaseClause = l.minReleaseClause,
            sellOnPct = l.maxSellOnPct / 2, agentFeePct = l.maxAgentFeePct, hiddenCommission = l.maxHiddenCommission / 2,
        ), valueRef,
    )

    /** Infracciones "duras": puntos que el club no puede aceptar aunque el total cuadre. */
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

    /** Ratio demanda/presupuesto (1.0 = justo en el límite). */
    fun greedRatio(state: NegotiationState, t: Terms, valueRef: Long): Double {
        val clausePenalty = if (t.releaseClause < state.limits.minReleaseClause)
            (state.limits.minReleaseClause - t.releaseClause).toDouble() / state.limits.minReleaseClause * 0.15 else 0.0
        return packageCost(t, valueRef) / budgetFor(state.limits, t.years, valueRef) + clausePenalty
    }

    // ---------------------------------------------------------------- turnos

    fun apply(state: NegotiationState, move: AgentMove, player: Player, agency: Agency): NegotiationState {
        if (!state.isOpen) return state
        return when (move) {
            is AgentMove.Demand -> demand(state, move.terms.clamp(), player, agency)
            AgentMove.AcceptOffer -> acceptOffer(state, player)
            AgentMove.WalkAway -> state.copy(
                status = NegotiationStatus.WALKED_AWAY,
                messages = state.messages + ChatMessage(Sender.AGENT, "Gracias por su tiempo. Escucharemos otras opciones.") +
                    ChatMessage(Sender.DIRECTOR, "Usted sabrá. La puerta no estará abierta siempre.", Tone.TENSE),
                clubRelationDelta = state.clubRelationDelta - 3,
            )
            is AgentMove.Tactic -> tactic(state, move.tactic, player, agency)
        }
    }

    private fun acceptOffer(state: NegotiationState, player: Player): NegotiationState {
        if (!state.feeFeasible) {
            return state.copy(
                messages = state.messages + ChatMessage(Sender.AGENT, "Aceptamos sus condiciones.") +
                    ChatMessage(Sender.DIRECTOR, "Con el jugador estamos de acuerdo, pero su club pide demasiado. Sin acuerdo entre clubes no hay operación.", Tone.TENSE),
            )
        }
        val happiness = playerSatisfaction(player, state.clubOffer)
        return state.copy(
            status = NegotiationStatus.AGREED,
            messages = state.messages + ChatMessage(Sender.AGENT, "Tenemos un acuerdo.") +
                ChatMessage(Sender.DIRECTOR, "Perfecto. Preparamos los papeles. Bienvenido.", Tone.POSITIVE),
            clubRelationDelta = state.clubRelationDelta + 4,
            playerMoraleDelta = state.playerMoraleDelta + happiness,
        )
    }

    private fun demand(state: NegotiationState, t: Terms, player: Player, agency: Agency): NegotiationState {
        val valueRef = player.marketValue
        val ratio = greedRatio(state, t, valueRef)
        val hard = hardViolations(t, state.limits)
        val agentMsg = ChatMessage(Sender.AGENT, "Nuestra propuesta: ${describe(t)}")
        val round = state.round + 1

        if (ratio <= 1.0 && hard.isEmpty() && state.feeFeasible) {
            val happiness = playerSatisfaction(player, t)
            return state.copy(
                round = round, lastDemand = t, clubOffer = t, status = NegotiationStatus.AGREED,
                messages = state.messages + agentMsg + ChatMessage(Sender.DIRECTOR, acceptLine(ratio), Tone.POSITIVE),
                clubRelationDelta = state.clubRelationDelta + if (ratio < 0.8) 6 else 2,
                reputationDelta = state.reputationDelta + if (ratio > 0.95) 1 else 0,
                playerMoraleDelta = state.playerMoraleDelta + happiness,
            )
        }

        // Pérdida de paciencia: base por ronda + codicia + puntos duros. Abogados y deadline la suavizan.
        val greed = (ratio - 1.0).coerceAtLeast(0.0)
        var loss = 6.0 + greed * 45.0 + hard.size * 6.0 + round * 1.5
        loss *= (1.0 - agency.lawyers * 0.08).coerceAtLeast(0.6)
        if (agency.isDeadlineDay) loss *= 0.75
        val patience = (state.patience - loss.roundToInt()).coerceAtLeast(0)

        if (patience <= 0) {
            return state.copy(
                round = round, lastDemand = t, patience = 0, status = NegotiationStatus.BROKEN_OFF,
                messages = state.messages + agentMsg + ChatMessage(Sender.DIRECTOR, "Se acabó. Nos está faltando al respeto. Damos por rotas las negociaciones.", Tone.HOSTILE),
                clubRelationDelta = state.clubRelationDelta - 12,
                reputationDelta = state.reputationDelta - 1,
            )
        }

        val counter = counterOffer(state, t, round, agency)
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
            if (!state.feeFeasible) append("Y sigue sin haber acuerdo con su club por el traspaso. ")
            append("Contraoferta: ${describe(counter)}")
        }
        val tone = when {
            patience < 25 -> Tone.HOSTILE
            patience < 50 || greed > 0.4 -> Tone.TENSE
            else -> Tone.NEUTRAL
        }
        return state.copy(
            round = round, lastDemand = t, clubOffer = counter, patience = patience,
            messages = state.messages + agentMsg + ChatMessage(Sender.DIRECTOR, reply, tone),
        )
    }

    /** El club se acerca a la demanda sin superar nunca sus límites. */
    fun counterOffer(state: NegotiationState, t: Terms, round: Int, agency: Agency): Terms {
        val l = state.limits
        val o = state.clubOffer
        var c = (0.3 + round * 0.07).coerceAtMost(0.75)
        if (agency.isDeadlineDay) c += 0.15
        fun toward(from: Long, to: Long, cap: Long): Long = min(cap, from + ((to - from) * c).roundToLong()).coerceAtLeast(min(from, cap))
        return Terms(
            salary = toward(o.salary, t.salary, l.maxSalary),
            years = t.years.coerceIn(l.minYears, l.maxYears),
            signingBonus = toward(o.signingBonus, t.signingBonus, l.maxSigningBonus),
            performanceBonus = toward(o.performanceBonus, t.performanceBonus, l.maxPerformanceBonus),
            releaseClause = max(l.minReleaseClause, o.releaseClause - ((o.releaseClause - t.releaseClause).coerceAtLeast(0) * c).roundToLong()),
            sellOnPct = min(l.maxSellOnPct, o.sellOnPct + ((t.sellOnPct - o.sellOnPct).coerceAtLeast(0) * c).roundToInt()),
            agentFeePct = min(l.maxAgentFeePct, o.agentFeePct + ((t.agentFeePct - o.agentFeePct).coerceAtLeast(0) * c).roundToInt()),
            hiddenCommission = toward(o.hiddenCommission, t.hiddenCommission, l.maxHiddenCommission),
        )
    }

    // ---------------------------------------------------------------- tácticas de presión

    fun tacticAvailable(state: NegotiationState, tactic: PressureTactic, player: Player, agency: Agency): Boolean {
        if (!state.isOpen || tactic in state.tacticsUsed) return false
        return when (tactic) {
            PressureTactic.LEAK_FAKE_INTEREST -> true
            PressureTactic.THREATEN_FREE_EXIT -> state.kind == NegotiationKind.RENEWAL && player.contractYearsLeft <= 1
            PressureTactic.FORCE_TRANSFER_REQUEST -> state.kind == NegotiationKind.TRANSFER && state.sellingClubId != null
            PressureTactic.DEADLINE_ULTIMATUM -> agency.phase.isWindow && agency.dayOrWeek >= 12
        }
    }

    private fun tactic(state: NegotiationState, tactic: PressureTactic, player: Player, agency: Agency): NegotiationState {
        if (!tacticAvailable(state, tactic, player, agency)) {
            return state.copy(messages = state.messages + ChatMessage(Sender.SYSTEM, "No puedes usar \"${tactic.display}\" ahora.", Tone.TENSE))
        }
        val used = state.tacticsUsed + tactic
        return when (tactic) {
            PressureTactic.LEAK_FAKE_INTEREST -> {
                val chance = 0.3 + agency.reputation / 200.0 + player.marketability / 50.0 + player.ca / 600.0
                if (rng.nextDouble() < chance.coerceAtMost(0.85)) state.copy(
                    tacticsUsed = used, limits = state.limits.scaled(1.12), patience = (state.patience - 8).coerceAtLeast(1),
                    buyerMaxFee = (state.buyerMaxFee * 1.1).roundToLong(),
                    messages = state.messages +
                        ChatMessage(Sender.PRESS, "ÚLTIMA HORA: Un gigante europeo pregunta por ${player.fullName}.", Tone.POSITIVE) +
                        ChatMessage(Sender.DIRECTOR, "He visto la prensa. No queremos perderlo... podemos hacer un esfuerzo.", Tone.TENSE),
                    clubRelationDelta = state.clubRelationDelta - 3,
                ) else state.copy(
                    tacticsUsed = used, patience = (state.patience - 25).coerceAtLeast(0),
                    messages = state.messages +
                        ChatMessage(Sender.PRESS, "Fuentes del supuesto club interesado desmienten cualquier contacto por ${player.fullName}.", Tone.HOSTILE) +
                        ChatMessage(Sender.DIRECTOR, "¿De verdad pensaba que íbamos a creernos eso? Me decepciona.", Tone.HOSTILE),
                    clubRelationDelta = state.clubRelationDelta - 12, reputationDelta = state.reputationDelta - 2,
                ).breakIfExhausted()
            }
            PressureTactic.THREATEN_FREE_EXIT -> state.copy(
                tacticsUsed = used, limits = state.limits.scaled(1.2), patience = (state.patience - 15).coerceAtLeast(1),
                messages = state.messages +
                    ChatMessage(Sender.AGENT, "Si no hay un esfuerzo real, ${player.firstName} se marchará gratis el 30 de junio.", Tone.TENSE) +
                    ChatMessage(Sender.DIRECTOR, "Eso es un chantaje... pero no podemos permitirnos perderlo a coste cero.", Tone.TENSE),
                clubRelationDelta = state.clubRelationDelta - 15,
                playerMoraleDelta = state.playerMoraleDelta - if (player.loyalty > 14) 6 else 0,
            )
            PressureTactic.FORCE_TRANSFER_REQUEST -> state.copy(
                tacticsUsed = used, sellerAsk = (state.sellerAsk * 0.72).roundToLong(),
                messages = state.messages +
                    ChatMessage(Sender.PLAYER, "He pedido el transfer. No volveré a entrenar hasta que me dejen salir.", Tone.TENSE) +
                    ChatMessage(Sender.PRESS, "${player.fullName} se declara en rebeldía y exige su salida.", Tone.HOSTILE) +
                    ChatMessage(Sender.SYSTEM, "El club vendedor rebaja su precio a ${money((state.sellerAsk * 0.72).roundToLong())}.", Tone.NEUTRAL),
                sellerRelationDelta = state.sellerRelationDelta - 25, playerCoachDelta = state.playerCoachDelta - 35,
                reputationDelta = state.reputationDelta - 1,
                playerMoraleDelta = state.playerMoraleDelta - if (player.professionalism > 14) 8 else 0,
            )
            PressureTactic.DEADLINE_ULTIMATUM -> if (state.need >= 1.05 || agency.isDeadlineDay && rng.nextDouble() < 0.6) state.copy(
                tacticsUsed = used, limits = state.limits.scaled(1.08), patience = (state.patience - 20).coerceAtLeast(1),
                buyerMaxFee = (state.buyerMaxFee * 1.08).roundToLong(),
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
        }
    }

    private fun NegotiationState.breakIfExhausted(): NegotiationState =
        if (patience <= 0) copy(
            status = NegotiationStatus.BROKEN_OFF,
            messages = messages + ChatMessage(Sender.DIRECTOR, "No hay nada más que hablar.", Tone.HOSTILE),
            clubRelationDelta = clubRelationDelta - 8,
        ) else this

    // ---------------------------------------------------------------- utilidades

    /** Cambio de moral del jugador según lo bien que se le ha negociado. */
    fun playerSatisfaction(player: Player, t: Terms): Int {
        val expected = player.salary * (1.0 + player.ambition / 40.0)
        val ratio = if (expected <= 0) 1.5 else t.salary / expected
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
        ratio > 0.97 -> "Nos ha llevado al límite... pero aceptamos. Enhorabuena."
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
