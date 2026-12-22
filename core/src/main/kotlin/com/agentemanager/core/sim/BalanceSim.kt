package com.agentemanager.core.sim

import com.agentemanager.core.engine.*
import com.agentemanager.core.gen.WorldGenerator
import com.agentemanager.core.model.*
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Simulador de balance: juega carreras completas con un bot y mide la economía.
 *
 * Es una versión simplificada del bucle real (GameRepository): mismos motores de negociación,
 * desarrollo, valoración y economía, pero sin eventos, patrocinios, rivales ni favores. Sirve para
 * responder «¿cuánto dinero tiene un jugador medio en la semana 20?» o «¿cuántos se arruinan?».
 */
class BalanceSim(private val seed: Long, private val strategy: Strategy) {

    enum class Strategy(val display: String) {
        /** Juega bien: capta, coloca libres, traspasa en el mercado y mejora la oficina. */
        ACTIVE("Activo"),
        /** Solo capta y coloca libres; nunca traspasa ni mejora. */
        PASSIVE("Pasivo"),
        /** Jugador casual: la mitad de sus acciones no sirven para nada. */
        NOVICE("Novato"),
    }

    data class Snapshot(val season: Int, val turn: Int, val money: Long, val clients: Int, val reputation: Int, val office: Int)

    data class Result(
        val snapshots: List<Snapshot>,
        val minMoney: Long,
        val weeksInRed: Int,
        val deals: Int,
        val signingFees: Long,
        val transferCommissions: Long,
        val salaryCommissions: Long,
        val costs: Long,
    ) {
        fun at(season: Int, turn: Int) = snapshots.firstOrNull { it.season == season && it.turn == turn }
        val endOf get() = snapshots.groupBy { it.season }.mapValues { (_, l) -> l.last() }
    }

    private val rng = Random(seed)
    private val engine = NegotiationEngine(Random(seed + 1))

