package com.agentemanager.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        AgencyEntity::class, LeagueEntity::class, ClubEntity::class, PlayerEntity::class,
        ContractEntity::class, EventEntity::class, NegotiationEntity::class, NewsEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun agencyDao(): AgencyDao
    abstract fun worldDao(): WorldDao
    abstract fun contractDao(): ContractDao
    abstract fun eventDao(): EventDao
    abstract fun negotiationDao(): NegotiationDao
    abstract fun newsDao(): NewsDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "agente_manager.db")
                .fallbackToDestructiveMigration()
                .build().also { instance = it }
        }
    }
}
