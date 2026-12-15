package com.agentemanager.core.engine

enum class AchievementCategory(val display: String) { SPORT("Deportivos"), MONEY("Negociación y dinero"), MANAGEMENT("Gestión y moral") }

data class Achievement(
    val id: String,
    val title: String,
    val description: String,
    val category: AchievementCategory,
    /** Título de prestigio que desbloquea para tu perfil de agente */
    val rewardTitle: String,
    /** Objetivo de contador (para logros acumulativos), 1 = instantáneo */
    val target: Int = 1,
)

/** Señales que emite la partida y que escucha el motor de logros. */
sealed interface Signal {
    data class DealClosed(
        val kind: NegotiationKind, val fee: Long, val signingBonus: Long, val hiddenCommission: Long,
        val deadlineHour: Int?, val timesSoldByAgency: Int, val recruitedValue: Long, val buyerTier: Int,
        val wasAmateur: Boolean,
    ) : Signal
    data object FaxFailed : Signal
    data class Money(val cash: Long, val netWorth: Long) : Signal
    data class Clients(val count: Int, val calledUp: Int, val wonderkids: Int, val inTier1: Int) : Signal
    data class ChampionsDebutFromRegional(val playerName: String) : Signal
    data object BallonDor : Signal
    data object LeagueTitle : Signal
    data class Retired(val seasonsAsClient: Int, val clubChanges: Int) : Signal
    data object Firefighter : Signal
    data class Morality(val value: Int) : Signal
    data object PoachSuccess : Signal
    data object LeakSuccess : Signal
    data class Office(val level: Int, val jet: Boolean) : Signal
    data class Gala(val rank: Int) : Signal
    data object Documentary : Signal
    data class ImageRightsSeason(val amount: Long) : Signal
    data object LoanRepaid : Signal
}

