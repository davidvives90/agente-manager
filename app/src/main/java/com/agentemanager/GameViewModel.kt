package com.agentemanager

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.agentemanager.core.engine.*
import com.agentemanager.core.model.*
import com.agentemanager.data.db.AppDatabase
import com.agentemanager.data.db.toModel
import com.agentemanager.data.repo.ActionResult
import com.agentemanager.data.repo.GameRepository
import com.agentemanager.data.repo.ProspectFilter
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

sealed interface Screen {
    data object Dashboard : Screen
    data object Clients : Screen
    data object Market : Screen
    data object Agency : Screen
    data class PlayerDetail(val playerId: Long) : Screen
    data class Negotiation(val negotiationId: Long) : Screen
}

class GameViewModel(app: Application) : AndroidViewModel(app) {
    val repo = GameRepository(AppDatabase.get(app))

    private val _hasGame = MutableStateFlow<Boolean?>(null)
    val hasGame: StateFlow<Boolean?> = _hasGame

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

    private val backStack = MutableStateFlow<List<Screen>>(listOf(Screen.Dashboard))
    val screen: StateFlow<Screen> = backStack.map { it.last() }.stateIn(viewModelScope, SharingStarted.Eagerly, Screen.Dashboard)

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages

    val agencyEntity = repo.agency.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val agency: StateFlow<Agency?> = repo.agency.map { it?.toModel() }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val clients = repo.clients.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val events = repo.pendingEvents.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val news = repo.recentNews.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val negotiations = repo.openNegotiations.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val contracts = repo.recentContracts.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _clubs = MutableStateFlow<Map<Long, Club>>(emptyMap())
    val clubs: StateFlow<Map<Long, Club>> = _clubs

    init {
        viewModelScope.launch {
            val has = repo.hasGame()
            if (has) _clubs.value = repo.clubs()
            _hasGame.value = has
        }
    }

    // ---- navegación
    fun navigateRoot(s: Screen) { backStack.value = listOf(s) }
    fun push(s: Screen) { backStack.value = backStack.value + s }
    fun back(): Boolean {
        if (backStack.value.size <= 1) return false
        backStack.value = backStack.value.dropLast(1)
        return true
    }

    private fun run(block: suspend () -> ActionResult?) = viewModelScope.launch {
        _busy.value = true
        try {
            val r = block()
            _clubs.value = repo.clubs()
            if (r != null) {
                if (r.message.isNotBlank()) _messages.emit(r.message)
                r.negotiationId?.let { id -> if ((screen.value as? Screen.Negotiation)?.negotiationId != id) push(Screen.Negotiation(id)) }
            }
        } catch (t: Throwable) {
            _messages.emit("Error: ${t.message}")
        } finally {
            _busy.value = false
        }
    }

    // ---- acciones
    fun newGame(agent: String, agency: String, country: Country) = run {
        repo.newGame(agent.ifBlank { "Agente" }, agency.ifBlank { "Agencia Sin Nombre" }, country)
        _hasGame.value = true
        backStack.value = listOf(Screen.Dashboard)
        ActionResult("¡Bienvenido al negocio!")
    }

    fun advance() = run { repo.advance() }
    fun resolveEvent(eventId: Long, choice: Int) = run { repo.resolveEvent(eventId, choice) }
    fun offerPlayer(playerId: Long, clubId: Long) = run { repo.offerPlayer(playerId, clubId) }
    fun startRenewal(playerId: Long) = run { repo.startRenewal(playerId) }
    fun recruit(playerId: Long) = run { repo.recruit(playerId) }
    fun scout(playerId: Long) = run { repo.scout(playerId) }
    fun release(playerId: Long) = run { repo.releaseClient(playerId).also { back() } }
    fun buy(u: Economy.Upgrade) = run { repo.buyUpgrade(u) }
    fun negotiate(id: Long, move: AgentMove) = run {
        val r = repo.negotiate(id, move)
        r.copy(negotiationId = null)
    }

    fun negotiation(id: Long) = repo.negotiation(id)
    suspend fun player(id: Long) = repo.player(id)
    suspend fun suitableClubs(p: Player) = repo.suitableClubs(p)
    suspend fun prospects(f: ProspectFilter) = repo.prospects(f)
    suspend fun leagues() = repo.leagues()
    fun tacticAvailable(s: NegotiationState, t: PressureTactic, p: Player, a: Agency) = repo.tacticAvailable(s, t, p, a)
    fun greedRatio(s: NegotiationState, t: Terms, p: Player) = repo.greedRatio(s, t, p)
}
