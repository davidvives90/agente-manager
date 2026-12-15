package com.agentemanager.core.engine

import com.agentemanager.core.model.*
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Evolución de jugadores temporada a temporada.
 *
 *  ΔCA = (PA − CA) × edad × minutos × club × entorno × personalidad × rasgo × (1 − sobrecarga) × mentor × ruido
 *    edad:      ≤18 0.35 · ≤21 0.28 · ≤24 0.18 · ≤28 0.06 · ≤30 0 · >30 declive
 *    minutos:   minutos/2400 (0.15..1.2)  — en la grada, casi nada
 *    club:      0.8 + (nivel plantilla − CA)/100 (entrenar con mejores)
 *    entorno:   mezcla de environment.development según personality.envDependence (Influenciable = 100%)
 *    personalidad: personality.training (Conformista con contrato largo ×0.85)
 *    rasgos:    Tardío ×0.4 hasta los 21 y ×2.2 de 22 a 25 (y puede superar su PA) · Techo prematuro: se para a los 22
 *    "Estrellado": entorno tóxico + poca profesionalidad recorta el PA 2–4 puntos por temporada
 */
object PlayerDevelopment {

    fun endOfSeason(p: Player, club: Club?, rng: Random, mentorBoost: Boolean = false): Player {
        var pa = p.pa

        var ageFactor = when {
            p.age <= 18 -> 0.35
            p.age <= 21 -> 0.28
            p.age <= 24 -> 0.18
            p.age <= 28 -> 0.06
            p.age <= 30 -> 0.0
            else -> -1.0
        }
        when (p.trait) {
            HiddenTrait.LATE_BLOOMER -> {
                if (p.age <= 21) ageFactor *= 0.4
                else if (p.age in 22..25) { ageFactor = 0.4; pa = (pa + rng.nextInt(2, 8)).coerceAtMost(200) }
            }
            HiddenTrait.EARLY_PEAK -> if (p.age >= 22 && ageFactor > 0) ageFactor = 0.0
            else -> Unit
        }
        // Freno por entorno ("estrellado")
        val toxicBrake = p.environment == Environment.TOXIC && p.isolatedWeeks == 0 &&
            (p.professionalism < 9 || p.personality == Personality.INFLUENCEABLE || p.personality == Personality.PARTY_ANIMAL)
        if (toxicBrake && p.age <= 24) pa = (pa - rng.nextInt(2, 5)).coerceAtLeast(p.ca)

        val minutesFactor = if (p.frozen) 0.1 else (p.seasonMinutes / 2400.0).coerceIn(0.15, 1.2)
        val clubFactor = club?.let { 0.8 + (it.squadQuality - p.ca).coerceIn(-30, 40) / 100.0 } ?: 0.6
        val envDev = 1.0 + (p.environment.development - 1.0) * (0.5 + p.personality.envDependence) +
            (if (p.hasTutor && p.environment == Environment.SOLITARY) 0.1 else 0.0)
        val psyche = 0.6 + p.professionalism / 25.0 + (p.morale - 50) / 200.0
        val conformist = if (p.personality == Personality.CONFORMIST && p.contractYearsLeft >= 3) 0.85 else 1.0
        val overload = 1.0 - (p.overloadWeeks / 64.0).coerceIn(0.0, 0.5)
        val mentor = if (mentorBoost && p.age <= 23) 1.15 else 1.0
        val growthGap = maxOf(pa - p.ca, 0)
        val delta = if (ageFactor >= 0) {
            growthGap * ageFactor * minutesFactor * clubFactor * envDev * psyche * p.personality.training * conformist * overload * mentor *
                (0.8 + rng.nextDouble() * 0.4)
        } else {
            -(2 + (p.age - 30) * 1.5 + rng.nextDouble() * 4) * (1.3 - p.professionalism / 25.0) / p.personality.training.coerceAtLeast(0.8)
        }
        val newCa = if (ageFactor < 0) (p.ca + delta.roundToInt()).coerceAtLeast(20)
        else (p.ca + delta.roundToInt()).coerceIn(1, pa.coerceAtLeast(p.ca))
        val years = p.contractYearsLeft - 1
        return p.copy(
            age = p.age + 1,
            ca = newCa,
            pa = pa.coerceAtLeast(newCa),
            contractYearsLeft = years.coerceAtLeast(0),
            clubId = if (years <= 0) null else p.clubId,
            salary = if (years <= 0) 0 else p.salary,
            releaseClause = if (years <= 0) 0 else p.releaseClause,
            seasonMinutes = 0, seasonGoals = 0, overloadWeeks = 0,
            form = 60, frozen = false, calledUp = false,
            scoutKnowledge = (p.scoutKnowledge - 10).coerceAtLeast(0),
            isolatedWeeks = 0,
        )
    }

    /** Minutos jugados en una semana según nivel relativo al club, forma, relación con el míster y personalidad. */
    fun weeklyMinutes(p: Player, club: Club?, rng: Random): Int {
        if (club == null || p.injuredWeeks > 0 || p.frozen) return 0
        val level = (p.ca - club.squadQuality) / 20.0
        val leader = if (p.personality == Personality.LEADER) 0.08 else 0.0
        val score = 0.5 + level * 0.5 + (p.form - 60) / 120.0 + (p.coachRelation - 60) / 150.0 + leader
        val prob = score.coerceIn(0.05, 0.98)
        return if (rng.nextDouble() < prob) (60 + rng.nextInt(31)) else if (rng.nextDouble() < 0.4) rng.nextInt(10, 30) else 0
    }

    /** Goles en una semana (si juega). */
    fun weeklyGoals(p: Player, club: Club?, minutes: Int, rng: Random): Int {
        if (minutes <= 0 || club == null) return 0
        val base = when (p.position) { Position.FW -> 0.45; Position.MF -> 0.18; Position.DF -> 0.05; Position.GK -> 0.0 }
        val q = 1.0 + (p.ca - club.squadQuality) / 50.0 + (p.form - 60) / 150.0
        val chance = (base * q * minutes / 90.0).coerceIn(0.0, 0.9)
        var g = 0
        if (rng.nextDouble() < chance) g++
        if (rng.nextDouble() < chance * 0.25) g++
        return g
    }

    /** Probabilidad semanal de lesión (cristal ×2.5, fiesteros ×1.5, juego ×1). */
    fun injuryChance(p: Player, playing: Boolean): Double {
        if (!playing) return 0.0
        var c = 0.02 + (20 - p.professionalism) * 0.001
        if (p.trait == HiddenTrait.GLASS) c *= 2.5
        c *= (0.8 + p.personality.partyRisk * 0.2)
        return c
    }

    /** Probabilidad de retirada a final de temporada. */
    fun retireChance(p: Player): Double = when {
        p.age >= 39 -> 1.0
        p.age >= 34 -> (p.age - 33) * 0.18 + (if (p.ca < 70) 0.15 else 0.0)
        else -> 0.0
    }
}
