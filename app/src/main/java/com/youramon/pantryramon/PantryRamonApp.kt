package com.youramon.pantryramon

import android.app.Application
import com.youramon.pantryramon.data.ApiKeyStore
import com.youramon.pantryramon.data.ChefRepository
import com.youramon.pantryramon.data.PantryRepository
import com.youramon.pantryramon.data.RoomChefDataSource
import com.youramon.pantryramon.data.RoomPantryDataSource
import com.youramon.pantryramon.data.RoomShoppingDataSource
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

    /** Wired to full BYOK AI parsers in Milestone 3. */
    suspend fun parsePantryText(text: String): List<PantryItemDraft> {
        checkNotNull(apiKeyStore.apiKey(settingsStore.currentAiSettings().provider)) {
            appContext.getString(R.string.ai_missing_key_message)
        }
        error(appContext.getString(R.string.ai_parser_pending_m3))
    }

    /** Wired to full BYOK AI vision parsers in Milestone 3. */
    suspend fun parsePantryImages(images: List<ByteArray>, note: String? = null): List<PantryItemDraft> {
        checkNotNull(apiKeyStore.apiKey(settingsStore.currentAiSettings().provider)) {
            appContext.getString(R.string.ai_missing_key_message)
        }
        error(appContext.getString(R.string.ai_parser_pending_m3))
    }

    /** Wired to full BYOK AI parsers in Milestone 3. */
    suspend fun parseShoppingText(text: String): List<ShoppingItemDraft> {
        checkNotNull(apiKeyStore.apiKey(settingsStore.currentAiSettings().provider)) {
            appContext.getString(R.string.ai_missing_key_message)
        }
        error(appContext.getString(R.string.ai_parser_pending_m3))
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
