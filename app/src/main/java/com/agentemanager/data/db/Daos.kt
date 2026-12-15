package com.agentemanager.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface AgencyDao {
    @Query("SELECT * FROM agency WHERE id = 1") fun observe(): Flow<AgencyEntity?>
    @Query("SELECT * FROM agency WHERE id = 1") suspend fun get(): AgencyEntity?
    @Upsert suspend fun upsert(a: AgencyEntity)
}

@Dao
interface WorldDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertLeagues(l: List<LeagueEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertClubs(c: List<ClubEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertPlayers(p: List<PlayerEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertPlayer(p: PlayerEntity)

    @Query("SELECT * FROM leagues ORDER BY country, tier") suspend fun leagues(): List<LeagueEntity>
    @Query("SELECT * FROM clubs") suspend fun clubs(): List<ClubEntity>
    @Update suspend fun updateClub(c: ClubEntity)
    @Update suspend fun updateClubs(c: List<ClubEntity>)

    @Query("SELECT * FROM players WHERE id = :id") suspend fun player(id: Long): PlayerEntity?
    @Query("SELECT * FROM players WHERE isClient = 1 AND retired = 0 ORDER BY ca DESC") fun observeClients(): Flow<List<PlayerEntity>>
    @Query("SELECT * FROM players WHERE isClient = 1 AND retired = 0") suspend fun clients(): List<PlayerEntity>
    @Query("SELECT * FROM players WHERE retired = 0") suspend fun allPlayers(): List<PlayerEntity>
    @Query("SELECT * FROM players WHERE retired = 0 AND clubId = :clubId") suspend fun squad(clubId: Long): List<PlayerEntity>
    @Query("SELECT MAX(id) FROM players") suspend fun maxPlayerId(): Long?
    @Update suspend fun updatePlayer(p: PlayerEntity)
    @Update suspend fun updatePlayers(p: List<PlayerEntity>)

    @Query(
        """SELECT * FROM players WHERE isClient = 0 AND retired = 0 AND age <= :maxAge AND ca BETWEEN :minCa AND :maxCa
           ORDER BY (pa - ca) DESC LIMIT :limit"""
    )
    suspend fun prospects(maxAge: Int, minCa: Int, maxCa: Int, limit: Int): List<PlayerEntity>

    @Query("SELECT * FROM players WHERE isClient = 0 AND retired = 0 AND clubId IN (SELECT id FROM clubs WHERE tier = 4) AND age <= 19")
    suspend fun regionalYouth(): List<PlayerEntity>

    @Query("SELECT * FROM players WHERE isClient = 0 AND retired = 0 AND shortlisted = 1")
    suspend fun shortlist(): List<PlayerEntity>

    @Query("SELECT * FROM players WHERE rivalAgencyId IS NOT NULL AND retired = 0") suspend fun rivalClients(): List<PlayerEntity>
}

@Dao
interface CommercialDao {
    @Insert suspend fun insert(s: SponsorEntity): Long
    @Update suspend fun update(s: SponsorEntity)
    @Update suspend fun updateAll(s: List<SponsorEntity>)
    @Query("SELECT * FROM sponsors WHERE active = 1") suspend fun active(): List<SponsorEntity>
    @Query("SELECT * FROM sponsors WHERE active = 1") fun observeActive(): Flow<List<SponsorEntity>>
    @Query("SELECT * FROM sponsors WHERE playerId = :playerId AND active = 1") suspend fun forPlayer(playerId: Long): List<SponsorEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertRivals(r: List<RivalEntity>)
    @Query("SELECT * FROM rivals ORDER BY id") suspend fun rivals(): List<RivalEntity>
    @Query("SELECT * FROM rivals ORDER BY id") fun observeRivals(): Flow<List<RivalEntity>>
    @Update suspend fun updateRivals(r: List<RivalEntity>)
}

@Dao
interface ContractDao {
    @Insert suspend fun insert(c: ContractEntity): Long
    @Query("SELECT * FROM contracts ORDER BY id DESC LIMIT 60") fun observeRecent(): Flow<List<ContractEntity>>
    @Insert suspend fun insertTrophy(t: TrophyEntity)
    @Query("SELECT * FROM trophies ORDER BY id DESC") fun observeTrophies(): Flow<List<TrophyEntity>>
}

@Dao
interface EventDao {
    @Insert suspend fun insertAll(e: List<EventEntity>)
    @Query("SELECT * FROM events WHERE resolved = 0 ORDER BY id DESC") fun observePending(): Flow<List<EventEntity>>
    @Query("SELECT * FROM events WHERE id = :id") suspend fun get(id: Long): EventEntity?
    @Update suspend fun update(e: EventEntity)
    @Query("UPDATE events SET resolved = 1, resultText = 'Caducado sin respuesta' WHERE resolved = 0 AND kind IN ('CLUB_INQUIRY','DEADLINE_OFFER','CLAUSE_TRIGGERED')")
    suspend fun expireMarketEvents()
    @Query("UPDATE events SET resolved = 1, resultText = 'Caducado sin respuesta' WHERE resolved = 0 AND createdAt < :before")
    suspend fun expireOlderThan(before: Long)
}

@Dao
interface NegotiationDao {
    @Insert suspend fun insert(n: NegotiationEntity): Long
    @Update suspend fun update(n: NegotiationEntity)
    @Query("SELECT * FROM negotiations WHERE id = :id") suspend fun get(id: Long): NegotiationEntity?
    @Query("SELECT * FROM negotiations WHERE id = :id") fun observe(id: Long): Flow<NegotiationEntity?>
    @Query("SELECT * FROM negotiations WHERE status IN ('OPEN','PLAYER_DECISION') ORDER BY updatedAt DESC") fun observeOpen(): Flow<List<NegotiationEntity>>
    @Query("SELECT * FROM negotiations WHERE status NOT IN ('OPEN','PLAYER_DECISION') ORDER BY updatedAt DESC LIMIT 20") fun observeClosed(): Flow<List<NegotiationEntity>>
    @Query("SELECT * FROM negotiations WHERE status IN ('OPEN','PLAYER_DECISION')") suspend fun open(): List<NegotiationEntity>
    @Query("SELECT COUNT(*) FROM negotiations WHERE status IN ('OPEN','PLAYER_DECISION') AND playerId = :playerId AND clubId = :clubId")
    suspend fun openCount(playerId: Long, clubId: Long): Int
}

@Dao
interface NewsDao {
    @Insert suspend fun insertAll(n: List<NewsEntity>)
    @Query("SELECT * FROM news ORDER BY id DESC LIMIT 60") fun observeRecent(): Flow<List<NewsEntity>>
}
