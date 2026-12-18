package com.youramon.pantrymon.ui.settings

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.youramon.pantrymon.AppContainer
import com.youramon.pantrymon.R
import com.youramon.pantrymon.model.ActivityLevel
import com.youramon.pantrymon.model.Gender
import com.youramon.pantrymon.model.NutritionProfile
import com.youramon.pantrymon.model.WeightGoal
import com.youramon.pantrymon.ui.components.PantrymonSwitch
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NutritionProfileScreen(
    container: AppContainer,
    onBack: () -> Unit
) {
    val vm: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory(container))
    val ui by vm.ui.collectAsState()
    var initialized by remember { mutableStateOf(false) }

    var draft by remember { mutableStateOf(NutritionProfile()) }
    var ageText by remember { mutableStateOf("28") }
    var heightText by remember { mutableStateOf("178") }
    var weightText by remember { mutableStateOf("75") }
    var bodyFatText by remember { mutableStateOf("") }
    var customCalText by remember { mutableStateOf("") }
    var customProText by remember { mutableStateOf("") }
    var customCarbText by remember { mutableStateOf("") }
    var customFatText by remember { mutableStateOf("") }
    var fiberText by remember { mutableStateOf("30") }
    var allergenInput by remember { mutableStateOf("") }

    LaunchedEffect(ui.loaded, ui.nutritionProfile) {
        if (ui.loaded && !initialized) {
            val p = ui.nutritionProfile
            draft = p
            ageText = p.age.toString()
            heightText = p.heightCm.roundToInt().toString()
            weightText = String.format(Locale.US, "%.1f", p.weightKg)
            bodyFatText = p.bodyFatPercentage?.let { String.format(Locale.US, "%.1f", it * 100.0) }.orEmpty()
            customCalText = p.customCalories?.toString().orEmpty()
            customProText = p.customProtein?.toString().orEmpty()
            customCarbText = p.customCarbs?.toString().orEmpty()
            customFatText = p.customFat?.toString().orEmpty()
            fiberText = p.fiberGoalGrams.roundToInt().toString()
            initialized = true
        }
    }

    val preview = draft.computeTargets(
        healthWeightKg = ui.healthState.bodyMetrics.weightKg,
        healthBodyFatFraction = ui.healthState.bodyMetrics.bodyFatFraction
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.nutrition_profile_title)) },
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
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.nutrition_preview_header),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${preview.calories} kcal · ${preview.protein}g P · ${preview.carbs}g C · ${preview.fat}g F",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(
                                R.string.nutrition_preview_bmr_tdee,
                                preview.bmr,
                                preview.tdee,
                                String.format(Locale.US, "%.1f", preview.effectiveWeightKg),
                                if (preview.usedKatchMcArdle) "Katch-McArdle" else "Mifflin-St Jeor"
                            ),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(stringResource(R.string.nutrition_body_section), style = MaterialTheme.typography.titleMedium)

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Gender.entries.forEach { g ->
                                val res = when (g) {
                                    Gender.MALE -> R.string.gender_male
                                    Gender.FEMALE -> R.string.gender_female
                                    Gender.OTHER -> R.string.gender_other
                                }
                                FilterChip(
                                    selected = draft.gender == g,
                                    onClick = { draft = draft.copy(gender = g) },
                                    label = { Text(stringResource(res)) }
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = ageText,
                                onValueChange = { raw ->
                                    ageText = raw
                                    raw.toIntOrNull()?.let { draft = draft.copy(age = it) }
                                },
                                label = { Text(stringResource(R.string.nutrition_age)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = heightText,
                                onValueChange = { raw ->
                                    heightText = raw
                                    raw.replace(',', '.').toDoubleOrNull()?.let { draft = draft.copy(heightCm = it) }
                                },
                                label = { Text(stringResource(R.string.nutrition_height_cm)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = weightText,
                                onValueChange = { raw ->
                                    weightText = raw
                                    raw.replace(',', '.').toDoubleOrNull()?.let { draft = draft.copy(weightKg = it) }
                                },
                                label = { Text(stringResource(R.string.nutrition_weight_kg)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = bodyFatText,
                                onValueChange = { raw ->
                                    bodyFatText = raw
                                    val pct = raw.replace(',', '.').toDoubleOrNull()?.let { it / 100.0 }
                                    draft = draft.copy(bodyFatPercentage = pct)
                                },
                                label = { Text(stringResource(R.string.nutrition_body_fat_pct)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.nutrition_use_hc_weight), fontWeight = FontWeight.Medium)
                                ui.healthState.bodyMetrics.weightKg?.let { hcKg ->
                                    Text(
                                        text = stringResource(R.string.nutrition_hc_weight_value, String.format(Locale.US, "%.1f", hcKg)),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            PantrymonSwitch(
                                checked = draft.useHealthConnectWeight,
                                onCheckedChange = { draft = draft.copy(useHealthConnectWeight = it) }
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.nutrition_use_activity), fontWeight = FontWeight.Medium)
                                Text(
                                    text = stringResource(R.string.nutrition_use_activity_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            PantrymonSwitch(
                                checked = draft.useActivityCalories,
                                onCheckedChange = { draft = draft.copy(useActivityCalories = it) }
                            )
                        }

                        Text(stringResource(R.string.nutrition_activity_title), fontWeight = FontWeight.Medium)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ActivityLevel.entries.forEach { level ->
                                val res = when (level) {
                                    ActivityLevel.SEDENTARY -> R.string.activity_sedentary
                                    ActivityLevel.LIGHT -> R.string.activity_light
                                    ActivityLevel.MODERATE -> R.string.activity_moderate
                                    ActivityLevel.ACTIVE -> R.string.activity_active
                                    ActivityLevel.VERY_ACTIVE -> R.string.activity_very_active
                                    ActivityLevel.EXTRA_ACTIVE -> R.string.activity_extra_active
                                }
                                FilterChip(
                                    selected = draft.activityLevel == level,
                                    onClick = { draft = draft.copy(activityLevel = level) },
                                    label = { Text(stringResource(res)) }
                                )
                            }
                        }

                        Text(stringResource(R.string.nutrition_goal_title), fontWeight = FontWeight.Medium)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            WeightGoal.entries.forEach { goal ->
                                val res = when (goal) {
                                    WeightGoal.LOSE_FAST -> R.string.goal_lose_fast
                                    WeightGoal.LOSE -> R.string.goal_lose
                                    WeightGoal.MAINTAIN -> R.string.goal_maintain
                                    WeightGoal.GAIN -> R.string.goal_gain
                                }
                                FilterChip(
                                    selected = draft.goal == goal,
                                    onClick = { draft = draft.copy(goal = goal) },
                                    label = { Text(stringResource(res)) }
                                )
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
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(stringResource(R.string.nutrition_overrides_title), style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(R.string.nutrition_overrides_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = customCalText,
                                onValueChange = { raw ->
                                    customCalText = raw
                                    draft = draft.copy(customCalories = raw.trim().toIntOrNull())
                                },
                                label = { Text("kcal") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = customProText,
                                onValueChange = { raw ->
                                    customProText = raw
                                    draft = draft.copy(customProtein = raw.trim().toIntOrNull())
                                },
                                label = { Text(stringResource(R.string.macro_protein_g)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = customCarbText,
                                onValueChange = { raw ->
                                    customCarbText = raw
                                    draft = draft.copy(customCarbs = raw.trim().toIntOrNull())
                                },
                                label = { Text(stringResource(R.string.macro_carbs_g)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = customFatText,
                                onValueChange = { raw ->
                                    customFatText = raw
                                    draft = draft.copy(customFat = raw.trim().toIntOrNull())
                                },
                                label = { Text(stringResource(R.string.macro_fat_g)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        OutlinedTextField(
                            value = fiberText,
                            onValueChange = { raw ->
                                fiberText = raw
                                raw.replace(',', '.').toDoubleOrNull()?.let {
                                    draft = draft.copy(fiberGoalGrams = it)
                                }
                            },
                            label = { Text(stringResource(R.string.nutrition_fiber_goal)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(stringResource(R.string.nutrition_allergens_title), style = MaterialTheme.typography.titleMedium)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = allergenInput,
                                onValueChange = { allergenInput = it },
                                placeholder = { Text(stringResource(R.string.nutrition_allergens_placeholder)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = {
                                    val clean = allergenInput.trim()
                                    if (clean.isNotEmpty() && draft.allergens.none { it.equals(clean, true) }) {
                                        draft = draft.copy(allergens = draft.allergens + clean)
                                    }
                                    allergenInput = ""
                                }),
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            IconButton(onClick = {
                                val clean = allergenInput.trim()
                                if (clean.isNotEmpty() && draft.allergens.none { it.equals(clean, true) }) {
                                    draft = draft.copy(allergens = draft.allergens + clean)
                                }
                                allergenInput = ""
                            }) {
                                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.common_add))
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            draft.allergens.forEach { allergen ->
                                InputChip(
                                    selected = true,
                                    onClick = {
                                        draft = draft.copy(allergens = draft.allergens.filterNot { it == allergen })
                                    },
                                    label = { Text(allergen) },
                                    trailingIcon = { Icon(Icons.Filled.Close, contentDescription = null) }
                                )
                            }
                        }
                    }
                }
            }

            item {
                Button(
                    enabled = ui.loaded,
                    onClick = {
                        vm.saveNutritionProfile(draft) {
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
