package com.youramon.pantrymon.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.ui.platform.testTag
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.youramon.pantrymon.AppContainer
import com.youramon.pantrymon.R
import com.youramon.pantrymon.model.CookingPreferences
import com.youramon.pantrymon.model.RecipeDetailLevel
import com.youramon.pantrymon.ui.components.PantrymonSwitch
import com.youramon.pantrymon.ui.components.subtitleRes
import com.youramon.pantrymon.ui.components.titleRes

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CookingPreferencesScreen(
    container: AppContainer,
    onBack: () -> Unit
) {
    val vm: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory(container))
    val ui by vm.ui.collectAsState()
    var initialized by remember { mutableStateOf(false) }

    var draft by remember { mutableStateOf(CookingPreferences()) }
    var customCuisine by remember { mutableStateOf("") }
    var customStyle by remember { mutableStateOf("") }
    var dislikeInput by remember { mutableStateOf("") }

    LaunchedEffect(ui.loaded, ui.cookingPreferences) {
        if (ui.loaded && !initialized) {
            draft = ui.cookingPreferences
            initialized = true
        }
    }

    fun toggleTag(existing: List<String>, tag: String): List<String> =
        if (existing.any { it.equals(tag, ignoreCase = true) }) {
            existing.filterNot { it.equals(tag, ignoreCase = true) }
        } else {
            existing + tag
        }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.cooking_prefs_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                }
            )
        }
    ) { padding ->
        if (!initialized) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
            item { com.youramon.pantrymon.ui.components.CostHintCard() }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(stringResource(R.string.cooking_detail_section_title), style = MaterialTheme.typography.titleMedium)
                        RecipeDetailLevel.entries.forEach { level ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = draft.recipeDetailLevel == level,
                                    onClick = { draft = draft.copy(recipeDetailLevel = level) }
                                )
                                Column {
                                    Text(stringResource(level.titleRes), fontWeight = FontWeight.Medium)
                                    Text(
                                        stringResource(level.subtitleRes),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(stringResource(R.string.cooking_cuisines_title), style = MaterialTheme.typography.titleMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            val allCuisines = (CookingPreferences.PresetCuisines + draft.preferredCuisines).distinctBy { it.lowercase() }
                            allCuisines.forEach { cuisine ->
                                FilterChip(
                                    selected = draft.preferredCuisines.any { it.equals(cuisine, ignoreCase = true) },
                                    onClick = {
                                        draft = draft.copy(preferredCuisines = toggleTag(draft.preferredCuisines, cuisine))
                                    },
                                    label = { Text(cuisine) }
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = customCuisine,
                                onValueChange = { customCuisine = it },
                                placeholder = { Text(stringResource(R.string.cooking_cuisines_add_placeholder)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = {
                                    val clean = customCuisine.trim()
                                    if (clean.isNotEmpty()) {
                                        draft = draft.copy(preferredCuisines = CookingPreferences.cleanTags(draft.preferredCuisines + clean))
                                    }
                                    customCuisine = ""
                                }),
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            IconButton(onClick = {
                                val clean = customCuisine.trim()
                                if (clean.isNotEmpty()) {
                                    draft = draft.copy(preferredCuisines = CookingPreferences.cleanTags(draft.preferredCuisines + clean))
                                }
                                customCuisine = ""
                            }) {
                                Icon(Icons.Filled.Add, contentDescription = null)
                            }
                        }
                    }
                }
            }

            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(stringResource(R.string.cooking_styles_title), style = MaterialTheme.typography.titleMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            val allStyles = (CookingPreferences.PresetFlavorStyles + draft.flavorAndStyleTags).distinctBy { it.lowercase() }
                            allStyles.forEach { style ->
                                FilterChip(
                                    selected = draft.flavorAndStyleTags.any { it.equals(style, ignoreCase = true) },
                                    onClick = {
                                        draft = draft.copy(flavorAndStyleTags = toggleTag(draft.flavorAndStyleTags, style))
                                    },
                                    label = { Text(style) }
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = customStyle,
                                onValueChange = { customStyle = it },
                                placeholder = { Text(stringResource(R.string.cooking_styles_add_placeholder)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            IconButton(onClick = {
                                val clean = customStyle.trim()
                                if (clean.isNotEmpty()) {
                                    draft = draft.copy(flavorAndStyleTags = CookingPreferences.cleanTags(draft.flavorAndStyleTags + clean))
                                }
                                customStyle = ""
                            }) {
                                Icon(Icons.Filled.Add, contentDescription = null)
                            }
                        }
                    }
                }
            }

            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(stringResource(R.string.cooking_dislikes_title), style = MaterialTheme.typography.titleMedium)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = dislikeInput,
                                onValueChange = { dislikeInput = it },
                                placeholder = { Text(stringResource(R.string.cooking_dislikes_placeholder)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            IconButton(onClick = {
                                val clean = dislikeInput.trim()
                                if (clean.isNotEmpty()) {
                                    draft = draft.copy(dislikedIngredients = CookingPreferences.cleanTags(draft.dislikedIngredients + clean))
                                }
                                dislikeInput = ""
                            }) {
                                Icon(Icons.Filled.Add, contentDescription = null)
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            draft.dislikedIngredients.forEach { item ->
                                InputChip(
                                    selected = true,
                                    onClick = {
                                        draft = draft.copy(dislikedIngredients = draft.dislikedIngredients.filterNot { it == item })
                                    },
                                    label = { Text(item) },
                                    trailingIcon = { Icon(Icons.Filled.Close, contentDescription = null) }
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.cooking_variety_title), fontWeight = FontWeight.Medium)
                                Text(
                                    stringResource(R.string.cooking_variety_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            PantrymonSwitch(
                                checked = draft.varietyPreference,
                                onCheckedChange = { draft = draft.copy(varietyPreference = it) }
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.cooking_servings_title), fontWeight = FontWeight.Medium)
                                Text(
                                    stringResource(R.string.cooking_servings_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            OutlinedButton(
                                onClick = { draft = draft.copy(defaultServings = (draft.defaultServings - 1).coerceAtLeast(1)) },
                                modifier = Modifier.testTag("servingsMinus")
                            ) { Text("−") }
                            Text("${draft.defaultServings}", modifier = Modifier.padding(horizontal = 12.dp).testTag("servingsValue"), fontWeight = FontWeight.SemiBold)
                            OutlinedButton(
                                onClick = { draft = draft.copy(defaultServings = (draft.defaultServings + 1).coerceAtMost(10)) },
                                modifier = Modifier.testTag("servingsPlus")
                            ) { Text("+") }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.cooking_eating_out_title), fontWeight = FontWeight.Medium)
                                Text(
                                    stringResource(R.string.cooking_eating_out_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            PantrymonSwitch(
                                checked = draft.includeEatingOut,
                                onCheckedChange = { draft = draft.copy(includeEatingOut = it) },
                                modifier = Modifier.testTag("eatingOutSwitch")
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.cooking_pantry_only_title), fontWeight = FontWeight.Medium)
                                Text(
                                    stringResource(R.string.cooking_pantry_only_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            PantrymonSwitch(
                                checked = draft.pantryOnlyMode,
                                onCheckedChange = { draft = draft.copy(pantryOnlyMode = it) },
                                modifier = Modifier.testTag("pantryOnlySwitch")
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.cooking_pantry_limit_title), fontWeight = FontWeight.Medium)
                                Text(
                                    stringResource(R.string.cooking_pantry_limit_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            PantrymonSwitch(
                                checked = draft.maxPantryItemsForAi != null,
                                onCheckedChange = { enabled ->
                                    draft = draft.copy(
                                        maxPantryItemsForAi = if (enabled) {
                                            draft.maxPantryItemsForAi ?: CookingPreferences.DEFAULT_PANTRY_ITEMS_LIMIT
                                        } else {
                                            null
                                        }
                                    )
                                },
                                modifier = Modifier.testTag("pantryLimitSwitch")
                            )
                        }
                        draft.maxPantryItemsForAi?.let { currentLimit ->
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = stringResource(R.string.cooking_pantry_limit_count_label, currentLimit),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    CookingPreferences.PresetPantryItemLimits.forEach { preset ->
                                        FilterChip(
                                            selected = currentLimit == preset,
                                            onClick = { draft = draft.copy(maxPantryItemsForAi = preset) },
                                            label = { Text("$preset") }
                                        )
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedButton(
                                        onClick = {
                                            draft = draft.copy(
                                                maxPantryItemsForAi = (currentLimit - 5).coerceAtLeast(
                                                    CookingPreferences.MIN_PANTRY_ITEMS_LIMIT
                                                )
                                            )
                                        },
                                        modifier = Modifier.testTag("pantryLimitMinus")
                                    ) { Text("−") }
                                    Text(
                                        text = "$currentLimit",
                                        modifier = Modifier
                                            .padding(horizontal = 12.dp)
                                            .testTag("pantryLimitValue"),
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    OutlinedButton(
                                        onClick = {
                                            draft = draft.copy(
                                                maxPantryItemsForAi = (currentLimit + 5).coerceAtMost(
                                                    CookingPreferences.MAX_PANTRY_ITEMS_LIMIT
                                                )
                                            )
                                        },
                                        modifier = Modifier.testTag("pantryLimitPlus")
                                    ) { Text("+") }
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.cooking_estimate_piece_weights_title), fontWeight = FontWeight.Medium)
                                Text(
                                    stringResource(R.string.cooking_estimate_piece_weights_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            PantrymonSwitch(
                                checked = draft.estimatePieceWeights,
                                onCheckedChange = { draft = draft.copy(estimatePieceWeights = it) },
                                modifier = Modifier.testTag("estimatePieceWeightsSwitch")
                            )
                        }
                        OutlinedTextField(
                            value = draft.notes,
                            onValueChange = { draft = draft.copy(notes = it) },
                            label = { Text(stringResource(R.string.cooking_notes_title)) },
                            placeholder = { Text(stringResource(R.string.cooking_notes_placeholder)) },
                            maxLines = 4,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            item {
                Button(
                    enabled = ui.loaded,
                    onClick = {
                        vm.saveCookingPreferences(draft) {
                            onBack()
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.common_save))
                }
            }
            }
        }
    }
}
