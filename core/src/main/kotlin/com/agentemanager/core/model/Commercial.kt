package com.agentemanager.core.model

enum class SponsorCategory(val display: String, val traditional: Boolean, val risky: Boolean = false) {
    BOOTS("Botas", true),
    APPAREL("Ropa deportiva", true),
    CARS("Automóviles", true),
    WATCHES("Relojes", true),
    VIDEOGAMES("Videojuegos", false),
    BETTING("Casas de apuestas", true, risky = true),
    LOCAL_BUSINESS("Negocio local", true),
    STREETWEAR("Streetwear", false),
    TV_EXCLUSIVE("Exclusiva de TV", false),
    DOCUMENTARY("Documental streaming", false),
}

enum class SponsorTier(val display: String, val baseValue: Long, val weeklyHours: Int) {
    LOCAL("Local", 4_000, 1),
    NATIONAL("Nacional", 60_000, 2),
    GLOBAL("Global", 900_000, 3),
}

/** Contrato comercial de un jugador. La agencia cobra su % de derechos de imagen cada semana. */
data class SponsorDeal(
    val id: Long = 0,
    val playerId: Long,
    val brand: String,
    val category: SponsorCategory,
    val tier: SponsorTier,
    /** Valor anual para el jugador (euros) */
    val annualValue: Long,
    val yearsLeft: Int,
    /** Horas semanales de campañas, eventos y rodajes */
    val weeklyHours: Int,
    /** Cláusula moral: se rescinde ante escándalos */
    val moralClause: Boolean = true,
    val active: Boolean = true,
    val seasonSigned: Int = 1,
)

/** Agencia rival persistente con IA propia. */
enum class RivalStyle(val display: String, val aggression: Double, val poachFocus: Double, val bidding: Double) {
    SHARK("El Tiburón", 0.9, 0.8, 0.7),
    SOUTH_SCOUT("El Cazatalentos Sudamericano", 0.5, 0.4, 0.4),
    DIPLOMAT("El Diplomático", 0.3, 0.3, 0.6),
    MEDIA_MOGUL("El Magnate Mediático", 0.6, 0.6, 0.5),
    FAMILY_FIRM("La Firma Familiar", 0.2, 0.2, 0.3),
}

data class RivalAgency(
    val id: Long,
    val name: String,
    val boss: String,
    val style: RivalStyle,
    val reputation: Int,
    val money: Long,
    /** Relación contigo −100..100 */
    val relation: Int = 0,
    val seasonIncome: Long = 0,
    val awards: Int = 0,
)
