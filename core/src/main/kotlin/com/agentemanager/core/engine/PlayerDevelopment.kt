package com.agentemanager.core.engine

import com.agentemanager.core.model.Club
import com.agentemanager.core.model.Player
import kotlin.math.roundToInt
import kotlin.random.Random

/** Evolución de jugadores temporada a temporada. */
object PlayerDevelopment {

    /**
     * Crecimiento de CA hacia PA. Depende de la edad, los minutos jugados, la calidad del club
     * (entrenar con mejores compañeros) y del entorno (profesionalidad, moral, relación con el míster).
     */
    fun endOfSeason(p: Player, club: Club?, rng: Random): Player {
        val gap = (p.pa - p.ca).coerceAtLeast(0)
        val ageFactor = when {
            p.age <= 18 -> 0.35
            p.age <= 21 -> 0.28
            p.age <= 24 -> 0.18
            p.age <= 28 -> 0.06
            p.age <= 30 -> 0.0
            else -> -1.0
        }
        val minutesFactor = (p.seasonMinutes / 2400.0).coerceIn(0.15, 1.2)
        val clubFactor = club?.let { 0.8 + (it.squadQuality - p.ca).coerceIn(-30, 40) / 100.0 } ?: 0.6
        val environment = 0.6 + p.professionalism / 25.0 + (p.morale - 50) / 200.0
        val delta = if (ageFactor >= 0) {
            gap * ageFactor * minutesFactor * clubFactor * environment * (0.8 + rng.nextDouble() * 0.4)
        } else {
            -(2 + (p.age - 30) * 1.5 + rng.nextDouble() * 4) * (1.3 - p.professionalism / 25.0)
        }
        val newCa = (p.ca + delta.roundToInt()).coerceIn(1, p.pa.coerceAtLeast(p.ca))
        val years = p.contractYearsLeft - 1
        return p.copy(
            age = p.age + 1,
            ca = if (ageFactor < 0) (p.ca + delta.roundToInt()).coerceAtLeast(20) else newCa,
            contractYearsLeft = years.coerceAtLeast(0),
            clubId = if (years <= 0) null else p.clubId,
            salary = if (years <= 0) 0 else p.salary,
            seasonMinutes = 0,
            form = 60,
        )
    }

    /** Minutos jugados en una semana según nivel relativo al club, forma y relación con el míster. */
    fun weeklyMinutes(p: Player, club: Club?, rng: Random): Int {
        if (club == null || p.injuredWeeks > 0) return 0
        val level = (p.ca - club.squadQuality) / 20.0
        val score = 0.5 + level * 0.5 + (p.form - 60) / 120.0 + (p.coachRelation - 60) / 150.0
        val prob = score.coerceIn(0.05, 0.98)
        return if (rng.nextDouble() < prob) (60 + rng.nextInt(31)) else if (rng.nextDouble() < 0.4) rng.nextInt(10, 30) else 0
    }
}
