package com.gymtracker.app.ui.health

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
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
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.material.icons.filled.Edit
import com.gymtracker.app.data.db.MedicalCaseEntity
import com.gymtracker.app.data.db.MedicalCaseStatus
import com.gymtracker.app.data.db.MedicalPrescriptionEntity
import com.gymtracker.app.data.db.SupplementUnit
import com.gymtracker.app.domain.MedicalSafetyAlert
import com.gymtracker.app.domain.MedicalSafetySeverity
import com.gymtracker.app.domain.ParsedPrescriptionDraft
import com.gymtracker.app.domain.ParsedVisitDraft
import com.gymtracker.app.domain.PrescriptionTextParser
import com.gymtracker.app.ui.common.PhotoSourcePickerDialog
import com.gymtracker.app.ui.common.formatDateShort
import com.gymtracker.app.ui.common.promptEmrBiometricUnlock
import com.gymtracker.app.ui.common.rememberPrivateCameraLauncher
import com.gymtracker.app.ui.scale.ScaleBadgePill
import com.gymtracker.app.ui.theme.CardElevated
import com.gymtracker.app.ui.theme.CoralEnergy
import com.gymtracker.app.ui.theme.ElectricBlue
import com.gymtracker.app.ui.theme.EmeraldRest
import com.gymtracker.app.ui.theme.GoldPr
import com.gymtracker.app.ui.theme.ObsidianCard
import kotlinx.coroutines.launch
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
    onScanUri: (Uri, File?) -> Unit,
    onImportAttachment: (Uri, File?, (String) -> Unit) -> Unit,
    onCameraError: (String) -> Unit = {},
    onOpenAttachment: (String) -> Unit,
    onSaveVisit: (DoctorVisitEntity, List<MedicalPrescriptionEntity>, String?) -> Unit,
    onDeleteVisit: (Long) -> Unit,
    onUpdateCaseStatus: (Long, MedicalCaseStatus) -> Unit,
    onSaveCase: (MedicalCaseEntity) -> Unit = {},
    onDeleteCase: (Long) -> Unit,
    onImportRxToStack: (Long) -> Unit,
    onDeleteRx: (Long) -> Unit,
    onSaveAllergy: (AllergyRecordEntity) -> Unit,
    onDeleteAllergy: (Long) -> Unit,
    onBuildDoctorBrief: () -> String,
    onBriefCopied: () -> Unit,
    onEvaluateDraftAlerts: (String, String?) -> List<MedicalSafetyAlert>,
    onDismissOcrDraft: () -> Unit,
    onClearOcrDraftAfterSave: () -> Unit = onDismissOcrDraft,
    onSwitchDraftToLab: () -> Unit = {},
    onEnhanceOcrWithGemini: (String?) -> Unit = {},
    onRunDeepMedicalAi: () -> Unit = {},
    onDismissDeepMedicalAi: () -> Unit = {}
) {
    val context = LocalContext.current
    var showAddAllergyDialog by rememberSaveable { mutableStateOf(false) }
    var allergiesExpanded by rememberSaveable { mutableStateOf(false) }
    var showBriefDialog by rememberSaveable { mutableStateOf(false) }
    var showManualVisitSheet by rememberSaveable { mutableStateOf(false) }
    var editingVisitId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editingCaseId by rememberSaveable { mutableStateOf<Long?>(null) }
    var pendingDeleteCaseId by rememberSaveable { mutableStateOf<Long?>(null) }
    var pendingDeleteVisitId by rememberSaveable { mutableStateOf<Long?>(null) }
    var pendingDeleteAllergyId by rememberSaveable { mutableStateOf<Long?>(null) }
    var pendingDeleteRxId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showScanSourceDialog by rememberSaveable { mutableStateOf(false) }
    val activeSuppIds = remember(state.activeStack) {
        state.activeStack.filter { it.item.deletedAt == null }.map { it.item.id }.toSet()
    }

    val scanPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onScanUri(uri, null)
    }
    val scanCameraLauncher = rememberPrivateCameraLauncher(
        onPhotoCaptured = { uri, file -> onScanUri(uri, file) },
        onError = onCameraError
    )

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
                    onClick = { showScanSourceDialog = true },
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
                                        IconButton(
                                            onClick = { pendingDeleteAllergyId = a.id },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.action_delete))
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
                            IconButton(onClick = { editingCaseId = mc.id }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.health_emr_edit_case_cd), tint = ElectricBlue, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { pendingDeleteCaseId = mc.id }, modifier = Modifier.size(32.dp)) {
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
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { editingVisitId = visit.id }) {
                                    Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.health_emr_edit_visit_cd), tint = ElectricBlue)
                                }
                                IconButton(onClick = { pendingDeleteVisitId = visit.id }) {
                                    Icon(Icons.Default.Delete, contentDescription = null)
                                }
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
                                            val isStillInStack = rx.linkedSupplementId != null && rx.linkedSupplementId in activeSuppIds
                                            if (isStillInStack) {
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
                                            IconButton(
                                                onClick = { pendingDeleteRxId = rx.id },
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.Delete,
                                                    contentDescription = stringResource(R.string.action_delete),
                                                    modifier = Modifier.size(20.dp)
                                                )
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
    val editingVisit = remember(editingVisitId, state.doctorVisits) {
        editingVisitId?.let { id -> state.doctorVisits.firstOrNull { it.id == id } }
    }
    if (showManualVisitSheet || ocrDraft != null || editingVisit != null) {
        val editingRxs = remember(editingVisit?.id, state.prescriptions) {
            editingVisit?.let { v -> state.prescriptions.filter { it.visitId == v.id && it.deletedAt == null } }.orEmpty()
        }
        VisitEditorDialog(
            initialDraft = if (editingVisit != null) null else ocrDraft,
            editingVisit = editingVisit,
            editingPrescriptions = editingRxs,
            existingCases = state.medicalCases.filter { it.deletedAt == null },
            initialAttachmentPath = if (editingVisit != null) null else state.pendingOcrAttachmentPath,
            ocrError = state.pendingOcrError,
            isScanningOcr = state.isOcrScanning,
            hasGeminiApiKey = state.hasGeminiApiKey,
            isUk = isUk,
            onImportAttachment = onImportAttachment,
            onEvaluateAlerts = onEvaluateDraftAlerts,
            onEnhanceWithGemini = onEnhanceOcrWithGemini,
            onSwitchToLab = if (editingVisit == null && ocrDraft != null && ocrDraft.rawText.isNotBlank()) {
                {
                    showManualVisitSheet = false
                    onSwitchDraftToLab()
                }
            } else null,
            onDismiss = {
                showManualVisitSheet = false
                editingVisitId = null
                if (ocrDraft != null) onDismissOcrDraft()
            },
            onSave = { visit, rxs, caseTitle ->
                onSaveVisit(visit, rxs, caseTitle)
                showManualVisitSheet = false
                editingVisitId = null
                if (ocrDraft != null) onClearOcrDraftAfterSave()
            }
        )
    }

    if (showScanSourceDialog) {
        PhotoSourcePickerDialog(
            title = stringResource(R.string.photo_source_emr_title),
            galleryLabel = stringResource(R.string.photo_source_gallery_pdf),
            galleryIcon = Icons.Default.AttachFile,
            onTakePhoto = { scanCameraLauncher() },
            onPickGallery = { scanPicker.launch(arrayOf("application/pdf", "image/*")) },
            onDismiss = { showScanSourceDialog = false }
        )
    }

    val editingCase = remember(editingCaseId, state.medicalCases) {
        editingCaseId?.let { id -> state.medicalCases.firstOrNull { it.id == id } }
    }
    if (editingCase != null) {
        MedicalCaseEditorDialog(
            medicalCase = editingCase,
            isUk = isUk,
            onDismiss = { editingCaseId = null },
            onSave = { updated ->
                onSaveCase(updated)
                editingCaseId = null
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

    pendingDeleteAllergyId?.let { allergyId ->
        AlertDialog(
            onDismissRequest = { pendingDeleteAllergyId = null },
            title = { Text(stringResource(R.string.confirm_delete_allergy_title)) },
            text = { Text(stringResource(R.string.confirm_delete_allergy_body)) },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteAllergy(allergyId)
                    pendingDeleteAllergyId = null
                }) {
                    Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteAllergyId = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    pendingDeleteRxId?.let { rxId ->
        AlertDialog(
            onDismissRequest = { pendingDeleteRxId = null },
            title = { Text(stringResource(R.string.confirm_delete_rx_title)) },
            text = { Text(stringResource(R.string.confirm_delete_rx_body)) },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteRx(rxId)
                    pendingDeleteRxId = null
                }) {
                    Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteRxId = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun MedicalCaseEditorDialog(
    medicalCase: MedicalCaseEntity,
    isUk: Boolean,
    onDismiss: () -> Unit,
    onSave: (MedicalCaseEntity) -> Unit
) {
    var title by remember(medicalCase.id) { mutableStateOf(medicalCase.title) }
    var status by remember(medicalCase.id) { mutableStateOf(medicalCase.status) }
    var startStr by remember(medicalCase.id) { mutableStateOf(medicalCase.startDate.toString()) }
    var endStr by remember(medicalCase.id) { mutableStateOf(medicalCase.endDate?.toString().orEmpty()) }
    var followUpStr by remember(medicalCase.id) { mutableStateOf(medicalCase.followUpDate?.toString().orEmpty()) }
    var notes by remember(medicalCase.id) { mutableStateOf(medicalCase.summaryNotes.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.health_emr_edit_case_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(if (isUk) "Назва кейсу" else "Case Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MedicalCaseStatus.entries.forEach { st ->
                        FilterChip(
                            selected = status == st,
                            onClick = {
                                status = st
                                if (st == MedicalCaseStatus.RESOLVED && endStr.isBlank()) {
                                    endStr = LocalDate.now().toString()
                                }
                            },
                            label = {
                                Text(
                                    when (st) {
                                        MedicalCaseStatus.ACTIVE -> if (isUk) "Активний" else "Active"
                                        MedicalCaseStatus.CHRONIC -> if (isUk) "Хронічний" else "Chronic"
                                        MedicalCaseStatus.RESOLVED -> if (isUk) "Завершений" else "Resolved"
                                    },
                                    maxLines = 1
                                )
                            }
                        )
                    }
                }
                if (status != MedicalCaseStatus.RESOLVED) {
                    OutlinedButton(
                        onClick = {
                            onSave(
                                medicalCase.copy(
                                    title = title.trim().ifBlank { medicalCase.title },
                                    status = MedicalCaseStatus.RESOLVED,
                                    endDate = LocalDate.now(),
                                    summaryNotes = notes.trim().ifBlank { null }
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = EmeraldRest, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.health_emr_mark_recovered), color = EmeraldRest)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = startStr,
                        onValueChange = { startStr = it },
                        label = { Text(if (isUk) "Початок" else "Start") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = endStr,
                        onValueChange = { endStr = it },
                        label = { Text(if (isUk) "Кінець" else "End") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = followUpStr,
                    onValueChange = { followUpStr = it },
                    label = { Text(if (isUk) "Контроль РРРР-ММ-ДД" else "Follow-up YYYY-MM-DD") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(if (isUk) "Нотатки" else "Notes") },
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = title.isNotBlank(),
                onClick = {
                    val sDate = runCatching { LocalDate.parse(startStr.trim()) }.getOrDefault(medicalCase.startDate)
                    val eDate = endStr.trim().takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                    val fDate = followUpStr.trim().takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                    onSave(
                        medicalCase.copy(
                            title = title.trim(),
                            status = status,
                            startDate = sDate,
                            endDate = if (status == MedicalCaseStatus.RESOLVED) eDate ?: LocalDate.now() else eDate,
                            followUpDate = fDate,
                            summaryNotes = notes.trim().ifBlank { null }
                        )
                    )
                }
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun VisitEditorDialog(
    initialDraft: ParsedVisitDraft?,
    editingVisit: DoctorVisitEntity? = null,
    editingPrescriptions: List<MedicalPrescriptionEntity> = emptyList(),
    existingCases: List<MedicalCaseEntity> = emptyList(),
    initialAttachmentPath: String?,
    ocrError: String?,
    isScanningOcr: Boolean = false,
    hasGeminiApiKey: Boolean = false,
    isUk: Boolean,
    onImportAttachment: (Uri, File?, (String) -> Unit) -> Unit,
    onEvaluateAlerts: (String, String?) -> List<MedicalSafetyAlert>,
    onEnhanceWithGemini: (String?) -> Unit = {},
    onSwitchToLab: (() -> Unit)?,
    onDismiss: () -> Unit,
    onSave: (DoctorVisitEntity, List<MedicalPrescriptionEntity>, String?) -> Unit
) {
    val draftKey = editingVisit?.id?.hashCode() ?: (initialDraft?.rawText?.hashCode() ?: 0)
    val defaultActiveCase = remember(existingCases) {
        existingCases.firstOrNull { it.status == MedicalCaseStatus.ACTIVE }
    }
    var dateStr by rememberSaveable(draftKey) {
        mutableStateOf((editingVisit?.visitDate ?: initialDraft?.visitDate ?: LocalDate.now()).toString())
    }
    var clinic by rememberSaveable(draftKey) {
        mutableStateOf(editingVisit?.clinicName ?: initialDraft?.clinicName.orEmpty())
    }
    var doctor by rememberSaveable(draftKey) {
        mutableStateOf(editingVisit?.doctorName ?: initialDraft?.doctorName.orEmpty())
    }
    var specialty by rememberSaveable(draftKey) {
        mutableStateOf(editingVisit?.specialty ?: initialDraft?.specialty.orEmpty())
    }
    var diagnosis by rememberSaveable(draftKey) {
        mutableStateOf(editingVisit?.diagnosis ?: initialDraft?.diagnosis.orEmpty())
    }
    var complaints by rememberSaveable(draftKey) {
        mutableStateOf(editingVisit?.complaints ?: initialDraft?.complaints.orEmpty())
    }
    var conclusionNotes by rememberSaveable(draftKey) {
        mutableStateOf(editingVisit?.conclusionNotes ?: initialDraft?.conclusionNotes.orEmpty())
    }
    // Explicit case linkage: pre-select editingVisit.caseId, or active Illness/Case when scanning a new doc, else null
    var selectedCaseId by rememberSaveable(draftKey) {
        mutableStateOf<Long?>(editingVisit?.caseId ?: defaultActiveCase?.id)
    }
    var createNewCase by rememberSaveable(draftKey) {
        mutableStateOf(editingVisit == null && defaultActiveCase == null && !initialDraft?.diagnosis.isNullOrBlank())
    }
    var caseTitle by rememberSaveable(draftKey) {
        mutableStateOf(
            initialDraft?.diagnosis?.takeIf { !com.gymtracker.app.data.repo.MedicalRecordsRepository.isGenericPlaceholderCaseTitle(it) }
                ?: initialDraft?.specialty.orEmpty()
        )
    }
    var followUpStr by rememberSaveable(draftKey) {
        mutableStateOf((editingVisit?.followUpDate ?: initialDraft?.followUpDate)?.toString().orEmpty())
    }
    var attachedPaths by rememberSaveable(draftKey, initialAttachmentPath) {
        val existingList = editingVisit?.attachmentPathsJson?.let { raw ->
            runCatching { Json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
        }.orEmpty()
        mutableStateOf((existingList + listOfNotNull(initialAttachmentPath)).distinct())
    }

    val rxDrafts = remember(draftKey, editingPrescriptions) {
        mutableStateListOf<ParsedPrescriptionDraft>().apply {
            if (editingPrescriptions.isNotEmpty()) {
                addAll(
                    editingPrescriptions.map { rx ->
                        ParsedPrescriptionDraft(
                            medicationName = rx.medicationName,
                            activeIngredient = rx.activeIngredient,
                            doseAmount = rx.doseAmount,
                            unit = rx.unit,
                            timesPerDay = rx.timesPerDay,
                            mealRelation = rx.mealRelation,
                            durationDays = rx.durationDays,
                            instructions = rx.instructions
                        )
                    }
                )
            } else if (initialDraft != null) {
                addAll(initialDraft.prescriptions)
            }
        }
    }
    var showAddRxRow by rememberSaveable { mutableStateOf(false) }
    var rawTextExpanded by rememberSaveable { mutableStateOf(false) }
    var showDiscardConfirm by rememberSaveable { mutableStateOf(false) }
    var showAttachSourceDialog by rememberSaveable { mutableStateOf(false) }
    val dialogSnackbarHostState = remember { SnackbarHostState() }
    val dialogScope = rememberCoroutineScope()

    val canSave = specialty.isNotBlank() || diagnosis.isNotBlank() || clinic.isNotBlank() || rxDrafts.isNotEmpty()
    val hasChanges = clinic.isNotBlank() || doctor.isNotBlank() || specialty.isNotBlank() ||
        diagnosis.isNotBlank() || complaints.isNotBlank() || conclusionNotes.isNotBlank() ||
        rxDrafts.isNotEmpty() || attachedPaths.isNotEmpty()

    val requestClose = {
        if (hasChanges) showDiscardConfirm = true else onDismiss()
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            onImportAttachment(uri, null) { savedPath ->
                attachedPaths = (attachedPaths + savedPath).distinct()
            }
        }
    }
    val attachCameraLauncher = rememberPrivateCameraLauncher(
        onPhotoCaptured = { uri, file ->
            onImportAttachment(uri, file) { savedPath ->
                attachedPaths = (attachedPaths + savedPath).distinct()
            }
        },
        onError = { msg -> dialogScope.launch { dialogSnackbarHostState.showSnackbar(msg) } }
    )

    Dialog(
        onDismissRequest = requestClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false,
            dismissOnBackPress = false
        )
    ) {
        BackHandler(onBack = requestClose)
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(dialogSnackbarHostState) },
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
                                val visit = (editingVisit ?: DoctorVisitEntity(
                                    visitDate = vDate,
                                    specialty = ""
                                )).copy(
                                    caseId = if (createNewCase) null else selectedCaseId,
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
                                val rxEntities = rxDrafts.mapIndexed { idx, d ->
                                    val prev = editingPrescriptions.getOrNull(idx)
                                    (prev ?: MedicalPrescriptionEntity(
                                        medicationName = d.medicationName,
                                        startDate = vDate
                                    )).copy(
                                        medicationName = d.medicationName,
                                        activeIngredient = d.activeIngredient,
                                        doseAmount = d.doseAmount,
                                        unit = d.unit,
                                        timesPerDay = d.timesPerDay,
                                        mealRelation = d.mealRelation,
                                        durationDays = d.durationDays,
                                        startDate = prev?.startDate ?: vDate,
                                        endDate = d.durationDays?.let { (prev?.startDate ?: vDate).plusDays((it - 1).coerceAtLeast(0).toLong()) },
                                        instructions = d.instructions
                                    )
                                }
                                val newCaseTitle = if (createNewCase) caseTitle.trim().takeIf { it.isNotEmpty() } else null
                                onSave(visit, rxEntities, newCaseTitle)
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

                if (isScanningOcr) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(
                            text = stringResource(R.string.health_enhancing_vision_progress),
                            style = MaterialTheme.typography.labelSmall,
                            color = ElectricBlue
                        )
                    }
                }

                if (hasGeminiApiKey && attachedPaths.isNotEmpty()) {
                    AssistChip(
                        onClick = { onEnhanceWithGemini(attachedPaths.firstOrNull()) },
                        enabled = !isScanningOcr,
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
                        onClick = { showAttachSourceDialog = true },
                        leadingIcon = { Icon(Icons.Default.AttachFile, contentDescription = null, modifier = Modifier.size(15.dp)) },
                        label = {
                            Text(
                                if (attachedPaths.isNotEmpty()) "${attachedPaths.size} файл(и) ✓"
                                else stringResource(R.string.health_labs_attach_btn)
                            )
                        }
                    )
                }
                if (attachedPaths.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        attachedPaths.forEachIndexed { idx, path ->
                            AssistChip(
                                onClick = { attachedPaths = attachedPaths.filterNot { it == path } },
                                trailingIcon = { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_delete), modifier = Modifier.size(14.dp)) },
                                label = { Text(File(path).name.take(20).ifBlank { "Doc ${idx + 1}" }, maxLines = 1) }
                            )
                        }
                    }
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
                Text(
                    text = if (isUk) "Медичний кейс" else "Medical Case",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(
                        selected = !createNewCase && selectedCaseId == null,
                        onClick = {
                            createNewCase = false
                            selectedCaseId = null
                        },
                        label = { Text(if (isUk) "Без кейсу" else "No case", maxLines = 1) }
                    )
                    existingCases.forEach { mc ->
                        FilterChip(
                            selected = !createNewCase && selectedCaseId == mc.id,
                            onClick = {
                                createNewCase = false
                                selectedCaseId = mc.id
                            },
                            label = { Text(mc.title.take(24), maxLines = 1) }
                        )
                    }
                    FilterChip(
                        selected = createNewCase,
                        onClick = {
                            createNewCase = true
                            selectedCaseId = null
                        },
                        label = { Text(if (isUk) "+ Новий кейс" else "+ New case", maxLines = 1) }
                    )
                }
                if (createNewCase) {
                    OutlinedTextField(
                        value = caseTitle,
                        onValueChange = { caseTitle = it },
                        label = { Text(if (isUk) "Назва нового кейсу" else "New Case Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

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

    if (showAttachSourceDialog) {
        PhotoSourcePickerDialog(
            title = stringResource(R.string.photo_source_attach_title),
            galleryLabel = stringResource(R.string.photo_source_gallery_pdf),
            galleryIcon = Icons.Default.AttachFile,
            onTakePhoto = { attachCameraLauncher() },
            onPickGallery = { filePicker.launch(arrayOf("application/pdf", "image/*")) },
            onDismiss = { showAttachSourceDialog = false }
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
