package com.agentemanager.core.engine

import com.agentemanager.core.model.*
import kotlin.math.roundToLong
import kotlin.random.Random

/**
 * Simulador de eventos dinámicos. Mezcla dilemas genéricos (fiesta, míster, lesión, redes, patrocinio…)
 * con el catálogo de Entorno × Marketing × Rendimiento ([EnvironmentEvents]).
 * La probabilidad por cliente y semana es 0.22 × riesgoEntorno × riesgoPersonalidad (+ marketing).
 */
class EventSimulator(private val rng: Random = Random.Default) {

    /** La habilidad de gestión de crisis del agente suma probabilidad en los eventos de crisis. */
    fun resolve(choice: EventChoice, agency: Agency? = null, severity: Severity = Severity.INFO): Resolution {
        val bonus = if (agency != null && severity == Severity.CRISIS) (agency.agent.crisis - 5) * 0.015 else 0.0
        val ok = rng.nextDouble() < (choice.successChance + bonus)
        return if (ok) Resolution(choice.success, choice.successText, true)
        else Resolution(choice.failure, choice.failureText.ifBlank { choice.successText }, false)
    }

    fun weeklyEvents(
        clients: List<Player>,
        clubs: Map<Long, Club>,
        agency: Agency,
        deals: Map<Long, List<SponsorDeal>> = emptyMap(),
    ): List<GameEvent> {
        val out = mutableListOf<GameEvent>()
        for (p in clients) {
            val club = p.clubId?.let { clubs[it] }
            val myDeals = deals[p.id].orEmpty()
            val ctx = EventContext(p, club, agency, myDeals, rng)
            val chance = (0.22 + agency.marketers * 0.02) * p.environment.eventRisk.coerceIn(0.6, 1.5) *
                p.personality.crisisRisk.coerceIn(0.6, 1.4) * (if (p.isolatedWeeks > 0) 0.6 else 1.0)
            if (rng.nextDouble() > chance) continue
            // 55% catálogo de entorno/marketing, 45% genéricos
            val ev = if (rng.nextDouble() < 0.55) EnvironmentEvents.pick(ctx) ?: generic(ctx) else generic(ctx) ?: EnvironmentEvents.pick(ctx)
            ev?.let { out += it }
        }
        if (agency.reputation < 90 && rng.nextDouble() < 0.03 + (if (agency.morality < -40) 0.04 else 0.0)) out += hiddenCommissionProbe()
        if (agency.money < 0 && agency.loan < maxLoan(agency) && rng.nextDouble() < 0.5) out += loanOffer(agency)
        if (clients.size < 2 && rng.nextDouble() < 0.4) out += amateurTryout()
        return out
    }

    fun maxLoan(a: Agency): Long = 40_000L + a.reputation * 4_000L + a.officeLevel * 20_000L

    private fun generic(c: EventContext): GameEvent? {
        val p = c.player
        val club = c.club
        val a = c.agency
        val candidates = buildList<Pair<Double, () -> GameEvent?>> {
            add((21 - p.professionalism) * p.personality.partyRisk * 0.6 to { party(p, club) })
            if (club != null && p.seasonMinutes < 300 * a.dayOrWeek / 4 + 60) add((p.ambition + p.temperament) * 0.6 to { coachConflict(p, club, a) })
            if (p.injuredWeeks > 0) add(15.0 to { injury(p) })
            add((p.temperament + p.mediaExposure / 10) * 0.5 * p.personality.crisisRisk to { socialCrisis(p) })
            add((p.charisma / 4.0 + a.marketers * 3) * p.personality.marketing to { sponsorship(c) })
            add(p.charisma / 8.0 to { mediaVsTraining(p) })
            if (club != null && p.contractYearsLeft <= 1) add(12.0 to { renewalApproach(p, club) })
            if (p.age <= 21 && p.form > 70) add(6.0 to { breakthrough(p) })
        }
        return pickWeighted(candidates)?.invoke()
    }