/** Catálogo de 30 logros persistentes (globales a la app, compartidos entre partidas). */
object Achievements {
    val all: List<Achievement> = listOf(
        // Deportivos
        Achievement("FROM_MUD_TO_GOLD", "De barro a oro", "Un jugador que captaste en categoría regional debuta en la Copa de Europa.", AchievementCategory.SPORT, "Alquimista"),
        Achievement("BALLON_DOR", "Balón de Oro", "Representa al ganador del premio al mejor jugador del mundo.", AchievementCategory.SPORT, "Agente de Oro"),
        Achievement("NATIONAL_FIVE", "Selección Nacional", "Ten 5 clientes convocados a la vez para un gran torneo.", AchievementCategory.SPORT, "Seleccionador en la sombra"),
        Achievement("LEAGUE_TITLE", "Campeón", "Un cliente gana una liga de 1ª división.", AchievementCategory.SPORT, "Campeón"),
        Achievement("TOP_FLIGHT", "Primera división", "Un cliente juega en un club de 1ª división.", AchievementCategory.SPORT, "Profesional"),
        Achievement("WONDERKID", "Wonderkid", "Representa a un jugador de 21 años o menos con CA ≥ 150.", AchievementCategory.SPORT, "Ojo clínico"),
        Achievement("FIVE_IN_TOP", "Cinco en la élite", "Ten 5 clientes jugando a la vez en 1ª división.", AchievementCategory.SPORT, "Superagente"),
        // Negociación y dinero
        Achievement("FIRST_DEAL", "Primer contrato", "Cierra tu primera operación.", AchievementCategory.MONEY, "Agente FIFA"),
        Achievement("DEADLINE_KING", "El Rey del Deadline", "Cierra un traspaso de más de 50 M€ en la última hora del día 15.", AchievementCategory.MONEY, "Rey del Deadline"),
        Achievement("FREE_AGENT_BONUS", "Agente Libre", "Consigue una prima de fichaje superior a 10 M€ para un jugador libre.", AchievementCategory.MONEY, "Señor Bosman"),
        Achievement("FINANCIAL_EMPIRE", "Imperio Financiero", "Acumula 100 M€ de patrimonio neto.", AchievementCategory.MONEY, "Magnate"),
        Achievement("BROKEN_FAX", "El Fax Roto", "Que se te caiga un fichaje en el minuto 23:59.", AchievementCategory.MONEY, "Gafado"),
        Achievement("FIRST_MILLION", "Primer millón", "Ten 1 M€ en caja.", AchievementCategory.MONEY, "Millonario"),
        Achievement("BIG_FISH", "Pez gordo", "Cierra un traspaso de 20 M€ o más.", AchievementCategory.MONEY, "Pez gordo"),
        Achievement("HIDDEN_HAND", "Mano oculta", "Cierra una operación con comisión oculta.", AchievementCategory.MONEY, "El Oscuro"),
        Achievement("BLUFF_MASTER", "Maestro del farol", "Cuela 5 filtraciones a la prensa.", AchievementCategory.MONEY, "Trilero", target = 5),
        Achievement("DEAL_MACHINE", "Máquina de cerrar", "Cierra 25 operaciones.", AchievementCategory.MONEY, "Cerrador", target = 25),
        Achievement("SPONSOR_KING", "Rey de la imagen", "Ingresa 1 M€ en derechos de imagen en una temporada.", AchievementCategory.MONEY, "Rey de la imagen"),
        // Gestión y moral
        Achievement("THE_FATHER", "El Padre", "Retira a un futbolista tras representarlo más de 12 años sin cambiar de club.", AchievementCategory.MANAGEMENT, "El Padre"),
        Achievement("THE_SHARK", "El Tiburón", "Vende al mismo jugador 4 veces en su carrera.", AchievementCategory.MANAGEMENT, "Tiburón"),
        Achievement("FIREFIGHTER", "Bombero", "Salva los patrocinios de un jugador tras un escándalo grave.", AchievementCategory.MANAGEMENT, "Bombero"),
        Achievement("RESURRECTION", "Resurrección", "Capta a un jugador valorado en menos de 500 k€ y véndelo por más de 15 M€.", AchievementCategory.MANAGEMENT, "Nigromante"),
        Achievement("GUARDIAN_ANGEL", "Ángel de la guarda", "Alcanza +80 en el medidor Protector.", AchievementCategory.MANAGEMENT, "Protector"),
        Achievement("COLD_BLOOD", "Sangre fría", "Llega a −80 en el medidor Tiburón.", AchievementCategory.MANAGEMENT, "Sangre fría"),
        Achievement("POACHER", "Cazador furtivo", "Roba un cliente a una agencia rival.", AchievementCategory.MANAGEMENT, "Furtivo"),
        Achievement("FULL_HOUSE", "Casa llena", "Representa a 10 jugadores a la vez.", AchievementCategory.MANAGEMENT, "Casa llena"),
        Achievement("GLOBAL_OFFICE", "Sede internacional", "Múdate a una sede internacional.", AchievementCategory.MANAGEMENT, "Internacional"),
        Achievement("JET_SET", "Jet set", "Compra un jet privado.", AchievementCategory.MANAGEMENT, "Jet set"),
        Achievement("AGENT_OF_YEAR", "Agente del Año", "Gana la gala anual del ranking de agencias.", AchievementCategory.MANAGEMENT, "Agente del Año"),
        Achievement("DOCUMENTARY", "Luces, cámara…", "Produce un documental sobre un cliente.", AchievementCategory.MANAGEMENT, "Productor"),
        Achievement("SURVIVOR", "Superviviente", "Devuelve un préstamo bancario completo.", AchievementCategory.MANAGEMENT, "Superviviente"),
        Achievement("AMATEUR_TO_PRO", "Del barrio al estadio", "Un amateur que captaste firma con un club de 1ª o 2ª.", AchievementCategory.MANAGEMENT, "Descubridor"),
    )

    val byId = all.associateBy { it.id }

