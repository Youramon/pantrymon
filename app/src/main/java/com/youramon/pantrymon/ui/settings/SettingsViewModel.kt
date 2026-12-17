package com.youramon.pantrymon.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.youramon.pantrymon.AppContainer
import com.youramon.pantrymon.data.BackupCodec
import com.youramon.pantrymon.data.PantrymonBackup
import com.youramon.pantrymon.integration.HealthConnectUiState
import com.youramon.pantrymon.model.AiProvider
import com.youramon.pantrymon.model.AiSettings
import com.youramon.pantrymon.model.CookingPreferences
import com.youramon.pantrymon.model.DailyNutritionTargets
import com.youramon.pantrymon.model.KitchenEquipment
import com.youramon.pantrymon.model.NutritionProfile
import com.youramon.pantrymon.model.ThemeColor
import com.youramon.pantrymon.model.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val nutritionProfile: NutritionProfile = NutritionProfile(),
    val cookingPreferences: CookingPreferences = CookingPreferences(),
    val aiSettings: AiSettings = AiSettings(),
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val themeColor: ThemeColor = ThemeColor(),
    val healthState: HealthConnectUiState = HealthConnectUiState(),
    val computedTargets: DailyNutritionTargets = NutritionProfile().computeTargets(),
    val hasApiKeyForSelected: Boolean = false,
    val loaded: Boolean = false
)

class SettingsViewModel(private val container: AppContainer) : ViewModel() {
    private val keyVersion = MutableStateFlow(0)

    val ui: StateFlow<SettingsUiState> = combine(
        container.settingsStore.nutritionProfile,
        container.settingsStore.cookingPreferences,
        container.settingsStore.aiSettings,
        container.settingsStore.themeMode,
        container.healthConnectManager.state,
        keyVersion,
        container.settingsStore.themeColor
    ) { arr ->
        val profile = arr[0] as NutritionProfile
        val cooking = arr[1] as CookingPreferences
        val ai = arr[2] as AiSettings
        val theme = arr[3] as ThemeMode
        val hc = arr[4] as HealthConnectUiState
        SettingsUiState(
            nutritionProfile = profile,
            cookingPreferences = cooking,
            aiSettings = ai,
            themeMode = theme,
            themeColor = arr[6] as ThemeColor,
            healthState = hc,
            computedTargets = profile.computeTargets(
                healthWeightKg = hc.bodyMetrics.weightKg,
                healthBodyFatFraction = hc.bodyMetrics.bodyFatFraction
            ),
            hasApiKeyForSelected = container.apiKeyStore.hasApiKey(ai.provider),
            loaded = true
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState()
    )

    fun refreshHealthConnect() {
        viewModelScope.launch {
            container.healthConnectManager.refresh()
        }
    }

    fun saveNutritionProfile(profile: NutritionProfile, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            container.settingsStore.saveNutritionProfile(profile)
            onSaved()
        }
    }

    fun saveCookingPreferences(preferences: CookingPreferences, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            container.settingsStore.saveCookingPreferences(preferences)
            onSaved()
        }
    }

    fun saveKitchenEquipment(equipment: KitchenEquipment, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            container.settingsStore.saveKitchenEquipment(equipment)
            onSaved()
        }
    }

    fun selectAiProvider(provider: AiProvider) {
        viewModelScope.launch {
            container.settingsStore.selectAiProvider(provider)
            keyVersion.value++
        }
    }

    fun saveAiSettings(settings: AiSettings, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            container.settingsStore.saveAiSettings(settings)
            keyVersion.value++
            onSaved()
        }
    }

    fun saveApiKey(provider: AiProvider, key: String?) {
        container.apiKeyStore.setApiKey(provider, key)
        keyVersion.value++
    }

    fun currentApiKey(provider: AiProvider): String =
        container.apiKeyStore.apiKey(provider).orEmpty()

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            container.settingsStore.setThemeMode(mode)
        }
    }

    fun setThemeColor(color: ThemeColor) {
        viewModelScope.launch {
            container.settingsStore.setThemeColor(color)
        }
    }

    suspend fun buildBackupJson(): String {
        val backup = PantrymonBackup(
            pantryItems = container.pantryRepository.snapshot(),
            shoppingItems = container.shoppingRepository.snapshot(),
            nutritionProfile = container.settingsStore.currentNutritionProfile(),
            cookingPreferences = container.settingsStore.currentCookingPreferences(),
            mealPlanSlots = container.mealPlanRepository.snapshot(),
            savedRecipes = container.savedRecipeRepository.snapshot(),
            weeklyPlanTemplate = container.settingsStore.currentWeeklyPlanTemplate()
        )
        return BackupCodec.encode(backup)
    }

    suspend fun restoreFromBackupJson(raw: String): Result<PantrymonBackup> {
        val parsed = BackupCodec.decode(raw)
        parsed.onSuccess { backup ->
            container.pantryRepository.restoreAll(backup.pantryItems)
            container.shoppingRepository.restoreAll(backup.shoppingItems)
            container.settingsStore.saveNutritionProfile(backup.nutritionProfile)
            container.settingsStore.saveCookingPreferences(backup.cookingPreferences)
            if (backup.version >= 2 || backup.mealPlanSlots.isNotEmpty()) {
                container.mealPlanRepository.restoreAll(backup.mealPlanSlots)
            }
            if (backup.version >= 2 || backup.savedRecipes.isNotEmpty()) {
                container.savedRecipeRepository.restoreAll(backup.savedRecipes)
            }
            if (backup.version >= 2) {
                container.settingsStore.saveWeeklyPlanTemplate(backup.weeklyPlanTemplate)
            }
        }
        return parsed
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            SettingsViewModel(container) as T
    }
}
