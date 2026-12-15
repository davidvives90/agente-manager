package com.agentemanager.core.model

/** Países de las 5 grandes ligas (nombres ficticios en ligas y clubes). */
enum class Country(val display: String, val flag: String) {
    SPAIN("España", "ES"), ENGLAND("Inglaterra", "EN"), ITALY("Italia", "IT"),
    GERMANY("Alemania", "DE"), FRANCE("Francia", "FR")
}

enum class Position(val short: String, val display: String) {
    GK("POR", "Portero"), DF("DEF", "Defensa"), MF("MED", "Centrocampista"), FW("DEL", "Delantero")
}

enum class Phase(val display: String) {
    SUMMER_WINDOW("Mercado de verano"),
    FIRST_HALF("Temporada · 1ª vuelta"),
    WINTER_WINDOW("Mercado de invierno"),
    SECOND_HALF("Temporada · 2ª vuelta");

    val isWindow get() = this == SUMMER_WINDOW || this == WINTER_WINDOW
}

/** Representa una liga/división. tier 1 = máxima categoría, 4 = regional/juvenil. */
data class League(
    val id: Long,
    val country: Country,
    val name: String,
    val tier: Int,
)

data class Club(
    val id: Long,
    val name: String,
    val leagueId: Long,
    val tier: Int,
    val country: Country,
    /** 1..100 prestigio del club */
    val prestige: Int,
    /** Presupuesto de traspasos en euros */
    val transferBudget: Long,
    /** Masa salarial anual disponible para nuevos contratos en euros */
    val wageBudget: Long,
    /** Relación del agente con el club (-100..100). Por debajo de -60 el club te veta. */
    val agentRelation: Int = 0,
    /** Calidad media de la plantilla (CA) */
    val squadQuality: Int,
) {
    val vetoesAgent get() = agentRelation <= -60
}

data class Player(
    val id: Long,
    val firstName: String,
    val lastName: String,
    val age: Int,
    val country: Country,
    val position: Position,
    /** Calidad actual 1..200 */
    val ca: Int,
    /** Potencial máximo 1..200 (oculto hasta que lo descubre un ojeador) */
    val pa: Int,
    val paKnown: Boolean = false,
    /** Estado de forma 0..100 */
    val form: Int = 60,
    /** Moral 0..100 */
    val morale: Int = 60,
    // Atributos psicológicos y comerciales 1..20
    val ambition: Int,
    val loyalty: Int,
    val professionalism: Int,
    val temperament: Int,
    val marketability: Int,
    val clubId: Long?,
    /** Salario anual en euros */
    val salary: Long,
    val contractYearsLeft: Int,
    val releaseClause: Long = 0,
    /** Representado por tu agencia */
    val isClient: Boolean = false,
    /** % comisión que cobra la agencia sobre salario */
    val agentFeePct: Int = 0,
    /** Partidos/minutos de la temporada en curso */
    val seasonMinutes: Int = 0,
    val injuredWeeks: Int = 0,
    /** Exposición mediática acumulada 0..100 */
    val mediaExposure: Int = 20,
    /** Relación con su entrenador 0..100 */
    val coachRelation: Int = 60,
) {
    val fullName get() = "$firstName $lastName"
    val marketValue: Long get() = Valuation.marketValue(this)
}

data class Agency(
    val name: String,
    val money: Long,
    /** Reputación global del agente 0..100 */
    val reputation: Int,
    val officeLevel: Int = 1,
    val scouts: Int = 0,
    val lawyers: Int = 0,
    val marketers: Int = 0,
    val season: Int = 1,
    val phase: Phase = Phase.SUMMER_WINDOW,
    /** Día dentro de la ventana (1..15) o semana dentro de la vuelta (1..WEEKS_PER_HALF) */
    val dayOrWeek: Int = 1,
    /** Acción principal disponible hoy (fase de mercado) */
    val actionAvailable: Boolean = true,
) {
    val maxClients get() = 3 + officeLevel * 3
    val isDeadlineDay get() = phase.isWindow && dayOrWeek == GameCalendar.WINDOW_DAYS

    companion object {
        fun starting(name: String) = Agency(name = name, money = 15_000, reputation = 8)
    }
}

object Valuation {
    /** Valor de mercado estimado (euros) según CA, edad, potencial y contrato. */
    fun marketValue(p: Player): Long {
        val base = Math.pow(p.ca / 10.0, 4.0) * 800.0
        val ageFactor = when {
            p.age <= 19 -> 1.0 + (p.pa - p.ca).coerceAtLeast(0) / 60.0
            p.age <= 23 -> 1.0 + (p.pa - p.ca).coerceAtLeast(0) / 90.0
            p.age <= 28 -> 1.0
            p.age <= 31 -> 0.7
            else -> 0.4
        }
        val contractFactor = when (p.contractYearsLeft) {
            0 -> 0.15; 1 -> 0.6; 2 -> 0.85; else -> 1.0
        }
        val brand = 1.0 + (p.marketability - 10) / 40.0
        return (base * ageFactor * contractFactor * brand).toLong().coerceAtLeast(5_000)
    }

    /** Salario anual "justo" según CA y nivel del club. */
    fun fairSalary(ca: Int, clubTier: Int): Long {
        val base = Math.pow(ca / 10.0, 4.0) * 60.0
        val tierFactor = when (clubTier) { 1 -> 1.0; 2 -> 0.45; 3 -> 0.18; else -> 0.07 }
        return (base * tierFactor).toLong().coerceAtLeast(6_000)
    }
}
