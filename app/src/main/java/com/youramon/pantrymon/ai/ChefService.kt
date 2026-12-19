package com.youramon.pantrymon.ai

import com.youramon.pantrymon.data.ChefRepository
import com.youramon.pantrymon.data.PantryRepository
import com.youramon.pantrymon.data.SettingsStore
import com.youramon.pantrymon.data.ShoppingRepository
import com.youramon.pantrymon.integration.HealthConnectManager
import com.youramon.pantrymon.model.ChefMessage
import com.youramon.pantrymon.model.ChefRecipeContext
import com.youramon.pantrymon.model.MealPlanSlot
import java.time.Instant
import java.util.UUID

class ChefService(
    private val aiRouter: AiRouter,
    private val pantryRepository: PantryRepository,
    private val shoppingRepository: ShoppingRepository,
    private val chefRepository: ChefRepository,
    private val settingsStore: SettingsStore,
    private val healthConnectManager: HealthConnectManager,
    /** Titles of recently cooked dishes; only called when the variety preference is on. */
    private val recentDishes: suspend () -> List<String> = { emptyList() },
    /** Current and upcoming meal plan slots exposed through the get_meal_plan tool. */
    private val mealPlanSlots: suspend () -> List<MealPlanSlot> = { emptyList() }
) {
    suspend fun sendMessage(
        userText: String,
        attachedContext: ChefRecipeContext? = null
    ): ChefMessage {
        val cleanText = userText.trim()
        require(cleanText.isNotEmpty()) { "Message cannot be empty" }

        // Best-effort refresh of Health Connect state before answering
        val hcState = runCatching { healthConnectManager.refresh() }.getOrElse {
            healthConnectManager.state.value
        }

        val profile = settingsStore.currentNutritionProfile()
        val cookingPrefs = settingsStore.currentCookingPreferences()
        val pantryItems = pantryRepository.snapshot()
        val shoppingItems = shoppingRepository.snapshot()
        val targets = profile.computeTargets(
            healthWeightKg = hcState.bodyMetrics.weightKg,
            healthBodyFatFraction = hcState.bodyMetrics.bodyFatFraction,
            activeCaloriesToday = hcState.todayActivity.activeCalories
        )

        val systemPrompt = ChefContext.buildSystemPrompt(
            profile = profile,
            targets = targets,
            consumedToday = hcState.todaySummary,
            activityToday = profile.visibleActivity(hcState.todayActivity),
            pantryItems = pantryItems,
            shoppingItems = shoppingItems,
            cookingPreferences = cookingPrefs,
            recentDishes = if (cookingPrefs.varietyPreference) recentDishes() else emptyList()
        )

        val recentHistory = chefRepository.snapshot().takeLast(16)
        val userMsg = ChefMessage(
            id = UUID.randomUUID(),
            isUser = true,
            content = cleanText,
            createdAt = Instant.now(),
            attachedContext = attachedContext
        )
        chefRepository.append(userMsg)

        val turns = mutableListOf<AiChatTurn>()
        recentHistory.forEach { msg ->
            if (msg.isUser) {
                turns += AiChatTurn.UserTurn(text = formatUserTurn(msg.content, msg.attachedContext))
            } else {
                val contextNotes = buildList {
                    if (msg.content.isNotBlank()) add(msg.content)
                    msg.mealProposals.forEach { add(it.contextLine) }
                    msg.pantryProposals.forEach { add(it.contextLine) }
                    msg.shoppingProposals.forEach { add(it.contextLine) }
                    msg.preferenceProposals.forEach { add(it.contextLine) }
                }.joinToString("\n")
                turns += AiChatTurn.AssistantTurn(text = contextNotes)
            }
        }
        turns += AiChatTurn.UserTurn(text = formatUserTurn(cleanText, attachedContext))

        val collector = ChefProposalCollector()
        val tools = ChefTools(
            pantryItems = pantryItems,
            shoppingItems = shoppingItems,
            targets = targets,
            consumedToday = hcState.todaySummary,
            activityToday = profile.visibleActivity(hcState.todayActivity),
            maxPantryItemsForAi = cookingPrefs.maxPantryItemsForAi,
            plannedSlots = mealPlanSlots(),
            collector = collector
        )

        var finalReplyText = ""
        for (round in 0 until MAX_TOOL_ROUNDS) {
            val response = aiRouter.chatTurn(
                systemPrompt = systemPrompt,
                turns = turns,
                tools = ChefTools.TOOL_DEFINITIONS
            )
            if (response.toolCalls.isEmpty()) {
                finalReplyText = response.text.orEmpty()
                break
            }
            turns += AiChatTurn.AssistantTurn(text = response.text, toolCalls = response.toolCalls)
            response.toolCalls.forEach { call ->
                val resultJson = tools.execute(call)
                turns += AiChatTurn.ToolResultTurn(
                    toolCallId = call.id,
                    toolName = call.name,
                    contentJson = resultJson
                )
            }
            if (round == MAX_TOOL_ROUNDS - 1) {
                finalReplyText = response.text.orEmpty()
            }
        }

        val assistantMsg = ChefMessage(
            id = UUID.randomUUID(),
            isUser = false,
            content = finalReplyText.trim(),
            createdAt = Instant.now(),
            mealProposals = collector.mealProposals.toList(),
            pantryProposals = collector.pantryProposals.toList(),
            shoppingProposals = collector.shoppingProposals.toList(),
            preferenceProposals = collector.preferenceProposals.toList()
        )
        chefRepository.append(assistantMsg)
        return assistantMsg
    }

    private fun formatUserTurn(text: String, ctx: ChefRecipeContext?): String =
        if (ctx == null) text else "${ctx.toPromptBlock()}\n\nUser message:\n$text"

    companion object {
        private const val MAX_TOOL_ROUNDS = 6
    }
}
