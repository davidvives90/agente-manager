package com.agentemanager.core

import com.agentemanager.core.engine.*
import com.agentemanager.core.gen.WorldGenerator
import com.agentemanager.core.model.*
import kotlin.random.Random
import kotlin.test.*

/** v0.3: negociación en 3 frentes, scouting por prestigio, economía inicial y hoja de ruta. */
class Phase3Test {
    private val world = WorldGenerator(7).generate()
    private val agency = Agency.create("Test", AgentProfile("A", "B", Country.SPAIN, 30, Background.EX_PLAYER))
    private val clubs = world.clubs.associateBy { it.id }

    /** Flujo "bien gestionado" en divisiones bajas: aceptar términos, desbloquear la salida y firmar. */
    private fun managedDeal(seed: Int, p0: Player, seller: Club, buyer: Club): NegotiationState {
        val e = NegotiationEngine(Random(seed))
        val p = p0.copy(agentSatisfaction = 70, injuredWeeks = 0)
        val c = NegotiationContext(p, agency, buyer, seller)
        var s = e.open(seed.toLong(), NegotiationKind.TRANSFER, p, buyer, seller, agency)
        s = e.apply(s, AgentMove.AcceptOffer, c)
        if (e.roleCredible(SquadRole.STARTER, c)) s = e.apply(s, AgentMove.SetRole(SquadRole.STARTER), c)
        if (!s.buyerAgreed) s = e.apply(s, AgentMove.AcceptOffer, c)
        if (!s.sellerOk && e.loanAcceptable(s, c)) s = e.apply(s, AgentMove.RequestLoan, c)
        if (!s.sellerOk) s = e.apply(s, AgentMove.SellOn(25), c)
        if (!s.sellerOk) s = e.apply(s, AgentMove.WaiveBonus, c)
        repeat(3) { if (!s.sellerOk && s.isOpen) s = e.apply(s, AgentMove.AskBuyerRaise, c) }
        if (!s.sellerOk && s.isOpen) s = e.apply(s, AgentMove.SalaryForFee, c)
        if (!s.sellerOk && s.isOpen) s = e.apply(s, AgentMove.ForceExit, c)
        if (s.isOpen) s = e.apply(s, AgentMove.Sign, c)
        for (arg in PlayerArgument.entries.sortedByDescending { e.persuasionChance(s, it, c) }) {
            if (s.status == NegotiationStatus.PLAYER_DECISION) s = e.apply(s, AgentMove.Persuade(arg), c)
            if (s.isOpen && s.readyToSign) s = e.apply(s, AgentMove.Sign, c)
        }
        return s
    }

    @Test fun wellManagedLowerDivisionDealsMostlyClose() {
        val candidates = world.players.filter { p ->
            val club = clubs[p.clubId] ?: return@filter false
            club.tier >= 3 && p.age < 30 && !p.isClient
        }.shuffled(Random(3)).take(120)
        var closed = 0
        var total = 0
        candidates.forEachIndexed { i, p ->
            val seller = clubs.getValue(p.clubId!!)
            val buyer = world.clubs.filter { it.country == seller.country && it.id != seller.id && it.tier in (seller.tier - 1)..seller.tier }
                .minByOrNull { kotlin.math.abs(it.squadQuality - p.ca) } ?: return@forEachIndexed
            total++
            val s = managedDeal(i, p, seller, buyer)
            if (s.status == NegotiationStatus.AGREED || s.collapseReason == "MEDICAL") closed++
        }
        val rate = closed.toDouble() / total
        println("Cierre en divisiones bajas: ${(rate * 100).toInt()}% de $total")
        assertTrue(rate >= 0.6, "solo cierra ${(rate * 100).toInt()}%")
    }

