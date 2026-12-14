package com.youramon.pantrymon.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Kitchen
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.youramon.pantrymon.R
import com.youramon.pantrymon.model.MealSlotType
import com.youramon.pantrymon.model.PantryCategory
import com.youramon.pantrymon.model.PantryLocation
import com.youramon.pantrymon.model.RecipeDetailLevel
import kotlin.math.roundToInt

@get:StringRes
val MealSlotType.labelRes: Int
    get() = when (this) {
        MealSlotType.BREAKFAST -> R.string.planner_slot_breakfast
        MealSlotType.LUNCH -> R.string.planner_slot_lunch
        MealSlotType.DINNER -> R.string.planner_slot_dinner
        MealSlotType.SNACK -> R.string.planner_slot_snack
    }

@get:StringRes
val PantryLocation.labelRes: Int
    get() = when (this) {
        PantryLocation.FRIDGE -> R.string.pantry_location_fridge
        PantryLocation.FREEZER -> R.string.pantry_location_freezer
        PantryLocation.PANTRY -> R.string.pantry_location_pantry
    }

val PantryLocation.icon: ImageVector
    get() = when (this) {
        PantryLocation.FRIDGE -> Icons.Filled.Kitchen
        PantryLocation.FREEZER -> Icons.Filled.AcUnit
        PantryLocation.PANTRY -> Icons.Filled.Inventory2
    }

@get:StringRes
val PantryCategory.labelRes: Int
    get() = when (this) {
        PantryCategory.PRODUCE -> R.string.pantry_category_produce
        PantryCategory.PROTEIN -> R.string.pantry_category_protein
        PantryCategory.DAIRY -> R.string.pantry_category_dairy
        PantryCategory.GRAINS -> R.string.pantry_category_grains
        PantryCategory.CANNED_DRY -> R.string.pantry_category_canned_dry
        PantryCategory.SPICES_CONDIMENTS -> R.string.pantry_category_spices_condiments
        PantryCategory.BEVERAGES -> R.string.pantry_category_beverages
        PantryCategory.SNACKS -> R.string.pantry_category_snacks
        PantryCategory.OTHER -> R.string.pantry_category_other
    }

@get:StringRes
val RecipeDetailLevel.titleRes: Int
    get() = when (this) {
        RecipeDetailLevel.BRIEF -> R.string.cooking_detail_brief
        RecipeDetailLevel.STANDARD -> R.string.cooking_detail_standard
        RecipeDetailLevel.DETAILED -> R.string.cooking_detail_detailed
    }

@get:StringRes
val RecipeDetailLevel.subtitleRes: Int
    get() = when (this) {
        RecipeDetailLevel.BRIEF -> R.string.cooking_detail_brief_desc
        RecipeDetailLevel.STANDARD -> R.string.cooking_detail_standard_desc
        RecipeDetailLevel.DETAILED -> R.string.cooking_detail_detailed_desc
    }

@Composable
fun activityLabel(activeCalories: Double, bonusCalories: Int): String = if (bonusCalories > 0) {
    stringResource(R.string.activity_burned_with_bonus, activeCalories.roundToInt(), bonusCalories)
} else {
    stringResource(R.string.activity_burned, activeCalories.roundToInt())
}

@Composable
fun PillTag(
    text: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Text(
        text = text,
        color = color,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(color.copy(alpha = 0.13f))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    )
}
