package com.agentemanager.data.repo

import androidx.room.withTransaction
import com.agentemanager.core.engine.*
import com.agentemanager.core.gen.WorldGenerator
import com.agentemanager.core.model.*
import com.agentemanager.data.db.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.roundToLong
import kotlin.random.Random

/** Resultado de una acción para mostrar al usuario y, opcionalmente, navegar a una negociación. */
data class ActionResult(val message: String, val negotiationId: Long? = null, val ok: Boolean = true)

/**
 * Única puerta de entrada a los datos del juego. Orquesta la base de datos local (Room) y los motores
 * puros del módulo :core (negociación, eventos, calendario, evolución, economía).
 */
class GameRepository(private val db: AppDatabase) {
    private val agencyDao = db.agencyDao()
    private val world = db.worldDao()
    private val contracts = db.contractDao()
    private val events = db.eventDao()
    private val negotiations = db.negotiationDao()
    private val news = db.newsDao()

    private val rng = Random(System.nanoTime())
    private val engine = NegotiationEngine(rng)
    private val simulator = EventSimulator(rng)
    private val mutex = Mutex()

    @Volatile private var clubCache: Map<Long, Club>? = null

    // ------------------------------------------------------------------ observables

    val agency: Flow<AgencyEntity?> = agencyDao.observe()
    val clients: Flow<List<Player>> = world.observeClients().map { l -> l.map { it.toModel() } }
    val pendingEvents: Flow<List<GameEvent>> = events.observePending().map { l -> l.map { it.toModel() } }
    val recentNews: Flow<List<NewsEntity>> = news.observeRecent()
    val openNegotiations: Flow<List<NegotiationState>> = negotiations.observeOpen().map { l -> l.map { Codec.negotiation(it.stateJson) } }
    val recentContracts: Flow<List<ContractEntity>> = contracts.observeRecent()
    fun negotiation(id: Long): Flow<NegotiationState?> = negotiations.observe(id).map { it?.let { e -> Codec.negotiation(e.stateJson) } }

    suspend fun hasGame(): Boolean = agencyDao.get() != null

    suspend fun clubs(): Map<Long, Club> = clubCache ?: world.clubs().associate { it.id to it.toModel() }.also { clubCache = it }
    suspend fun club(id: Long?): Club? = id?.let { clubs()[it] }
    suspend fun player(id: Long): Player? = world.player(id)?.toModel()
    suspend fun leagues(): Map<Long, League> = world.leagues().associate { it.id to it.toModel() }

    private suspend fun agencyModel(): Pair<Agency, AgencyEntity> {
        val e = agencyDao.get() ?: error("No hay partida")
        return e.toModel() to e
    }

    private suspend fun saveAgency(a: Agency, e: AgencyEntity) = agencyDao.upsert(a.toEntity(e.agentName, e.seed))

    private suspend fun saveClub(c: Club) {
        world.updateClub(c.toEntity())
        clubCache = clubCache?.plus(c.id to c)
    }

    private fun stamp(a: Agency) = "T${a.season} · ${GameCalendar.label(a)}"

    private suspend fun postNews(a: Agency, vararg items: Pair<String, Tone>) =
        news.insertAll(items.map { NewsEntity(text = it.first, tone = it.second.name, stamp = stamp(a)) })

    // ------------------------------------------------------------------ partida nueva

    suspend fun newGame(agentName: String, agencyName: String, home: Country) = mutex.withLock {
        val seed = System.currentTimeMillis()
        val w = WorldGenerator(seed).generate(homeCountry = home)
        db.withTransaction {
            world.clearPlayers(); world.clearClubs(); world.clearLeagues()
            events.clear(); negotiations.clear(); news.clear(); contracts.clear()
            world.insertLeagues(w.leagues.map { it.toEntity() })
            world.insertClubs(w.clubs.map { it.toEntity() })
            w.players.chunked(1000).forEach { chunk -> world.insertPlayers(chunk.map { it.toEntity() }) }
            val a = Agency.starting(agencyName)
            agencyDao.upsert(a.toEntity(agentName, seed))
            clubCache = null
            postNews(
                a,
                "Abres ${agencyName}: un despacho de 12 m², un teléfono y tres chavales de categoría regional." to Tone.NEUTRAL,
                "Se abre el mercado de verano. 15 días, 1 gran movimiento por día. Que empiece el juego." to Tone.POSITIVE,
            )
        }
    }

    // ------------------------------------------------------------------ calendario

