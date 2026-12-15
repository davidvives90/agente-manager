package com.agentemanager.core.engine

enum class NegotiationKind(val display: String) {
    TRANSFER("Traspaso"), RENEWAL("Renovación"), FREE_AGENT("Fichaje libre")
}

enum class NegotiationStatus { OPEN, AGREED, BROKEN_OFF, WALKED_AWAY }

enum class Sender { AGENT, DIRECTOR, SYSTEM, PRESS, PLAYER }

/** Tono emocional de un mensaje: colorea la burbuja del chat. */
enum class Tone { NEUTRAL, POSITIVE, TENSE, HOSTILE }

data class ChatMessage(val sender: Sender, val text: String, val tone: Tone = Tone.NEUTRAL)

/** Términos de un contrato/oferta. Todas las cantidades en euros. */
data class Terms(
    /** Salario bruto anual */
    val salary: Long,
    val years: Int,
    /** Prima de fichaje (pago único al jugador) */
    val signingBonus: Long,
    /** Primas por objetivos (anual, máximo) */
    val performanceBonus: Long,
    /** Cláusula de rescisión. Al agente le interesa baja; al club, alta. */
    val releaseClause: Long,
    /** % de futura venta reservado para el jugador/agencia */
    val sellOnPct: Int,
    /** Comisión transparente del agente: % del salario pagado por el club */
    val agentFeePct: Int,
    /** Comisión oculta (pago "por debajo de la mesa"). Riesgo de escándalo. */
    val hiddenCommission: Long,
) {
    fun clamp(): Terms = copy(
        salary = salary.coerceAtLeast(0), years = years.coerceIn(1, 5),
        signingBonus = signingBonus.coerceAtLeast(0), performanceBonus = performanceBonus.coerceAtLeast(0),
        releaseClause = releaseClause.coerceAtLeast(0), sellOnPct = sellOnPct.coerceIn(0, 30),
        agentFeePct = agentFeePct.coerceIn(0, 15), hiddenCommission = hiddenCommission.coerceAtLeast(0),
    )
}

/** Límites internos (ocultos al jugador) del Director Deportivo. */
data class ClubLimits(
    val maxSalary: Long,
    val minYears: Int,
    val maxYears: Int,
    val maxSigningBonus: Long,
    val maxPerformanceBonus: Long,
    /** Cláusula mínima que el club está dispuesto a firmar */
    val minReleaseClause: Long,
    val maxSellOnPct: Int,
    val maxAgentFeePct: Int,
    val maxHiddenCommission: Long,
) {
    fun scaled(f: Double) = copy(
        maxSalary = (maxSalary * f).toLong(),
        maxSigningBonus = (maxSigningBonus * f).toLong(),
        maxPerformanceBonus = (maxPerformanceBonus * f).toLong(),
        minReleaseClause = (minReleaseClause / f).toLong(),
        maxHiddenCommission = (maxHiddenCommission * f).toLong(),
    )
}

enum class PressureTactic(val display: String, val description: String) {
    LEAK_FAKE_INTEREST(
        "Filtrar interés falso",
        "Filtras a la prensa que un grande pregunta por él. Si cuela, el club sube. Si no, pierdes credibilidad.",
    ),
    THREATEN_FREE_EXIT(
        "Amenazar con salir libre",
        "Solo renovaciones con ≤1 año de contrato. Sube mucho el techo, pero daña la relación con el club.",
    ),
    FORCE_TRANSFER_REQUEST(
        "Forzar salida",
        "Pides al jugador que solicite el traspaso y se declare en rebeldía. Su club baja el precio, pero el vestuario y el entrenador no lo olvidan.",
    ),
    DEADLINE_ULTIMATUM(
        "Ultimátum",
        "\"O se cierra hoy o nos vamos\". Funciona en los últimos días del mercado si el club te necesita.",
    ),
}

data class NegotiationState(
    val id: Long,
    val kind: NegotiationKind,
    val playerId: Long,
    /** Club con el que se negocia (comprador, o club actual si es renovación) */
    val clubId: Long,
    /** Club propietario en caso de traspaso */
    val sellingClubId: Long?,
    val limits: ClubLimits,
    val clubOffer: Terms,
    val lastDemand: Terms?,
    /** Paciencia del Director Deportivo 0..100 */
    val patience: Int,
    val round: Int,
    val status: NegotiationStatus,
    val messages: List<ChatMessage>,
    val tacticsUsed: Set<PressureTactic> = emptySet(),
    /** Precio que pide el club vendedor (0 si libre/renovación) */
    val sellerAsk: Long = 0,
    /** Máximo que pagaría el club comprador por el traspaso */
    val buyerMaxFee: Long = 0,
    /** Interés deportivo del club (0.6..1.4). Afecta al ultimátum. */
    val need: Double = 1.0,
    /** Efectos acumulados a aplicar al cerrar la negociación */
    val clubRelationDelta: Int = 0,
    val sellerRelationDelta: Int = 0,
    val reputationDelta: Int = 0,
    val playerCoachDelta: Int = 0,
    val playerMoraleDelta: Int = 0,
) {
    val feeFeasible get() = kind != NegotiationKind.TRANSFER || buyerMaxFee >= sellerAsk
    val agreedFee: Long get() = if (kind == NegotiationKind.TRANSFER && feeFeasible) (sellerAsk + buyerMaxFee) / 2 else 0
    val isOpen get() = status == NegotiationStatus.OPEN
}

sealed interface AgentMove {
    data class Demand(val terms: Terms) : AgentMove
    data object AcceptOffer : AgentMove
    data object WalkAway : AgentMove
    data class Tactic(val tactic: PressureTactic) : AgentMove
}
