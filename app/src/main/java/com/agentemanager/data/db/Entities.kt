package com.agentemanager.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Fila única (id = 1): el agente, su agencia y el reloj de la partida. */
@Entity(tableName = "agency")
data class AgencyEntity(
    @PrimaryKey val id: Int = 1,
    val name: String,
    val money: Long,
    val reputation: Int,
    val officeLevel: Int,
    val scouts: Int,
    val lawyers: Int,
    val marketers: Int,
    val medicalTeam: Boolean,
    val vipBox: Boolean,
    val privateJet: Boolean,
    val season: Int,
    val phase: String,
    val dayOrWeek: Int,
    val actionsLeft: Int,
    val hour: Int,
    val morality: Int,
    val favorsCoach: Int,
    val favorsDirector: Int,
    val favorsPress: Int,
    val loan: Long,
    val weeksInRed: Int,
    val seasonIncome: Long,
    val gameOver: Boolean,
    // Perfil del agente
    val agentFirstName: String,
    val agentLastName: String,
    val agentNationality: String,
    val agentAge: Int,
    val agentBackground: String,
    val agentNegotiation: Int,
    val agentScouting: Int,
    val agentMarketing: Int,
    val agentCrisis: Int,
    val agentNetwork: Int,
    val agentTitle: String,
    val seed: Long,
    /** Derechos de imagen cobrados esta temporada (para logros/estadística) */
    val imageRightsSeason: Long = 0,
    /** v0.4: paso del tutorial (0 = sin tutorial) */
    @androidx.room.ColumnInfo(defaultValue = "0") val tutorialStep: Int = 0,
)

@Entity(tableName = "leagues")
data class LeagueEntity(
    @PrimaryKey val id: Long,
    val country: String,
    val name: String,
    val tier: Int,
)

/** Histórico de contratos firmados a través de la agencia. */
@Entity(tableName = "contracts", indices = [Index("playerId")])
data class ContractEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playerId: Long,
    val playerName: String,
    val clubId: Long,
    val kind: String,
    val season: Int,
    val salary: Long,
    val years: Int,
    val signingBonus: Long,
    val performanceBonus: Long,
    val releaseClause: Long,
    val sellOnPct: Int,
    val agentFeePct: Int,
    val hiddenCommission: Long,
    val transferFee: Long,
    val agencyIncome: Long,
)

/** Eventos/dilemas. Las opciones se guardan serializadas en JSON. */
@Entity(tableName = "events", indices = [Index("resolved")])
data class EventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    val playerId: Long?,
    val title: String,
    val body: String,
    val severity: String,
    val choicesJson: String,
    val resolved: Boolean,
    val resultText: String?,
    val season: Int,
    val stamp: String,
    val channel: String,
    val createdAt: Long = System.currentTimeMillis(),
)

/** Negociaciones: estado completo del motor serializado en JSON. */
@Entity(tableName = "negotiations", indices = [Index("status")])
data class NegotiationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playerId: Long,
    val clubId: Long,
    val kind: String,
    val status: String,
    val stateJson: String,
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "news")
data class NewsEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    val tone: String,
    val stamp: String,
    val createdAt: Long = System.currentTimeMillis(),
)

/** Palmarés de la agencia: galas, Balones de Oro, títulos de clientes… */
@Entity(tableName = "trophies")
data class TrophyEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val season: Int,
    val title: String,
    val detail: String,
)
