package com.agentemanager.core.engine

import com.agentemanager.core.model.Agency
import com.agentemanager.core.model.Club
import com.agentemanager.core.model.Player
import kotlin.math.roundToLong
import kotlin.random.Random

enum class Severity { INFO, OPPORTUNITY, WARNING, CRISIS }

enum class EventKind {
    PARTY_BEFORE_MATCH, COACH_CONFLICT, INJURY, SOCIAL_MEDIA_CRISIS, SPONSORSHIP_OFFER,
    MEDIA_VS_TRAINING, RENEWAL_APPROACH, CLUB_INQUIRY, DEADLINE_OFFER, HIDDEN_COMMISSION_PROBE,
    RIVAL_AGENT_POACHING, BREAKTHROUGH, NEWS
}

/** Efecto de una decisión. Se aplica al jugador del evento y/o a la agencia. */
data class Effect(
    val morale: Int = 0,
    val form: Int = 0,
    val coachRelation: Int = 0,
    val marketability: Int = 0,
    val professionalism: Int = 0,
    val exposure: Int = 0,
    val injuryWeeks: Int = 0,
    val caDelta: Int = 0,
    /** Dinero directo para la agencia */
    val agencyMoney: Long = 0,
    /** Dinero para el jugador (patrocinios). La agencia cobra su % de derechos de imagen. */
    val playerIncome: Long = 0,
    val reputation: Int = 0,
    /** Relación con el club del jugador */
    val clubRelation: Int = 0,
    /** El jugador deja la agencia */
    val leavesAgency: Boolean = false,
    /** Abre una negociación con este club */
    val openNegotiationClubId: Long? = null,
    val openNegotiationKind: NegotiationKind? = null,
)

data class EventChoice(
    val label: String,
    val successChance: Double,
    val success: Effect,
    val successText: String,
    val failure: Effect = Effect(),
    val failureText: String = "",
)

data class GameEvent(
    val id: Long = 0,
    val kind: EventKind,
    val playerId: Long?,
    val title: String,
    val body: String,
    val severity: Severity,
    val choices: List<EventChoice>,
    val resolved: Boolean = false,
    val resultText: String? = null,
    val season: Int = 1,
    val stamp: String = "",
)

data class Resolution(val effect: Effect, val text: String, val success: Boolean)

/**
 * Simulador de eventos dinámicos. Genera dilemas morales/profesionales según el perfil psicológico de cada
 * cliente (profesionalidad, temperamento, ambición, lealtad, atractivo publicitario) y la fase del calendario.
 */
class EventSimulator(private val rng: Random = Random.Default) {

    fun resolve(choice: EventChoice): Resolution {
        val ok = rng.nextDouble() < choice.successChance
        return if (ok) Resolution(choice.success, choice.successText, true)
        else Resolution(choice.failure, choice.failureText.ifBlank { choice.successText }, false)
    }

    /** Eventos de una semana de temporada regular. */
    fun weeklyEvents(clients: List<Player>, clubs: Map<Long, Club>, agency: Agency): List<GameEvent> {
        val out = mutableListOf<GameEvent>()
        for (p in clients) {
            val club = p.clubId?.let { clubs[it] }
            val roll = rng.nextDouble()
            val chance = 0.22 + agency.marketers * 0.02
            if (roll > chance) continue
            val candidates = buildList<Pair<Double, () -> GameEvent?>> {
                add((21 - p.professionalism) * 1.0 to { party(p, club) })
                if (club != null && p.seasonMinutes < 300 * agency.dayOrWeek / 4 + 60) add((p.ambition + p.temperament) * 0.6 to { coachConflict(p, club) })
                if (p.injuredWeeks > 0) add(15.0 to { injury(p) })
                add((p.temperament + p.mediaExposure / 10) * 0.5 to { socialCrisis(p) })
                add((p.marketability * 1.2 + agency.marketers * 3) to { sponsorship(p, agency) })
                add(p.marketability * 0.5 to { mediaVsTraining(p) })
                if (club != null && p.contractYearsLeft <= 1) add(12.0 to { renewalApproach(p, club) })
                if (p.loyalty < 10) add((11 - p.loyalty) * 1.2 to { poaching(p) })
                if (p.age <= 21 && p.form > 70) add(6.0 to { breakthrough(p) })
            }
            pickWeighted(candidates)?.invoke()?.let { out += it }
        }
        if (agency.reputation < 90 && rng.nextDouble() < 0.04) out += hiddenCommissionProbe(agency)
        return out
    }