    suspend fun advance(): ActionResult = mutex.withLock {
        val (a0, e) = agencyModel()
        val tick = GameCalendar.advance(a0)
        var a = tick.agency
        val clubs = clubs()
        val clientList = world.clients().map { it.toModel() }
        val messages = mutableListOf<String>()

        db.withTransaction {
            // Cierre de ventana: caducan ofertas y negociaciones de traspaso
            if (tick.phaseChanged && a0.phase.isWindow) {
                events.expireMarketEvents()
                negotiations.open().forEach { n ->
                    val s = Codec.negotiation(n.stateJson)
                    if (s.kind != NegotiationKind.RENEWAL) {
                        val closed = s.copy(
                            status = NegotiationStatus.WALKED_AWAY,
                            messages = s.messages + ChatMessage(Sender.SYSTEM, "Mercado cerrado. La operación queda en el aire.", Tone.TENSE),
                        )
                        negotiations.update(n.copy(status = closed.status.name, stateJson = Codec.negotiation(closed)))
                    }
                }
                postNews(a, "Se cierra el ${a0.phase.display.lowercase()}." to Tone.NEUTRAL)
            }

            if (a.phase.isWindow) {
                // Día de mercado: consultas de clubes / ofertas de deadline day
                val newEvents = simulator.dailyMarketEvents(clientList, clubs.values.toList(), a)
                    .map { it.copy(season = a.season, stamp = stamp(a)) }
                events.insertAll(newEvents.map { it.toEntity() })
                if (a.isDeadlineDay) postNews(a, "DEADLINE DAY. Los clubes están desesperados. Hoy todo es posible." to Tone.TENSE)
                if (newEvents.isNotEmpty()) messages += "${newEvents.size} novedades de mercado"
            } else {
                // Semana de temporada: minutos, forma, lesiones, eventos y gastos fijos
                val updated = clientList.map { simulateWeek(it, clubs[it.clubId]) }
                world.updatePlayers(updated.map { it.toEntity() })
                updated.filter { it.injuredWeeks > 0 && clientList.first { c -> c.id == it.id }.injuredWeeks == 0 }.forEach {
                    postNews(a, "${it.fullName} se lesiona: ${it.injuredWeeks} semanas de baja." to Tone.HOSTILE)
                }
                val newEvents = simulator.weeklyEvents(updated, clubs, a).map { it.copy(season = a.season, stamp = stamp(a)) }
                events.insertAll(newEvents.map { it.toEntity() })
                if (newEvents.isNotEmpty()) messages += "${newEvents.size} nuevos eventos"
                val costs = Economy.weeklyCosts(a)
                a = a.copy(money = a.money - costs)
                if (a.money < 0) {
                    a = a.copy(reputation = (a.reputation - 1).coerceAtLeast(0))
                    postNews(a, "Números rojos: los acreedores llaman a la puerta (−1 reputación)." to Tone.HOSTILE)
                }
            }

            if (tick.seasonEnded) messages += endOfSeason(a).also { a = it.first }.second
            if (tick.phaseChanged) postNews(a, "Comienza: ${a.phase.display}." to Tone.POSITIVE)
            saveAgency(a, e)
        }
        ActionResult(if (messages.isEmpty()) GameCalendar.label(a) else messages.joinToString(" · "))
    }

    private fun simulateWeek(p: Player, club: Club?): Player {
        var injured = (p.injuredWeeks - 1).coerceAtLeast(0)
        val minutes = PlayerDevelopment.weeklyMinutes(p, club, rng)
        if (minutes > 0 && injured == 0 && rng.nextDouble() < 0.02 + (20 - p.professionalism) * 0.001) injured = rng.nextInt(1, 9)
        val form = (p.form + rng.nextInt(-8, 9) + (p.professionalism - 10) / 3 + if (minutes > 0) 2 else -3).coerceIn(10, 100)
        val morale = (p.morale + (if (minutes == 0) -2 else 1) + (60 - p.morale) / 15).coerceIn(0, 100)
        return p.copy(seasonMinutes = p.seasonMinutes + minutes, injuredWeeks = injured, form = form, morale = morale)
    }

