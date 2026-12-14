package com.gymtracker.app.ui.gym.goals

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gymtracker.app.R
import com.gymtracker.app.data.db.ExerciseEntity
import com.gymtracker.app.data.db.ExerciseType
import com.gymtracker.app.data.prefs.ExerciseGoalConfig
import com.gymtracker.app.domain.PrEngine
import com.gymtracker.app.ui.common.formatDateShort
import com.gymtracker.app.ui.common.localizedName
import com.gymtracker.app.ui.common.GuardedModalBottomSheet
import com.gymtracker.app.ui.theme.LocalAppSemanticColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GoalEditorBottomSheet(
    allExercises: List<ExerciseEntity>,
    bestE1rmByExerciseId: Map<Long, Double>,
    maxWeightByExerciseId: Map<Long, Double> = emptyMap(),
    existingConfigs: Map<String, ExerciseGoalConfig> = emptyMap(),
    initialExercise: ExerciseEntity? = null,
    initialConfig: ExerciseGoalConfig? = null,
    lockExercisePicker: Boolean = false,
    isUk: Boolean,
    onDismiss: () -> Unit,
    onSave: (exercise: ExerciseEntity, config: ExerciseGoalConfig) -> Unit,
    onRemove: (exercise: ExerciseEntity) -> Unit
) {
    val semantic = LocalAppSemanticColors.current
    val eligibleExercises = remember(allExercises) {
        allExercises.filter { it.type != ExerciseType.CARDIO }
    }

    var selectedExerciseId by rememberSaveable(initialExercise?.id) {
        mutableStateOf(initialExercise?.id ?: eligibleExercises.firstOrNull()?.id)
    }
    val selectedExercise = remember(selectedExerciseId, eligibleExercises, initialExercise) {
        initialExercise?.takeIf { lockExercisePicker }
            ?: eligibleExercises.firstOrNull { it.id == selectedExerciseId }
            ?: eligibleExercises.firstOrNull()
    }

    val resolvedExisting = remember(selectedExercise?.slug, initialConfig, existingConfigs) {
        val slug = selectedExercise?.slug
        when {
            initialConfig != null && (slug == null || initialConfig.exerciseSlug == slug) -> initialConfig
            slug != null -> existingConfigs[slug]
            else -> null
        }
    }

    val currentBestE1rm = selectedExercise?.let { bestE1rmByExerciseId[it.id] }
    val currentMaxWeight = selectedExercise?.let { maxWeightByExerciseId[it.id] }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var targetInput by rememberSaveable(selectedExercise?.id, resolvedExisting?.targetWeightKg) {
        val seed = resolvedExisting?.targetWeightKg
            ?: currentBestE1rm?.let { ((it + 5.0) / 2.5).toInt() * 2.5 }
        mutableStateOf(seed?.let { formatGoalDecimal(it) }.orEmpty())
    }
    var targetDateEpochDay by rememberSaveable(selectedExercise?.id, resolvedExisting?.targetDateEpochDay) {
        mutableStateOf(resolvedExisting?.targetDateEpochDay)
    }
    var isPriority by rememberSaveable(selectedExercise?.id, resolvedExisting?.isPriorityLift) {
        mutableStateOf(resolvedExisting?.isPriorityLift ?: false)
    }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var showRemoveConfirm by rememberSaveable { mutableStateOf(false) }

    val filteredExercises = remember(eligibleExercises, searchQuery, selectedExerciseId) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        eligibleExercises
            .filter { q.isBlank() || it.nameEn.lowercase(Locale.ROOT).contains(q) || it.nameUk.lowercase(Locale.ROOT).contains(q) }
            .sortedByDescending { it.id == selectedExerciseId }
            .take(12)
    }

    val parsedTarget = targetInput.replace(',', '.').trim().toDoubleOrNull()?.takeIf { it > 0.0 && it.isFinite() }
    val unitKg = stringResource(R.string.unit_kg)
    val initialTargetStr = remember(selectedExercise?.id, resolvedExisting?.targetWeightKg) {
        val seed = resolvedExisting?.targetWeightKg
            ?: currentBestE1rm?.let { ((it + 5.0) / 2.5).toInt() * 2.5 }
        seed?.let { formatGoalDecimal(it) }.orEmpty()
    }
    val isDirty = targetInput != initialTargetStr ||
        targetDateEpochDay != resolvedExisting?.targetDateEpochDay ||
        isPriority != (resolvedExisting?.isPriorityLift ?: false)

    GuardedModalBottomSheet(
        isDirty = isDirty,
        onDismiss = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) { _ ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(
                    if (resolvedExisting != null) R.string.goals_editor_title_edit
                    else R.string.goals_editor_title_add
                ),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            // Exercise Picker (or locked title)
            if (lockExercisePicker && selectedExercise != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = semantic.cardElevated,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = selectedExercise.localizedName(isUk),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            } else {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text(stringResource(R.string.goals_editor_search_exercise)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    filteredExercises.forEach { ex ->
                        FilterChip(
                            selected = selectedExercise?.id == ex.id,
                            onClick = {
                                selectedExerciseId = ex.id
                                val existingForEx = existingConfigs[ex.slug]
                                val best = bestE1rmByExerciseId[ex.id]
                                targetInput = (existingForEx?.targetWeightKg
                                    ?: best?.let { ((it + 5.0) / 2.5).toInt() * 2.5 })
                                    ?.let { formatGoalDecimal(it) }
                                    .orEmpty()
                                targetDateEpochDay = existingForEx?.targetDateEpochDay
                                isPriority = existingForEx?.isPriorityLift ?: false
                            },
                            label = { Text(ex.localizedName(isUk), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                    }
                }
            }

            // Current Best e1RM / Max Reference Strip
            if (currentBestE1rm != null || currentMaxWeight != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = semantic.cardElevated,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = stringResource(R.string.goals_current_e1rm_label),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = currentBestE1rm?.let { "${formatGoalDecimal(it)} $unitKg" } ?: "—",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (currentMaxWeight != null) {
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = stringResource(R.string.goals_current_max_label),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "${formatGoalDecimal(currentMaxWeight)} $unitKg",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }

            // Decimal-safe Target Weight Input + Quick-Add Chips
            OutlinedTextField(
                value = targetInput,
                onValueChange = { raw ->
                    val filtered = raw.filter { it.isDigit() || it == '.' || it == ',' }
                    targetInput = filtered
                },
                label = { Text(stringResource(R.string.goals_editor_target_kg_label)) },
                suffix = { Text(unitKg) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf(2.5, 5.0, 10.0, 15.0).forEach { delta ->
                    AssistChip(
                        onClick = {
                            val base = parsedTarget ?: currentBestE1rm ?: 0.0
                            targetInput = formatGoalDecimal(base + delta)
                        },
                        label = { Text("+${PrEngine.formatKg(delta)} $unitKg", maxLines = 1) }
                    )
                }
            }

            // Optional Target Date
            Text(
                text = stringResource(R.string.goals_editor_target_date_label),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            val today = remember { LocalDate.now() }
            val date1M = remember(today) { today.plusMonths(1).toEpochDay() }
            val date3M = remember(today) { today.plusMonths(3).toEpochDay() }
            val date6M = remember(today) { today.plusMonths(6).toEpochDay() }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                FilterChip(
                    selected = targetDateEpochDay == null,
                    onClick = { targetDateEpochDay = null },
                    label = { Text(stringResource(R.string.goals_editor_date_none), maxLines = 1) }
                )
                FilterChip(
                    selected = targetDateEpochDay == date1M,
                    onClick = { targetDateEpochDay = date1M },
                    label = { Text(stringResource(R.string.goals_editor_date_1m), maxLines = 1) }
                )
                FilterChip(
                    selected = targetDateEpochDay == date3M,
                    onClick = { targetDateEpochDay = date3M },
                    label = { Text(stringResource(R.string.goals_editor_date_3m), maxLines = 1) }
                )
                FilterChip(
                    selected = targetDateEpochDay == date6M,
                    onClick = { targetDateEpochDay = date6M },
                    label = { Text(stringResource(R.string.goals_editor_date_6m), maxLines = 1) }
                )
                val isCustom = targetDateEpochDay != null &&
                    targetDateEpochDay != date1M &&
                    targetDateEpochDay != date3M &&
                    targetDateEpochDay != date6M
                FilterChip(
                    selected = isCustom,
                    onClick = { showDatePicker = true },
                    leadingIcon = { Icon(Icons.Default.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = {
                        Text(
                            text = if (isCustom && targetDateEpochDay != null) {
                                formatDateShort(LocalDate.ofEpochDay(targetDateEpochDay!!))
                            } else {
                                stringResource(R.string.goals_editor_date_custom)
                            },
                            maxLines = 1
                        )
                    }
                )
            }

            // Priority in AI & Periodization toggle
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isPriority) semantic.statusCaution.copy(alpha = 0.12f) else semantic.cardElevated,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = null,
                        tint = if (isPriority) semantic.statusCaution else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.goals_editor_priority_title),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = stringResource(R.string.goals_editor_priority_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = isPriority,
                        onCheckedChange = { isPriority = it }
                    )
                }
            }

            // Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (resolvedExisting != null && selectedExercise != null) {
                    OutlinedButton(
                        onClick = { showRemoveConfirm = true },
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = stringResource(R.string.goals_editor_remove_btn),
                            tint = semantic.statusAlert,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.goals_editor_remove_btn),
                            color = semantic.statusAlert,
                            maxLines = 1
                        )
                    }
                }
                Button(
                    onClick = {
                        val ex = selectedExercise ?: return@Button
                        val tgt = parsedTarget ?: return@Button
                        val baseline = resolvedExisting?.baselineWeightKg
                        onSave(
                            ex,
                            ExerciseGoalConfig(
                                exerciseSlug = ex.slug,
                                targetWeightKg = tgt,
                                baselineWeightKg = baseline,
                                targetDateEpochDay = targetDateEpochDay,
                                isPriorityLift = isPriority
                            )
                        )
                    },
                    enabled = selectedExercise != null && parsedTarget != null,
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(stringResource(R.string.action_save), fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }

    if (showDatePicker) {
        val initialMillis = (targetDateEpochDay ?: LocalDate.now().plusMonths(3).toEpochDay()) * 86_400_000L
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { ms ->
                        targetDateEpochDay = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay()
                    }
                    showDatePicker = false
                }) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }

    if (showRemoveConfirm && selectedExercise != null) {
        AlertDialog(
            onDismissRequest = { showRemoveConfirm = false },
            title = { Text(stringResource(R.string.goals_editor_remove_confirm_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.goals_editor_remove_confirm_body,
                        selectedExercise.localizedName(isUk)
                    )
                )
            },
            confirmButton = {
                Button(onClick = {
                    showRemoveConfirm = false
                    onRemove(selectedExercise)
                }) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

private fun formatGoalDecimal(kg: Double): String {
    val rounded = kotlin.math.round(kg * 10.0) / 10.0
    return if (rounded % 1.0 == 0.0) {
        String.format(Locale.US, "%.0f", rounded)
    } else {
        String.format(Locale.US, "%.1f", rounded)
    }
}
