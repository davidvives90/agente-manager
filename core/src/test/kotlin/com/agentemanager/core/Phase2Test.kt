package com.agentemanager.core

import com.agentemanager.core.engine.*
import com.agentemanager.core.gen.WorldGenerator
import com.agentemanager.core.model.*
import kotlin.random.Random
import kotlin.test.*

class Phase2Test {
    private val world = WorldGenerator(7).generate()
    private val agent = AgentProfile("Ana", "Ruiz", Country.SPAIN, 30, Background.EX_PLAYER)
    private val agency = Agency.create("Test", agent)

    @Test fun scoutingRangesNarrowWithLevelAndKnowledge() {
        val p = world.players.first { it.age <= 19 && !it.isClient }
        val novice = ScoutingEngine.report(p, agency)
        val elite = ScoutingEngine.report(p.copy(scoutKnowledge = 90), agency.copy(scouts = 5))
        assertTrue(elite.pa.width < novice.pa.width, "elite ${elite.pa} novice ${novice.pa}")
        assertTrue(novice.pa.width >= 20)
        assertTrue(elite.pa.width >= 1, "nunca exacto antes de la madurez")
        // A nivel élite el rango contiene el valor real
        assertTrue(elite.pa.contains(p.pa) || kotlin.math.abs(elite.pa.mid - p.pa) <= 3)
    }

    @Test fun scoutBackgroundIsMorePrecise() {
        val p = world.players.first { it.age <= 19 && !it.isClient }
        val scoutAgency = Agency.create("S", agent.copy(background = Background.SCOUT))
        assertTrue(ScoutingEngine.halfWidth(p, scoutAgency, false) < ScoutingEngine.halfWidth(p, agency, false))
    }

    @Test fun worldHasPersonalitiesEnvironmentsRivals() {
        assertEquals(5, world.rivals.size)
        assertTrue(world.players.map { it.personality }.toSet().size == 18)
        assertTrue(world.players.map { it.environment }.toSet().size == 4)
        assertTrue(world.players.any { it.rivalAgencyId != null })
        assertTrue(world.players.any { it.trait == HiddenTrait.LATE_BLOOMER })
    }

    @Test fun homebodyResistsMovingAbroad() {
        val p = world.players.first { it.clubId != null && it.country == Country.SPAIN && it.ca in 60..110 }
            .copy(personality = Personality.HOMEBODY)
        val current = world.clubs.first { it.id == p.clubId }
        val abroad = world.clubs.first { it.country == Country.ENGLAND && it.prestige <= current.prestige + 5 }
        val home = world.clubs.first { it.country == Country.SPAIN && it.id != current.id && it.prestige <= current.prestige + 5 }
        val t = Terms(p.salary, 3, 0, 0, 50, 1_000_000, 0, 6, 0)
        assertTrue(PlayerDecision.appeal(p, abroad, t, current) < PlayerDecision.appeal(p, home, t, current))
        // el argumento de "calidad de vida" encaja mejor que "aventura" con un casero
        assertTrue(PlayerDecision.argumentFit(PlayerArgument.HOME_COMFORT, p, home, current) >
            PlayerDecision.argumentFit(PlayerArgument.ADVENTURE, p, abroad, current))
    }

    @Test fun trapBonusIsCheapForClub() {
        val e = NegotiationEngine(Random(1))
        val normal = Terms(1_000_000, 3, 0, 500_000, 50, 10_000_000, 0, 5, 0)
        val trap = normal.copy(bonusProbability = 5)
        assertTrue(e.packageCost(trap, 1_000_000) < e.packageCost(normal, 1_000_000))
        assertTrue(trap.isTrapBonus)
    }

    @Test fun deadlinePanicRaisesLimitsAfter18h() {
        val e = NegotiationEngine(Random(3))
        val p = world.players.first { it.clubId != null && it.ca >= 100 }
        val buyer = world.clubs.filter { it.tier == 1 }.minByOrNull { it.squadQuality }!!
        val dd = agency.copy(dayOrWeek = 15, hour = 19)
        val s = e.open(1, NegotiationKind.FREE_AGENT, p.copy(clubId = null), buyer, null, dd)
        val after = e.apply(s, AgentMove.Tactic(PressureTactic.STRATEGIC_CLAUSE), NegotiationContext(p.copy(clubId = null), dd, buyer, null))
        assertTrue(after.panicApplied || s.need < 0.95)
    }

    @Test fun marketingOverloadAndOffers() {
        val p = world.players.first { it.charisma >= 60 }.copy(personality = Personality.SHY)
        val deals = List(3) { SponsorDeal(playerId = p.id, brand = "X", category = SponsorCategory.BOOTS, tier = SponsorTier.GLOBAL, annualValue = 1, yearsLeft = 1, weeklyHours = 3) }
        assertTrue(MarketingEngine.overload(p, deals) > 0)
        val rebel = p.copy(personality = Personality.REBEL)
        repeat(20) {
            val o = MarketingEngine.offer(rebel, 1, agency, Random(it))
            if (o != null) assertFalse(o.category.traditional, "un rebelde no hace anuncios tradicionales")
        }
    }

