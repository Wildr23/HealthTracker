package com.gymtracker.app.ui.insights

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Biotech
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gymtracker.app.R
import com.gymtracker.app.domain.IngredientTag
import com.gymtracker.app.domain.holistic.HolisticHealthSnapshot
import com.gymtracker.app.domain.holistic.StackOptimizationActionType
import com.gymtracker.app.domain.holistic.StackOptimizationItem
import com.gymtracker.app.domain.holistic.StackOptimizationType
import com.gymtracker.app.domain.holistic.StackSafetyBadge
import com.gymtracker.app.ui.theme.LocalAppSemanticColors
import com.gymtracker.app.ui.theme.ObsidianCard

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StackAndLabsIntelligenceCard(
    holistic: HolisticHealthSnapshot,
    optimizations: List<StackOptimizationItem>,
    isUk: Boolean,
    onAction: (StackOptimizationItem) -> Unit
) {
    val semantic = LocalAppSemanticColors.current
    val stapleOrder = listOf(
        IngredientTag.CREATINE to (if (isUk) "Креатин" else "Creatine"),
        IngredientTag.PROTEIN to (if (isUk) "Протеїн" else "Protein"),
        IngredientTag.VITAMIN_D3 to "D3",
        IngredientTag.OMEGA_3 to (if (isUk) "Омега-3" else "Omega-3"),
        IngredientTag.MAGNESIUM to (if (isUk) "Магній" else "Magnesium"),
        IngredientTag.ZINC to (if (isUk) "Цинк" else "Zinc")
    )
    val staplePills = stapleOrder.mapNotNull { (tag, label) ->
        holistic.stack.stapleByTag[tag]?.let { st -> label to st.adherencePercent }
    }

    ObsidianCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Biotech,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.insights_stack_labs_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                holistic.stack.overallAdherencePercent?.let { overall ->
                    val pillColor = when {
                        overall >= 80 -> semantic.statusGood
                        overall >= 60 -> semantic.statusCaution
                        else -> semantic.statusAlert
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = pillColor.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = "$overall%",
                            style = MaterialTheme.typography.labelMedium,
                            color = pillColor,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            if (staplePills.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    staplePills.forEach { (label, pct) ->
                        val c = when {
                            pct >= 80 -> semantic.statusGood
                            pct >= 60 -> semantic.statusCaution
                            else -> semantic.statusAlert
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = c.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = "$label $pct%",
                                style = MaterialTheme.typography.labelSmall,
                                color = c,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            if (optimizations.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = semantic.statusGood.copy(alpha = 0.12f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = semantic.statusGood,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.insights_stack_labs_all_good),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            } else {
                optimizations.take(5).forEach { item ->
                    StackOptimizationItemCard(
                        item = item,
                        isUk = isUk,
                        onAction = { onAction(item) }
                    )
                }
            }

            Text(
                text = stringResource(R.string.insights_stack_labs_disclaimer),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StackOptimizationItemCard(
    item: StackOptimizationItem,
    isUk: Boolean,
    onAction: () -> Unit
) {
    val semantic = LocalAppSemanticColors.current

    val (typeLabelRes, typeColor) = when (item.type) {
        StackOptimizationType.ADHERENCE_GAP -> R.string.insights_opt_type_adherence to semantic.statusCaution
        StackOptimizationType.DOSE_ADJUST -> R.string.insights_opt_type_dose to MaterialTheme.colorScheme.primary
        StackOptimizationType.NEW_CANDIDATE -> R.string.insights_opt_type_candidate to semantic.statusGood
        StackOptimizationType.SAFETY_CAUTION -> R.string.insights_opt_type_caution to semantic.statusAlert
    }

    val (safetyLabelRes, safetyColor, safetyIcon) = when (item.safetyBadge) {
        StackSafetyBadge.SAFETY_VERIFIED -> Triple(R.string.insights_safety_verified, semantic.statusGood, Icons.Default.VerifiedUser)
        StackSafetyBadge.SEPARATE_TIMING -> Triple(R.string.insights_safety_separate, semantic.statusCaution, Icons.Default.Schedule)
        StackSafetyBadge.DOCTOR_REVIEW_REQUIRED -> Triple(R.string.insights_safety_doctor, semantic.statusAlert, Icons.Default.HealthAndSafety)
    }

    val evidence = if (isUk) item.evidenceChipsUk else item.evidenceChipsEn
    val safetyNote = if (isUk) item.safetyNoteUk else item.safetyNoteEn

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = semantic.cardElevated,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Surface(shape = RoundedCornerShape(6.dp), color = typeColor.copy(alpha = 0.16f)) {
                    Text(
                        text = stringResource(typeLabelRes),
                        style = MaterialTheme.typography.labelSmall,
                        color = typeColor,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Surface(shape = RoundedCornerShape(6.dp), color = safetyColor.copy(alpha = 0.14f)) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(safetyIcon, contentDescription = null, tint = safetyColor, modifier = Modifier.size(12.dp))
                        Text(
                            text = stringResource(safetyLabelRes),
                            style = MaterialTheme.typography.labelSmall,
                            color = safetyColor,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }

            Text(
                text = if (isUk) item.titleUk else item.titleEn,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = if (isUk) item.reasonUk else item.reasonEn,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (evidence.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    evidence.forEach { chip ->
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = semantic.cardSurface
                        ) {
                            Text(
                                text = chip,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            if (!safetyNote.isNullOrBlank()) {
                Text(
                    text = safetyNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = safetyColor,
                    fontWeight = FontWeight.Medium
                )
            }

            val (btnLabelRes, btnIcon, isPrimary) = when (item.actionType) {
                StackOptimizationActionType.ADD_TO_STACK -> Triple(R.string.insights_action_add_to_stack, Icons.Default.Add, true)
                StackOptimizationActionType.ADJUST_DOSE -> Triple(R.string.insights_action_adjust_dose, Icons.Default.Tune, false)
                StackOptimizationActionType.OPEN_STACK -> Triple(R.string.insights_action_open_stack, Icons.Default.Medication, false)
                StackOptimizationActionType.OPEN_LABS -> Triple(R.string.insights_action_open_labs, Icons.Default.Biotech, false)
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (isPrimary) {
                    Button(
                        onClick = onAction,
                        shape = RoundedCornerShape(18.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(btnIcon, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(btnLabelRes), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } else {
                    OutlinedButton(
                        onClick = onAction,
                        shape = RoundedCornerShape(18.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(btnIcon, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(btnLabelRes), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
