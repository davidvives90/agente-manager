package com.agentemanager.core.engine

/**
 * Tutorial de la primera partida: empiezas sin jugadores y aprendes a captar al primero,
 * buscarle club, negociar en tres frentes y avanzar el calendario. Se puede saltar en cualquier momento.
 */
object Tutorial {
    enum class Step(val title: String, val text: String, val button: String, val target: Roadmap.Target?) {
        WELCOME(
            "Bienvenido a tu agencia",
            "No tienes ningún futbolista. Tu negocio es representarlos: les buscas club, negocias sus contratos y te llevas una comisión. Vamos a fichar al primero.",
            "Empezar", null,
        ),
        FOLLOW(
            "1 · Observa a un chaval",
            "En Mercado tienes tres juveniles apuntados. Pulsa «Seguir» en uno: verás mejor su nivel (CA) y su techo (PA). Cuanto más lo sigas, más afinado el informe.",
            "Ir a Mercado", Roadmap.Target.MARKET,
        ),
        RECRUIT(
            "2 · Fíchalo para tu agencia",
            "Si te convence, pulsa «Captar». Firmará un contrato de representación contigo: a partir de ahí cobras un % de todo lo que gane.",
            "Ir a Mercado", Roadmap.Target.MARKET,
        ),
        OFFER(
            "3 · Búscale equipo",
            "En Cartera, pulsa «Mover» en tu nuevo cliente y elige un club. A las promesas puedes llevarlas a una prueba o ofrecerlas aunque el mercado esté cerrado.",
            "Ir a Cartera", Roadmap.Target.CLIENTS,
        ),
        NEGOTIATE(
            "4 · Negocia y firma",
            "En la sala hay tres frentes: el club que vende, el que compra y tu jugador. Cuando los tres estén en verde aparece el botón FIRMAR. Firmar te da tu primera prima.",
            "Ir a Mensajes", Roadmap.Target.INBOX,
        ),
        ADVANCE(
            "5 · Avanza el calendario",
            "Cada día de mercado tienes 1 acción y cada semana de temporada 3. Cuando no te queden, pulsa Avanzar. La hoja de ruta del Despacho te dirá qué es lo urgente.",
            "Entendido", null,
        );

        val number get() = ordinal + 1
    }

    const val FIRST = 1
    val total get() = Step.entries.size

    fun step(n: Int): Step? = Step.entries.getOrNull(n - 1)

    /** Avanza si el paso actual es [from]. Devuelve el nuevo número de paso (0 = terminado). */
    fun after(current: Int, from: Step): Int =
        if (current == from.number) (if (from.number >= total) 0 else from.number + 1) else current
}