    private suspend fun endOfSeason(a0: Agency): Pair<Agency, String> {
        var a = a0
        val clubs = clubs()
        val all = world.allPlayers().map { it.toModel() }
        val commission = all.sumOf { Economy.yearlyClientCommission(it) }
        val developed = all.map { p ->
            val dev = PlayerDevelopment.endOfSeason(p, clubs[p.clubId], rng)
            // La IA renueva a parte de sus jugadores que acaban contrato (no a tus clientes: eso es cosa tuya)
            if (!p.isClient && dev.clubId == null && p.clubId != null && rng.nextDouble() < 0.65) {
                dev.copy(clubId = p.clubId, salary = p.salary, contractYearsLeft = rng.nextInt(1, 4))
            } else dev
        }
        developed.chunked(1000).forEach { world.updatePlayers(it.map { p -> p.toEntity() }) }
        a = a.copy(money = a.money + commission)
        val clientsNow = developed.filter { it.isClient }
        val freed = clientsNow.filter { it.clubId == null }
        postNews(
            a,
            "Fin de temporada. Comisiones anuales cobradas: ${NegotiationEngine.money(commission)}." to Tone.POSITIVE,
            *clientsNow.map { p ->
                val before = all.first { it.id == p.id }
                val d = p.ca - before.ca
                "${p.fullName}: CA ${before.ca} → ${p.ca} (${if (d >= 0) "+" else ""}$d)" to if (d > 0) Tone.POSITIVE else Tone.NEUTRAL
            }.toTypedArray(),
            *freed.map { "${it.fullName} queda libre: búscale equipo." to Tone.TENSE }.toTypedArray(),
        )
        return a to "Nueva temporada ${a.season}"
    }

    // ------------------------------------------------------------------ acciones principales

    /** En ventana de mercado solo hay 1 acción principal por día. En temporada son libres. */
    private suspend fun consumeAction(): Boolean {
        val (a, e) = agencyModel()
        if (!a.phase.isWindow) return true
        if (!a.actionAvailable) return false
        saveAgency(a.copy(actionAvailable = false), e)
        return true
    }

    private suspend fun actionAvailable(): Boolean = agencyModel().first.let { !it.phase.isWindow || it.actionAvailable }

    /** Clubes razonables para ofrecer a un jugador, ordenados por encaje deportivo. */
    suspend fun suitableClubs(p: Player): List<Club> = clubs().values
        .filter { it.id != p.clubId && p.ca in (it.squadQuality - 15)..(it.squadQuality + 30) }
        .sortedWith(compareByDescending<Club> { it.tier == 1 }.thenByDescending { it.prestige })
        .take(40)

    suspend fun offerPlayer(playerId: Long, clubId: Long): ActionResult = mutex.withLock {
        val (a, _) = agencyModel()
        if (!a.phase.isWindow) return@withLock ActionResult("Los traspasos solo se negocian con el mercado abierto.", ok = false)
        val p = player(playerId) ?: return@withLock ActionResult("Jugador no encontrado", ok = false)
        val club = club(clubId) ?: return@withLock ActionResult("Club no encontrado", ok = false)
        if (negotiations.openCount(playerId, clubId) > 0) return@withLock ActionResult("Ya negocias con ${club.name}.", ok = false)
        if (club.vetoesAgent) return@withLock ActionResult("${club.name} tiene vetada tu agencia.", ok = false)
        if (!consumeAction()) return@withLock ActionResult("Ya has usado la acción de hoy. Avanza al día siguiente.", ok = false)

        // ¿Le interesa al club?
        val need = engine.clubNeed(p, club)
        val interest = (need - 0.55) + a.reputation / 150.0 + club.agentRelation / 200.0 + p.marketability / 80.0
        if (rng.nextDouble() > interest.coerceIn(0.05, 0.95)) {
            postNews(a, "${club.name} declina tu ofrecimiento de ${p.fullName}." to Tone.TENSE)
            return@withLock ActionResult("${club.name} no está interesado en ${p.lastName}.", ok = false)
        }
        val kind = if (p.clubId == null) NegotiationKind.FREE_AGENT else NegotiationKind.TRANSFER
        val id = openNegotiation(p, club, kind)
        ActionResult("${club.name} quiere hablar. Negociación abierta.", id)
    }

    suspend fun startRenewal(playerId: Long): ActionResult = mutex.withLock {
        val p = player(playerId) ?: return@withLock ActionResult("Jugador no encontrado", ok = false)
        val club = club(p.clubId) ?: return@withLock ActionResult("${p.lastName} no tiene club.", ok = false)
        if (p.contractYearsLeft > 2) return@withLock ActionResult("Al club no le corre prisa: le quedan ${p.contractYearsLeft} años.", ok = false)
        if (negotiations.openCount(playerId, club.id) > 0) return@withLock ActionResult("Ya hay una negociación abierta.", ok = false)
        if (!consumeAction()) return@withLock ActionResult("Ya has usado la acción de hoy.", ok = false)
        ActionResult("Reunión con ${club.name} para renovar.", openNegotiation(p, club, NegotiationKind.RENEWAL))
    }

