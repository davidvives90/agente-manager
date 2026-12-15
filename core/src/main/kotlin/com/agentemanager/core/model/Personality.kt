package com.agentemanager.core.model

/**
 * 18 arquetipos psicológicos. Cada uno aplica modificadores numéricos en los motores:
 *  - training:        multiplicador de progresión y de forma semanal (1.0 = neutro)
 *  - marketing:       multiplicador del valor de patrocinios y de su disposición a hacer campañas
 *  - loyalty:         -1..+1, retención con club y con agente (+ = más difícil de mover)
 *  - crisisRisk:      multiplicador de probabilidad de escándalos / eventos negativos
 *  - salaryDemand:    multiplicador del salario que espera
 *  - partyRisk:       multiplicador del riesgo de fiesta y lesiones musculares por vida nocturna
 *  - abroad:          -1..+1, disposición a jugar en otro país (− = sufre lejos de casa)
 *  - pressure:        0..1 sensibilidad a la presión de un club grande (1 = muy frágil)
 *  - mediaLoadCap:    horas semanales de marketing que tolera sin bajar el rendimiento
 *  - envDependence:   0..1 cuánto le afecta su entorno (Influenciable = 1)
 */
enum class Personality(
    val display: String,
    val description: String,
    val training: Double,
    val marketing: Double,
    val loyalty: Double,
    val crisisRisk: Double,
    val salaryDemand: Double,
    val partyRisk: Double,
    val abroad: Double,
    val pressure: Double,
    val mediaLoadCap: Int,
    val envDependence: Double,
) {
    MODEL_PRO("Profesional Ejemplar", "Entrena al 100%, casi inmune a las fiestas. Prioriza proyectos deportivos serios.", 1.25, 0.9, 0.2, 0.4, 1.0, 0.1, 0.2, 0.3, 6, 0.3),
    MERCENARY("Mercenario", "Solo mira el dinero y las primas. Fácil de mover, imposible de retener si otro paga más.", 0.95, 1.0, -0.8, 1.0, 1.35, 0.9, 0.7, 0.4, 8, 0.5),
    LOYAL("Leal / Hombre de Club", "Rechaza ofertas superiores para quedarse. Exige cláusulas de fidelidad.", 1.05, 0.9, 0.9, 0.6, 0.9, 0.6, -0.5, 0.4, 6, 0.4),
    PARTY_ANIMAL("Fiestero / Noctámbulo", "Mucho tirón mediático, pero escándalos nocturnos y lesiones musculares.", 0.8, 1.25, -0.2, 1.8, 1.1, 2.5, 0.4, 0.5, 10, 0.7),
    NARCISSIST("Narcisista / Estrella Mediática", "Quiere ser el mejor pagado, adora la TV y se enfada si no es titular.", 0.95, 1.4, -0.3, 1.4, 1.3, 1.2, 0.3, 0.5, 12, 0.5),
    SHY("Tímido / Introvertido", "Odia los focos. Rinde muy bien con entorno tranquilo y agente protector.", 1.1, 0.55, 0.4, 0.5, 0.9, 0.3, -0.3, 0.7, 3, 0.7),
    LEADER("Líder Nato / Capitán", "Respetado por los entrenadores. Exige proyectos ganadores y capitanía.", 1.15, 1.1, 0.5, 0.6, 1.1, 0.4, 0.1, 0.2, 7, 0.3),
    VOLATILE("Temperamental / Volátil", "Expulsiones, peleas con el míster y polémicas en redes.", 0.95, 1.05, -0.2, 1.9, 1.05, 1.2, 0.2, 0.6, 7, 0.6),
    AMBITIOUS("Ambicioso Sin Freno", "Quiere un club más grande cada año. Si no se lo consigues, cambia de agente.", 1.15, 1.1, -0.6, 0.9, 1.15, 0.6, 0.7, 0.3, 8, 0.4),
    CONFORMIST("Conformista", "Con un contrato largo baja la intensidad. Prefiere ciudades cómodas.", 0.85, 0.9, 0.3, 0.7, 1.0, 0.8, -0.2, 0.5, 6, 0.5),
    INFLUENCEABLE("Influenciable", "Es lo que es su entorno: con un mal entorno se hunde, con uno bueno brilla.", 1.0, 1.0, 0.0, 1.0, 1.0, 1.0, 0.1, 0.6, 7, 1.0),
    ANXIOUS("Fragilidad Mental / Ansioso", "Sufre la presión de los grandes. Brilla en clubes familiares.", 1.0, 0.7, 0.3, 1.1, 0.95, 0.6, -0.3, 1.0, 4, 0.8),
    GLOBETROTTER("Trotamundos / Aventurero", "Le encanta cambiar de país y cultura. Se adapta a cualquier liga.", 1.0, 1.1, -0.5, 0.8, 1.05, 0.9, 1.0, 0.3, 8, 0.4),
    HOMEBODY("Casero / Arraigado", "No quiere salir de su país. Se hunde si lo traspasas lejos.", 1.0, 0.9, 0.6, 0.7, 0.95, 0.5, -1.0, 0.6, 6, 0.6),
    OBSESSIVE("Competitivo Obsesivo", "Entrena extra y odia perder. Choca con compañeros poco profesionales.", 1.3, 0.85, 0.1, 0.9, 1.05, 0.2, 0.3, 0.3, 5, 0.3),
    MENTOR("Veterano Mentor", "A partir de los 30 ayuda a crecer a los jóvenes de tu agencia de su club.", 1.05, 0.9, 0.5, 0.5, 0.95, 0.4, 0.0, 0.2, 6, 0.3),
    REBEL("Rebelde / Anti-Sistema", "No hace anuncios tradicionales, discute con directivas, ídolo de la afición.", 1.0, 0.5, 0.2, 1.5, 1.0, 1.0, 0.2, 0.3, 4, 0.5),
    BUSINESSMAN("Calculador / Empresario", "Piensa como inversor: pide % alto de derechos de imagen y valora tus finanzas.", 1.0, 1.3, -0.2, 0.6, 1.2, 0.4, 0.5, 0.3, 9, 0.4);

    /** ¿Aceptaría campañas publicitarias "tradicionales"? */
    val acceptsTraditionalAds get() = this != REBEL
}

