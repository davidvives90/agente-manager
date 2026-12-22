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
        clients.firstOrNull { it.trialClubId != null && a.phase.isWindow && it.clubId != null }?.let {
            out += Task("${clubs[it.trialClubId]?.name ?: "Un club"} quedó prendado de ${it.fullName} en la prueba: el mercado está abierto, ofréceselo.", Target.PLAYER, it.id, urgent = true)
        }
        clients.firstOrNull { it.clubId == null && it.preContractClubId == null }?.let {
            out += Task("${it.fullName} está sin equipo: llévalo a una prueba u ofrécelo (los libres fichan en cualquier momento).", Target.PLAYER, it.id, urgent = true)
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
        clients.firstOrNull { p ->
            p.clubId != null && p.coachRelation < 35 && ClientType.of(p, clubs[p.clubId]?.tier) == ClientType.PROFESIONAL
        }?.let {
            out += Task("El míster de ${it.fullName} no cuenta con él: pide una reunión con el entrenador.", Target.PLAYER, it.id)
        }
        if (!a.phase.isWindow) clients.firstOrNull { p ->
            p.clubId != null && p.trialClubId == null && ClientType.of(p, clubs[p.clubId]?.tier) == ClientType.PROMESA && p.ca >= (clubs[p.clubId]?.squadQuality ?: 0)
        }?.let {
            out += Task("${it.fullName} se sale en su equipo: llévalo a una prueba con un club mejor para el próximo mercado.", Target.PLAYER, it.id)
        }
        val youth = clients.count { ClientType.of(it, clubs[it.clubId]?.tier) == ClientType.PROMESA }
        val freeYouth = a.slotsFor(ClientType.PROMESA) - youth
        val freePro = a.slotsFor(ClientType.PROFESIONAL) - (clients.size - youth)
        val free = freeYouth.coerceAtLeast(0) + freePro.coerceAtLeast(0)
        if (freeYouth > 0) out += Task(
            "Tienes $freeYouth plaza${if (freeYouth > 1) "s" else ""} de promesa libre${if (freeYouth > 1) "s" else ""}: capta un juvenil en Mercado.",
            Target.MARKET,
        ) else if (freePro > 0) out += Task("Tienes $freePro plaza${if (freePro > 1) "s" else ""} de profesional libre${if (freePro > 1) "s" else ""}: busca un jugador hecho en Mercado.", Target.MARKET)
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
