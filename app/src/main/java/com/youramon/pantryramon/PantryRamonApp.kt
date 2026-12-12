package com.youramon.pantryramon

import android.app.Application
import com.youramon.pantryramon.ai.AiRouter
import com.youramon.pantryramon.ai.ChefService
import com.youramon.pantryramon.ai.MealPlanAiService
import com.youramon.pantryramon.ai.PantryAiParser
import com.youramon.pantryramon.data.ApiKeyStore
import com.youramon.pantryramon.data.ChefRepository
import com.youramon.pantryramon.data.MealPlanRepository
import com.youramon.pantryramon.data.PantryRepository
import com.youramon.pantryramon.data.RoomChefDataSource
import com.youramon.pantryramon.data.RoomMealPlanDataSource
import com.youramon.pantryramon.data.RoomPantryDataSource
import com.youramon.pantryramon.data.RoomSavedRecipeDataSource
import com.youramon.pantryramon.data.RoomShoppingDataSource
import com.youramon.pantryramon.data.SavedRecipeRepository
import com.youramon.pantryramon.data.SettingsStore
import com.youramon.pantryramon.data.ShoppingRepository
import com.youramon.pantryramon.data.db.PantryDatabase
import com.youramon.pantryramon.integration.HealthConnectManager
import com.youramon.pantryramon.model.PantryItemDraft
import com.youramon.pantryramon.model.ShoppingItemDraft

class AppContainer(app: Application) {
    val appContext = app.applicationContext
    val database: PantryDatabase by lazy { PantryDatabase.create(app) }
    val settingsStore: SettingsStore by lazy { SettingsStore(app) }
    val apiKeyStore: ApiKeyStore by lazy { ApiKeyStore(app) }
    val healthConnectManager: HealthConnectManager by lazy { HealthConnectManager(app) }

    val pantryRepository: PantryRepository by lazy {
        PantryRepository(RoomPantryDataSource(database))
    }
    val shoppingRepository: ShoppingRepository by lazy {
        ShoppingRepository(RoomShoppingDataSource(database))
    }
    val chefRepository: ChefRepository by lazy {
        ChefRepository(RoomChefDataSource(database))
    }
    val mealPlanRepository: MealPlanRepository by lazy {
        MealPlanRepository(RoomMealPlanDataSource(database))
    }
    val savedRecipeRepository: SavedRecipeRepository by lazy {
        SavedRecipeRepository(RoomSavedRecipeDataSource(database))
    }

    val aiRouter: AiRouter by lazy {
        AiRouter(settingsStore = settingsStore, apiKeyStore = apiKeyStore)
    }

    val chefService: ChefService by lazy {
        ChefService(
            aiRouter = aiRouter,
            pantryRepository = pantryRepository,
            shoppingRepository = shoppingRepository,
            chefRepository = chefRepository,
            settingsStore = settingsStore,
            healthConnectManager = healthConnectManager
        )
    }

    val mealPlanAiService: MealPlanAiService by lazy {
        MealPlanAiService(
            aiRouter = aiRouter,
            mealPlanRepository = mealPlanRepository,
            savedRecipeRepository = savedRecipeRepository,
            pantryRepository = pantryRepository,
            settingsStore = settingsStore,
            healthConnectManager = healthConnectManager
        )
    }

    suspend fun parsePantryText(text: String): List<PantryItemDraft> {
        val raw = aiRouter.completeText(
            systemPrompt = null,
            userPrompt = PantryAiParser.pantryTextPrompt(text),
            jsonOutput = true
        )
        return PantryAiParser.parsePantryItems(raw)
    }

    suspend fun parsePantryImages(images: List<ByteArray>, note: String? = null): List<PantryItemDraft> {
        val raw = aiRouter.completeWithImages(
            systemPrompt = null,
            userPrompt = PantryAiParser.pantryImagePrompt(note),
            images = images,
            jsonOutput = true
        )
        return PantryAiParser.parsePantryItems(raw)
    }

    suspend fun parseShoppingText(text: String): List<ShoppingItemDraft> {
        val raw = aiRouter.completeText(
            systemPrompt = null,
            userPrompt = PantryAiParser.shoppingTextPrompt(text),
            jsonOutput = true
        )
        return PantryAiParser.parseShoppingItems(raw)
    }
}

class PantryRamonApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
