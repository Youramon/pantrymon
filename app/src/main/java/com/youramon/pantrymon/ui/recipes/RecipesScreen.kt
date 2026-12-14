package com.youramon.pantrymon.ui.recipes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.youramon.pantrymon.AppContainer
import com.youramon.pantrymon.R
import com.youramon.pantrymon.model.SavedRecipe
import com.youramon.pantrymon.ui.components.PillTag
import com.youramon.pantrymon.ui.components.RecipeExportTarget
import com.youramon.pantrymon.ui.components.labelRes
import com.youramon.pantrymon.ui.components.rememberRecipeExporter
import com.youramon.pantrymon.ui.theme.PantryColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipesScreen(
    container: AppContainer,
    onOpenRecipe: (UUID) -> Unit,
    onBack: () -> Unit
) {
    val vm: RecipesViewModel = viewModel(factory = RecipesViewModel.Factory(container))
    val ui by vm.ui.collectAsState()
    val exporter = rememberRecipeExporter()
    var query by rememberSaveable { mutableStateOf("") }
    val shown = ui.matching(query)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.planner_favorites_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
                actions = {
                    if (ui.recipes.isNotEmpty()) {
                        IconButton(onClick = {
                            exporter.export(RecipeExportTarget.JSON_FILE, ui.recipes.map { it.toChefMealProposal() })
                        }) {
                            Icon(Icons.Filled.SaveAlt, contentDescription = stringResource(R.string.recipes_export_all))
                        }
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (ui.recipes.isNotEmpty()) {
                item(key = "search") {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text(stringResource(R.string.recipes_search)) },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            if (ui.loaded && shown.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = stringResource(
                            if (ui.recipes.isEmpty()) R.string.planner_no_favorites else R.string.recipes_no_match
                        ),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )
                }
            }
            items(shown, key = { it.id }) { recipe ->
                RecipeCard(recipe, onClick = { onOpenRecipe(recipe.id) })
            }
        }
    }
}

@Composable
private fun RecipeCard(recipe: SavedRecipe, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(recipe.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            RecipeFacts(recipe)
            Text(
                text = cookedLabel(recipe),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RecipeFacts(recipe: SavedRecipe) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        PillTag(stringResource(recipe.preferredSlotType.labelRes), MaterialTheme.colorScheme.primary)
        recipe.prepTimeMinutes?.let {
            PillTag(stringResource(R.string.chef_meal_prep_minutes, it), MaterialTheme.colorScheme.onSurfaceVariant)
        }
        PillTag("${recipe.calories} kcal", PantryColors.MacroCalorie)
        PillTag("${recipe.protein.roundToInt()}g P", PantryColors.MacroProtein)
        PillTag("${recipe.carbs.roundToInt()}g C", PantryColors.MacroCarbs)
        PillTag("${recipe.fat.roundToInt()}g F", PantryColors.MacroFat)
    }
}

@Composable
internal fun cookedLabel(recipe: SavedRecipe): String {
    val last = recipe.lastCookedAtEpochMs ?: return stringResource(R.string.recipes_never_cooked)
    val date = Instant.ofEpochMilli(last).atZone(ZoneId.systemDefault()).toLocalDate()
        .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault()))
    return stringResource(R.string.recipes_times_cooked, recipe.timesCooked, date)
}
