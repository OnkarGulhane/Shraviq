package com.callos.android.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [PendingCallEventEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class CallosDatabase : RoomDatabase() {
    abstract fun pendingCallEventDao(): PendingCallEventDao

    companion object {
        @Volatile
        private var instance: CallosDatabase? = null

        fun getInstance(context: Context): CallosDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    CallosDatabase::class.java,
                    "callos_companion.db",
                ).build().also { instance = it }
            }
        }
    }
}
