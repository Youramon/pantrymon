package com.youramon.pantrymon.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        PantryItemEntity::class,
        ShoppingItemEntity::class,
        ChefMessageEntity::class,
        MealPlanSlotEntity::class,
        SavedRecipeEntity::class,
        SyncTombstoneEntity::class
    ],
    version = 5,
    exportSchema = true
)
abstract class PantryDatabase : RoomDatabase() {
    abstract fun pantryDao(): PantryDao
    abstract fun shoppingDao(): ShoppingDao
    abstract fun chefMessageDao(): ChefMessageDao
    abstract fun mealPlanDao(): MealPlanDao
    abstract fun savedRecipeDao(): SavedRecipeDao
    abstract fun syncDao(): SyncDao

    companion object {
        private const val DB_NAME = "pantrymon.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `meal_plan_slots` (
                        `id` TEXT NOT NULL,
                        `dateIso` TEXT NOT NULL,
                        `slotType` TEXT NOT NULL,
                        `mode` TEXT NOT NULL,
                        `servings` REAL NOT NULL,
                        `userPrompt` TEXT,
                        `leftoverSourceSlotId` TEXT,
                        `mealJson` TEXT,
                        `cooked` INTEGER NOT NULL,
                        `deductedFromPantry` INTEGER NOT NULL,
                        `sentToFudAi` INTEGER NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_meal_plan_slots_dateIso` ON `meal_plan_slots` (`dateIso`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `saved_recipes` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `summary` TEXT NOT NULL,
                        `preferredSlotType` TEXT NOT NULL,
                        `prepTimeMinutes` INTEGER,
                        `calories` INTEGER NOT NULL,
                        `protein` REAL NOT NULL,
                        `carbs` REAL NOT NULL,
                        `fat` REAL NOT NULL,
                        `fiber` REAL,
                        `ingredientsJson` TEXT NOT NULL,
                        `instructionsJson` TEXT NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_saved_recipes_title` ON `saved_recipes` (`title`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_saved_recipes_createdAtEpochMs` ON `saved_recipes` (`createdAtEpochMs`)"
                )
            }
        }

        /** Recipe collection: default servings and cooking history. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `saved_recipes` ADD COLUMN `servings` REAL NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `saved_recipes` ADD COLUMN `timesCooked` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `saved_recipes` ADD COLUMN `lastCookedAtEpochMs` INTEGER")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sync_tombstones` (
                        `dataset` TEXT NOT NULL,
                        `id` TEXT NOT NULL,
                        `deletedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`dataset`, `id`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `chef_messages` ADD COLUMN `attachedContextJson` TEXT")
            }
        }

        fun create(context: Context): PantryDatabase = Room.databaseBuilder(
            context.applicationContext,
            PantryDatabase::class.java,
            DB_NAME
        )
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
            .build()
    }
}
