package com.gymtracker.app.ui.nutrition

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.ui.platform.LocalConfiguration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import com.gymtracker.app.domain.StackDayClock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gymtracker.app.R
import com.gymtracker.app.data.db.FoodLogEntity
import com.gymtracker.app.data.db.MealType
import com.gymtracker.app.data.db.SavedFoodEntity
import com.gymtracker.app.data.prefs.NutritionGoalMode
import com.gymtracker.app.domain.FoodCatalogCategory
import com.gymtracker.app.ui.common.labelRes
import com.gymtracker.app.ui.common.GuardedModalBottomSheet
import com.gymtracker.app.ui.theme.CoralEnergy
import com.gymtracker.app.ui.theme.ElectricBlue
import com.gymtracker.app.ui.theme.EmeraldRest
import com.gymtracker.app.ui.theme.GoldPr
import com.gymtracker.app.ui.theme.ObsidianCard
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NutritionPreviewSheet(
    drafts: List<NutritionDraftItem>,
    usedOfflineFallback: Boolean,
    modelUsed: String?,
    onUpdateDraft: (String, NutritionDraftItem) -> Unit,
    onRemoveDraft: (String) -> Unit,
    onAddRow: () -> Unit,
    onConfirmSave: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var upsertToCatalog by remember { mutableStateOf(true) }
    val validCount = drafts.count { it.name.isNotBlank() && it.grams > 0.0 }

    GuardedModalBottomSheet(
        isDirty = drafts.isNotEmpty(),
        onDismiss = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) { _ ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.nutrition_preview_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.nutrition_preview_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (usedOfflineFallback) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = GoldPr.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = stringResource(R.string.nutrition_source_catalog),
                            style = MaterialTheme.typography.labelSmall,
                            color = GoldPr,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                } else if (!modelUsed.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = ElectricBlue.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = stringResource(R.string.nutrition_parse_model_badge, modelUsed),
                            style = MaterialTheme.typography.labelSmall,
                            color = ElectricBlue,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            if (usedOfflineFallback) {
                Text(
                    text = stringResource(R.string.nutrition_parse_offline_banner),
                    style = MaterialTheme.typography.labelSmall,
                    color = GoldPr
                )
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(drafts, key = { it.key }) { draft ->
                    PreviewDraftEditorCard(
                        draft = draft,
                        onUpdate = { updated -> onUpdateDraft(draft.key, updated) },
                        onRemove = { onRemoveDraft(draft.key) }
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { upsertToCatalog = !upsertToCatalog },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = upsertToCatalog,
                    onCheckedChange = { upsertToCatalog = it }
                )
                Text(
                    text = stringResource(R.string.nutrition_preview_upsert_catalog),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onAddRow,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.nutrition_preview_add_row), maxLines = 1)
                }
                Button(
                    onClick = { onConfirmSave(upsertToCatalog) },
                    enabled = validCount > 0,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1.3f)
                ) {
                    Text(
                        text = stringResource(R.string.nutrition_preview_save_all, validCount),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PreviewDraftEditorCard(
    draft: NutritionDraftItem,
    onUpdate: (NutritionDraftItem) -> Unit,
    onRemove: () -> Unit
) {
    val isUk = LocalConfiguration.current.locales[0]?.language == "uk"
    var nameStr by remember(draft.key) { mutableStateOf(draft.localizedName(isUk)) }
    var gramsStr by remember(draft.key) { mutableStateOf(formatNumInput(draft.grams)) }
    var kcalStr by remember(draft.key) { mutableStateOf(formatNumInput(draft.kcal)) }
    var proteinStr by remember(draft.key) { mutableStateOf(formatNumInput(draft.proteinG)) }
    var fatStr by remember(draft.key) { mutableStateOf(formatNumInput(draft.fatG)) }
    var carbsStr by remember(draft.key) { mutableStateOf(formatNumInput(draft.carbsG)) }
    var fiberStr by remember(draft.key) { mutableStateOf(formatNumInput(draft.fiberG)) }
    var caffeineStr by remember(draft.key) { mutableStateOf(draft.caffeineMg.toString()) }

    ObsidianCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedTextField(
                    value = nameStr,
                    onValueChange = {
                        nameStr = it
                        onUpdate(draft.copy(name = it))
                    },
                    label = { Text(stringResource(R.string.nutrition_field_name)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onRemove) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.nutrition_delete_log_cd),
                        tint = CoralEnergy
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                MealType.entries.forEach { meal ->
                    FilterChip(
                        selected = draft.mealType == meal,
                        onClick = { onUpdate(draft.copy(mealType = meal)) },
                        label = { Text(stringResource(meal.labelRes()), style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = gramsStr,
                    onValueChange = { raw ->
                        gramsStr = raw
                        val newG = parseDoubleOrNull(raw)
                        if (newG != null && newG > 0.0) {
                            val scaled = draft.scaledToGrams(newG)
                            kcalStr = formatNumInput(scaled.kcal)
                            proteinStr = formatNumInput(scaled.proteinG)
                            fatStr = formatNumInput(scaled.fatG)
                            carbsStr = formatNumInput(scaled.carbsG)
                            fiberStr = formatNumInput(scaled.fiberG)
                            caffeineStr = scaled.caffeineMg.toString()
                            onUpdate(scaled)
                        }
                    },
                    label = { Text(stringResource(R.string.nutrition_field_grams)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = kcalStr,
                    onValueChange = { raw ->
                        kcalStr = raw
                        parseDoubleOrNull(raw)?.let { onUpdate(draft.copy(kcal = it.coerceAtLeast(0.0)).reanchored()) }
                    },
                    label = { Text(stringResource(R.string.nutrition_field_kcal)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = caffeineStr,
                    onValueChange = { raw ->
                        caffeineStr = raw
                        parseDoubleOrNull(raw)?.let {
                            onUpdate(draft.copy(caffeineMg = it.roundToInt().coerceAtLeast(0)).reanchored())
                        }
                    },
                    label = { Text(stringResource(R.string.nutrition_field_caffeine_mg)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = proteinStr,
                    onValueChange = { raw ->
                        proteinStr = raw
                        parseDoubleOrNull(raw)?.let { onUpdate(draft.copy(proteinG = it.coerceAtLeast(0.0)).reanchored()) }
                    },
                    label = { Text(stringResource(R.string.nutrition_field_protein)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = fatStr,
                    onValueChange = { raw ->
                        fatStr = raw
                        parseDoubleOrNull(raw)?.let { onUpdate(draft.copy(fatG = it.coerceAtLeast(0.0)).reanchored()) }
                    },
                    label = { Text(stringResource(R.string.nutrition_field_fat)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = carbsStr,
                    onValueChange = { raw ->
                        carbsStr = raw
                        parseDoubleOrNull(raw)?.let { onUpdate(draft.copy(carbsG = it.coerceAtLeast(0.0)).reanchored()) }
                    },
                    label = { Text(stringResource(R.string.nutrition_field_carbs)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = fiberStr,
                    onValueChange = { raw ->
                        fiberStr = raw
                        parseDoubleOrNull(raw)?.let { onUpdate(draft.copy(fiberG = it.coerceAtLeast(0.0)).reanchored()) }
                    },
                    label = { Text(stringResource(R.string.nutrition_field_fiber)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MyFoodsCatalogSheet(
    savedFoods: List<SavedFoodEntity>,
    selectedMealType: MealType,
    onSelectMealType: (MealType) -> Unit,
    onLogSavedFood: (Long, Double, MealType) -> Unit,
    onUpdateSavedFood: (SavedFoodEntity) -> Unit = {},
    onDeleteSavedFood: (Long) -> Unit,
    onOpenManualAdd: () -> Unit,
    onDismiss: () -> Unit
) {
    val isUk = LocalConfiguration.current.locales[0]?.language == "uk"
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(FoodCatalogCategory.ALL) }
    var expandedFoodId by remember { mutableStateOf<Long?>(null) }
    var editingSavedFood by remember { mutableStateOf<SavedFoodEntity?>(null) }

    val filtered = remember(savedFoods, query, selectedCategory) {
        val q = query.trim().lowercase()
        savedFoods.filter { food ->
            val matchesCategory = selectedCategory == FoodCatalogCategory.ALL ||
                FoodCatalogCategory.classify(food) == selectedCategory
            val matchesQuery = q.isBlank() || food.matchesQuery(q)
            matchesCategory && matchesQuery
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.nutrition_catalog_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onOpenManualAdd()
                    },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.nutrition_btn_manual_add), maxLines = 1)
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.nutrition_catalog_search_hint)) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FoodCatalogCategory.entries.forEach { category ->
                    FilterChip(
                        selected = selectedCategory == category,
                        onClick = { selectedCategory = category },
                        label = {
                            Text(
                                text = stringResource(category.labelRes()),
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1
                            )
                        }
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                MealType.entries.forEach { meal ->
                    FilterChip(
                        selected = selectedMealType == meal,
                        onClick = { onSelectMealType(meal) },
                        label = { Text(stringResource(meal.labelRes()), style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            if (filtered.isEmpty()) {
                ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.nutrition_catalog_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filtered, key = { it.id }) { food ->
                        val isExpanded = expandedFoodId == food.id
                        var gramsStr by remember(food.id, isExpanded) {
                            mutableStateOf(formatNumInput(food.defaultGrams))
                        }
                        val gramsVal = parseDoubleOrNull(gramsStr)?.coerceAtLeast(1.0) ?: food.defaultGrams
                        val scaled = remember(food, gramsVal) {
                            NutritionViewModel.scaleSavedFoodMacros(food, gramsVal)
                        }

                        ObsidianCard(
                            onClick = {
                                expandedFoodId = if (isExpanded) null else food.id
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text(
                                            text = food.localizedName(isUk),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        food.secondaryName(isUk)?.let { alt ->
                                            Text(
                                                text = alt,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        val per100Text = stringResource(
                                            R.string.nutrition_catalog_per_100g,
                                            food.kcalPer100g.roundToInt(),
                                            formatMacro(food.proteinPer100g),
                                            formatMacro(food.fatPer100g),
                                            formatMacro(food.carbsPer100g)
                                        )
                                        Text(
                                            text = if (food.caffeineMg > 0) "$per100Text • ☕ ${food.caffeineMg} mg" else per100Text,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Button(
                                        onClick = {
                                            onLogSavedFood(food.id, food.defaultGrams, selectedMealType)
                                            onDismiss()
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = stringResource(
                                                R.string.nutrition_catalog_quick_log,
                                                formatMacro(food.defaultGrams)
                                            ),
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1
                                        )
                                    }
                                }

                                AnimatedVisibility(visible = isExpanded) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                                        Text(
                                            text = stringResource(R.string.nutrition_catalog_custom_grams_title),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            listOf(50.0, 100.0, 150.0, 200.0, 250.0).forEach { preset ->
                                                AssistChip(
                                                    onClick = { gramsStr = formatNumInput(preset) },
                                                    label = {
                                                        Text(
                                                            "${preset.roundToInt()}${stringResource(R.string.nutrition_g_unit)}",
                                                            style = MaterialTheme.typography.labelSmall
                                                        )
                                                    }
                                                )
                                            }
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedTextField(
                                                value = gramsStr,
                                                onValueChange = { gramsStr = it },
                                                label = { Text(stringResource(R.string.nutrition_field_grams)) },
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                singleLine = true,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Button(
                                                onClick = {
                                                    onLogSavedFood(food.id, gramsVal, selectedMealType)
                                                    onDismiss()
                                                },
                                                shape = RoundedCornerShape(12.dp)
                                            ) {
                                                Text(stringResource(R.string.action_save))
                                            }
                                            IconButton(onClick = { editingSavedFood = food }) {
                                                Icon(
                                                    imageVector = Icons.Default.Edit,
                                                    contentDescription = stringResource(R.string.nutrition_edit_saved_food_cd),
                                                    tint = ElectricBlue
                                                )
                                            }
                                            IconButton(onClick = { onDeleteSavedFood(food.id) }) {
                                                Icon(
                                                    imageVector = Icons.Default.Delete,
                                                    contentDescription = stringResource(R.string.nutrition_catalog_delete_cd),
                                                    tint = CoralEnergy
                                                )
                                            }
                                        }
                                        val scaledText = stringResource(
                                            R.string.nutrition_catalog_scaled_preview,
                                            scaled.kcal.roundToInt(),
                                            formatMacro(scaled.proteinG),
                                            formatMacro(scaled.fatG),
                                            formatMacro(scaled.carbsG),
                                            formatMacro(scaled.fiberG)
                                        )
                                        Text(
                                            text = if (scaled.caffeineMg > 0) "$scaledText • ☕ ${scaled.caffeineMg} mg" else scaledText,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = EmeraldRest
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingSavedFood?.let { target ->
        SavedFoodEditorDialog(
            food = target,
            onDismiss = { editingSavedFood = null },
            onSave = { updated ->
                onUpdateSavedFood(updated)
                editingSavedFood = null
            }
        )
    }
}

@Composable
private fun SavedFoodEditorDialog(
    food: SavedFoodEntity,
    onDismiss: () -> Unit,
    onSave: (SavedFoodEntity) -> Unit
) {
    var nameUk by remember(food.id) { mutableStateOf(food.nameUk.ifBlank { food.name }) }
    var nameEn by remember(food.id) { mutableStateOf(food.nameEn.ifBlank { food.name }) }
    var defaultGramsStr by remember(food.id) { mutableStateOf(formatNumInput(food.defaultGrams)) }
    var kcalStr by remember(food.id) { mutableStateOf(formatNumInput(food.kcalPer100g)) }
    var proteinStr by remember(food.id) { mutableStateOf(formatNumInput(food.proteinPer100g)) }
    var fatStr by remember(food.id) { mutableStateOf(formatNumInput(food.fatPer100g)) }
    var carbsStr by remember(food.id) { mutableStateOf(formatNumInput(food.carbsPer100g)) }
    var fiberStr by remember(food.id) { mutableStateOf(formatNumInput(food.fiberPer100g)) }
    var caffeineStr by remember(food.id) { mutableStateOf(food.caffeineMg.toString()) }

    val canSave = (nameUk.isNotBlank() || nameEn.isNotBlank()) && (parseDoubleOrNull(defaultGramsStr) ?: 0.0) > 0.0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.nutrition_edit_saved_food_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = nameUk,
                    onValueChange = { nameUk = it },
                    label = { Text(stringResource(R.string.nutrition_field_name_uk)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = nameEn,
                    onValueChange = { nameEn = it },
                    label = { Text(stringResource(R.string.nutrition_field_name_en)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = defaultGramsStr,
                        onValueChange = { defaultGramsStr = it },
                        label = { Text(stringResource(R.string.nutrition_field_grams)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = kcalStr,
                        onValueChange = { kcalStr = it },
                        label = { Text("${stringResource(R.string.nutrition_field_kcal)} /100g") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = proteinStr,
                        onValueChange = { proteinStr = it },
                        label = { Text("${stringResource(R.string.nutrition_field_protein)} /100g") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = fatStr,
                        onValueChange = { fatStr = it },
                        label = { Text("${stringResource(R.string.nutrition_field_fat)} /100g") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = carbsStr,
                        onValueChange = { carbsStr = it },
                        label = { Text("${stringResource(R.string.nutrition_field_carbs)} /100g") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = fiberStr,
                        onValueChange = { fiberStr = it },
                        label = { Text("${stringResource(R.string.nutrition_field_fiber)} /100g") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = caffeineStr,
                    onValueChange = { caffeineStr = it },
                    label = { Text("${stringResource(R.string.nutrition_field_caffeine_mg)} /100g") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = canSave,
                onClick = {
                    val uk = nameUk.trim().ifBlank { nameEn.trim() }
                    val en = nameEn.trim().ifBlank { uk }
                    onSave(
                        food.copy(
                            name = uk,
                            nameUk = uk,
                            nameEn = en,
                            defaultGrams = (parseDoubleOrNull(defaultGramsStr) ?: 100.0).coerceAtLeast(1.0),
                            kcalPer100g = (parseDoubleOrNull(kcalStr) ?: 0.0).coerceAtLeast(0.0),
                            proteinPer100g = (parseDoubleOrNull(proteinStr) ?: 0.0).coerceAtLeast(0.0),
                            fatPer100g = (parseDoubleOrNull(fatStr) ?: 0.0).coerceAtLeast(0.0),
                            carbsPer100g = (parseDoubleOrNull(carbsStr) ?: 0.0).coerceAtLeast(0.0),
                            fiberPer100g = (parseDoubleOrNull(fiberStr) ?: 0.0).coerceAtLeast(0.0),
                            caffeineMg = (parseDoubleOrNull(caffeineStr)?.roundToInt() ?: 0).coerceAtLeast(0)
                        )
                    )
                }
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FoodLogEditorDialog(
    initial: FoodLogEntity?,
    defaultMealType: MealType,
    defaultDate: LocalDate = StackDayClock.logicalToday(),
    onDismiss: () -> Unit,
    onSaveNew: (
        name: String,
        grams: Double,
        kcal: Double,
        proteinG: Double,
        fatG: Double,
        carbsG: Double,
        fiberG: Double,
        caffeineMg: Int,
        mealType: MealType,
        upsertToCatalog: Boolean,
        logicalDate: LocalDate,
        loggedAt: Instant
    ) -> Unit,
    onSaveEdit: (FoodLogEntity) -> Unit
) {
    val isUk = LocalConfiguration.current.locales[0]?.language == "uk"
    val zoneId = remember { ZoneId.systemDefault() }
    val initialLdt = remember(initial?.id) {
        (initial?.loggedAt ?: Instant.now()).atZone(zoneId).toLocalDateTime()
    }
    var nameStr by remember(initial?.id) { mutableStateOf(initial?.localizedName(isUk).orEmpty()) }
    var mealType by remember(initial?.id) { mutableStateOf(initial?.mealType ?: defaultMealType) }
    var gramsStr by remember(initial?.id) { mutableStateOf(formatNumInput(initial?.grams ?: 100.0)) }
    var kcalStr by remember(initial?.id) { mutableStateOf(if (initial != null) formatNumInput(initial.kcal) else "") }
    var proteinStr by remember(initial?.id) { mutableStateOf(if (initial != null) formatNumInput(initial.proteinG) else "") }
    var fatStr by remember(initial?.id) { mutableStateOf(if (initial != null) formatNumInput(initial.fatG) else "") }
    var carbsStr by remember(initial?.id) { mutableStateOf(if (initial != null) formatNumInput(initial.carbsG) else "") }
    var fiberStr by remember(initial?.id) { mutableStateOf(if (initial != null) formatNumInput(initial.fiberG) else "0") }
    var caffeineStr by remember(initial?.id) { mutableStateOf(if (initial != null) initial.caffeineMg.toString() else "0") }
    var selectedDate by remember(initial?.id) { mutableStateOf(initial?.logicalDate ?: defaultDate) }
    var timeStr by remember(initial?.id) {
        mutableStateOf(initialLdt.toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm")))
    }
    var upsertToCatalog by remember(initial?.id) { mutableStateOf(true) }

    // Immutable anchor for proportional auto-rescaling when grams is edited (re-anchored when macros are manually edited)
    var baseGrams by remember(initial?.id) { mutableStateOf((initial?.grams ?: 100.0).coerceAtLeast(1.0)) }
    var baseKcal by remember(initial?.id) { mutableStateOf(initial?.kcal) }
    var baseProtein by remember(initial?.id) { mutableStateOf(initial?.proteinG) }
    var baseFat by remember(initial?.id) { mutableStateOf(initial?.fatG) }
    var baseCarbs by remember(initial?.id) { mutableStateOf(initial?.carbsG) }
    var baseFiber by remember(initial?.id) { mutableStateOf(initial?.fiberG) }
    var baseCaffeine by remember(initial?.id) { mutableStateOf(initial?.caffeineMg) }

    fun reanchorFromCurrentFields() {
        val g = (parseDoubleOrNull(gramsStr) ?: 100.0).coerceAtLeast(1.0)
        baseGrams = g
        baseKcal = parseDoubleOrNull(kcalStr)
        baseProtein = parseDoubleOrNull(proteinStr)
        baseFat = parseDoubleOrNull(fatStr)
        baseCarbs = parseDoubleOrNull(carbsStr)
        baseFiber = parseDoubleOrNull(fiberStr)
        baseCaffeine = parseDoubleOrNull(caffeineStr)?.roundToInt()
    }

    val canSave = nameStr.isNotBlank() && (parseDoubleOrNull(gramsStr) ?: 0.0) > 0.0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (initial == null) R.string.nutrition_add_manual_title
                    else R.string.nutrition_edit_log_title
                )
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = nameStr,
                    onValueChange = { nameStr = it },
                    label = { Text(stringResource(R.string.nutrition_field_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    MealType.entries.forEach { meal ->
                        FilterChip(
                            selected = mealType == meal,
                            onClick = { mealType = meal },
                            label = { Text(stringResource(meal.labelRes()), style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                // Date & time row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AssistChip(
                        onClick = { selectedDate = selectedDate.minusDays(1) },
                        label = { Text("-1d", style = MaterialTheme.typography.labelSmall) }
                    )
                    Text(
                        text = selectedDate.toString(),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    AssistChip(
                        onClick = { selectedDate = selectedDate.plusDays(1) },
                        label = { Text("+1d", style = MaterialTheme.typography.labelSmall) }
                    )
                    OutlinedTextField(
                        value = timeStr,
                        onValueChange = { timeStr = it },
                        label = { Text(stringResource(R.string.nutrition_field_time)) },
                        singleLine = true,
                        modifier = Modifier.width(96.dp)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = gramsStr,
                        onValueChange = { raw ->
                            gramsStr = raw
                            val newG = parseDoubleOrNull(raw)
                            if (newG != null && newG > 0.0 && baseGrams > 0.0 &&
                                (baseKcal != null || baseProtein != null || baseCaffeine != null)
                            ) {
                                val ratio = newG / baseGrams
                                baseKcal?.let { kcalStr = formatNumInput(((it * ratio) * 10.0).roundToInt() / 10.0) }
                                baseProtein?.let { proteinStr = formatNumInput(((it * ratio) * 10.0).roundToInt() / 10.0) }
                                baseFat?.let { fatStr = formatNumInput(((it * ratio) * 10.0).roundToInt() / 10.0) }
                                baseCarbs?.let { carbsStr = formatNumInput(((it * ratio) * 10.0).roundToInt() / 10.0) }
                                baseFiber?.let { fiberStr = formatNumInput(((it * ratio) * 10.0).roundToInt() / 10.0) }
                                baseCaffeine?.let { caffeineStr = (it * ratio).roundToInt().coerceAtLeast(0).toString() }
                            }
                        },
                        label = { Text(stringResource(R.string.nutrition_field_grams)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = kcalStr,
                        onValueChange = {
                            kcalStr = it
                            reanchorFromCurrentFields()
                        },
                        label = { Text(stringResource(R.string.nutrition_field_kcal)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = proteinStr,
                        onValueChange = {
                            proteinStr = it
                            reanchorFromCurrentFields()
                        },
                        label = { Text(stringResource(R.string.nutrition_field_protein)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = fatStr,
                        onValueChange = {
                            fatStr = it
                            reanchorFromCurrentFields()
                        },
                        label = { Text(stringResource(R.string.nutrition_field_fat)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = carbsStr,
                        onValueChange = {
                            carbsStr = it
                            reanchorFromCurrentFields()
                        },
                        label = { Text(stringResource(R.string.nutrition_field_carbs)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = fiberStr,
                        onValueChange = {
                            fiberStr = it
                            reanchorFromCurrentFields()
                        },
                        label = { Text(stringResource(R.string.nutrition_field_fiber)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = caffeineStr,
                    onValueChange = {
                        caffeineStr = it
                        reanchorFromCurrentFields()
                    },
                    label = { Text(stringResource(R.string.nutrition_field_caffeine_mg)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (initial == null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { upsertToCatalog = !upsertToCatalog },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = upsertToCatalog, onCheckedChange = { upsertToCatalog = it })
                        Text(
                            text = stringResource(R.string.nutrition_preview_upsert_catalog),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = canSave,
                onClick = {
                    val grams = (parseDoubleOrNull(gramsStr) ?: 100.0).coerceAtLeast(1.0)
                    val p = (parseDoubleOrNull(proteinStr) ?: 0.0).coerceAtLeast(0.0)
                    val f = (parseDoubleOrNull(fatStr) ?: 0.0).coerceAtLeast(0.0)
                    val c = (parseDoubleOrNull(carbsStr) ?: 0.0).coerceAtLeast(0.0)
                    val fib = (parseDoubleOrNull(fiberStr) ?: 0.0).coerceAtLeast(0.0)
                    val caf = (parseDoubleOrNull(caffeineStr)?.roundToInt() ?: 0).coerceAtLeast(0)
                    val kcal = (parseDoubleOrNull(kcalStr) ?: (p * 4.0 + c * 4.0 + f * 9.0)).coerceAtLeast(0.0)
                    val parsedTime = runCatching { LocalTime.parse(timeStr.trim()) }
                        .getOrElse { initialLdt.toLocalTime() }
                    val resolvedInstant = LocalDateTime.of(selectedDate, parsedTime).atZone(zoneId).toInstant()
                    if (initial == null) {
                        onSaveNew(
                            nameStr.trim(),
                            grams,
                            kcal,
                            p,
                            f,
                            c,
                            fib,
                            caf,
                            mealType,
                            upsertToCatalog,
                            selectedDate,
                            resolvedInstant
                        )
                    } else {
                        val trimmedName = nameStr.trim()
                        onSaveEdit(
                            initial.copy(
                                name = trimmedName,
                                nameUk = if (isUk) trimmedName else initial.nameUk.ifBlank { trimmedName },
                                nameEn = if (!isUk) trimmedName else initial.nameEn.ifBlank { trimmedName },
                                logicalDate = selectedDate,
                                loggedAt = resolvedInstant,
                                mealType = mealType,
                                grams = grams,
                                kcal = kcal,
                                proteinG = p,
                                fatG = f,
                                carbsG = c,
                                fiberG = fib,
                                caffeineMg = caf
                            )
                        )
                    }
                }
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NutritionGoalsDialog(
    initialMode: NutritionGoalMode,
    initialKcal: Int,
    initialProteinG: Int,
    initialFatG: Int,
    initialCarbsG: Int,
    initialFiberG: Int,
    initialTargetWeightKg: Double?,
    initialWeeklyDeltaKg: Double,
    onDismiss: () -> Unit,
    onSave: (
        goalMode: NutritionGoalMode,
        targetKcal: Int,
        targetProteinG: Int,
        targetFatG: Int,
        targetCarbsG: Int,
        targetFiberG: Int,
        targetWeightKg: Double?,
        targetWeeklyWeightDeltaKg: Double
    ) -> Unit
) {
    var mode by remember { mutableStateOf(initialMode) }
    var kcalStr by remember { mutableStateOf(initialKcal.toString()) }
    var proteinStr by remember { mutableStateOf(initialProteinG.toString()) }
    var fatStr by remember { mutableStateOf(initialFatG.toString()) }
    var carbsStr by remember { mutableStateOf(initialCarbsG.toString()) }
    var fiberStr by remember { mutableStateOf(initialFiberG.toString()) }
    var weightStr by remember { mutableStateOf(initialTargetWeightKg?.let(::formatNumInput).orEmpty()) }
    var weeklyDeltaStr by remember { mutableStateOf(formatSignedDecimal(initialWeeklyDeltaKg)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.nutrition_goals_dialog_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.nutrition_goals_mode_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    NutritionGoalMode.entries.forEach { m ->
                        FilterChip(
                            selected = mode == m,
                            onClick = {
                                mode = m
                                val suggestedRate = when (m) {
                                    NutritionGoalMode.CUT -> -0.5
                                    NutritionGoalMode.BULK -> 0.25
                                    NutritionGoalMode.RECOMP, NutritionGoalMode.MAINTAIN -> 0.0
                                }
                                weeklyDeltaStr = formatSignedDecimal(suggestedRate)
                            },
                            label = { Text(stringResource(m.labelRes()), style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                OutlinedTextField(
                    value = kcalStr,
                    onValueChange = { kcalStr = it.filter(Char::isDigit).take(4) },
                    label = { Text(stringResource(R.string.nutrition_field_kcal)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = proteinStr,
                        onValueChange = { proteinStr = it.filter(Char::isDigit).take(3) },
                        label = { Text(stringResource(R.string.nutrition_field_protein)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = fatStr,
                        onValueChange = { fatStr = it.filter(Char::isDigit).take(3) },
                        label = { Text(stringResource(R.string.nutrition_field_fat)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = carbsStr,
                        onValueChange = { carbsStr = it.filter(Char::isDigit).take(4) },
                        label = { Text(stringResource(R.string.nutrition_field_carbs)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = fiberStr,
                        onValueChange = { fiberStr = it.filter(Char::isDigit).take(3) },
                        label = { Text(stringResource(R.string.nutrition_field_fiber)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = weightStr,
                    onValueChange = { weightStr = it },
                    label = { Text(stringResource(R.string.nutrition_goals_target_weight)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = weeklyDeltaStr,
                    onValueChange = { weeklyDeltaStr = it },
                    label = { Text(stringResource(R.string.nutrition_goals_weekly_delta)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val kcal = kcalStr.toIntOrNull()?.coerceIn(1000, 8000) ?: initialKcal
                    val p = proteinStr.toIntOrNull()?.coerceIn(30, 500) ?: initialProteinG
                    val f = fatStr.toIntOrNull()?.coerceIn(20, 300) ?: initialFatG
                    val c = carbsStr.toIntOrNull()?.coerceIn(0, 1200) ?: initialCarbsG
                    val fib = fiberStr.toIntOrNull()?.coerceIn(0, 120) ?: initialFiberG
                    val targetW = parseDoubleOrNull(weightStr)
                    val delta = parseDoubleOrNull(weeklyDeltaStr) ?: 0.0
                    onSave(mode, kcal, p, f, c, fib, targetW, delta)
                }
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

internal fun parseDoubleOrNull(raw: String): Double? =
    raw.trim().replace(',', '.').toDoubleOrNull()

internal fun formatNumInput(v: Double): String {
    val rounded = (v * 10.0).roundToInt() / 10.0
    return if (rounded == rounded.toLong().toDouble()) {
        rounded.toLong().toString()
    } else {
        String.format(Locale.US, "%.1f", rounded)
    }
}

internal fun formatMacro(v: Double): String = formatNumInput(v)

internal fun formatSignedDecimal(v: Double): String {
    val sign = if (v > 0.0) "+" else ""
    return "$sign${String.format(Locale.US, "%.2f", v)}"
}

private fun FoodCatalogCategory.labelRes(): Int = when (this) {
    FoodCatalogCategory.ALL -> R.string.nutrition_catalog_cat_all
    FoodCatalogCategory.PROTEIN -> R.string.nutrition_catalog_cat_protein
    FoodCatalogCategory.DAIRY -> R.string.nutrition_catalog_cat_dairy
    FoodCatalogCategory.CARBS_SNACKS -> R.string.nutrition_catalog_cat_carbs_snacks
    FoodCatalogCategory.EATING_OUT -> R.string.nutrition_catalog_cat_eating_out
}
