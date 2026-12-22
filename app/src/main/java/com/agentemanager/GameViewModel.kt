package com.agentemanager

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.agentemanager.core.engine.*
import com.agentemanager.core.model.*
import com.agentemanager.data.db.AgencyEntity
import com.agentemanager.data.db.AppDatabase
import com.agentemanager.data.db.toModel
import com.agentemanager.data.repo.ActionResult
import com.agentemanager.data.repo.GameRepository
import com.agentemanager.data.repo.ScoutedPlayer
import com.agentemanager.data.save.AchievementStore
import com.agentemanager.data.save.SlotInfo
import com.agentemanager.data.save.SlotManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Tab(val label: String) { OFFICE("Despacho"), CLIENTS("Cartera"), MARKET("Mercado"), INBOX("Mensajes"), WORLD("Mundo") }

sealed interface Screen {
    data class Main(val tab: Tab) : Screen
    data class PlayerDetail(val playerId: Long) : Screen
    data class Negotiation(val negotiationId: Long) : Screen
}

/** Pantallas previas a la partida: menú de ranuras y creador de agente. */
sealed interface Menu {
    data object Slots : Menu
    data class Creator(val slot: Int) : Menu
}

@OptIn(ExperimentalCoroutinesApi::class)
class GameViewModel(app: Application) : AndroidViewModel(app) {
    val slots = SlotManager(app)
    val achievements = AchievementStore(app)

    private val _repo = MutableStateFlow<GameRepository?>(null)
    val repo: StateFlow<GameRepository?> = _repo

    private val _menu = MutableStateFlow<Menu>(Menu.Slots)
    val menu: StateFlow<Menu> = _menu

    private val _slotCards = MutableStateFlow(slots.all())
    val slotCards: StateFlow<List<Pair<Int, SlotInfo?>>> = _slotCards

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

    private val backStack = MutableStateFlow<List<Screen>>(listOf(Screen.Main(Tab.OFFICE)))
    val screen: StateFlow<Screen> = backStack.map { it.last() }.stateIn(viewModelScope, SharingStarted.Eagerly, Screen.Main(Tab.OFFICE))

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages

    private fun <T> fromRepo(initial: T, f: (GameRepository) -> Flow<T>): StateFlow<T> =
        _repo.flatMapLatest { r -> r?.let(f) ?: flowOf(initial) }.stateIn(viewModelScope, SharingStarted.Eagerly, initial)

    val agencyEntity: StateFlow<AgencyEntity?> = fromRepo(null) { it.agencyEntity }
    val agency: StateFlow<Agency?> = agencyEntity.map { it?.toModel() }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val clients = fromRepo(emptyList()) { it.clients }
    val events = fromRepo(emptyList()) { it.pendingEvents }
    val news = fromRepo(emptyList()) { it.recentNews }
    val negotiations = fromRepo(emptyList()) { it.openNegotiations }
    val closedNegotiations = fromRepo(emptyList()) { it.closedNegotiations }
    val contracts = fromRepo(emptyList()) { it.recentContracts }
    val trophies = fromRepo(emptyList()) { it.trophies }
    val sponsors = fromRepo(emptyList()) { it.sponsors }
    val rivals = fromRepo(emptyList()) { it.rivals }
    val unlocked = achievements.unlocked
    val toasts = achievements.toasts

    private val _clubs = MutableStateFlow<Map<Long, Club>>(emptyMap())
    val clubs: StateFlow<Map<Long, Club>> = _clubs

    // ================================================================== ranuras

    private fun refreshSlots() { _slotCards.value = slots.all() }

    private fun io(block: suspend () -> Unit) = viewModelScope.launch {
        _busy.value = true
        try { withContext(Dispatchers.IO) { block() } }
        catch (e: Exception) { _messages.tryEmit("Error: ${e.message ?: e::class.simpleName}") }
        finally { _busy.value = false }
    }

