package com.youramon.pantrymon

import android.app.Application
import androidx.core.content.ContextCompat
import com.youramon.pantrymon.ai.AiRouter
import com.youramon.pantrymon.ai.ChefService
import com.youramon.pantrymon.ai.collectRecentDishTitles
import com.youramon.pantrymon.ai.MealPlanAiService
import com.youramon.pantrymon.ai.PantryAiParser
import com.youramon.pantrymon.data.ApiKeyStore
import com.youramon.pantrymon.data.ChefRepository
import com.youramon.pantrymon.data.MealPlanRepository
import com.youramon.pantrymon.data.PantryRepository
import com.youramon.pantrymon.data.RoomChefDataSource
import com.youramon.pantrymon.data.RoomMealPlanDataSource
import com.youramon.pantrymon.data.RoomPantryDataSource
import com.youramon.pantrymon.data.RoomSavedRecipeDataSource
import com.youramon.pantrymon.data.RoomShoppingDataSource
import com.youramon.pantrymon.data.SavedRecipeRepository
import com.youramon.pantrymon.data.SettingsStore
import com.youramon.pantrymon.data.SyncStore
import com.youramon.pantrymon.data.ShoppingRepository
import com.youramon.pantrymon.data.db.PantryDatabase
import com.youramon.pantrymon.integration.HealthConnectManager
import com.youramon.pantrymon.model.PantryItemDraft
import com.youramon.pantrymon.sync.AppSyncConfig
import com.youramon.pantrymon.sync.NsdPeerDiscovery
import com.youramon.pantrymon.sync.PeerServer
import com.youramon.pantrymon.sync.SyncAuth
import com.youramon.pantrymon.sync.SyncClient
import com.youramon.pantrymon.sync.SyncManager
import com.youramon.pantrymon.sync.SyncResponder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import com.youramon.pantrymon.model.ShoppingItemDraft

class AppContainer(app: Application) {
    val appContext = app.applicationContext

    /** App context in the language chosen in the app; needed below Android 13, where only activities follow it. */
    val localizedContext get() = ContextCompat.getContextForLanguage(appContext)

    val database: PantryDatabase by lazy { PantryDatabase.create(app) }
    val settingsStore: SettingsStore by lazy { SettingsStore(app) }
    val apiKeyStore: ApiKeyStore by lazy { ApiKeyStore(app) }
    val healthConnectManager: HealthConnectManager by lazy { HealthConnectManager(app) }

    val syncStore: SyncStore by lazy { SyncStore(database) }
    val syncConfig: AppSyncConfig by lazy { AppSyncConfig(settingsStore, apiKeyStore) }
    val syncManager: SyncManager by lazy {
        val http = OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .build()
        val responder = SyncResponder(
            store = syncStore,
            key = { syncConfig.currentCode()?.let(SyncAuth::deriveKey) },
            deviceId = { runBlocking { syncConfig.deviceId() } }
        )
        SyncManager(
            config = syncConfig,
            transport = SyncClient(http, syncStore, deviceId = runBlocking { settingsStore.deviceId() }),
            host = PeerServer(responder),
            discovery = NsdPeerDiscovery(appContext),
            changes = syncStore.changes,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        )
    }

    val pantryRepository: PantryRepository by lazy {
        PantryRepository(RoomPantryDataSource(database, onLocalChange = syncStore::notifyLocalChange))
    }
    val shoppingRepository: ShoppingRepository by lazy {
        ShoppingRepository(RoomShoppingDataSource(database, onLocalChange = syncStore::notifyLocalChange))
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
            healthConnectManager = healthConnectManager,
            recentDishes = { collectRecentDishTitles(savedRecipeRepository, mealPlanRepository) },
            mealPlanSlots = {
                val monday = java.time.LocalDate.now()
                    .with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
                mealPlanRepository.getWeek(monday) + mealPlanRepository.getWeek(monday.plusWeeks(1))
            }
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

class PantrymonApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
