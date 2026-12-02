package com.gymtracker.app.ui.health

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.fragment.app.FragmentActivity
import com.gymtracker.app.R
import com.gymtracker.app.data.db.AllergyRecordEntity
import com.gymtracker.app.data.db.AllergyType
import com.gymtracker.app.data.db.DoctorVisitEntity
import com.gymtracker.app.data.db.MealRelation
import com.gymtracker.app.data.db.MedicalCaseStatus
import com.gymtracker.app.data.db.MedicalPrescriptionEntity
import com.gymtracker.app.data.db.SupplementUnit
import com.gymtracker.app.domain.MedicalSafetyAlert
import com.gymtracker.app.domain.MedicalSafetySeverity
import com.gymtracker.app.domain.ParsedPrescriptionDraft
import com.gymtracker.app.domain.ParsedVisitDraft
import com.gymtracker.app.domain.PrescriptionTextParser
import com.gymtracker.app.ui.common.formatDateShort
import com.gymtracker.app.ui.common.promptEmrBiometricUnlock
import com.gymtracker.app.ui.scale.ScaleBadgePill
import com.gymtracker.app.ui.theme.CardElevated
import com.gymtracker.app.ui.theme.CoralEnergy
import com.gymtracker.app.ui.theme.ElectricBlue
import com.gymtracker.app.ui.theme.EmeraldRest
import com.gymtracker.app.ui.theme.GoldPr
import com.gymtracker.app.ui.theme.ObsidianCard
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDate

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EmrBiometricLockCard(
    onUnlocked: () -> Unit,
    onUnlockError: (String) -> Unit
) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val promptTitle = stringResource(R.string.health_emr_lock_title)
    val promptSubtitle = stringResource(R.string.health_emr_lock_desc)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ObsidianCard(highlightedBorder = ElectricBlue, modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Default.Lock, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(40.dp))
                Text(promptTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    text = promptSubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = {
                        if (activity != null) {
                            promptEmrBiometricUnlock(
                                activity = activity,
                                title = promptTitle,
                                subtitle = promptSubtitle,
                                onSuccess = onUnlocked,
                                onError = onUnlockError
                            )
                        } else {
                            onUnlocked()
                        }
                    },
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Fingerprint, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.health_emr_unlock_btn))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EmrMedicalCardContent(
    state: HealthUiState,
    isUk: Boolean,
    onScanUri: (Uri) -> Unit,
    onImportAttachment: (Uri, (String) -> Unit) -> Unit,
    onOpenAttachment: (String) -> Unit,
    onSaveVisit: (DoctorVisitEntity, List<MedicalPrescriptionEntity>, String?) -> Unit,
    onDeleteVisit: (Long) -> Unit,
    onUpdateCaseStatus: (Long, MedicalCaseStatus) -> Unit,
    onDeleteCase: (Long) -> Unit,
    onImportRxToStack: (Long) -> Unit,
    onDeleteRx: (Long) -> Unit,
    onSaveAllergy: (AllergyRecordEntity) -> Unit,
    onDeleteAllergy: (Long) -> Unit,
    onBuildDoctorBrief: () -> String,
    onBriefCopied: () -> Unit,
    onEvaluateDraftAlerts: (String, String?) -> List<MedicalSafetyAlert>,
    onDismissOcrDraft: () -> Unit,
    onSwitchDraftToLab: () -> Unit = {},
    onEnhanceOcrWithGemini: () -> Unit = {},
    onRunDeepMedicalAi: () -> Unit = {},
    onDismissDeepMedicalAi: () -> Unit = {}
) {
    val context = LocalContext.current
    var showAddAllergyDialog by rememberSaveable { mutableStateOf(false) }
    var allergiesExpanded by rememberSaveable { mutableStateOf(false) }
    var showBriefDialog by rememberSaveable { mutableStateOf(false) }
    var showManualVisitSheet by rememberSaveable { mutableStateOf(false) }
    var pendingDeleteCaseId by rememberSaveable { mutableStateOf<Long?>(null) }
    var pendingDeleteVisitId by rememberSaveable { mutableStateOf<Long?>(null) }

    val scanPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onScanUri(uri)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (state.isOcrScanning) {
            item {
                ObsidianCard(highlightedBorder = ElectricBlue, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.health_emr_ocr_scanning), style = MaterialTheme.typography.labelLarge)
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }

        // 1. Compact Action Strip (Scan PDF/Photo | Doctor Brief | + Visit)
        item {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { scanPicker.launch(arrayOf("application/pdf", "image/*")) },
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Default.DocumentScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.health_emr_scan_btn), maxLines = 1)
                }
                OutlinedButton(
                    onClick = { showBriefDialog = true },
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.health_emr_brief_btn), maxLines = 1)
                }
                OutlinedButton(
                    onClick = { showManualVisitSheet = true },
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text(stringResource(R.string.health_emr_add_visit_btn), maxLines = 1)
                }
                if (state.hasGeminiApiKey) {
                    OutlinedButton(
                        onClick = onRunDeepMedicalAi,
                        enabled = !state.isRunningDeepMedicalAi,
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Text(
                            text = if (state.isRunningDeepMedicalAi) {
                                if (isUk) "AI аналіз..." else "AI analyzing..."
                            } else {
                                if (isUk) "✨ AI-розбір для лікаря" else "✨ AI Doctor Analysis"
                            },
                            maxLines = 1
                        )
                    }
                }
            }
        }

        if (state.deepMedicalAnalysisMarkdown != null || state.deepMedicalAnalysisError != null) {
            item {
                ObsidianCard(highlightedBorder = ElectricBlue, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = (if (isUk) "Клінічний AI-розбір" else "Clinical AI Analysis") +
                                    (state.deepMedicalAnalysisModel?.let { " • $it" }.orEmpty()),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = ElectricBlue,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = onDismissDeepMedicalAi) {
                                Icon(Icons.Default.Close, contentDescription = null)
                            }
                        }
                        state.deepMedicalAnalysisError?.let { err ->
                            Text(err, style = MaterialTheme.typography.bodySmall, color = CoralEnergy)
                        }
                        state.deepMedicalAnalysisMarkdown?.let { md ->
                            SelectionContainer {
                                Text(
                                    text = md.replace("**", ""),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.health_emr_safety_disclaimer),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        // 2. Collapsible Allergy & Side-Effect Passport
        item {
            val activeAllergies = state.allergies.filter { it.deletedAt == null }
            val borderCol = if (activeAllergies.isNotEmpty()) CoralEnergy else null
            ObsidianCard(highlightedBorder = borderCol, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { allergiesExpanded = !allergiesExpanded },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.Warning,
                            contentDescription = null,
                            tint = if (activeAllergies.isNotEmpty()) CoralEnergy else ElectricBlue,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.health_emr_allergies_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        ScaleBadgePill(
                            text = "${activeAllergies.size}",
                            color = if (activeAllergies.isNotEmpty()) CoralEnergy else EmeraldRest
                        )
                        Icon(
                            if (allergiesExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null
                        )
                    }

                    AnimatedVisibility(visible = allergiesExpanded) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (activeAllergies.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.health_emr_allergies_empty),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                activeAllergies.forEach { a ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${a.substanceName} (${a.severity1To5}/5)",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = CoralEnergy,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = a.reaction,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(onClick = { onDeleteAllergy(a.id) }) {
                                            Icon(Icons.Default.Delete, contentDescription = null)
                                        }
                                    }
                                }
                            }
                            OutlinedButton(
                                onClick = { showAddAllergyDialog = true },
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text(stringResource(R.string.health_emr_allergy_add))
                            }
                        }
                    }
                }
            }
        }

        // 3. Medical Cases Summary
        if (state.medicalCases.isNotEmpty()) {
            item {
                Text(
                    text = if (isUk) "Медичні кейси" else "Medical Cases",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            items(state.medicalCases, key = { "case_${it.id}" }) { mc ->
                val badgeCol = when (mc.status) {
                    MedicalCaseStatus.ACTIVE -> GoldPr
                    MedicalCaseStatus.CHRONIC -> ElectricBlue
                    MedicalCaseStatus.RESOLVED -> EmeraldRest
                }
                val statusLbl = when (mc.status) {
                    MedicalCaseStatus.ACTIVE -> if (isUk) "Активний" else "Active"
                    MedicalCaseStatus.CHRONIC -> if (isUk) "Хронічний" else "Chronic"
                    MedicalCaseStatus.RESOLVED -> if (isUk) "Закритий" else "Resolved"
                }
                ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = mc.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            ScaleBadgePill(text = statusLbl, color = badgeCol)
                            IconButton(onClick = { pendingDeleteCaseId = mc.id }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        }
                        Text(
                            text = "${formatDateShort(mc.startDate)}${mc.followUpDate?.let { " • контроль ${formatDateShort(it)}" } ?: ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (mc.status != MedicalCaseStatus.RESOLVED) {
                            TextButton(
                                onClick = { onUpdateCaseStatus(mc.id, MedicalCaseStatus.RESOLVED) },
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = EmeraldRest, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (isUk) "Позначити завершеним" else "Mark resolved", color = EmeraldRest)
                            }
                        }
                    }
                }
            }
        }

        // 4. Doctor Visits + Linked Prescriptions
        if (state.doctorVisits.isEmpty()) {
            item {
                ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.health_emr_cases_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(state.doctorVisits, key = { "visit_${it.id}" }) { visit ->
                val visitRxs = state.prescriptions.filter { it.visitId == visit.id }
                val attachments = remember(visit.attachmentPathsJson) {
                    runCatching { Json.decodeFromString<List<String>>(visit.attachmentPathsJson) }.getOrDefault(emptyList())
                }
                ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = listOfNotNull(
                                        visit.specialty.takeIf { it.isNotBlank() },
                                        visit.clinicName
                                    ).joinToString(" • ").ifBlank { if (isUk) "Консультація" else "Doctor Visit" },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = listOfNotNull(
                                        formatDateShort(visit.visitDate),
                                        visit.doctorName
                                    ).joinToString(" • "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { pendingDeleteVisitId = visit.id }) {
                                Icon(Icons.Default.Delete, contentDescription = null)
                            }
                        }

                        visit.diagnosis?.takeIf { it.isNotBlank() }?.let { diag ->
                            Text(
                                text = (if (isUk) "Діагноз: " else "Diagnosis: ") + diag,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = ElectricBlue
                            )
                        }
                        visit.complaints?.takeIf { it.isNotBlank() }?.let { comp ->
                            Text(
                                text = (if (isUk) "Скарги: " else "Complaints: ") + comp,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (attachments.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                attachments.forEachIndexed { idx, path ->
                                    AssistChip(
                                        onClick = { onOpenAttachment(path) },
                                        leadingIcon = { Icon(Icons.Default.AttachFile, contentDescription = null, modifier = Modifier.size(15.dp)) },
                                        label = {
                                            val name = File(path).name.take(18).ifBlank { "Doc ${idx + 1}" }
                                            Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    )
                                }
                            }
                        }

                        if (visitRxs.isNotEmpty()) {
                            HorizontalDivider()
                            visitRxs.forEach { rx ->
                                val alerts = state.rxSafetyAlerts[rx.id].orEmpty()
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = CardElevated,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(Icons.Default.Medication, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(18.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "${rx.medicationName} (${rx.doseAmount} × ${rx.timesPerDay}/д)",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Text(
                                                    text = listOfNotNull(
                                                        mealRelationLabel(rx.mealRelation, isUk),
                                                        rx.durationDays?.let { if (isUk) "$it дн." else "${it}d" }
                                                    ).joinToString(" • "),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            if (rx.linkedSupplementId != null) {
                                                ScaleBadgePill(stringResource(R.string.health_emr_in_stack), EmeraldRest)
                                            } else {
                                                OutlinedButton(
                                                    onClick = { onImportRxToStack(rx.id) },
                                                    shape = RoundedCornerShape(12.dp),
                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                                                ) {
                                                    Text(stringResource(R.string.health_emr_to_stack), maxLines = 1)
                                                }
                                            }
                                            IconButton(onClick = { onDeleteRx(rx.id) }, modifier = Modifier.size(28.dp)) {
                                                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                        alerts.forEach { alert ->
                                            val col = when (alert.severity) {
                                                MedicalSafetySeverity.CRITICAL -> CoralEnergy
                                                MedicalSafetySeverity.WARNING -> GoldPr
                                                MedicalSafetySeverity.INFO -> ElectricBlue
                                            }
                                            Text(
                                                text = "⚠️ " + if (isUk) alert.titleUk else alert.titleEn,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = col,
                                                fontWeight = FontWeight.SemiBold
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
    }

    if (showAddAllergyDialog) {
        var substance by remember { mutableStateOf("") }
        var reaction by remember { mutableStateOf("") }
        var sev by remember { mutableIntStateOf(4) }
        var aType by remember { mutableStateOf(AllergyType.DRUG_ALLERGY) }
        AlertDialog(
            onDismissRequest = { showAddAllergyDialog = false },
            title = { Text(stringResource(R.string.health_emr_allergy_add)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            AllergyType.DRUG_ALLERGY to (if (isUk) "Алергія" else "Allergy"),
                            AllergyType.SIDE_EFFECT to (if (isUk) "Побічка" else "Side Effect")
                        ).forEach { (t, lbl) ->
                            FilterChip(selected = aType == t, onClick = { aType = t }, label = { Text(lbl, maxLines = 1) })
                        }
                    }
                    OutlinedTextField(
                        value = substance,
                        onValueChange = { substance = it },
                        label = { Text(if (isUk) "Речовина (напр. Пеніцилін / Ібупрофен)" else "Substance (e.g. Penicillin)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = reaction,
                        onValueChange = { reaction = it },
                        label = { Text(if (isUk) "Реакція (напр. Висип / Біль у шлунку)" else "Reaction") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        (1..5).forEach { s ->
                            FilterChip(selected = sev == s, onClick = { sev = s }, label = { Text("$s") })
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = substance.isNotBlank() && reaction.isNotBlank(),
                    onClick = {
                        onSaveAllergy(
                            AllergyRecordEntity(
                                substanceName = substance.trim(),
                                type = aType,
                                reaction = reaction.trim(),
                                severity1To5 = sev,
                                recordedDate = LocalDate.now()
                            )
                        )
                        showAddAllergyDialog = false
                    }
                ) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                TextButton(onClick = { showAddAllergyDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    if (showBriefDialog) {
        val briefText = remember(state.allergies, state.prescriptions, state.activeStack, state.labReports) {
            onBuildDoctorBrief()
        }
        AlertDialog(
            onDismissRequest = { showBriefDialog = false },
            title = { Text(stringResource(R.string.health_emr_brief_title)) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(briefText, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, briefText)
                    }
                    context.startActivity(Intent.createChooser(shareIntent, context.getString(R.string.health_emr_brief_title)))
                }) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isUk) "Поділитися" else "Share")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("DoctorBrief", briefText))
                        onBriefCopied()
                        showBriefDialog = false
                    }) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isUk) "Копіювати" else "Copy")
                    }
                    TextButton(onClick = { showBriefDialog = false }) { Text(stringResource(R.string.action_close)) }
                }
            }
        )
    }

    val ocrDraft = state.pendingOcrDraft
    if (showManualVisitSheet || ocrDraft != null) {
        VisitEditorDialog(
            initialDraft = ocrDraft,
            initialAttachmentPath = state.pendingOcrAttachmentPath,
            ocrError = state.pendingOcrError,
            hasGeminiApiKey = state.hasGeminiApiKey,
            isUk = isUk,
            onImportAttachment = onImportAttachment,
            onEvaluateAlerts = onEvaluateDraftAlerts,
            onEnhanceWithGemini = onEnhanceOcrWithGemini,
            onSwitchToLab = if (ocrDraft != null && ocrDraft.rawText.isNotBlank()) {
                {
                    showManualVisitSheet = false
                    onSwitchDraftToLab()
                }
            } else null,
            onDismiss = {
                showManualVisitSheet = false
                if (ocrDraft != null) onDismissOcrDraft()
            },
            onSave = { visit, rxs, caseTitle ->
                onSaveVisit(visit, rxs, caseTitle)
                showManualVisitSheet = false
                if (ocrDraft != null) onDismissOcrDraft()
            }
        )
    }

    pendingDeleteCaseId?.let { caseId ->
        AlertDialog(
            onDismissRequest = { pendingDeleteCaseId = null },
            title = { Text(stringResource(R.string.action_confirm_delete_title)) },
            text = { Text(stringResource(R.string.action_confirm_delete_body)) },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteCase(caseId)
                    pendingDeleteCaseId = null
                }) {
                    Text(stringResource(R.string.action_delete), color = CoralEnergy)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteCaseId = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    pendingDeleteVisitId?.let { visitId ->
        AlertDialog(
            onDismissRequest = { pendingDeleteVisitId = null },
            title = { Text(stringResource(R.string.action_confirm_delete_title)) },
            text = { Text(stringResource(R.string.action_confirm_delete_body)) },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteVisit(visitId)
                    pendingDeleteVisitId = null
                }) {
                    Text(stringResource(R.string.action_delete), color = CoralEnergy)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteVisitId = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun VisitEditorDialog(
    initialDraft: ParsedVisitDraft?,
    initialAttachmentPath: String?,
    ocrError: String?,
    hasGeminiApiKey: Boolean = false,
    isUk: Boolean,
    onImportAttachment: (Uri, (String) -> Unit) -> Unit,
    onEvaluateAlerts: (String, String?) -> List<MedicalSafetyAlert>,
    onEnhanceWithGemini: () -> Unit = {},
    onSwitchToLab: (() -> Unit)?,
    onDismiss: () -> Unit,
    onSave: (DoctorVisitEntity, List<MedicalPrescriptionEntity>, String?) -> Unit
) {
    var dateStr by remember(initialDraft) { mutableStateOf((initialDraft?.visitDate ?: LocalDate.now()).toString()) }
    var clinic by remember(initialDraft) { mutableStateOf(initialDraft?.clinicName.orEmpty()) }
    var doctor by remember(initialDraft) { mutableStateOf(initialDraft?.doctorName.orEmpty()) }
    var specialty by remember(initialDraft) { mutableStateOf(initialDraft?.specialty.orEmpty()) }
    var diagnosis by remember(initialDraft) { mutableStateOf(initialDraft?.diagnosis.orEmpty()) }
    var complaints by remember(initialDraft) { mutableStateOf(initialDraft?.complaints.orEmpty()) }
    var conclusionNotes by remember(initialDraft) { mutableStateOf(initialDraft?.conclusionNotes.orEmpty()) }
    var caseTitle by remember(initialDraft) { mutableStateOf(initialDraft?.diagnosis.orEmpty()) }
    var followUpStr by remember(initialDraft) { mutableStateOf(initialDraft?.followUpDate?.toString().orEmpty()) }
    var attachedPaths by remember(initialAttachmentPath) {
        mutableStateOf(listOfNotNull(initialAttachmentPath))
    }

    val rxDrafts = remember(initialDraft) {
        mutableStateListOf<ParsedPrescriptionDraft>().apply {
            if (initialDraft != null) addAll(initialDraft.prescriptions)
        }
    }
    var showAddRxRow by rememberSaveable { mutableStateOf(false) }
    var rawTextExpanded by rememberSaveable { mutableStateOf(false) }
    var showDiscardConfirm by rememberSaveable { mutableStateOf(false) }

    val canSave = specialty.isNotBlank() || diagnosis.isNotBlank() || clinic.isNotBlank() || rxDrafts.isNotEmpty()
    val hasChanges = clinic.isNotBlank() || doctor.isNotBlank() || specialty.isNotBlank() ||
        diagnosis.isNotBlank() || complaints.isNotBlank() || conclusionNotes.isNotBlank() ||
        rxDrafts.isNotEmpty() || attachedPaths.isNotEmpty()

    val requestClose = {
        if (hasChanges) showDiscardConfirm = true else onDismiss()
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            onImportAttachment(uri) { savedPath ->
                attachedPaths = (attachedPaths + savedPath).distinct()
            }
        }
    }

    Dialog(
        onDismissRequest = requestClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false,
            dismissOnBackPress = false
        )
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    navigationIcon = {
                        IconButton(onClick = requestClose) {
                            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_close))
                        }
                    },
                    title = {
                        Text(
                            text = if (initialDraft != null) stringResource(R.string.health_emr_ocr_review_title)
                            else stringResource(R.string.health_emr_add_visit_btn),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    actions = {
                        TextButton(
                            enabled = canSave,
                            onClick = {
                                val vDate = runCatching { LocalDate.parse(dateStr.trim()) }.getOrDefault(LocalDate.now())
                                val fDate = followUpStr.trim().takeIf { it.isNotEmpty() }
                                    ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                                val visit = DoctorVisitEntity(
                                    visitDate = vDate,
                                    clinicName = clinic.trim().takeIf { it.isNotEmpty() },
                                    doctorName = doctor.trim().takeIf { it.isNotEmpty() },
                                    specialty = specialty.trim().ifBlank { if (isUk) "Консультація" else "Consultation" },
                                    complaints = complaints.trim().takeIf { it.isNotEmpty() },
                                    diagnosis = diagnosis.trim().takeIf { it.isNotEmpty() },
                                    conclusionNotes = conclusionNotes.trim().takeIf { it.isNotEmpty() },
                                    attachmentPathsJson = Json.encodeToString(attachedPaths),
                                    followUpDate = fDate
                                )
                                val rxEntities = rxDrafts.map { d ->
                                    MedicalPrescriptionEntity(
                                        medicationName = d.medicationName,
                                        activeIngredient = d.activeIngredient,
                                        doseAmount = d.doseAmount,
                                        unit = d.unit,
                                        timesPerDay = d.timesPerDay,
                                        mealRelation = d.mealRelation,
                                        durationDays = d.durationDays,
                                        startDate = vDate,
                                        endDate = d.durationDays?.let { vDate.plusDays((it - 1).coerceAtLeast(0).toLong()) },
                                        instructions = d.instructions
                                    )
                                }
                                onSave(visit, rxEntities, caseTitle.trim().takeIf { it.isNotEmpty() })
                            }
                        ) {
                            Text(stringResource(R.string.action_save), fontWeight = FontWeight.Bold)
                        }
                    }
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (ocrError != null && initialDraft?.prescriptions.isNullOrEmpty()) {
                    Text(
                        text = stringResource(R.string.health_emr_ocr_failed),
                        style = MaterialTheme.typography.bodySmall,
                        color = GoldPr
                    )
                }

                if (hasGeminiApiKey && !attachedPaths.isEmpty()) {
                    AssistChip(
                        onClick = onEnhanceWithGemini,
                        label = { Text(stringResource(R.string.health_ocr_gemini_btn)) }
                    )
                }

                if (onSwitchToLab != null) {
                    AssistChip(
                        onClick = onSwitchToLab,
                        label = { Text(stringResource(R.string.health_emr_switch_to_lab)) }
                    )
                }

                if (!initialDraft?.rawText.isNullOrBlank()) {
                    ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { rawTextExpanded = !rawTextExpanded },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = stringResource(R.string.health_ocr_raw_text_toggle),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = ElectricBlue,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Icon(
                                    if (rawTextExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = null,
                                    tint = ElectricBlue
                                )
                            }
                            AnimatedVisibility(visible = rawTextExpanded) {
                                SelectionContainer {
                                    Text(
                                        text = initialDraft?.rawText.orEmpty(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = dateStr,
                        onValueChange = { dateStr = it },
                        label = { Text(if (isUk) "Дата візиту" else "Visit Date") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = clinic,
                        onValueChange = { clinic = it },
                        label = { Text(if (isUk) "Клініка" else "Clinic") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("ОН Клінік Одеса", "Одрекс", "Інто-Сана").forEach { c ->
                        AssistChip(onClick = { clinic = c }, label = { Text(c, maxLines = 1) })
                    }
                    AssistChip(
                        onClick = { filePicker.launch(arrayOf("application/pdf", "image/*")) },
                        leadingIcon = { Icon(Icons.Default.AttachFile, contentDescription = null, modifier = Modifier.size(15.dp)) },
                        label = {
                            Text(
                                if (attachedPaths.isNotEmpty()) "${attachedPaths.size} файл(и) ✓"
                                else stringResource(R.string.health_labs_attach_btn)
                            )
                        }
                    )
                }

                OutlinedTextField(
                    value = specialty,
                    onValueChange = { specialty = it },
                    label = { Text(if (isUk) "Спеціаліст (ЛОР / Невролог / Терапевт)" else "Specialty") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = doctor,
                    onValueChange = { doctor = it },
                    label = { Text(if (isUk) "ПІБ лікаря (опц.)" else "Doctor Name (opt.)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = diagnosis,
                    onValueChange = {
                        diagnosis = it
                        if (caseTitle.isBlank()) caseTitle = it
                    },
                    label = { Text(if (isUk) "Діагноз / Висновок" else "Diagnosis / Summary") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = complaints,
                    onValueChange = { complaints = it },
                    label = { Text(if (isUk) "Скарги (опц.)" else "Complaints (opt.)") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = conclusionNotes,
                    onValueChange = { conclusionNotes = it },
                    label = { Text(if (isUk) "Коментар / Рекомендації лікаря (опц.)" else "Doctor Notes / Advice (opt.)") },
                    minLines = 2,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = followUpStr,
                    onValueChange = { followUpStr = it },
                    label = { Text(if (isUk) "Контрольний візит РРРР-ММ-ДД (опц.)" else "Follow-up YYYY-MM-DD (opt.)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = caseTitle,
                    onValueChange = { caseTitle = it },
                    label = { Text(if (isUk) "Назва кейсу (групує візити й ліки)" else "Medical Case Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (isUk) "Призначені ліки (${rxDrafts.size})" else "Prescriptions (${rxDrafts.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    TextButton(onClick = { showAddRxRow = !showAddRxRow }) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isUk) "Додати ліки" else "Add Rx")
                    }
                }

                if (showAddRxRow) {
                    var newMedName by remember { mutableStateOf("") }
                    var newTimes by remember { mutableIntStateOf(2) }
                    var newDays by remember { mutableStateOf("7") }
                    var newMeal by remember { mutableStateOf(MealRelation.AFTER_MEAL) }
                    ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = newMedName,
                                onValueChange = { newMedName = it },
                                label = { Text(if (isUk) "Назва препарату" else "Medication Name") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = newDays,
                                    onValueChange = { newDays = it },
                                    label = { Text(if (isUk) "Днів" else "Days") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                (1..3).forEach { cnt ->
                                    FilterChip(
                                        selected = newTimes == cnt,
                                        onClick = { newTimes = cnt },
                                        label = { Text("${cnt}x") }
                                    )
                                }
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(
                                    MealRelation.EMPTY_STOMACH,
                                    MealRelation.BEFORE_MEAL,
                                    MealRelation.AFTER_MEAL,
                                    MealRelation.BEDTIME
                                ).forEach { mr ->
                                    FilterChip(
                                        selected = newMeal == mr,
                                        onClick = { newMeal = mr },
                                        label = { Text(mealRelationLabel(mr, isUk), maxLines = 1) }
                                    )
                                }
                            }
                            Button(
                                enabled = newMedName.isNotBlank(),
                                onClick = {
                                    rxDrafts += ParsedPrescriptionDraft(
                                        medicationName = newMedName.trim(),
                                        activeIngredient = PrescriptionTextParser.inferActiveIngredient(newMedName),
                                        timesPerDay = newTimes,
                                        mealRelation = newMeal,
                                        durationDays = newDays.toIntOrNull()?.coerceIn(1, 365)
                                    )
                                    newMedName = ""
                                    showAddRxRow = false
                                }
                            ) { Text(stringResource(R.string.action_save)) }
                        }
                    }
                }

                rxDrafts.forEachIndexed { idx, draft ->
                    val alerts = onEvaluateAlerts(draft.medicationName, draft.activeIngredient)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = CardElevated,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${draft.medicationName} (${draft.doseAmount} × ${draft.timesPerDay}/д)",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = listOfNotNull(
                                            mealRelationLabel(draft.mealRelation, isUk),
                                            draft.durationDays?.let { if (isUk) "$it дн." else "${it}d" }
                                        ).joinToString(" • "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { rxDrafts.removeAt(idx) }) {
                                    Icon(Icons.Default.Delete, contentDescription = null)
                                }
                            }
                            alerts.forEach { a ->
                                val col = if (a.severity == MedicalSafetySeverity.CRITICAL) CoralEnergy else GoldPr
                                Text(
                                    text = "⚠️ " + if (isUk) a.titleUk else a.titleEn,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = col,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showDiscardConfirm) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirm = false },
            title = { Text(stringResource(R.string.health_editor_discard_title)) },
            confirmButton = {
                Button(
                    onClick = {
                        showDiscardConfirm = false
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CoralEnergy)
                ) {
                    Text(stringResource(R.string.health_editor_discard_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

private fun mealRelationLabel(mr: MealRelation, isUk: Boolean): String = when (mr) {
    MealRelation.ANYTIME -> if (isUk) "Будь-коли" else "Anytime"
    MealRelation.BEFORE_MEAL -> if (isUk) "До їжі" else "Before meal"
    MealRelation.WITH_MEAL -> if (isUk) "Під час їжі" else "With meal"
    MealRelation.AFTER_MEAL -> if (isUk) "Після їжі" else "After meal"
    MealRelation.EMPTY_STOMACH -> if (isUk) "Натще" else "Empty stomach"
    MealRelation.BEDTIME -> if (isUk) "Перед сном" else "Bedtime"
}
