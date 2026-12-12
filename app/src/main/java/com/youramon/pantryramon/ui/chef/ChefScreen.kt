package com.youramon.pantryramon.ui.chef

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.youramon.pantryramon.AppContainer
import com.youramon.pantryramon.R
import com.youramon.pantryramon.model.NutritionGapSummary
import com.youramon.pantryramon.model.NutritionProfile
import com.youramon.pantryramon.model.PantryFreshness
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChefScreen(
    container: AppContainer,
    initialPrompt: String? = null,
    onConsumeInitialPrompt: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val profile by container.settingsStore.nutritionProfile.collectAsState(initial = NutritionProfile())
    val hcState by container.healthConnectManager.state.collectAsState()
    val pantryItems by container.pantryRepository.items.collectAsState(initial = emptyList())

    LaunchedEffect(Unit) {
        container.healthConnectManager.refresh()
    }

    val targets = profile.computeTargets(
        healthWeightKg = hcState.bodyMetrics.weightKg,
        healthBodyFatFraction = hcState.bodyMetrics.bodyFatFraction
    )
    val gap = NutritionGapSummary(targets = targets, consumed = hcState.todaySummary)
    val expiringCount = pantryItems.count {
        val f = it.freshness()
        f == PantryFreshness.EXPIRED || f == PantryFreshness.EXPIRING_SOON
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.chef_title), fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = { scope.launch { container.healthConnectManager.refresh() } }) {
                        Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.common_refresh))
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
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.chef_today_gaps_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(
                                R.string.chef_today_gaps_macros,
                                gap.remainingCalories,
                                gap.remainingProtein,
                                gap.remainingCarbs,
                                gap.remainingFat
                            ),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = stringResource(R.string.chef_pantry_summary, pantryItems.size, expiringCount),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            if (!initialPrompt.isNullOrBlank()) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(initialPrompt, style = MaterialTheme.typography.bodyMedium)
                            onConsumeInitialPrompt()
                        }
                    }
                }
            }

            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = stringResource(R.string.chef_m2_placeholder_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
