package com.agentemanager.core.engine

import com.agentemanager.core.model.Environment
import com.agentemanager.core.model.SponsorDeal

enum class Severity { INFO, OPPORTUNITY, WARNING, CRISIS }

enum class EventKind {
    PARTY_BEFORE_MATCH, COACH_CONFLICT, INJURY, SOCIAL_MEDIA_CRISIS, SPONSORSHIP_OFFER,
    MEDIA_VS_TRAINING, RENEWAL_APPROACH, CLUB_INQUIRY, DEADLINE_OFFER, HIDDEN_COMMISSION_PROBE,
    RIVAL_AGENT_POACHING, BREAKTHROUGH, NEWS,
    // Entorno
    ENV_UNDER_TABLE, ENV_PARTY_PUSH, ENV_LONELINESS, ENV_FAMILY_VETO, ENV_NUTRITION, ENV_BRAND_PARTNER,
    ENV_LINEUP_LEAK, ENV_MOVE_PRESSURE, ENV_FIRE_AGENT,
    // Marketing
    MEDIA_OVERLOAD, NIGHT_SCANDAL, DOCUMENTARY_OFFER, TV_EXCLUSIVE, SHY_INTERVIEW, REBEL_AD, BETTING_SCANDAL,
    // Mercado / temporada
    CLAUSE_TRIGGERED, NATIONAL_TEAM, MENTOR_EFFECT, BLACK_SWAN, LOAN_OFFER, AMATEUR_TRYOUT,
}

/** Efecto de una decisión. Se aplica al jugador del evento y/o a la agencia. */
data class Effect(
    val morale: Int = 0,
    val form: Int = 0,
    val coachRelation: Int = 0,
    val charisma: Int = 0,
    val professionalism: Int = 0,
    val exposure: Int = 0,
    val injuryWeeks: Int = 0,
    val caDelta: Int = 0,
    /** Dinero directo para la agencia */
    val agencyMoney: Long = 0,
    /** Dinero puntual para el jugador. La agencia cobra su % de derechos de imagen. */
    val playerIncome: Long = 0,
    val reputation: Int = 0,
    /** Relación con el club del jugador */
    val clubRelation: Int = 0,
    /** Satisfacción del jugador contigo */
    val satisfaction: Int = 0,
    /** −Tiburón / +Protector */
    val morality: Int = 0,
    val favorsCoach: Int = 0,
    val favorsDirector: Int = 0,
    val favorsPress: Int = 0,
    /** Asigna (true) o retira (false) un tutor personal */
    val tutor: Boolean? = null,
    /** Semanas de aislamiento del entorno */
    val isolateWeeks: Int = 0,
    /** Cambia el entorno del jugador */
    val newEnvironment: Environment? = null,
    /** Rescinde los patrocinios con cláusula moral */
    val cancelSponsors: Boolean = false,
    /** Firma este patrocinio */
    val sponsorDeal: SponsorDeal? = null,
    /** Reduce horas de marketing (cancela el patrocinio con más carga) */
    val dropHeaviestSponsor: Boolean = false,
    /** Saca al jugador de la grada */
    val unfreeze: Boolean = false,
    /** El jugador deja la agencia */
    val leavesAgency: Boolean = false,
    /** Abre una negociación con este club */
    val openNegotiationClubId: Long? = null,
    val openNegotiationKind: NegotiationKind? = null,
    /** Préstamo bancario concedido a la agencia */
    val loan: Long = 0,
    /** Ficha a un amateur (id del jugador del evento) como cliente */
    val signAsClient: Boolean = false,
    /** Etiqueta para logros (p. ej. "FIREFIGHTER") */
    val achievementTag: String? = null,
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
    /** Bandeja: NEGOTIATION, PRESS o DILEMMA */
    val channel: String = "DILEMMA",
)

data class Resolution(val effect: Effect, val text: String, val success: Boolean)
