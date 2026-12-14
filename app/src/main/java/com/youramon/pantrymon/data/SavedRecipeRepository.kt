package com.youramon.pantrymon.data

import androidx.room.withTransaction
import com.youramon.pantrymon.data.db.PantryDatabase
import com.youramon.pantrymon.data.db.SavedRecipeDao
import com.youramon.pantrymon.data.db.SavedRecipeEntity
import com.youramon.pantrymon.model.SavedRecipe
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.util.UUID

interface SavedRecipeDataSource {
    val recipes: Flow<List<SavedRecipe>>
    suspend fun getAll(): List<SavedRecipe>
    suspend fun getById(id: UUID): SavedRecipe?
    suspend fun upsert(recipe: SavedRecipe)
    suspend fun deleteById(id: UUID)
    suspend fun replaceAll(recipes: List<SavedRecipe>)
}

class RoomSavedRecipeDataSource(
    private val db: PantryDatabase,
    private val dao: SavedRecipeDao = db.savedRecipeDao()
) : SavedRecipeDataSource {
    private val mutex = Mutex()

    override val recipes: Flow<List<SavedRecipe>> = dao.observeAll().map { list ->
        list.map { it.toModel() }
    }

    override suspend fun getAll(): List<SavedRecipe> =
        dao.getAll().map { it.toModel() }

    override suspend fun getById(id: UUID): SavedRecipe? =
        dao.getById(id.toString())?.toModel()

    override suspend fun upsert(recipe: SavedRecipe) {
        mutex.withLock {
            dao.upsert(SavedRecipeEntity.fromModel(recipe))
        }
    }

    override suspend fun deleteById(id: UUID) {
        mutex.withLock {
            dao.deleteById(id.toString())
        }
    }

    override suspend fun replaceAll(recipes: List<SavedRecipe>) {
        mutex.withLock {
            db.withTransaction {
                dao.clearAll()
                if (recipes.isNotEmpty()) {
                    dao.upsertAll(recipes.map(SavedRecipeEntity::fromModel))
                }
            }
        }
    }
}

class SavedRecipeRepository(
    private val source: SavedRecipeDataSource,
    private val clock: Clock = Clock.systemDefaultZone()
) {
    val recipes: Flow<List<SavedRecipe>> = source.recipes

    suspend fun snapshot(): List<SavedRecipe> = source.getAll()

    suspend fun getById(id: UUID): SavedRecipe? = source.getById(id)

    suspend fun save(recipe: SavedRecipe): SavedRecipe {
        val cleanTitle = recipe.title.trim()
        require(cleanTitle.isNotEmpty()) { "Recipe title cannot be blank" }
        val existing = source.getAll().firstOrNull {
            it.id == recipe.id || it.title.trim().equals(cleanTitle, ignoreCase = true)
        }
        val toSave = recipe.copy(
            id = existing?.id ?: recipe.id,
            title = cleanTitle,
            summary = recipe.summary.trim(),
            instructions = if (recipe.instructions.isNotEmpty()) recipe.instructions else existing?.instructions.orEmpty(),
            createdAtEpochMs = existing?.createdAtEpochMs ?: clock.instant().toEpochMilli(),
            timesCooked = existing?.timesCooked ?: recipe.timesCooked,
            lastCookedAtEpochMs = existing?.lastCookedAtEpochMs ?: recipe.lastCookedAtEpochMs
        )
        source.upsert(toSave)
        return toSave
    }

    suspend fun updateInstructions(id: UUID, instructions: List<String>) {
        if (instructions.isEmpty()) return
        val existing = source.getById(id) ?: return
        source.upsert(existing.copy(instructions = instructions))
    }

    /** Counts a cooked dish if it is in the collection, no matter from which screen it was cooked. */
    suspend fun recordCooked(title: String, id: String? = null) {
        val recipes = source.getAll()
        val recipe = recipes.firstOrNull { it.id.toString() == id }
            ?: recipes.firstOrNull { it.title.trim().equals(title.trim(), ignoreCase = true) }
            ?: return
        source.upsert(
            recipe.copy(timesCooked = recipe.timesCooked + 1, lastCookedAtEpochMs = clock.instant().toEpochMilli())
        )
    }

    suspend fun delete(id: UUID) {
        source.deleteById(id)
    }

    suspend fun restoreAll(recipes: List<SavedRecipe>) {
        source.replaceAll(recipes)
    }
}
