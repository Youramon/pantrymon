package com.youramon.pantrymon.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import com.youramon.pantrymon.model.AiProvider
import com.youramon.pantrymon.model.AiSettings
import com.youramon.pantrymon.model.ChefPreferenceProposal
import com.youramon.pantrymon.model.CookingPreferences
import com.youramon.pantrymon.model.KitchenEquipment
import com.youramon.pantrymon.model.NutritionProfile
import com.youramon.pantrymon.model.ThemeColor
import com.youramon.pantrymon.model.ThemeMode
import com.youramon.pantrymon.model.WeeklyPlanTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class SettingsStore(context: Context) {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    private val ds: DataStore<Preferences> = DataStoreHolder.get(context.applicationContext)

    val nutritionProfile: Flow<NutritionProfile> = ds.data
        .map { prefs ->
            prefs[Keys.NUTRITION_PROFILE]?.let { raw ->
                runCatching { json.decodeFromString<NutritionProfile>(raw) }.getOrNull()
            } ?: NutritionProfile()
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)

    val cookingPreferences: Flow<CookingPreferences> = ds.data
        .map { prefs ->
            prefs[Keys.COOKING_PREFERENCES]?.let { raw ->
                runCatching { json.decodeFromString<CookingPreferences>(raw) }.getOrNull()
            }?.sanitized() ?: CookingPreferences()
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)

    val aiSettings: Flow<AiSettings> = ds.data
        .map { prefs ->
            prefs[Keys.AI_SETTINGS]?.let { raw ->
                runCatching { json.decodeFromString<AiSettings>(raw) }.getOrNull()
            } ?: AiSettings()
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)

    val themeMode: Flow<ThemeMode> = ds.data
        .map { prefs ->
            prefs[Keys.THEME_MODE]?.let { raw ->
                runCatching { ThemeMode.valueOf(raw) }.getOrNull()
            } ?: ThemeMode.SYSTEM
        }
        .distinctUntilChanged()

    val themeColor: Flow<ThemeColor> = ds.data
        .map { prefs -> ThemeColor.decode(prefs[Keys.THEME_COLOR]) }
        .distinctUntilChanged()

    val weeklyPlanTemplate: Flow<WeeklyPlanTemplate> = ds.data
        .map { prefs ->
            prefs[Keys.WEEKLY_PLAN_TEMPLATE]?.let { raw ->
                runCatching { json.decodeFromString<WeeklyPlanTemplate>(raw) }.getOrNull()
            } ?: WeeklyPlanTemplate()
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)

    suspend fun currentNutritionProfile(): NutritionProfile = nutritionProfile.first()
    suspend fun currentCookingPreferences(): CookingPreferences = cookingPreferences.first()
    suspend fun currentAiSettings(): AiSettings = aiSettings.first()
    suspend fun currentWeeklyPlanTemplate(): WeeklyPlanTemplate = weeklyPlanTemplate.first()

    suspend fun saveNutritionProfile(profile: NutritionProfile) {
        ds.edit { it[Keys.NUTRITION_PROFILE] = json.encodeToString(profile) }
    }

    suspend fun saveCookingPreferences(preferences: CookingPreferences) {
        ds.edit { it[Keys.COOKING_PREFERENCES] = json.encodeToString(preferences.sanitized()) }
    }

    suspend fun saveKitchenEquipment(equipment: KitchenEquipment) {
        ds.edit { prefs ->
            val current = prefs[Keys.COOKING_PREFERENCES]?.let { raw ->
                runCatching { json.decodeFromString<CookingPreferences>(raw) }.getOrNull()
            }?.sanitized() ?: CookingPreferences()
            prefs[Keys.COOKING_PREFERENCES] = json.encodeToString(
                current.copy(kitchenEquipment = equipment.sanitized())
            )
        }
    }

    suspend fun saveWeeklyPlanTemplate(template: WeeklyPlanTemplate) {
        ds.edit { it[Keys.WEEKLY_PLAN_TEMPLATE] = json.encodeToString(template) }
    }

    suspend fun applyCookingPreferenceProposal(proposal: ChefPreferenceProposal): CookingPreferences {
        var updated = CookingPreferences()
        ds.edit { prefs ->
            val current = prefs[Keys.COOKING_PREFERENCES]?.let { raw ->
                runCatching { json.decodeFromString<CookingPreferences>(raw) }.getOrNull()
            }?.sanitized() ?: CookingPreferences()
            updated = current.mergedWith(
                addCuisines = proposal.addCuisines,
                addStyles = proposal.addStyles,
                addDislikes = proposal.addDislikes,
                removeDislikes = proposal.removeDislikes,
                recipeDetailLevel = proposal.recipeDetailLevel,
                notes = proposal.notes
            )
            prefs[Keys.COOKING_PREFERENCES] = json.encodeToString(updated)
        }
        return updated
    }

    suspend fun saveAiSettings(settings: AiSettings) {
        ds.edit { it[Keys.AI_SETTINGS] = json.encodeToString(settings) }
    }

    suspend fun selectAiProvider(provider: AiProvider) {
        ds.edit { prefs ->
            val current = prefs[Keys.AI_SETTINGS]?.let { raw ->
                runCatching { json.decodeFromString<AiSettings>(raw) }.getOrNull()
            } ?: AiSettings()
            val updated = current.copy(
                provider = provider,
                model = current.modelFor(provider)
            )
            prefs[Keys.AI_SETTINGS] = json.encodeToString(updated)
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        ds.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setThemeColor(color: ThemeColor) {
        ds.edit { it[Keys.THEME_COLOR] = color.encode() }
    }

    val syncPrefs: Flow<SyncPrefs> = ds.data
        .map { prefs ->
            SyncPrefs(
                enabled = prefs[Keys.SYNC_ENABLED] ?: false,
                serverUrl = prefs[Keys.SYNC_SERVER_URL].orEmpty(),
                manualPeers = prefs[Keys.SYNC_MANUAL_PEERS].orEmpty().lines().map { it.trim() }.filter { it.isNotEmpty() }
            )
        }
        .distinctUntilChanged()

    suspend fun saveSyncPrefs(prefs: SyncPrefs) {
        ds.edit {
            it[Keys.SYNC_ENABLED] = prefs.enabled
            it[Keys.SYNC_SERVER_URL] = prefs.serverUrl.trim()
            it[Keys.SYNC_MANUAL_PEERS] = prefs.manualPeers.joinToString("\n")
        }
    }

    /** Stable random id of this installation, created on first use. */
    suspend fun deviceId(): String {
        ds.data.first()[Keys.DEVICE_ID]?.let { return it }
        var id = ""
        ds.edit { p ->
            id = p[Keys.DEVICE_ID] ?: java.util.UUID.randomUUID().toString().also { p[Keys.DEVICE_ID] = it }
        }
        return id
    }

    private object Keys {
        val SYNC_ENABLED = booleanPreferencesKey("sync_enabled_v1")
        val SYNC_SERVER_URL = stringPreferencesKey("sync_server_url_v1")
        val SYNC_MANUAL_PEERS = stringPreferencesKey("sync_manual_peers_v1")
        val DEVICE_ID = stringPreferencesKey("device_id_v1")
        val NUTRITION_PROFILE = stringPreferencesKey("nutrition_profile_v1")
        val COOKING_PREFERENCES = stringPreferencesKey("cooking_preferences_v1")
        val AI_SETTINGS = stringPreferencesKey("ai_settings_v1")
        val THEME_MODE = stringPreferencesKey("theme_mode_v1")
        val THEME_COLOR = stringPreferencesKey("theme_color_v1")
        val WEEKLY_PLAN_TEMPLATE = stringPreferencesKey("weekly_plan_template_v1")
    }

    private object DataStoreHolder {
        @Volatile
        private var instance: DataStore<Preferences>? = null

        fun get(appContext: Context): DataStore<Preferences> =
            instance ?: synchronized(this) {
                instance ?: PreferenceDataStoreFactory.create(
                    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
                    produceFile = { appContext.preferencesDataStoreFile("pantrymon_settings") }
                ).also { instance = it }
            }
    }
}

/** Non-secret sync settings persisted in DataStore (the household code lives in [ApiKeyStore]). */
data class SyncPrefs(
    val enabled: Boolean = false,
    val serverUrl: String = "",
    val manualPeers: List<String> = emptyList()
)
