package com.agentemanager.core.engine

import com.agentemanager.core.model.*
import kotlin.math.roundToLong
import kotlin.random.Random

/** Contexto que reciben las plantillas de eventos. */
data class EventContext(
    val player: Player,
    val club: Club?,
    val agency: Agency,
    val deals: List<SponsorDeal>,
    val rng: Random,
) {
    val abroad get() = club != null && club.country != player.country
    val load get() = MarketingEngine.weeklyLoad(deals)
    val overload get() = MarketingEngine.overload(player, deals)
}

/**
 * Plantilla de evento: peso de aparición (0 = no aplica) y constructor del dilema.
 * Es la "lista estructurada" de eventos que cruzan Entorno × Marketing × Rendimiento deportivo.
 */
class EventTemplate(
    val kind: EventKind,
    val weight: (EventContext) -> Double,
    val build: (EventContext) -> GameEvent,
)

object EnvironmentEvents {

    private fun Player.n() = lastName

    val catalog: List<EventTemplate> = listOf(

        // 1. Entorno tóxico pide comisión por debajo de la mesa
        EventTemplate(EventKind.ENV_UNDER_TABLE, { c -> if (c.player.environment == Environment.TOXIC) 6.0 else 0.0 }) { c ->
            val p = c.player
            val ask = (5_000 + p.salary * 0.05).roundToLong()
            GameEvent(
                kind = EventKind.ENV_UNDER_TABLE, playerId = p.id, severity = Severity.WARNING,
                title = "El padre de ${p.n()} quiere \"su parte\"",
                body = "Te exige ${NegotiationEngine.money(ask)} en negro por \"mantener al chico tranquilo\". Si no pagas, amenaza con buscarle otro agente.",
                choices = listOf(
                    EventChoice("Pagar en silencio", 1.0, Effect(agencyMoney = -ask, satisfaction = 8, morality = -8), "Pagas. El entorno está contento… por ahora."),
                    EventChoice(
                        "Negarte en redondo", 0.45 + p.loyalty / 50.0,
                        Effect(satisfaction = -5, morality = 6), "El jugador te respalda frente a su padre.",
                        Effect(satisfaction = -25, morale = -8), "El padre envenena al jugador contra ti.",
                    ),
                    EventChoice(
                        "Aislar al jugador (piso, chófer y psicólogo)", 0.75,
                        Effect(agencyMoney = -8_000, isolateWeeks = 10, morale = -3, satisfaction = 2, morality = 3),
                        "Durante unas semanas el jugador vive lejos del ruido.",
                        Effect(agencyMoney = -8_000, satisfaction = -10), "El jugador lo vive como un secuestro.",
                    ),
                ),
            )
        },

        // 2. Amigos interesados empujan a una fiesta antes del derbi
        EventTemplate(EventKind.ENV_PARTY_PUSH, { c ->
            val p = c.player
            if (p.isolatedWeeks > 0) 0.0
            else (if (p.environment == Environment.TOXIC) 4.0 else 0.0) + (if (p.personality == Personality.PARTY_ANIMAL) 4.0 else 0.0) +
                (if (p.personality == Personality.INFLUENCEABLE && p.environment == Environment.TOXIC) 3.0 else 0.0)
        }) { c ->
            val p = c.player
            GameEvent(
                kind = EventKind.ENV_PARTY_PUSH, playerId = p.id, severity = Severity.WARNING,
                title = "Fiesta de cumpleaños antes del derbi",
                body = "Los amigos de ${p.fullName} han montado una fiesta en un yate el jueves. El domingo hay derbi.",
                choices = listOf(
                    EventChoice(
                        "Convencerle de que no vaya", 0.35 + p.professionalism / 40.0 + (c.agency.agent.crisis - 5) * 0.02,
                        Effect(form = 4, coachRelation = 3, satisfaction = -2), "Se queda en casa y el domingo marca.",
                        Effect(form = -10, coachRelation = -10, charisma = 3, exposure = 10), "Va igualmente. Fotos en todas las redes.",
                    ),
                    EventChoice(
                        "Pagar un \"servicio de discreción\"", 0.7,
                        Effect(agencyMoney = -4_000, form = -5, morality = -2), "Va, pero no sale ni una foto.",
                        Effect(agencyMoney = -4_000, form = -8, charisma = -5, coachRelation = -12), "Una foto se filtra. El míster lo sabe.",
                    ),
                    EventChoice("Que haga lo que quiera", 1.0, Effect(form = -10, satisfaction = 3, charisma = 2, coachRelation = -8), "Disfruta. Su rendimiento, no."),
                ),
            )
        },

        // 3. Desarraigo: solo en otro país
        EventTemplate(EventKind.ENV_LONELINESS, { c ->
            val p = c.player
            if (p.hasTutor) 0.0 else (if (p.environment == Environment.SOLITARY) 5.0 else 0.0) * (if (c.abroad) 2.0 else 1.0) +
                (if (p.personality == Personality.HOMEBODY && c.abroad) 5.0 else 0.0)
        }) { c ->
            val p = c.player
            GameEvent(
                kind = EventKind.ENV_LONELINESS, playerId = p.id, severity = Severity.CRISIS,
                title = "${p.n()} no se adapta",
                body = "Vive solo, no habla el idioma y no sale de casa. Su forma se hunde y el club está preocupado.",
                choices = listOf(
                    EventChoice("Contratar un tutor personal (1.000 €/semana)", 1.0, Effect(tutor = true, morale = 15, form = 6, satisfaction = 8, morality = 6), "El tutor le organiza la vida. Vuelve a sonreír."),
                    EventChoice("Psicólogo deportivo (6 k€)", 0.7, Effect(agencyMoney = -6_000, morale = 10, form = 4), "Mejora poco a poco.", Effect(agencyMoney = -6_000, morale = 2), "No conecta con el psicólogo."),
                    EventChoice("Ya se acostumbrará", 0.3, Effect(morale = 5), "Contra pronóstico, se adapta solo.", Effect(morale = -20, form = -15, injuryWeeks = 2, satisfaction = -10), "Depresión y una lesión mal curada."),
                ),
            )
        },

        // 4. Entorno familiar se niega a una campaña agresiva
        EventTemplate(EventKind.ENV_FAMILY_VETO, { c ->
            if (c.player.environment == Environment.FAMILY && c.player.charisma >= 35) 4.0 else 0.0
        }) { c ->
            val p = c.player
            val deal = MarketingEngine.offer(p, c.club?.tier, c.agency, c.rng)?.copy(weeklyHours = 4)
            val value = deal?.annualValue ?: 20_000
            GameEvent(
                kind = EventKind.ENV_FAMILY_VETO, playerId = p.id, severity = Severity.OPPORTUNITY,
                title = "La familia de ${p.n()} frena una campaña",
                body = "Una marca ofrece ${NegotiationEngine.money(value)}/año por una campaña muy agresiva (4 h/semana). Sus padres creen que le distraerá.",
                choices = listOf(
                    EventChoice(
                        "Convencer a la familia", 0.3 + c.agency.agent.marketing / 40.0,
                        Effect(sponsorDeal = deal, satisfaction = -4, charisma = 5), "La familia cede. Contrato firmado.",
                        Effect(satisfaction = -12), "\"Tú solo piensas en tu comisión\", te dicen.",
                    ),
                    EventChoice("Respetar su decisión", 1.0, Effect(satisfaction = 6, morality = 5, form = 2), "La familia confía más en ti."),
                ),
            )
        },

        // 5. Entorno profesional: nutricionista y dieta
        EventTemplate(EventKind.ENV_NUTRITION, { c -> if (c.player.environment == Environment.PROFESSIONAL) 3.0 else 0.0 }) { c ->
            val p = c.player
            GameEvent(
                kind = EventKind.ENV_NUTRITION, playerId = p.id, severity = Severity.OPPORTUNITY,
                title = "La pareja de ${p.n()} propone un nutricionista",
                body = "Quieren contratar a un nutricionista de élite y que la agencia cofinancie (5 k€).",
                choices = listOf(
                    EventChoice("Cofinanciar", 0.85, Effect(agencyMoney = -5_000, form = 8, caDelta = 1, satisfaction = 6), "Forma física de élite.", Effect(agencyMoney = -5_000, form = 2), "El cambio de dieta tarda en notarse."),
                    EventChoice("Que lo paguen ellos", 1.0, Effect(form = 4, satisfaction = -2), "Lo contratan igualmente."),
                ),
            )
        },

        // 6. Entorno profesional potencia su imagen
        EventTemplate(EventKind.ENV_BRAND_PARTNER, { c ->
            if (c.player.environment == Environment.PROFESSIONAL && c.player.personality.marketing >= 1.0) 3.0 else 0.0
        }) { c ->
            val p = c.player
            GameEvent(
                kind = EventKind.ENV_BRAND_PARTNER, playerId = p.id, severity = Severity.OPPORTUNITY,
                title = "Las redes de ${p.n()} explotan",
                body = "Su entorno gestiona sus redes de forma brillante: contenido cuidado, solidario y cercano.",
                choices = listOf(
                    EventChoice("Coordinarlo con tu equipo de marketing", 0.8, Effect(charisma = 8, playerIncome = 25_000, exposure = 8), "Su marca personal despega.", Effect(charisma = 3), "Choques de criterio, pero crece."),
                    EventChoice("Dejar que lo lleven ellos", 1.0, Effect(charisma = 4, satisfaction = 4), "Lo hacen bien sin ti."),
                ),
            )
        },

        // 7. Entorno tóxico filtra alineaciones
        EventTemplate(EventKind.ENV_LINEUP_LEAK, { c -> if (c.player.environment == Environment.TOXIC && c.club != null) 3.0 else 0.0 }) { c ->
            val p = c.player
            GameEvent(
                kind = EventKind.ENV_LINEUP_LEAK, playerId = p.id, severity = Severity.CRISIS,
                title = "Alguien del entorno de ${p.n()} filtra la alineación",
                body = "El club ha rastreado la filtración hasta el hermano del jugador. El entrenador está furioso.",
                choices = listOf(
                    EventChoice(
                        "Reunir a la familia y cortar de raíz", 0.35 + c.agency.agent.crisis / 50.0,
                        Effect(newEnvironment = Environment.FAMILY, coachRelation = -5, satisfaction = -5, morality = 4),
                        "El entorno se reordena. El hermano queda fuera.",
                        Effect(coachRelation = -20, satisfaction = -12), "La familia se pone en tu contra.",
                    ),
                    EventChoice("Comprar su silencio (10 k€)", 0.8, Effect(agencyMoney = -10_000, coachRelation = -8, morality = -4), "Silencio comprado.", Effect(agencyMoney = -10_000, coachRelation = -25, reputation = -2), "Vuelve a filtrar. Escándalo."),
                    EventChoice("Pedir un favor a un periodista para taparlo", 0.9, Effect(favorsPress = -1, coachRelation = -6), "La noticia no sale.", Effect(coachRelation = -20), "Sale igualmente."),
                ),
            )
        },

        // 8. Entorno tóxico presiona para cambiar de club por dinero rápido
        EventTemplate(EventKind.ENV_MOVE_PRESSURE, { c ->
            if ((c.player.environment == Environment.TOXIC || c.player.personality == Personality.MERCENARY) && c.player.clubId != null) 3.0 else 0.0
        }) { c ->
            val p = c.player
            GameEvent(
                kind = EventKind.ENV_MOVE_PRESSURE, playerId = p.id, severity = Severity.WARNING,
                title = "\"O le sacas de ahí o nos buscamos otro agente\"",
                body = "El entorno de ${p.fullName} exige un traspaso en el próximo mercado: más dinero, ya.",
                choices = listOf(
                    EventChoice("Prometer un traspaso", 1.0, Effect(satisfaction = 10, morality = -4, coachRelation = -5), "Contentos… si cumples."),
                    EventChoice(
                        "Defender su progresión deportiva", 0.35 + p.professionalism / 40.0,
                        Effect(satisfaction = 2, form = 4, morality = 5), "El jugador entiende que es lo mejor.",
                        Effect(satisfaction = -20), "Te acusan de no pelear por él.",
                    ),
                ),
            )
        },

        // 9. Sobrecarga mediática: "más preocupado por su marca que por el balón"
        EventTemplate(EventKind.MEDIA_OVERLOAD, { c -> if (c.overload > 0) 4.0 + c.overload * 2 else 0.0 }) { c ->
            val p = c.player
            GameEvent(
                kind = EventKind.MEDIA_OVERLOAD, playerId = p.id, severity = Severity.WARNING,
                title = "${p.n()}: más marca que balón",
                body = "Lleva ${c.load} h/semana de rodajes y eventos (tolera ${p.personality.mediaLoadCap}). La prensa deportiva lo destroza tras dos partidos malos.",
                choices = listOf(
                    EventChoice("Recortar campañas", 1.0, Effect(dropHeaviestSponsor = true, form = 6, coachRelation = 5), "Rescindes el contrato más exigente. Vuelve a centrarse."),
                    EventChoice("Mantener la agenda", 1.0, Effect(form = -10, caDelta = -1, charisma = 2, coachRelation = -6), "Su imagen sigue creciendo; su fútbol, no."),
                ),
            )
        },

        // 10. Escándalo nocturno → marcas cancelan
        EventTemplate(EventKind.NIGHT_SCANDAL, { c ->
            val p = c.player
            if (p.isolatedWeeks > 0) 0.0 else p.personality.partyRisk * p.environment.eventRisk * 1.5 *
                (if (c.deals.any { it.active && it.moralClause }) 1.5 else 0.6)
        }) { c ->
            val p = c.player
            val pr = MarketingEngine.prCost(p, c.deals, c.agency)
            GameEvent(
                kind = EventKind.NIGHT_SCANDAL, playerId = p.id, severity = Severity.CRISIS,
                title = "Escándalo nocturno: ${p.fullName}",
                body = "Pelea a la salida de una discoteca a las 5:00. Las marcas con cláusula moral amenazan con rescindir.",
                choices = listOf(
                    EventChoice(
                        "Agencia de RR.PP. (${NegotiationEngine.money(pr)})", 0.6 + (c.agency.agent.crisis - 5) * 0.04 + c.agency.agent.background.sponsorship,
                        Effect(agencyMoney = -pr, charisma = -3, coachRelation = -8, achievementTag = "FIREFIGHTER"), "Control de daños perfecto: las marcas se quedan.",
                        Effect(agencyMoney = -pr, cancelSponsors = true, charisma = -10, coachRelation = -10), "Ni la mejor agencia lo salva.",
                    ),
                    EventChoice("Disculpa pública", 0.4, Effect(charisma = -5, coachRelation = -5), "Le perdonan.", Effect(cancelSponsors = true, charisma = -12, coachRelation = -10), "Las marcas rescinden."),
                    EventChoice("Ignorarlo", 1.0, Effect(cancelSponsors = true, charisma = -8, coachRelation = -15, reputation = -1), "Marcas fuera y titulares durante semanas."),
                ),
            )
        },

        // 11. Documental en streaming
        EventTemplate(EventKind.DOCUMENTARY_OFFER, { c ->
            if (c.player.charisma >= 65 && c.deals.none { it.category == SponsorCategory.DOCUMENTARY && it.active }) 2.0 * c.player.personality.marketing else 0.0
        }) { c ->
            val p = c.player
            val doc = MarketingEngine.documentary(p, c.club?.tier, c.agency, c.rng)
            GameEvent(
                kind = EventKind.DOCUMENTARY_OFFER, playerId = p.id, severity = Severity.OPPORTUNITY,
                title = "${doc.brand} quiere un documental de ${p.n()}",
                body = "${NegotiationEngine.money(doc.annualValue)} por una temporada de cámaras en casa y en el vestuario (5 h/semana).",
                choices = listOf(
                    EventChoice("Firmar", if (p.personality == Personality.SHY || p.personality == Personality.REBEL) 0.4 else 0.95,
                        Effect(sponsorDeal = doc, charisma = 10, exposure = 20), "Rodaje en marcha. Será un éxito.",
                        Effect(morale = -12, satisfaction = -10), "El jugador se niega en el último momento."),
                    EventChoice("Rechazar: el vestuario es sagrado", 1.0, Effect(coachRelation = 6, satisfaction = 3), "El club agradece la discreción."),
                ),
            )
        },

        // 12. Tímido obligado a una gran entrevista
        EventTemplate(EventKind.SHY_INTERVIEW, { c ->
            if ((c.player.personality == Personality.SHY || c.player.personality == Personality.ANXIOUS) && c.deals.any { it.active }) 3.0 else 0.0
        }) { c ->
            val p = c.player
            GameEvent(
                kind = EventKind.SHY_INTERVIEW, playerId = p.id, severity = Severity.WARNING,
                title = "Un patrocinador exige una entrevista en prime time",
                body = "${p.fullName} odia los focos. Si no la hace, la marca puede rescindir.",
                choices = listOf(
                    EventChoice("Obligarle", 0.5, Effect(charisma = 4, morale = -8, satisfaction = -6), "Sale airoso, pero lo pasa fatal.", Effect(charisma = -4, morale = -15, form = -6), "Se bloquea en directo. Memes."),
                    EventChoice("Protegerle y renegociar con la marca", 0.4 + c.agency.agent.marketing / 40.0, Effect(satisfaction = 8, morality = 5), "La marca acepta un formato escrito.", Effect(dropHeaviestSponsor = true, satisfaction = 8, morality = 5), "La marca rescinde, pero el jugador te adora."),
                ),
            )
        },

        // 13. Rebelde se niega a un anuncio tradicional
        EventTemplate(EventKind.REBEL_AD, { c -> if (c.player.personality == Personality.REBEL && c.player.charisma >= 30) 3.0 else 0.0 }) { c ->
            val p = c.player
            val street = SponsorDeal(
                playerId = p.id, brand = "Asphalt Kings", category = SponsorCategory.STREETWEAR,
                tier = MarketingEngine.tierFor(p.charisma), annualValue = MarketingEngine.valueFor(p, MarketingEngine.tierFor(p.charisma), c.club?.tier, c.agency, c.rng),
                yearsLeft = 2, weeklyHours = 1, moralClause = false, seasonSigned = c.agency.season,
            )
            GameEvent(
                kind = EventKind.REBEL_AD, playerId = p.id, severity = Severity.OPPORTUNITY,
                title = "${p.n()} rompe el guion de un anuncio",
                body = "Se ha negado a rodar para una marca de coches. Una firma de streetwear le ofrece crear su propia línea.",
                choices = listOf(
                    EventChoice("Línea propia de streetwear", 1.0, Effect(sponsorDeal = street, charisma = 6, satisfaction = 8), "La afición se vuelve loca con la colección."),
                    EventChoice("Obligarle a cumplir con la marca de coches", 0.3, Effect(playerIncome = 30_000, satisfaction = -10), "Lo rueda, a regañadientes.", Effect(satisfaction = -20, charisma = -3), "Se niega y te lo echa en cara en público."),
                ),
            )
        },

        // 14. Escándalo de casas de apuestas
        EventTemplate(EventKind.BETTING_SCANDAL, { c -> if (c.deals.any { it.active && it.category == SponsorCategory.BETTING }) 2.5 else 0.0 }) { c ->
            val p = c.player
            GameEvent(
                kind = EventKind.BETTING_SCANDAL, playerId = p.id, severity = Severity.CRISIS,
                title = "Polémica: ${p.n()} y las apuestas",
                body = "Un reportaje critica que un ídolo juvenil anuncie casas de apuestas. El club y la liga presionan.",
                choices = listOf(
                    EventChoice("Rescindir con la casa de apuestas", 1.0, Effect(dropHeaviestSponsor = true, charisma = 4, morality = 6, reputation = 1), "Imagen limpia, cartera más ligera."),
                    EventChoice("Defender el contrato", 0.5, Effect(charisma = -3, morality = -5), "La polémica se apaga sola.", Effect(charisma = -10, reputation = -3, clubRelation = -10, morality = -6), "La liga abre expediente."),
                ),
            )
        },

        // 15. Veterano mentor
        EventTemplate(EventKind.MENTOR_EFFECT, { c -> if (c.player.personality == Personality.MENTOR && c.player.age >= 30) 2.0 else 0.0 }) { c ->
            val p = c.player
            GameEvent(
                kind = EventKind.MENTOR_EFFECT, playerId = p.id, severity = Severity.OPPORTUNITY,
                title = "${p.n()} se ofrece como mentor",
                body = "Quiere apadrinar a los jóvenes de tu agencia que juegan en su club o en su liga.",
                choices = listOf(
                    EventChoice("Organizar sesiones con tus juveniles", 1.0, Effect(satisfaction = 6, reputation = 1, morality = 4, favorsCoach = 1), "Los chavales le adoran y el míster lo agradece."),
                    EventChoice("Mejor que se centre en lo suyo", 1.0, Effect(form = 3), "Sigue a lo suyo."),
                ),
            )
        },

        // 16. Entorno tóxico intenta despedirte
        EventTemplate(EventKind.ENV_FIRE_AGENT, { c ->
            if (c.player.environment == Environment.TOXIC && c.player.agentSatisfaction < 45) 4.0 else 0.0
        }) { c ->
            val p = c.player
            GameEvent(
                kind = EventKind.ENV_FIRE_AGENT, playerId = p.id, severity = Severity.CRISIS,
                title = "La familia de ${p.n()} quiere despedirte",
                body = "Dicen que \"no cumples sus expectativas\". El jugador está en medio.",
                choices = listOf(
                    EventChoice("Concederles un capricho (coche, 15 k€)", 0.85, Effect(agencyMoney = -15_000, satisfaction = 15, morality = -5), "Te mantienen… de momento.", Effect(agencyMoney = -15_000, leavesAgency = true), "Cogen el coche y se van."),
                    EventChoice("Hablar a solas con el jugador", 0.35 + p.loyalty / 40.0 + c.agency.agent.background.playerAffinity, Effect(satisfaction = 12, newEnvironment = Environment.FAMILY), "El jugador se planta ante su familia.", Effect(leavesAgency = true, reputation = -1), "El jugador elige a su familia."),
                ),
            )
        },
    )

    fun pick(ctx: EventContext): GameEvent? {
        val weighted = catalog.map { it to it.weight(ctx).coerceAtLeast(0.0) }.filter { it.second > 0 }
        val total = weighted.sumOf { it.second }
        if (total <= 0) return null
        var r = ctx.rng.nextDouble() * total
        for ((t, w) in weighted) {
            r -= w
            if (r <= 0) return t.build(ctx)
        }
        return weighted.last().first.build(ctx)
    }
}
