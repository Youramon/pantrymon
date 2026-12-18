package com.youramon.pantrymon.ui.settings

import android.content.ClipData
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.ui.platform.toClipEntry
import androidx.lifecycle.viewmodel.compose.viewModel
import com.youramon.pantrymon.AppContainer
import com.youramon.pantrymon.R
import com.youramon.pantrymon.ui.components.PantrymonSwitch
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncSettingsScreen(container: AppContainer, onBack: () -> Unit) {
    val vm: SyncSettingsViewModel = viewModel(factory = SyncSettingsViewModel.Factory(container))
    val ui by vm.ui.collectAsState()
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()

    var joinCode by remember { mutableStateOf("") }
    var joinInvalid by remember { mutableStateOf(false) }
    var serverUrl by remember { mutableStateOf("") }
    var peerInput by remember { mutableStateOf("") }
    LaunchedEffect(ui.prefs.serverUrl) { serverUrl = ui.prefs.serverUrl }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_sync_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    stringResource(R.string.settings_sync_info),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            item {
                SyncCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.settings_sync_enable), modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        PantrymonSwitch(
                            checked = ui.prefs.enabled,
                            onCheckedChange = vm::setEnabled,
                            modifier = Modifier.testTag("syncSwitch")
                        )
                    }
                }
            }
            item {
                SyncCard {
                    Text(stringResource(R.string.settings_sync_household_title), style = MaterialTheme.typography.titleMedium)
                    val code = ui.householdCode
                    if (code == null) {
                        Button(onClick = vm::createHousehold, modifier = Modifier.testTag("createHousehold")) {
                            Text(stringResource(R.string.settings_sync_create))
                        }
                        OutlinedTextField(
                            value = joinCode,
                            onValueChange = { joinCode = it; joinInvalid = false },
                            label = { Text(stringResource(R.string.settings_sync_join_hint)) },
                            isError = joinInvalid,
                            supportingText = if (joinInvalid) ({ Text(stringResource(R.string.settings_sync_code_invalid)) }) else null,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedButton(onClick = { joinInvalid = !vm.joinHousehold(joinCode) }, enabled = joinCode.isNotBlank()) {
                            Text(stringResource(R.string.settings_sync_join))
                        }
                    } else {
                        Text(
                            stringResource(R.string.settings_sync_code_label, code),
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.testTag("householdCode")
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                scope.launch { clipboard.setClipEntry(ClipData.newPlainText("Pantrymon", code).toClipEntry()) }
                            }) { Text(stringResource(R.string.settings_sync_copy)) }
                            OutlinedButton(onClick = {
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, context.getString(R.string.settings_sync_share_text, code))
                                }
                                context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }) { Text(stringResource(R.string.settings_sync_share)) }
                            TextButton(onClick = vm::leaveHousehold) { Text(stringResource(R.string.settings_sync_leave)) }
                        }
                    }
                }
            }
            item {
                SyncCard {
                    OutlinedTextField(
                        value = serverUrl,
                        onValueChange = { serverUrl = it },
                        label = { Text(stringResource(R.string.settings_sync_server_label)) },
                        placeholder = { Text(stringResource(R.string.settings_sync_server_hint)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(onClick = { vm.saveServerUrl(serverUrl) }) { Text(stringResource(R.string.settings_sync_save)) }
                }
            }
            item {
                SyncCard {
                    Text(stringResource(R.string.settings_sync_peers_title), style = MaterialTheme.typography.titleMedium)
                    ui.prefs.manualPeers.forEach { url ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(url, modifier = Modifier.weight(1f))
                            IconButton(onClick = { vm.removePeer(url) }) {
                                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.settings_sync_remove_peer))
                            }
                        }
                    }
                    OutlinedTextField(
                        value = peerInput,
                        onValueChange = { peerInput = it },
                        placeholder = { Text(stringResource(R.string.settings_sync_peer_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(onClick = { vm.addPeer(peerInput); peerInput = "" }, enabled = peerInput.isNotBlank()) {
                        Text(stringResource(R.string.settings_sync_peer_add))
                    }
                }
            }
            item {
                SyncCard {
                    val last = ui.status.lastSyncAtMs
                    Text(
                        if (last == null) stringResource(R.string.settings_sync_status_never)
                        else stringResource(R.string.settings_sync_status_last, DateFormat.getDateTimeInstance().format(Date(last)))
                    )
                    Text(stringResource(R.string.settings_sync_status_peers, ui.status.peersFound))
                    ui.status.lastError?.let {
                        Text(stringResource(R.string.settings_sync_status_error, it), color = MaterialTheme.colorScheme.error)
                    }
                    Button(onClick = vm::syncNow, enabled = ui.prefs.enabled && ui.householdCode != null) {
                        Text(stringResource(R.string.settings_sync_now))
                    }
                }
            }
        }
    }
}

@Composable
private fun SyncCard(content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            content()
        }
    }
}
