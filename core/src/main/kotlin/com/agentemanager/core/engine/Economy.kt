package com.agentemanager.core.engine

import com.agentemanager.core.model.Agency
import com.agentemanager.core.model.Player
import kotlin.math.roundToLong

/** Reglas económicas de la agencia: comisiones, mejoras y costes fijos. */
object Economy {
    /** % del traspaso que cobra el intermediario */
    const val TRANSFER_INTERMEDIARY_PCT = 5
    /** % de derechos de imagen / patrocinios que se queda la agencia */
    const val IMAGE_RIGHTS_PCT = 15

    data class DealSettlement(
        val agencyIncome: Long,
        val transferCommission: Long,
        val salaryCommission: Long,
        val hiddenCommission: Long,
        val fee: Long,
        val summary: String,
    )

    fun settle(state: NegotiationState): DealSettlement {
        val t = state.clubOffer
        val fee = state.agreedFee
        val transferCommission = fee * TRANSFER_INTERMEDIARY_PCT / 100
        val salaryCommission = t.salary * t.agentFeePct / 100
        val hidden = t.hiddenCommission
        val total = transferCommission + salaryCommission + hidden
        val summary = buildString {
            append("Ingresos agencia: ${NegotiationEngine.money(total)}")
            if (fee > 0) append(" (traspaso ${NegotiationEngine.money(fee)} → ${NegotiationEngine.money(transferCommission)})")
            if (hidden > 0) append(" · incluye pago oculto")
        }
        return DealSettlement(total, transferCommission, salaryCommission, hidden, fee, summary)
    }

    /** Comisión anual que se cobra a cada cliente al final de temporada. */
    fun yearlyClientCommission(p: Player): Long = if (p.isClient) p.salary * p.agentFeePct / 100 else 0

    fun imageRightsCut(amount: Long): Long = amount * IMAGE_RIGHTS_PCT / 100

    // ---- Mejoras
    enum class Upgrade(val display: String, val description: String) {
        OFFICE("Mejorar oficina", "+3 plazas de clientes y +reputación al mudarte."),
        SCOUT("Contratar ojeador", "Revela el potencial oculto (PA) y encuentra mejores talentos."),
        LAWYER("Contratar abogado deportivo", "Los directores deportivos pierden menos paciencia contigo."),
        MARKETER("Contratar experto en marketing", "Más y mejores ofertas de patrocinio para tus clientes."),
    }

    private val officeCosts = listOf(0L, 40_000L, 200_000L, 900_000L, 4_000_000L)

    fun upgradeCost(a: Agency, u: Upgrade): Long? = when (u) {
        Upgrade.OFFICE -> officeCosts.getOrNull(a.officeLevel)
        Upgrade.SCOUT -> if (a.scouts >= 5) null else 15_000L * (a.scouts + 1) * (a.scouts + 1)
        Upgrade.LAWYER -> if (a.lawyers >= 4) null else 30_000L * (a.lawyers + 1) * (a.lawyers + 1)
        Upgrade.MARKETER -> if (a.marketers >= 4) null else 25_000L * (a.marketers + 1) * (a.marketers + 1)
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
        }
    }

    /** Gastos fijos por semana (alquiler + nóminas del personal). */
    fun weeklyCosts(a: Agency): Long =
        (a.officeLevel * a.officeLevel * 400L) + a.scouts * 600L + a.lawyers * 1_200L + a.marketers * 900L

    /** Probabilidad de convencer a un jugador para que firme con tu agencia. */
    fun recruitChance(p: Player, a: Agency): Double {
        val prestigeGap = p.ca / 2.0 - a.reputation
        val base = 0.75 - prestigeGap / 60.0 - p.loyalty / 80.0
        return base.coerceIn(0.05, 0.95)
    }

    fun recruitFeePct(a: Agency): Int = (5 + a.reputation / 20).coerceAtMost(10)

    fun scaledMoney(v: Double) = v.roundToLong()
}
