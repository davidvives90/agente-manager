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
)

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
        return ScoutReport(ca, paFixed, starsFor(paFixed.mid), hint, confidence)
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
    fun tournamentCost(agency: Agency): Long = if (agency.agent.background == Background.SCOUT) 600 else 1_500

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
