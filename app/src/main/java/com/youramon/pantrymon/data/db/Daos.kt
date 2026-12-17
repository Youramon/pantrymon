package com.youramon.pantrymon.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface PantryDao {
    @Query("SELECT * FROM pantry_items")
    fun observeAll(): Flow<List<PantryItemEntity>>

    @Query("SELECT * FROM pantry_items")
    suspend fun getAll(): List<PantryItemEntity>

    @Upsert
    suspend fun upsert(entity: PantryItemEntity)

    @Upsert
    suspend fun upsertAll(entities: List<PantryItemEntity>)

    @Query("SELECT * FROM pantry_items WHERE id = :id")
    suspend fun getById(id: String): PantryItemEntity?

    @Query("DELETE FROM pantry_items WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM pantry_items")
    suspend fun clearAll()
}

@Dao
interface ShoppingDao {
    @Query("SELECT * FROM shopping_items ORDER BY checked ASC, createdAtEpochMs DESC")
    fun observeAll(): Flow<List<ShoppingItemEntity>>

    @Query("SELECT * FROM shopping_items ORDER BY checked ASC, createdAtEpochMs DESC")
    suspend fun getAll(): List<ShoppingItemEntity>

    @Upsert
    suspend fun upsert(entity: ShoppingItemEntity)

    @Upsert
    suspend fun upsertAll(entities: List<ShoppingItemEntity>)

    @Query("SELECT * FROM shopping_items WHERE id = :id")
    suspend fun getById(id: String): ShoppingItemEntity?

    @Query("DELETE FROM shopping_items WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM shopping_items WHERE checked = 1")
    suspend fun deleteChecked()

    @Query("DELETE FROM shopping_items")
    suspend fun clearAll()
}

@Dao
interface ChefMessageDao {
    @Query("SELECT * FROM chef_messages ORDER BY createdAtEpochMs ASC")
    fun observeAll(): Flow<List<ChefMessageEntity>>

    @Query("SELECT * FROM chef_messages ORDER BY createdAtEpochMs ASC")
    suspend fun getAll(): List<ChefMessageEntity>

    @Upsert
    suspend fun upsert(entity: ChefMessageEntity)

    @Query("DELETE FROM chef_messages")
    suspend fun clearAll()
}

@Dao
interface MealPlanDao {
    @Query("SELECT * FROM meal_plan_slots WHERE dateIso >= :startDateIso AND dateIso <= :endDateIso ORDER BY dateIso ASC")
    fun observeRange(startDateIso: String, endDateIso: String): Flow<List<MealPlanSlotEntity>>

    @Query("SELECT * FROM meal_plan_slots WHERE dateIso >= :startDateIso AND dateIso <= :endDateIso ORDER BY dateIso ASC")
    suspend fun getRange(startDateIso: String, endDateIso: String): List<MealPlanSlotEntity>

    @Query("SELECT * FROM meal_plan_slots")
    suspend fun getAll(): List<MealPlanSlotEntity>

    @Query("SELECT * FROM meal_plan_slots WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): MealPlanSlotEntity?

    @Upsert
    suspend fun upsert(entity: MealPlanSlotEntity)

    @Upsert
    suspend fun upsertAll(entities: List<MealPlanSlotEntity>)

    @Query("DELETE FROM meal_plan_slots WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM meal_plan_slots WHERE dateIso >= :startDateIso AND dateIso <= :endDateIso")
    suspend fun deleteRange(startDateIso: String, endDateIso: String)

    @Query("DELETE FROM meal_plan_slots")
    suspend fun clearAll()
}

@Dao
interface SavedRecipeDao {
    @Query("SELECT * FROM saved_recipes ORDER BY createdAtEpochMs DESC")
    fun observeAll(): Flow<List<SavedRecipeEntity>>

    @Query("SELECT * FROM saved_recipes ORDER BY createdAtEpochMs DESC")
    suspend fun getAll(): List<SavedRecipeEntity>

    @Query("SELECT * FROM saved_recipes WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): SavedRecipeEntity?

    @Upsert
    suspend fun upsert(entity: SavedRecipeEntity)

    @Upsert
    suspend fun upsertAll(entities: List<SavedRecipeEntity>)

    @Query("DELETE FROM saved_recipes WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM saved_recipes")
    suspend fun clearAll()
}



@Dao
interface SyncDao {
    @Query("SELECT * FROM sync_tombstones")
    suspend fun getAll(): List<SyncTombstoneEntity>

    @Upsert
    suspend fun upsert(entity: SyncTombstoneEntity)

    @Query("DELETE FROM sync_tombstones WHERE dataset = :dataset AND id = :id")
    suspend fun delete(dataset: String, id: String)

    @Query("DELETE FROM sync_tombstones WHERE deletedAtEpochMs < :cutoffMs")
    suspend fun deleteOlderThan(cutoffMs: Long)
}