    private suspend fun openNegotiation(p: Player, club: Club, kind: NegotiationKind): Long {
        val (a, _) = agencyModel()
        val seller = if (kind == NegotiationKind.TRANSFER) club(p.clubId) else null
        val id = negotiations.insert(NegotiationEntity(playerId = p.id, clubId = club.id, kind = kind.name, status = "OPEN", stateJson = "{}"))
        val state = engine.open(id, kind, p, club, seller, a)
        negotiations.update(NegotiationEntity(id, p.id, club.id, kind.name, state.status.name, Codec.negotiation(state)))
        return id
    }

    suspend fun negotiate(negotiationId: Long, move: AgentMove): ActionResult = mutex.withLock {
        val row = negotiations.get(negotiationId) ?: return@withLock ActionResult("Negociación no encontrada", ok = false)
        val s0 = Codec.negotiation(row.stateJson)
        val p = player(s0.playerId) ?: return@withLock ActionResult("Jugador no encontrado", ok = false)
        val (a, e) = agencyModel()
        val s = engine.apply(s0, move, p, a)
        var msg = ""
        db.withTransaction {
            negotiations.update(row.copy(status = s.status.name, stateJson = Codec.negotiation(s), updatedAt = System.currentTimeMillis()))
            when (s.status) {
                NegotiationStatus.AGREED -> msg = finalizeDeal(s, p, a, e)
                NegotiationStatus.BROKEN_OFF, NegotiationStatus.WALKED_AWAY -> if (s0.isOpen) {
                    applyRelations(s, p, a, e)
                    msg = "Negociación cerrada sin acuerdo."
                }
                NegotiationStatus.OPEN -> Unit
            }
        }
        ActionResult(msg, negotiationId)
    }

    fun tacticAvailable(s: NegotiationState, t: PressureTactic, p: Player, a: Agency) = engine.tacticAvailable(s, t, p, a)
    fun greedRatio(s: NegotiationState, t: Terms, p: Player) = engine.greedRatio(s, t, p.marketValue)

    private suspend fun applyRelations(s: NegotiationState, p: Player, a: Agency, e: AgencyEntity) {
        club(s.clubId)?.let { saveClub(it.copy(agentRelation = (it.agentRelation + s.clubRelationDelta).coerceIn(-100, 100))) }
        s.sellingClubId?.let { id -> club(id)?.let { saveClub(it.copy(agentRelation = (it.agentRelation + s.sellerRelationDelta).coerceIn(-100, 100))) } }
        world.updatePlayer(
            p.copy(
                coachRelation = (p.coachRelation + s.playerCoachDelta).coerceIn(0, 100),
                morale = (p.morale + s.playerMoraleDelta).coerceIn(0, 100),
            ).toEntity()
        )
        saveAgency(a.copy(reputation = (a.reputation + s.reputationDelta).coerceIn(0, 100)), e)
        if (s.clubRelationDelta <= -10) postNews(a, "Tu relación con ${club(s.clubId)?.name} se deteriora." to Tone.HOSTILE)
    }

