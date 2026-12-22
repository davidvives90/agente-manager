package com.agentemanager.core

import com.agentemanager.core.sim.BalanceSim
import com.agentemanager.core.sim.BalanceSim.Strategy
import kotlin.test.*

/** Balance de la economía con carreras simuladas (ver BalanceSim). */
class BalanceTest {
    private val runs = (System.getenv("BALANCE_RUNS") ?: "40").toInt()

    @Test fun economyReport() {
        val all = Strategy.entries.associateWith { BalanceSim.summarize(it, runs) }
        all.values.forEach { println("BALANCE · $it") }
        val active = all.getValue(Strategy.ACTIVE)
        val passive = all.getValue(Strategy.PASSIVE)
        val novice = all.getValue(Strategy.NOVICE)
        // Jugar bien debe compensar: el activo acaba la 3ª temporada con más caja que el pasivo
        assertTrue(active.medianMoneyEnd.last() > passive.medianMoneyEnd.last(), "jugar activo no compensa")
        // Un novato no debe arruinarse casi nunca
        assertTrue(novice.brokePct <= 40, "el ${novice.brokePct}% de los novatos acaba en números rojos")
        // El jugador activo debe cerrar operaciones con regularidad
        assertTrue(active.medianDealsPerSeason >= 2.0, "solo ${active.medianDealsPerSeason} tratos por temporada")
    }
}
