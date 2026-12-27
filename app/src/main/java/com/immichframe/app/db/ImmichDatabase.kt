package com.immichframe.app.db

import android.content.Context
import androidx.room3.Database
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.AndroidSQLiteDriver

@Database(
    entities = [AlbumEntity::class],
    version = 3,
    exportSchema = false,
)
abstract class ImmichDatabase : RoomDatabase() {
    abstract fun immichDao(): ImmichDao

    companion object {
        @Volatile private var instance: ImmichDatabase? = null

        fun get(context: Context): ImmichDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                ImmichDatabase::class.java,
                "immich.db",
            )
                .setDriver(AndroidSQLiteDriver())
                // One connection is plenty for a small album list. In WAL mode Room 3.0.3 and
                // the Android driver lose two connections on every app start (Android 6).
                .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
                .fallbackToDestructiveMigration(true)
                .build()
                .also { instance = it }
        }
    }
}
