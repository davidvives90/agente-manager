package com.agentemanager.data.save

import android.content.Context
import com.agentemanager.core.engine.Achievement
import com.agentemanager.core.engine.Achievements
import com.agentemanager.core.engine.Signal
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

/**
 * Logros globales de la aplicación: se guardan aparte de las ranuras (SharedPreferences "achievements"),
 * así que se comparten entre todas las partidas y sobreviven a borrar una ranura.
 */
class AchievementStore(context: Context) {
    private val prefs = context.getSharedPreferences("achievements", Context.MODE_PRIVATE)

    private val _unlocked = MutableStateFlow(loadUnlocked())
    /** id → fecha de desbloqueo (ms) */
    val unlocked: StateFlow<Map<String, Long>> = _unlocked

    private val _toasts = MutableSharedFlow<Achievement>(extraBufferCapacity = 16)
    val toasts: SharedFlow<Achievement> = _toasts

    private fun loadUnlocked(): Map<String, Long> {
        val o = JSONObject(prefs.getString("unlocked", "{}") ?: "{}")
        return o.keys().asSequence().associateWith { o.getLong(it) }
    }

    private fun loadCounters(): Map<String, Int> {
        val o = JSONObject(prefs.getString("counters", "{}") ?: "{}")
        return o.keys().asSequence().associateWith { o.getInt(it) }
    }

    @Synchronized
    fun signal(s: Signal) {
        val (newOnes, counters) = Achievements.evaluate(s, Achievements.Progress(_unlocked.value.keys, loadCounters()))
        val now = System.currentTimeMillis()
        val map = _unlocked.value.toMutableMap()
        newOnes.forEach { map[it.id] = now }
        prefs.edit()
            .putString("unlocked", JSONObject(map as Map<*, *>).toString())
            .putString("counters", JSONObject(counters as Map<*, *>).toString())
            .apply()
        _unlocked.value = map
        newOnes.forEach { _toasts.tryEmit(it) }
    }

    fun titles(): List<String> = listOf("Novato") + _unlocked.value.keys.mapNotNull { Achievements.byId[it]?.rewardTitle }

    fun legacy(): Pair<Long, Int> = Achievements.legacyBonus(_unlocked.value.size)
}
