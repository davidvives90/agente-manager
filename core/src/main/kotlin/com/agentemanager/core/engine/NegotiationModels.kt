package com.agentemanager.core.engine

import com.agentemanager.core.model.DirectorStyle

enum class NegotiationKind(val display: String) {
    TRANSFER("Traspaso"), RENEWAL("Renovación"), FREE_AGENT("Fichaje libre")
}

enum class NegotiationStatus(val display: String) {
    OPEN("En curso"),
    /** El club ha dicho sí: falta convencer a tu propio cliente */
    PLAYER_DECISION("El jugador duda"),
    AGREED("Acuerdo"),
    BROKEN_OFF("Rota"),
    WALKED_AWAY("Abandonada"),
    /** Se cae después del acuerdo: fax, reconocimiento médico, Fair Play Financiero… */
    COLLAPSED("Caída");

    val isLive get() = this == OPEN || this == PLAYER_DECISION
}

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
    /** Probabilidad realista (0..100) de cobrar las primas por objetivos. < 20 = variable trampa */
    val bonusProbability: Int = 50,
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
        bonusProbability = bonusProbability.coerceIn(1, 95),
        releaseClause = releaseClause.coerceAtLeast(0), sellOnPct = sellOnPct.coerceIn(0, 30),
        agentFeePct = agentFeePct.coerceIn(0, 15), hiddenCommission = hiddenCommission.coerceAtLeast(0),
    )

    /** Valor esperado de las primas: lo que realmente cobrará de media. */
    val expectedBonus: Long get() = performanceBonus * bonusProbability / 100
    val isTrapBonus: Boolean get() = performanceBonus > 0 && bonusProbability < 20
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

/** Tácticas del agente (alto riesgo / alta recompensa). Cada una se usa una vez por negociación. */
enum class PressureTactic(val display: String, val description: String) {
    LEAK_FAKE_INTEREST(
        "Filtración a la prensa",
        "Filtras interés de un rival para inflar el precio. Si el director descubre el farol, cae la confianza y tu reputación.",
    ),
    THREATEN_FREE_EXIT(
        "Último año (Bosman)",
        "Solo renovaciones con ≤1 año: amenazas con agotar contrato y cobrar una prima millonaria como libre. Riesgo: el club lo manda a la grada.",
    ),
    FORCE_TRANSFER_REQUEST(
        "Rebeldía / Transfer request",
        "Convences al jugador de no entrenar y pedir salir. El vendedor baja el precio, pero el jugador debe aceptar y el vestuario no olvida.",
    ),
    PACKAGE_DEAL(
        "Operación puente",
        "\"Te traigo a esta estrella si también fichas a este juvenil de mi agencia.\" Funciona si el club desea mucho al jugador.",
    ),
    STRATEGIC_CLAUSE(
        "Cláusula liberatoria estratégica",
        "Aceptas un sueldo menor a cambio de una cláusula baja: en 1-2 años otro club la pagará y volverás a cobrar comisión.",
    ),
    DEADLINE_ULTIMATUM(
        "Ultimátum",
        "\"O se cierra hoy o nos vamos.\" Solo en los últimos días de mercado y si el club te necesita.",
    ),
    CALL_FAVOR(
        "Cobrar un favor",
        "Gastas 1 favor con directores deportivos: +25 de paciencia y mejor relación.",
    ),
    VIP_BOX(
        "Reunión en el palco VIP",
        "Requiere palco VIP: saltas al director y hablas con el presidente. Límites +6%.",
    ),
}

/** Tácticas de la IA de los directores deportivos. */
enum class ClubTactic(val display: String) {
    BENCH_THREAT("Apartar del equipo (la grada)"),
    SMEAR_CAMPAIGN("Campaña de desprestigio"),
    FLASH_OFFER("Oferta relámpago"),
    TRAP_BONUS("Variables trampa"),
}

/** Argumentos para convencer a tu propio cliente de aceptar un destino. */
enum class PlayerArgument(val display: String, val pitch: String) {
    MONEY("Dinero", "Es el contrato de tu vida. Piensa en tu familia y en tu futuro."),
    SPORTING_PROJECT("Proyecto deportivo", "Es un club que va a por títulos. Aquí vas a crecer."),
    MINUTES("Minutos", "Serás titular. Es lo que necesitas ahora."),
    HOME_COMFORT("Calidad de vida", "Buena ciudad, buen clima, tu familia estará tranquila."),
    ADVENTURE("Aventura", "Otra liga, otra cultura: te hará mejor jugador y persona."),
    SHOWCASE("Escaparate", "Este paso te pone en el mapa. En dos años vamos a por algo grande."),
    TRUST_ME("Confía en mí", "Llevo años cuidándote. Sé lo que hago."),
}

/** Rol garantizado en plantilla: prometer más protagonismo compromete más al club comprador. */
enum class SquadRole(
    val display: String,
    /** CA mínima respecto al nivel de la plantilla para que el club se lo crea */
    val caMargin: Int,
    /** Cuánto sube lo máximo que pagaría de traspaso */
    val feeBoost: Double,
    /** Puntos extra de comisión que acepta */
    val agentFeeBonus: Int,
    /** Efecto en la satisfacción del jugador con la oferta */
    val playerAppeal: Double,
) {
    PROSPECT("Promesa / Rotación", -999, 0.0, 0, -0.04),
    STARTER("Titular habitual", -8, 0.12, 1, 0.08),
    STAR("Estrella", 8, 0.25, 2, 0.15),
}

