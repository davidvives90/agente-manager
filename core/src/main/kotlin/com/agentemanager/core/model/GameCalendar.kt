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
            return Tick(a.copy(dayOrWeek = a.dayOrWeek + 1, actionAvailable = true), false, false)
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
                phase = next, dayOrWeek = 1, actionAvailable = true,
                season = if (seasonEnded) a.season + 1 else a.season,
            ),
            phaseChanged = true, seasonEnded = seasonEnded,
        )
    }

    fun label(a: Agency): String = if (a.phase.isWindow) {
        if (a.isDeadlineDay) "DEADLINE DAY · Día ${a.dayOrWeek}/$WINDOW_DAYS"
        else "Día ${a.dayOrWeek}/$WINDOW_DAYS"
    } else "Semana ${a.dayOrWeek}/$WEEKS_PER_HALF"
}
