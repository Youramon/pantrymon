package com.youramon.pantryramon.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        PantryItemEntity::class,
        ShoppingItemEntity::class,
        ChefMessageEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class PantryDatabase : RoomDatabase() {
    abstract fun pantryDao(): PantryDao
    abstract fun shoppingDao(): ShoppingDao
    abstract fun chefMessageDao(): ChefMessageDao

    companion object {
        private const val DB_NAME = "pantryramon.db"

        fun create(context: Context): PantryDatabase = Room.databaseBuilder(
            context.applicationContext,
            PantryDatabase::class.java,
            DB_NAME
        ).build()
    }
}