    /** Eventos diarios en ventana de traspasos: consultas de clubes y ofertas desesperadas en deadline day. */
    fun dailyMarketEvents(clients: List<Player>, clubs: List<Club>, agency: Agency): List<GameEvent> {
        val out = mutableListOf<GameEvent>()
        val deadline = agency.isDeadlineDay
        for (p in clients) {
            val base = if (deadline) 0.45 else 0.12 + agency.reputation / 500.0
            if (rng.nextDouble() > base) continue
            val suitable = clubs.filter {
                it.id != p.clubId && !it.vetoesAgent &&
                    p.ca in (it.squadQuality - 12)..(it.squadQuality + 25)
            }
            if (suitable.isEmpty()) continue
            val club = suitable[rng.nextInt(suitable.size)]
            out += if (deadline) deadlineOffer(p, club) else clubInquiry(p, club)
        }
        return out
    }

    // ------------------------------------------------------------ plantillas de eventos

    private fun party(p: Player, club: Club?) = GameEvent(
        kind = EventKind.PARTY_BEFORE_MATCH, playerId = p.id, severity = Severity.WARNING,
        title = "${p.lastName} de fiesta antes del partido",
        body = "Un vídeo de ${p.fullName} en una discoteca a las 3:00 circula por los grupos de WhatsApp. " +
            "Mañana ${club?.name ?: "su equipo"} juega un partido clave.",
        choices = listOf(
            EventChoice(
                "Llamar a la prensa y tapar el vídeo", 0.45 + p.marketability / 60.0,
                Effect(agencyMoney = -3_000, reputation = 0), "Pagas a un par de contactos y el vídeo desaparece. Nadie se entera.",
                Effect(agencyMoney = -3_000, coachRelation = -15, exposure = 10, reputation = -2, morale = -5),
                "El vídeo sale igualmente y ahora además parece que lo intentaste tapar.",
            ),
            EventChoice(
                "Echarle la bronca y que pida perdón al míster", 0.5 + p.professionalism / 40.0,
                Effect(professionalism = 1, coachRelation = 5, morale = -4), "Lo entiende. Pide perdón y entrena el doble esta semana.",
                Effect(morale = -12, coachRelation = -8), "Se enfada contigo: \"Tú eres mi agente, no mi padre\".",
            ),
            EventChoice(
                "No hacer nada", 1.0,
                Effect(form = -12, coachRelation = -10), "Juega fatal y el entrenador lo sabe. Banquillo asegurado.",
            ),
        ),
    )

    private fun coachConflict(p: Player, club: Club) = GameEvent(
        kind = EventKind.COACH_CONFLICT, playerId = p.id, severity = Severity.WARNING,
        title = "${p.lastName} no juega y está harto",
        body = "${p.fullName} lleva semanas sin minutos en ${club.name}. Te pide que hagas algo.",
        choices = listOf(
            EventChoice(
                "Reunirte con el entrenador", 0.4 + club.agentRelation / 200.0 + p.form / 300.0,
                Effect(coachRelation = 15, morale = 8), "El míster promete darle oportunidades.",
                Effect(coachRelation = -5, clubRelation = -5), "El entrenador no tolera que los agentes opinen de alineaciones.",
            ),
            EventChoice(
                "Declaraciones públicas pidiendo minutos", 0.35,
                Effect(exposure = 10, coachRelation = 5, morale = 5), "La presión mediática funciona: será titular el domingo.",
                Effect(coachRelation = -25, clubRelation = -10, exposure = 15), "Guerra abierta con el entrenador. Al ostracismo.",
            ),
            EventChoice(
                "Pedirle paciencia y trabajo extra", 0.5 + p.professionalism / 40.0,
                Effect(form = 8, professionalism = 1, morale = -2), "Se mata a entrenar. Su forma se dispara.",
                Effect(morale = -10), "Siente que no le defiendes.",
            ),
        ),
    )

    private fun injury(p: Player) = GameEvent(
        kind = EventKind.INJURY, playerId = p.id, severity = Severity.CRISIS,
        title = "Lesión de ${p.lastName}: ¿forzar o esperar?",
        body = "Los médicos estiman ${p.injuredWeeks} semanas de baja. El club quiere acelerar la recuperación con infiltraciones.",
        choices = listOf(
            EventChoice(
                "Aceptar las infiltraciones", 0.55,
                Effect(injuryWeeks = -p.injuredWeeks, coachRelation = 10, clubRelation = 5), "Vuelve antes y el club te lo agradece.",
                Effect(injuryWeeks = 6, caDelta = -3, morale = -10), "Recaída. La lesión se cronifica.",
            ),
            EventChoice(
                "Exigir un especialista externo (5 k€)", 0.85,
                Effect(agencyMoney = -5_000, injuryWeeks = -1, morale = 6), "El especialista acierta. Recuperación limpia.",
                Effect(agencyMoney = -5_000, clubRelation = -5), "Los médicos del club se sienten desautorizados.",
            ),
            EventChoice("Respetar los plazos", 1.0, Effect(morale = 2), "Recuperación conservadora y sin riesgos."),
        ),
    )

