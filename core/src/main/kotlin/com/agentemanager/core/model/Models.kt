package com.agentemanager.core.model

/** Países de las 5 grandes ligas (nombres ficticios en ligas y clubes). */
enum class Country(val display: String, val flag: String, val language: String) {
    SPAIN("España", "ES", "español"), ENGLAND("Inglaterra", "EN", "inglés"), ITALY("Italia", "IT", "italiano"),
    GERMANY("Alemania", "DE", "alemán"), FRANCE("Francia", "FR", "francés")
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

/** Personalidad del Director Deportivo: condiciona su paciencia, su olfato para faroles y sus tácticas. */
enum class DirectorStyle(
    val display: String,
    /** multiplicador de pérdida de paciencia */
    val patienceLoss: Double,
    /** 0..1 probabilidad base de detectar un farol */
    val bluffDetection: Double,
    /** multiplicador de la velocidad de concesión */
    val concession: Double,
    /** 0..1 probabilidad por ronda de usar una táctica propia */
    val aggression: Double,
) {
    HARDLINER("Duro", 1.3, 0.55, 0.8, 0.35),
    REASONABLE("Razonable", 0.85, 0.35, 1.1, 0.1),
    POLITICIAN("Político", 1.0, 0.45, 1.0, 0.25),
    IMPULSIVE("Impulsivo", 1.15, 0.2, 1.3, 0.3),
    ANALYST("Analítico", 0.95, 0.7, 0.9, 0.2),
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
    val directorStyle: DirectorStyle = DirectorStyle.REASONABLE,
    /** Juega la Copa de Europa esta temporada */
    val inChampions: Boolean = false,
    // Clasificación de la temporada en curso
    val played: Int = 0,
    val won: Int = 0,
    val drawn: Int = 0,
    val lost: Int = 0,
    val goalsFor: Int = 0,
    val goalsAgainst: Int = 0,
    val titles: Int = 0,
) {
    val vetoesAgent get() = agentRelation <= -60
    val points get() = won * 3 + drawn
    val goalDiff get() = goalsFor - goalsAgainst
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
    /** Potencial máximo 1..200 (nunca se ve exacto: ver ScoutingEngine) */
    val pa: Int,
    /** Conocimiento acumulado del ojeo 0..100 (estrecha las horquillas) */
    val scoutKnowledge: Int = 0,
    /** Estado de forma 0..100 */
    val form: Int = 60,
    /** Moral 0..100 */
    val morale: Int = 60,
    // Atributos psicológicos 1..20
    val ambition: Int,
    val loyalty: Int,
    val professionalism: Int,
    val temperament: Int,
    /** Atractivo mediático / carisma 1..100 */
    val charisma: Int,
    val personality: Personality = Personality.MODEL_PRO,
    val environment: Environment = Environment.FAMILY,
    /** Rasgo oculto: solo se descubre con ojeadores de élite o equipo médico */
    val trait: HiddenTrait = HiddenTrait.NONE,
    val traitKnown: Boolean = false,
    val clubId: Long?,
    /** Salario anual en euros */
    val salary: Long,
    val contractYearsLeft: Int,
    val releaseClause: Long = 0,
    /** Representado por tu agencia */
    val isClient: Boolean = false,
    /** Agencia rival que lo representa (null = sin agente o tuyo) */
    val rivalAgencyId: Long? = null,
    /** Satisfacción con su agente actual 0..100 (tuya si es cliente) */
    val agentSatisfaction: Int = 60,
    /** % comisión que cobra la agencia sobre salario */
    val agentFeePct: Int = 0,
    val seasonMinutes: Int = 0,
    val seasonGoals: Int = 0,
    /** Semanas de la temporada con sobrecarga mediática (frena la progresión) */
    val overloadWeeks: Int = 0,
    val injuredWeeks: Int = 0,
    /** Exposición mediática acumulada 0..100 */
    val mediaExposure: Int = 20,
    /** Relación con su entrenador 0..100 */
    val coachRelation: Int = 60,
    /** Tutor/asistente personal pagado por la agencia */
    val hasTutor: Boolean = false,
    /** Semanas que el entorno queda "aislado" por la agencia */
    val isolatedWeeks: Int = 0,
    /** Apartado del equipo ("la grada") hasta la próxima ventana */
    val frozen: Boolean = false,
    val retired: Boolean = false,
    val calledUp: Boolean = false,
    /** En tu lista de seguimiento */
    val shortlisted: Boolean = false,
    // Historial para logros
    val clientSinceSeason: Int = 0,
    val recruitedTier: Int = 0,
    val recruitedValue: Long = 0,
    val timesSoldByAgency: Int = 0,
    val clubChangesWhileClient: Int = 0,
    /** Cesión: club propietario al que vuelve al final de temporada (null si no está cedido) */
    val loanParentClubId: Long? = null,
    /** Opción de compra de la cesión (0 = sin opción) */
    val loanBuyOption: Long = 0,
    /** Precontrato firmado (Bosman): se incorpora a este club cuando acabe su contrato */
    val preContractClubId: Long? = null,
    val preContractSalary: Long = 0,
    val preContractYears: Int = 0,
    /** Historial de carrera: "temporada|club|valor;..." */
    val careerLog: String = "",
    /** Club que le ha visto en una prueba y quiere hacerle una oferta (promesas). */
    val trialClubId: Long? = null,
) {
    val fullName get() = "$firstName $lastName"
    val onLoan get() = loanParentClubId != null
    val marketValue: Long get() = Valuation.marketValue(this)
    /** Compatibilidad: atractivo publicitario en escala 1..20 */
    val marketability: Int get() = (charisma / 5).coerceIn(1, 20)
}

/** Trasfondos del creador de agente. Bonificaciones en tanto por uno. */
enum class Background(
    val display: String,
    val description: String,
    val playerAffinity: Double = 0.0,
    val talentDetection: Double = 0.0,
    val finance: Double = 0.0,
    val legal: Double = 0.0,
    val sponsorship: Double = 0.0,
    val scoutingPrecision: Double = 0.0,
    val startMoney: Long = 4_000,
    val startRelationTopClubs: Int = 0,
    val traditionalClubDistrust: Int = 0,
    val humblePlayersPenalty: Double = 0.0,
    val lockerRoomContacts: Int = 0,
) {
    EX_PLAYER(
        "Exfutbolista de división inferior", "+15% afinidad con jugadores, +10% detección de talento, −15% habilidad financiera.",
        playerAffinity = 0.15, talentDetection = 0.10, finance = -0.15, lockerRoomContacts = 2,
    ),
    LAWYER(
        "Abogado deportivo", "+20% en cláusulas, blindajes y recursos legales. Menos contactos en vestuarios.",
        legal = 0.20, lockerRoomContacts = -2,
    ),
    MARKETING(
        "Experto en Marketing y RR.PP.", "+25% en patrocinios, derechos de imagen y control de daños. Los clubes tradicionales desconfían.",
        sponsorship = 0.25, traditionalClubDistrust = 10,
    ),
    SCOUT(
        "Ojeador de cantera", "Horquillas un 20% más precisas y ojeo juvenil más barato, pero apenas tienes dinero.",
        scoutingPrecision = 0.20, talentDetection = 0.05, startMoney = 3_000,
    ),
    NEPO(
        "Hijo de directivo / Enchufado", "Más capital y +10 de relación con clubes de 1ª y 2ª, pero los jugadores humildes te ven como poco trabajador.",
        startMoney = 15_000, startRelationTopClubs = 10, humblePlayersPenalty = 0.15,
    ),
}

/** Perfil del agente creado por el jugador. Atributos 1..20. */
data class AgentProfile(
    val firstName: String,
    val lastName: String,
    val nationality: Country,
    val age: Int,
    val background: Background,
    val negotiation: Int = 5,
    val scouting: Int = 5,
    val marketing: Int = 5,
    val crisis: Int = 5,
    val network: Int = 5,
    val title: String = "Novato",
) {
    val fullName get() = "$firstName $lastName"

    /** Edad: joven = más afinidad con juveniles; veterano = mejores contactos pero más exigencia. */
    val youthAffinity: Double get() = ((40 - age) / 100.0).coerceIn(-0.2, 0.15)
    val veteranContacts: Int get() = ((age - 30) / 3).coerceIn(0, 10)

    companion object {
        const val FREE_POINTS = 10
        const val BASE = 5
        const val MAX = 15
    }
}

/** Niveles de oficina: desbloquean plazas de clientes y acceso a clubes top. */
enum class OfficeLevel(val display: String, val youthSlots: Int, val proSlots: Int, val topClubsAccess: Boolean, val weeklyRent: Long) {
    CAFE("Mesa en una cafetería", 4, 2, false, 150),
    SHARED("Despacho compartido", 6, 4, false, 250),
    OWN("Oficinas propias", 8, 8, true, 1_200),
    INTERNATIONAL("Sede internacional", 10, 14, true, 6_000),
    TOWER("Torre corporativa", 12, 22, true, 20_000);

