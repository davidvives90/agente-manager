package com.agentemanager.core.engine

import com.agentemanager.core.model.*
import kotlin.math.roundToLong
import kotlin.random.Random

/** Superagentes rivales con IA: roban clientes descontentos, pujan por tus objetivos y compiten en el ranking anual. */
object RivalEngine {

    fun generate(): List<RivalAgency> = listOf(
        RivalAgency(1, "Apex Sports Group", "Marco \"El Tiburón\" Ferrante", RivalStyle.SHARK, 70, 40_000_000),
        RivalAgency(2, "Cantera Sur Management", "Joaquín Ledesma", RivalStyle.SOUTH_SCOUT, 45, 6_000_000),
        RivalAgency(3, "Gentleman's Football", "Sir Edward Lyle", RivalStyle.DIPLOMAT, 60, 20_000_000),
        RivalAgency(4, "Spotlight Athletes", "Chloé Varenne", RivalStyle.MEDIA_MOGUL, 55, 15_000_000),
        RivalAgency(5, "Hermanos Ortiz Representación", "Familia Ortiz", RivalStyle.FAMILY_FIRM, 35, 2_000_000),
    )

    /** Probabilidad semanal de que un rival intente robarte a un cliente. */
    fun poachChance(client: Player, rival: RivalAgency, you: Agency): Double {
        if (client.agentSatisfaction >= 55) return 0.0
        val unhappy = (55 - client.agentSatisfaction) / 55.0
        val star = (client.ca / 200.0)
        val repGap = ((rival.reputation - you.reputation) / 100.0).coerceAtLeast(0.0)
        return (rival.style.poachFocus * 0.12 * unhappy * (0.5 + star) + repGap * 0.05).coerceIn(0.0, 0.35)
    }

    /** Elige qué rival intenta un robo esta semana (o ninguno). */
    fun pickPoacher(client: Player, rivals: List<RivalAgency>, you: Agency, rng: Random): RivalAgency? =
        rivals.firstOrNull { rng.nextDouble() < poachChance(client, it, you) }

    /** Puja rival al abrir un traspaso: otro agente ofrece un jugador alternativo al club. */
    fun rivalBid(state: NegotiationState, rivals: List<RivalAgency>, rng: Random): NegotiationState {
        if (state.kind == NegotiationKind.RENEWAL) return state
        val bidder = rivals.firstOrNull { rng.nextDouble() < it.style.bidding * 0.18 } ?: return state
        return state.copy(
            limits = state.limits.scaled(0.93),
            messages = state.messages + ChatMessage(
                Sender.PRESS,
                "${bidder.boss} (${bidder.name}) ha ofrecido una alternativa al club. Tu posición se debilita.",
                Tone.TENSE,
            ),
        )
    }

    /** Evolución semanal de los rivales: dinero, reputación y satisfacción de sus clientes. */
    fun weekly(r: RivalAgency, rng: Random): RivalAgency {
        val income = (r.reputation * r.reputation * 30L * (0.6 + rng.nextDouble() * 0.8)).roundToLong()
        return r.copy(money = r.money + income, seasonIncome = r.seasonIncome + income)
    }

    data class RankingRow(val name: String, val boss: String, val score: Long, val isYou: Boolean, val rivalId: Long?)

    /** Ranking anual de agencias: ingresos de la temporada + 5% del valor de cartera + reputación. */
    fun ranking(you: Agency, yourClients: List<Player>, rivals: List<RivalAgency>, rivalPortfolio: Map<Long, Long>): List<RankingRow> {
        val mine = RankingRow(you.name, you.agent.fullName, you.seasonIncome + yourClients.sumOf { it.marketValue } / 20 + you.reputation * 20_000L, true, null)
        val others = rivals.map { r ->
            RankingRow(r.name, r.boss, r.seasonIncome + (rivalPortfolio[r.id] ?: 0L) / 20 + r.reputation * 20_000L, false, r.id)
        }
        return (others + mine).sortedByDescending { it.score }
    }

    /** Premio de la gala según posición (0 = primero). */
    fun galaPrize(rank: Int): Pair<Long, Int> = when (rank) {
        0 -> 250_000L to 6
        1 -> 100_000L to 3
        2 -> 40_000L to 1
        else -> 0L to 0
    }
}

/** Red de contactos y favores (Quid pro quo). */
object Network {
    /** Cenar con un entrenador: probabilidad de ganar un favor. */
    fun dinnerChance(a: Agency): Double = (0.4 + a.agent.network / 40.0 + a.reputation / 300.0).coerceAtMost(0.9)
    const val DINNER_COST = 2_500L

    /** Dar una exclusiva real a un periodista: favor de prensa + carisma para el jugador. */
    fun exclusiveCharisma(p: Player) = 3 + p.charisma / 30

    /** Reunión con el entrenador de un profesional: más confianza, más minutos. */
    fun coachMeetingChance(p: Player, club: Club, a: Agency): Double =
        (0.45 + a.agent.network / 50.0 + club.agentRelation / 200.0 + (p.professionalism - 50) / 200.0 + a.reputation / 400.0)
            .coerceIn(0.15, 0.9)

    /** Favor de director para levantar un veto. */
    const val UNVETO_RELATION = -40
}
