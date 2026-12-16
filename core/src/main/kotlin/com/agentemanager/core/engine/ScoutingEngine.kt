package com.agentemanager.core.engine

import com.agentemanager.core.model.*
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

/** Rango visible de un atributo. */
data class Estimate(val low: Int, val high: Int) {
    val mid get() = (low + high) / 2
    val width get() = high - low
    fun contains(v: Int) = v in low..high
    override fun toString() = if (low == high) "$low" else "$low–$high"
}

data class ScoutReport(
    val ca: Estimate,
    val pa: Estimate,
    /** Estrellas 0.5..5 (estilo ojeador) calculadas sobre el centro del rango de PA */
    val stars: Double,
    val traitHint: String?,
    val confidence: Int,
    /** Etiquetas reveladas por el seguimiento (Desarrollo tardío, Propenso a lesiones, Mentalidad ganadora…) */
    val tags: List<String> = emptyList(),
)

/** Qué parte del mercado ve tu agencia según su prestigio. */
data class MarketAccess(val level: Int, val minTier: Int, val maxValue: Long, val label: String, val nextUnlock: String?)

/**
 * Scouting con niebla de guerra.
 *
 *  semiancho(PA) = 18 × (1 − 0.17·(nivelOjeador)) × (1 − conocimiento/140) × (1 − precisiónTrasfondo) × (1 − scoutingAgente·0.02)
 *                  × (1 − 0.15 si es tu país) , mínimo 1 si edad < 27 (nunca 100% exacto hasta la madurez)
 *  semiancho(CA) = semiancho(PA) × 0.6 (lo que ves en el campo es más fácil de medir)
 *  Sesgo: un ojeador novato puede desplazar el centro hasta ±0.6×semiancho (falsos positivos), siempre igual para el
 *  mismo jugador (semilla = id), y se corrige al subir de nivel o acumular conocimiento.
 *  Rasgos ocultos: "cristal" se detecta con ojeador ≥4★ y conocimiento ≥60, o con equipo médico propio.
 *  "Desarrollo tardío" solo se intuye con ojeador 5★ y conocimiento ≥80.
 */
object ScoutingEngine {

    fun halfWidth(p: Player, agency: Agency, forClient: Boolean): Double {
        val level = agency.scouts.coerceIn(0, 5)
        var w = 18.0 * (1 - 0.17 * level)
        w *= (1 - p.scoutKnowledge / 140.0)
        w *= (1 - agency.agent.background.scoutingPrecision)
        w *= (1 - (agency.agent.scouting - 5) * 0.02)
        if (p.country == agency.agent.nationality) w *= 0.85
        if (forClient) w *= 0.5
        val floor = if (p.age >= 27) 0.0 else 1.0
        return w.coerceAtLeast(floor)
    }

    private fun bias(p: Player, agency: Agency): Double {
        val r = Random(p.id * 7919 + 13)
        val raw = r.nextDouble() * 1.2 - 0.6
        val dampen = (1 - agency.scouts * 0.18).coerceAtLeast(0.0) * (1 - p.scoutKnowledge / 100.0)
        return raw * dampen
    }

    fun report(p: Player, agency: Agency): ScoutReport {
        val forClient = p.isClient
        val hw = halfWidth(p, agency, forClient)
        val b = bias(p, agency)
        val paCenter = p.pa + b * hw
        val pa = Estimate((paCenter - hw).roundToInt().coerceIn(1, 200), (paCenter + hw).roundToInt().coerceIn(1, 200))
        val caHw = if (forClient) 0.0 else hw * 0.6
        val caCenter = p.ca + b * caHw
        val ca = Estimate((caCenter - caHw).roundToInt().coerceIn(1, 200), (caCenter + caHw).roundToInt().coerceIn(1, 200))
        val paFixed = Estimate(maxOf(pa.low, ca.low), maxOf(pa.high, ca.high))
        val hint = when {
            p.trait == HiddenTrait.GLASS && (p.traitKnown || agency.medicalTeam || (agency.scouts >= 4 && p.scoutKnowledge >= 60)) ->
                "⚠ Propenso a lesiones"
            p.trait == HiddenTrait.LATE_BLOOMER && (p.traitKnown || (agency.scouts >= 5 && p.scoutKnowledge >= 80)) ->
                "Intuyo un desarrollo tardío"
            else -> null
        }
        val confidence = (100 - hw * 4).roundToInt().coerceIn(5, 99)
        val known = forClient || p.scoutKnowledge >= 40
        val tags = buildList {
            hint?.let { add(it.removePrefix("⚠ ")) }
            if (known && p.personality in setOf(Personality.OBSESSIVE, Personality.LEADER, Personality.MODEL_PRO)) add("Mentalidad ganadora")
            if (known && p.personality in setOf(Personality.PARTY_ANIMAL, Personality.VOLATILE)) add("Vida nocturna / conflictivo")
            if (known && p.environment == Environment.TOXIC) add("Entorno tóxico")
            if (p.scoutKnowledge >= 60 || forClient) add(p.personality.display)
        }
        return ScoutReport(ca, paFixed, starsFor(paFixed.mid), hint, confidence, tags)
    }

    fun starsFor(pa: Int): Double = ((pa / 40.0) * 2).roundToInt() / 2.0

    /** Coste de seguir a un jugador una semana / día. Las divisiones bajas son baratas. */
    fun followCost(p: Player, clubTier: Int?, agency: Agency): Long {
        val base = when (clubTier ?: 4) { 1 -> 4_000L; 2 -> 2_000L; 3 -> 800L; else -> 300L }
        val bg = if (agency.agent.background == Background.SCOUT) 0.6 else 1.0
        return (base * bg).toLong()
    }

