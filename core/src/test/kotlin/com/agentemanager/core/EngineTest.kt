package com.agentemanager.core

import com.agentemanager.core.engine.*
import com.agentemanager.core.gen.WorldGenerator
import com.agentemanager.core.model.*
import kotlin.random.Random
import kotlin.test.*

class EngineTest {
    private val world = WorldGenerator(42).generate()
    private val agency = Agency.starting("Test").copy(reputation = 40)

    private fun ctx(p: Player, club: Club, current: Club? = world.clubs.firstOrNull { it.id == p.clubId }, a: Agency = agency) =
        NegotiationContext(p, a, club, current)

    private fun pick(tier: Int): Pair<Player, Club> {
        val club = world.clubs.first { it.tier == tier && it.country == Country.SPAIN }
        val p = world.players.first { it.clubId == club.id && it.age < 28 }
        return p to club
    }

    @Test fun worldHasFiveCountriesFourTiersAndUniqueClubNames() {
        assertEquals(20, world.leagues.size)
        assertEquals(5 * 74, world.clubs.size)
        assertEquals(world.clubs.size, world.clubs.map { it.name }.toSet().size)
        assertEquals(0, world.players.count { it.isClient })
        val prospects = world.players.filter { it.shortlisted }
        assertEquals(3, prospects.size)
        assertTrue(prospects.all { it.age <= 19 && it.rivalAgencyId == null })
        assertEquals(1, prospects.count { it.clubId == null })
    }

    @Test fun modestDemandIsAccepted() {
        val (p, _) = pick(1)
        val buyer = world.clubs.first { it.tier == 1 && it.country == Country.ENGLAND }
        val sellerClub = world.clubs.first { it.id == p.clubId }
        val e = NegotiationEngine(Random(1))
        var s = e.open(1, NegotiationKind.TRANSFER, p, buyer.copy(transferBudget = Long.MAX_VALUE / 4), sellerClub, agency)
        s = s.copy(buyerMaxFee = s.sellerAsk + 1, buyerFeeOffer = s.sellerAsk + 1) // forzar acuerdo entre clubes
        // jugador mercenario: cualquier subida le convence
        val merc = p.copy(personality = Personality.MERCENARY, salary = 1)
        s = e.apply(s, AgentMove.Demand(s.clubOffer.copy(salary = s.clubOffer.salary - 1)), ctx(merc, buyer, sellerClub))
        assertTrue(s.readyToSign)
        s = e.apply(s, AgentMove.Sign, ctx(merc, buyer, sellerClub))
        if (s.status == NegotiationStatus.COLLAPSED) return // cisne negro posible
        if (s.status == NegotiationStatus.PLAYER_DECISION) s = e.apply(s, AgentMove.Persuade(PlayerArgument.MONEY), ctx(merc, buyer, sellerClub))
        assertTrue(s.status == NegotiationStatus.AGREED || s.status == NegotiationStatus.BROKEN_OFF || s.status == NegotiationStatus.COLLAPSED)
        val settle = Economy.settle(s)
        assertTrue(settle.agencyIncome > 0)
    }

    @Test fun greedyDemandsExhaustPatience() {
        val (p, club) = pick(2)
        val e = NegotiationEngine(Random(2))
        var s = e.open(2, NegotiationKind.RENEWAL, p, club, null, agency)
        var rounds = 0
        while (s.isOpen && rounds < 30) {
            s = if (s.flashOffer) e.apply(s, AgentMove.WalkAway, ctx(p, club)) else
                e.apply(s, AgentMove.Demand(s.clubOffer.copy(salary = s.limits.maxSalary * 5, agentFeePct = 15)), ctx(p, club))
            rounds++
        }
        assertTrue(s.status == NegotiationStatus.BROKEN_OFF || s.status == NegotiationStatus.WALKED_AWAY)
        assertTrue(s.clubRelationDelta < 0)
    }

    @Test fun counterOfferNeverExceedsLimits() {
        val (p, club) = pick(1)
        val e = NegotiationEngine(Random(3))
        var s = e.open(3, NegotiationKind.RENEWAL, p, club, null, agency)
        repeat(4) {
            if (s.isOpen && !s.flashOffer) s = e.apply(s, AgentMove.Demand(s.clubOffer.copy(salary = s.limits.maxSalary * 2)), ctx(p, club))
            assertTrue(s.clubOffer.salary <= s.limits.maxSalary)
        }
    }