    fun loadSlot(slot: Int) = io {
        closeCurrent()
        val r = GameRepository(AppDatabase.open(getApplication(), slot), slot, slots, achievements)
        if (!r.hasGame()) { r.close(); _messages.tryEmit("La ranura $slot está vacía"); return@io }
        _clubs.value = r.clubs()
        backStack.value = listOf(Screen.Main(Tab.OFFICE))
        _repo.value = r
    }

    fun startCreator(slot: Int) { _menu.value = Menu.Creator(slot) }
    fun backToSlots() { _menu.value = Menu.Slots; refreshSlots() }

    fun createGame(slot: Int, agencyName: String, profile: AgentProfile, useLegacy: Boolean, tutorial: Boolean = true) = io {
        closeCurrent()
        slots.delete(slot)
        val r = GameRepository(AppDatabase.open(getApplication(), slot), slot, slots, achievements)
        r.newGame(agencyName.ifBlank { "${profile.lastName} Sports" }, profile, useLegacy, tutorial)
        _clubs.value = r.clubs()
        backStack.value = listOf(Screen.Main(Tab.OFFICE))
        _menu.value = Menu.Slots
        _repo.value = r
        refreshSlots()
    }

    fun deleteSlot(slot: Int) = io { if (_repo.value?.slot == slot) closeCurrent(); slots.delete(slot); refreshSlots() }

    fun duplicateSlot(from: Int, to: Int) = io {
        if (_repo.value?.slot == from || _repo.value?.slot == to) closeCurrent()
        slots.duplicate(from, to); refreshSlots(); _messages.tryEmit("Ranura $from duplicada en la ranura $to")
    }

    fun restoreEmergency(slot: Int) = io {
        if (_repo.value?.slot == slot) closeCurrent()
        _messages.tryEmit(if (slots.restoreEmergency(slot)) "Restaurado el turno anterior de la ranura $slot" else "No hay copia de emergencia")
        refreshSlots()
    }

    fun exportSlot(slot: Int, uri: Uri) = io {
        if (_repo.value?.slot == slot) closeCurrent()
        slots.export(slot, uri); _messages.tryEmit("Partida exportada")
    }

    fun importSlot(slot: Int, uri: Uri) = io {
        if (_repo.value?.slot == slot) closeCurrent()
        slots.import(slot, uri); refreshSlots(); _messages.tryEmit("Partida importada en la ranura $slot")
    }

    private fun closeCurrent() {
        _repo.value?.close()
        _repo.value = null
        _clubs.value = emptyMap()
    }

    fun exitToMenu() = io { closeCurrent(); _menu.value = Menu.Slots; refreshSlots() }

    // ================================================================== navegación

    fun tab(t: Tab) { backStack.value = listOf(Screen.Main(t)) }
    fun open(s: Screen) { backStack.value = backStack.value + s }
    fun back(): Boolean {
        if (backStack.value.size <= 1) return false
        backStack.value = backStack.value.dropLast(1); return true
    }

    // ================================================================== acciones

    private fun act(navigate: Boolean = true, block: suspend (GameRepository) -> ActionResult) = viewModelScope.launch {
        val r = _repo.value ?: return@launch
        _busy.value = true
        try {
            val res = withContext(Dispatchers.IO) { block(r) }
            _clubs.value = withContext(Dispatchers.IO) { r.clubs() }
            if (res.message.isNotBlank()) _messages.tryEmit(res.message)
            if (navigate && res.negotiationId != null && (screen.value as? Screen.Negotiation)?.negotiationId != res.negotiationId)
                open(Screen.Negotiation(res.negotiationId))
        } catch (e: Exception) {
            _messages.tryEmit("Error: ${e.message ?: e::class.simpleName}")
        } finally { _busy.value = false }
    }