    /** Eventos diarios en ventana: consultas, cláusulas pagadas, ofertas desesperadas y robos de rivales. */
    fun dailyMarketEvents(clients: List<Player>, clubs: List<Club>, agency: Agency): List<GameEvent> {
        val out = mutableListOf<GameEvent>()
        val deadline = agency.isDeadlineDay
        for (p in clients) {
            if (p.retired) continue
            // Cláusula baja: un club la paga
            if (p.clubId != null && p.releaseClause in 1..(p.marketValue * 13 / 10) && rng.nextDouble() < 0.06) {
                val buyer = clubs.filter { it.id != p.clubId && it.transferBudget > p.releaseClause && p.ca >= it.squadQuality - 5 }.randomOrNull(rng)
                if (buyer != null) { out += clauseTriggered(p, buyer); continue }
            }
            val base = if (deadline) 0.45 else 0.10 + agency.reputation / 500.0
            if (rng.nextDouble() > base) continue
            val suitable = clubs.filter {
                it.id != p.clubId && !it.vetoesAgent && (agency.office.topClubsAccess || it.prestige < 80) &&
                    p.ca in (it.squadQuality - 12)..(it.squadQuality + 25)
            }
            if (suitable.isEmpty()) continue
            val club = suitable[rng.nextInt(suitable.size)]
            out += if (deadline) deadlineOffer(p, club) else clubInquiry(p, club)
        }
        return out
    }

    /** Un rival intenta robarte un cliente descontento. */
    fun rivalPoachAttempt(p: Player, rival: RivalAgency): GameEvent = GameEvent(
        kind = EventKind.RIVAL_AGENT_POACHING, playerId = p.id, severity = Severity.CRISIS, channel = "PRESS",
        title = "${rival.style.display} ronda a ${p.lastName}",
        body = "${rival.boss} (${rival.name}) le promete el doble de sueldo. ${p.firstName} duda (satisfacción contigo: ${p.agentSatisfaction}).",
        choices = listOf(
            EventChoice("Bajar tu comisión 2 puntos", 0.85, Effect(satisfaction = 15, morale = 4, morality = 3), "Se queda contigo. Te sale caro, pero se queda.", Effect(leavesAgency = true), "Se va igualmente."),
            EventChoice("Recordarle quién lo sacó de abajo", 0.3 + p.loyalty / 25.0 + p.agentSatisfaction / 200.0, Effect(satisfaction = 6), "Lealtad renovada.", Effect(leavesAgency = true, reputation = -1), "Rompe contigo."),
            EventChoice("Contraatacar: filtrar trapos sucios del rival", 0.5, Effect(favorsPress = -1, satisfaction = 4, morality = -6), "El rival queda retratado.", Effect(reputation = -2, leavesAgency = true, morality = -6), "Te sale el tiro por la culata."),
        ),
    )

    // ------------------------------------------------------------ plantillas genéricas

    private fun party(p: Player, club: Club?) = GameEvent(
        kind = EventKind.PARTY_BEFORE_MATCH, playerId = p.id, severity = Severity.WARNING,
        title = "${p.lastName} de fiesta antes del partido",
        body = "Un vídeo de ${p.fullName} en una discoteca a las 3:00 circula por los grupos de WhatsApp. " +
            "Mañana ${club?.name ?: "su equipo"} juega un partido clave.",
        choices = listOf(
            EventChoice(
                "Llamar a la prensa y tapar el vídeo", 0.45 + p.charisma / 300.0,
                Effect(agencyMoney = -3_000, favorsPress = -1), "Cobras un favor y el vídeo desaparece.",
                Effect(agencyMoney = -3_000, coachRelation = -15, exposure = 10, reputation = -2, morale = -5),
                "El vídeo sale igualmente y ahora además parece que lo intentaste tapar.",
            ),
            EventChoice(
                "Echarle la bronca y que pida perdón al míster", 0.5 + p.professionalism / 40.0,
                Effect(professionalism = 1, coachRelation = 5, morale = -4, morality = 3), "Lo entiende. Pide perdón y entrena el doble.",
                Effect(morale = -12, coachRelation = -8, satisfaction = -8), "Se enfada contigo: \"Tú eres mi agente, no mi padre\".",
            ),
            EventChoice("No hacer nada", 1.0, Effect(form = -12, coachRelation = -10), "Juega fatal y el entrenador lo sabe."),
        ),
    )

