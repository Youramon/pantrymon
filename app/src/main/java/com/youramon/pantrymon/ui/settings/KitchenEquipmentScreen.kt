package com.youramon.pantrymon.ui.settings

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.youramon.pantrymon.AppContainer
import com.youramon.pantrymon.R
import com.youramon.pantrymon.model.CookingPreferences
import com.youramon.pantrymon.model.KitchenEquipment
import com.youramon.pantrymon.model.StoveHeatScale
import com.youramon.pantrymon.model.StoveType
import com.youramon.pantrymon.ui.components.PantrymonSwitch
import com.youramon.pantrymon.ui.components.kitchenExtraApplianceLabelRes
import com.youramon.pantrymon.ui.components.labelRes

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun KitchenEquipmentScreen(
    container: AppContainer,
    onBack: () -> Unit
) {
    val vm: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory(container))
    val ui by vm.ui.collectAsState()
    var initialized by remember { mutableStateOf(false) }

    var draft by remember { mutableStateOf(KitchenEquipment()) }
    var customApplianceInput by remember { mutableStateOf("") }

    LaunchedEffect(ui.loaded, ui.cookingPreferences) {
        if (ui.loaded && !initialized) {
            draft = ui.cookingPreferences.kitchenEquipment
            initialized = true
        }
    }

    fun toggleExtra(key: String) {
        val current = draft.otherAppliances
        val next = if (current.any { it.equals(key, ignoreCase = true) }) {
            current.filterNot { it.equals(key, ignoreCase = true) }
        } else {
            current + key
        }
        draft = draft.copy(otherAppliances = CookingPreferences.cleanTags(next))
    }

    fun addCustomExtra() {
        val clean = customApplianceInput.trim()
        if (clean.isNotEmpty()) {
            draft = draft.copy(
                otherAppliances = CookingPreferences.cleanTags(draft.otherAppliances + clean)
            )
        }
        customApplianceInput = ""
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.kitchen_equipment_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.common_back)
                        )
                    }
                },
                actions = {
                    if (initialized && draft.isConfigured) {
                        TextButton(onClick = { draft = KitchenEquipment() }) {
                            Text(stringResource(R.string.kitchen_reset))
                        }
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
                Text(
                    text = stringResource(R.string.kitchen_optional_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { draft = draft.copy(hasStove = !draft.hasStove) },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    stringResource(R.string.kitchen_stove_title),
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    stringResource(R.string.kitchen_stove_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            PantrymonSwitch(
                                checked = draft.hasStove,
                                onCheckedChange = { draft = draft.copy(hasStove = it) },
                                modifier = Modifier.testTag("stoveSwitch")
                            )
                        }

                        if (draft.hasStove) {
                            HorizontalDivider()

                            Text(
                                stringResource(R.string.kitchen_stove_type_title),
                                style = MaterialTheme.typography.labelLarge
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                StoveType.entries.forEach { type ->
                                    val res = type.labelRes ?: return@forEach
                                    FilterChip(
                                        selected = draft.stoveType == type,
                                        onClick = {
                                            draft = draft.copy(
                                                stoveType = if (draft.stoveType == type) StoveType.UNSPECIFIED else type
                                            )
                                        },
                                        label = { Text(stringResource(res)) }
                                    )
                                }
                            }

                            Text(
                                stringResource(R.string.kitchen_stove_scale_title),
                                style = MaterialTheme.typography.labelLarge
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                StoveHeatScale.entries.forEach { scale ->
                                    val res = scale.labelRes ?: return@forEach
                                    FilterChip(
                                        selected = draft.stoveHeatScale == scale,
                                        onClick = {
                                            draft = draft.copy(
                                                stoveHeatScale = if (draft.stoveHeatScale == scale) StoveHeatScale.UNSPECIFIED else scale
                                            )
                                        },
                                        label = { Text(stringResource(res)) }
                                    )
                                }
                            }

                            if (draft.stoveHeatScale == StoveHeatScale.CUSTOM) {
                                OutlinedTextField(
                                    value = draft.stoveCustomHeatScale,
                                    onValueChange = { draft = draft.copy(stoveCustomHeatScale = it) },
                                    placeholder = { Text(stringResource(R.string.kitchen_stove_scale_custom_placeholder)) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            Text(
                                stringResource(R.string.kitchen_burners_title),
                                style = MaterialTheme.typography.labelLarge
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                BurnerPresetChip(
                                    label = stringResource(R.string.kitchen_burners_preset_2l_2s),
                                    selected = draft.stoveLargeBurners == 2 &&
                                        draft.stoveMediumBurners == 0 &&
                                        draft.stoveSmallBurners == 2,
                                    onClick = {
                                        draft = draft.copy(
                                            stoveLargeBurners = 2,
                                            stoveMediumBurners = 0,
                                            stoveSmallBurners = 2
                                        )
                                    }
                                )
                                BurnerPresetChip(
                                    label = stringResource(R.string.kitchen_burners_preset_1l_2m_1s),
                                    selected = draft.stoveLargeBurners == 1 &&
                                        draft.stoveMediumBurners == 2 &&
                                        draft.stoveSmallBurners == 1,
                                    onClick = {
                                        draft = draft.copy(
                                            stoveLargeBurners = 1,
                                            stoveMediumBurners = 2,
                                            stoveSmallBurners = 1
                                        )
                                    }
                                )
                                BurnerPresetChip(
                                    label = stringResource(R.string.kitchen_burners_preset_1l_1s),
                                    selected = draft.stoveLargeBurners == 1 &&
                                        draft.stoveMediumBurners == 0 &&
                                        draft.stoveSmallBurners == 1,
                                    onClick = {
                                        draft = draft.copy(
                                            stoveLargeBurners = 1,
                                            stoveMediumBurners = 0,
                                            stoveSmallBurners = 1
                                        )
                                    }
                                )
                            }

                            BurnerCountRow(
                                label = stringResource(R.string.kitchen_burners_large),
                                count = draft.stoveLargeBurners,
                                onChange = { draft = draft.copy(stoveLargeBurners = it) }
                            )
                            BurnerCountRow(
                                label = stringResource(R.string.kitchen_burners_medium),
                                count = draft.stoveMediumBurners,
                                onChange = { draft = draft.copy(stoveMediumBurners = it) }
                            )
                            BurnerCountRow(
                                label = stringResource(R.string.kitchen_burners_small),
                                count = draft.stoveSmallBurners,
                                onChange = { draft = draft.copy(stoveSmallBurners = it) }
                            )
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
                        Text(
                            stringResource(R.string.kitchen_core_appliances_title),
                            style = MaterialTheme.typography.titleMedium
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { draft = draft.copy(hasOven = !draft.hasOven) },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.kitchen_oven_title),
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(12.dp))
                            PantrymonSwitch(
                                checked = draft.hasOven,
                                onCheckedChange = { draft = draft.copy(hasOven = it) },
                                modifier = Modifier.testTag("ovenSwitch")
                            )
                        }
                        if (draft.hasOven) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilterChip(
                                    selected = draft.ovenHasConvection,
                                    onClick = { draft = draft.copy(ovenHasConvection = !draft.ovenHasConvection) },
                                    label = { Text(stringResource(R.string.kitchen_oven_convection)) }
                                )
                                FilterChip(
                                    selected = draft.ovenHasGrill,
                                    onClick = { draft = draft.copy(ovenHasGrill = !draft.ovenHasGrill) },
                                    label = { Text(stringResource(R.string.kitchen_oven_grill)) }
                                )
                            }
                        }

                        HorizontalDivider()

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { draft = draft.copy(hasAirfryer = !draft.hasAirfryer) },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.kitchen_airfryer_title),
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(12.dp))
                            PantrymonSwitch(
                                checked = draft.hasAirfryer,
                                onCheckedChange = { draft = draft.copy(hasAirfryer = it) },
                                modifier = Modifier.testTag("airfryerSwitch")
                            )
                        }

                        HorizontalDivider()

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { draft = draft.copy(hasMicrowave = !draft.hasMicrowave) },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.kitchen_microwave_title),
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(12.dp))
                            PantrymonSwitch(
                                checked = draft.hasMicrowave,
                                onCheckedChange = { draft = draft.copy(hasMicrowave = it) },
                                modifier = Modifier.testTag("microwaveSwitch")
                            )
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
                        Text(
                            stringResource(R.string.kitchen_other_appliances_title),
                            style = MaterialTheme.typography.titleMedium
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            KitchenEquipment.PresetExtraAppliances.forEach { key ->
                                val labelRes = kitchenExtraApplianceLabelRes(key) ?: return@forEach
                                FilterChip(
                                    selected = draft.otherAppliances.any { it.equals(key, ignoreCase = true) },
                                    onClick = { toggleExtra(key) },
                                    label = { Text(stringResource(labelRes)) }
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = customApplianceInput,
                                onValueChange = { customApplianceInput = it },
                                placeholder = { Text(stringResource(R.string.kitchen_other_add_placeholder)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { addCustomExtra() }),
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            IconButton(onClick = ::addCustomExtra) {
                                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.common_add))
                            }
                        }

                        val customEntries = draft.otherAppliances.filter { entry ->
                            KitchenEquipment.PresetExtraAppliances.none { it.equals(entry, ignoreCase = true) }
                        }
                        if (customEntries.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                customEntries.forEach { item ->
                                    InputChip(
                                        selected = true,
                                        onClick = {
                                            draft = draft.copy(
                                                otherAppliances = draft.otherAppliances.filterNot { it == item }
                                            )
                                        },
                                        label = { Text(item) },
                                        trailingIcon = { Icon(Icons.Filled.Close, contentDescription = null) }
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
                        OutlinedTextField(
                            value = draft.notes,
                            onValueChange = { draft = draft.copy(notes = it) },
                            label = { Text(stringResource(R.string.kitchen_notes_title)) },
                            placeholder = { Text(stringResource(R.string.kitchen_notes_placeholder)) },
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
                        vm.saveKitchenEquipment(draft) {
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

@Composable
private fun BurnerPresetChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) }
    )
}

@Composable
private fun BurnerCountRow(
    label: String,
    count: Int,
    onChange: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = { onChange((count - 1).coerceAtLeast(0)) },
                enabled = count > 0,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    Icons.Filled.Remove,
                    contentDescription = stringResource(R.string.kitchen_burners_decrease),
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(28.dp)
            )
            IconButton(
                onClick = { onChange((count + 1).coerceAtMost(6)) },
                enabled = count < 6,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    Icons.Filled.Add,
                    contentDescription = stringResource(R.string.kitchen_burners_increase),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
