package com.youramon.pantryramon.data.db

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
