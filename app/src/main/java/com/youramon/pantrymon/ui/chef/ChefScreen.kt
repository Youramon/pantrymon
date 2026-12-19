package com.youramon.pantrymon.ui.chef

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.RestaurantMenu
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.youramon.pantrymon.AppContainer
import com.youramon.pantrymon.R
import com.youramon.pantrymon.integration.rememberSpeechDictationLauncher
import com.youramon.pantrymon.model.ChefMessage
import com.youramon.pantrymon.model.ChefRecipeContext
import com.youramon.pantrymon.model.SavedRecipe
import com.youramon.pantrymon.ui.components.MarkdownText
import com.youramon.pantrymon.ui.components.PantrymonBottomSheet
import com.youramon.pantrymon.ui.components.activityLabel
import com.youramon.pantrymon.ui.components.labelRes
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChefScreen(
    container: AppContainer,
    initialPrompt: String? = null,
    onConsumeInitialPrompt: () -> Unit = {},
    initialContext: ChefRecipeContext? = null,
    onConsumeInitialContext: () -> Unit = {},
    onOpenRecipes: () -> Unit = {},
    onOpenRecipe: (UUID) -> Unit = {}
) {
    val vm: ChefViewModel = viewModel(factory = ChefViewModel.Factory(container))
    val ui by vm.ui.collectAsState()
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val listState = rememberLazyListState()
    val snackbarHost = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > with(density) { 100.dp.roundToPx() }

    var input by remember { mutableStateOf("") }
    var attachedContext by remember { mutableStateOf<ChefRecipeContext?>(null) }
    var showContextPicker by remember { mutableStateOf(false) }
    var fullscreenMessageId by rememberSaveable { mutableStateOf<String?>(null) }
    var fullscreenProposalId by rememberSaveable { mutableStateOf<String?>(null) }
    val fullscreenTarget = remember(ui.messages, fullscreenMessageId, fullscreenProposalId) {
        val msgId = fullscreenMessageId ?: return@remember null
        val propId = fullscreenProposalId ?: return@remember null
        val msg = ui.messages.firstOrNull { it.id.toString() == msgId } ?: return@remember null
        val prop = msg.mealProposals.firstOrNull { it.id == propId } ?: return@remember null
        msg.id to prop
    }

    val speechPrompt = stringResource(R.string.chef_voice_prompt)
    val speechUnavailableMsg = stringResource(R.string.speech_unavailable)
    val speechLauncher = rememberSpeechDictationLauncher(
        prompt = speechPrompt,
        onTextRecognized = { text ->
            input = text
        },
        onUnavailable = {
            scope.launch { snackbarHost.showSnackbar(speechUnavailableMsg) }
        }
    )

    LaunchedEffect(Unit) {
        vm.refreshHealthConnect()
    }

    LaunchedEffect(initialPrompt) {
        if (!initialPrompt.isNullOrBlank()) {
            onConsumeInitialPrompt()
            vm.sendMessage(initialPrompt)
        }
    }

    LaunchedEffect(initialContext) {
        if (initialContext != null) {
            attachedContext = initialContext
            onConsumeInitialContext()
        }
    }

    LaunchedEffect(ui.messages.size, imeVisible) {
        if (ui.messages.isNotEmpty()) {
            listState.animateScrollToItem(ui.messages.size - 1)
        }
    }

    LaunchedEffect(ui.snackbarMessage, fullscreenTarget == null) {
        if (fullscreenTarget != null) return@LaunchedEffect
        val msg = ui.snackbarMessage ?: return@LaunchedEffect
        snackbarHost.showSnackbar(msg)
        vm.consumeSnackbar()
    }

    val quickChips = listOf(
        stringResource(R.string.chef_chip_cook_fridge) to stringResource(R.string.pantry_ask_chef_prompt),
        stringResource(R.string.chef_chip_expiring) to stringResource(R.string.pantry_ask_chef_expiring_prompt),
        stringResource(R.string.chef_chip_quick_protein) to stringResource(R.string.chef_prompt_quick_protein),
        stringResource(R.string.chef_chip_plan_shop) to stringResource(R.string.chef_prompt_plan_shop)
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.chef_title), fontWeight = FontWeight.Bold)
                        Text(
                            text = "${ui.aiSettings.provider.displayName} · ${ui.aiSettings.effectiveModel()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onOpenRecipes) {
                        Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = stringResource(R.string.planner_favorites_title))
                    }
                    IconButton(onClick = vm::refreshHealthConnect) {
                        Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.common_refresh))
                    }
                    if (ui.messages.isNotEmpty()) {
                        IconButton(onClick = vm::clearConversation) {
                            Icon(Icons.Filled.DeleteSweep, contentDescription = stringResource(R.string.chef_clear_chat))
                        }
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHost) },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.background,
                tonalElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("chefInputBar")
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    attachedContext?.let { ctx ->
                        val subtitle = formatContextSubtitle(ctx)
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 12.dp, top = 8.dp)
                                .testTag("chefAttachedContext")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Restaurant,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.chef_attached_context_title, ctx.title),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (subtitle.isNotEmpty()) {
                                        Text(
                                            text = subtitle,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { attachedContext = null },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = stringResource(R.string.chef_remove_context),
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        if (input.isBlank() && !ui.sending) {
                            val contextChips = listOf(
                                stringResource(R.string.chef_context_chip_variation) to stringResource(R.string.chef_context_prompt_variation),
                                stringResource(R.string.chef_context_chip_substitute) to stringResource(R.string.chef_context_prompt_substitute),
                                stringResource(R.string.chef_context_chip_tips) to stringResource(R.string.chef_context_prompt_tips)
                            )
                            LazyRow(
                                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(contextChips) { (label, prompt) ->
                                    AssistChip(
                                        onClick = {
                                            val toSend = attachedContext
                                            attachedContext = null
                                            keyboard?.hide()
                                            vm.sendMessage(prompt, toSend)
                                        },
                                        label = { Text(label) }
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(onClick = { speechLauncher.launch() }, enabled = !ui.sending) {
                            Icon(Icons.Filled.Mic, contentDescription = stringResource(R.string.pantry_action_voice))
                        }
                        IconButton(onClick = { showContextPicker = true }, enabled = !ui.sending) {
                            Icon(
                                imageVector = Icons.Filled.RestaurantMenu,
                                contentDescription = stringResource(R.string.chef_attach_recipe_context)
                            )
                        }
                        OutlinedTextField(
                            value = input,
                            onValueChange = { input = it },
                            placeholder = {
                                Text(
                                    stringResource(
                                        if (attachedContext != null) R.string.chef_input_placeholder_context
                                        else R.string.chef_input_placeholder
                                    )
                                )
                            },
                            maxLines = 4,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(
                                onSend = {
                                    if (input.isNotBlank() && !ui.sending) {
                                        val txt = input
                                        val ctx = attachedContext
                                        input = ""
                                        attachedContext = null
                                        keyboard?.hide()
                                        vm.sendMessage(txt, ctx)
                                    }
                                }
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("chefInputField")
                        )
                        IconButton(
                            onClick = {
                                val txt = input
                                val ctx = attachedContext
                                input = ""
                                attachedContext = null
                                keyboard?.hide()
                                vm.sendMessage(txt, ctx)
                            },
                            enabled = input.isNotBlank() && !ui.sending
                        ) {
                            if (ui.sending) {
                                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.chef_send))
                            }
                        }
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.chef_today_gaps_title),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(
                            R.string.chef_today_gaps_macros,
                            ui.gapSummary.remainingCalories,
                            ui.gapSummary.remainingProtein,
                            ui.gapSummary.remainingCarbs,
                            ui.gapSummary.remainingFat
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    ui.activeCaloriesToday?.let { burned ->
                        Text(
                            text = activityLabel(burned, ui.gapSummary.targets.activityBonusCalories),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Text(
                        text = stringResource(R.string.chef_pantry_summary, ui.pantryCount, ui.expiringCount),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            if (!imeVisible) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    quickChips.forEach { (label, prompt) ->
                        AssistChip(
                            onClick = { if (!ui.sending) vm.sendMessage(prompt) },
                            label = { Text(label) }
                        )
                    }
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (ui.messages.isEmpty()) {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Text(
                                text = stringResource(R.string.chef_empty_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(18.dp)
                            )
                        }
                    }
                } else {
                    items(ui.messages, key = { it.id }) { msg ->
                        ChefMessageItem(
                            message = msg,
                            onAddMissingToShopping = { prop -> vm.addMissingToShopping(msg.id, prop) },
                            onCookAndSendToFudAi = { prop, deduct ->
                                vm.cookAndSendToFudAi(context, msg.id, prop, deduct)
                            },
                            onCopyRecipe = { prop -> vm.copyRecipeText(context, prop) },
                            isRecipeSaved = { prop -> ui.savedVersionOf(prop) != null },
                            onSaveRecipe = { prop ->
                                val saved = ui.savedVersionOf(prop)
                                if (saved == null) vm.saveRecipe(prop) else onOpenRecipe(saved.id)
                            },
                            onDismissMeal = { prop -> vm.dismissMealProposal(msg.id, prop) },
                            onOpenMealFullscreen = { prop ->
                                fullscreenMessageId = msg.id.toString()
                                fullscreenProposalId = prop.id
                            },
                            onConfirmPantry = { prop -> vm.confirmPantryProposal(msg.id, prop) },
                            onDismissPantry = { prop -> vm.dismissPantryProposal(msg.id, prop) },
                            onConfirmShopping = { prop -> vm.confirmShoppingProposal(msg.id, prop) },
                            onDismissShopping = { prop -> vm.dismissShoppingProposal(msg.id, prop) },
                            onConfirmPrefs = { prop -> vm.confirmPreferenceProposal(msg.id, prop) },
                            onDismissPrefs = { prop -> vm.dismissPreferenceProposal(msg.id, prop) }
                        )
                    }
                }
            }
        }
    }

    fullscreenTarget?.let { (msgId, prop) ->
        ChefRecipeFullscreenDialog(
            proposal = prop,
            isSaved = ui.savedVersionOf(prop) != null,
            snackbarMessage = ui.snackbarMessage,
            onConsumeSnackbar = vm::consumeSnackbar,
            onClose = {
                fullscreenMessageId = null
                fullscreenProposalId = null
            },
            onAddMissingToShopping = { vm.addMissingToShopping(msgId, prop) },
            onCookAndSendToFudAi = { deduct ->
                vm.cookAndSendToFudAi(context, msgId, prop, deduct)
            },
            onCopyText = { vm.copyRecipeText(context, prop) },
            onSave = {
                val saved = ui.savedVersionOf(prop)
                if (saved == null) {
                    vm.saveRecipe(prop)
                } else {
                    fullscreenMessageId = null
                    fullscreenProposalId = null
                    onOpenRecipe(saved.id)
                }
            },
            onDismiss = { vm.dismissMealProposal(msgId, prop) }
        )
    }

    if (ui.pendingManualDeductions.isNotEmpty()) {
        com.youramon.pantrymon.ui.components.PantryMismatchDeductDialog(
            items = ui.pendingManualDeductions,
            onConfirm = vm::applyManualDeductions,
            onDismiss = vm::dismissManualDeductions
        )
    }

    if (showContextPicker) {
        ChefContextPickerSheet(
            plannedContexts = ui.plannedContexts,
            savedRecipes = ui.savedRecipes,
            onSelect = { ctx ->
                attachedContext = ctx
                showContextPicker = false
            },
            onDismiss = { showContextPicker = false }
        )
    }
}

@Composable
private fun formatContextSubtitle(ctx: ChefRecipeContext): String {
    val locale = Locale.getDefault()
    val parts = buildList {
        ctx.dateIso?.let { dateIso ->
            val label = runCatching {
                val date = LocalDate.parse(dateIso, DateTimeFormatter.ISO_LOCAL_DATE)
                val weekday = date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
                "$weekday ${date.format(DateTimeFormatter.ofPattern("dd.MM.", locale))}"
            }.getOrDefault(dateIso)
            add(label)
        }
        ctx.slotType?.let { add(stringResource(it.labelRes)) }
        val servingsLabel = if (kotlin.math.abs(ctx.servings - ctx.servings.roundToInt()) < 0.01) {
            ctx.servings.roundToInt().toString()
        } else {
            String.format(Locale.US, "%.1f", ctx.servings)
        }
        add("${servingsLabel}×")
        if (ctx.caloriesPerServing > 0) add("${ctx.caloriesPerServing} kcal")
    }
    return parts.joinToString(" · ")
}

@Composable
private fun ChefContextPickerSheet(
    plannedContexts: List<ChefRecipeContext>,
    savedRecipes: List<SavedRecipe>,
    onSelect: (ChefRecipeContext) -> Unit,
    onDismiss: () -> Unit
) {
    PantrymonBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.chef_context_picker_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            if (plannedContexts.isEmpty() && savedRecipes.isEmpty()) {
                Text(
                    text = stringResource(R.string.chef_context_picker_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 16.dp)
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                ) {
                    if (plannedContexts.isNotEmpty()) {
                        item(key = "header_planned") {
                            Text(
                                text = stringResource(R.string.chef_context_picker_planned),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        items(plannedContexts, key = { "plan_${it.dateIso}_${it.slotType}_${it.title}" }) { ctx ->
                            OutlinedCard(
                                onClick = { onSelect(ctx) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = ctx.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val sub = formatContextSubtitle(ctx)
                                    if (sub.isNotEmpty()) {
                                        Text(
                                            text = sub,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (savedRecipes.isNotEmpty()) {
                        item(key = "header_saved") {
                            Text(
                                text = stringResource(R.string.chef_context_picker_saved),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 8.dp)
                            )
                        }
                        items(savedRecipes, key = { "saved_${it.id}" }) { recipe ->
                            val ctx = remember(recipe) { ChefRecipeContext.fromSavedRecipe(recipe) }
                            OutlinedCard(
                                onClick = { onSelect(ctx) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = recipe.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val sub = formatContextSubtitle(ctx)
                                    if (sub.isNotEmpty()) {
                                        Text(
                                            text = sub,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChefMessageItem(
    message: ChefMessage,
    onAddMissingToShopping: (com.youramon.pantrymon.model.ChefMealProposal) -> Unit,
    onCookAndSendToFudAi: (com.youramon.pantrymon.model.ChefMealProposal, Boolean) -> Unit,
    onCopyRecipe: (com.youramon.pantrymon.model.ChefMealProposal) -> Unit,
    isRecipeSaved: (com.youramon.pantrymon.model.ChefMealProposal) -> Boolean,
    onSaveRecipe: (com.youramon.pantrymon.model.ChefMealProposal) -> Unit,
    onDismissMeal: (com.youramon.pantrymon.model.ChefMealProposal) -> Unit,
    onOpenMealFullscreen: (com.youramon.pantrymon.model.ChefMealProposal) -> Unit,
    onConfirmPantry: (com.youramon.pantrymon.model.ChefPantryProposal) -> Unit,
    onDismissPantry: (com.youramon.pantrymon.model.ChefPantryProposal) -> Unit,
    onConfirmShopping: (com.youramon.pantrymon.model.ChefShoppingProposal) -> Unit,
    onDismissShopping: (com.youramon.pantrymon.model.ChefShoppingProposal) -> Unit,
    onConfirmPrefs: (com.youramon.pantrymon.model.ChefPreferenceProposal) -> Unit,
    onDismissPrefs: (com.youramon.pantrymon.model.ChefPreferenceProposal) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (message.content.isNotBlank()) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = if (message.isUser) Alignment.CenterEnd else Alignment.CenterStart
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (message.isUser) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    contentColor = if (message.isUser) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.widthIn(max = 320.dp)
                ) {
                    if (message.isUser) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            message.attachedContext?.let { ctx ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Restaurant,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f),
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.chef_attached_context_title, ctx.title),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Text(
                                text = message.content,
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    } else {
                        MarkdownText(message.content, modifier = Modifier.padding(12.dp))
                    }
                }
            }
        }

        message.mealProposals.forEach { prop ->
            MealRecipeCard(
                proposal = prop,
                onAddMissingToShopping = { onAddMissingToShopping(prop) },
                onCookAndSendToFudAi = { deduct -> onCookAndSendToFudAi(prop, deduct) },
                onCopyText = { onCopyRecipe(prop) },
                isSaved = isRecipeSaved(prop),
                onSave = { onSaveRecipe(prop) },
                onDismiss = { onDismissMeal(prop) },
                onOpenFullscreen = { onOpenMealFullscreen(prop) }
            )
        }

        message.pantryProposals.forEach { prop ->
            PantryUpdateCard(
                proposal = prop,
                onConfirm = { onConfirmPantry(prop) },
                onDismiss = { onDismissPantry(prop) }
            )
        }

        message.shoppingProposals.forEach { prop ->
            ShoppingUpdateCard(
                proposal = prop,
                onConfirm = { onConfirmShopping(prop) },
                onDismiss = { onDismissShopping(prop) }
            )
        }

        message.preferenceProposals.forEach { prop ->
            PreferenceUpdateCard(
                proposal = prop,
                onConfirm = { onConfirmPrefs(prop) },
                onDismiss = { onDismissPrefs(prop) }
            )
        }
    }
}