    private fun coachConflict(p: Player, club: Club, a: Agency) = GameEvent(
        kind = EventKind.COACH_CONFLICT, playerId = p.id, severity = Severity.WARNING,
        title = "${p.lastName} no juega y está harto",
        body = "${p.fullName} lleva semanas sin minutos en ${club.name}. Te pide que hagas algo.",
        choices = buildList {
            if (a.favorsCoach > 0) add(EventChoice("Cobrar un favor al entrenador", 1.0, Effect(favorsCoach = -1, coachRelation = 25, morale = 10, satisfaction = 6), "El míster te debía una. Titular el domingo."))
            add(
                EventChoice(
                    "Reunirte con el entrenador", 0.4 + club.agentRelation / 200.0 + p.form / 300.0,
                    Effect(coachRelation = 15, morale = 8, satisfaction = 4), "El míster promete darle oportunidades.",
                    Effect(coachRelation = -5, clubRelation = -5), "El entrenador no tolera que los agentes opinen de alineaciones.",
                )
            )
            add(
                EventChoice(
                    "Declaraciones públicas pidiendo minutos", 0.35,
                    Effect(exposure = 10, coachRelation = 5, morale = 5, morality = -2), "La presión mediática funciona.",
                    Effect(coachRelation = -25, clubRelation = -10, exposure = 15), "Guerra abierta con el entrenador.",
                )
            )
            add(EventChoice("Pedirle paciencia y trabajo extra", 0.5 + p.professionalism / 40.0, Effect(form = 8, professionalism = 1, morale = -2), "Se mata a entrenar.", Effect(morale = -10, satisfaction = -8), "Siente que no le defiendes."))
        },
    )

    private fun injury(p: Player) = GameEvent(
        kind = EventKind.INJURY, playerId = p.id, severity = Severity.CRISIS,
        title = "Lesión de ${p.lastName}: ¿forzar o esperar?",
        body = "Los médicos estiman ${p.injuredWeeks} semanas de baja. El club quiere acelerar con infiltraciones.",
        choices = listOf(
            EventChoice(
                "Aceptar las infiltraciones", if (p.trait == HiddenTrait.GLASS) 0.3 else 0.55,
                Effect(injuryWeeks = -p.injuredWeeks, coachRelation = 10, clubRelation = 5, morality = -3), "Vuelve antes y el club te lo agradece.",
                Effect(injuryWeeks = 6, caDelta = -3, morale = -10), "Recaída. La lesión se cronifica.",
            ),
            EventChoice("Especialista externo (5 k€)", 0.85, Effect(agencyMoney = -5_000, injuryWeeks = -1, morale = 6, morality = 3), "Recuperación limpia.", Effect(agencyMoney = -5_000, clubRelation = -5), "Los médicos del club se sienten desautorizados."),
            EventChoice("Respetar los plazos", 1.0, Effect(morale = 2, morality = 2), "Recuperación conservadora y sin riesgos."),
        ),
    )

    private fun socialCrisis(p: Player) = GameEvent(
        kind = EventKind.SOCIAL_MEDIA_CRISIS, playerId = p.id, severity = Severity.CRISIS, channel = "PRESS",
        title = "Polémica en redes: ${p.lastName}",
        body = "${p.fullName} ha respondido a un aficionado con un insulto. Es trending topic.",
        choices = listOf(
            EventChoice("Comunicado de disculpa", 0.7, Effect(exposure = 3), "Disculpa aceptada. En 48 h nadie se acuerda.", Effect(charisma = -4, exposure = 8), "El comunicado suena falso."),
            EventChoice(
                "Convertirlo en marca: \"sin filtros\"", 0.3 + p.charisma / 200.0,
                Effect(charisma = 8, exposure = 15, playerIncome = 30_000, morality = -2), "Una marca de streetwear quiere su imagen rebelde.",
                Effect(charisma = -8, exposure = 10, clubRelation = -8, cancelSponsors = true), "Los patrocinadores huyen.",
            ),
            EventChoice("Que cierre las redes un mes", 1.0, Effect(exposure = -10, morale = -4, charisma = -2), "Desconexión total."),
        ),
    )