    fun run(seasons: Int = 3): Result {
        val world = WorldGenerator(seed).generate()
        val clubs = world.clubs.associateBy { it.id }
        val players = world.players.associateBy { it.id }.toMutableMap()
        val bg = Background.entries[(seed % Background.entries.size).toInt().let { if (it < 0) -it else it }]
        var a = Agency.create("Sim", AgentProfile("Sim", "Bot", Country.SPAIN, 32, bg))
        val snaps = mutableListOf<Snapshot>()
        var minMoney = a.money; var red = 0; var deals = 0
        var fees = 0L; var transfer = 0L; var salaries = 0L; var costs = 0L
        var turn = 0
        var negId = 0L
        val renewed = mutableSetOf<Long>()

        fun clients() = players.values.filter { it.isClient && !it.retired }
        fun typeOf(p: Player) = ClientType.of(p, clubs[p.clubId]?.tier)
        fun free(t: ClientType) = a.slotsFor(t) - clients().count { typeOf(it) == t }

        /** Negociación bien llevada (como en Phase3Test): devuelve el estado final. */
        fun negotiate(kind: NegotiationKind, p: Player, buyer: Club, seller: Club?): NegotiationState {
            val c = NegotiationContext(p, a, buyer, seller)
            var s = engine.open(++negId, kind, p, buyer, seller, a)
            // Un buen agente pide su comisión máxima razonable; el novato acepta lo que le den
            if (strategy != Strategy.NOVICE) s = engine.apply(s, AgentMove.Demand(s.clubOffer.copy(agentFeePct = s.limits.maxAgentFeePct)), c)
            if (!s.buyerAgreed && s.isOpen) s = engine.apply(s, AgentMove.AcceptOffer, c)
            if (engine.roleCredible(SquadRole.STARTER, c)) s = engine.apply(s, AgentMove.SetRole(SquadRole.STARTER), c)
            if (!s.buyerAgreed && s.isOpen) s = engine.apply(s, AgentMove.AcceptOffer, c)
            if (kind == NegotiationKind.TRANSFER) {
                if (!s.sellerOk && s.isOpen) s = engine.apply(s, AgentMove.SellOn(25), c)
                repeat(3) { if (!s.sellerOk && s.isOpen) s = engine.apply(s, AgentMove.AskBuyerRaise, c) }
                if (!s.sellerOk && s.isOpen) s = engine.apply(s, AgentMove.SalaryForFee, c)
            }
            if (s.isOpen) s = engine.apply(s, AgentMove.Sign, c)
            for (arg in PlayerArgument.entries.sortedByDescending { engine.persuasionChance(s, it, c) }) {
                if (s.status == NegotiationStatus.PLAYER_DECISION) s = engine.apply(s, AgentMove.Persuade(arg), c)
                if (s.isOpen && s.readyToSign) s = engine.apply(s, AgentMove.Sign, c)
            }
            return s
        }

        fun interest(p: Player, club: Club): Double =
            ((engine.clubNeed(p, club) - 0.45) + a.reputation / 150.0 + club.agentRelation / 200.0 + p.charisma / 400.0).coerceIn(0.1, 0.95)

        fun bestClubFor(p: Player): Club? = clubs.values
            .filter { it.id != p.clubId && p.ca in (it.squadQuality - 15)..(it.squadQuality + 30) && (a.office.topClubsAccess || it.prestige < 80) }
            .filter { p.clubId == null || it.tier < (clubs[p.clubId]?.tier ?: 5) || it.prestige > (clubs[p.clubId]?.prestige ?: 0) + 10 }
            .sortedWith(compareBy<Club> { it.tier }.thenByDescending { it.prestige })
            .take(8).shuffled(rng).firstOrNull()

        /** Una acción del bot. Devuelve true si hizo algo útil. */
        fun act() {
            if (strategy == Strategy.NOVICE && rng.nextBoolean()) return
            val cl = clients()
            // 1) Cliente sin equipo: ofrecerlo como libre (cualquier momento)
            cl.firstOrNull { it.clubId == null }?.let { p ->
                val club = bestClubFor(p) ?: return
                if (rng.nextDouble() > interest(p, club)) return
                val s = negotiate(NegotiationKind.FREE_AGENT, p, club, null)
                if (s.status == NegotiationStatus.AGREED) {
                    val st = Economy.settle(s, a, club.tier)
                    a = a.copy(money = a.money + st.agencyIncome, seasonIncome = a.seasonIncome + st.agencyIncome, reputation = (a.reputation + s.reputationDelta).coerceIn(0, 100))
                    fees += st.signingFee; transfer += st.agencyIncome - st.signingFee; deals++
                    val t = s.clubOffer
                    players[p.id] = p.copy(clubId = club.id, salary = t.salary, contractYearsLeft = t.years, releaseClause = t.releaseClause, agentFeePct = t.agentFeePct)
                }
                return
            }
            // 2) Renovar a quien entra en su último año (cualquier momento)
            cl.firstOrNull { it.clubId != null && it.contractYearsLeft <= 1 && it.id !in renewed }?.let { p ->
                renewed += p.id
                val club = clubs.getValue(p.clubId!!)
                val s = negotiate(NegotiationKind.RENEWAL, p, club, null)
                if (s.status == NegotiationStatus.AGREED) {
                    val st = Economy.settle(s, a, club.tier)
                    a = a.copy(money = a.money + st.agencyIncome, seasonIncome = a.seasonIncome + st.agencyIncome)
                    fees += st.signingFee; transfer += st.agencyIncome - st.signingFee; deals++
                    val t = s.clubOffer
                    players[p.id] = p.copy(salary = t.salary, contractYearsLeft = t.years, agentFeePct = t.agentFeePct)
                }
                return
            }
            // 3) Mercado abierto: traspasar al cliente que se ha quedado pequeño en su club
            if (a.phase.isWindow && strategy == Strategy.ACTIVE) {
                cl.filter { it.clubId != null && it.ca >= (clubs[it.clubId]?.squadQuality ?: 999) - 3 }.maxByOrNull { it.ca }?.let { p ->
                    val club = bestClubFor(p) ?: return@let
                    if (rng.nextDouble() > interest(p, club)) return
                    val s = negotiate(NegotiationKind.TRANSFER, p, club, clubs[p.clubId])
                    if (s.status == NegotiationStatus.AGREED) {
                        val st = Economy.settle(s, a, club.tier)
                        a = a.copy(money = a.money + st.agencyIncome, seasonIncome = a.seasonIncome + st.agencyIncome, reputation = (a.reputation + s.reputationDelta + 1).coerceIn(0, 100))
                        fees += st.signingFee; transfer += st.agencyIncome - st.signingFee; deals++
                        val t = s.clubOffer
                        players[p.id] = p.copy(
                            clubId = club.id, salary = t.salary, agentFeePct = t.agentFeePct,
                            contractYearsLeft = if (s.loanDeal) p.contractYearsLeft else t.years,
                        )
                    }
                    return
                }
            }
            // 4) Hueco libre: captar al mejor que vea (promesa o profesional)
            val type = ClientType.entries.firstOrNull { free(it) > 0 } ?: return
            val acc = ScoutingEngine.access(a)
            val target = players.values.asSequence()
                .filter { !it.isClient && !it.retired && it.rivalAgencyId == null && it.age in 16..30 }
                .filter { ScoutingEngine.visible(it, clubs[it.clubId]?.tier, acc) && typeOf(it) == type }
                .shuffled(rng).take(40)
                .maxByOrNull { ScoutingEngine.report(it, a).stars } ?: return
            if (rng.nextDouble() < Economy.recruitChance(target, a)) {
                players[target.id] = target.copy(isClient = true, agentFeePct = Economy.recruitFeePct(a), agentSatisfaction = 65)
            }
        }

        while (a.season <= seasons) {
            // Acciones del turno
            repeat(a.actionsFor(a.phase)) { act() }
            // Mejorar oficina con colchón de 10 semanas de gastos
            if (strategy == Strategy.ACTIVE) {
                Economy.upgradeCost(a, Economy.Upgrade.OFFICE)?.let { cost ->
                    if (Economy.upgradeLockedReason(a, Economy.Upgrade.OFFICE) == null && a.money > cost + Economy.weeklyCosts(a) * 10)
                        Economy.buy(a, Economy.Upgrade.OFFICE)?.let { a = it }
                }
            }
            // Semana de liga (en mercado no se juega)
            if (!a.phase.isWindow) {
                clients().forEach { p ->
                    val m = PlayerDevelopment.weeklyMinutes(p, clubs[p.clubId], rng)
                    players[p.id] = p.copy(seasonMinutes = p.seasonMinutes + m, form = (p.form + rng.nextInt(-6, 7)).coerceIn(10, 100))
                }
                if (a.dayOrWeek % 4 == 0) {
                    val c = clients().sumOf { Economy.monthlyClientCommission(it) }
                    a = a.copy(money = a.money + c, seasonIncome = a.seasonIncome + c); salaries += c
                }
                val cost = Economy.weeklyCosts(a)
                a = a.copy(money = a.money - cost); costs += cost
                if (a.money < 0) red++
            }
            minMoney = minOf(minMoney, a.money)
            turn++
            snaps += Snapshot(a.season, turn, a.money, clients().size, a.reputation, a.officeLevel)
            val tick = GameCalendar.advance(a)
            a = tick.agency
            if (tick.seasonEnded) {
                clients().forEach { p -> players[p.id] = PlayerDevelopment.endOfSeason(p, clubs[p.clubId], rng) }
                renewed.clear()
                a = a.copy(seasonIncome = 0)
                turn = 0
            }
        }
        return Result(snaps, minMoney, red, deals, fees, transfer, salaries, costs)
    }

