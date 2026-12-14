package com.youramon.pantrymon.ui.components

import android.content.Context
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.youramon.pantrymon.R
import com.youramon.pantrymon.integration.OpenCookExport
import com.youramon.pantrymon.integration.OpenCookHandoff
import com.youramon.pantrymon.model.ChefMealProposal
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private const val TAG = "PantrymonExport"

enum class RecipeExportTarget { OPENCOOK, JSON_FILE }

fun interface RecipeExporter {
    /** OpenCook takes one recipe at a time; a JSON file can hold several. */
    fun export(target: RecipeExportTarget, recipes: List<ChefMealProposal>)
}

@Composable
fun rememberRecipeExporter(): RecipeExporter {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Survives the app being recreated while the system file picker is open.
    var pendingJson by rememberSaveable { mutableStateOf<String?>(null) }

    val createFile = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val json = pendingJson
        pendingJson = null
        if (uri != null && json != null) {
            scope.launch {
                val saved = writeText(context, uri, json)
                context.toast(if (saved) R.string.recipe_export_saved else R.string.recipe_export_failed)
            }
        }
    }

    return RecipeExporter { target, recipes ->
        if (recipes.isEmpty()) return@RecipeExporter
        val german = Locale.getDefault().language == "de"
        when (target) {
            RecipeExportTarget.JSON_FILE -> try {
                pendingJson = OpenCookExport.toJson(recipes, german)
                createFile.launch(OpenCookExport.fileName(recipes))
            } catch (e: Exception) {
                Log.e(TAG, "Could not open the file picker", e)
                pendingJson = null
                context.toast(R.string.recipe_export_failed)
            }
            RecipeExportTarget.OPENCOOK -> scope.launch {
                try {
                    if (!OpenCookHandoff.open(context, recipes.first(), german)) {
                        context.toast(R.string.recipe_export_opencook_missing)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "OpenCook handoff failed", e)
                    context.toast(R.string.recipe_export_failed)
                }
            }
        }
    }
}

private suspend fun writeText(context: Context, uri: Uri, text: String): Boolean = withContext(Dispatchers.IO) {
    try {
        // "wt" truncates when an existing, longer file is replaced.
        val stream = context.contentResolver.openOutputStream(uri, "wt") ?: return@withContext false
        stream.use { it.write(text.toByteArray(Charsets.UTF_8)) }
        true
    } catch (e: Exception) {
        Log.e(TAG, "Could not write the recipe file", e)
        false
    }
}

private fun Context.toast(message: Int) = Toast.makeText(this, getString(message), Toast.LENGTH_LONG).show()

/** "Export recipe" button that offers OpenCook and the JSON file. */
@Composable
fun RecipeExportButton(
    onExport: (RecipeExportTarget) -> Unit,
    modifier: Modifier = Modifier,
    iconOnly: Boolean = false,
    fillWidth: Boolean = false,
    busy: Boolean = false
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        if (iconOnly) {
            IconButton(onClick = { expanded = true }) {
                Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.recipe_export))
            }
        } else {
            OutlinedButton(
                onClick = { expanded = true },
                enabled = !busy,
                modifier = if (fillWidth) Modifier.fillMaxWidth() else Modifier
            ) {
                if (busy) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.recipe_export), maxLines = 1)
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.recipe_export_opencook)) },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                onClick = {
                    expanded = false
                    onExport(RecipeExportTarget.OPENCOOK)
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.recipe_export_json)) },
                leadingIcon = { Icon(Icons.Filled.SaveAlt, contentDescription = null) },
                onClick = {
                    expanded = false
                    onExport(RecipeExportTarget.JSON_FILE)
                }
            )
        }
    }
}
