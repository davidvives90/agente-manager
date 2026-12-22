package com.agentemanager.core

import com.agentemanager.core.engine.*
import com.agentemanager.core.gen.WorldGenerator
import com.agentemanager.core.model.*
import kotlin.test.*

/** v0.4: tutorial, cartera por tipos, pruebas para promesas y reuniones con el míster. */
class Phase4Test {
    private val world = WorldGenerator(11).generate()
    private val agency = Agency.create("Test", AgentProfile("A", "B", Country.SPAIN, 30, Background.EX_PLAYER))
    private val clubs = world.clubs.associateBy { it.id }

    @Test fun tutorialWalksAllStepsAndEnds() {
        var step = Tutorial.FIRST
        for (s in Tutorial.Step.entries) {
            assertEquals(s, Tutorial.step(step))
            assertEquals(step, Tutorial.after(step, Tutorial.Step.entries[(s.ordinal + 1) % Tutorial.total]).takeIf { s.ordinal + 1 < Tutorial.total } ?: step)
            step = Tutorial.after(step, s)
        }
        assertEquals(0, step)
        assertNull(Tutorial.step(0))
    }

    @Test fun cafeHasSixSlotsSplitByType() {
        assertEquals(4, agency.slotsFor(ClientType.PROMESA))
        assertEquals(2, agency.slotsFor(ClientType.PROFESIONAL))
        assertEquals(6, agency.maxClients)
        val kid = world.players.first { it.age <= 19 && it.clubId == null }
        assertEquals(ClientType.PROMESA, ClientType.of(kid, null))
        val pro = world.players.first { it.age >= 25 && clubs[it.clubId]?.tier == 1 }
        assertEquals(ClientType.PROFESIONAL, ClientType.of(pro, 1))
    }

    @Test fun startingProspectsCanBeWorkedWithMarketClosed() {
        val prospects = world.players.filter { it.shortlisted }
        val acc = ScoutingEngine.access(agency)
        prospects.forEach { p ->
            val tier = clubs[p.clubId]?.tier
            assertTrue(Trials.available(p, tier), "${p.fullName} debería ser promesa")
            assertTrue(ScoutingEngine.visible(p, tier, acc), "${p.fullName} debería verse desde la cafetería: tier $tier valor ${p.marketValue} ca ${p.ca} pa ${p.pa} edad ${p.age}")
            val trialClubs = world.clubs.filter { Trials.suitable(p, it) }
            assertTrue(trialClubs.size >= 3, "${p.fullName} (CA ${p.ca}) tiene pocas pruebas posibles: ${trialClubs.size}")
            trialClubs.forEach { c -> assertTrue(Trials.chance(p, c, agency) in 0.1..0.85) }
        }
    }

    @Test fun coachMeetingChanceIsBounded() {
        val p = world.players.first { it.clubId != null }
        world.clubs.take(50).forEach { assertTrue(Network.coachMeetingChance(p, it, agency) in 0.15..0.9) }
    }

    @Test fun roadmapSuggestsProspectsWhenEmpty() {
        val t = Roadmap.tasks(agency, emptyList(), clubs, 0, 0, emptyList())
        assertEquals(Roadmap.Target.MARKET, t.first().target)
    }
}