    private fun socialCrisis(p: Player) = GameEvent(
        kind = EventKind.SOCIAL_MEDIA_CRISIS, playerId = p.id, severity = Severity.CRISIS,
        title = "Polémica en redes: ${p.lastName}",
        body = "${p.fullName} ha respondido a un aficionado con un insulto. Es trending topic.",
        choices = listOf(
            EventChoice(
                "Comunicado de disculpa redactado por la agencia", 0.7,
                Effect(exposure = 3, marketability = 0), "Disculpa aceptada. En 48 h nadie se acuerda.",
                Effect(marketability = -1, exposure = 8), "El comunicado suena falso y lo destrozan.",
            ),
            EventChoice(
                "Convertirlo en marca: \"personaje sin filtros\"", 0.35 + p.marketability / 50.0,
                Effect(marketability = 2, exposure = 15, playerIncome = 30_000), "Una marca de streetwear quiere su imagen rebelde.",
                Effect(marketability = -2, exposure = 10, clubRelation = -8), "Los patrocinadores huyen y el club le abre expediente.",
            ),
            EventChoice("Que cierre las redes un mes", 1.0, Effect(exposure = -10, morale = -4), "Desconexión total. La polémica se apaga."),
        ),
    )

    private fun sponsorship(p: Player, a: Agency): GameEvent {
        val brands = listOf("Volt Sports", "Kinetiq", "Strada Athletics", "Nordpeak", "Fuego Energy", "Aurex Watches")
        val brand = brands[rng.nextInt(brands.size)]
        val amount = ((p.marketability * p.marketability * 600.0 + p.ca * p.ca * 3.0) * (1 + a.marketers * 0.25)).roundToLong()
        return GameEvent(
            kind = EventKind.SPONSORSHIP_OFFER, playerId = p.id, severity = Severity.OPPORTUNITY,
            title = "$brand quiere a ${p.lastName}",
            body = "Oferta de patrocinio de ${NegotiationEngine.money(amount)}/año. Implica campañas y eventos que restan horas de descanso.",
            choices = listOf(
                EventChoice(
                    "Aceptar el contrato completo", 1.0,
                    Effect(playerIncome = amount, exposure = 12, form = -6, marketability = 1),
                    "Contrato firmado. Tu agencia cobra ${Economy.IMAGE_RIGHTS_PCT}% de derechos de imagen.",
                ),
                EventChoice(
                    "Negociar menos eventos (70% del dinero)", 0.75,
                    Effect(playerIncome = (amount * 0.7).roundToLong(), exposure = 5),
                    "La marca acepta: menos dinero, pero el jugador no pierde foco.",
                    Effect(), "La marca se retira: buscaba disponibilidad total.",
                ),
                EventChoice("Rechazar: primero el fútbol", 1.0, Effect(professionalism = 1, coachRelation = 3), "El míster valora su compromiso."),
            ),
        )
    }

    private fun mediaVsTraining(p: Player) = GameEvent(
        kind = EventKind.MEDIA_VS_TRAINING, playerId = p.id, severity = Severity.INFO,
        title = "Agenda de ${p.lastName}: ¿focos o gimnasio?",
        body = "Una televisión quiere un reportaje y un podcast lo invita. El preparador físico pide sesiones extra.",
        choices = listOf(
            EventChoice("Priorizar medios", 1.0, Effect(exposure = 10, marketability = 1, form = -4), "Su imagen crece. Su físico, no tanto."),
            EventChoice("Priorizar entrenamiento", 1.0, Effect(form = 8, coachRelation = 4), "Llega en un pico de forma."),
            EventChoice("Equilibrio", 0.6, Effect(exposure = 4, form = 3), "Medio y medio, sin dramas.", Effect(form = -2), "Ni lo uno ni lo otro."),
        ),
    )