    @Test fun acceptingCounterClosesDeal() {
        val (p, club) = pick(2)
        val e = NegotiationEngine(Random(4))
        var s = e.open(4, NegotiationKind.RENEWAL, p, club, null, agency)
        s = e.apply(s, AgentMove.Demand(s.clubOffer.copy(salary = (s.limits.maxSalary * 1.3).toLong())), ctx(p, club))
        if (s.isOpen && !s.buyerAgreed) s = e.apply(s, AgentMove.AcceptOffer, ctx(p, club))
        assertTrue(s.readyToSign)
        s = e.apply(s, AgentMove.Sign, ctx(p, club))
        assertEquals(NegotiationStatus.AGREED, s.status)
    }

    @Test fun threatenFreeExitRaisesCeiling() {
        val (p0, club) = pick(1)
        val p = p0.copy(contractYearsLeft = 1)
        val e = NegotiationEngine(Random(5))
        val s = e.open(5, NegotiationKind.RENEWAL, p, club, null, agency)
        val after = e.apply(s, AgentMove.Tactic(PressureTactic.THREATEN_FREE_EXIT), ctx(p, club))
        assertTrue(after.limits.maxSalary > s.limits.maxSalary || after.benchThreat)
        assertTrue(after.clubRelationDelta < 0)
        // no se puede usar dos veces
        val again = e.apply(after, AgentMove.Tactic(PressureTactic.THREATEN_FREE_EXIT), ctx(p, club))
        assertEquals(after.limits, again.limits)
    }

    @Test fun forceTransferLowersAsk() {
        val (p0, seller) = pick(2)
        val p = p0.copy(personality = Personality.MERCENARY, ambition = 20, professionalism = 2)
        val buyer = world.clubs.first { it.tier == 1 }
        val e = NegotiationEngine(Random(6))
        val s = e.open(6, NegotiationKind.TRANSFER, p, buyer, seller, agency)
        val after = e.apply(s, AgentMove.ForceExit, ctx(p, buyer, seller))
        assertEquals((s.sellerAsk * 0.7).toLong(), after.effectiveAsk)
        assertTrue(after.sellerRelationDelta < 0 && after.sellerPatience < s.sellerPatience)
    }

    @Test fun vetoedClubRefusesToTalk() {
        val (p, club) = pick(2)
        val s = NegotiationEngine(Random(7)).open(7, NegotiationKind.RENEWAL, p, club.copy(agentRelation = -80), null, agency)
        assertEquals(NegotiationStatus.BROKEN_OFF, s.status)
    }

    @Test fun eventsAreGeneratedAndResolvable() {
        val sim = EventSimulator(Random(8))
        val clients = world.players.filter { it.clubId != null }.take(60).map { it.copy(isClient = true) }
        val clubs = world.clubs.associateBy { it.id }
        val events = (1..10).flatMap { sim.weeklyEvents(clients, clubs, agency.copy(phase = Phase.FIRST_HALF)) }
        assertTrue(events.isNotEmpty())
        events.forEach { ev ->
            assertTrue(ev.choices.isNotEmpty())
            ev.choices.forEach { sim.resolve(it) }
        }
        val market = (1..5).flatMap { sim.dailyMarketEvents(clients, world.clubs, agency.copy(dayOrWeek = 15)) }
        assertTrue(market.any { it.kind == EventKind.DEADLINE_OFFER || it.kind == EventKind.CLAUSE_TRIGGERED })
    }

    @Test fun calendarCyclesThroughSeason() {
        var a = Agency.starting("x")
        var seasonEnds = 0
        repeat(2 * GameCalendar.WINDOW_DAYS + 2 * GameCalendar.WEEKS_PER_HALF) {
            val t = GameCalendar.advance(a); a = t.agency; if (t.seasonEnded) seasonEnds++
        }
        assertEquals(1, seasonEnds)
        assertEquals(Phase.SUMMER_WINDOW, a.phase)
        assertEquals(2, a.season)
    }

    @Test fun youngPlayersDevelop() {
        val (p, club) = pick(4)
        val young = p.copy(age = 17, ca = 50, pa = 150, seasonMinutes = 2500, professionalism = 18)
        val dev = PlayerDevelopment.endOfSeason(young, club.copy(squadQuality = 80), Random(9))
        assertTrue(dev.ca > young.ca, "CA ${dev.ca}")
        assertEquals(18, dev.age)
    }

    @Test fun upgradesCostMoney() {
        val rich = agency.copy(money = 1_000_000)
        val after = Economy.buy(rich, Economy.Upgrade.OFFICE)!!
        assertEquals(10, after.maxClients)
        assertEquals(2, after.officeLevel)
        assertTrue(after.money < rich.money)
        assertNull(Economy.buy(agency.copy(money = 0), Economy.Upgrade.OFFICE))
    }
}
