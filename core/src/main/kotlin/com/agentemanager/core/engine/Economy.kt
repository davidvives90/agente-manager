package com.agentemanager.core.engine

import com.agentemanager.core.model.*
import kotlin.math.roundToLong

/** Reglas económicas de la agencia: comisiones, mejoras, costes fijos, préstamos y captación. */
object Economy {
    /** % del traspaso que cobra el intermediario */
    const val TRANSFER_INTERMEDIARY_PCT = 5
    /** % base de derechos de imagen (ver MarketingEngine.imageRightsPct) */
    const val IMAGE_RIGHTS_PCT = 15
    const val TUTOR_WEEKLY = 250L
    const val LOAN_WEEKLY_INTEREST = 0.01

    data class DealSettlement(
        val agencyIncome: Long,
        val transferCommission: Long,
        val salaryCommission: Long,
        val hiddenCommission: Long,
        val fee: Long,
        val summary: String,
        /** Prima de firma inmediata para la agencia */
        val signingFee: Long = 0,
    )

    /**
     * Prima de firma inmediata para la agencia: 600–3.000 € en divisiones bajas, mucho más arriba.
     * Escala con el salario pactado. Las cesiones cobran la mitad.
     */
    fun signingFee(clubTier: Int, salary: Long, loan: Boolean = false): Long {
        val (min, max) = when (clubTier) { 4 -> 1_200L to 2_500L; 3 -> 1_500L to 3_000L; 2 -> 5_000L to 15_000L; else -> 20_000L to 100_000L }
        val fee = (salary * 0.08).roundToLong().coerceIn(min, max)
        return if (loan) fee / 2 else fee
    }

    fun settle(state: NegotiationState, agency: Agency? = null, clubTier: Int? = null): DealSettlement {
        val t = state.clubOffer
        val fee = state.agreedFee
        val financeSkill = 1.0 + (agency?.agent?.background?.finance ?: 0.0) * 0.5
        val transferCommission = (fee * TRANSFER_INTERMEDIARY_PCT / 100.0 * financeSkill).roundToLong()
        val salaryCommission = t.salary * t.agentFeePct / 100
        val hidden = t.hiddenCommission
        val tier = clubTier ?: 4
        val signing = signingFee(tier, t.salary, state.loanDeal)
        // La comisión sobre el salario se cobra mes a mes (ver monthlyClientCommission); al firmar entra la prima
        val total = transferCommission + signing + hidden
        val summary = buildString {
            append("Ingresos agencia: ${NegotiationEngine.money(total)} (prima de firma ${NegotiationEngine.money(signing)})")
            if (fee > 0) append(" (traspaso ${NegotiationEngine.money(fee)} → ${NegotiationEngine.money(transferCommission)})")
            if (hidden > 0) append(" · incluye pago oculto")
        }
        return DealSettlement(total, transferCommission, salaryCommission, hidden, fee, summary, signing)
    }

    /** Comisión anual que se cobra a cada cliente al final de temporada. */
    /** Comisión sobre el salario que entra cada 4 semanas de temporada (8 pagos al año). */
    fun monthlyClientCommission(p: Player): Long = yearlyClientCommission(p) / 8

    fun yearlyClientCommission(p: Player): Long = if (p.isClient && !p.retired) p.salary * p.agentFeePct / 100 else 0

    // ---- Mejoras
    enum class Upgrade(val display: String, val description: String) {
        OFFICE("Mudarte de oficina", "Más plazas de clientes; a partir de Oficinas propias, los clubes top te cogen el teléfono."),
        SCOUT("Departamento de scouting (+1★)", "Horquillas de calidad y potencial más estrechas y menos falsos positivos."),
        LAWYER("Abogado deportivo", "Los directores pierden menos paciencia y detectas variables trampa."),
        MARKETER("Experto en marketing", "Más y mejores patrocinios para tus clientes."),
        MEDICAL("Equipo médico propio", "Detecta jugadores de cristal antes de ficharlos."),
        VIP_BOX("Palco VIP", "Reuniones con presidentes: +6% en límites una vez por negociación. Requiere Oficinas propias."),
        JET("Jet privado", "2 acciones por día de mercado (negociar en dos países el mismo día). Requiere Sede internacional."),
    }

    private val officeCosts = listOf(0L, 20_000L, 150_000L, 900_000L, 5_000_000L)