    val maxClients get() = youthSlots + proSlots
}

/**
 * Tipo de cliente. Las promesas (≤ 20 años, sin club o en 3ª/4ª) se trabajan todo el año: pruebas,
 * ofrecerlas a clubes, torneos. Los profesionales viven del mercado, sus clubes y sus entrenadores.
 */
enum class ClientType(val display: String, val short: String) {
    PROMESA("Promesa", "Promesas"),
    PROFESIONAL("Profesional", "Profesionales");

    companion object {
        fun of(p: Player, clubTier: Int?): ClientType =
            if (p.age <= 20 && (p.clubId == null || (clubTier ?: 4) >= 3)) PROMESA else PROFESIONAL
    }
}

data class Agency(
    val name: String,
    val money: Long,
    /** Reputación global del agente 0..100 */
    val reputation: Int,
    val officeLevel: Int = 1,
    /** Nivel del departamento de scouting: 0 = solo tú, 1..5 estrellas */
    val scouts: Int = 0,
    val lawyers: Int = 0,
    val marketers: Int = 0,
    val medicalTeam: Boolean = false,
    val vipBox: Boolean = false,
    val privateJet: Boolean = false,
    val season: Int = 1,
    val phase: Phase = Phase.SUMMER_WINDOW,
    /** Día dentro de la ventana (1..15) o semana dentro de la vuelta (1..WEEKS_PER_HALF) */
    val dayOrWeek: Int = 1,
    /** Acciones principales disponibles hoy (fase de mercado). Jet privado = 2. */
    val actionsLeft: Int = 1,
    /** Reloj del Deadline Day (8..24) */
    val hour: Int = 8,
    /** Medidor dual: −100 Tiburón … +100 Protector */
    val morality: Int = 0,
    val favorsCoach: Int = 0,
    val favorsDirector: Int = 0,
    val favorsPress: Int = 0,
    /** Préstamo bancario pendiente */
    val loan: Long = 0,
    val weeksInRed: Int = 0,
    val agent: AgentProfile = AgentProfile("Agente", "", Country.SPAIN, 30, Background.EX_PLAYER),
    /** Ingresos acumulados de la temporada (ranking) */
    val seasonIncome: Long = 0,
    val gameOver: Boolean = false,
    /** Paso del tutorial (0 = sin tutorial o terminado). */
    val tutorialStep: Int = 0,
) {
    val office: OfficeLevel get() = OfficeLevel.entries[(officeLevel - 1).coerceIn(0, OfficeLevel.entries.size - 1)]
    val maxClients get() = office.maxClients
    fun slotsFor(t: ClientType) = if (t == ClientType.PROMESA) office.youthSlots else office.proSlots
    val isDeadlineDay get() = phase.isWindow && dayOrWeek == GameCalendar.WINDOW_DAYS
    val actionAvailable get() = if (isDeadlineDay) hour < 24 else actionsLeft > 0
    val actionsPerDay get() = if (privateJet) 2 else 1
    /** Acciones disponibles en el turno: 1 por día de mercado (2 con jet), 3 por semana de temporada. */
    fun actionsFor(p: Phase) = if (p.isWindow) actionsPerDay else WEEK_ACTIONS + if (privateJet) 1 else 0
    val moralityLabel get() = when {
        morality >= 40 -> "Agente Protector"
        morality <= -40 -> "Agente Tiburón"
        else -> "Pragmático"
    }

    companion object {
        const val WEEK_ACTIONS = 3
        fun starting(name: String) = Agency(name = name, money = 4_000, reputation = 8)

        fun create(name: String, agent: AgentProfile): Agency {
            val b = agent.background
            val rep = (6 + agent.veteranContacts + agent.network / 4 + if (b == Background.NEPO) 6 else 0).coerceIn(0, 40)
            return Agency(
                name = name, money = b.startMoney, reputation = rep, agent = agent,
                scouts = if (b == Background.SCOUT) 1 else 0,
                lawyers = if (b == Background.LAWYER) 1 else 0,
                marketers = if (b == Background.MARKETING) 1 else 0,
            )
        }
    }
}

object Valuation {
    /** Valor de mercado estimado (euros) según CA, edad, potencial y contrato. */
    fun marketValue(p: Player): Long {
        if (p.retired) return 0
        // Curva más empinada: los chavales regionales valen miles, las estrellas decenas de millones
        val base = Math.pow(p.ca / 10.0, 5.0) * 80.0
        val ageFactor = when {
            p.age <= 19 -> 1.0 + (p.pa - p.ca).coerceAtLeast(0) / 60.0
            p.age <= 23 -> 1.0 + (p.pa - p.ca).coerceAtLeast(0) / 90.0
            p.age <= 28 -> 1.0
            p.age <= 31 -> 0.7
            else -> 0.4
        }
        val contractFactor = if (p.clubId == null) 0.5 else when (p.contractYearsLeft) {
            0 -> 0.15; 1 -> 0.6; 2 -> 0.85; else -> 1.0
        }
        val brand = 1.0 + (p.charisma - 50) / 200.0
        val frozen = if (p.frozen) 0.7 else 1.0
        return (base * ageFactor * contractFactor * brand * frozen).toLong().coerceAtLeast(5_000)
    }

    /** Salario anual "justo" según CA y nivel del club. */
    fun fairSalary(ca: Int, clubTier: Int): Long {
        val base = Math.pow(ca / 10.0, 4.0) * 60.0
        val tierFactor = when (clubTier) { 1 -> 1.0; 2 -> 0.45; 3 -> 0.18; else -> 0.07 }
        return (base * tierFactor).toLong().coerceAtLeast(6_000)
    }
}