    private fun sponsorship(c: EventContext): GameEvent? {
        val p = c.player
        val deal = MarketingEngine.offer(p, c.club?.tier, c.agency, rng) ?: return null
        val cut = MarketingEngine.agencyCut(deal.annualValue, c.agency)
        return GameEvent(
            kind = EventKind.SPONSORSHIP_OFFER, playerId = p.id, severity = Severity.OPPORTUNITY,
            title = "${deal.brand} quiere a ${p.lastName}",
            body = "${deal.category.display} · ${deal.tier.display}: ${NegotiationEngine.money(deal.annualValue)}/año durante ${deal.yearsLeft} año(s). " +
                "${deal.weeklyHours} h/semana de campañas. Tu agencia cobraría ${NegotiationEngine.money(cut)}/año." +
                (if (deal.category.risky) " ⚠ Casa de apuestas: dinero fácil, imagen dudosa." else ""),
            choices = listOf(
                EventChoice("Firmar", 1.0, Effect(sponsorDeal = deal, exposure = 6, charisma = 2, morality = if (deal.category.risky) -4 else 0), "Contrato firmado."),
                EventChoice(
                    "Negociar más dinero (+30%)", 0.35 + c.agency.agent.marketing / 50.0,
                    Effect(sponsorDeal = deal.copy(annualValue = (deal.annualValue * 1.3).roundToLong()), exposure = 6), "La marca cede.",
                    Effect(), "La marca se retira.",
                ),
                EventChoice("Rechazar: primero el fútbol", 1.0, Effect(professionalism = 1, coachRelation = 3, morality = 2), "El míster valora su compromiso."),
            ),
        )
    }

    private fun mediaVsTraining(p: Player) = GameEvent(
        kind = EventKind.MEDIA_VS_TRAINING, playerId = p.id, severity = Severity.INFO,
        title = "Agenda de ${p.lastName}: ¿focos o gimnasio?",
        body = "Una televisión quiere un reportaje y un podcast lo invita. El preparador físico pide sesiones extra.",
        choices = listOf(
            EventChoice("Priorizar medios", 1.0, Effect(exposure = 10, charisma = 5, form = -4), "Su imagen crece. Su físico, no tanto."),
            EventChoice("Priorizar entrenamiento", 1.0, Effect(form = 8, coachRelation = 4), "Llega en un pico de forma."),
            EventChoice("Equilibrio", 0.6, Effect(exposure = 4, form = 3, charisma = 2), "Medio y medio, sin dramas.", Effect(form = -2), "Ni lo uno ni lo otro."),
        ),
    )

    private fun renewalApproach(p: Player, club: Club) = GameEvent(
        kind = EventKind.RENEWAL_APPROACH, playerId = p.id, severity = Severity.OPPORTUNITY, channel = "NEGOTIATION",
        title = "${club.name} quiere renovar a ${p.lastName}",
        body = "Le queda ${p.contractYearsLeft} año de contrato. El director deportivo te cita.",
        choices = listOf(
            EventChoice("Sentarse a negociar", 1.0, Effect(openNegotiationClubId = club.id, openNegotiationKind = NegotiationKind.RENEWAL), "Abres la negociación de renovación."),
            EventChoice("Dar largas (subir su precio)", 0.6, Effect(clubRelation = -4, morale = 2), "El club se pone nervioso. Bien.", Effect(clubRelation = -10), "Se lo toman mal."),
        ),
    )

    private fun breakthrough(p: Player) = GameEvent(
        kind = EventKind.BREAKTHROUGH, playerId = p.id, severity = Severity.OPPORTUNITY, channel = "PRESS",
        title = "${p.lastName} está explotando",
        body = "Tres partidos seguidos siendo el mejor. Los ojeadores de media Europa toman nota.",
        choices = listOf(
            EventChoice("Venderlo a la prensa como el nuevo crack", 0.6, Effect(charisma = 10, exposure = 10, reputation = 1, favorsPress = 1), "Portadas. Un periodista te debe la exclusiva.", Effect(morale = -5, form = -6), "La presión le pesa."),
            EventChoice("Protegerlo del ruido", 1.0, Effect(form = 5, caDelta = 1, morality = 3), "Sigue creciendo en silencio."),
        ),
    )

    private fun hiddenCommissionProbe() = GameEvent(
        kind = EventKind.HIDDEN_COMMISSION_PROBE, playerId = null, severity = Severity.CRISIS, channel = "PRESS",
        title = "La federación revisa contratos de intermediarios",
        body = "Una auditoría pide documentación de tus últimas operaciones.",
        choices = listOf(
            EventChoice("Entregarlo todo", 0.8, Effect(reputation = 1, morality = 3), "Todo en regla. Sales reforzado.", Effect(agencyMoney = -50_000, reputation = -6), "Encuentran irregularidades: multa y titulares."),
            EventChoice("Contratar un bufete (20 k€)", 0.95, Effect(agencyMoney = -20_000), "El bufete lo cierra sin ruido.", Effect(agencyMoney = -60_000, reputation = -4), "Ni el bufete puede taparlo."),
        ),
    )

