package com.youramon.pantrymon.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Countertops
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.youramon.pantrymon.AppContainer
import com.youramon.pantrymon.BuildConfig
import com.youramon.pantrymon.R
import com.youramon.pantrymon.integration.HealthConnectAvailability
import com.youramon.pantrymon.model.KitchenEquipment
import com.youramon.pantrymon.model.StoveHeatScale
import com.youramon.pantrymon.model.ThemeMode
import com.youramon.pantrymon.ui.components.PillTag
import com.youramon.pantrymon.ui.components.kitchenExtraApplianceLabelRes
import com.youramon.pantrymon.ui.components.labelRes
import com.youramon.pantrymon.ui.theme.PantryColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    container: AppContainer,
    onOpenNutritionProfile: () -> Unit,
    onOpenCookingPreferences: () -> Unit,
    onOpenKitchenEquipment: () -> Unit,
    onOpenSync: () -> Unit,
    onOpenAiSettings: () -> Unit,
    onOpenRecipes: () -> Unit
) {
    val vm: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory(container))
    val ui by vm.ui.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHost = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        vm.refreshHealthConnect()
    }

    val hcPermissionLauncher = rememberLauncherForActivityResult(
        contract = container.healthConnectManager.permissionRequestContract()
    ) {
        vm.refreshHealthConnect()
    }

    val backupExportSuccess = stringResource(R.string.backup_export_success)
    val backupExportFailed = stringResource(R.string.backup_export_failed)
    val backupImportSuccess = stringResource(R.string.backup_import_success)
    val backupImportFailed = stringResource(R.string.backup_import_failed)

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = runCatching {
                val payload = vm.buildBackupJson()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(payload.toByteArray(Charsets.UTF_8))
                    } ?: error("Output stream unavailable")
                }
            }.isSuccess
            snackbarHost.showSnackbar(if (ok) backupExportSuccess else backupExportFailed)
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = runCatching {
                val raw = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        input.readBytes().toString(Charsets.UTF_8)
                    } ?: error("Input stream unavailable")
                }
                vm.restoreFromBackupJson(raw).getOrThrow()
            }
            snackbarHost.showSnackbar(if (result.isSuccess) backupImportSuccess else backupImportFailed)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title), fontWeight = FontWeight.Bold) }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHost) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Filled.Favorite, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text(stringResource(R.string.settings_hc_title), style = MaterialTheme.typography.titleMedium)
                            }
                            if (ui.healthState.loading) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            } else {
                                IconButton(onClick = vm::refreshHealthConnect, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.common_refresh))
                                }
                            }
                        }

                        when (ui.healthState.availability) {
                            HealthConnectAvailability.AVAILABLE -> {
                                val connected = ui.healthState.isConnected
                                PillTag(
                                    text = stringResource(
                                        if (connected) R.string.settings_hc_connected else R.string.settings_hc_not_connected
                                    ),
                                    color = if (connected) PantryColors.FreshGreen else PantryColors.ExpiringAmber
                                )
                                if (connected) {
                                    val summary = ui.healthState.todaySummary
                                    Text(
                                        text = stringResource(
                                            R.string.settings_hc_today_preview,
                                            summary.calories.roundToInt(),
                                            summary.protein.roundToInt(),
                                            summary.carbs.roundToInt(),
                                            summary.fat.roundToInt(),
                                            summary.mealCount
                                        ),
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    val activityText = when {
                                        !ui.healthState.hasActivityRead -> stringResource(R.string.settings_hc_activity_missing)
                                        else -> ui.healthState.todayActivity.activeCalories?.let {
                                            stringResource(R.string.activity_burned, it.roundToInt())
                                        }
                                    }
                                    activityText?.let {
                                        Text(
                                            text = it,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    ui.healthState.bodyMetrics.weightKg?.let { wt ->
                                        Text(
                                            text = stringResource(
                                                R.string.settings_hc_weight_preview,
                                                String.format(Locale.US, "%.1f", wt)
                                            ),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                } else {
                                    Text(
                                        text = stringResource(R.string.settings_hc_subtitle),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = {
                                        hcPermissionLauncher.launch(container.healthConnectManager.connectPermissions)
                                    }) {
                                        Text(
                                            stringResource(
                                                if (connected) R.string.settings_hc_permissions else R.string.settings_hc_connect
                                            )
                                        )
                                    }
                                    if (connected) {
                                        OutlinedButton(onClick = {
                                            runCatching {
                                                context.startActivity(container.healthConnectManager.managePermissionsIntent())
                                            }
                                        }) {
                                            Text(stringResource(R.string.settings_hc_manage))
                                        }
                                    }
                                }
                            }
                            HealthConnectAvailability.UPDATE_REQUIRED -> {
                                Text(
                                    text = stringResource(R.string.settings_hc_update_required),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                OutlinedButton(onClick = {
                                    runCatching { context.startActivity(container.healthConnectManager.playStoreIntent()) }
                                }) {
                                    Text(stringResource(R.string.settings_hc_open_store))
                                }
                            }
                            HealthConnectAvailability.UNAVAILABLE -> {
                                Text(
                                    text = stringResource(R.string.settings_hc_unavailable),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            item {
                SettingsNavCard(
                    icon = Icons.AutoMirrored.Filled.MenuBook,
                    title = stringResource(R.string.planner_favorites_title),
                    subtitle = stringResource(R.string.settings_recipes_subtitle),
                    onClick = onOpenRecipes
                )
            }

            item {
                SettingsNavCard(
                    icon = Icons.Filled.Person,
                    title = stringResource(R.string.settings_nutrition_title),
                    subtitle = stringResource(
                        R.string.settings_nutrition_subtitle,
                        ui.computedTargets.calories,
                        ui.computedTargets.protein,
                        ui.computedTargets.carbs,
                        ui.computedTargets.fat
                    ),
                    onClick = onOpenNutritionProfile
                )
            }

            item {
                SettingsNavCard(
                    icon = Icons.Filled.Restaurant,
                    title = stringResource(R.string.settings_cooking_title),
                    subtitle = stringResource(R.string.settings_cooking_subtitle),
                    onClick = onOpenCookingPreferences
                )
            }

            item {
                SettingsNavCard(
                    icon = Icons.Filled.Countertops,
                    title = stringResource(R.string.settings_kitchen_title),
                    subtitle = kitchenEquipmentSummary(ui.cookingPreferences.kitchenEquipment),
                    onClick = onOpenKitchenEquipment
                )
            }

            item {
                SettingsNavCard(
                    icon = Icons.Filled.Sync,
                    title = stringResource(R.string.settings_sync_title),
                    subtitle = stringResource(R.string.settings_sync_subtitle),
                    onClick = onOpenSync
                )
            }

            item {
                val keyBadge = if (ui.hasApiKeyForSelected) {
                    stringResource(R.string.settings_ai_key_set)
                } else {
                    stringResource(R.string.settings_ai_key_missing)
                }
                SettingsNavCard(
                    icon = Icons.Filled.AutoAwesome,
                    title = stringResource(R.string.settings_ai_title),
                    subtitle = "${ui.aiSettings.provider.displayName} · ${ui.aiSettings.effectiveModel()} ($keyBadge)",
                    onClick = onOpenAiSettings
                )
            }

            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(stringResource(R.string.settings_theme_title), style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ThemeMode.entries.forEach { mode ->
                                val labelRes = when (mode) {
                                    ThemeMode.SYSTEM -> R.string.theme_system
                                    ThemeMode.LIGHT -> R.string.theme_light
                                    ThemeMode.DARK -> R.string.theme_dark
                                }
                                FilterChip(
                                    selected = ui.themeMode == mode,
                                    onClick = { vm.setThemeMode(mode) },
                                    label = { Text(stringResource(labelRes)) }
                                )
                            }
                        }
                        ThemeColorPicker(selected = ui.themeColor, onSelect = vm::setThemeColor)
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
                        Text(stringResource(R.string.settings_language_title), style = MaterialTheme.typography.titleMedium)
                        AppLanguageChips()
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
                        Text(stringResource(R.string.settings_backup_title), style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(R.string.settings_backup_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { exportLauncher.launch("pantrymon-backup.json") },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.backup_export_btn))
                            }
                            OutlinedButton(
                                onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.backup_import_btn))
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Image(
                        painter = painterResource(R.drawable.app_logo),
                        contentDescription = stringResource(R.string.app_logo_desc),
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = stringResource(R.string.settings_about_version, BuildConfig.VERSION_NAME),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun kitchenEquipmentSummary(equipment: KitchenEquipment): String {
    if (!equipment.isConfigured) {
        return stringResource(R.string.settings_kitchen_subtitle_empty)
    }
    val parts = buildList {
        if (equipment.hasStove) {
            val scaleLabel = when (equipment.stoveHeatScale) {
                StoveHeatScale.UNSPECIFIED -> null
                StoveHeatScale.CUSTOM -> equipment.stoveCustomHeatScale.trim().takeIf { it.isNotEmpty() }
                else -> equipment.stoveHeatScale.labelRes?.let { stringResource(it) }
            }
            val burners = buildList {
                if (equipment.stoveLargeBurners > 0) {
                    add(stringResource(R.string.kitchen_summary_burners_large, equipment.stoveLargeBurners))
                }
                if (equipment.stoveMediumBurners > 0) {
                    add(stringResource(R.string.kitchen_summary_burners_medium, equipment.stoveMediumBurners))
                }
                if (equipment.stoveSmallBurners > 0) {
                    add(stringResource(R.string.kitchen_summary_burners_small, equipment.stoveSmallBurners))
                }
            }
            val details = listOfNotNull(scaleLabel) + burners
            val stoveBase = stringResource(R.string.kitchen_summary_stove)
            add(if (details.isEmpty()) stoveBase else "$stoveBase (${details.joinToString(", ")})")
        }
        if (equipment.hasOven) add(stringResource(R.string.kitchen_oven_title))
        if (equipment.hasAirfryer) add(stringResource(R.string.kitchen_summary_airfryer))
        if (equipment.hasMicrowave) add(stringResource(R.string.kitchen_microwave_title))
        equipment.otherAppliances.forEach { key ->
            val label = kitchenExtraApplianceLabelRes(key)?.let { stringResource(it) } ?: key
            add(label)
        }
    }
    if (parts.isNotEmpty()) return parts.joinToString(" · ")
    return equipment.notes.trim().ifEmpty { stringResource(R.string.settings_kitchen_subtitle_empty) }
}

@Composable
private fun SettingsNavCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        }
    }
}
