package com.agentemanager.data.repo

import androidx.room.withTransaction
import com.agentemanager.core.engine.*
import com.agentemanager.core.gen.WorldGenerator
import com.agentemanager.core.model.*
import com.agentemanager.data.db.*
import com.agentemanager.data.save.AchievementStore
import com.agentemanager.data.save.SlotManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.roundToLong
import kotlin.random.Random

/** Resultado de una acción para mostrar al usuario y, opcionalmente, navegar a una negociación. */
data class ActionResult(val message: String, val negotiationId: Long? = null, val ok: Boolean = true)

/** Jugador + informe de ojeo (lo que el usuario puede ver). */
data class ScoutedPlayer(val player: Player, val report: ScoutReport, val club: Club?)

/**
 * Única puerta de entrada a los datos de UNA ranura. Orquesta Room y los motores puros de :core.
 * Todas las mutaciones pasan por un Mutex y por transacciones de Room → autoguardado atómico.
 */
class GameRepository(
    private val db: AppDatabase,
    val slot: Int,
    private val slots: SlotManager,
    private val achievements: AchievementStore,
) {
    private val agencyDao = db.agencyDao()
    private val world = db.worldDao()
    private val commercial = db.commercialDao()
    private val contracts = db.contractDao()
    private val events = db.eventDao()
    private val negotiations = db.negotiationDao()
    private val news = db.newsDao()

    private val rng = Random(System.nanoTime())
    private val engine = NegotiationEngine(rng)
    private val simulator = EventSimulator(rng)
    private val mutex = Mutex()

    @Volatile private var clubCache: Map<Long, Club>? = null

    // ================================================================== observables

    val agencyEntity: Flow<AgencyEntity?> = agencyDao.observe()
    val clients: Flow<List<Player>> = world.observeClients().map { l -> l.map { it.toModel() } }
    val pendingEvents: Flow<List<GameEvent>> = events.observePending().map { l -> l.map { it.toModel() } }
    val recentNews: Flow<List<NewsEntity>> = news.observeRecent()
    val openNegotiations: Flow<List<NegotiationState>> = negotiations.observeOpen().map { l -> l.map { Codec.negotiation(it.stateJson) } }
    val closedNegotiations: Flow<List<NegotiationState>> = negotiations.observeClosed().map { l -> l.mapNotNull { runCatching { Codec.negotiation(it.stateJson) }.getOrNull() } }
    val recentContracts: Flow<List<ContractEntity>> = contracts.observeRecent()
    val trophies: Flow<List<TrophyEntity>> = contracts.observeTrophies()
    val sponsors: Flow<List<SponsorDeal>> = commercial.observeActive().map { l -> l.map { it.toModel() } }
    val rivals: Flow<List<RivalAgency>> = commercial.observeRivals().map { l -> l.map { it.toModel() } }
    fun negotiation(id: Long): Flow<NegotiationState?> = negotiations.observe(id).map { it?.let { e -> Codec.negotiation(e.stateJson) } }

    suspend fun hasGame(): Boolean = agencyDao.get() != null

    suspend fun clubs(): Map<Long, Club> = clubCache ?: world.clubs().associate { it.id to it.toModel() }.also { clubCache = it }
    suspend fun club(id: Long?): Club? = id?.let { clubs()[it] }
    suspend fun player(id: Long): Player? = world.player(id)?.toModel()
    suspend fun leagues(): List<League> = world.leagues().map { it.toModel() }
    suspend fun agency(): Agency = agencyModel().first

    private suspend fun agencyModel(): Pair<Agency, AgencyEntity> {
        val e = agencyDao.get() ?: error("No hay partida")
        return e.toModel() to e
    }

    private suspend fun saveAgency(a: Agency, e: AgencyEntity, imageRights: Long = e.imageRightsSeason) =
        agencyDao.upsert(a.toEntity(e.seed, imageRights))

    private suspend fun saveClub(c: Club) {
        world.updateClub(c.toEntity())
        clubCache = clubCache?.plus(c.id to c)
    }

    private suspend fun saveClubs(list: List<Club>) {
        world.updateClubs(list.map { it.toEntity() })
        clubCache = null
    }

    private fun stamp(a: Agency) = "T${a.season} · ${GameCalendar.label(a)}"

    private suspend fun postNews(a: Agency, vararg items: Pair<String, Tone>) =
        news.insertAll(items.map { NewsEntity(text = it.first, tone = it.second.name, stamp = stamp(a)) })

    private suspend fun writeMeta() {
        val (a, _) = agencyModel()
        slots.writeMeta(slot, a.agent.fullName, a.name, a.season, "${a.phase.display} · ${GameCalendar.label(a)}", a.money, world.clients().size, a.reputation)
    }

    private suspend fun emitStatusSignals() {
        val (a, _) = agencyModel()
        val cl = world.clients().map { it.toModel() }
        val clubs = clubs()
        achievements.signal(Signal.Money(a.money, Economy.netWorth(a, cl)))
        achievements.signal(
            Signal.Clients(
                count = cl.size, calledUp = cl.count { it.calledUp }, wonderkids = cl.count { it.age <= 21 && it.ca >= 150 },
                inTier1 = cl.count { clubs[it.clubId]?.tier == 1 },
            )
        )
        achievements.signal(Signal.Morality(a.morality))
        achievements.signal(Signal.Office(a.officeLevel, a.privateJet))
    }

    // ================================================================== partida nueva

    suspend fun newGame(agencyName: String, agent: AgentProfile, useLegacy: Boolean, tutorial: Boolean = true) = mutex.withLock {
        val seed = System.currentTimeMillis()
        val w = WorldGenerator(seed).generate(homeCountry = agent.nationality)
        var a = Agency.create(agencyName, agent).copy(tutorialStep = if (tutorial) Tutorial.FIRST else 0)
        if (useLegacy) {
            val (money, rep) = achievements.legacy()
            a = a.copy(money = a.money + money, reputation = (a.reputation + rep).coerceAtMost(100))
        }
        // Contactos iniciales: enchufado (+10 con 1ª y 2ª), red de contactos y veteranía (+relación con clubes de tu país)
        val r = Random(seed)
        val contacts = agent.network / 2 + agent.veteranContacts + agent.background.lockerRoomContacts
        val clubs = w.clubs.map { c ->
            var rel = 0
            if (agent.background == Background.NEPO && c.tier <= 2) rel += agent.background.startRelationTopClubs
            if (c.country == agent.nationality && r.nextDouble() < 0.3) rel += contacts.coerceAtLeast(0)
            if (agent.background == Background.MARKETING && c.prestige > 70) rel -= 5
            c.copy(agentRelation = rel.coerceIn(-100, 100))
        }
        db.withTransaction {
            world.insertLeagues(w.leagues.map { it.toEntity() })
            world.insertClubs(clubs.map { it.toEntity() })
            w.players.chunked(1000).forEach { chunk -> world.insertPlayers(chunk.map { it.toEntity() }) }
            commercial.insertRivals(w.rivals.map { it.toEntity() })
            agencyDao.upsert(a.toEntity(seed, 0))
            clubCache = null
            postNews(
                a,
                "${agent.fullName} abre ${agencyName}: una mesa en una cafetería, un móvil y ningún cliente. Tienes tres chavales apuntados en tu lista." to Tone.NEUTRAL,
                "Trasfondo: ${agent.background.display}. ${agent.background.description}" to Tone.NEUTRAL,
                "Se abre el mercado de verano. 15 días, 1 gran movimiento por día. El día 15 es Deadline Day." to Tone.POSITIVE,
            )
        }
        writeMeta()
    }

    // ================================================================== tutorial

    /** Marca como hecho el paso [step] del tutorial si es el actual. */
    private suspend fun tutorialDone(step: Tutorial.Step) {
        val (a, e) = agencyModel()
        val next = Tutorial.after(a.tutorialStep, step)
        if (next != a.tutorialStep) saveAgency(a.copy(tutorialStep = next), e)
    }

    private suspend fun inTutorial(vararg steps: Tutorial.Step): Boolean {
        val n = agency().tutorialStep
        return steps.any { it.number == n }
    }

    /** Botón del paso actual (pasos sin acción propia: bienvenida y calendario). */
    suspend fun tutorialNext() = mutex.withLock {
        val (a, e) = agencyModel()
        val step = Tutorial.step(a.tutorialStep) ?: return@withLock
        if (step == Tutorial.Step.WELCOME || step == Tutorial.Step.ADVANCE) saveAgency(a.copy(tutorialStep = Tutorial.after(a.tutorialStep, step)), e)
    }

    suspend fun skipTutorial() = mutex.withLock {
        val (a, e) = agencyModel()
        saveAgency(a.copy(tutorialStep = 0), e)
    }

    // ================================================================== calendario

    suspend fun advance(): ActionResult = mutex.withLock {
        slots.emergencyBackup(slot)
        val (a0, e) = agencyModel()
        val tick = GameCalendar.advance(a0)
        var a = tick.agency
        var imageRights = e.imageRightsSeason
        val messages = mutableListOf<String>()

        db.withTransaction {
            val clubs = clubs()
            val clientList = world.clients().map { it.toModel() }

            // ---- Cierre de ventana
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
            // ---- Apertura de ventana: los apartados vuelven a estar disponibles para negociar
            if (tick.phaseChanged && a.phase.isWindow) {
                val frozen = clientList.filter { it.frozen }
                if (frozen.isNotEmpty()) world.updatePlayers(frozen.map { it.copy(frozen = false).toEntity() })
                if (a.phase == Phase.SUMMER_WINDOW && WorldSim.isTournamentSummer(a.season)) messages += nationalTeams(a)
            }

            if (a.phase.isWindow) {
                val newEvents = simulator.dailyMarketEvents(clientList, clubs.values.toList(), a)
                    .map { it.copy(season = a.season, stamp = stamp(a)) }
                events.insertAll(newEvents.map { it.toEntity() })
                if (a.isDeadlineDay) postNews(a, "DEADLINE DAY. Reloj por horas: cada llamada cuesta tiempo. Desde las 18:00, pánico. A partir de las 23:00, cuidado con el fax." to Tone.TENSE)
                if (newEvents.isNotEmpty()) messages += "${newEvents.size} novedades de mercado"
            } else {
                val (aw, ir, msgs) = simulateWeek(a, clientList, clubs)
                a = aw; imageRights += ir; messages += msgs
            }

            if (tick.seasonEnded) {
                val (as_, msg) = endOfSeason(a)
                a = as_; imageRights = 0; messages += msg
            }
            if (tick.phaseChanged) postNews(a, "Comienza: ${a.phase.display}." to Tone.POSITIVE)
            saveAgency(a, e, imageRights)
        }
        writeMeta()
        emitStatusSignals()
        ActionResult(if (messages.isEmpty()) GameCalendar.label(a) else messages.joinToString(" · "))
    }

    private data class WeekOutcome(val agency: Agency, val imageRights: Long, val messages: List<String>)

    private suspend fun simulateWeek(a0: Agency, clientList: List<Player>, clubs0: Map<Long, Club>): WeekOutcome {
        var a = a0
        val msgs = mutableListOf<String>()
        // Jornada de liga en todo el mundo
        val (roundClubs, _) = WorldSim.playRound(clubs0.values.toList(), rng)
        saveClubs(roundClubs)
        val clubs = clubs()

        val deals = commercial.active().map { it.toModel() }.groupBy { it.playerId }
        val updated = clientList.map { p ->
            val club = clubs[p.clubId]
            val minutes = PlayerDevelopment.weeklyMinutes(p, club, rng)
            val goals = PlayerDevelopment.weeklyGoals(p, club, minutes, rng)
            var injured = (p.injuredWeeks - 1).coerceAtLeast(0)
            if (minutes > 0 && injured == 0 && rng.nextDouble() < PlayerDevelopment.injuryChance(p, true)) injured = rng.nextInt(1, 9)
            val overload = MarketingEngine.overload(p, deals[p.id].orEmpty())
            val form = (p.form + rng.nextInt(-8, 9) + ((p.professionalism - 10) / 3.0 * p.personality.training).toInt() +
                (if (minutes > 0) 2 else -3) - overload * 2).coerceIn(10, 100)
            val morale = (p.morale + (if (minutes == 0) -2 else 1) + (60 - p.morale) / 15 + (if (p.hasTutor) 1 else 0)).coerceIn(0, 100)
            val charisma = (p.charisma + MarketingEngine.weeklyCharismaDelta(p, goals, minutes > 0, rng)).coerceIn(1, 100)
            // Satisfacción con su agente: minutos, moral y ambición
            val satDrift = (if (minutes == 0 && p.personality == Personality.AMBITIOUS) -2 else 0) + (if (morale > 70) 1 else 0) - (if (morale < 30) 1 else 0)
            p.copy(
                seasonMinutes = p.seasonMinutes + minutes, seasonGoals = p.seasonGoals + goals, injuredWeeks = injured,
                form = form, morale = morale, charisma = charisma, overloadWeeks = p.overloadWeeks + if (overload > 0) 1 else 0,
                isolatedWeeks = (p.isolatedWeeks - 1).coerceAtLeast(0),
                agentSatisfaction = (p.agentSatisfaction + satDrift).coerceIn(0, 100),
            )
        }
        world.updatePlayers(updated.map { it.toEntity() })
        updated.forEach { u ->
            val before = clientList.first { it.id == u.id }
            if (u.injuredWeeks > 0 && before.injuredWeeks == 0) postNews(a, "${u.fullName} se lesiona: ${u.injuredWeeks} semanas de baja." to Tone.HOSTILE)
            if (u.seasonGoals - before.seasonGoals >= 2) postNews(a, "Doblete de ${u.fullName}." to Tone.POSITIVE)
            val club = clubs[u.clubId]
            if (u.recruitedTier == 4 && club?.inChampions == true && u.seasonMinutes > 0 && before.seasonMinutes == 0) {
                achievements.signal(Signal.ChampionsDebutFromRegional(u.fullName))
                postNews(a, "${u.fullName} debuta en la Copa de Europa. Empezó en categoría regional." to Tone.POSITIVE)
            }
        }

        // Ingresos por derechos de imagen
        val weeklySponsor = deals.values.flatten().sumOf { MarketingEngine.weeklyIncome(it) }
        val cut = MarketingEngine.agencyCut(weeklySponsor, a)
        a = a.copy(money = a.money + cut, seasonIncome = a.seasonIncome + cut)
        // Comisión sobre salarios: cada 4 semanas
        if (a.dayOrWeek % 4 == 0) {
            val commission = updated.sumOf { Economy.monthlyClientCommission(it) }
            if (commission > 0) {
                a = a.copy(money = a.money + commission, seasonIncome = a.seasonIncome + commission)
                postNews(a, "Cobras la comisión mensual de tus clientes: ${NegotiationEngine.money(commission)}." to Tone.POSITIVE)
            }
        }
        // Seguimiento semanal de tu lista: las horquillas se estrechan solas
        val followed = world.shortlist().map { it.toModel() }
        if (followed.isNotEmpty()) world.updatePlayers(followed.map { it.copy(scoutKnowledge = (it.scoutKnowledge + 4 + a.scouts * 2).coerceAtMost(100)).toEntity() })

        // Eventos
        val newEvents = simulator.weeklyEvents(updated, clubs, a, deals).map { it.copy(season = a.season, stamp = stamp(a)) }.toMutableList()
        val rivals = commercial.rivals().map { it.toModel() }
        updated.forEach { p ->
            RivalEngine.pickPoacher(p, rivals, a, rng)?.let { r -> newEvents += simulator.rivalPoachAttempt(p, r).copy(season = a.season, stamp = stamp(a)) }
        }
        events.insertAll(newEvents.map { it.toEntity() })
        if (newEvents.isNotEmpty()) msgs += "${newEvents.size} nuevos eventos"
        commercial.updateRivals(rivals.map { RivalEngine.weekly(it, rng).toEntity() })

        // Gastos fijos, préstamo y números rojos
        val costs = Economy.weeklyCosts(a, updated.count { it.hasTutor })
        a = a.copy(money = a.money - costs)
        val repay = Economy.loanRepayment(a)
        if (repay > 0) {
            a = a.copy(money = a.money - repay, loan = a.loan - repay)
            if (a.loan == 0L) { achievements.signal(Signal.LoanRepaid); postNews(a, "Préstamo devuelto. Respiras." to Tone.POSITIVE) }
        }
        if (a.money < 0) {
            a = a.copy(weeksInRed = a.weeksInRed + 1, reputation = (a.reputation - if (a.weeksInRed % 4 == 3) 1 else 0).coerceAtLeast(0))
            if (a.weeksInRed == 1) postNews(a, "Números rojos. El banco te ofrecerá crédito y siempre puedes captar amateurs gratis." to Tone.HOSTILE)
        } else a = a.copy(weeksInRed = 0)
        return WeekOutcome(a, cut, msgs)
    }

    /** Convocatorias para el Mundial/Eurocopa (veranos de temporadas pares). */
    private suspend fun nationalTeams(a: Agency): String {
        val all = world.allPlayers().map { it.toModel() }
        val called = WorldSim.callUps(all)
        val changed = all.filter { (it.id in called) != it.calledUp }.map { p ->
            val up = p.id in called
            p.copy(calledUp = up, charisma = (p.charisma + if (up && p.isClient) 8 else 0).coerceAtMost(100))
        }
        changed.chunked(1000).forEach { world.updatePlayers(it.map { p -> p.toEntity() }) }
        val mine = all.filter { it.isClient && it.id in called }
        mine.forEach { postNews(a, "${it.fullName} convocado con ${it.country.display} para el gran torneo." to Tone.POSITIVE) }
        if (mine.isNotEmpty()) contracts.insertTrophy(TrophyEntity(season = a.season, title = "Convocatorias", detail = "${mine.size} clientes en el gran torneo"))
        return if (mine.isEmpty()) "Gran torneo de selecciones" else "${mine.size} clientes convocados"
    }

    private suspend fun endOfSeason(a0: Agency): Pair<Agency, String> {
        var a = a0
        val leagues = leagues()
        val clubsBefore = clubs()
        val all = world.allPlayers().map { it.toModel() }

        // Clasificaciones: campeones, ascensos/descensos y plazas europeas
        val outcome = WorldSim.endSeason(clubsBefore.values.toList(), leagues)
        val clients = all.filter { it.isClient }
        outcome.champions.values.filter { it.tier == 1 }.forEach { champ ->
            val mine = clients.filter { it.clubId == champ.id && it.seasonMinutes > 0 }
            if (mine.isNotEmpty()) {
                achievements.signal(Signal.LeagueTitle)
                mine.forEach {
                    postNews(a, "¡${it.fullName} campeón de liga con ${champ.name}!" to Tone.POSITIVE)
                    contracts.insertTrophy(TrophyEntity(season = a.season, title = "Liga · ${champ.name}", detail = it.fullName))
                }
            }
        }
        // Balón de Oro
        WorldSim.ballonDor(all, clubsBefore)?.let { winner ->
            postNews(a, "Balón de Oro: ${winner.fullName} (${clubsBefore[winner.clubId]?.name})." to if (winner.isClient) Tone.POSITIVE else Tone.NEUTRAL)
            if (winner.isClient) {
                achievements.signal(Signal.BallonDor)
                contracts.insertTrophy(TrophyEntity(season = a.season, title = "Balón de Oro", detail = winner.fullName))
                a = a.copy(reputation = (a.reputation + 5).coerceAtMost(100))
            }
        }
        saveClubs(outcome.clubs)
        val clubs = clubs()

        // Mentores: jóvenes de tu agencia en el mismo club que un Veterano Mentor cliente
        val mentorClubs = clients.filter { it.personality == Personality.MENTOR && it.age >= 30 }.mapNotNull { it.clubId }.toSet()

        // La comisión de salario se cobra mes a mes durante la temporada
        val commission = 0L

        // Evolución, renovaciones de la IA, retiradas
        var maxId = world.maxPlayerId() ?: 0L
        val gen = WorldGenerator(a.season * 7919L + rng.nextLong())
        val newcomers = mutableListOf<Player>()
        val developed = all.map { p ->
            val dev = PlayerDevelopment.endOfSeason(p, clubs[p.clubId], rng, mentorBoost = p.isClient && p.clubId in mentorClubs)
            val renewed = if (!p.isClient && dev.clubId == null && p.clubId != null && rng.nextDouble() < 0.65)
                dev.copy(clubId = p.clubId, salary = p.salary, contractYearsLeft = rng.nextInt(1, 4)) else dev
            if (rng.nextDouble() < PlayerDevelopment.retireChance(renewed)) {
                val club = clubs[p.clubId]
                if (club != null) newcomers += gen.makeYouth(++maxId, club.country, club.id, club.tier)
                renewed.copy(retired = true, isClient = false, clubId = null)
            } else renewed
        }
        val transitions = mutableListOf<Pair<String, Tone>>()
        val finalPlayers = developed.map { d ->
            val before = all.first { it.id == d.id }
            var p = d
            // Fin de cesión: opción de compra o vuelta al club propietario
            before.loanParentClubId?.let { parentId ->
                val buyer = clubs[before.clubId]
                if (buyer != null && before.loanBuyOption > 0 && before.seasonMinutes >= 900 && buyer.transferBudget >= before.loanBuyOption && rng.nextDouble() < 0.6) {
                    p = p.copy(loanParentClubId = null, loanBuyOption = 0, clubId = buyer.id, contractYearsLeft = 3)
                    if (p.isClient) {
                        val fee = before.loanBuyOption * Economy.TRANSFER_INTERMEDIARY_PCT / 100 + Economy.signingFee(buyer.tier, p.salary)
                        a = a.copy(money = a.money + fee, seasonIncome = a.seasonIncome + fee)
                        transitions += "${buyer.name} ejecuta la opción de compra de ${p.fullName} (${NegotiationEngine.money(before.loanBuyOption)}). Cobras ${NegotiationEngine.money(fee)}." to Tone.POSITIVE
                    }
                } else {
                    p = p.copy(loanParentClubId = null, loanBuyOption = 0, clubId = if (p.contractYearsLeft > 0) parentId else null)
                    if (p.isClient) transitions += "${p.fullName} termina su cesión y vuelve a ${clubs[parentId]?.name ?: "su club"}." to Tone.NEUTRAL
                }
            }
            // Precontrato: se incorpora a su nuevo club
            before.preContractClubId?.let { newClub ->
                if (p.clubId == null || p.contractYearsLeft <= 0) {
                    p = p.copy(
                        clubId = newClub, salary = before.preContractSalary, contractYearsLeft = before.preContractYears.coerceAtLeast(1),
                        preContractClubId = null, preContractSalary = 0, preContractYears = 0, clubChangesWhileClient = p.clubChangesWhileClient + 1,
                    )
                    if (p.isClient) transitions += "${p.fullName} se incorpora a ${clubs[newClub]?.name} con su precontrato." to Tone.POSITIVE
                }
            }
            if (p.isClient && !p.retired) p = p.copy(careerLog = appendCareer(before.careerLog, a.season - 1, clubs[before.clubId]?.name ?: "Libre", before.marketValue))
            p
        }
        finalPlayers.chunked(1000).forEach { world.updatePlayers(it.map { p -> p.toEntity() }) }
        if (transitions.isNotEmpty()) postNews(a, *transitions.toTypedArray())
        if (newcomers.isNotEmpty()) world.insertPlayers(newcomers.map { it.toEntity() })

        val retiredClients = finalPlayers.filter { it.retired && clients.any { c -> c.id == it.id } }
        retiredClients.forEach { p ->
            achievements.signal(Signal.Retired(a.season - p.clientSinceSeason + 1, p.clubChangesWhileClient))
            postNews(a, "${p.fullName} se retira. Gracias por todo." to Tone.NEUTRAL)
        }

        // Patrocinios: un año menos
        val deals = commercial.active()
        commercial.updateAll(deals.map { d -> d.copy(yearsLeft = d.yearsLeft - 1, active = d.yearsLeft - 1 > 0) })

        // Gala anual de agencias
        val rivals = commercial.rivals().map { it.toModel() }
        val portfolio = world.rivalClients().map { it.toModel() }.groupBy { it.rivalAgencyId ?: 0 }.mapValues { (_, l) -> l.sumOf { it.marketValue } }
        val ranking = RivalEngine.ranking(a, finalPlayers.filter { it.isClient && !it.retired }, rivals, portfolio)
        val myRank = ranking.indexOfFirst { it.isYou }
        val (prize, rep) = RivalEngine.galaPrize(myRank)
        a = a.copy(money = a.money + commission + prize, reputation = (a.reputation + rep).coerceAtMost(100))
        achievements.signal(Signal.Gala(myRank))
        achievements.signal(Signal.ImageRightsSeason(agencyDao.get()?.imageRightsSeason ?: 0))
        ranking.firstOrNull()?.let { top ->
            if (top.isYou) contracts.insertTrophy(TrophyEntity(season = a.season - 1, title = "Agente del Año", detail = a.name))
            else top.rivalId?.let { id -> commercial.updateRivals(rivals.map { r -> (if (r.id == id) r.copy(awards = r.awards + 1) else r).copy(seasonIncome = 0).toEntity() }) }
        }
        a = a.copy(seasonIncome = 0)

        val clientsNow = finalPlayers.filter { it.isClient && !it.retired }
        val freed = clientsNow.filter { it.clubId == null }
        postNews(
            a,
            "Gala anual: tu agencia queda ${myRank + 1}ª de ${ranking.size}${if (prize > 0) " (premio ${NegotiationEngine.money(prize)})" else ""}." to if (myRank <= 2) Tone.POSITIVE else Tone.NEUTRAL,
            "Fin de temporada ${a.season - 1}." to Tone.POSITIVE,
            *clientsNow.map { p ->
                val before = all.first { it.id == p.id }
                val d = p.ca - before.ca
                "${p.fullName}: CA ${before.ca} → ${p.ca} (${if (d >= 0) "+" else ""}$d)" to if (d > 0) Tone.POSITIVE else Tone.NEUTRAL
            }.toTypedArray(),
            *freed.map { "${it.fullName} queda libre: búscale equipo." to Tone.TENSE }.toTypedArray(),
            *outcome.promoted.filter { c -> clientsNow.any { it.clubId == c.id } }.map { "Ascenso: ${it.name} sube de categoría." to Tone.POSITIVE }.toTypedArray(),
        )
        return a to "Nueva temporada ${a.season}"
    }

    private fun appendCareer(log: String, season: Int, club: String, value: Long): String {
        val entry = "$season|${club.replace("|", " ").replace(";", " ")}|$value"
        return (log.split(';').filter { it.isNotBlank() } + entry).takeLast(20).joinToString(";")
    }

    // ================================================================== reloj de acciones

    /**
     * Mercado: 1 acción principal por día (2 con jet). Deadline Day: reloj por horas (08:00 → 24:00).
     * Temporada: acciones libres.
     */
    private suspend fun spend(hours: Int, main: Boolean = true): Boolean {
        val (a, e) = agencyModel()
        if (a.isDeadlineDay) {
            if (a.hour + hours > 24) return false
            saveAgency(a.copy(hour = a.hour + hours), e)
            return true
        }
        if (!main) return true
        if (a.actionsLeft <= 0) return false
        saveAgency(a.copy(actionsLeft = a.actionsLeft - 1), e)
        return true
    }

    private fun noTime(a: Agency) = when {
        a.isDeadlineDay -> "No te queda tiempo hoy: son las ${a.hour}:00."
        a.phase.isWindow -> "Ya has usado la acción de hoy. Avanza al día siguiente."
        else -> "Has gastado las ${a.actionsFor(a.phase)} acciones de esta semana. Avanza a la siguiente."
    }

    // ================================================================== negociación

    /** Club destino con su etiqueta: baja por lesión en su puesto (solo en temporada). */
    data class ClubOption(val club: Club, val injuryNeed: Boolean)

    /** ¿Qué operación se puede abrir ahora con este jugador? (tipo o null, y el motivo). */
    fun offerMode(p: Player, a: Agency): Pair<NegotiationKind?, String> = when {
        p.clubId == null -> NegotiationKind.FREE_AGENT to "Agente libre: se puede fichar en cualquier momento."
        p.preContractClubId != null -> null to "Ya tiene un precontrato firmado."
        a.phase.isWindow -> NegotiationKind.TRANSFER to "Mercado abierto: traspaso o cesión."
        p.contractYearsLeft <= 1 && a.phase == Phase.SECOND_HALF -> NegotiationKind.FREE_AGENT to "Último año de contrato: puedes firmar un precontrato (Bosman)."
        else -> null to "Los traspasos esperan al mercado. Fuera de él: libres y precontratos en los últimos 6 meses."
    }

    suspend fun suitableClubs(p: Player): List<ClubOption> {
        val a = agency()
        return clubs().values
            .filter { it.id != p.clubId && p.ca in (it.squadQuality - 15)..(it.squadQuality + 30) }
            .map { ClubOption(it, !a.phase.isWindow && WorldSim.injuryNeed(it, a.season, a.dayOrWeek) == p.position) }
            .sortedWith(compareByDescending<ClubOption> { it.injuryNeed }.thenBy { it.club.tier }.thenByDescending { it.club.prestige })
            .take(40)
    }

    suspend fun offerPlayer(playerId: Long, clubId: Long): ActionResult = mutex.withLock {
        val (a, _) = agencyModel()
        val p = player(playerId) ?: return@withLock ActionResult("Jugador no encontrado", ok = false)
        val (kind, why) = offerMode(p, a)
        if (kind == null) return@withLock ActionResult(why, ok = false)
        val club = club(clubId) ?: return@withLock ActionResult("Club no encontrado", ok = false)
        if (negotiations.openCount(playerId, clubId) > 0) return@withLock ActionResult("Ya negocias con ${club.name}.", ok = false)
        if (club.vetoesAgent) return@withLock ActionResult("${club.name} tiene vetada tu agencia. Gasta un favor de director para desbloquearlo.", ok = false)
        if (!a.office.topClubsAccess && club.prestige >= 80) return@withLock ActionResult("${club.name} no atiende llamadas desde una ${a.office.display.lowercase()}. Mejora tu oficina.", ok = false)
        val travel = if (club.country != (club(p.clubId)?.country ?: p.country) && !a.privateJet) GameCalendar.HOURS_TRAVEL else GameCalendar.HOURS_OFFER
        if (!spend(travel)) return@withLock ActionResult(noTime(a), ok = false)

        val injury = !a.phase.isWindow && WorldSim.injuryNeed(club, a.season, a.dayOrWeek) == p.position
        val need = engine.clubNeed(p, club) + if (injury) 0.3 else 0.0
        val trialBonus = if (p.trialClubId == club.id) 0.4 else 0.0
        val interest = (need - 0.45) + a.reputation / 150.0 + club.agentRelation / 200.0 + p.charisma / 400.0 + trialBonus
        val floor = if (a.tutorialStep == Tutorial.Step.OFFER.number) 0.9 else 0.1
        if (rng.nextDouble() > interest.coerceIn(floor, 0.95)) {
            postNews(a, "${club.name} declina tu ofrecimiento de ${p.fullName}." to Tone.TENSE)
            return@withLock ActionResult("${club.name} no está interesado en ${p.lastName}. Prueba con otro club.", ok = false)
        }
        val pre = kind == NegotiationKind.FREE_AGENT && p.clubId != null
        val id = openNegotiation(p, club, kind, preContract = pre)
        tutorialDone(Tutorial.Step.OFFER)
        ActionResult(if (pre) "${club.name} quiere hablar de un precontrato." else "${club.name} quiere hablar. Negociación abierta.", id)
    }

    suspend fun startRenewal(playerId: Long): ActionResult = mutex.withLock {
        val p = player(playerId) ?: return@withLock ActionResult("Jugador no encontrado", ok = false)
        val club = club(p.clubId) ?: return@withLock ActionResult("${p.lastName} no tiene club.", ok = false)
        if (p.contractYearsLeft > 2) return@withLock ActionResult("Al club no le corre prisa: le quedan ${p.contractYearsLeft} años.", ok = false)
        if (negotiations.openCount(playerId, club.id) > 0) return@withLock ActionResult("Ya hay una negociación abierta.", ok = false)
        if (!spend(GameCalendar.HOURS_OFFER)) return@withLock ActionResult(noTime(agency()), ok = false)
        ActionResult("Reunión con ${club.name} para renovar.", openNegotiation(p, club, NegotiationKind.RENEWAL))
    }

    private suspend fun openNegotiation(p: Player, club: Club, kind: NegotiationKind, clausePaid: Long? = null, preContract: Boolean = false): Long {
        val (a, _) = agencyModel()
        val seller = if (kind == NegotiationKind.TRANSFER) club(p.clubId) else null
        val id = negotiations.insert(NegotiationEntity(playerId = p.id, clubId = club.id, kind = kind.name, status = "OPEN", stateJson = "{}"))
        var state = engine.open(id, kind, p, club, seller, a, preContract)
        if (clausePaid != null) state = state.copy(
            sellerAsk = clausePaid, buyerMaxFee = clausePaid, buyerFeeOffer = clausePaid,
            messages = state.messages + ChatMessage(Sender.SYSTEM, "Cláusula depositada: el traspaso está asegurado. Solo quedan los términos personales.", Tone.POSITIVE),
        )
        else state = RivalEngine.rivalBid(state, commercial.rivals().map { it.toModel() }, rng)
        negotiations.update(NegotiationEntity(id, p.id, club.id, kind.name, state.status.name, Codec.negotiation(state)))
        return id
    }

    suspend fun context(s: NegotiationState): NegotiationContext? {
        val p = player(s.playerId) ?: return null
        val club = club(s.clubId) ?: return null
        val kid = world.clients().map { it.toModel() }
            .filter { it.id != p.id && it.age <= 21 && it.clubId != club.id && it.ca < p.ca - 10 }
            .minByOrNull { it.ca }
        return NegotiationContext(p, agency(), club, club(p.clubId), kid)
    }

    fun tacticAvailable(s: NegotiationState, t: PressureTactic, ctx: NegotiationContext) = engine.tacticAvailable(s, t, ctx)
    fun tacticChance(s: NegotiationState, t: PressureTactic, ctx: NegotiationContext) = engine.tacticChance(s, t, ctx)
    fun persuasionChance(s: NegotiationState, arg: PlayerArgument, ctx: NegotiationContext) = engine.persuasionChance(s, arg, ctx)
    fun leverage(s: NegotiationState, ctx: NegotiationContext) = engine.leverage(s, ctx)
    fun greedRatio(s: NegotiationState, t: Terms, p: Player) = engine.greedRatio(s, t, p.marketValue)
    fun playerOfferPct(s: NegotiationState, ctx: NegotiationContext) = engine.playerOfferPct(s, ctx)
    fun sellerMoveAvailable(s: NegotiationState, m: AgentMove, ctx: NegotiationContext) = engine.sellerMoveAvailable(s, m, ctx)
    fun loanAcceptable(s: NegotiationState, ctx: NegotiationContext) = engine.loanAcceptable(s, ctx)
    fun roleCredible(r: SquadRole, ctx: NegotiationContext) = engine.roleCredible(r, ctx)
    fun salaryForFeeAvailable(s: NegotiationState, ctx: NegotiationContext) = engine.salaryForFeeAvailable(s, ctx)

    suspend fun negotiate(negotiationId: Long, move: AgentMove): ActionResult = mutex.withLock {
        val row = negotiations.get(negotiationId) ?: return@withLock ActionResult("Negociación no encontrada", ok = false)
        val s0 = Codec.negotiation(row.stateJson)
        val ctx = context(s0) ?: return@withLock ActionResult("Datos no encontrados", ok = false)
        val (a0, _) = agencyModel()
        // En Deadline Day cada ronda cuesta 1 hora
        if (a0.isDeadlineDay && move !is AgentMove.WalkAway) {
            if (!spend(if (move is AgentMove.Tactic) GameCalendar.HOURS_TACTIC else GameCalendar.HOURS_ROUND, main = false))
                return@withLock ActionResult("Medianoche. El mercado ha cerrado.", ok = false)
        }
        val ctxNow = ctx.copy(agency = agency())
        val s = engine.apply(s0, move, ctxNow)
        if (move is AgentMove.Tactic && move.tactic == PressureTactic.LEAK_FAKE_INTEREST && !s.bluffCaught && s.tacticsUsed.contains(PressureTactic.LEAK_FAKE_INTEREST) && !s0.tacticsUsed.contains(PressureTactic.LEAK_FAKE_INTEREST))
            achievements.signal(Signal.LeakSuccess)
        var msg = ""
        db.withTransaction {
            negotiations.update(row.copy(status = s.status.name, stateJson = Codec.negotiation(s), updatedAt = System.currentTimeMillis()))
            if (s0.isLive && !s.isLive) {
                val (a, e) = agencyModel()
                msg = when (s.status) {
                    NegotiationStatus.AGREED -> finalizeDeal(s, ctxNow.player, a, e).also { tutorialDone(Tutorial.Step.NEGOTIATE) }
                    NegotiationStatus.COLLAPSED -> {
                        applyRelations(s, ctxNow.player, a, e)
                        if (s.collapseReason == "FAX") achievements.signal(Signal.FaxFailed)
                        "La operación se ha caído (${s.collapseReason?.lowercase()})."
                    }
                    else -> {
                        applyRelations(s, ctxNow.player, a, e)
                        if (s.benchThreat && s.kind == NegotiationKind.RENEWAL) "Sin acuerdo. ${ctxNow.player.lastName} se va a la grada." else "Negociación cerrada sin acuerdo."
                    }
                }
            }
        }
        writeMeta()
        ActionResult(msg, negotiationId)
    }

    private suspend fun applyRelations(s: NegotiationState, p: Player, a: Agency, e: AgencyEntity) {
        club(s.clubId)?.let { saveClub(it.copy(agentRelation = (it.agentRelation + s.clubRelationDelta).coerceIn(-100, 100))) }
        s.sellingClubId?.let { id -> club(id)?.let { saveClub(it.copy(agentRelation = (it.agentRelation + s.sellerRelationDelta).coerceIn(-100, 100))) } }
        val rebellion = PressureTactic.FORCE_TRANSFER_REQUEST in s.tacticsUsed
        world.updatePlayer(
            p.copy(
                coachRelation = (p.coachRelation + s.playerCoachDelta).coerceIn(0, 100),
                morale = (p.morale + s.playerMoraleDelta).coerceIn(0, 100),
                charisma = (p.charisma + s.playerCharismaDelta).coerceIn(1, 100),
                agentSatisfaction = (p.agentSatisfaction + s.satisfactionDelta).coerceIn(0, 100),
                frozen = p.frozen || (s.benchThreat && s.kind == NegotiationKind.RENEWAL) || rebellion,
            ).toEntity()
        )
        saveAgency(
            a.copy(
                reputation = (a.reputation + s.reputationDelta).coerceIn(0, 100),
                morality = (a.morality + s.moralityDelta).coerceIn(-100, 100),
                favorsDirector = (a.favorsDirector + s.favorsDirectorDelta).coerceAtLeast(0),
                favorsPress = (a.favorsPress + s.favorsPressDelta).coerceAtLeast(0),
            ),
            e,
        )
        if (s.clubRelationDelta <= -10) postNews(a, "Tu relación con ${club(s.clubId)?.name} se deteriora." to Tone.HOSTILE)
    }

    private suspend fun finalizeDeal(s: NegotiationState, p: Player, a: Agency, e: AgencyEntity): String {
        val buyer = club(s.clubId)!!
        val settlement = Economy.settle(s, a, buyer.tier)
        val t = s.clubOffer
        if (s.preContract) {
            // Precontrato: sigue en su club hasta final de temporada y luego se incorpora
            world.updatePlayer(
                p.copy(
                    preContractClubId = buyer.id, preContractSalary = t.salary, preContractYears = t.years,
                    agentSatisfaction = (p.agentSatisfaction + s.satisfactionDelta + 5).coerceIn(0, 100), morale = (p.morale + 5).coerceAtMost(100),
                ).toEntity()
            )
            saveClub(buyer.copy(agentRelation = (buyer.agentRelation + s.clubRelationDelta).coerceIn(-100, 100)))
            saveAgency(a.copy(money = a.money + settlement.agencyIncome, seasonIncome = a.seasonIncome + settlement.agencyIncome, reputation = (a.reputation + 1).coerceAtMost(100)), e)
            contracts.insert(
                ContractEntity(
                    playerId = p.id, playerName = p.fullName, clubId = buyer.id, kind = "PRECONTRATO", season = a.season, salary = t.salary, years = t.years,
                    signingBonus = t.signingBonus, performanceBonus = t.performanceBonus, releaseClause = t.releaseClause, sellOnPct = t.sellOnPct,
                    agentFeePct = t.agentFeePct, hiddenCommission = t.hiddenCommission, transferFee = 0, agencyIncome = settlement.agencyIncome,
                )
            )
            val line = "PRECONTRATO: ${p.fullName} jugará en ${buyer.name} la próxima temporada. Prima de firma: ${NegotiationEngine.money(settlement.signingFee)}."
            postNews(a, line to Tone.POSITIVE)
            return line
        }
        val movingClub = p.clubId != buyer.id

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
        world.updatePlayer(
            p.copy(
                clubId = buyer.id, salary = t.salary,
                contractYearsLeft = if (s.loanDeal) p.contractYearsLeft.coerceAtLeast(1) else t.years,
                releaseClause = if (s.loanDeal) p.releaseClause else t.releaseClause,
                loanParentClubId = if (s.loanDeal) p.clubId else null, loanBuyOption = if (s.loanDeal) s.loanBuyOption else 0,
                careerLog = if (movingClub) appendCareer(p.careerLog, a.season, buyer.name, p.marketValue) else p.careerLog,
                agentFeePct = t.agentFeePct, morale = (p.morale + s.playerMoraleDelta).coerceIn(0, 100),
                coachRelation = if (movingClub) 60 else (p.coachRelation + s.playerCoachDelta).coerceIn(0, 100),
                mediaExposure = (p.mediaExposure + if (movingClub) 8 else 2).coerceAtMost(100),
                charisma = (p.charisma + s.playerCharismaDelta + if (movingClub && buyer.tier == 1) 5 else 0).coerceIn(1, 100),
                agentSatisfaction = (p.agentSatisfaction + s.satisfactionDelta).coerceIn(0, 100),
                frozen = false, trialClubId = null,
                timesSoldByAgency = p.timesSoldByAgency + if (s.kind == NegotiationKind.TRANSFER && !s.loanDeal) 1 else 0,
                clubChangesWhileClient = p.clubChangesWhileClient + if (movingClub) 1 else 0,
            ).toEntity()
        )
        // Operación puente: el juvenil firma también
        var packageIncome = 0L
        s.packagePlayerId?.let { kidId ->
            player(kidId)?.let { kid ->
                val salary = Valuation.fairSalary(kid.ca, buyer.tier)
                packageIncome = salary * kid.agentFeePct / 100
                world.updatePlayer(kid.copy(clubId = buyer.id, salary = salary, contractYearsLeft = 3, coachRelation = 55, clubChangesWhileClient = kid.clubChangesWhileClient + 1).toEntity())
                postNews(a, "Operación puente: ${kid.fullName} firma también por ${buyer.name}." to Tone.POSITIVE)
            }
        }
        val bigDeal = when {
            settlement.fee >= 50_000_000 -> 4; settlement.fee >= 10_000_000 -> 2; settlement.fee >= 1_000_000 -> 1; else -> 0
        }
        val repGain = s.reputationDelta + bigDeal + if (buyer.tier == 1) 1 else 0
        val income = settlement.agencyIncome + packageIncome
        saveAgency(
            a.copy(
                money = a.money + income, seasonIncome = a.seasonIncome + income,
                reputation = (a.reputation + repGain).coerceIn(0, 100),
                morality = (a.morality + s.moralityDelta).coerceIn(-100, 100),
                favorsDirector = (a.favorsDirector + s.favorsDirectorDelta).coerceAtLeast(0),
                favorsPress = (a.favorsPress + s.favorsPressDelta).coerceAtLeast(0),
            ),
            e,
        )
        contracts.insert(
            ContractEntity(
                playerId = p.id, playerName = p.fullName, clubId = buyer.id, kind = s.kind.name, season = a.season, salary = t.salary, years = t.years,
                signingBonus = t.signingBonus, performanceBonus = t.performanceBonus, releaseClause = t.releaseClause,
                sellOnPct = t.sellOnPct, agentFeePct = t.agentFeePct, hiddenCommission = t.hiddenCommission,
                transferFee = settlement.fee, agencyIncome = income,
            )
        )
        achievements.signal(
            Signal.DealClosed(
                kind = s.kind, fee = settlement.fee, signingBonus = t.signingBonus, hiddenCommission = t.hiddenCommission,
                deadlineHour = if (a.isDeadlineDay) a.hour else null, timesSoldByAgency = p.timesSoldByAgency + if (s.kind == NegotiationKind.TRANSFER) 1 else 0,
                recruitedValue = p.recruitedValue, buyerTier = buyer.tier, wasAmateur = p.recruitedTier == 5,
            )
        )
        // Exclusiva de TV tras un gran fichaje
        if (movingClub && (settlement.fee >= 3_000_000 || buyer.tier == 1) && p.charisma >= 25) {
            val tv = MarketingEngine.tvExclusive(p, settlement.fee, a, rng)
            events.insertAll(
                listOf(
                    GameEvent(
                        kind = EventKind.TV_EXCLUSIVE, playerId = p.id, severity = Severity.OPPORTUNITY, channel = "PRESS",
                        title = "${tv.brand} quiere la exclusiva del fichaje",
                        body = "Entrevista y reportaje de la presentación de ${p.fullName}: ${NegotiationEngine.money(tv.annualValue)}.",
                        choices = listOf(
                            EventChoice("Vender la exclusiva", 1.0, Effect(sponsorDeal = tv, charisma = 4, exposure = 10), "Exclusiva vendida."),
                            EventChoice("Dársela gratis a un periodista amigo", 1.0, Effect(favorsPress = 1, charisma = 2), "Te deben una."),
                        ),
                        season = a.season, stamp = stamp(a),
                    ).toEntity()
                )
            )
        }
        val headline = when {
            s.loanDeal -> "OFICIAL: ${p.fullName} llega cedido a ${buyer.name} (opción de compra ${NegotiationEngine.money(s.loanBuyOption)})."
            s.kind == NegotiationKind.RENEWAL -> "OFICIAL: ${p.fullName} renueva con ${buyer.name} hasta ${a.season + t.years}."
            s.kind == NegotiationKind.FREE_AGENT -> "OFICIAL: ${p.fullName} firma por ${buyer.name} como agente libre."
            else -> "OFICIAL: ${p.fullName} ficha por ${buyer.name} por ${NegotiationEngine.money(settlement.fee)}."
        }
        postNews(a, headline to Tone.POSITIVE, settlement.summary to Tone.POSITIVE)
        if (t.isTrapBonus) postNews(a, "Ojo: las primas de ${p.lastName} son variables trampa (${t.bonusProbability}% realista)." to Tone.TENSE)
        return "$headline\n${settlement.summary}"
    }

    // ================================================================== eventos

    suspend fun resolveEvent(eventId: Long, choiceIndex: Int): ActionResult = mutex.withLock {
        val row = events.get(eventId) ?: return@withLock ActionResult("Evento no encontrado", ok = false)
        if (row.resolved) return@withLock ActionResult("Ya resuelto", ok = false)
        val ev = row.toModel()
        val choice = ev.choices.getOrNull(choiceIndex) ?: return@withLock ActionResult("Opción no válida", ok = false)
        val (a0, e) = agencyModel()
        val res = simulator.resolve(choice, a0, ev.severity)
        val eff = res.effect
        var negotiationId: Long? = null
        var resultText = res.text
        db.withTransaction {
            var a = a0
            val p = ev.playerId?.let { player(it) }
            if (p != null) {
                val leaving = eff.leavesAgency && p.isClient
                val updated = p.copy(
                    morale = (p.morale + eff.morale).coerceIn(0, 100),
                    form = (p.form + eff.form).coerceIn(0, 100),
                    coachRelation = (p.coachRelation + eff.coachRelation).coerceIn(0, 100),
                    charisma = (p.charisma + eff.charisma).coerceIn(1, 100),
                    professionalism = (p.professionalism + eff.professionalism).coerceIn(1, 20),
                    mediaExposure = (p.mediaExposure + eff.exposure).coerceIn(0, 100),
                    injuredWeeks = (p.injuredWeeks + eff.injuryWeeks).coerceAtLeast(0),
                    ca = (p.ca + eff.caDelta).coerceIn(1, 200),
                    agentSatisfaction = (p.agentSatisfaction + eff.satisfaction).coerceIn(0, 100),
                    hasTutor = eff.tutor ?: p.hasTutor,
                    isolatedWeeks = p.isolatedWeeks + eff.isolateWeeks,
                    environment = eff.newEnvironment ?: p.environment,
                    frozen = if (eff.unfreeze) false else p.frozen,
                    isClient = p.isClient && !leaving,
                    rivalAgencyId = if (leaving) commercial.rivals().randomOrNull(rng)?.id else p.rivalAgencyId,
                    agentFeePct = if (ev.kind == EventKind.RIVAL_AGENT_POACHING && res.success && choiceIndex == 0) (p.agentFeePct - 2).coerceAtLeast(2) else p.agentFeePct,
                )
                world.updatePlayer(updated.toEntity())
                if (leaving) postNews(a, "${p.fullName} abandona tu agencia." to Tone.HOSTILE)
                if (eff.clubRelation != 0) club(p.clubId)?.let { saveClub(it.copy(agentRelation = (it.agentRelation + eff.clubRelation).coerceIn(-100, 100))) }
                if (eff.playerIncome > 0) {
                    val cut = MarketingEngine.agencyCut(eff.playerIncome, a)
                    a = a.copy(money = a.money + cut, seasonIncome = a.seasonIncome + cut)
                    resultText += " (+${NegotiationEngine.money(cut)} derechos de imagen)"
                }
                eff.sponsorDeal?.let { d ->
                    commercial.insert(d.copy(playerId = p.id, seasonSigned = a.season).toEntity())
                    if (d.category == SponsorCategory.DOCUMENTARY) achievements.signal(Signal.Documentary)
                    if (d.category == SponsorCategory.TV_EXCLUSIVE) {
                        val cut = MarketingEngine.agencyCut(d.annualValue, a)
                        a = a.copy(money = a.money + cut, seasonIncome = a.seasonIncome + cut)
                    }
                }
                if (eff.cancelSponsors) {
                    val lost = commercial.forPlayer(p.id).filter { it.moralClause }
                    commercial.updateAll(lost.map { it.copy(active = false) })
                    if (lost.isNotEmpty()) resultText += " Se rescinden ${lost.size} patrocinios."
                }
                if (eff.dropHeaviestSponsor) {
                    commercial.forPlayer(p.id).maxByOrNull { it.weeklyHours * 1_000_000L + it.annualValue }?.let { commercial.update(it.copy(active = false)) }
                }
                if (eff.achievementTag == "FIREFIGHTER" && res.success) achievements.signal(Signal.Firefighter)
                if (eff.openNegotiationClubId != null && eff.openNegotiationKind != null && updated.isClient) {
                    val club = club(eff.openNegotiationClubId)
                    if (club != null && negotiations.openCount(p.id, club.id) == 0) {
                        saveAgency(a, e)
                        negotiationId = openNegotiation(
                            updated, club, eff.openNegotiationKind!!,
                            clausePaid = if (ev.kind == EventKind.CLAUSE_TRIGGERED) updated.releaseClause else null,
                        )
                        a = agencyModel().first
                    }
                }
            }
            if (eff.signAsClient) {
                val maxId = world.maxPlayerId() ?: 0L
                val kid = WorldGenerator(rng.nextLong()).makeYouth(maxId + 1, a.agent.nationality, null, 4, amateur = true)
                    .copy(isClient = true, agentFeePct = 10, clientSinceSeason = a.season, recruitedTier = 5, recruitedValue = 0, agentSatisfaction = 75)
                world.insertPlayer(kid.toEntity())
                resultText += " ${kid.fullName} (${kid.age} años, ${kid.position.display.lowercase()}) firma contigo."
            }
            a = a.copy(
                money = a.money + eff.agencyMoney + eff.loan,
                loan = a.loan + eff.loan,
                reputation = (a.reputation + eff.reputation).coerceIn(0, 100),
                morality = (a.morality + eff.morality).coerceIn(-100, 100),
                favorsCoach = (a.favorsCoach + eff.favorsCoach).coerceAtLeast(0),
                favorsDirector = (a.favorsDirector + eff.favorsDirector).coerceAtLeast(0),
                favorsPress = (a.favorsPress + eff.favorsPress).coerceAtLeast(0),
            )
            saveAgency(a, e)
            events.update(row.copy(resolved = true, resultText = resultText))
        }
        writeMeta()
        emitStatusSignals()
        ActionResult(resultText, negotiationId, res.success)
    }

    // ================================================================== scouting y captación

    suspend fun search(filter: ScoutingEngine.SmartFilter, query: String = ""): List<ScoutedPlayer> {
        val a = agency()
        val clubs = clubs()
        val access = ScoutingEngine.access(a)
        val base = if (filter == ScoutingEngine.SmartFilter.SHORTLIST) world.shortlist() else world.allPlayers().filter { !it.isClient }
        val q = query.trim().lowercase()
        return base.asSequence().map { it.toModel() }
            .filter { filter == ScoutingEngine.SmartFilter.SHORTLIST || ScoutingEngine.visible(it, clubs[it.clubId]?.tier, access) }
            .filter { ScoutingEngine.matches(filter, it, clubs[it.clubId]?.tier) }
            .filter { q.isEmpty() || it.fullName.lowercase().contains(q) || (clubs[it.clubId]?.name?.lowercase()?.contains(q) == true) }
            .map { ScoutedPlayer(it, ScoutingEngine.report(it, a), clubs[it.clubId]) }
            .sortedByDescending {
                when (filter) {
                    ScoutingEngine.SmartFilter.UNDERVALUED -> ScoutingEngine.undervaluedScore(it.player, it.club?.tier, a).toInt()
                    ScoutingEngine.SmartFilter.YOUTH -> it.report.pa.mid
                    ScoutingEngine.SmartFilter.UNHAPPY -> 100 - it.player.agentSatisfaction + it.report.ca.mid
                    else -> it.report.ca.mid
                }
            }
            .take(80).toList()
    }

    suspend fun report(p: Player): ScoutReport = ScoutingEngine.report(p, agency())
    suspend fun marketAccess(): MarketAccess = ScoutingEngine.access(agency())

    /** Charla individual: sube moral y confianza; mejor resultado con entornos estables y personalidades receptivas. */
    suspend fun individualTalk(playerId: Long): ActionResult = mutex.withLock {
        val (a, _) = agencyModel()
        val p = player(playerId) ?: return@withLock ActionResult("Jugador no encontrado", ok = false)
        if (!spend(1)) return@withLock ActionResult(noTime(a), ok = false)
        val chance = (0.55 + (a.agent.crisis - 5) * 0.03 + (p.agentSatisfaction - 50) / 200.0 +
            (if (p.environment == Environment.TOXIC) -0.15 else 0.05) - (if (p.personality == Personality.VOLATILE) 0.15 else 0.0)).coerceIn(0.15, 0.95)
        val ok = rng.nextDouble() < chance
        world.updatePlayer(
            p.copy(
                morale = (p.morale + if (ok) 8 else -2).coerceIn(0, 100),
                form = (p.form + if (ok) 4 else 0).coerceIn(0, 100),
                agentSatisfaction = (p.agentSatisfaction + if (ok) 6 else -3).coerceIn(0, 100),
            ).toEntity()
        )
        ActionResult(if (ok) "Buena charla con ${p.firstName}: moral +8, forma +4, confianza +6." else "${p.firstName} no estaba para charlas. Moral −2.", ok = ok)
    }

    /** Buscar patrocinador: genera una oferta según su carisma y división (llega a Dilemas). */
    suspend fun searchSponsor(playerId: Long): ActionResult = mutex.withLock {
        val (a, _) = agencyModel()
        val p = player(playerId) ?: return@withLock ActionResult("Jugador no encontrado", ok = false)
        if (!spend(1)) return@withLock ActionResult(noTime(a), ok = false)
        val deal = MarketingEngine.offer(p, club(p.clubId)?.tier, a, rng)
            ?: return@withLock ActionResult("Ninguna marca quiere a ${p.lastName} ahora mismo. Sube su carisma con minutos, goles y exclusivas.", ok = false)
        events.insertAll(
            listOf(
                GameEvent(
                    kind = EventKind.SPONSORSHIP_OFFER, playerId = p.id, severity = Severity.OPPORTUNITY, channel = "DILEMMA",
                    title = "${deal.brand} quiere a ${p.lastName}",
                    body = "${deal.category.display} · ${deal.tier.display}: ${NegotiationEngine.money(deal.annualValue)}/año durante ${deal.yearsLeft} años, ${deal.weeklyHours} h/semana de campañas.",
                    choices = listOf(
                        EventChoice("Firmar", 1.0, Effect(sponsorDeal = deal, charisma = 2), "Contrato firmado con ${deal.brand}."),
                        EventChoice("Rechazar", 1.0, Effect(), "Rechazado. Su agenda sigue libre."),
                    ),
                    season = a.season, stamp = stamp(a),
                ).toEntity()
            )
        )
        ActionResult("${deal.brand} ha hecho una oferta: la tienes en Mensajes → Dilemas.")
    }

    suspend fun follow(playerId: Long): ActionResult = mutex.withLock {
        val (a, e) = agencyModel()
        val p = player(playerId) ?: return@withLock ActionResult("Jugador no encontrado", ok = false)
        val cost = ScoutingEngine.followCost(p, club(p.clubId)?.tier, a)
        if (a.money < cost) return@withLock ActionResult("No te llega para el viaje (${NegotiationEngine.money(cost)}).", ok = false)
        if (!spend(1)) return@withLock ActionResult(noTime(a), ok = false)
        val a2 = agencyModel().first
        val knowledge = ScoutingEngine.knowledgeAfterFollow(p, a2)
        val updated = p.copy(scoutKnowledge = knowledge, shortlisted = true)
        val rep = ScoutingEngine.report(updated, a2)
        world.updatePlayer(updated.copy(traitKnown = p.traitKnown || rep.traitHint != null).toEntity())
        saveAgency(a2.copy(money = a2.money - cost), agencyModel().second)
        tutorialDone(Tutorial.Step.FOLLOW)
        ActionResult("Informe de ${p.lastName}: CA ${rep.ca} · PA ${rep.pa} (confianza ${rep.confidence}%)${rep.traitHint?.let { " · $it" } ?: ""}")
    }

    suspend fun youthTournament(): ActionResult = mutex.withLock {
        val (a, _) = agencyModel()
        val cost = ScoutingEngine.tournamentCost(a)
        if (a.money < cost) return@withLock ActionResult("El torneo cuesta ${NegotiationEngine.money(cost)}.", ok = false)
        if (!spend(GameCalendar.HOURS_TRAVEL)) return@withLock ActionResult(noTime(a), ok = false)
        val pool = world.regionalYouth().map { it.toModel() }
        val picks = ScoutingEngine.tournamentPicks(pool, a, rng)
        world.updatePlayers(picks.map { it.copy(scoutKnowledge = (it.scoutKnowledge + 20).coerceAtMost(100), shortlisted = true).toEntity() })
        val (a2, e2) = agencyModel()
        saveAgency(a2.copy(money = a2.money - cost), e2)
        ActionResult("Torneo juvenil: ${picks.size} chavales añadidos a tu lista (${picks.joinToString { it.lastName }}).")
    }

    suspend fun toggleShortlist(playerId: Long) = mutex.withLock {
        player(playerId)?.let { world.updatePlayer(it.copy(shortlisted = !it.shortlisted).toEntity()) }
    }

    suspend fun recruit(playerId: Long): ActionResult = mutex.withLock {
        val (a, _) = agencyModel()
        val p = player(playerId) ?: return@withLock ActionResult("Jugador no encontrado", ok = false)
        if (p.rivalAgencyId != null) return@withLock ActionResult("${p.lastName} ya tiene agente. Usa el poaching.", ok = false)
        slotProblem(p, a)?.let { return@withLock ActionResult(it, ok = false) }
        if (!spend(GameCalendar.HOURS_OFFER)) return@withLock ActionResult(noTime(a), ok = false)
        val tutorialRecruit = a.tutorialStep in Tutorial.Step.FOLLOW.number..Tutorial.Step.RECRUIT.number
        val chance = if (tutorialRecruit) 1.0 else Economy.recruitChance(p, a)
        val tier = club(p.clubId)?.tier ?: 4
        return@withLock if (rng.nextDouble() < chance) {
            world.updatePlayer(
                p.copy(
                    isClient = true, agentFeePct = Economy.recruitFeePct(a), shortlisted = false, agentSatisfaction = 65,
                    clientSinceSeason = a.season, recruitedTier = tier, recruitedValue = p.marketValue, clubChangesWhileClient = 0, timesSoldByAgency = 0,
                ).toEntity()
            )
            postNews(a, "${p.fullName} firma con tu agencia." to Tone.POSITIVE)
            if (tutorialRecruit) { val (t, te) = agencyModel(); saveAgency(t.copy(tutorialStep = Tutorial.Step.OFFER.number), te) }
            writeMeta(); emitStatusSignals()
            ActionResult("¡${p.fullName} es tu nuevo cliente!")
        } else ActionResult("${p.fullName} prefiere esperar a otra oferta.", ok = false)
    }

    /** Poaching: robar a un jugador descontento con su agente rival. */
    suspend fun poach(playerId: Long, feePct: Int): ActionResult = mutex.withLock {
        val (a, _) = agencyModel()
        val p = player(playerId) ?: return@withLock ActionResult("Jugador no encontrado", ok = false)
        val rivalId = p.rivalAgencyId ?: return@withLock ActionResult("${p.lastName} no tiene agente.", ok = false)
        slotProblem(p, a)?.let { return@withLock ActionResult(it, ok = false) }
        if (!spend(GameCalendar.HOURS_OFFER)) return@withLock ActionResult(noTime(a), ok = false)
        val rivals = commercial.rivals().map { it.toModel() }
        val rival = rivals.first { it.id == rivalId }
        val chance = ScoutingEngine.poachChance(p, a, rival.reputation, feePct)
        val ok = rng.nextDouble() < chance
        commercial.updateRivals(rivals.map { if (it.id == rivalId) it.copy(relation = (it.relation - if (ok) 20 else 5).coerceAtLeast(-100)).toEntity() else it.toEntity() })
        if (ok) {
            world.updatePlayer(
                p.copy(
                    isClient = true, rivalAgencyId = null, agentFeePct = feePct, agentSatisfaction = 70, shortlisted = false,
                    clientSinceSeason = a.season, recruitedTier = club(p.clubId)?.tier ?: 4, recruitedValue = p.marketValue,
                    clubChangesWhileClient = 0, timesSoldByAgency = 0,
                ).toEntity()
            )
            val (a2, e2) = agencyModel()
            saveAgency(a2.copy(morality = (a2.morality - 4).coerceAtLeast(-100)), e2)
            postNews(a, "Golpe en el mercado de agentes: ${p.fullName} deja ${rival.name} y firma contigo." to Tone.POSITIVE)
            achievements.signal(Signal.PoachSuccess)
            writeMeta(); emitStatusSignals()
            ActionResult("¡Robado! ${p.fullName} rompe con ${rival.boss}.")
        } else {
            world.updatePlayer(p.copy(agentSatisfaction = (p.agentSatisfaction + 5).coerceAtMost(100)).toEntity())
            ActionResult("${p.lastName} se queda con ${rival.name}. ${rival.boss} ya sabe que fuiste a por él.", ok = false)
        }
    }

    // ================================================================== cartera por tipos

    suspend fun clientType(p: Player): ClientType = ClientType.of(p, club(p.clubId)?.tier)

    /** ¿Hay plaza para este jugador según su tipo? null = sí. */
    private suspend fun slotProblem(p: Player, a: Agency): String? {
        val type = clientType(p)
        val used = world.clients().map { it.toModel() }.count { clientType(it) == type }
        val max = a.slotsFor(type)
        return if (used >= max) "No te quedan plazas de ${type.display.lowercase()} ($used/$max). Mejora la oficina o libera a alguien." else null
    }

    // ================================================================== pruebas (promesas) y míster (profesionales)

    suspend fun trialClubs(p: Player): List<Club> =
        clubs().values.filter { Trials.suitable(p, it) && !it.vetoesAgent }
            .sortedWith(compareBy<Club> { it.tier }.thenByDescending { it.prestige }).take(25)

    /** Llevar a una promesa a una prueba: funciona con el mercado cerrado. */
    suspend fun trial(playerId: Long, clubId: Long): ActionResult = mutex.withLock {
        val (a, _) = agencyModel()
        val p = player(playerId) ?: return@withLock ActionResult("Jugador no encontrado", ok = false)
        val club = club(clubId) ?: return@withLock ActionResult("Club no encontrado", ok = false)
        if (!Trials.available(p, club(p.clubId)?.tier)) return@withLock ActionResult("Las pruebas son para promesas (≤ 20 años, sin club o en 3ª/4ª).", ok = false)
        if (a.money < Trials.COST) return@withLock ActionResult("La prueba cuesta ${NegotiationEngine.money(Trials.COST)} entre viaje y alojamiento.", ok = false)
        if (!spend(GameCalendar.HOURS_OFFER)) return@withLock ActionResult(noTime(a), ok = false)
        val tutorial = a.tutorialStep == Tutorial.Step.OFFER.number
        val ok = rng.nextDouble() < if (tutorial) 0.95 else Trials.chance(p, club, a)
        val knowledge = (p.scoutKnowledge + 20).coerceAtMost(100)
        val (a2, e2) = agencyModel()
        saveAgency(a2.copy(money = a2.money - Trials.COST), e2)
        if (!ok) {
            world.updatePlayer(p.copy(scoutKnowledge = knowledge, morale = (p.morale - 3).coerceAtLeast(0)).toEntity())
            postNews(a, "${p.fullName} no convence en la prueba con ${club.name}." to Tone.TENSE)
            return@withLock ActionResult("${club.name} no lo ve todavía. ${p.firstName} vuelve algo tocado (moral −3). Prueba en otro club.", ok = false)
        }
        world.updatePlayer(p.copy(scoutKnowledge = knowledge, morale = (p.morale + 6).coerceAtMost(100), trialClubId = club.id).toEntity())
        postNews(a, "${p.fullName} brilla en la prueba con ${club.name}." to Tone.POSITIVE)
        val kind = when {
            p.clubId == null -> NegotiationKind.FREE_AGENT
            a.phase.isWindow -> NegotiationKind.TRANSFER
            else -> null
        }
        if (kind == null) return@withLock ActionResult("¡${club.name} quiere a ${p.lastName}! Te llamará en cuanto abra el mercado (tendrás ventaja al ofrecérselo).")
        val id = openNegotiation(player(playerId)!!, club, kind)
        tutorialDone(Tutorial.Step.OFFER)
        ActionResult("¡${club.name} quiere a ${p.lastName}! Negociación abierta.", id)
    }

    /** Reunión con el entrenador de un profesional: confianza y minutos. */
    suspend fun coachMeeting(playerId: Long): ActionResult = mutex.withLock {
        val (a, _) = agencyModel()
        val p = player(playerId) ?: return@withLock ActionResult("Jugador no encontrado", ok = false)
        val club = club(p.clubId) ?: return@withLock ActionResult("${p.lastName} no tiene club.", ok = false)
        if (!spend(1)) return@withLock ActionResult(noTime(a), ok = false)
        val ok = rng.nextDouble() < Network.coachMeetingChance(p, club, a)
        world.updatePlayer(
            p.copy(
                coachRelation = (p.coachRelation + if (ok) 12 else -3).coerceIn(0, 100),
                morale = (p.morale + if (ok) 4 else 0).coerceAtMost(100),
                agentSatisfaction = (p.agentSatisfaction + if (ok) 3 else 0).coerceAtMost(100),
            ).toEntity()
        )
        ActionResult(
            if (ok) "El míster de ${club.name} se compromete a darle más minutos a ${p.lastName} (confianza +12)."
            else "El míster de ${club.name} no quiere que el agente le diga a quién alinear (confianza −3).",
            ok = ok,
        )
    }

    // ================================================================== red de contactos y entorno

    suspend fun dinnerWithCoach(): ActionResult = mutex.withLock {
        val (a, _) = agencyModel()
        if (a.money < Network.DINNER_COST) return@withLock ActionResult("No te llega ni para la cena.", ok = false)
        if (!spend(2)) return@withLock ActionResult(noTime(a), ok = false)
        val (a2, e2) = agencyModel()
        val ok = rng.nextDouble() < Network.dinnerChance(a2)
        saveAgency(a2.copy(money = a2.money - Network.DINNER_COST, favorsCoach = a2.favorsCoach + if (ok) 1 else 0), e2)
        ActionResult(if (ok) "Cena productiva: un entrenador te debe un favor." else "Buena cena, pero nada más.", ok = ok)
    }

    suspend fun pressExclusive(playerId: Long): ActionResult = mutex.withLock {
        val (a, _) = agencyModel()
        val p = player(playerId) ?: return@withLock ActionResult("Jugador no encontrado", ok = false)
        if (!spend(1)) return@withLock ActionResult(noTime(a), ok = false)
        val (a2, e2) = agencyModel()
        world.updatePlayer(p.copy(charisma = (p.charisma + Network.exclusiveCharisma(p)).coerceAtMost(100), mediaExposure = (p.mediaExposure + 5).coerceAtMost(100)).toEntity())
        saveAgency(a2.copy(favorsPress = a2.favorsPress + 1), e2)
        ActionResult("Exclusiva real sobre ${p.lastName}. Un periodista te debe una.")
    }

    suspend fun useCoachFavor(playerId: Long): ActionResult = mutex.withLock {
        val (a, e) = agencyModel()
        if (a.favorsCoach <= 0) return@withLock ActionResult("No tienes favores con entrenadores.", ok = false)
        val p = player(playerId) ?: return@withLock ActionResult("Jugador no encontrado", ok = false)
        world.updatePlayer(p.copy(coachRelation = (p.coachRelation + 25).coerceAtMost(100), morale = (p.morale + 6).coerceAtMost(100)).toEntity())
        saveAgency(a.copy(favorsCoach = a.favorsCoach - 1), e)
        ActionResult("El míster le dará minutos a ${p.lastName}.")
    }

    suspend fun usePressFavor(playerId: Long): ActionResult = mutex.withLock {
        val (a, e) = agencyModel()
        if (a.favorsPress <= 0) return@withLock ActionResult("No tienes favores con periodistas.", ok = false)
        val p = player(playerId) ?: return@withLock ActionResult("Jugador no encontrado", ok = false)
        world.updatePlayer(p.copy(charisma = (p.charisma + 6).coerceAtMost(100)).toEntity())
        saveAgency(a.copy(favorsPress = a.favorsPress - 1, reputation = (a.reputation + 1).coerceAtMost(100)), e)
        ActionResult("Artículo elogioso sobre ${p.lastName}.")
    }

    suspend fun useDirectorFavor(clubId: Long): ActionResult = mutex.withLock {
        val (a, e) = agencyModel()
        if (a.favorsDirector <= 0) return@withLock ActionResult("No tienes favores con directores deportivos.", ok = false)
        val c = club(clubId) ?: return@withLock ActionResult("Club no encontrado", ok = false)
        saveClub(c.copy(agentRelation = maxOf(c.agentRelation, Network.UNVETO_RELATION) + 10))
        saveAgency(a.copy(favorsDirector = a.favorsDirector - 1), e)
        ActionResult("${c.name} vuelve a cogerte el teléfono.")
    }

    suspend fun setTutor(playerId: Long, on: Boolean): ActionResult = mutex.withLock {
        val p = player(playerId) ?: return@withLock ActionResult("Jugador no encontrado", ok = false)
        world.updatePlayer(p.copy(hasTutor = on, agentSatisfaction = (p.agentSatisfaction + if (on) 5 else -3).coerceIn(0, 100)).toEntity())
        if (on) { val (a, e) = agencyModel(); saveAgency(a.copy(morality = (a.morality + 2).coerceAtMost(100)), e) }
        ActionResult(if (on) "Tutor asignado a ${p.lastName} (${Economy.TUTOR_WEEKLY} €/semana)." else "Tutor retirado.")
    }

    suspend fun isolate(playerId: Long): ActionResult = mutex.withLock {
        val (a, e) = agencyModel()
        val cost = 8_000L
        if (a.money < cost) return@withLock ActionResult("Aislar al jugador cuesta ${NegotiationEngine.money(cost)}.", ok = false)
        val p = player(playerId) ?: return@withLock ActionResult("Jugador no encontrado", ok = false)
        world.updatePlayer(p.copy(isolatedWeeks = p.isolatedWeeks + 10, morale = (p.morale - 3).coerceAtLeast(0)).toEntity())
        saveAgency(a.copy(money = a.money - cost), e)
        ActionResult("${p.lastName} vivirá 10 semanas lejos de su entorno.")
    }

    suspend fun sponsorsOf(playerId: Long): List<SponsorDeal> = commercial.forPlayer(playerId).map { it.toModel() }

    suspend fun cancelSponsor(deal: SponsorDeal): ActionResult = mutex.withLock {
        commercial.forPlayer(deal.playerId).firstOrNull { it.id == deal.id }?.let { commercial.update(it.copy(active = false)) }
        ActionResult("Contrato con ${deal.brand} rescindido.")
    }

    suspend fun releaseClient(playerId: Long): ActionResult = mutex.withLock {
        val p = player(playerId) ?: return@withLock ActionResult("Jugador no encontrado", ok = false)
        world.updatePlayer(p.copy(isClient = false, hasTutor = false).toEntity())
        val (a, e) = agencyModel()
        saveAgency(a.copy(reputation = (a.reputation - 1).coerceAtLeast(0)), e)
        writeMeta()
        ActionResult("Has desvinculado a ${p.fullName}.")
    }

    suspend fun buyUpgrade(u: Economy.Upgrade): ActionResult = mutex.withLock {
        val (a, e) = agencyModel()
        Economy.upgradeLockedReason(a, u)?.let { return@withLock ActionResult(it, ok = false) }
        val cost = Economy.upgradeCost(a, u) ?: return@withLock ActionResult("Ya está al máximo.", ok = false)
        val next = Economy.buy(a, u) ?: return@withLock ActionResult("Te faltan ${NegotiationEngine.money(cost - a.money)}.", ok = false)
        saveAgency(next, e)
        postNews(next, "${u.display}: hecho (−${NegotiationEngine.money(cost)})." to Tone.POSITIVE)
        writeMeta(); emitStatusSignals()
        ActionResult("${u.display}: hecho.")
    }

    suspend fun requestLoan(): ActionResult = mutex.withLock {
        val (a, e) = agencyModel()
        val available = simulator.maxLoan(a) - a.loan
        if (available <= 0) return@withLock ActionResult("El banco no te presta más.", ok = false)
        saveAgency(a.copy(money = a.money + available, loan = a.loan + available), e)
        ActionResult("Préstamo de ${NegotiationEngine.money(available)} al 1% semanal.")
    }

    suspend fun setTitle(title: String) = mutex.withLock {
        val (a, e) = agencyModel()
        saveAgency(a.copy(agent = a.agent.copy(title = title)), e)
    }

    // ================================================================== mundo

    suspend fun standings(): Map<League, List<Club>> {
        val clubs = clubs().values
        return leagues().associateWith { l -> WorldSim.standings(clubs.filter { it.leagueId == l.id }) }
    }

    suspend fun ranking(): List<RivalEngine.RankingRow> {
        val a = agency()
        val rivals = commercial.rivals().map { it.toModel() }
        val portfolio = world.rivalClients().map { it.toModel() }.groupBy { it.rivalAgencyId ?: 0 }.mapValues { (_, l) -> l.sumOf { it.marketValue } }
        return RivalEngine.ranking(a, world.clients().map { it.toModel() }, rivals, portfolio)
    }

    suspend fun vetoedClubs(): List<Club> = clubs().values.filter { it.vetoesAgent }.sortedBy { it.agentRelation }

    fun close() = db.close()

    companion object {
        fun moneyLabel(v: Long) = NegotiationEngine.money(v)
        fun pct(v: Double) = (v * 100).roundToLong()
    }
}
