package com.imkks.pidangal.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * Pi Dangal Room database, schema v1.
 *
 * No destructive-migration fallback: user progress (rating, streak, ledger)
 * must never be silently wiped by an upgrade. Future schema changes ship
 * explicit migrations. `exportSchema = false` for v1; turn it on (with a
 * schema directory) when the first migration is written.
 */
@Database(
    entities = [
        Profile::class,
        RatingState::class,
        GameSession::class,
        AnswerRow::class,
        StreakDay::class,
        QuestProgress::class,
        PiesLedger::class,
        XpLedger::class,
        Badge::class,
        PersonalBest::class,
        SeedhiProgress::class,
        ShieldState::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class PiDatabase : RoomDatabase() {

    abstract fun profileDao(): ProfileDao
    abstract fun ratingDao(): RatingDao
    abstract fun sessionDao(): SessionDao
    abstract fun answerDao(): AnswerDao
    abstract fun streakDao(): StreakDao
    abstract fun questDao(): QuestDao
    abstract fun ledgerDao(): LedgerDao
    abstract fun badgeDao(): BadgeDao
    abstract fun personalBestDao(): PersonalBestDao
    abstract fun seedhiDao(): SeedhiDao
    abstract fun shieldDao(): ShieldDao

    companion object {
        private const val DB_NAME = "pidangal.db"

        /** Production database. Coordinator's AppContainer owns the single instance. */
        fun create(context: Context): PiDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                PiDatabase::class.java,
                DB_NAME,
            ).build()

        /** In-memory database for tests only. */
        fun createInMemory(context: Context): PiDatabase =
            Room.inMemoryDatabaseBuilder(
                context.applicationContext,
                PiDatabase::class.java,
            ).allowMainThreadQueries().build()
    }
}