/** Tipo de entorno personal (familia, pareja, amigos). */
enum class Environment(
    val display: String,
    val description: String,
    /** multiplicador de progresión */
    val development: Double,
    /** multiplicador de eventos negativos */
    val eventRisk: Double,
    /** multiplicador de ingresos de marketing */
    val marketing: Double,
    /** facilita (+) o complica (−) las negociaciones razonables, −1..+1 */
    val negotiation: Double,
    /** reticencia a cambios arriesgados (0..1) */
    val conservatism: Double,
) {
    SOLITARY("Sin entorno / Desarraigado", "Vulnerable a la depresión y a la mala adaptación. Necesita un tutor.", 0.85, 1.4, 0.9, 0.0, 0.3),
    FAMILY("Tranquilo / Familiar", "Estabilidad total, progresión constante, pero conservador ante riesgos.", 1.05, 0.6, 0.85, 0.2, 0.8),
    PROFESSIONAL("Apacible / Profesional", "Familia con mentalidad empresarial: dieta, imagen y negociaciones razonables.", 1.15, 0.5, 1.25, 0.5, 0.4),
    TOXIC("Conflictivo / Tóxico", "Padres o amigos interesados: comisiones por fuera, fiestas y cambios de club por dinero.", 0.85, 1.8, 1.0, -0.6, 0.1),
}

/** Rasgos ocultos que alteran la progresión real respecto a lo que estima el ojeador. */
enum class HiddenTrait(val display: String) {
    NONE("—"),
    LATE_BLOOMER("Desarrollo tardío"),
    GLASS("Jugador de cristal"),
    EARLY_PEAK("Techo prematuro"),
}
