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

    @Query("SELECT * FROM leagues ORDER BY country, tier") suspend fun leagues(): List<LeagueEntity>
    @Query("SELECT * FROM clubs") suspend fun clubs(): List<ClubEntity>
    @Query("SELECT * FROM clubs WHERE id = :id") suspend fun club(id: Long): ClubEntity?
    @Query("SELECT * FROM clubs WHERE id IN (:ids)") suspend fun clubsByIds(ids: List<Long>): List<ClubEntity>
    @Update suspend fun updateClub(c: ClubEntity)

    @Query("SELECT * FROM players WHERE id = :id") suspend fun player(id: Long): PlayerEntity?
    @Query("SELECT * FROM players WHERE isClient = 1 ORDER BY ca DESC") fun observeClients(): Flow<List<PlayerEntity>>
    @Query("SELECT * FROM players WHERE isClient = 1") suspend fun clients(): List<PlayerEntity>
    @Query("SELECT * FROM players") suspend fun allPlayers(): List<PlayerEntity>
    @Update suspend fun updatePlayer(p: PlayerEntity)
    @Update suspend fun updatePlayers(p: List<PlayerEntity>)

    /** Talentos captables: no clientes, jóvenes o buenos, ordenados por calidad. */
    @Query(
        """SELECT * FROM players WHERE isClient = 0 AND age <= :maxAge AND ca BETWEEN :minCa AND :maxCa
           ORDER BY (CASE WHEN paKnown = 1 THEN pa ELSE ca END) DESC LIMIT :limit"""
    )
    suspend fun prospects(maxAge: Int, minCa: Int, maxCa: Int, limit: Int): List<PlayerEntity>

    @Query("DELETE FROM players") suspend fun clearPlayers()
    @Query("DELETE FROM clubs") suspend fun clearClubs()
    @Query("DELETE FROM leagues") suspend fun clearLeagues()
}

@Dao
interface ContractDao {
    @Insert suspend fun insert(c: ContractEntity): Long
    @Query("SELECT * FROM contracts ORDER BY id DESC LIMIT 50") fun observeRecent(): Flow<List<ContractEntity>>
    @Query("DELETE FROM contracts") suspend fun clear()
}

@Dao
interface EventDao {
    @Insert suspend fun insertAll(e: List<EventEntity>)
    @Query("SELECT * FROM events WHERE resolved = 0 ORDER BY id DESC") fun observePending(): Flow<List<EventEntity>>
    @Query("SELECT * FROM events WHERE id = :id") suspend fun get(id: Long): EventEntity?
    @Update suspend fun update(e: EventEntity)
    @Query("UPDATE events SET resolved = 1, resultText = 'Caducado sin respuesta' WHERE resolved = 0 AND kind IN ('CLUB_INQUIRY','DEADLINE_OFFER')")
    suspend fun expireMarketEvents()
    @Query("SELECT COUNT(*) FROM events WHERE resolved = 0") suspend fun pendingCount(): Int
    @Query("DELETE FROM events") suspend fun clear()
}

@Dao
interface NegotiationDao {
    @Insert suspend fun insert(n: NegotiationEntity): Long
    @Update suspend fun update(n: NegotiationEntity)
    @Query("SELECT * FROM negotiations WHERE id = :id") suspend fun get(id: Long): NegotiationEntity?
    @Query("SELECT * FROM negotiations WHERE id = :id") fun observe(id: Long): Flow<NegotiationEntity?>
    @Query("SELECT * FROM negotiations WHERE status = 'OPEN' ORDER BY updatedAt DESC") fun observeOpen(): Flow<List<NegotiationEntity>>
    @Query("SELECT * FROM negotiations WHERE status = 'OPEN'") suspend fun open(): List<NegotiationEntity>
    @Query("SELECT COUNT(*) FROM negotiations WHERE status = 'OPEN' AND playerId = :playerId AND clubId = :clubId")
    suspend fun openCount(playerId: Long, clubId: Long): Int
    @Query("DELETE FROM negotiations") suspend fun clear()
}

@Dao
interface NewsDao {
    @Insert suspend fun insertAll(n: List<NewsEntity>)
    @Query("SELECT * FROM news ORDER BY id DESC LIMIT 40") fun observeRecent(): Flow<List<NewsEntity>>
    @Query("DELETE FROM news") suspend fun clear()
}
