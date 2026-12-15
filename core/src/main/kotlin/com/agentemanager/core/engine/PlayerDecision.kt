package com.agentemanager.core.engine

import com.agentemanager.core.model.*
import kotlin.math.roundToInt

/**
 * Negociación con tu propio cliente: ¿acepta el destino?
 *
 * appeal = 0.5
 *        + wDinero   · (salarioNuevo / salarioReferencia − 1)
 *        + wPrestigio· (prestigioDestino − prestigioActual) / 100
 *        + wMinutos  · (CA − nivelPlantillaDestino) / 30
 *        + extranjero · personality.abroad · 0.25
 *        − (dejar su club) · personality.loyalty · 0.2
 *        − entorno.conservadurismo · 0.08
 *        − presión de club grande (Ansioso) · …
 * Con appeal ≥ 0.5 firma sin dudar. Por debajo, tienes que convencerle con un argumento.
 */
object PlayerDecision {

    data class Weights(val money: Double, val prestige: Double, val minutes: Double)

    fun weights(p: Personality): Weights = when (p) {
        Personality.MERCENARY -> Weights(0.9, 0.1, 0.1)
        Personality.AMBITIOUS -> Weights(0.3, 0.9, 0.3)
        Personality.NARCISSIST -> Weights(0.5, 0.4, 0.6)
        Personality.MODEL_PRO, Personality.OBSESSIVE -> Weights(0.2, 0.5, 0.5)
        Personality.LEADER -> Weights(0.3, 0.6, 0.4)
        Personality.BUSINESSMAN -> Weights(0.7, 0.3, 0.1)
        Personality.CONFORMIST -> Weights(0.4, 0.1, 0.2)
        Personality.ANXIOUS, Personality.SHY -> Weights(0.2, -0.2, 0.5)
        else -> Weights(0.35, 0.35, 0.35)
    }

    fun appeal(player: Player, destination: Club, terms: Terms, current: Club?): Double {
        val w = weights(player.personality)
        val ref = maxOf(player.salary, Valuation.fairSalary(player.ca, current?.tier ?: 4), 1L).toDouble()
        val money = ((terms.salary + terms.signingBonus / terms.years.coerceAtLeast(1)) / ref - 1.0).coerceIn(-1.0, 2.0)
        val prestige = (destination.prestige - (current?.prestige ?: 10)) / 100.0
        val minutes = ((player.ca - destination.squadQuality) / 30.0).coerceIn(-1.0, 1.0)
        val abroad = if (destination.country != player.country) player.personality.abroad * 0.25 else 0.05
        val leaving = if (current != null && current.id != destination.id) -player.personality.loyalty * 0.2 - player.loyalty / 200.0 else 0.0
        val bigClubFear = if (destination.prestige > 80) -player.personality.pressure * 0.2 else 0.0
        val env = -player.environment.conservatism * 0.08 + if (player.environment == Environment.TOXIC) money * 0.3 else 0.0
        return 0.5 + w.money * money * 0.5 + w.prestige * prestige + w.minutes * minutes * 0.4 + abroad + leaving + bigClubFear + env
    }

    /** Encaje de cada argumento con la personalidad (−0.25 .. +0.4). */
    fun argumentFit(arg: PlayerArgument, p: Player, destination: Club, current: Club?): Double {
        val pers = p.personality
        return when (arg) {
            PlayerArgument.MONEY -> when (pers) {
                Personality.MERCENARY, Personality.BUSINESSMAN -> 0.4
                Personality.LOYAL, Personality.MODEL_PRO, Personality.REBEL -> -0.2
                else -> if (p.environment == Environment.TOXIC) 0.25 else 0.05
            }
            PlayerArgument.SPORTING_PROJECT -> when (pers) {
                Personality.AMBITIOUS, Personality.LEADER, Personality.OBSESSIVE, Personality.MODEL_PRO -> 0.35
                Personality.MERCENARY, Personality.CONFORMIST -> -0.1
                else -> 0.05
            } + ((destination.prestige - (current?.prestige ?: 10)) / 200.0)
            PlayerArgument.MINUTES -> (if (p.seasonMinutes < 600) 0.25 else 0.0) +
                (if (pers == Personality.NARCISSIST || pers == Personality.OBSESSIVE) 0.15 else 0.0) +
                ((p.ca - destination.squadQuality) / 60.0)
            PlayerArgument.HOME_COMFORT -> when (pers) {
                Personality.CONFORMIST, Personality.HOMEBODY, Personality.ANXIOUS, Personality.SHY -> 0.3
                Personality.AMBITIOUS, Personality.OBSESSIVE -> -0.2
                else -> 0.0
            } + if (p.environment == Environment.FAMILY) 0.1 else 0.0
            PlayerArgument.ADVENTURE -> if (destination.country != p.country) (pers.abroad * 0.35) else -0.1
            PlayerArgument.SHOWCASE -> if (p.age <= 23) 0.2 else -0.05
            PlayerArgument.TRUST_ME -> (p.agentSatisfaction - 50) / 150.0 + if (pers == Personality.INFLUENCEABLE) 0.25 else 0.0
        }
    }

    fun chanceFrom(appeal: Double, arg: PlayerArgument, p: Player, destination: Club, current: Club?, agent: AgentProfile): Double {
        val affinity = agent.background.playerAffinity + (agent.negotiation - 5) / 100.0 + agent.youthAffinity * (if (p.age <= 21) 1 else 0) -
            agent.background.humblePlayersPenalty * (if ((current?.tier ?: 4) >= 3) 1 else 0)
        return (appeal + argumentFit(arg, p, destination, current) + affinity).coerceIn(0.05, 0.95)
    }

    fun satisfactionAfter(arg: PlayerArgument, appeal: Double): Int =
        if (arg == PlayerArgument.TRUST_ME && appeal < 0.35) -8 else if (appeal >= 0.5) 4 else -((0.5 - appeal) * 20).roundToInt()
}

