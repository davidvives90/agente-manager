package com.agentemanager.core.engine

import com.agentemanager.core.model.*
import kotlin.math.roundToInt
import kotlin.random.Random

/** Simulación del mundo: jornadas de liga, campeones, ascensos/descensos, Copa de Europa, Balón de Oro y selecciones. */
object WorldSim {

    data class MatchResult(val homeId: Long, val awayId: Long, val homeGoals: Int, val awayGoals: Int)

    private fun goals(attack: Double, defense: Double, rng: Random): Int {
        val lambda = (1.35 * attack / defense).coerceIn(0.2, 4.0)
        // Poisson por inversión
        var l = Math.exp(-lambda); var k = 0; var p = 1.0
        do { k++; p *= rng.nextDouble() } while (p > l)
        return k - 1
    }

    fun strength(c: Club) = c.squadQuality + c.prestige / 10.0

    /** Una jornada: emparejamientos aleatorios dentro de cada liga. Devuelve clubes actualizados. */
    fun playRound(clubs: List<Club>, rng: Random): Pair<List<Club>, List<MatchResult>> {
        val results = mutableListOf<MatchResult>()
        val updated = clubs.associateBy { it.id }.toMutableMap()
        clubs.groupBy { it.leagueId }.values.forEach { league ->
            val shuffled = league.shuffled(rng)
            for (i in 0 until shuffled.size - 1 step 2) {
                val h = shuffled[i]; val a = shuffled[i + 1]
                val hs = strength(h) * 1.08; val as_ = strength(a)
                val hg = goals(hs, as_, rng); val ag = goals(as_, hs, rng)
                results += MatchResult(h.id, a.id, hg, ag)
                updated[h.id] = record(updated.getValue(h.id), hg, ag)
                updated[a.id] = record(updated.getValue(a.id), ag, hg)
            }
        }
        return updated.values.toList() to results
    }

    private fun record(c: Club, gf: Int, ga: Int) = c.copy(
        played = c.played + 1, goalsFor = c.goalsFor + gf, goalsAgainst = c.goalsAgainst + ga,
        won = c.won + if (gf > ga) 1 else 0, drawn = c.drawn + if (gf == ga) 1 else 0, lost = c.lost + if (gf < ga) 1 else 0,
    )

    fun standings(league: List<Club>): List<Club> =
        league.sortedWith(compareByDescending<Club> { it.points }.thenByDescending { it.goalDiff }.thenByDescending { it.goalsFor })

    data class SeasonOutcome(
        val clubs: List<Club>,
        /** leagueId → campeón */
        val champions: Map<Long, Club>,
        val promoted: List<Club>,
        val relegated: List<Club>,
    )

    /**
     * Cierre de temporada: campeones (+título, +prestigio), Copa de Europa para el top-4 de cada 1ª división,
     * 3 ascensos y 3 descensos entre divisiones de cada país. Reinicia la clasificación.
     */
    fun endSeason(clubs: List<Club>, leagues: List<League>): SeasonOutcome {
        val byLeague = clubs.groupBy { it.leagueId }
        val champions = mutableMapOf<Long, Club>()
        val result = clubs.associateBy { it.id }.toMutableMap()
        val promoted = mutableListOf<Club>(); val relegated = mutableListOf<Club>()
        val leaguesByCountry = leagues.groupBy { it.country }

        for ((leagueId, list) in byLeague) {
            val table = standings(list)
            table.firstOrNull()?.let { champ ->
                champions[leagueId] = champ
                result[champ.id] = result.getValue(champ.id).let { it.copy(titles = it.titles + 1, prestige = (it.prestige + 3).coerceAtMost(99)) }
            }
            val league = leagues.first { it.id == leagueId }
            if (league.tier == 1) {
                table.forEachIndexed { i, c -> result[c.id] = result.getValue(c.id).copy(inChampions = i < 4) }
            }
        }
        for ((_, ls) in leaguesByCountry) {
            val sorted = ls.sortedBy { it.tier }
            for (i in 0 until sorted.size - 1) {
                val upper = sorted[i]; val lower = sorted[i + 1]
                val down = standings(byLeague[upper.id].orEmpty()).takeLast(3)
                val up = standings(byLeague[lower.id].orEmpty()).take(3)
                down.forEach { c ->
                    relegated += c
                    result[c.id] = result.getValue(c.id).copy(
                        leagueId = lower.id, tier = lower.tier, inChampions = false,
                        prestige = (c.prestige - 4).coerceAtLeast(3),
                        transferBudget = c.transferBudget / 2, wageBudget = c.wageBudget * 6 / 10,
                    )
                }
                up.forEach { c ->
                    promoted += c
                    result[c.id] = result.getValue(c.id).copy(
                        leagueId = upper.id, tier = upper.tier, prestige = (c.prestige + 4).coerceAtMost(95),
                        transferBudget = c.transferBudget * 2, wageBudget = c.wageBudget * 18 / 10,
                    )
                }
            }
        }
        val reset = result.values.map { it.copy(played = 0, won = 0, drawn = 0, lost = 0, goalsFor = 0, goalsAgainst = 0) }
        return SeasonOutcome(reset, champions, promoted, relegated)
    }

    /** Balón de Oro: mejor jugador del mundo por CA, forma, goles y prestigio del club. */
    fun ballonDor(players: List<Player>, clubs: Map<Long, Club>): Player? = players
        .filter { !it.retired && it.clubId != null }
        .maxByOrNull { p ->
            val c = clubs[p.clubId]
            p.ca * 1.0 + p.form / 5.0 + p.seasonGoals * 0.8 + (c?.prestige ?: 0) / 5.0 + (c?.titles ?: 0) * 0.5 + if (c?.inChampions == true) 5 else 0
        }

    /** Convocatorias: los 23 mejores por nacionalidad. Se usa cada verano de temporada par (Mundial/Eurocopa). */
    fun callUps(players: List<Player>): Set<Long> = players
        .filter { !it.retired && it.age <= 35 && it.clubId != null }
        .groupBy { it.country }
        .values.flatMap { list -> list.sortedByDescending { it.ca + it.form / 10 }.take(23) }
        .map { it.id }.toSet()

    fun isTournamentSummer(season: Int) = season % 2 == 0

    /**
     * Bajas por lesión en clubes de la IA (determinista, cambia cada 4 semanas): ~1 de cada 8 clubes necesita
     * cubrir un puesto. Ahí colocas a tus agentes libres durante la temporada.
     */
    fun injuryNeed(club: Club, season: Int, week: Int): Position? {
        val h = ((club.id * 31 + season * 17 + week / 4) * 2654435761L).let { (it ushr 7) and 0xFFFF }
        return if (h % 8 == 0L) Position.entries[((h / 8) % Position.entries.size).toInt()] else null
    }

    /** Valor mínimo esperado de CA por división (para generar sustitutos de retirados). */
    fun meanCa(tier: Int) = when (tier) { 1 -> 130; 2 -> 100; 3 -> 75; else -> 45 }

    fun roundGoalsAvg(results: List<MatchResult>) = if (results.isEmpty()) 0.0 else results.sumOf { it.homeGoals + it.awayGoals } / results.size.toDouble()

    fun percent(v: Double) = (v * 100).roundToInt()
}
