package com.youramon.pantrymon.ui.chef

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddShoppingCart
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Kitchen
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.youramon.pantrymon.R
import com.youramon.pantrymon.model.ChefMealProposal
import com.youramon.pantrymon.model.ProposalStatus
import com.youramon.pantrymon.ui.components.PillTag
import com.youramon.pantrymon.ui.components.RecipeExportButton
import com.youramon.pantrymon.ui.components.rememberInlineMarkdown
import com.youramon.pantrymon.ui.components.rememberRecipeExporter
import com.youramon.pantrymon.ui.theme.PantryColors
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChefRecipeFullscreenDialog(
    proposal: ChefMealProposal,
    isSaved: Boolean,
    snackbarMessage: String?,
    onConsumeSnackbar: () -> Unit,
    onClose: () -> Unit,
    onAddMissingToShopping: () -> Unit,
    onCookAndSendToFudAi: (deductPantry: Boolean) -> Unit,
    onCopyText: () -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit
) {
    var deductPantry by remember(proposal.id) { mutableStateOf(proposal.pantryIngredients.isNotEmpty()) }
    val exporter = rememberRecipeExporter()
    val snackbarHost = remember { SnackbarHostState() }
    val scrollState = rememberScrollState()

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage ?: return@LaunchedEffect
        snackbarHost.showSnackbar(msg)
        onConsumeSnackbar()
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .testTag("chefRecipeFullscreen"),
            snackbarHost = { SnackbarHost(snackbarHost) },
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.chef_recipe_card_title),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onClose) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(R.string.common_close)
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = onSave) {
                            Icon(
                                imageVector = if (isSaved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                contentDescription = stringResource(
                                    if (isSaved) R.string.recipe_saved else R.string.recipe_save
                                ),
                                tint = if (isSaved) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                        RecipeExportButton(
                            iconOnly = true,
                            onExport = { target -> exporter.export(target, listOf(proposal)) }
                        )
                        IconButton(onClick = onCopyText) {
                            Icon(
                                imageVector = Icons.Filled.ContentCopy,
                                contentDescription = stringResource(R.string.chef_copy_recipe)
                            )
                        }
                    }
                )
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(scrollState)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = proposal.name,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (proposal.servings.toDouble() > 0.0) {
                        val servingsLabel = NumberFormat.getInstance(Locale.getDefault())
                            .format(proposal.servings)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Restaurant,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = stringResource(R.string.recipes_servings, servingsLabel),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    proposal.prepTimeMinutes?.takeIf { it.toDouble() > 0.0 }?.let { mins ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Schedule,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = stringResource(R.string.chef_meal_prep_minutes, mins.toDouble().roundToInt()),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                val hasMacros = (proposal.calories?.toDouble() ?: 0.0) > 0.0 ||
                    (proposal.protein?.toDouble() ?: 0.0) > 0.0 ||
                    (proposal.carbs?.toDouble() ?: 0.0) > 0.0 ||
                    (proposal.fat?.toDouble() ?: 0.0) > 0.0 ||
                    (proposal.fiber?.toDouble() ?: 0.0) > 0.0
                if (hasMacros) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        proposal.calories?.takeIf { it.toDouble() > 0.0 }?.let {
                            PillTag("${it.toDouble().roundToInt()} kcal", PantryColors.MacroCalorie)
                        }
                        proposal.protein?.takeIf { it.toDouble() > 0.0 }?.let {
                            PillTag("${it.toDouble().roundToInt()}g P", PantryColors.MacroProtein)
                        }
                        proposal.carbs?.takeIf { it.toDouble() > 0.0 }?.let {
                            PillTag("${it.toDouble().roundToInt()}g C", PantryColors.MacroCarbs)
                        }
                        proposal.fat?.takeIf { it.toDouble() > 0.0 }?.let {
                            PillTag("${it.toDouble().roundToInt()}g F", PantryColors.MacroFat)
                        }
                        proposal.fiber?.takeIf { it.toDouble() > 0.0 }?.let {
                            PillTag(
                                stringResource(R.string.chef_meal_fiber, it.toDouble().roundToInt()),
                                PantryColors.FreshGreen
                            )
                        }
                    }
                }

                proposal.whyItFits?.takeIf { it.isNotBlank() }?.let { reason ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = rememberInlineMarkdown(reason),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }

                if (proposal.pantryIngredients.isNotEmpty() || proposal.missingIngredients.isNotEmpty()) {
                    HorizontalDivider()
                    Text(
                        text = stringResource(R.string.planner_ingredients_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )

                    if (proposal.pantryIngredients.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Kitchen,
                                    contentDescription = null,
                                    tint = PantryColors.FreshGreen,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = stringResource(R.string.chef_meal_from_pantry),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = PantryColors.FreshGreen
                                )
                            }
                            proposal.pantryIngredients.forEach { ing ->
                                Text(
                                    text = "• ${ing.formattedSummary()}",
                                    style = MaterialTheme.typography.bodyLarge
                                )
                            }
                        }
                    }

                    if (proposal.missingIngredients.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ShoppingCart,
                                    contentDescription = null,
                                    tint = PantryColors.ExpiringAmber,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = stringResource(R.string.chef_meal_missing),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = PantryColors.ExpiringAmber
                                )
                            }
                            proposal.missingIngredients.forEach { ing ->
                                Text(
                                    text = "• ${ing.formattedSummary()}",
                                    style = MaterialTheme.typography.bodyLarge
                                )
                            }
                            if (proposal.missingAddedToShopping) {
                                Spacer(Modifier.height(2.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.CheckCircle,
                                        contentDescription = null,
                                        tint = PantryColors.FreshGreen,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.chef_missing_added_badge),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = PantryColors.FreshGreen
                                    )
                                }
                            } else if (proposal.status == ProposalStatus.PENDING) {
                                Spacer(Modifier.height(4.dp))
                                OutlinedButton(
                                    onClick = onAddMissingToShopping,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.AddShoppingCart,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.chef_add_missing_to_shopping))
                                }
                            }
                        }
                    }
                }

                if (proposal.instructions.isNotEmpty()) {
                    HorizontalDivider()
                    Text(
                        text = stringResource(R.string.chef_steps_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        proposal.instructions.forEachIndexed { idx, step ->
                            Text(
                                text = rememberInlineMarkdown(step, prefix = "${idx + 1}. "),
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                }

                HorizontalDivider()

                when (proposal.status) {
                    ProposalStatus.PENDING -> {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (proposal.pantryIngredients.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { deductPantry = !deductPantry },
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = deductPantry,
                                        onCheckedChange = { deductPantry = it }
                                    )
                                    Text(
                                        text = stringResource(R.string.chef_deduct_pantry_checkbox),
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    onClick = { onCookAndSendToFudAi(deductPantry) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Send,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.chef_cook_send_fudai))
                                }
                                TextButton(onClick = onDismiss) {
                                    Text(stringResource(R.string.common_dismiss))
                                }
                            }
                        }
                    }
                    ProposalStatus.APPLIED -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = PantryColors.FreshGreen,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(
                                    if (proposal.deductedFromPantry) {
                                        R.string.chef_meal_applied_deducted
                                    } else {
                                        R.string.chef_meal_applied
                                    }
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                color = PantryColors.FreshGreen
                            )
                        }
                    }
                    ProposalStatus.DISMISSED -> {
                        Text(
                            text = stringResource(R.string.chef_proposal_dismissed),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