/** Estado del frente con el club vendedor. */
enum class SellerStatus(val display: String) {
    NOT_APPLICABLE("No aplica"), BLOCKED("Bloqueado"), NEGOTIATING("En negociación"), ACCEPTED("Aceptado"),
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
    val clubTacticsUsed: Set<ClubTactic> = emptySet(),
    val directorStyle: DirectorStyle = DirectorStyle.REASONABLE,
    /** Precio que pide el club vendedor (0 si libre/renovación) */
    val sellerAsk: Long = 0,
    /** Máximo que pagaría el club comprador por el traspaso */
    val buyerMaxFee: Long = 0,
    /** Interés deportivo del club (0.6..1.4) */
    val need: Double = 1.0,
    /** Apalancamiento extra conseguido con tácticas (0..50) */
    val leverageBonus: Int = 0,
    /** El director te ha pillado un farol */
    val bluffCaught: Boolean = false,
    /** Oferta "tómalo o déjalo": el próximo movimiento debe ser aceptar */
    val flashOffer: Boolean = false,
    /** El club ha amenazado con la grada */
    val benchThreat: Boolean = false,
    /** Juvenil de tu agencia incluido como "operación puente" */
    val packagePlayerId: Long? = null,
    val strategicClause: Boolean = false,
    val panicApplied: Boolean = false,
    val collapseReason: String? = null,
    /** Efectos acumulados a aplicar al cerrar la negociación */
    val clubRelationDelta: Int = 0,
    val sellerRelationDelta: Int = 0,
    val reputationDelta: Int = 0,
    val playerCoachDelta: Int = 0,
    val playerMoraleDelta: Int = 0,
    val playerCharismaDelta: Int = 0,
    val satisfactionDelta: Int = 0,
    val moralityDelta: Int = 0,
    val favorsDirectorDelta: Int = 0,
    val favorsPressDelta: Int = 0,
    // ---- Frente 1: club vendedor
    /** % de futura venta cedido al club vendedor (0, 10, 25, 40) */
    val sellOnOffered: Int = 0,
    /** El jugador renuncia a sus primas pendientes (−20% del precio) */
    val bonusWaived: Boolean = false,
    /** Cesión de 1 año en lugar de traspaso */
    val loanDeal: Boolean = false,
    val loanBuyOption: Long = 0,
    /** Transfer request: −30% del precio, a costa de la relación con el vendedor */
    val transferRequested: Boolean = false,
    /** Paciencia del club vendedor 0..100 */
    val sellerPatience: Int = 100,
    // ---- Frente 2: club comprador
    /** Traspaso que ofrece ahora mismo el comprador */
    val buyerFeeOffer: Long = 0,
    val role: SquadRole = SquadRole.PROSPECT,
    /** El comprador ha aceptado los términos personales */
    val buyerAgreed: Boolean = false,
    // ---- Frente 3: jugador
    val argumentsUsed: Set<PlayerArgument> = emptySet(),
    /** Precontrato (Bosman): se incorpora al acabar su contrato actual */
    val preContract: Boolean = false,
) {
    /** Precio de salida exigido tras las concesiones. */
    val effectiveAsk: Long get() = if (kind != NegotiationKind.TRANSFER || loanDeal) 0 else
        (sellerAsk * (1 - sellOnCut(sellOnOffered)) * (if (bonusWaived) 0.8 else 1.0) * (if (transferRequested) 0.7 else 1.0)).toLong()
    val sellerStatus: SellerStatus get() = when {
        kind != NegotiationKind.TRANSFER -> SellerStatus.NOT_APPLICABLE
        loanDeal || buyerFeeOffer >= effectiveAsk -> SellerStatus.ACCEPTED
        sellOnOffered > 0 || bonusWaived || transferRequested || buyerFeeOffer >= effectiveAsk * 0.7 -> SellerStatus.NEGOTIATING
        else -> SellerStatus.BLOCKED
    }
    val sellerOk get() = sellerStatus == SellerStatus.ACCEPTED || sellerStatus == SellerStatus.NOT_APPLICABLE
    val feeFeasible get() = sellerOk
    /** Traspaso que se paga al firmar: el precio exigido (el comprador ya ofrece al menos eso). */
    val agreedFee: Long get() = if (kind == NegotiationKind.TRANSFER && !loanDeal && sellerOk) effectiveAsk else 0
    val readyToSign get() = status == NegotiationStatus.OPEN && sellerOk && buyerAgreed

    companion object {
        fun sellOnCut(pct: Int) = when { pct >= 40 -> 0.45; pct >= 25 -> 0.30; pct >= 10 -> 0.15; else -> 0.0 }
    }
    val isOpen get() = status == NegotiationStatus.OPEN
    val isLive get() = status.isLive
}

sealed interface AgentMove {
    data class Demand(val terms: Terms) : AgentMove
    data object AcceptOffer : AgentMove
    data object WalkAway : AgentMove
    data class Tactic(val tactic: PressureTactic) : AgentMove
    data class Persuade(val argument: PlayerArgument) : AgentMove
    // Frente 1: club vendedor
    data class SellOn(val pct: Int) : AgentMove
    data object WaiveBonus : AgentMove
    data object RequestLoan : AgentMove
    data object ForceExit : AgentMove
    // Frente 2: club comprador
    data object AskBuyerRaise : AgentMove
    data object SalaryForFee : AgentMove
    data class SetRole(val role: SquadRole) : AgentMove
    // Frente 3: cierre
    data object Sign : AgentMove
}
