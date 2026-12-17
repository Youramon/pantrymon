package com.youramon.pantrymon.ui.shopping

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Kitchen
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.youramon.pantrymon.AppContainer
import com.youramon.pantrymon.R
import com.youramon.pantrymon.integration.rememberSpeechDictationLauncher
import com.youramon.pantrymon.model.PantryCategory
import com.youramon.pantrymon.model.ShoppingItem
import com.youramon.pantrymon.ui.components.PillTag
import com.youramon.pantrymon.ui.components.labelRes
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ShoppingScreen(container: AppContainer) {
    val vm: ShoppingViewModel = viewModel(factory = ShoppingViewModel.Factory(container))
    val ui by vm.ui.collectAsState()
    val snackbarHost = remember { SnackbarHostState() }
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()

    var quickInput by remember { mutableStateOf("") }
    var showEditor by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<ShoppingItem?>(null) }

    val speechPrompt = stringResource(R.string.shopping_voice_prompt)
    val speechUnavailableMsg = stringResource(R.string.speech_unavailable)
    val speechLauncher = rememberSpeechDictationLauncher(
        prompt = speechPrompt,
        onTextRecognized = { recognized ->
            quickInput = recognized
            vm.parseWithAi(recognized)
            quickInput = ""
        },
        onUnavailable = {
            scope.launch { snackbarHost.showSnackbar(speechUnavailableMsg) }
        }
    )

    val errorString = ui.error ?: ui.errorRes?.let { stringResource(it) }
    LaunchedEffect(errorString) {
        if (!errorString.isNullOrBlank()) {
            snackbarHost.showSnackbar(errorString)
            vm.dismissError()
        }
    }

    val movedCount = ui.movedCountEvent
    val movedMsg = movedCount?.let { stringResource(R.string.shopping_moved_snackbar, it) }
    LaunchedEffect(movedCount) {
        if (movedMsg != null) {
            snackbarHost.showSnackbar(movedMsg)
            vm.consumeMovedEvent()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.shopping_title), fontWeight = FontWeight.Bold) },
                actions = {
                    if (ui.checkedCount > 0) {
                        IconButton(onClick = vm::clearChecked) {
                            Icon(Icons.Filled.DeleteSweep, contentDescription = stringResource(R.string.shopping_clear_checked))
                        }
                    }
                    IconButton(onClick = {
                        editingItem = null
                        showEditor = true
                    }) {
                        Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.shopping_editor_add_title))
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHost) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.testTag("quickAddCard")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = quickInput,
                            onValueChange = { quickInput = it },
                            placeholder = {
                                Text(
                                    stringResource(R.string.shopping_quick_add_placeholder),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    keyboard?.hide()
                                    if (quickInput.isNotBlank()) {
                                        vm.addQuickManual(quickInput)
                                        quickInput = ""
                                    }
                                }
                            ),
                            trailingIcon = {
                                if (ui.busy) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { speechLauncher.launch() },
                                enabled = !ui.busy
                            ) {
                                Icon(Icons.Filled.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.pantry_action_voice))
                            }
                            OutlinedButton(
                                onClick = {
                                    keyboard?.hide()
                                    val text = quickInput
                                    vm.parseWithAi(text)
                                    quickInput = ""
                                },
                                enabled = !ui.busy && quickInput.isNotBlank()
                            ) {
                                Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.shopping_ai_parse_action))
                            }
                            Button(
                                onClick = {
                                    keyboard?.hide()
                                    vm.addQuickManual(quickInput)
                                    quickInput = ""
                                },
                                enabled = quickInput.isNotBlank(),
                                modifier = Modifier.testTag("quickAddButton")
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.shopping_quick_add_action), maxLines = 1)
                            }
                        }
                    }
                }
            }

            if (ui.checkedCount > 0) {
                item {
                    Button(
                        onClick = vm::moveCheckedToPantry,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Kitchen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.shopping_move_checked_to_pantry, ui.checkedCount))
                    }
                }
            }

            val grouped = ui.uncheckedByCategory
            if (ui.items.isEmpty()) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.shopping_empty_title),
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = stringResource(R.string.shopping_empty_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                PantryCategory.entries.forEach { cat ->
                    val catItems = grouped[cat].orEmpty()
                    if (catItems.isNotEmpty()) {
                        item(key = "header-${cat.name}") {
                            Text(
                                text = stringResource(cat.labelRes),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        items(catItems, key = { it.id }) { item ->
                            ShoppingItemRow(
                                item = item,
                                onToggle = { vm.toggleChecked(item) },
                                onEdit = {
                                    editingItem = item
                                    showEditor = true
                                },
                                onDelete = { vm.deleteItem(item) }
                            )
                        }
                    }
                }

                val checked = ui.checkedItems
                if (checked.isNotEmpty()) {
                    item(key = "header-checked") {
                        Text(
                            text = stringResource(R.string.shopping_checked_section, checked.size),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                    items(checked, key = { it.id }) { item ->
                        ShoppingItemRow(
                            item = item,
                            onToggle = { vm.toggleChecked(item) },
                            onEdit = {
                                editingItem = item
                                showEditor = true
                            },
                            onDelete = { vm.deleteItem(item) }
                        )
                    }
                }
            }
        }
    }

    if (showEditor) {
        ShoppingItemEditorSheet(
            existing = editingItem,
            onSave = vm::saveItem,
            onSaveBatch = vm::addBatch,
            onDelete = editingItem?.let { target -> { vm.deleteItem(target) } },
            onDismiss = { showEditor = false }
        )
    }
}

@Composable
private fun ShoppingItemRow(
    item: ShoppingItem,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (item.checked) {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = item.checked, onCheckedChange = { onToggle() })
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleMedium,
                    textDecoration = if (item.checked) TextDecoration.LineThrough else TextDecoration.None,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    item.formattedQuantity()?.let { qty ->
                        Text(
                            text = qty,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    item.sourceRecipeTitle?.let { recipe ->
                        PillTag(
                            text = stringResource(R.string.shopping_for_recipe, recipe),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = stringResource(R.string.common_delete),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