    companion object {
        data class Summary(
            val strategy: Strategy, val runs: Int,
            val medianMoneyS1Week20: Long, val medianMoneyEnd: List<Long>,
            val brokePct: Int, val medianClientsEnd: Int, val medianDealsPerSeason: Double,
            val medianOfficeEnd: Int, val incomeSplit: Triple<Int, Int, Int>,
        ) {
            override fun toString() = buildString {
                append("${strategy.display} (${runs} carreras): ")
                append("caja semana 20 = ${NegotiationEngine.money(medianMoneyS1Week20)} · ")
                append("fin de temporadas = ${medianMoneyEnd.joinToString(" / ") { NegotiationEngine.money(it) }} · ")
                append("2+ meses en rojo = $brokePct% · clientes al final = $medianClientsEnd · ")
                append("tratos/temporada = ${"%.1f".format(medianDealsPerSeason)} · oficina final = $medianOfficeEnd · ")
                append("ingresos: primas ${incomeSplit.first}% · traspasos ${incomeSplit.second}% · sueldos ${incomeSplit.third}%")
            }
        }

        private fun <T : Comparable<T>> median(l: List<T>): T = l.sorted()[l.size / 2]

        fun summarize(strategy: Strategy, runs: Int, seasons: Int = 3, seed0: Long = 1000): Summary {
            val results = (0 until runs).map { BalanceSim(seed0 + it, strategy).run(seasons) }
            // Semana 20 del calendario de la 1ª temporada = turno 15 días de mercado + 5ª semana ≈ turno 20
            val w20 = results.map { it.at(1, 20)?.money ?: 0L }
            val ends = (1..seasons).map { s -> median(results.map { it.endOf[s]?.money ?: 0L }) }
            val fees = results.sumOf { it.signingFees }.toDouble()
            val tr = results.sumOf { it.transferCommissions }.toDouble()
            val sal = results.sumOf { it.salaryCommissions }.toDouble()
            val tot = (fees + tr + sal).coerceAtLeast(1.0)
            return Summary(
                strategy, runs, median(w20), ends,
                (results.count { it.weeksInRed >= 8 } * 100.0 / runs).roundToInt(),
                median(results.map { it.snapshots.last().clients }),
                median(results.map { it.deals.toDouble() / seasons }),
                median(results.map { it.snapshots.last().office }),
                Triple((fees / tot * 100).roundToInt(), (tr / tot * 100).roundToInt(), (sal / tot * 100).roundToInt()),
            )
        }
    }
}
