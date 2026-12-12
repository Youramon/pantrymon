package com.youramon.pantrymon.ui.chef

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.youramon.pantrymon.AppContainer
import com.youramon.pantrymon.R
import com.youramon.pantrymon.ai.AiError
import com.youramon.pantrymon.integration.FudAiHandoff
import com.youramon.pantrymon.integration.HealthConnectUiState
import com.youramon.pantrymon.model.AiSettings
import com.youramon.pantrymon.model.ChefMealProposal
import com.youramon.pantrymon.model.ChefMessage
import com.youramon.pantrymon.model.ChefPantryProposal
import com.youramon.pantrymon.model.ChefPreferenceProposal
import com.youramon.pantrymon.model.ChefShoppingProposal
import com.youramon.pantrymon.model.NutritionGapSummary
import com.youramon.pantrymon.model.NutritionProfile
import com.youramon.pantrymon.model.PantryFreshness
import com.youramon.pantrymon.model.PantryItem
import com.youramon.pantrymon.model.ProposalStatus
import com.youramon.pantrymon.model.ShoppingItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

data class ChefUiState(
    val messages: List<ChefMessage> = emptyList(),
    val gapSummary: NutritionGapSummary = NutritionGapSummary(
        targets = NutritionProfile().computeTargets(),
        consumed = HealthConnectUiState().todaySummary
    ),
    val pantryCount: Int = 0,
    val expiringCount: Int = 0,
    val shoppingCount: Int = 0,
    val aiSettings: AiSettings = AiSettings(),
    val sending: Boolean = false,
    val snackbarMessage: String? = null
)

class ChefViewModel(private val container: AppContainer) : ViewModel() {
    private val sendingState = MutableStateFlow(false)
    private val snackbarState = MutableStateFlow<String?>(null)