    private suspend fun finalizeDeal(s: NegotiationState, p: Player, a: Agency, e: AgencyEntity): String {
        val settlement = Economy.settle(s)
        val t = s.clubOffer
        val buyer = club(s.clubId)!!
        val movingClub = p.clubId != buyer.id
        // Clubes
        saveClub(
            buyer.copy(
                agentRelation = (buyer.agentRelation + s.clubRelationDelta).coerceIn(-100, 100),
                transferBudget = (buyer.transferBudget - settlement.fee).coerceAtLeast(0),
            )
        )
        s.sellingClubId?.let { id ->
            club(id)?.let {
                saveClub(it.copy(agentRelation = (it.agentRelation + s.sellerRelationDelta).coerceIn(-100, 100), transferBudget = it.transferBudget + settlement.fee))
            }
        }
        // Jugador
        world.updatePlayer(
            p.copy(
                clubId = buyer.id, salary = t.salary, contractYearsLeft = t.years, releaseClause = t.releaseClause,
                agentFeePct = t.agentFeePct, morale = (p.morale + s.playerMoraleDelta).coerceIn(0, 100),
                coachRelation = if (movingClub) 60 else (p.coachRelation + s.playerCoachDelta).coerceIn(0, 100),
                mediaExposure = (p.mediaExposure + if (movingClub) 8 else 2).coerceAtMost(100),
            ).toEntity()
        )
        // Agencia
        val bigDeal = when {
            settlement.fee >= 50_000_000 -> 4; settlement.fee >= 10_000_000 -> 2; settlement.fee >= 1_000_000 -> 1; else -> 0
        }
        val repGain = s.reputationDelta + bigDeal + if (buyer.tier == 1) 1 else 0
        saveAgency(a.copy(money = a.money + settlement.agencyIncome, reputation = (a.reputation + repGain).coerceIn(0, 100)), e)
        contracts.insert(
            ContractEntity(
                playerId = p.id, clubId = buyer.id, kind = s.kind.name, season = a.season, salary = t.salary, years = t.years,
                signingBonus = t.signingBonus, performanceBonus = t.performanceBonus, releaseClause = t.releaseClause,
                sellOnPct = t.sellOnPct, agentFeePct = t.agentFeePct, hiddenCommission = t.hiddenCommission,
                transferFee = settlement.fee, agencyIncome = settlement.agencyIncome,
            )
        )
        val headline = when (s.kind) {
            NegotiationKind.RENEWAL -> "OFICIAL: ${p.fullName} renueva con ${buyer.name} hasta ${a.season + t.years}."
            NegotiationKind.FREE_AGENT -> "OFICIAL: ${p.fullName} firma por ${buyer.name} como agente libre."
            NegotiationKind.TRANSFER -> "OFICIAL: ${p.fullName} ficha por ${buyer.name} por ${NegotiationEngine.money(settlement.fee)}."
        }
        postNews(a, headline to Tone.POSITIVE, settlement.summary to Tone.POSITIVE)
        return "${headline}\n${settlement.summary}"
    }

    // ------------------------------------------------------------------ eventos

    suspend fun resolveEvent(eventId: Long, choiceIndex: Int): ActionResult = mutex.withLock {
        val row = events.get(eventId) ?: return@withLock ActionResult("Evento no encontrado", ok = false)
        val ev = row.toModel()
        val choice = ev.choices.getOrNull(choiceIndex) ?: return@withLock ActionResult("Opción no válida", ok = false)
        val res = simulator.resolve(choice)
        val eff = res.effect
        val (a, e) = agencyModel()
        var negotiationId: Long? = null
        var resultText = res.text
        db.withTransaction {
            var agency = a
            val p = ev.playerId?.let { player(it) }
            if (p != null) {
                val updated = p.copy(
                    morale = (p.morale + eff.morale).coerceIn(0, 100),
                    form = (p.form + eff.form).coerceIn(0, 100),
                    coachRelation = (p.coachRelation + eff.coachRelation).coerceIn(0, 100),
                    marketability = (p.marketability + eff.marketability).coerceIn(1, 20),
                    professionalism = (p.professionalism + eff.professionalism).coerceIn(1, 20),
                    mediaExposure = (p.mediaExposure + eff.exposure).coerceIn(0, 100),
                    injuredWeeks = (p.injuredWeeks + eff.injuryWeeks).coerceAtLeast(0),
                    ca = (p.ca + eff.caDelta).coerceIn(1, 200),
                    isClient = p.isClient && !eff.leavesAgency,
                    agentFeePct = if (ev.kind == EventKind.RIVAL_AGENT_POACHING && !eff.leavesAgency && choiceIndex == 0) (p.agentFeePct - 2).coerceAtLeast(2) else p.agentFeePct,
                )
                world.updatePlayer(updated.toEntity())
                if (eff.leavesAgency) postNews(a, "${p.fullName} abandona tu agencia." to Tone.HOSTILE)
                if (eff.clubRelation != 0) club(p.clubId)?.let { saveClub(it.copy(agentRelation = (it.agentRelation + eff.clubRelation).coerceIn(-100, 100))) }
                if (eff.playerIncome > 0) {
                    val cut = Economy.imageRightsCut(eff.playerIncome)
                    agency = agency.copy(money = agency.money + cut)
                    resultText += " (+${NegotiationEngine.money(cut)} derechos de imagen)"
                }
                if (eff.openNegotiationClubId != null && eff.openNegotiationKind != null && updated.isClient) {
                    val club = club(eff.openNegotiationClubId)
                    if (club != null && negotiations.openCount(p.id, club.id) == 0) {
                        saveAgency(agency, e)
                        negotiationId = openNegotiation(updated, club, eff.openNegotiationKind!!)
                        agency = agencyModel().first
                    }
                }
            }
            agency = agency.copy(
                money = agency.money + eff.agencyMoney,
                reputation = (agency.reputation + eff.reputation).coerceIn(0, 100),
            )
            saveAgency(agency, e)
            events.update(row.copy(resolved = true, resultText = resultText))
        }
        ActionResult(resultText, negotiationId, res.success)
    }

