package com.agentemanager.core.gen

import com.agentemanager.core.model.Club
import com.agentemanager.core.model.Country
import com.agentemanager.core.model.League
import com.agentemanager.core.model.Player
import com.agentemanager.core.model.Position
import com.agentemanager.core.model.Valuation
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.random.Random

data class World(
    val leagues: List<League>,
    val clubs: List<Club>,
    val players: List<Player>,
)

/**
 * Generador procedural del mundo: 5 países × 4 divisiones (de la máxima categoría a la regional/juvenil),
 * clubes con presupuesto y prestigio según la división y plantillas completas con atributos deportivos,
 * psicológicos y comerciales. Determinista para una misma semilla.
 */
class WorldGenerator(seed: Long) {
    private val rng = Random(seed)
    private var nextLeagueId = 1L
    private var nextClubId = 1L
    private var nextPlayerId = 1L

    private val squadTemplate = listOf(
        Position.GK, Position.GK,
        Position.DF, Position.DF, Position.DF, Position.DF, Position.DF, Position.DF,
        Position.MF, Position.MF, Position.MF, Position.MF, Position.MF, Position.MF,
        Position.FW, Position.FW, Position.FW, Position.FW,
    )

    fun generate(startingClients: Int = 3, homeCountry: Country = Country.SPAIN, freeAgents: Int = 120): World {
        val leagues = mutableListOf<League>()
        val clubs = mutableListOf<Club>()
        val players = mutableListOf<Player>()

        for (country in Country.entries) {
            val towns = Names.towns.getValue(country).shuffled(rng).toMutableList()
            Names.leagueNames.getValue(country).forEachIndexed { idx, leagueName ->
                val tier = idx + 1
                val league = League(nextLeagueId++, country, leagueName, tier)
                leagues += league
                repeat(Names.clubsPerTier[idx]) {
                    val town = towns.removeAt(0)
                    val club = makeClub(league, country, town)
                    clubs += club
                    squadTemplate.forEach { pos -> players += makePlayer(country, pos, club) }
                }
            }
        }

        // Agentes libres (sin club)
        repeat(freeAgents) {
            val country = Country.entries[rng.nextInt(Country.entries.size)]
            val tier = rng.nextInt(2, 5)
            val ca = caForTier(tier)
            players += basePlayer(country, Position.entries[rng.nextInt(4)], ca, ageFor(tier), null, 0, 0, tier)
        }

        // Tus primeros clientes: juveniles de categoría regional con contratos precarios.
        val regionalLeague = leagues.first { it.country == homeCountry && it.tier == 4 }
        val regionalClubIds = clubs.filter { it.leagueId == regionalLeague.id }.map { it.id }.toSet()
        val candidates = players.withIndex()
            .filter { it.value.clubId in regionalClubIds && it.value.age <= 19 }
            .shuffled(rng)
            .take(startingClients)
        candidates.forEach { (i, p) ->
            players[i] = p.copy(isClient = true, agentFeePct = 8, pa = (p.pa + rng.nextInt(10, 40)).coerceAtMost(190))
        }

        return World(leagues, clubs, players)
    }

    private fun makeClub(league: League, country: Country, town: String): Club {
        val pattern = Names.clubPatterns.getValue(country).let { it[rng.nextInt(it.size)] }
        val tier = league.tier
        val prestige = when (tier) {
            1 -> rng.nextInt(55, 96); 2 -> rng.nextInt(35, 60); 3 -> rng.nextInt(18, 40); else -> rng.nextInt(5, 22)
        }
        val (budget, wages) = when (tier) {
            1 -> rng.nextLong(8_000_000, 160_000_000) to rng.nextLong(30_000_000, 260_000_000)
            2 -> rng.nextLong(800_000, 12_000_000) to rng.nextLong(4_000_000, 28_000_000)
            3 -> rng.nextLong(50_000, 1_200_000) to rng.nextLong(800_000, 4_500_000)
            else -> rng.nextLong(0, 60_000) to rng.nextLong(80_000, 450_000)
        }
        // Clubes con más prestigio tienen más dinero y mejor plantilla
        val p = prestige / 100.0
        val quality = (caForTierMean(tier) + (p - 0.5) * 30).roundToInt()
        return Club(
            id = nextClubId++, name = pattern.format(town), leagueId = league.id, tier = tier, country = country,
            prestige = prestige, transferBudget = (budget * (0.6 + p)).roundToLong(), wageBudget = (wages * (0.6 + p)).roundToLong(),
            squadQuality = quality,
        )
    }

    private fun makePlayer(country: Country, pos: Position, club: Club): Player {
        val ca = (club.squadQuality + rng.nextGaussian() * 12).roundToInt().coerceIn(15, 195)
        // 15% de jugadores extranjeros
        val nat = if (rng.nextDouble() < 0.15) Country.entries[rng.nextInt(Country.entries.size)] else country
        val age = ageFor(club.tier)
        val salary = (Valuation.fairSalary(ca, club.tier) * (0.7 + rng.nextDouble() * 0.6)).roundToLong()
        return basePlayer(nat, pos, ca, age, club.id, salary, rng.nextInt(1, 5), club.tier)
    }

    private fun basePlayer(country: Country, pos: Position, ca: Int, age: Int, clubId: Long?, salary: Long, years: Int, tier: Int): Player {
        val growthRoom = when {
            age <= 18 -> rng.nextInt(20, 90)
            age <= 21 -> rng.nextInt(10, 60)
            age <= 24 -> rng.nextInt(0, 30)
            age <= 27 -> rng.nextInt(0, 10)
            else -> 0
        }
        val first = Names.firstNames.getValue(country).let { it[rng.nextInt(it.size)] }
        val last = Names.lastNames.getValue(country).let { it[rng.nextInt(it.size)] }
        val marketBase = (ca / 15.0 + rng.nextGaussian() * 3).roundToInt()
        val p = Player(
            id = nextPlayerId++, firstName = first, lastName = last, age = age, country = country, position = pos,
            ca = ca, pa = (ca + growthRoom).coerceAtMost(200),
            form = rng.nextInt(45, 80), morale = rng.nextInt(45, 80),
            ambition = attr(), loyalty = attr(), professionalism = attr(), temperament = attr(),
            marketability = marketBase.coerceIn(1, 20),
            clubId = clubId, salary = salary, contractYearsLeft = years,
            mediaExposure = (5 + (5 - tier) * 10 + rng.nextInt(0, 15)).coerceIn(0, 100),
        )
        return p.copy(releaseClause = if (clubId != null) (p.marketValue * (1.5 + rng.nextDouble() * 2)).roundToLong() else 0)
    }

    private fun attr() = (10 + rng.nextGaussian() * 4).roundToInt().coerceIn(1, 20)

    private fun ageFor(tier: Int) = if (tier == 4) rng.nextInt(16, 22) else rng.nextInt(18, 35)

    private fun caForTierMean(tier: Int) = when (tier) { 1 -> 130; 2 -> 100; 3 -> 75; else -> 45 }

    private fun caForTier(tier: Int) = (caForTierMean(tier) + rng.nextGaussian() * 12).roundToInt().coerceIn(15, 190)

    private fun Random.nextGaussian(): Double {
        // Box–Muller
        val u1 = nextDouble().coerceAtLeast(1e-9)
        val u2 = nextDouble()
        return kotlin.math.sqrt(-2.0 * kotlin.math.ln(u1)) * kotlin.math.cos(2.0 * Math.PI * u2)
    }
}
