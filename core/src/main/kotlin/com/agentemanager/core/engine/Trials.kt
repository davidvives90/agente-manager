package com.agentemanager.core.engine

import com.agentemanager.core.model.*

/**
 * Pruebas con clubes para promesas: se pueden hacer con el mercado cerrado. El club ve al chaval
 * de cerca (el informe se afina) y, si convence, le ofrece contrato (si está libre) o se lo apunta
 * para el próximo mercado (si tiene club).
 */
object Trials {
    const val COST = 200L

    fun available(p: Player, clubTier: Int?): Boolean = ClientType.of(p, clubTier) == ClientType.PROMESA

    /** Probabilidad de convencer al club en la prueba. */
    fun chance(p: Player, club: Club, a: Agency): Double {
        val gap = (p.ca - (club.squadQuality - 20)) / 40.0
        val upside = (p.pa - p.ca).coerceAtLeast(0) / 200.0
        return (0.25 + gap * 0.3 + upside + p.form / 400.0 + club.agentRelation / 300.0 + a.reputation / 400.0)
            .coerceIn(0.1, 0.85)
    }

    /** Clubes donde tiene sentido una prueba: algo por encima de su nivel actual, no de élite. */
    fun suitable(p: Player, club: Club): Boolean =
        club.id != p.clubId && club.tier >= 2 && p.ca >= club.squadQuality - 25 && p.ca <= club.squadQuality + 15
}