    fun advance() = act { it.advance() }
    fun offerPlayer(playerId: Long, clubId: Long) = act { it.offerPlayer(playerId, clubId) }
    fun startRenewal(playerId: Long) = act { it.startRenewal(playerId) }
    fun negotiate(id: Long, move: AgentMove) = act(navigate = false) { it.negotiate(id, move) }
    fun resolveEvent(eventId: Long, choice: Int) = act { it.resolveEvent(eventId, choice) }
    fun follow(playerId: Long) = act { it.follow(playerId) }
    fun youthTournament() = act { it.youthTournament() }
    fun toggleShortlist(playerId: Long) = act { it.toggleShortlist(playerId); ActionResult("") }
    fun recruit(playerId: Long) = act { it.recruit(playerId) }
    fun poach(playerId: Long, feePct: Int) = act { it.poach(playerId, feePct) }
    fun dinnerWithCoach() = act { it.dinnerWithCoach() }
    fun pressExclusive(playerId: Long) = act { it.pressExclusive(playerId) }
    fun individualTalk(playerId: Long) = act { it.individualTalk(playerId) }
    fun searchSponsor(playerId: Long) = act { it.searchSponsor(playerId) }
    fun useCoachFavor(playerId: Long) = act { it.useCoachFavor(playerId) }
    fun usePressFavor(playerId: Long) = act { it.usePressFavor(playerId) }
    fun useDirectorFavor(clubId: Long) = act { it.useDirectorFavor(clubId) }
    fun setTutor(playerId: Long, on: Boolean) = act { it.setTutor(playerId, on) }
    fun isolate(playerId: Long) = act { it.isolate(playerId) }
    fun cancelSponsor(d: SponsorDeal) = act { it.cancelSponsor(d) }
    fun releaseClient(playerId: Long) = act { r -> r.releaseClient(playerId).also { back() } }
    fun buyUpgrade(u: Economy.Upgrade) = act { it.buyUpgrade(u) }
    fun requestLoan() = act { it.requestLoan() }
    fun tutorialNext() = act { it.tutorialNext(); ActionResult("") }
    fun skipTutorial() = act { it.skipTutorial(); ActionResult("Tutorial cerrado. La hoja de ruta del Despacho te seguirá orientando.") }
    fun trial(playerId: Long, clubId: Long) = act { it.trial(playerId, clubId) }
    fun coachMeeting(playerId: Long) = act { it.coachMeeting(playerId) }
    fun setTitle(t: String) = act { it.setTitle(t); ActionResult("Título: $t") }

    // ---- consultas (suspend, en IO)
    suspend fun <T> query(block: suspend (GameRepository) -> T): T? {
        val r = _repo.value ?: return null
        return withContext(Dispatchers.IO) { block(r) }
    }

    suspend fun player(id: Long): Player? = query { it.player(id) }
    suspend fun suitableClubs(p: Player): List<GameRepository.ClubOption> = query { it.suitableClubs(p) } ?: emptyList()
    suspend fun marketAccess(): MarketAccess? = query { it.marketAccess() }
    suspend fun trialClubs(p: Player): List<Club> = query { it.trialClubs(p) } ?: emptyList()
    suspend fun search(f: ScoutingEngine.SmartFilter, q: String): List<ScoutedPlayer> = query { it.search(f, q) } ?: emptyList()
    suspend fun sponsorsOf(id: Long): List<SponsorDeal> = query { it.sponsorsOf(id) } ?: emptyList()
    suspend fun standings(): Map<League, List<Club>> = query { it.standings() } ?: emptyMap()
    suspend fun ranking(): List<RivalEngine.RankingRow> = query { it.ranking() } ?: emptyList()
    suspend fun vetoed(): List<Club> = query { it.vetoedClubs() } ?: emptyList()
    suspend fun context(s: NegotiationState): NegotiationContext? = query { it.context(s) }

    fun negotiation(id: Long): Flow<NegotiationState?> = _repo.flatMapLatest { it?.negotiation(id) ?: flowOf(null) }

    override fun onCleared() { _repo.value?.close() }
}