    /** Conocimiento ganado por cada seguimiento. */
    fun knowledgeGain(agency: Agency): Int = 15 + agency.scouts * 5 + (agency.agent.scouting - 5)

    /** Torneo juvenil: coste y nº de jugadores que se descubren. Alto riesgo: rangos amplios, alguna joya. */
    fun tournamentCost(agency: Agency): Long = when (agency.agent.background) {
        Background.SCOUT, Background.EX_PLAYER -> 0 // vas tú mismo
        else -> if (agency.scouts > 0) 300L else 800L
    }

    // ------------------------------------------------------------- acceso al mercado por prestigio

    /**
     * Nivel 1 (cafetería, reputación ≤ 20): juveniles regionales, 3ª/4ª y libres de 5 k€ a 250 k€.
     * Nivel 2 (reputación 21–40 o despacho): hasta 2ª División y 3 M€. Nivel 3 (41–65 u oficinas): 1ª hasta 25 M€.
     * Nivel 4 (> 65 o sede internacional): todo el mercado.
     */
    fun access(a: Agency): MarketAccess {
        val byRep = when { a.reputation <= 20 -> 1; a.reputation <= 40 -> 2; a.reputation <= 65 -> 3; else -> 4 }
        val level = maxOf(byRep, (a.officeLevel).coerceAtMost(4))
        return when (level) {
            1 -> MarketAccess(1, 3, 250_000, "3ª/4ª División, juveniles regionales y libres (hasta 250 k€)", "Reputación 21 o despacho compartido: 2ª División")
            2 -> MarketAccess(2, 2, 3_000_000, "Hasta 2ª División (hasta 3 M€)", "Reputación 41 u oficinas propias: 1ª División")
            3 -> MarketAccess(3, 1, 25_000_000, "Todas las divisiones (hasta 25 M€)", "Reputación 66 o sede internacional: estrellas sin límite")
            else -> MarketAccess(4, 1, Long.MAX_VALUE, "Mercado completo", null)
        }
    }

    fun visible(p: Player, clubTier: Int?, access: MarketAccess): Boolean =
        (clubTier == null || clubTier >= access.minTier) && p.marketValue in 5_000..access.maxValue

    /** Selecciona hasta n juveniles "descubiertos" en un torneo regional, sesgados a los que más esconden. */
    fun tournamentPicks(candidates: List<Player>, agency: Agency, rng: Random, n: Int = 5): List<Player> {
        val detect = 1.0 + agency.agent.background.talentDetection + agency.scouts * 0.1
        return candidates
            .map { it to (it.pa - it.ca) * detect + rng.nextDouble() * 40 }
            .sortedByDescending { it.second }
            .take(n)
            .map { it.first }
    }

    // ------------------------------------------------------------- poaching de clientes de agencias rivales

    fun poachChance(p: Player, agency: Agency, rivalReputation: Int, feeOfferedPct: Int): Double {
        val unhappy = (60 - p.agentSatisfaction) / 60.0
        val prestige = (agency.reputation - rivalReputation) / 100.0
        val feeLure = (8 - feeOfferedPct) * 0.04
        val affinity = agency.agent.background.playerAffinity + if (agency.morality >= 40) 0.05 else 0.0
        return (0.15 + unhappy * 0.5 + prestige + feeLure + affinity - p.loyalty / 100.0).coerceIn(0.03, 0.9)
    }

    // ------------------------------------------------------------- filtros inteligentes

    enum class SmartFilter(val display: String) {
        YOUTH("Juveniles"),
        EXPIRING("Acaban contrato"),
        LOW_CLAUSE("Cláusula baja"),
        UNDERVALUED("Infravalorados"),
        FREE("Libres"),
        UNHAPPY("Descontentos con su agente"),
        SHORTLIST("Mi lista"),
    }

    /** Infravalorado: rango de PA alto para lo poco que vale hoy y juega en división baja. */
    fun undervaluedScore(p: Player, clubTier: Int?, agency: Agency): Double {
        val r = report(p, agency)
        val tier = clubTier ?: 4
        return (r.pa.mid - p.ca) * 0.5 + (r.ca.mid - expectedCaForTier(tier)) + tier * 5
    }

    fun expectedCaForTier(tier: Int) = when (tier) { 1 -> 130; 2 -> 100; 3 -> 75; else -> 45 }

    fun matches(f: SmartFilter, p: Player, clubTier: Int?): Boolean = when (f) {
        SmartFilter.YOUTH -> p.age <= 20
        SmartFilter.EXPIRING -> p.clubId != null && p.contractYearsLeft <= 1
        SmartFilter.LOW_CLAUSE -> p.clubId != null && p.releaseClause in 1..(p.marketValue * 13 / 10)
        SmartFilter.UNDERVALUED -> (clubTier ?: 4) >= 2 && p.age <= 24
        SmartFilter.FREE -> p.clubId == null
        SmartFilter.UNHAPPY -> p.rivalAgencyId != null && p.agentSatisfaction < 40
        SmartFilter.SHORTLIST -> p.shortlisted
    }

    fun knowledgeAfterFollow(p: Player, agency: Agency): Int = (p.scoutKnowledge + knowledgeGain(agency)).coerceAtMost(100)

    /** Error real del informe (para tests de calibración). */
    fun paError(p: Player, agency: Agency): Int = abs(report(p, agency).pa.mid - p.pa)
}