    private fun renewalApproach(p: Player, club: Club) = GameEvent(
        kind = EventKind.RENEWAL_APPROACH, playerId = p.id, severity = Severity.OPPORTUNITY,
        title = "${club.name} quiere renovar a ${p.lastName}",
        body = "Le queda ${p.contractYearsLeft} año de contrato. El director deportivo te cita para hablar.",
        choices = listOf(
            EventChoice(
                "Sentarse a negociar", 1.0,
                Effect(openNegotiationClubId = club.id, openNegotiationKind = NegotiationKind.RENEWAL), "Abres la negociación de renovación.",
            ),
            EventChoice("Dar largas (subir su precio)", 0.6, Effect(clubRelation = -4, morale = 2), "El club se pone nervioso. Bien.", Effect(clubRelation = -10), "Se lo toman mal."),
        ),
    )

    private fun poaching(p: Player) = GameEvent(
        kind = EventKind.RIVAL_AGENT_POACHING, playerId = p.id, severity = Severity.CRISIS,
        title = "Un agente rival ronda a ${p.lastName}",
        body = "\"Te consigo el doble de sueldo\", le dicen. ${p.firstName} duda.",
        choices = listOf(
            EventChoice("Bajar tu comisión 2 puntos", 0.85, Effect(morale = 6), "Se queda contigo. Te sale caro, pero se queda.", Effect(leavesAgency = true), "Se va igualmente."),
            EventChoice("Recordarle quién lo sacó de Regional", 0.35 + p.loyalty / 25.0, Effect(morale = 3), "Lealtad renovada.", Effect(leavesAgency = true, reputation = -1), "Rompe contigo."),
        ),
    )

    private fun breakthrough(p: Player) = GameEvent(
        kind = EventKind.BREAKTHROUGH, playerId = p.id, severity = Severity.OPPORTUNITY,
        title = "${p.lastName} está explotando",
        body = "Tres partidos seguidos siendo el mejor. Los ojeadores de media Europa toman nota.",
        choices = listOf(
            EventChoice("Venderlo a la prensa como el nuevo crack", 0.6, Effect(marketability = 2, exposure = 10, reputation = 1), "Portadas.", Effect(morale = -5, form = -6), "La presión le pesa y baja el rendimiento."),
            EventChoice("Protegerlo del ruido", 1.0, Effect(form = 5, caDelta = 1), "Sigue creciendo en silencio."),
        ),
    )

    private fun hiddenCommissionProbe(a: Agency) = GameEvent(
        kind = EventKind.HIDDEN_COMMISSION_PROBE, playerId = null, severity = Severity.CRISIS,
        title = "La federación revisa contratos de intermediarios",
        body = "Una auditoría pide documentación de tus últimas operaciones.",
        choices = listOf(
            EventChoice("Entregarlo todo", 0.8, Effect(reputation = 1), "Todo en regla. Sales reforzado.", Effect(agencyMoney = -50_000, reputation = -6), "Encuentran irregularidades: multa y titulares."),
            EventChoice("Contratar un bufete (20 k€)", 0.95, Effect(agencyMoney = -20_000), "El bufete lo cierra sin ruido.", Effect(agencyMoney = -60_000, reputation = -4), "Ni el bufete puede taparlo."),
        ),
    )

    private fun clubInquiry(p: Player, club: Club) = GameEvent(
        kind = EventKind.CLUB_INQUIRY, playerId = p.id, severity = Severity.OPPORTUNITY,
        title = "${club.name} pregunta por ${p.lastName}",
        body = "El director deportivo de ${club.name} quiere saber si ${p.firstName} estaría abierto a una salida.",
        choices = listOf(
            EventChoice(
                "Abrir negociación", 1.0,
                Effect(openNegotiationClubId = club.id, openNegotiationKind = if (p.clubId == null) NegotiationKind.FREE_AGENT else NegotiationKind.TRANSFER),
                "Abres conversaciones con ${club.name}.",
            ),
            EventChoice("Usarlo para presionar a su club actual", 0.5, Effect(clubRelation = 4, morale = 3), "Su club toma nota del interés.", Effect(clubRelation = -6), "Su club no se lo cree."),
            EventChoice("Rechazar", 1.0, Effect(), "Descartado."),
        ),
    )

    private fun deadlineOffer(p: Player, club: Club) = GameEvent(
        kind = EventKind.DEADLINE_OFFER, playerId = p.id, severity = Severity.CRISIS,
        title = "DEADLINE DAY: ${club.name} va a por ${p.lastName}",
        body = "Llamada a las 23:10. ${club.name} está desesperado y quiere cerrar antes de medianoche.",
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
