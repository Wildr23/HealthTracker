package com.gymtracker.app.ui.gym

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
import com.gymtracker.app.data.db.CalorieTier
import com.gymtracker.app.data.db.ExerciseEntity
import com.gymtracker.app.data.db.ExerciseType
import com.gymtracker.app.data.db.Muscle
import com.gymtracker.app.data.db.RoutineDayExerciseWithExercise
import com.gymtracker.app.ui.common.labelRes
import com.gymtracker.app.ui.common.localizedName
import com.gymtracker.app.ui.components.MiniBodyMap
import com.gymtracker.app.ui.components.muscleIntensityForExercise
import com.gymtracker.app.ui.theme.ElectricBlue

@Composable
fun CreateRenameTextDialog(
    title: String,
    label: String,
    initialValue: String = "",
    secondaryLabel: String? = null,
    secondaryInitial: String = "",
    confirmText: String,
    onConfirm: (primary: String, secondary: String) -> Unit,
    onDismiss: () -> Unit
) {
    var primaryText by remember { mutableStateOf(initialValue) }
    var secondaryText by remember { mutableStateOf(secondaryInitial) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = primaryText,
                    onValueChange = { primaryText = it },
                    label = { Text(label) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (secondaryLabel != null) {
                    OutlinedTextField(
                        value = secondaryText,
                        onValueChange = { secondaryText = it },
                        label = { Text(secondaryLabel) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = primaryText.isNotBlank(),
                onClick = { onConfirm(primaryText.trim(), secondaryText.trim()) }
            ) {
                Text(confirmText)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@Composable
fun AddExerciseToDayDialog(
    exercises: List<ExerciseEntity>,
    isUk: Boolean,
    onSelect: (exerciseId: Long, sets: Int, reps: String?, restSec: Int?) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var targetSets by remember { mutableIntStateOf(3) }
    var targetReps by remember { mutableStateOf("8-12") }
    var restSec by remember { mutableIntStateOf(90) }

    val filtered = remember(query, exercises) {
        val q = query.trim().lowercase()
        exercises.filter {
            q.isBlank() || it.nameEn.lowercase().contains(q) || it.nameUk.lowercase().contains(q)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.builder_add_exercise_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(onClick = { targetSets = (targetSets - 1).coerceAtLeast(1) }) { Text("-") }
                    Text(
                        text = "$targetSets ${stringResource(R.string.summary_sets_short)}",
                        fontWeight = FontWeight.Bold
                    )
                    OutlinedButton(onClick = { targetSets = (targetSets + 1).coerceAtMost(15) }) { Text("+") }
                    OutlinedTextField(
                        value = targetReps,
                        onValueChange = { targetReps = it },
                        label = { Text(stringResource(R.string.active_col_reps)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(60, 90, 120, 180).forEach { r ->
                        FilterChip(
                            selected = restSec == r,
                            onClick = { restSec = r },
                            label = { Text("${r}s", maxLines = 1) }
                        )
                    }
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    placeholder = { Text(stringResource(R.string.gym_search_exercises)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(modifier = Modifier.height(250.dp)) {
                    items(filtered, key = { it.id }) { ex ->
                        TextButton(
                            onClick = {
                                onSelect(ex.id, targetSets, targetReps.trim().takeIf { it.isNotEmpty() }, restSec)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = ex.localizedName(isUk),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = stringResource(ex.primaryMuscle.labelRes()),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ElectricBlue
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditDayExerciseDialog(
    item: RoutineDayExerciseWithExercise,
    isUk: Boolean,
    onSave: (targetSets: Int, targetReps: String?, restSec: Int?) -> Unit,
    onDismiss: () -> Unit
) {
    var setsText by remember(item.dayExercise.id) { mutableStateOf(item.dayExercise.targetSets.toString()) }
    var repsText by remember(item.dayExercise.id) { mutableStateOf(item.dayExercise.targetReps.orEmpty()) }
    var restSec by remember(item.dayExercise.id) { mutableStateOf(item.dayExercise.restSeconds ?: 90) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(item.exercise.localizedName(isUk)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = setsText,
                    onValueChange = { setsText = it },
                    label = { Text(stringResource(R.string.builder_target_sets_label)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = repsText,
                    onValueChange = { repsText = it },
                    label = { Text(stringResource(R.string.builder_target_reps_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(stringResource(R.string.active_rest_timer), style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(45, 60, 90, 120, 180).forEach { sec ->
                        FilterChip(
                            selected = restSec == sec,
                            onClick = { restSec = sec },
                            label = { Text("${sec}s", maxLines = 1) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val parsedSets = (setsText.toIntOrNull() ?: item.dayExercise.targetSets).coerceIn(1, 20)
                onSave(parsedSets, repsText.trim().takeIf { it.isNotEmpty() }, restSec)
            }) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateCustomExerciseDialog(
    isUk: Boolean,
    initialExercise: ExerciseEntity? = null,
    onCreate: (
        nameEn: String,
        nameUk: String,
        type: ExerciseType,
        primaryMuscle: Muscle,
        secondaryMuscles: List<Muscle>,
        calorieTier: CalorieTier
    ) -> Unit,
    onArchive: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    var namePrimary by remember(initialExercise?.id) {
        mutableStateOf(
            if (initialExercise == null) ""
            else if (isUk) initialExercise.nameUk else initialExercise.nameEn
        )
    }
    var nameAlt by remember(initialExercise?.id) {
        mutableStateOf(
            if (initialExercise == null) ""
            else if (isUk) initialExercise.nameEn else initialExercise.nameUk
        )
    }
    var type by remember(initialExercise?.id) { mutableStateOf(initialExercise?.type ?: ExerciseType.WEIGHTED) }
    var primaryMuscle by remember(initialExercise?.id) { mutableStateOf(initialExercise?.primaryMuscle ?: Muscle.CHEST) }
    val secondaries = remember(initialExercise?.id) {
        mutableStateListOf<Muscle>().apply {
            initialExercise?.secondaryMuscles?.let { addAll(it) }
        }
    }
    var showArchiveConfirm by remember { mutableStateOf(false) }

    val previewExercise = remember(primaryMuscle, secondaries.toList(), type) {
        ExerciseEntity(
            slug = "preview",
            nameEn = "Preview",
            nameUk = "Preview",
            type = type,
            primaryMuscle = primaryMuscle,
            secondaryMuscles = secondaries.toList(),
            calorieTier = CalorieTier.TIER_2_UPPER_COMPOUND
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (initialExercise != null) R.string.gym_edit_custom_ex_title
                    else R.string.gym_add_custom_exercise
                )
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MiniBodyMap(
                        muscleIntensity = muscleIntensityForExercise(previewExercise),
                        modifier = Modifier.size(60.dp)
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = namePrimary,
                            onValueChange = { namePrimary = it },
                            label = {
                                Text(stringResource(if (isUk) R.string.builder_ex_name_uk else R.string.builder_ex_name_en))
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = nameAlt,
                            onValueChange = { nameAlt = it },
                            label = {
                                Text(stringResource(if (isUk) R.string.builder_ex_name_en_opt else R.string.builder_ex_name_uk_opt))
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Text(stringResource(R.string.builder_ex_type_label), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        ExerciseType.WEIGHTED to R.string.ex_type_weighted,
                        ExerciseType.BODYWEIGHT to R.string.ex_type_bodyweight,
                        ExerciseType.CARDIO to R.string.ex_type_cardio
                    ).forEach { (et, labelRes) ->
                        FilterChip(
                            selected = type == et,
                            onClick = {
                                type = et
                                if (et == ExerciseType.CARDIO) {
                                    primaryMuscle = Muscle.CARDIO
                                    secondaries.clear()
                                } else if (primaryMuscle == Muscle.CARDIO) {
                                    primaryMuscle = Muscle.CHEST
                                }
                            },
                            label = { Text(stringResource(labelRes), maxLines = 1) }
                        )
                    }
                }

                if (type != ExerciseType.CARDIO) {
                    Text(stringResource(R.string.builder_primary_muscle), style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Muscle.entries.filter { it != Muscle.CARDIO }.forEach { m ->
                            FilterChip(
                                selected = primaryMuscle == m,
                                onClick = {
                                    primaryMuscle = m
                                    secondaries.remove(m)
                                },
                                label = { Text(stringResource(m.labelRes()), maxLines = 1) }
                            )
                        }
                    }

                    HorizontalDivider()
                    Text(stringResource(R.string.builder_secondary_muscles), style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Muscle.entries.filter { it != Muscle.CARDIO && it != primaryMuscle }.forEach { m ->
                            val selected = m in secondaries
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    if (selected) secondaries.remove(m) else if (secondaries.size < 4) secondaries.add(m)
                                },
                                label = { Text(stringResource(m.labelRes()), maxLines = 1) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = namePrimary.isNotBlank(),
                onClick = {
                    val en = if (isUk) nameAlt.ifBlank { namePrimary } else namePrimary
                    val uk = if (isUk) namePrimary else nameAlt.ifBlank { namePrimary }
                    val derivedTier = when {
                        type == ExerciseType.CARDIO -> CalorieTier.CARDIO
                        primaryMuscle in setOf(Muscle.QUADS, Muscle.HAMSTRINGS, Muscle.GLUTES, Muscle.BACK, Muscle.LATS, Muscle.LOWER_BACK) ->
                            CalorieTier.TIER_1_LOWER_COMPOUND
                        primaryMuscle in setOf(Muscle.CHEST, Muscle.FRONT_DELTS, Muscle.TRAPS) ->
                            CalorieTier.TIER_2_UPPER_COMPOUND
                        else -> CalorieTier.TIER_3_ISOLATION
                    }
                    onCreate(en, uk, type, primaryMuscle, secondaries.toList(), derivedTier)
                }
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (initialExercise != null && onArchive != null) {
                    TextButton(onClick = { showArchiveConfirm = true }) {
                        Text(
                            stringResource(R.string.gym_archive_custom_ex_btn),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
            }
        }
    )

    if (showArchiveConfirm && onArchive != null) {
        AlertDialog(
            onDismissRequest = { showArchiveConfirm = false },
            title = { Text(stringResource(R.string.gym_archive_custom_ex_confirm_title)) },
            text = { Text(stringResource(R.string.gym_archive_custom_ex_confirm_body)) },
            confirmButton = {
                TextButton(onClick = {
                    showArchiveConfirm = false
                    onArchive()
                }) {
                    Text(stringResource(R.string.gym_archive_custom_ex_btn), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showArchiveConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}
