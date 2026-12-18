package com.youramon.pantrymon.ui.chef

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddShoppingCart
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Kitchen
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.youramon.pantrymon.R
import com.youramon.pantrymon.model.ChefMealProposal
import com.youramon.pantrymon.model.ChefPantryProposal
import com.youramon.pantrymon.model.ChefPreferenceProposal
import com.youramon.pantrymon.model.ChefShoppingProposal
import com.youramon.pantrymon.model.PantryUnits
import com.youramon.pantrymon.model.ProposalStatus
import com.youramon.pantrymon.ui.components.PillTag
import com.youramon.pantrymon.ui.components.RecipeExportButton
import com.youramon.pantrymon.ui.components.rememberInlineMarkdown
import com.youramon.pantrymon.ui.components.rememberRecipeExporter
import com.youramon.pantrymon.ui.components.titleRes
import com.youramon.pantrymon.ui.theme.PantryColors
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MealRecipeCard(
    proposal: ChefMealProposal,
    onAddMissingToShopping: () -> Unit,
    onCookAndSendToFudAi: (deductPantry: Boolean) -> Unit,
    onCopyText: () -> Unit,
    isSaved: Boolean,
    /** Saves the recipe, or opens it if it [isSaved] already. */
    onSave: () -> Unit,
    onDismiss: () -> Unit,
    onOpenFullscreen: () -> Unit = {}
) {
    var deductPantry by remember(proposal.id) { mutableStateOf(proposal.pantryIngredients.isNotEmpty()) }
    val exporter = rememberRecipeExporter()
    var stepsExpanded by remember(proposal.id) { mutableStateOf(proposal.instructions.size <= 4) }

    Card(
        onClick = onOpenFullscreen,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("chefMealCard")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Filled.Restaurant,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.chef_recipe_card_title),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    proposal.prepTimeMinutes?.let { mins ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Filled.Schedule,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = stringResource(R.string.chef_meal_prep_minutes, mins),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(
                        onClick = onOpenFullscreen,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.OpenInFull,
                            contentDescription = stringResource(R.string.chef_recipe_fullscreen_open),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Text(
                text = proposal.name,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PillTag("${proposal.calories} kcal", PantryColors.MacroCalorie)
                PillTag("${proposal.protein.roundToInt()}g P", PantryColors.MacroProtein)
                PillTag("${proposal.carbs.roundToInt()}g C", PantryColors.MacroCarbs)
                PillTag("${proposal.fat.roundToInt()}g F", PantryColors.MacroFat)
                proposal.fiber?.takeIf { it > 0.0 }?.let { fib ->
                    PillTag(
                        stringResource(R.string.chef_meal_fiber, fib.roundToInt()),
                        MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            proposal.whyItFits?.takeIf { it.isNotBlank() }?.let { why ->
                Text(
                    text = rememberInlineMarkdown(why),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (proposal.pantryIngredients.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.chef_meal_from_pantry),
                    style = MaterialTheme.typography.labelLarge,
                    color = PantryColors.FreshGreen
                )
                proposal.pantryIngredients.forEach { ing ->
                    Text("• ${ing.formattedSummary()}", style = MaterialTheme.typography.bodyMedium)
                }
            }

            if (proposal.missingIngredients.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.chef_meal_missing),
                    style = MaterialTheme.typography.labelLarge,
                    color = PantryColors.ExpiringAmber
                )
                proposal.missingIngredients.forEach { ing ->
                    Text("• ${ing.formattedSummary()}", style = MaterialTheme.typography.bodyMedium)
                }
                if (proposal.missingAddedToShopping) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = PantryColors.FreshGreen,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.chef_missing_added_badge),
                            style = MaterialTheme.typography.labelMedium,
                            color = PantryColors.FreshGreen
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = onAddMissingToShopping,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.AddShoppingCart, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.chef_add_missing_to_shopping))
                    }
                }
            }

            if (proposal.instructions.isNotEmpty()) {
                TextButton(onClick = { stepsExpanded = !stepsExpanded }) {
                    Icon(
                        if (stepsExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        stringResource(
                            if (stepsExpanded) R.string.chef_hide_steps else R.string.chef_show_steps,
                            proposal.instructions.size
                        )
                    )
                }
                if (stepsExpanded) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        proposal.instructions.forEachIndexed { idx, step ->
                            Text(rememberInlineMarkdown(step, prefix = "${idx + 1}. "), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }

            if (proposal.status != ProposalStatus.DISMISSED) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = onSave, modifier = Modifier.weight(1f)) {
                        Icon(
                            if (isSaved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(if (isSaved) R.string.recipe_saved else R.string.recipe_save), maxLines = 1)
                    }
                    RecipeExportButton(
                        onExport = { target -> exporter.export(target, listOf(proposal)) },
                        fillWidth = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            when (proposal.status) {
                ProposalStatus.PENDING -> {
                    if (proposal.pantryIngredients.isNotEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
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
                    Button(
                        onClick = { onCookAndSendToFudAi(deductPantry) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.chef_cook_send_fudai))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onCopyText,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.chef_copy_recipe))
                        }
                        TextButton(onClick = onDismiss) {
                            Text(stringResource(R.string.common_dismiss))
                        }
                    }
                }
                ProposalStatus.APPLIED -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = PantryColors.FreshGreen,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(
                                    if (proposal.deductedFromPantry) R.string.chef_meal_applied_deducted
                                    else R.string.chef_meal_applied
                                ),
                                color = PantryColors.FreshGreen,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        TextButton(onClick = onCopyText) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.chef_copy_recipe))
                        }
                    }
                }
                ProposalStatus.DISMISSED -> {
                    Text(
                        text = stringResource(R.string.chef_proposal_dismissed),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun PantryUpdateCard(
    proposal: ChefPantryProposal,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Filled.Kitchen, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    text = stringResource(
                        if (proposal.action == ChefPantryProposal.Action.ADD) R.string.chef_pantry_add_title
                        else R.string.chef_pantry_remove_title
                    ),
                    style = MaterialTheme.typography.titleMedium
                )
            }
            proposal.items.forEach { item ->
                val qty = PantryUnits.formatQuantity(item.quantity, item.unit)
                Text("• ${item.name}${if (qty != null) " ($qty)" else ""}", style = MaterialTheme.typography.bodyMedium)
            }
            ProposalConfirmFooter(
                status = proposal.status,
                confirmLabel = stringResource(
                    if (proposal.action == ChefPantryProposal.Action.ADD) R.string.chef_pantry_confirm_add
                    else R.string.chef_pantry_confirm_remove
                ),
                appliedLabel = stringResource(R.string.chef_proposal_applied),
                onConfirm = onConfirm,
                onDismiss = onDismiss
            )
        }
    }
}

