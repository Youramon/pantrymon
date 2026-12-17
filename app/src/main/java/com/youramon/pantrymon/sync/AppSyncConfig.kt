package com.youramon.pantrymon.sync

import com.youramon.pantrymon.data.ApiKeyStore
import com.youramon.pantrymon.data.SettingsStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine

/** Production [SyncConfig]: DataStore settings + the household code from the encrypted key store. */
class AppSyncConfig(
    private val settingsStore: SettingsStore,
    private val apiKeyStore: ApiKeyStore
) : SyncConfig {
    private val code = MutableStateFlow(apiKeyStore.householdCode())

    val householdCode: Flow<String?> = code

    override val settings: Flow<SyncSettings> = combine(settingsStore.syncPrefs, code) { p, c ->
        SyncSettings(enabled = p.enabled, householdCode = c, serverUrl = p.serverUrl, manualPeers = p.manualPeers)
    }

    override suspend fun deviceId(): String = settingsStore.deviceId()

    fun currentCode(): String? = code.value

    fun setHouseholdCode(newCode: String?) {
        apiKeyStore.setHouseholdCode(newCode)
        code.value = apiKeyStore.householdCode()
    }
}
