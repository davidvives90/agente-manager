package com.agentemanager.core.gen

import com.agentemanager.core.engine.RivalEngine
import com.agentemanager.core.model.*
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
    val rivals: List<RivalAgency>,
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

    private fun pickRival(p: Player): Int = when {
        p.ca >= 130 -> if (rng.nextDouble() < 0.5) 0 else if (rng.nextDouble() < 0.5) 2 else 3
        p.age <= 21 -> if (rng.nextDouble() < 0.6) 1 else 4
        else -> rng.nextInt(5)
    }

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

        // Agencias rivales: representan a buena parte de los jugadores profesionales
        val rivals = RivalEngine.generate()
        for (i in players.indices) {
            val p = players[i]
            val chance = when { p.ca >= 120 -> 0.85; p.ca >= 90 -> 0.6; p.ca >= 60 -> 0.3; else -> 0.08 }
            if (rng.nextDouble() < chance) {
                val r = rivals[pickRival(p)]
                players[i] = p.copy(rivalAgencyId = r.id, agentSatisfaction = rng.nextInt(15, 95))
            }
        }

        // Tus primeros objetivos (no clientes): juveniles regionales ya apuntados en tu lista, sin agente.
        // Uno de ellos, sin club, para poder trabajarlo con el mercado cerrado.
        val regionalLeague = leagues.first { it.country == homeCountry && it.tier == 4 }
        val regionalClubIds = clubs.filter { it.leagueId == regionalLeague.id }.map { it.id }.toSet()
        val candidates = players.withIndex()
            .filter { it.value.clubId in regionalClubIds && it.value.age <= 19 }
            .shuffled(rng)
            .take(startingClients)
        candidates.forEachIndexed { n, (i, p) ->
            var q = p.copy(
                pa = (p.pa + rng.nextInt(10, 40)).coerceAtMost(190), rivalAgencyId = null, shortlisted = true, scoutKnowledge = 10,
                clubId = if (n == 0) null else p.clubId, salary = if (n == 0) 0 else p.salary,
                contractYearsLeft = if (n == 0) 0 else p.contractYearsLeft, releaseClause = if (n == 0) 0 else p.releaseClause,
            )
            // Que se puedan ver y fichar desde una cafetería (valor ≤ 200 k€)
            while (q.marketValue > 200_000 && q.pa > q.ca + 5) q = q.copy(pa = q.pa - 5)
            players[i] = q
        }

        return World(leagues, clubs, players, rivals)
    }

    /** Genera un juvenil nuevo (sustituto de retirados o amateur de unas pruebas). */
    fun makeYouth(id: Long, country: Country, clubId: Long?, tier: Int, amateur: Boolean = false): Player {
        nextPlayerId = id
        val ca = if (amateur) rng.nextInt(20, 40) else (WorldSimMean.ca(tier) - 25 + rng.nextInt(-8, 9)).coerceIn(15, 160)
        val age = if (amateur) rng.nextInt(16, 19) else rng.nextInt(16, 19)
        val salary = if (clubId == null) 0 else Valuation.fairSalary(ca, tier)
        return basePlayer(country, Position.entries[rng.nextInt(4)], ca, age, clubId, salary, if (clubId == null) 0 else rng.nextInt(1, 4), tier)
            .copy(rivalAgencyId = null, agentSatisfaction = 60)
    }

    private object WorldSimMean { fun ca(tier: Int) = when (tier) { 1 -> 130; 2 -> 100; 3 -> 75; else -> 45 } }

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
            directorStyle = DirectorStyle.entries[rng.nextInt(DirectorStyle.entries.size)],
            inChampions = tier == 1 && prestige >= 80,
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
        val charisma = (ca / 3.0 + (5 - tier) * 4 + rng.nextGaussian() * 10).roundToInt().coerceIn(1, 100)
        val personality = Personality.entries[rng.nextInt(Personality.entries.size)]
        val envRoll = rng.nextDouble()
        val environment = when {
            envRoll < 0.35 -> Environment.FAMILY
            envRoll < 0.55 -> Environment.PROFESSIONAL
            envRoll < 0.75 -> Environment.SOLITARY
            else -> Environment.TOXIC
        }
        val traitRoll = rng.nextDouble()
        val trait = when {
            age <= 21 && traitRoll < 0.08 -> HiddenTrait.LATE_BLOOMER
            traitRoll < 0.15 -> HiddenTrait.GLASS
            age <= 21 && traitRoll < 0.21 -> HiddenTrait.EARLY_PEAK
            else -> HiddenTrait.NONE
        }
        val prof = when (personality) {
            Personality.MODEL_PRO, Personality.OBSESSIVE -> 16 + rng.nextInt(5)
            Personality.PARTY_ANIMAL, Personality.CONFORMIST -> 3 + rng.nextInt(7)
            else -> attr()
        }
        val temper = if (personality == Personality.VOLATILE) 15 + rng.nextInt(6) else attr()
        val loyal = if (personality == Personality.LOYAL) 16 + rng.nextInt(5) else if (personality == Personality.MERCENARY) 1 + rng.nextInt(5) else attr()
        val ambitious = if (personality == Personality.AMBITIOUS) 16 + rng.nextInt(5) else attr()
        val p = Player(
            id = nextPlayerId++, firstName = first, lastName = last, age = age, country = country, position = pos,
            ca = ca, pa = (ca + growthRoom).coerceAtMost(200),
            form = rng.nextInt(45, 80), morale = rng.nextInt(45, 80),
            ambition = ambitious, loyalty = loyal, professionalism = prof, temperament = temper,
            charisma = charisma, personality = personality, environment = environment, trait = trait,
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
