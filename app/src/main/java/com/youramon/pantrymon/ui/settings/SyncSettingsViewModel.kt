package com.youramon.pantrymon.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.youramon.pantrymon.AppContainer
import com.youramon.pantrymon.data.SyncPrefs
import com.youramon.pantrymon.sync.SyncAuth
import com.youramon.pantrymon.sync.SyncStatus
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SyncUiState(
    val prefs: SyncPrefs = SyncPrefs(),
    val householdCode: String? = null,
    val status: SyncStatus = SyncStatus()
)

class SyncSettingsViewModel(private val container: AppContainer) : ViewModel() {
    val ui: StateFlow<SyncUiState> = combine(
        container.settingsStore.syncPrefs,
        container.syncConfig.householdCode,
        container.syncManager.status
    ) { prefs, code, status -> SyncUiState(prefs, code, status) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SyncUiState(householdCode = container.syncConfig.currentCode()))

    private fun update(transform: (SyncPrefs) -> SyncPrefs) {
        viewModelScope.launch {
            container.settingsStore.saveSyncPrefs(transform(ui.value.prefs))
        }
    }

    fun setEnabled(enabled: Boolean) = update { it.copy(enabled = enabled) }

    fun createHousehold() {
        container.syncConfig.setHouseholdCode(SyncAuth.generateCode())
        container.syncManager.syncNow()
    }

    /** Returns false (and changes nothing) if [code] is not a valid household code. */
    fun joinHousehold(code: String): Boolean {
        if (!SyncAuth.isValidCode(code)) return false
        val n = SyncAuth.normalizeCode(code)
        container.syncConfig.setHouseholdCode(n.chunked(4).joinToString("-"))
        container.syncManager.syncNow()
        return true
    }

    fun leaveHousehold() {
        container.syncConfig.setHouseholdCode(null)
    }

    fun saveServerUrl(url: String) = update { it.copy(serverUrl = normalizeUrl(url)) }

    fun addPeer(address: String) {
        val url = normalizeUrl(address)
        if (url.isEmpty()) return
        update { it.copy(manualPeers = (it.manualPeers + url).distinct()) }
    }

    fun removePeer(url: String) = update { it.copy(manualPeers = it.manualPeers - url) }

    fun syncNow() = container.syncManager.syncNow()

    private fun normalizeUrl(raw: String): String {
        val t = raw.trim().trimEnd('/')
        if (t.isEmpty()) return ""
        return if (t.startsWith("http://") || t.startsWith("https://")) t else "http://$t"
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = SyncSettingsViewModel(container) as T
    }
}
