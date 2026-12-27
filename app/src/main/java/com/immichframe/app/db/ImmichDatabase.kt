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
                .fallbackToDestructiveMigration(true)
                .build()
                .also { instance = it }
        }
    }
}