    private fun loanOffer(a: Agency): GameEvent {
        val amount = (maxLoan(a) - a.loan).coerceAtLeast(10_000)
        return GameEvent(
            kind = EventKind.LOAN_OFFER, playerId = null, severity = Severity.WARNING,
            title = "El banco te ofrece un préstamo",
            body = "Estás en números rojos. Te prestan ${NegotiationEngine.money(amount)} al 1% semanal. Se descuenta de tus ingresos automáticamente.",
            choices = listOf(
                EventChoice("Aceptar", 1.0, Effect(loan = amount), "Préstamo concedido."),
                EventChoice("Rechazar", 1.0, Effect(), "Seguirás apretándote el cinturón."),
            ),
        )
    }

    private fun amateurTryout() = GameEvent(
        kind = EventKind.AMATEUR_TRYOUT, playerId = null, severity = Severity.OPPORTUNITY,
        title = "Pruebas de jugadores amateurs",
        body = "Un club de barrio organiza pruebas abiertas. Puedes captar gratis a un chaval sin agente.",
        choices = listOf(
            EventChoice("Ir y captar al mejor", 1.0, Effect(signAsClient = true, morality = 2), "Tienes un nuevo cliente amateur."),
            EventChoice("No tengo tiempo", 1.0, Effect(), "Otra vez será."),
        ),
    )

    private fun clauseTriggered(p: Player, buyer: Club) = GameEvent(
        kind = EventKind.CLAUSE_TRIGGERED, playerId = p.id, severity = Severity.OPPORTUNITY, channel = "NEGOTIATION",
        title = "¡${buyer.name} paga la cláusula de ${p.lastName}!",
        body = "Han depositado ${NegotiationEngine.money(p.releaseClause)} en la liga. Solo falta acordar los términos personales.",
        choices = listOf(
            EventChoice(
                "Negociar los términos personales", 1.0,
                Effect(openNegotiationClubId = buyer.id, openNegotiationKind = NegotiationKind.TRANSFER),
                "Negociación abierta: el traspaso ya está pagado.",
            ),
            EventChoice("El jugador no quiere irse", 1.0, Effect(satisfaction = 3), "Se queda."),
        ),
    )

    private fun clubInquiry(p: Player, club: Club) = GameEvent(
        kind = EventKind.CLUB_INQUIRY, playerId = p.id, severity = Severity.OPPORTUNITY, channel = "NEGOTIATION",
        title = "${club.name} pregunta por ${p.lastName}",
        body = "El director deportivo de ${club.name} quiere saber si ${p.firstName} estaría abierto a una salida.",
        choices = listOf(
            EventChoice(
                "Abrir negociación", 1.0,
                Effect(openNegotiationClubId = club.id, openNegotiationKind = if (p.clubId == null) NegotiationKind.FREE_AGENT else NegotiationKind.TRANSFER),
                "Abres conversaciones con ${club.name}.",
            ),
            EventChoice("Usarlo para presionar a su club actual", 0.5, Effect(clubRelation = 4, morale = 3, favorsPress = 1), "Su club toma nota del interés.", Effect(clubRelation = -6), "Su club no se lo cree."),
            EventChoice("Rechazar", 1.0, Effect(), "Descartado."),
        ),
    )

    private fun deadlineOffer(p: Player, club: Club) = GameEvent(
        kind = EventKind.DEADLINE_OFFER, playerId = p.id, severity = Severity.CRISIS, channel = "NEGOTIATION",
        title = "DEADLINE DAY: ${club.name} va a por ${p.lastName}",
        body = "${club.name} está desesperado y quiere cerrar antes de medianoche.",
        choices = listOf(
            EventChoice(
                "Negociar a contrarreloj", 1.0,
                Effect(openNegotiationClubId = club.id, openNegotiationKind = if (p.clubId == null) NegotiationKind.FREE_AGENT else NegotiationKind.TRANSFER),
                "Negociación abierta. El reloj corre.",
            ),
            EventChoice("Colgar", 1.0, Effect(), "No es momento de locuras."),
        ),
    )

    private fun <T> pickWeighted(items: List<Pair<Double, T>>): T? {
        val total = items.sumOf { it.first.coerceAtLeast(0.0) }
        if (total <= 0) return null
        var r = rng.nextDouble() * total
        for ((w, v) in items) {
            r -= w.coerceAtLeast(0.0)
            if (r <= 0) return v
        }
        return items.last().second
    }
}
