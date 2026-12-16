package com.agentemanager.core.model

/**
 * Calendario: Mercado de verano (15 días) -> 1ª vuelta (semanas) -> Mercado de invierno (15 días) -> 2ª vuelta.
 * En mercado cada turno es un día con 1 acción principal. En temporada cada turno es una semana.
 */
object GameCalendar {
    const val WINDOW_DAYS = 15
    const val WEEKS_PER_HALF = 16

    data class Tick(val agency: Agency, val phaseChanged: Boolean, val seasonEnded: Boolean)

    fun advance(a: Agency): Tick {
        val limit = if (a.phase.isWindow) WINDOW_DAYS else WEEKS_PER_HALF
        if (a.dayOrWeek < limit) {
            return Tick(a.copy(dayOrWeek = a.dayOrWeek + 1, actionsLeft = a.actionsFor(a.phase), hour = 8), false, false)
        }
        val next = when (a.phase) {
            Phase.SUMMER_WINDOW -> Phase.FIRST_HALF
            Phase.FIRST_HALF -> Phase.WINTER_WINDOW
            Phase.WINTER_WINDOW -> Phase.SECOND_HALF
            Phase.SECOND_HALF -> Phase.SUMMER_WINDOW
        }
        val seasonEnded = a.phase == Phase.SECOND_HALF
        return Tick(
            a.copy(
                phase = next, dayOrWeek = 1, actionsLeft = a.actionsFor(next), hour = 8,
                season = if (seasonEnded) a.season + 1 else a.season,
            ),
            phaseChanged = true, seasonEnded = seasonEnded,
        )
    }

    /** Horas que consume cada acción en el Deadline Day. */
    const val HOURS_OFFER = 2
    const val HOURS_ROUND = 1
    const val HOURS_TACTIC = 1
    const val HOURS_TRAVEL = 3

    fun label(a: Agency): String = if (a.phase.isWindow) {
        if (a.isDeadlineDay) "DEADLINE DAY · ${"%02d".format(a.hour.coerceAtMost(24))}:00"
        else "Día ${a.dayOrWeek}/$WINDOW_DAYS"
    } else "Semana ${a.dayOrWeek}/$WEEKS_PER_HALF"
}