    @Test fun environmentCatalogHasTenPlusEvents() {
        assertTrue(EnvironmentEvents.catalog.size >= 10)
        val p = world.players.first().copy(environment = Environment.TOXIC, personality = Personality.PARTY_ANIMAL, agentSatisfaction = 30)
        val ctx = EventContext(p, world.clubs.first(), agency, emptyList(), Random(5))
        val built = EnvironmentEvents.catalog.filter { it.weight(ctx) > 0 }.map { it.build(ctx) }
        assertTrue(built.size >= 4)
        built.forEach { assertTrue(it.choices.isNotEmpty()) }
    }

    @Test fun leagueSimulationAndSeasonEnd() {
        var clubs = world.clubs
        val rng = Random(9)
        repeat(32) { clubs = WorldSim.playRound(clubs, rng).first }
        assertTrue(clubs.all { it.played > 0 })
        val out = WorldSim.endSeason(clubs, world.leagues)
        assertEquals(20, out.champions.size)
        assertEquals(5 * 3 * 3, out.promoted.size)
        assertEquals(5 * 4, out.clubs.count { it.inChampions })
        assertTrue(out.clubs.all { it.played == 0 })
        // cada liga mantiene su tamaño
        val sizes = out.clubs.groupBy { it.leagueId }.mapValues { it.value.size }
        assertEquals(world.clubs.groupBy { it.leagueId }.mapValues { it.value.size }, sizes)
    }

    @Test fun ballonDorAndCallUps() {
        val clubs = world.clubs.associateBy { it.id }
        assertNotNull(WorldSim.ballonDor(world.players, clubs))
        assertEquals(5 * 23, WorldSim.callUps(world.players).size)
    }

    @Test fun achievementsUnlockOnce() {
        assertTrue(Achievements.all.size >= 25)
        val sig = Signal.DealClosed(NegotiationKind.TRANSFER, 60_000_000, 0, 0, 23, 1, 0, 1, false)
        val (first, counters) = Achievements.evaluate(sig, Achievements.Progress(emptySet(), emptyMap()))
        val ids = first.map { it.id }
        assertTrue("DEADLINE_KING" in ids && "FIRST_DEAL" in ids && "BIG_FISH" in ids)
        val (second, _) = Achievements.evaluate(sig, Achievements.Progress(ids.toSet(), counters))
        assertTrue(second.none { it.id == "FIRST_DEAL" })
        var c = emptyMap<String, Int>(); var unlocked = emptyList<Achievement>()
        repeat(5) { val r = Achievements.evaluate(Signal.LeakSuccess, Achievements.Progress(emptySet(), c)); c = r.second; unlocked = r.first }
        assertTrue(unlocked.any { it.id == "BLUFF_MASTER" })
    }

    @Test fun lateBloomerExplodesAt23() {
        val club = world.clubs.first { it.tier == 2 }
        val p = world.players.first().copy(age = 22, ca = 80, pa = 110, trait = HiddenTrait.LATE_BLOOMER, seasonMinutes = 2400, professionalism = 15)
        val normal = p.copy(trait = HiddenTrait.NONE)
        var lb = p; var nm = normal
        repeat(3) { lb = PlayerDevelopment.endOfSeason(lb, club, Random(1)); nm = PlayerDevelopment.endOfSeason(nm, club, Random(1)) }
        assertTrue(lb.ca > nm.ca, "tardío ${lb.ca} vs normal ${nm.ca}")
    }

    /**
     * Balance: la cafetería cuesta 150 €/semana y se empieza con 4.000 €: hay margen para ~2 meses sin ingresos.
     */
    @Test fun earlyEconomyHasNoForcedBankruptcy() {
        val start = Agency.create("A", AgentProfile("A", "B", Country.SPAIN, 30, Background.EX_PLAYER))
        assertEquals(4_000L, start.money)
        assertEquals(150L, Economy.weeklyCosts(start))
        assertTrue(start.money / Economy.weeklyCosts(start) >= 8)
        val shared = agency.copy(officeLevel = 2)
        val yearly = Economy.weeklyCosts(shared) * 32
        assertTrue(yearly < 15_000, "despacho compartido asumible: $yearly")
        assertTrue(EventSimulator(Random(1)).maxLoan(agency) >= 40_000)
    }

    @Test fun poachingChances() {
        val p = world.players.first { it.rivalAgencyId != null }.copy(agentSatisfaction = 10, loyalty = 5)
        val happy = p.copy(agentSatisfaction = 90)
        assertTrue(ScoutingEngine.poachChance(p, agency, 50, 5) > ScoutingEngine.poachChance(happy, agency, 50, 5))
        val rival = world.rivals.first()
        assertEquals(0.0, RivalEngine.poachChance(happy.copy(isClient = true), rival, agency))
    }
}
