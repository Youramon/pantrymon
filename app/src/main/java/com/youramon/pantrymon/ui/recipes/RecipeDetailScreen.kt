package com.youramon.pantrymon.ui.recipes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddShoppingCart
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.youramon.pantrymon.AppContainer
import com.youramon.pantrymon.R
import com.youramon.pantrymon.integration.FudAiHandoff
import com.youramon.pantrymon.model.SavedRecipe
import com.youramon.pantrymon.ui.components.RecipeExportButton
import com.youramon.pantrymon.ui.components.rememberInlineMarkdown
import com.youramon.pantrymon.ui.components.rememberRecipeExporter
import com.youramon.pantrymon.ui.theme.PantryColors
import java.text.NumberFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipeDetailScreen(
    container: AppContainer,
    recipeId: String,
    onAskChefWithContext: (com.youramon.pantrymon.model.ChefRecipeContext) -> Unit = {},
    onBack: () -> Unit
) {
    val vm: RecipesViewModel = viewModel(factory = RecipesViewModel.Factory(container))
    val ui by vm.ui.collectAsState()
    val snackbarHost = remember { SnackbarHostState() }
    val exporter = rememberRecipeExporter()
    var confirmDelete by remember { mutableStateOf(false) }
    val recipe = ui.recipes.firstOrNull { it.id.toString() == recipeId }

    // Deleted here or elsewhere.
    LaunchedEffect(ui.loaded, recipe == null) {
        if (ui.loaded && recipe == null) onBack()
    }
    LaunchedEffect(ui.message) {
        val text = ui.message ?: return@LaunchedEffect
        snackbarHost.showSnackbar(text)
        vm.consumeMessage()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
                actions = {
                    if (recipe != null) {
                        IconButton(
                            onClick = {
                                onAskChefWithContext(
                                    com.youramon.pantrymon.model.ChefRecipeContext.fromSavedRecipe(recipe)
                                )
                            }
                        ) {
                            Icon(
                                imageVector = androidx.compose.material.icons.Icons.AutoMirrored.Filled.Chat,
                                contentDescription = stringResource(R.string.planner_ask_in_chef)
                            )
                        }
                        RecipeExportButton(
                            iconOnly = true,
                            onExport = { target -> exporter.export(target, listOf(recipe.toChefMealProposal())) }
                        )
                        IconButton(onClick = { confirmDelete = true }) {
                            Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.common_delete))
                        }
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHost) }
    ) { padding ->
        if (recipe != null) {
            RecipeDetail(recipe, ui, vm, Modifier.padding(padding))
        }
    }

    if (confirmDelete && recipe != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            text = { Text(stringResource(R.string.recipes_delete_confirm, recipe.title)) },
            confirmButton = {
                Button(onClick = {
                    confirmDelete = false
                    vm.delete(recipe)
                }) { Text(stringResource(R.string.common_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.common_cancel)) }
            }
        )
    }

    if (ui.pendingManualDeductions.isNotEmpty()) {
        com.youramon.pantrymon.ui.components.PantryMismatchDeductDialog(
            items = ui.pendingManualDeductions,
            onConfirm = vm::applyManualDeductions,
            onDismiss = vm::dismissManualDeductions
        )
    }
}

@Composable
private fun RecipeDetail(recipe: SavedRecipe, ui: RecipesUiState, vm: RecipesViewModel, modifier: Modifier) {
    val context = LocalContext.current
    var servings by rememberSaveable(recipe.id) { mutableDoubleStateOf(recipe.servings) }
    var deductPantry by rememberSaveable { mutableStateOf(true) }
    val fudAiInstalled = remember { FudAiHandoff.isInstalled(context) }
    var sendToFudAi by rememberSaveable { mutableStateOf(true) }
    val missing = remember(recipe, ui.pantry, servings) { ui.missingFor(recipe, servings) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(recipe.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        if (recipe.summary.isNotBlank()) {
            Text(
                text = rememberInlineMarkdown(recipe.summary),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(stringResource(R.string.recipes_per_serving), style = MaterialTheme.typography.labelMedium)
        RecipeFacts(recipe)
        Text(
            text = cookedLabel(recipe),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        HorizontalDivider()

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(
                    R.string.recipes_servings,
                    NumberFormat.getInstance(Locale.getDefault()).format(servings)
                ),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { servings = maxOf(1.0, servings - 1.0) }, enabled = servings > 1.0) {
                Icon(Icons.Filled.Remove, contentDescription = stringResource(R.string.recipes_fewer_servings))
            }
            IconButton(onClick = { servings = minOf(20.0, servings + 1.0) }, enabled = servings < 20.0) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.recipes_more_servings))
            }
        }

        Text(
            text = stringResource(R.string.planner_ingredients_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            recipe.ingredients.forEach {
                Text("• ${it.formattedSummary(servings)}", style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (recipe.ingredients.isNotEmpty()) {
            if (missing.isEmpty()) {
                Text(
                    text = stringResource(R.string.recipes_all_in_pantry),
                    style = MaterialTheme.typography.bodyMedium,
                    color = PantryColors.FreshGreen
                )
            } else {
                Text(
                    text = stringResource(R.string.recipes_missing, missing.joinToString(", ") { it.name }),
                    style = MaterialTheme.typography.bodyMedium,
                    color = PantryColors.ExpiringAmber
                )
                OutlinedButton(
                    onClick = { vm.addMissingToShopping(recipe, missing) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.AddShoppingCart, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.recipes_add_missing, missing.size))
                }
            }
        }

        Text(
            text = stringResource(R.string.planner_steps_on_demand_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )
        if (recipe.instructions.isNotEmpty()) {
            recipe.instructions.forEachIndexed { index, step ->
                Text(
                    rememberInlineMarkdown(step, prefix = "${index + 1}. "),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else {
            OutlinedButton(
                onClick = { vm.generateInstructions(recipe) },
                enabled = !ui.loadingInstructions,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (ui.loadingInstructions) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    stringResource(
                        if (ui.loadingInstructions) R.string.planner_generating_steps else R.string.planner_generate_steps
                    )
                )
            }
        }
        HorizontalDivider()

        Column {
            Option(stringResource(R.string.chef_deduct_pantry_checkbox), deductPantry) { deductPantry = it }
            if (fudAiInstalled) {
                Option(stringResource(R.string.recipes_send_fudai), sendToFudAi) { sendToFudAi = it }
            }
        }
        Button(
            onClick = { vm.cook(context, recipe, servings, deductPantry, fudAiInstalled && sendToFudAi) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Filled.Restaurant, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.recipes_cook))
        }
    }
}

@Composable
private fun Option(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
    ) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}