    @Test fun sellerConcessionsLowerAskAndLoanIsFree() {
        val p = world.players.first { (clubs[it.clubId]?.tier ?: 0) == 4 && it.age <= 20 }
        val seller = clubs.getValue(p.clubId!!)
        val buyer = world.clubs.first { it.tier == 3 && it.country == seller.country }
        val e = NegotiationEngine(Random(1))
        val c = NegotiationContext(p.copy(agentSatisfaction = 80), agency, buyer, seller)
        val s = e.open(1, NegotiationKind.TRANSFER, p, buyer, seller, agency)
        assertEquals((s.sellerAsk * 0.7).toLong(), e.apply(s, AgentMove.SellOn(25), c).effectiveAsk)
        assertEquals((s.sellerAsk * 0.8).toLong(), e.apply(s, AgentMove.WaiveBonus, c).effectiveAsk)
        val loan = e.apply(s, AgentMove.RequestLoan, c)
        assertTrue(loan.loanDeal)
        assertEquals(0L, loan.effectiveAsk)
        assertEquals(SellerStatus.ACCEPTED, loan.sellerStatus)
        // Sin la satisfacción suficiente no renuncia a las primas
        val unhappy = NegotiationContext(p.copy(agentSatisfaction = 40), agency, buyer, seller)
        assertFalse(e.apply(s, AgentMove.WaiveBonus, unhappy).bonusWaived)
    }

    @Test fun askingBuyerToRaiseNeverExceedsItsMax() {
        val p = world.players.first { (clubs[it.clubId]?.tier ?: 0) == 3 && it.age < 28 }
        val seller = clubs.getValue(p.clubId!!)
        val buyer = world.clubs.first { it.tier == 2 && it.country == seller.country }
        val e = NegotiationEngine(Random(2))
        val c = NegotiationContext(p, agency, buyer, seller)
        var s = e.open(2, NegotiationKind.TRANSFER, p, buyer, seller, agency)
        val first = s.buyerFeeOffer
        repeat(6) { if (s.isOpen) s = e.apply(s, AgentMove.AskBuyerRaise, c) }
        assertTrue(s.buyerFeeOffer >= first)
        assertTrue(s.buyerFeeOffer <= s.buyerMaxFee)
    }

    @Test fun incredibleRoleIsRejected() {
        val p = world.players.first { (clubs[it.clubId]?.tier ?: 0) == 4 }
        val buyer = world.clubs.first { it.tier == 1 }
        val e = NegotiationEngine(Random(3))
        val c = NegotiationContext(p, agency, buyer, clubs[p.clubId])
        val s = e.open(3, NegotiationKind.TRANSFER, p, buyer, clubs[p.clubId], agency)
        val after = e.apply(s, AgentMove.SetRole(SquadRole.STAR), c)
        assertEquals(SquadRole.PROSPECT, after.role)
        assertTrue(after.patience < s.patience)
    }

    @Test fun cafeOnlySeesLowerDivisions() {
        val acc = ScoutingEngine.access(agency)
        assertEquals(1, acc.level)
        val visible = world.players.filter { !it.isClient && ScoutingEngine.visible(it, clubs[it.clubId]?.tier, acc) }
        assertTrue(visible.isNotEmpty())
        assertTrue(visible.all { (clubs[it.clubId]?.tier ?: 4) >= 3 && it.marketValue <= 250_000 })
        assertEquals(4, ScoutingEngine.access(agency.copy(reputation = 80)).level)
    }

    @Test fun signingFeeAndCashFlow() {
        assertTrue(Economy.signingFee(4, 8_000) in 600..1_500)
        assertTrue(Economy.signingFee(3, 30_000) in 1_000..3_000)
        assertEquals(Economy.signingFee(4, 8_000) / 2, Economy.signingFee(4, 8_000, loan = true))
        assertEquals(Agency.WEEK_ACTIONS, GameCalendar.advance(agency.copy(phase = Phase.FIRST_HALF, dayOrWeek = 2)).agency.actionsLeft)
    }

    @Test fun roadmapGivesOneToThreeTasks() {
        val clients = world.players.filter { it.isClient }
        val t = Roadmap.tasks(agency, clients, clubs, 0, 0, emptyList())
        assertTrue(t.size in 1..3)
        val crisis = Roadmap.tasks(agency, clients, clubs, 2, 1, emptyList())
        assertEquals(Roadmap.Target.INBOX, crisis.first().target)
    }
}