    fun upgradeCost(a: Agency, u: Upgrade): Long? = when (u) {
        Upgrade.OFFICE -> officeCosts.getOrNull(a.officeLevel)
        Upgrade.SCOUT -> if (a.scouts >= 5) null else 10_000L * (a.scouts + 1) * (a.scouts + 1)
        Upgrade.LAWYER -> if (a.lawyers >= 4) null else 25_000L * (a.lawyers + 1) * (a.lawyers + 1)
        Upgrade.MARKETER -> if (a.marketers >= 4) null else 20_000L * (a.marketers + 1) * (a.marketers + 1)
        Upgrade.MEDICAL -> if (a.medicalTeam) null else 80_000L
        Upgrade.VIP_BOX -> if (a.vipBox || a.officeLevel < 3) null else 400_000L
        Upgrade.JET -> if (a.privateJet || a.officeLevel < 4) null else 3_000_000L
    }

    fun upgradeLockedReason(a: Agency, u: Upgrade): String? = when {
        u == Upgrade.VIP_BOX && a.officeLevel < 3 && !a.vipBox -> "Requiere Oficinas propias"
        u == Upgrade.JET && a.officeLevel < 4 && !a.privateJet -> "Requiere Sede internacional"
        else -> null
    }

    fun buy(a: Agency, u: Upgrade): Agency? {
        val cost = upgradeCost(a, u) ?: return null
        if (a.money < cost) return null
        val paid = a.copy(money = a.money - cost)
        return when (u) {
            Upgrade.OFFICE -> paid.copy(officeLevel = a.officeLevel + 1, reputation = (a.reputation + 3).coerceAtMost(100))
            Upgrade.SCOUT -> paid.copy(scouts = a.scouts + 1)
            Upgrade.LAWYER -> paid.copy(lawyers = a.lawyers + 1)
            Upgrade.MARKETER -> paid.copy(marketers = a.marketers + 1)
            Upgrade.MEDICAL -> paid.copy(medicalTeam = true)
            Upgrade.VIP_BOX -> paid.copy(vipBox = true)
            Upgrade.JET -> paid.copy(privateJet = true, actionsLeft = paid.actionsLeft + 1)
        }
    }

    /** Gastos fijos por semana: alquiler, nóminas, tutores e intereses del préstamo. */
    fun weeklyCosts(a: Agency, tutors: Int = 0): Long =
        a.office.weeklyRent + staffCost(a) +
            (if (a.medicalTeam) 1_000L else 0L) + (if (a.vipBox) 2_000L else 0L) + (if (a.privateJet) 15_000L else 0L) +
            tutors * TUTOR_WEEKLY + (a.loan * LOAN_WEEKLY_INTEREST).roundToLong()

    /**
     * Nóminas del personal. El primer nivel del departamento de tu trasfondo eres tú mismo
     * (el ex-ojeador hace de ojeador, el abogado de abogado…), así que no cobra.
     */
    fun staffCost(a: Agency): Long {
        val b = a.agent.background
        val scouts = (a.scouts - if (b == Background.SCOUT) 1 else 0).coerceAtLeast(0)
        val lawyers = (a.lawyers - if (b == Background.LAWYER) 1 else 0).coerceAtLeast(0)
        val marketers = (a.marketers - if (b == Background.MARKETING) 1 else 0).coerceAtLeast(0)
        return scouts * 300L + lawyers * 900L + marketers * 700L
    }

    /** Amortización automática del préstamo cuando hay caja. */
    fun loanRepayment(a: Agency): Long = if (a.loan > 0 && a.money > 20_000) minOf(a.loan, (a.money - 20_000) / 5) else 0

    /** Probabilidad de convencer a un jugador (sin agente) para que firme con tu agencia. */
    fun recruitChance(p: Player, a: Agency): Double {
        val prestigeGap = p.ca / 2.0 - a.reputation
        val ag = a.agent
        var base = 0.75 - prestigeGap / 60.0 - p.loyalty / 80.0
        base += ag.background.playerAffinity
        if (p.age <= 20) base += ag.youthAffinity
        if (p.clubId == null || (p.ca < 70)) base -= ag.background.humblePlayersPenalty
        if (a.morality >= 40 && (p.environment == Environment.FAMILY || p.age <= 19)) base += 0.12
        if (a.morality <= -40 && (p.personality == Personality.MERCENARY || p.environment == Environment.TOXIC)) base += 0.1
        if (p.personality == Personality.BUSINESSMAN) base += (a.money / 1_000_000.0).coerceAtMost(0.15) - 0.05
        if (p.rivalAgencyId != null) base -= 0.25
        // Promesas que has visto en persona (torneos, seguimiento) confían más en ti
        if (p.shortlisted && p.scoutKnowledge >= 20) base += 0.15
        return base.coerceIn(0.05, 0.95)
    }

    fun recruitFeePct(a: Agency): Int = (5 + a.reputation / 20).coerceAtMost(10)

    /** Patrimonio neto: caja − préstamo + valor estimado de la cartera (5% del valor de mercado de los clientes). */
    fun netWorth(a: Agency, clients: List<Player>): Long = a.money - a.loan + clients.sumOf { it.marketValue } / 20
}
