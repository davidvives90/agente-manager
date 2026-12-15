package com.agentemanager.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * Una base de datos SQLite independiente por ranura de guardado (slot_1.db … slot_5.db).
 * Modo de diario TRUNCATE: un único fichero coherente tras cada transacción, que se puede copiar para
 * duplicar ranuras, hacer el autoguardado de emergencia o exportar.
 */
@Database(
    entities = [
        AgencyEntity::class, LeagueEntity::class, ClubEntity::class, PlayerEntity::class, SponsorEntity::class,
        RivalEntity::class, ContractEntity::class, EventEntity::class, NegotiationEntity::class, NewsEntity::class,
        TrophyEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun agencyDao(): AgencyDao
    abstract fun worldDao(): WorldDao
    abstract fun commercialDao(): CommercialDao
    abstract fun contractDao(): ContractDao
    abstract fun eventDao(): EventDao
    abstract fun negotiationDao(): NegotiationDao
    abstract fun newsDao(): NewsDao

    companion object {
        fun fileName(slot: Int) = "slot_$slot.db"

        fun open(context: Context, slot: Int): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, fileName(slot))
                .setJournalMode(JournalMode.TRUNCATE)
                .fallbackToDestructiveMigration()
                .build()
    }
}