    val ui: StateFlow<ChefUiState> = combine(
        container.chefRepository.messages,
        container.pantryRepository.items,
        container.shoppingRepository.items,
        container.settingsStore.nutritionProfile,
        container.healthConnectManager.state,
        container.settingsStore.aiSettings,
        sendingState,
        snackbarState
    ) { arr ->
        @Suppress("UNCHECKED_CAST")
        val messages = arr[0] as List<ChefMessage>
        @Suppress("UNCHECKED_CAST")
        val pantry = arr[1] as List<PantryItem>
        @Suppress("UNCHECKED_CAST")
        val shopping = arr[2] as List<ShoppingItem>
        val profile = arr[3] as NutritionProfile
        val hc = arr[4] as HealthConnectUiState
        val ai = arr[5] as AiSettings
        val sending = arr[6] as Boolean
        val snackbar = arr[7] as String?

        val targets = profile.computeTargets(
            healthWeightKg = hc.bodyMetrics.weightKg,
            healthBodyFatFraction = hc.bodyMetrics.bodyFatFraction
        )
        val expiring = pantry.count {
            val f = it.freshness()
            f == PantryFreshness.EXPIRED || f == PantryFreshness.EXPIRING_SOON
        }

        ChefUiState(
            messages = messages,
            gapSummary = NutritionGapSummary(targets = targets, consumed = hc.todaySummary),
            pantryCount = pantry.size,
            expiringCount = expiring,
            shoppingCount = shopping.count { !it.checked },
            aiSettings = ai,
            sending = sending,
            snackbarMessage = snackbar
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ChefUiState()
    )

    fun refreshHealthConnect() {
        viewModelScope.launch {
            container.healthConnectManager.refresh()
        }
    }

    fun consumeSnackbar() {
        snackbarState.value = null
    }

    fun sendMessage(text: String) {
        val clean = text.trim()
        if (clean.isEmpty() || sendingState.value) return
        viewModelScope.launch {
            sendingState.value = true
            try {
                container.chefService.sendMessage(clean)
            } catch (e: CancellationException) {
                throw e
            } catch (e: AiError) {
                snackbarState.value = e.userMessage(container.appContext)
            } catch (e: Throwable) {
                ensureActive()
                snackbarState.value = e.localizedMessage
                    ?: container.appContext.getString(R.string.ai_error_invalid_response)
            } finally {
                sendingState.value = false
            }
        }
    }

    fun addMissingToShopping(messageId: UUID, proposal: ChefMealProposal) {
        if (proposal.missingIngredients.isEmpty() || proposal.missingAddedToShopping) return
        viewModelScope.launch {
            val added = container.shoppingRepository.addMissingFromProposal(
                recipeTitle = proposal.name,
                missing = proposal.missingIngredients
            )
            container.chefRepository.updateMealProposalStatus(
                messageId = messageId,
                proposalId = proposal.id,
                status = proposal.status,
                missingAddedToShopping = true
            )
            if (added > 0) {
                snackbarState.value = container.appContext.getString(R.string.chef_missing_added_snackbar, added)
            }
        }
    }

    fun cookAndSendToFudAi(
        context: Context,
        messageId: UUID,
        proposal: ChefMealProposal,
        deductPantry: Boolean
    ) {
        viewModelScope.launch {
            val deducted = if (deductPantry && proposal.pantryIngredients.isNotEmpty()) {
                container.pantryRepository.deductIngredients(proposal.pantryIngredients) > 0
            } else {
                false
            }
            val launched = FudAiHandoff.launchInFudAi(context, proposal)
            if (!launched) {
                val isGerman = Locale.getDefault().language.equals("de", ignoreCase = true)
                copyToClipboard(
                    context,
                    proposal.name,
                    FudAiHandoff.formatDetailedRecipeText(proposal, german = isGerman)
                )
                snackbarState.value = context.getString(R.string.chef_fudai_not_installed_copied)
            } else if (deducted) {
                snackbarState.value = context.getString(R.string.chef_cooked_deducted_sent)
            }
            container.chefRepository.updateMealProposalStatus(
                messageId = messageId,
                proposalId = proposal.id,
                status = ProposalStatus.APPLIED,
                deductedFromPantry = deducted || proposal.deductedFromPantry,
                sentToFudAi = launched || proposal.sentToFudAi
            )
        }
    }

    fun copyRecipeText(context: Context, proposal: ChefMealProposal) {
        val isGerman = Locale.getDefault().language.equals("de", ignoreCase = true)
        copyToClipboard(
            context,
            proposal.name,
            FudAiHandoff.formatDetailedRecipeText(proposal, german = isGerman)
        )
        snackbarState.value = context.getString(R.string.chef_recipe_copied)
    }

    fun dismissMealProposal(messageId: UUID, proposal: ChefMealProposal) {
        viewModelScope.launch {
            container.chefRepository.updateMealProposalStatus(
                messageId = messageId,
                proposalId = proposal.id,
                status = ProposalStatus.DISMISSED
            )
        }
    }

    fun confirmPantryProposal(messageId: UUID, proposal: ChefPantryProposal) {
        viewModelScope.launch {
            when (proposal.action) {
                ChefPantryProposal.Action.ADD -> {
                    container.pantryRepository.addItems(proposal.items.map { it.toPantryDraft() })
                    snackbarState.value = container.appContext.getString(
                        R.string.chef_pantry_added_snackbar,
                        proposal.items.size
                    )
                }
                ChefPantryProposal.Action.REMOVE -> {
                    val affected = container.pantryRepository.removeItems(proposal.items)
                    val requested = proposal.items.size
                    snackbarState.value = when {
                        affected <= 0 -> container.appContext.getString(R.string.chef_pantry_removed_none_snackbar)
                        affected < requested -> container.appContext.getString(
                            R.string.chef_pantry_removed_partial_snackbar,
                            affected,
                            requested
                        )
                        else -> container.appContext.getString(
                            R.string.chef_pantry_removed_snackbar,
                            affected
                        )
                    }
                }
            }
            container.chefRepository.updatePantryProposalStatus(
                messageId = messageId,
                proposalId = proposal.id,
                status = ProposalStatus.APPLIED
            )
        }
    }

    fun dismissPantryProposal(messageId: UUID, proposal: ChefPantryProposal) {
        viewModelScope.launch {
            container.chefRepository.updatePantryProposalStatus(
                messageId = messageId,
                proposalId = proposal.id,
                status = ProposalStatus.DISMISSED
            )
        }
    }

    fun confirmShoppingProposal(messageId: UUID, proposal: ChefShoppingProposal) {
        viewModelScope.launch {
            when (proposal.action) {
                ChefShoppingProposal.Action.ADD ->
                    container.shoppingRepository.addItems(
                        proposal.items.map { it.toShoppingDraft(proposal.sourceRecipeTitle) }
                    )
                ChefShoppingProposal.Action.REMOVE ->
                    container.shoppingRepository.removeItems(proposal.items)
            }
            container.chefRepository.updateShoppingProposalStatus(
                messageId = messageId,
                proposalId = proposal.id,
                status = ProposalStatus.APPLIED
            )
        }
    }

    fun dismissShoppingProposal(messageId: UUID, proposal: ChefShoppingProposal) {
        viewModelScope.launch {
            container.chefRepository.updateShoppingProposalStatus(
                messageId = messageId,
                proposalId = proposal.id,
                status = ProposalStatus.DISMISSED
            )
        }
    }

    fun confirmPreferenceProposal(messageId: UUID, proposal: ChefPreferenceProposal) {
        viewModelScope.launch {
            container.settingsStore.applyCookingPreferenceProposal(proposal)
            container.chefRepository.updatePreferenceProposalStatus(
                messageId = messageId,
                proposalId = proposal.id,
                status = ProposalStatus.APPLIED
            )
        }
    }

    fun dismissPreferenceProposal(messageId: UUID, proposal: ChefPreferenceProposal) {
        viewModelScope.launch {
            container.chefRepository.updatePreferenceProposalStatus(
                messageId = messageId,
                proposalId = proposal.id,
                status = ProposalStatus.DISMISSED
            )
        }
    }

    fun clearConversation() {
        viewModelScope.launch {
            container.chefRepository.clearAll()
        }
    }

    private fun copyToClipboard(context: Context, label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            ChefViewModel(container) as T
    }
}
