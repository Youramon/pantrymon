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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.youramon.pantrymon.AppContainer
import com.youramon.pantrymon.R
import com.youramon.pantrymon.integration.rememberSpeechDictationLauncher
import com.youramon.pantrymon.model.ChefMessage
import com.youramon.pantrymon.ui.components.MarkdownText
import com.youramon.pantrymon.ui.components.activityLabel
import kotlinx.coroutines.launch
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChefScreen(
    container: AppContainer,
    initialPrompt: String? = null,
    onConsumeInitialPrompt: () -> Unit = {},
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(onClick = { speechLauncher.launch() }, enabled = !ui.sending) {
                        Icon(Icons.Filled.Mic, contentDescription = stringResource(R.string.pantry_action_voice))
                    }
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        placeholder = { Text(stringResource(R.string.chef_input_placeholder)) },
                        maxLines = 4,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(
                            onSend = {
                                if (input.isNotBlank() && !ui.sending) {
                                    val txt = input
                                    input = ""
                                    keyboard?.hide()
                                    vm.sendMessage(txt)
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
                            input = ""
                            keyboard?.hide()
                            vm.sendMessage(txt)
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
                        Text(
                            text = message.content,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(12.dp)
                        )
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
