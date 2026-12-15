package com.agentemanager.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Fila única (id = 1): el agente y su agencia. */
@Entity(tableName = "agency")
data class AgencyEntity(
    @PrimaryKey val id: Int = 1,
    val agentName: String,
    val name: String,
    val money: Long,
    val reputation: Int,
    val officeLevel: Int,
    val scouts: Int,
    val lawyers: Int,
    val marketers: Int,
    val season: Int,
    val phase: String,
    val dayOrWeek: Int,
    val actionAvailable: Boolean,
    val seed: Long,
)

@Entity(tableName = "leagues")
data class LeagueEntity(
    @PrimaryKey val id: Long,
    val country: String,
    val name: String,
    val tier: Int,
)

@Entity(tableName = "clubs", indices = [Index("leagueId"), Index("tier")])
data class ClubEntity(
    @PrimaryKey val id: Long,
    val name: String,
    val leagueId: Long,
    val tier: Int,
    val country: String,
    val prestige: Int,
    val transferBudget: Long,
    val wageBudget: Long,
    val agentRelation: Int,
    val squadQuality: Int,
)

@Entity(tableName = "players", indices = [Index("clubId"), Index("isClient"), Index("ca")])
data class PlayerEntity(
    @PrimaryKey val id: Long,
    val firstName: String,
    val lastName: String,
    val age: Int,
    val country: String,
    val position: String,
    val ca: Int,
    val pa: Int,
    val paKnown: Boolean,
    val form: Int,
    val morale: Int,
    val ambition: Int,
    val loyalty: Int,
    val professionalism: Int,
    val temperament: Int,
    val marketability: Int,
    val clubId: Long?,
    val salary: Long,
    val contractYearsLeft: Int,
    val releaseClause: Long,
    val isClient: Boolean,
    val agentFeePct: Int,
    val seasonMinutes: Int,
    val injuredWeeks: Int,
    val mediaExposure: Int,
    val coachRelation: Int,
)

/** Histórico de contratos firmados a través de la agencia. */
@Entity(tableName = "contracts", indices = [Index("playerId")])
data class ContractEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playerId: Long,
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
