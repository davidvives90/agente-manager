package com.agentemanager.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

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
    version = 4,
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

        /** v0.3: cesiones, precontratos e historial de carrera. Conserva las partidas (y los backups importados) de v0.2. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE players ADD COLUMN loanParentClubId INTEGER")
                db.execSQL("ALTER TABLE players ADD COLUMN loanBuyOption INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE players ADD COLUMN preContractClubId INTEGER")
                db.execSQL("ALTER TABLE players ADD COLUMN preContractSalary INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE players ADD COLUMN preContractYears INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE players ADD COLUMN careerLog TEXT NOT NULL DEFAULT ''")
            }
        }

        /** v0.4: tutorial y pruebas con clubes para promesas. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE agency ADD COLUMN tutorialStep INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE players ADD COLUMN trialClubId INTEGER")
            }
        }

        fun open(context: Context, slot: Int): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, fileName(slot))
                .setJournalMode(JournalMode.TRUNCATE)
                .addMigrations(MIGRATION_2_3, MIGRATION_3_4)
                .fallbackToDestructiveMigration()
                .build()
    }
}