@Composable
fun ShoppingUpdateCard(
    proposal: ChefShoppingProposal,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Filled.ShoppingCart, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    text = stringResource(
                        if (proposal.action == ChefShoppingProposal.Action.ADD) R.string.chef_shopping_add_title
                        else R.string.chef_shopping_remove_title
                    ),
                    style = MaterialTheme.typography.titleMedium
                )
            }
            proposal.items.forEach { item ->
                val qty = PantryUnits.formatQuantity(item.quantity, item.unit)
                Text("• ${item.name}${if (qty != null) " ($qty)" else ""}", style = MaterialTheme.typography.bodyMedium)
            }
            ProposalConfirmFooter(
                status = proposal.status,
                confirmLabel = stringResource(R.string.chef_shopping_confirm_add),
                appliedLabel = stringResource(R.string.chef_proposal_applied),
                onConfirm = onConfirm,
                onDismiss = onDismiss
            )
        }
    }
}

@Composable
fun PreferenceUpdateCard(
    proposal: ChefPreferenceProposal,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Filled.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.chef_prefs_update_title), style = MaterialTheme.typography.titleMedium)
            }
            if (proposal.addCuisines.isNotEmpty()) {
                Text("• ${proposal.addCuisines.joinToString(", ")}", style = MaterialTheme.typography.bodyMedium)
            }
            if (proposal.addStyles.isNotEmpty()) {
                Text("• ${proposal.addStyles.joinToString(", ")}", style = MaterialTheme.typography.bodyMedium)
            }
            if (proposal.addDislikes.isNotEmpty()) {
                Text("• " + stringResource(R.string.chef_pref_avoid, proposal.addDislikes.joinToString(", ")), style = MaterialTheme.typography.bodyMedium)
            }
            proposal.recipeDetailLevel?.let { level ->
                Text("• ${stringResource(level.titleRes)}", style = MaterialTheme.typography.bodyMedium)
            }
            proposal.notes?.let { note ->
                Text("• $note", style = MaterialTheme.typography.bodyMedium)
            }
            ProposalConfirmFooter(
                status = proposal.status,
                confirmLabel = stringResource(R.string.common_save),
                appliedLabel = stringResource(R.string.chef_proposal_applied),
                onConfirm = onConfirm,
                onDismiss = onDismiss
            )
        }
    }
}

@Composable
private fun ProposalConfirmFooter(
    status: ProposalStatus,
    confirmLabel: String,
    appliedLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    when (status) {
        ProposalStatus.PENDING -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(onClick = onConfirm, modifier = Modifier.weight(1f)) {
                    Text(confirmLabel)
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.common_dismiss))
                }
            }
        }
        ProposalStatus.APPLIED -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = PantryColors.FreshGreen,
                    modifier = Modifier.size(16.dp)
                )
                Text(appliedLabel, color = PantryColors.FreshGreen, fontWeight = FontWeight.SemiBold)
            }
        }
        ProposalStatus.DISMISSED -> {
            Text(
                text = stringResource(R.string.chef_proposal_dismissed),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
