package com.youramon.pantrymon.ui.pantry

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RestaurantMenu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.youramon.pantrymon.AppContainer
import com.youramon.pantrymon.R
import com.youramon.pantrymon.integration.rememberSpeechDictationLauncher
import com.youramon.pantrymon.model.PantryFreshness
import com.youramon.pantrymon.model.PantryItem
import com.youramon.pantrymon.model.PantryLocation
import com.youramon.pantrymon.ui.components.PillTag
import com.youramon.pantrymon.ui.components.icon
import com.youramon.pantrymon.ui.components.labelRes
import com.youramon.pantrymon.ui.theme.PantryColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class CameraAction {
    BARCODE,
    PHOTO
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantryScreen(
    container: AppContainer,
    onAskChef: (String) -> Unit
) {
    val vm: PantryViewModel = viewModel(factory = PantryViewModel.Factory(container))
    val ui by vm.ui.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val snackbarHost = remember { SnackbarHostState() }

    var quickText by remember { mutableStateOf("") }
    var showBarcodeDialog by remember { mutableStateOf(false) }
    var showPhotoSourceDialog by remember { mutableStateOf(false) }
    var showCameraCapture by remember { mutableStateOf(false) }
    var showEditor by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<PantryItem?>(null) }
    var pendingCameraAction by remember { mutableStateOf<CameraAction?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }

    val speechPrompt = stringResource(R.string.pantry_voice_prompt)
    val speechUnavailableMsg = stringResource(R.string.speech_unavailable)
    val speechLauncher = rememberSpeechDictationLauncher(
        prompt = speechPrompt,
        onTextRecognized = { recognized ->
            quickText = recognized
            vm.parseText(recognized)
        },
        onUnavailable = {
            scope.launch { snackbarHost.showSnackbar(speechUnavailableMsg) }
        }
    )

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingCameraAction
        pendingCameraAction = null
        if (granted) {
            when (action) {
                CameraAction.BARCODE -> showBarcodeDialog = true
                CameraAction.PHOTO -> showCameraCapture = true
                null -> Unit
            }
        }
    }

    fun runWithCameraPermission(action: CameraAction) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            when (action) {
                CameraAction.BARCODE -> showBarcodeDialog = true
                CameraAction.PHOTO -> showCameraCapture = true
            }
        } else {
            pendingCameraAction = action
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(3)
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val bytes = withContext(Dispatchers.IO) {
                    uris.mapNotNull { uri ->
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    }
                }
                if (bytes.isNotEmpty()) vm.parseImages(bytes)
            }
        }
    }

    val errorString = ui.error ?: ui.errorRes?.let { stringResource(it) }
    LaunchedEffect(errorString) {
        if (!errorString.isNullOrBlank()) {
            snackbarHost.showSnackbar(errorString)
            vm.dismissError()
        }
    }

    val cookExpiringPrompt = stringResource(R.string.pantry_ask_chef_expiring_prompt)
    val cookNowPrompt = stringResource(R.string.pantry_ask_chef_prompt)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.pantry_title), fontWeight = FontWeight.Bold) },
                actions = {
                    if (ui.items.isNotEmpty()) {
                        IconButton(onClick = { onAskChef(cookNowPrompt) }) {
                            Icon(Icons.Filled.RestaurantMenu, contentDescription = stringResource(R.string.pantry_cook_now))
                        }
                        IconButton(onClick = { showClearConfirm = true }) {
                            Icon(Icons.Filled.DeleteSweep, contentDescription = stringResource(R.string.pantry_clear_all))
                        }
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.pantry_quick_add_title),
                            style = MaterialTheme.typography.titleMedium
                        )
                        OutlinedTextField(
                            value = quickText,
                            onValueChange = { quickText = it },
                            placeholder = { Text(stringResource(R.string.pantry_quick_add_placeholder)) },
                            maxLines = 3,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(
                                onSend = {
                                    keyboard?.hide()
                                    vm.parseText(quickText)
                                }
                            ),
                            trailingIcon = {
                                if (ui.busy) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                } else if (quickText.isNotBlank()) {
                                    IconButton(onClick = {
                                        keyboard?.hide()
                                        vm.parseText(quickText)
                                    }) {
                                        Icon(Icons.Filled.AutoAwesome, contentDescription = stringResource(R.string.pantry_parse_action))
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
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
                                onClick = { runWithCameraPermission(CameraAction.BARCODE) },
                                enabled = !ui.busy
                            ) {
                                Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.pantry_action_barcode))
                            }
                            OutlinedButton(
                                onClick = { showPhotoSourceDialog = true },
                                enabled = !ui.busy
                            ) {
                                Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.pantry_action_photo))
                            }
                            Button(
                                onClick = {
                                    editingItem = null
                                    showEditor = true
                                },
                                enabled = !ui.busy
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.pantry_action_manual))
                            }
                        }
                    }
                }
            }

            if (ui.expiringCount > 0) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = PantryColors.ExpiringAmber.copy(alpha = 0.14f)
                        ),
                        modifier = Modifier.clickable { onAskChef(cookExpiringPrompt) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                Icons.Filled.Warning,
                                contentDescription = null,
                                tint = PantryColors.ExpiringAmber
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.pantry_expiring_banner_title, ui.expiringCount),
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = stringResource(R.string.pantry_expiring_banner_subtitle),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            if (ui.items.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = ui.searchQuery,
                            onValueChange = vm::setSearchQuery,
                            placeholder = { Text(stringResource(R.string.pantry_search_placeholder)) },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            trailingIcon = {
                                if (ui.searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { vm.setSearchQuery("") }) {
                                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.common_close))
                                    }
                                }
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = ui.filter == PantryFilter.ALL,
                                onClick = { vm.setFilter(PantryFilter.ALL) },
                                label = { Text(stringResource(R.string.pantry_filter_all, ui.items.size)) }
                            )
                            FilterChip(
                                selected = ui.filter == PantryFilter.FRIDGE,
                                onClick = { vm.setFilter(PantryFilter.FRIDGE) },
                                label = { Text(stringResource(PantryLocation.FRIDGE.labelRes)) }
                            )
                            FilterChip(
                                selected = ui.filter == PantryFilter.FREEZER,
                                onClick = { vm.setFilter(PantryFilter.FREEZER) },
                                label = { Text(stringResource(PantryLocation.FREEZER.labelRes)) }
                            )
                            FilterChip(
                                selected = ui.filter == PantryFilter.PANTRY,
                                onClick = { vm.setFilter(PantryFilter.PANTRY) },
                                label = { Text(stringResource(PantryLocation.PANTRY.labelRes)) }
                            )
                            if (ui.expiringCount > 0) {
                                FilterChip(
                                    selected = ui.filter == PantryFilter.EXPIRING,
                                    onClick = { vm.setFilter(PantryFilter.EXPIRING) },
                                    label = { Text(stringResource(R.string.pantry_filter_expiring, ui.expiringCount)) }
                                )
                            }
                        }
                    }
                }
            }

            val visible = ui.filteredItems
            if (visible.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(
                                    if (ui.items.isEmpty()) R.string.pantry_empty_title else R.string.pantry_no_matches
                                ),
                                style = MaterialTheme.typography.titleMedium
                            )
                            if (ui.items.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.pantry_empty_subtitle),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            } else {
                items(visible, key = { it.id }) { item ->
                    PantryItemRow(
                        item = item,
                        onClick = {
                            editingItem = item
                            showEditor = true
                        },
                        onStepDown = { vm.stepQuantity(item, -1) },
                        onStepUp = { vm.stepQuantity(item, +1) },
                        onDelete = { vm.deleteItem(item) }
                    )
                }
            }
        }
    }

    ui.pendingDrafts?.let { drafts ->
        PantryDraftReviewSheet(
            drafts = drafts,
            onToggleSelected = vm::toggleDraftSelected,
            onUpdateDraft = vm::updateDraft,
            onConfirm = {
                vm.confirmDrafts()
                quickText = ""
            },
            onDismiss = vm::dismissDrafts
        )
    }

    if (showEditor) {
        PantryItemEditorSheet(
            existing = editingItem,
            onSave = vm::saveItem,
            onSaveBatch = vm::addBatch,
            onDelete = editingItem?.let { target -> { vm.deleteItem(target) } },
            onDismiss = { showEditor = false }
        )
    }

    if (showBarcodeDialog) {
        BarcodeScannerDialog(
            onBarcodeDetected = { barcode ->
                showBarcodeDialog = false
                vm.lookupBarcode(barcode)
            },
            onDismiss = { showBarcodeDialog = false }
        )
    }

    if (showCameraCapture) {
        CameraCaptureDialog(
            onCaptured = { bytes ->
                showCameraCapture = false
                vm.parseImages(listOf(bytes))
            },
            onDismiss = { showCameraCapture = false }
        )
    }

    if (showPhotoSourceDialog) {
        AlertDialog(
            onDismissRequest = { showPhotoSourceDialog = false },
            title = { Text(stringResource(R.string.pantry_photo_dialog_title)) },
            text = { Text(stringResource(R.string.pantry_photo_dialog_message)) },
            confirmButton = {
                TextButton(onClick = {
                    showPhotoSourceDialog = false
                    runWithCameraPermission(CameraAction.PHOTO)
                }) {
                    Text(stringResource(R.string.pantry_photo_take))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showPhotoSourceDialog = false
                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) {
                    Text(stringResource(R.string.pantry_photo_gallery))
                }
            }
        )
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text(stringResource(R.string.pantry_clear_dialog_title)) },
            text = { Text(stringResource(R.string.pantry_clear_dialog_message)) },
            confirmButton = {
                TextButton(onClick = {
                    showClearConfirm = false
                    vm.clearAll()
                }) {
                    Text(stringResource(R.string.common_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }
}

@Composable
private fun PantryItemRow(
    item: PantryItem,
    onClick: () -> Unit,
    onStepDown: () -> Unit,
    onStepUp: () -> Unit,
    onDelete: () -> Unit
) {
    val freshness = item.freshness()
    val daysLeft = item.daysUntilExpiry()

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = item.location.icon,
                contentDescription = stringResource(item.location.labelRes),
                tint = MaterialTheme.colorScheme.primary
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(item.category.labelRes),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (daysLeft != null) {
                        val badgeColor = when (freshness) {
                            PantryFreshness.EXPIRED -> PantryColors.ExpiredRed
                            PantryFreshness.EXPIRING_SOON -> PantryColors.ExpiringAmber
                            PantryFreshness.FRESH -> PantryColors.FreshGreen
                            PantryFreshness.NONE -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        val badgeText = when {
                            daysLeft < 0L -> stringResource(R.string.pantry_badge_expired)
                            daysLeft == 0L -> stringResource(R.string.pantry_badge_expires_today)
                            daysLeft <= 3L -> stringResource(R.string.pantry_badge_expires_in_days, daysLeft)
                            else -> stringResource(R.string.pantry_badge_fresh_days, daysLeft)
                        }
                        Text(
                            text = "· $badgeText",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = badgeColor,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            if (item.quantity != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onStepDown, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Filled.Remove, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    Text(
                        text = item.formattedQuantity().orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    IconButton(onClick = onStepUp, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                }
            }

            IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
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