    data class Progress(val unlocked: Set<String>, val counters: Map<String, Int>)

    /** Devuelve los logros recién desbloqueados y los contadores actualizados. */
    fun evaluate(signal: Signal, progress: Progress): Pair<List<Achievement>, Map<String, Int>> {
        val hits = mutableListOf<String>()
        val counters = progress.counters.toMutableMap()
        fun bump(id: String) { counters[id] = (counters[id] ?: 0) + 1; if (counters.getValue(id) >= byId.getValue(id).target) hits += id }
        when (signal) {
            is Signal.DealClosed -> {
                hits += "FIRST_DEAL"; bump("DEAL_MACHINE")
                if (signal.kind == NegotiationKind.TRANSFER && signal.fee > 50_000_000 && signal.deadlineHour != null && signal.deadlineHour >= 23) hits += "DEADLINE_KING"
                if (signal.kind == NegotiationKind.FREE_AGENT && signal.signingBonus > 10_000_000) hits += "FREE_AGENT_BONUS"
                if (signal.fee >= 20_000_000) hits += "BIG_FISH"
                if (signal.hiddenCommission > 0) hits += "HIDDEN_HAND"
                if (signal.kind == NegotiationKind.TRANSFER && signal.timesSoldByAgency >= 4) hits += "THE_SHARK"
                if (signal.recruitedValue in 1 until 500_000 && signal.fee > 15_000_000) hits += "RESURRECTION"
                if (signal.wasAmateur && signal.buyerTier <= 2) hits += "AMATEUR_TO_PRO"
            }
            Signal.FaxFailed -> hits += "BROKEN_FAX"
            is Signal.Money -> {
                if (signal.cash >= 1_000_000) hits += "FIRST_MILLION"
                if (signal.netWorth >= 100_000_000) hits += "FINANCIAL_EMPIRE"
            }
            is Signal.Clients -> {
                if (signal.count >= 10) hits += "FULL_HOUSE"
                if (signal.calledUp >= 5) hits += "NATIONAL_FIVE"
                if (signal.wonderkids > 0) hits += "WONDERKID"
                if (signal.inTier1 > 0) hits += "TOP_FLIGHT"
                if (signal.inTier1 >= 5) hits += "FIVE_IN_TOP"
            }
            is Signal.ChampionsDebutFromRegional -> hits += "FROM_MUD_TO_GOLD"
            Signal.BallonDor -> hits += "BALLON_DOR"
            Signal.LeagueTitle -> hits += "LEAGUE_TITLE"
            is Signal.Retired -> if (signal.seasonsAsClient > 12 && signal.clubChanges == 0) hits += "THE_FATHER"
            Signal.Firefighter -> hits += "FIREFIGHTER"
            is Signal.Morality -> {
                if (signal.value >= 80) hits += "GUARDIAN_ANGEL"
                if (signal.value <= -80) hits += "COLD_BLOOD"
            }
            Signal.PoachSuccess -> hits += "POACHER"
            Signal.LeakSuccess -> bump("BLUFF_MASTER")
            is Signal.Office -> {
                if (signal.level >= 4) hits += "GLOBAL_OFFICE"
                if (signal.jet) hits += "JET_SET"
            }
            is Signal.Gala -> if (signal.rank == 0) hits += "AGENT_OF_YEAR"
            Signal.Documentary -> hits += "DOCUMENTARY"
            is Signal.ImageRightsSeason -> if (signal.amount >= 1_000_000) hits += "SPONSOR_KING"
            Signal.LoanRepaid -> hits += "SURVIVOR"
        }
        val newOnes = hits.distinct().filter { it !in progress.unlocked }.mapNotNull { byId[it] }
        return newOnes to counters
    }

    /** Bonus de legado para nuevas partidas: +5 k€ y +1 reputación por cada 5 logros. */
    fun legacyBonus(unlockedCount: Int): Pair<Long, Int> = (unlockedCount / 5) * 5_000L to unlockedCount / 5
}
