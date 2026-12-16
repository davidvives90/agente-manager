package com.agentemanager.core.engine

import com.agentemanager.core.model.*

/**
 * Hoja de ruta del Despacho: 1 a 3 tareas concretas y accionables según el estado de la partida.
 * Cada tarea lleva un destino para que la UI navegue directamente.
 */
object Roadmap {
    enum class Target { MARKET, CLIENTS, PLAYER, INBOX, NEGOTIATION, ADVANCE, UPGRADES }

    data class Task(val text: String, val target: Target, val id: Long? = null, val urgent: Boolean = false)

    fun tasks(
        a: Agency,
        clients: List<Player>,
        clubs: Map<Long, Club>,
        pendingEvents: Int,
        crises: Int,
        negotiations: List<NegotiationState>,
    ): List<Task> {
        val out = mutableListOf<Task>()
        val names = clients.associate { it.id to it.fullName }
        if (crises > 0) out += Task("Tienes $crises crisis sin resolver en Mensajes: decide antes de que empeoren.", Target.INBOX, urgent = true)
        negotiations.firstOrNull { it.readyToSign || it.status == NegotiationStatus.PLAYER_DECISION }?.let {
            out += Task("Todo listo para firmar a ${names[it.playerId] ?: "tu cliente"}: entra y cierra la operación.", Target.NEGOTIATION, it.id, urgent = true)
        }
        negotiations.firstOrNull { it.isOpen && !it.sellerOk }?.let {
            out += Task("La salida de ${names[it.playerId] ?: "tu cliente"} está bloqueada: ofrece futura venta, cesión o pide al comprador que suba.", Target.NEGOTIATION, it.id)
        }
        clients.firstOrNull { it.clubId == null && it.preContractClubId == null }?.let {
            out += Task("${it.fullName} está sin equipo: búscale club (los libres se pueden fichar en cualquier momento).", Target.PLAYER, it.id, urgent = true)
        }
        clients.firstOrNull { it.form < 35 && it.clubId != null }?.let {
            out += Task("${it.fullName} tiene la forma baja (${it.form}): charla individual, pide minutos al míster o búscale una cesión.", Target.PLAYER, it.id)
        }
        clients.firstOrNull { it.agentSatisfaction < 40 }?.let {
            out += Task("${it.fullName} está descontento contigo (${it.agentSatisfaction}): una charla o un buen contrato lo arreglan.", Target.PLAYER, it.id)
        }
        clients.firstOrNull { it.clubId != null && it.contractYearsLeft <= 1 && it.preContractClubId == null }?.let {
            out += Task("A ${it.fullName} le queda ${it.contractYearsLeft} año de contrato: renueva o firma un precontrato.", Target.PLAYER, it.id)
        }
        if (pendingEvents > crises) out += Task("Tienes ${pendingEvents - crises} mensajes pendientes en la bandeja.", Target.INBOX)
        val free = a.maxClients - clients.size
        if (free > 0) out += Task(
            "Tienes $free hueco${if (free > 1) "s" else ""} libre${if (free > 1) "s" else ""} en Cartera: capta un juvenil o un libre en Mercado.",
            Target.MARKET,
        )
        if (a.phase.isWindow && a.actionsLeft > 0 && clients.isNotEmpty() && negotiations.none { it.isLive }) {
            val best = clients.filter { it.clubId != null }.maxByOrNull { it.ca - (clubs[it.clubId]?.squadQuality ?: 0) }
            if (best != null) out += Task("Mercado abierto: ofrece a ${best.fullName} a un club de más nivel.", Target.PLAYER, best.id)
        }
        val officeCost = Economy.upgradeCost(a, Economy.Upgrade.OFFICE)
        if (free == 0 && officeCost != null && a.money >= officeCost) out += Task("Cartera llena y tienes caja: múdate de oficina para tener más plazas.", Target.UPGRADES)
        if (out.isEmpty()) out += Task(if (a.phase.isWindow) "Nada urgente: avanza al siguiente día de mercado." else "Nada urgente: avanza la semana y mira cómo juegan tus clientes.", Target.ADVANCE)
        return out.take(3)
    }
}
