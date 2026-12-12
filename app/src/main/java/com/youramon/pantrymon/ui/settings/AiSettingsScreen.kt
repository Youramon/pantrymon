package com.youramon.pantrymon.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.youramon.pantrymon.AppContainer
import com.youramon.pantrymon.R
import com.youramon.pantrymon.model.AiProvider
import com.youramon.pantrymon.model.AiSettings

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AiSettingsScreen(
    container: AppContainer,
    onBack: () -> Unit
) {
    val vm: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory(container))
    val ui by vm.ui.collectAsState()

    var selectedProvider by remember { mutableStateOf(AiProvider.GEMINI) }
    var modelText by remember { mutableStateOf(AiProvider.GEMINI.defaultModel) }
    var baseUrlText by remember { mutableStateOf("") }
    var apiKeyText by remember { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }
    var initialized by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    val draftModels = remember { mutableStateMapOf<String, String>() }
    val draftBaseUrls = remember { mutableStateMapOf<String, String>() }
    val draftKeys = remember { mutableStateMapOf<String, String>() }

    LaunchedEffect(ui.loaded, ui.aiSettings) {
        if (ui.loaded && !initialized) {
            val s = ui.aiSettings
            selectedProvider = s.provider
            modelText = s.modelFor(s.provider)
            baseUrlText = s.customBaseUrls[s.provider.wireName].orEmpty()
            apiKeyText = vm.currentApiKey(s.provider)
            initialized = true
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.ai_settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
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
                        Text(stringResource(R.string.ai_provider_label), style = MaterialTheme.typography.titleMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AiProvider.entries.forEach { provider ->
                                FilterChip(
                                    selected = selectedProvider == provider,
                                    onClick = {
                                        if (provider != selectedProvider) {
                                            draftModels[selectedProvider.wireName] = modelText
                                            draftBaseUrls[selectedProvider.wireName] = baseUrlText
                                            draftKeys[selectedProvider.wireName] = apiKeyText

                                            selectedProvider = provider
                                            modelText = draftModels[provider.wireName]
                                                ?: ui.aiSettings.modelFor(provider)
                                            baseUrlText = draftBaseUrls[provider.wireName]
                                                ?: ui.aiSettings.customBaseUrls[provider.wireName].orEmpty()
                                            apiKeyText = draftKeys[provider.wireName]
                                                ?: vm.currentApiKey(provider)
                                        }
                                    },
                                    label = { Text(provider.displayName) }
                                )
                            }
                        }

                        OutlinedTextField(
                            value = modelText,
                            onValueChange = { modelText = it },
                            label = { Text(stringResource(R.string.ai_model_label)) },
                            placeholder = { Text(selectedProvider.defaultModel) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (selectedProvider.supportsCustomBaseUrl) {
                            OutlinedTextField(
                                value = baseUrlText,
                                onValueChange = { baseUrlText = it },
                                label = { Text(stringResource(R.string.ai_base_url_label)) },
                                placeholder = { Text(selectedProvider.defaultBaseUrl) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        OutlinedTextField(
                            value = apiKeyText,
                            onValueChange = { apiKeyText = it },
                            label = { Text(stringResource(R.string.ai_api_key_label, selectedProvider.displayName)) },
                            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showKey = !showKey }) {
                                    Icon(
                                        if (showKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                        contentDescription = null
                                    )
                                }
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Text(
                            text = stringResource(R.string.ai_key_storage_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    modelText = selectedProvider.defaultModel
                                    baseUrlText = ""
                                    draftModels[selectedProvider.wireName] = selectedProvider.defaultModel
                                    draftBaseUrls[selectedProvider.wireName] = ""
                                }
                            ) {
                                Text(stringResource(R.string.ai_reset_defaults))
                            }
                        }
                    }
                }
            }

            item {
                Button(
                    enabled = ui.loaded && !saving,
                    onClick = {
                        saving = true
                        val baseMap = ui.aiSettings.customBaseUrls.toMutableMap()
                        val cleanUrl = baseUrlText.trim()
                        if (selectedProvider.supportsCustomBaseUrl && cleanUrl.isNotEmpty()) {
                            baseMap[selectedProvider.wireName] = cleanUrl
                        } else {
                            baseMap.remove(selectedProvider.wireName)
                        }
                        val cleanModel = modelText.trim().ifEmpty { selectedProvider.defaultModel }
                        val modelMap = ui.aiSettings.customModels.toMutableMap()
                        modelMap[selectedProvider.wireName] = cleanModel
                        val nextSettings = AiSettings(
                            provider = selectedProvider,
                            model = cleanModel,
                            customModels = modelMap,
                            customBaseUrls = baseMap,
                            requestTimeoutSeconds = ui.aiSettings.requestTimeoutSeconds
                        )
                        vm.saveApiKey(selectedProvider, apiKeyText)
                        vm.saveAiSettings(nextSettings) {
                            onBack()
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.common_save), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
