package com.agentemanager.data.save

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.agentemanager.data.db.AppDatabase
import org.json.JSONObject
import java.io.File

/** Tarjeta informativa de una ranura. */
data class SlotInfo(
    val slot: Int,
    val agentName: String,
    val agencyName: String,
    val season: Int,
    val dateLabel: String,
    val money: Long,
    val clients: Int,
    val reputation: Int,
    val savedAt: Long,
    val hasEmergency: Boolean,
)

/**
 * Gestor de 5 ranuras independientes (slot_1.db … slot_5.db) + 1 autoguardado de emergencia por ranura
 * (slot_N_prev.db: copia del turno anterior). Los metadatos de cada tarjeta se guardan en SharedPreferences
 * para pintar el menú sin abrir 5 bases de datos.
 *
 * Exportación: un .json con cabecera legible (metadatos) y la base de datos SQLite completa en Base64.
 * Así el backup sobrevive a actualizaciones del APK y se puede guardar en Descargas.
 */
class SlotManager(private val context: Context) {
    companion object {
        const val SLOTS = 5
        const val FORMAT = "agente-manager-save"
        const val FORMAT_VERSION = 1
    }

    private val prefs = context.getSharedPreferences("slots", Context.MODE_PRIVATE)

    private fun dbFile(slot: Int): File = context.getDatabasePath(AppDatabase.fileName(slot))
    private fun prevFile(slot: Int): File = context.getDatabasePath("slot_${slot}_prev.db")

    fun exists(slot: Int) = dbFile(slot).exists() && prefs.contains("meta_$slot")

    fun info(slot: Int): SlotInfo? {
        val raw = prefs.getString("meta_$slot", null) ?: return null
        if (!dbFile(slot).exists()) return null
        val o = JSONObject(raw)
        return SlotInfo(
            slot = slot, agentName = o.optString("agent"), agencyName = o.optString("agency"), season = o.optInt("season", 1),
            dateLabel = o.optString("date"), money = o.optLong("money"), clients = o.optInt("clients"),
            reputation = o.optInt("reputation"), savedAt = o.optLong("savedAt"), hasEmergency = prevFile(slot).exists(),
        )
    }

    fun all(): List<Pair<Int, SlotInfo?>> = (1..SLOTS).map { it to info(it) }

    fun writeMeta(slot: Int, agent: String, agency: String, season: Int, date: String, money: Long, clients: Int, reputation: Int) {
        val o = JSONObject().put("agent", agent).put("agency", agency).put("season", season).put("date", date)
            .put("money", money).put("clients", clients).put("reputation", reputation).put("savedAt", System.currentTimeMillis())
        prefs.edit().putString("meta_$slot", o.toString()).apply()
    }

    /** Copia del turno anterior (llamar con la base de datos en reposo, antes de avanzar). */
    fun emergencyBackup(slot: Int) {
        val src = dbFile(slot)
        if (src.exists()) src.copyTo(prevFile(slot), overwrite = true)
        prefs.getString("meta_$slot", null)?.let { prefs.edit().putString("prev_meta_$slot", it).apply() }
    }

    /** Restaura el autoguardado de emergencia. La base de datos de la ranura debe estar cerrada. */
    fun restoreEmergency(slot: Int): Boolean {
        val prev = prevFile(slot)
        if (!prev.exists()) return false
        prev.copyTo(dbFile(slot), overwrite = true)
        deleteSidecars(slot)
        prefs.getString("prev_meta_$slot", null)?.let { prefs.edit().putString("meta_$slot", it).apply() }
        return true
    }

    fun delete(slot: Int) {
        context.deleteDatabase(AppDatabase.fileName(slot))
        prevFile(slot).delete()
        prefs.edit().remove("meta_$slot").remove("prev_meta_$slot").apply()
    }

    /** Duplica una ranura en otra (para bifurcar una decisión crítica). Ambas bases de datos deben estar cerradas. */
    fun duplicate(from: Int, to: Int) {
        require(from != to)
        delete(to)
        dbFile(from).copyTo(dbFile(to), overwrite = true)
        prefs.getString("meta_$from", null)?.let { prefs.edit().putString("meta_$to", it).apply() }
    }

    private fun deleteSidecars(slot: Int) {
        File(dbFile(slot).path + "-journal").delete()
        File(dbFile(slot).path + "-wal").delete()
        File(dbFile(slot).path + "-shm").delete()
    }

    /** Exporta la ranura a un .json en la Uri elegida por el usuario (p. ej. Descargas). */
    fun export(slot: Int, target: Uri) {
        val bytes = dbFile(slot).readBytes()
        val meta = prefs.getString("meta_$slot", "{}")
        val json = JSONObject()
            .put("format", FORMAT).put("version", FORMAT_VERSION).put("exportedAt", System.currentTimeMillis())
            .put("meta", JSONObject(meta ?: "{}"))
            .put("database", Base64.encodeToString(bytes, Base64.NO_WRAP))
        context.contentResolver.openOutputStream(target, "wt")?.use { it.write(json.toString().toByteArray()) }
            ?: error("No se pudo escribir el archivo")
    }

    /** Importa un backup .json en una ranura (sobrescribe). La base de datos de esa ranura debe estar cerrada. */
    fun import(slot: Int, source: Uri) {
        val text = context.contentResolver.openInputStream(source)?.use { it.readBytes().decodeToString() }
            ?: error("No se pudo leer el archivo")
        val json = JSONObject(text)
        require(json.optString("format") == FORMAT) { "El archivo no es una partida de Agente Manager" }
        val bytes = Base64.decode(json.getString("database"), Base64.NO_WRAP)
        require(bytes.size > 100 && String(bytes, 0, 15) == "SQLite format 3") { "Copia de seguridad dañada" }
        delete(slot)
        dbFile(slot).parentFile?.mkdirs()
        dbFile(slot).writeBytes(bytes)
        val meta = json.optJSONObject("meta") ?: JSONObject()
        meta.put("savedAt", System.currentTimeMillis())
        prefs.edit().putString("meta_$slot", meta.toString()).apply()
    }
}