    // ------------------------------------------------------------------ captación, ojeadores, mejoras

    suspend fun prospects(filter: ProspectFilter): List<Player> {
        val (a, _) = agencyModel()
        val maxCa = (a.reputation * 2 + 60).coerceAtMost(200)
        return when (filter) {
            ProspectFilter.YOUTH -> world.prospects(maxAge = 20, minCa = 20, maxCa = maxCa, limit = 60)
            ProspectFilter.ESTABLISHED -> world.prospects(maxAge = 32, minCa = 60, maxCa = maxCa, limit = 60)
            ProspectFilter.FREE -> world.allPlayers().filter { it.clubId == null && !it.isClient }.sortedByDescending { it.ca }.take(60)
        }.map { it.toModel() }
    }

    suspend fun recruit(playerId: Long): ActionResult = mutex.withLock {
        val (a, _) = agencyModel()
        val p = player(playerId) ?: return@withLock ActionResult("Jugador no encontrado", ok = false)
        if (world.clients().size >= a.maxClients) return@withLock ActionResult("Tu oficina no da para más clientes (${a.maxClients}). Mejórala.", ok = false)
        if (!actionAvailable()) return@withLock ActionResult("Ya has usado la acción de hoy.", ok = false)
        consumeAction()
        val chance = Economy.recruitChance(p, a)
        return@withLock if (rng.nextDouble() < chance) {
            world.updatePlayer(p.copy(isClient = true, agentFeePct = Economy.recruitFeePct(a)).toEntity())
            postNews(a, "${p.fullName} firma con tu agencia." to Tone.POSITIVE)
            ActionResult("¡${p.fullName} es tu nuevo cliente!")
        } else {
            ActionResult("${p.fullName} prefiere seguir con su representante actual.", ok = false)
        }
    }

    suspend fun scout(playerId: Long): ActionResult = mutex.withLock {
        val (a, _) = agencyModel()
        if (a.scouts == 0) return@withLock ActionResult("Necesitas contratar al menos un ojeador.", ok = false)
        val p = player(playerId) ?: return@withLock ActionResult("Jugador no encontrado", ok = false)
        if (p.paKnown) return@withLock ActionResult("Ya conoces su potencial.", ok = false)
        // En temporada, cada ojeador cubre un informe sin gastar acción; en mercado cuesta la acción del día.
        if (!consumeAction()) return@withLock ActionResult("Ya has usado la acción de hoy.", ok = false)
        world.updatePlayer(p.copy(paKnown = true).toEntity())
        ActionResult("Informe del ojeador: potencial de ${p.lastName} = ${p.pa}")
    }

    suspend fun releaseClient(playerId: Long): ActionResult = mutex.withLock {
        val p = player(playerId) ?: return@withLock ActionResult("Jugador no encontrado", ok = false)
        world.updatePlayer(p.copy(isClient = false).toEntity())
        val (a, e) = agencyModel()
        saveAgency(a.copy(reputation = (a.reputation - 1).coerceAtLeast(0)), e)
        ActionResult("Has desvinculado a ${p.fullName}.")
    }

    suspend fun buyUpgrade(u: Economy.Upgrade): ActionResult = mutex.withLock {
        val (a, e) = agencyModel()
        val cost = Economy.upgradeCost(a, u) ?: return@withLock ActionResult("Ya está al máximo.", ok = false)
        val next = Economy.buy(a, u) ?: return@withLock ActionResult("Te faltan ${NegotiationEngine.money(cost - a.money)}.", ok = false)
        saveAgency(next, e)
        postNews(next, "${u.display}: hecho (−${NegotiationEngine.money(cost)})." to Tone.POSITIVE)
        ActionResult("${u.display}: hecho.")
    }
}

enum class ProspectFilter(val display: String) { YOUTH("Juveniles"), ESTABLISHED("Consolidados"), FREE("Libres") }
