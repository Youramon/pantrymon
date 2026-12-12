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

class AppContainer(app: Application) {
    val appContext = app.applicationContext
    val database: PantryDatabase by lazy { PantryDatabase.create(app) }
    val settingsStore: SettingsStore by lazy { SettingsStore(app) }
    val apiKeyStore: ApiKeyStore by lazy { ApiKeyStore(app) }
    val pantryRepository: PantryRepository by lazy {
        PantryRepository(RoomPantryDataSource(database))
    }
    val shoppingRepository: ShoppingRepository by lazy {
        ShoppingRepository(RoomShoppingDataSource(database))
    }
    val chefRepository: ChefRepository by lazy {
        ChefRepository(RoomChefDataSource(database))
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
