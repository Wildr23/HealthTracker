package com.gymtracker.app.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gymtracker.app.R
import com.gymtracker.app.data.ai.AiTaskRole
import com.gymtracker.app.data.prefs.AiCoachMood
import com.gymtracker.app.data.prefs.AppLanguage
import com.gymtracker.app.data.prefs.AppThemeMode
import com.gymtracker.app.ui.common.isUkrainianLocale
import com.gymtracker.app.ui.common.canAuthenticateEmr
import com.gymtracker.app.ui.common.formatInstantShort
import com.gymtracker.app.ui.common.promptEmrBiometricUnlock
import com.gymtracker.app.ui.scale.ScaleBadgePill
import com.gymtracker.app.ui.theme.CoralEnergy
import com.gymtracker.app.ui.theme.ElectricBlue
import com.gymtracker.app.ui.theme.EmeraldRest
import com.gymtracker.app.ui.theme.GoldPr
import com.gymtracker.app.ui.theme.ObsidianCard
import java.time.Instant

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenJefitImport: () -> Unit,
    onOpenConnectedDevices: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val focusManager = LocalFocusManager.current
    var diagnosticsExpanded by rememberSaveable { mutableStateOf(false) }

    // Refresh device statuses ONCE on screen entry (not inside LazyColumn item!)
    LaunchedEffect(Unit) {
        viewModel.refreshDeviceStatuses()
    }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> if (uri != null) viewModel.exportBackup(uri) }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) viewModel.importBackup(uri) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                title = { Text(stringResource(R.string.settings_title)) }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Appearance & Language
            item {
                SectionLabel(stringResource(R.string.settings_appearance))
                ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                AppThemeMode.DARK to R.string.theme_dark,
                                AppThemeMode.LIGHT to R.string.theme_light,
                                AppThemeMode.SYSTEM to R.string.theme_system
                            ).forEach { (mode, labelRes) ->
                                FilterChip(
                                    selected = state.prefs.themeMode == mode,
                                    onClick = { viewModel.setThemeMode(mode) },
                                    label = { Text(stringResource(labelRes), maxLines = 1) }
                                )
                            }
                        }
                        Text(stringResource(R.string.settings_language), style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                AppLanguage.SYSTEM to R.string.lang_system,
                                AppLanguage.EN to R.string.lang_en,
                                AppLanguage.UK to R.string.lang_uk
                            ).forEach { (lang, labelRes) ->
                                FilterChip(
                                    selected = state.prefs.language == lang,
                                    onClick = { viewModel.setLanguage(lang) },
                                    label = { Text(stringResource(labelRes), maxLines = 1) }
                                )
                            }
                        }
                        HorizontalDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.settings_emr_biometric_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = stringResource(R.string.settings_emr_biometric_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            val context = LocalContext.current
                            val lockTitle = stringResource(R.string.health_emr_lock_title)
                            val lockDesc = stringResource(R.string.health_emr_lock_desc)
                            val unavailableMsg = stringResource(R.string.settings_emr_biometric_unavailable)
                            Switch(
                                checked = state.prefs.emrBiometricLockEnabled,
                                onCheckedChange = { enable ->
                                    if (enable) {
                                        if (canAuthenticateEmr(context)) {
                                            viewModel.setEmrBiometricLockEnabled(true)
                                        } else {
                                            viewModel.showStatusMessage(unavailableMsg)
                                        }
                                    } else {
                                        val activity = context as? FragmentActivity
                                        if (activity != null) {
                                            promptEmrBiometricUnlock(
                                                activity = activity,
                                                title = lockTitle,
                                                subtitle = lockDesc,
                                                onSuccess = { viewModel.setEmrBiometricLockEnabled(false) },
                                                onError = { err -> viewModel.showStatusMessage(err) }
                                            )
                                        } else {
                                            viewModel.showStatusMessage(unavailableMsg)
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }

            // Connected Devices Hub (Watch HC + Xiaomi Scale BLE)
            item {
                SectionLabel(stringResource(R.string.devices_title))
                ObsidianCard(
                    onClick = onOpenConnectedDevices,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Default.Watch, contentDescription = null, tint = ElectricBlue)
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = stringResource(R.string.devices_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = stringResource(R.string.devices_settings_card_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (state.hcPermState?.coreReadGranted == true) {
                                    ScaleBadgePill(stringResource(R.string.devices_watch_chip_ok), EmeraldRest)
                                } else {
                                    ScaleBadgePill(stringResource(R.string.settings_not_granted), GoldPr)
                                }
                                if (state.prefs.scaleMacAddress != null) {
                                    ScaleBadgePill(stringResource(R.string.devices_scale_chip_ok), ElectricBlue)
                                }
                                if (state.prefs.scaleMacAddress != null && state.prefs.scaleBackgroundEnabled) {
                                    ScaleBadgePill(
                                        text = if (state.isIgnoringBatteryOpt) {
                                            stringResource(R.string.devices_bg_chip_ok)
                                        } else {
                                            stringResource(R.string.scale_battery_warn_chip)
                                        },
                                        color = if (state.isIgnoringBatteryOpt) EmeraldRest else GoldPr
                                    )
                                }
                            }
                        }
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Profile & Physiology (Height, Birth Year, Sex, HRmax, Sec/Rep, Default Rest — buffered until Done / focus loss)
            item {
                var heightText by remember(state.prefs.heightCm) { mutableStateOf(state.prefs.heightCm.toString()) }
                var birthYearText by remember(state.prefs.birthYear) { mutableStateOf(state.prefs.birthYear.toString()) }
                var hrMaxText by remember(state.prefs.hrMax) { mutableStateOf(state.prefs.hrMax.toString()) }
                var secRepText by remember(state.prefs.estSecPerRep) { mutableStateOf(state.prefs.estSecPerRep.toString()) }
                var restText by remember(state.prefs.defaultRestSec) { mutableStateOf(state.prefs.defaultRestSec.toString()) }

                fun commitHeight() {
                    val v = heightText.toIntOrNull()?.coerceIn(100, 240)
                    if (v != null) {
                        heightText = v.toString()
                        if (v != state.prefs.heightCm) viewModel.setHeightCm(v)
                    } else {
                        heightText = state.prefs.heightCm.toString()
                    }
                }
                fun commitBirthYear() {
                    val v = birthYearText.toIntOrNull()?.coerceIn(1920, 2020)
                    if (v != null) {
                        birthYearText = v.toString()
                        if (v != state.prefs.birthYear) viewModel.setBirthYear(v)
                    } else {
                        birthYearText = state.prefs.birthYear.toString()
                    }
                }
                fun commitHrMax() {
                    val v = hrMaxText.toIntOrNull()?.coerceIn(120, 230)
                    if (v != null) {
                        hrMaxText = v.toString()
                        if (v != state.prefs.hrMax) viewModel.setHrMax(v)
                    } else {
                        hrMaxText = state.prefs.hrMax.toString()
                    }
                }
                fun commitSecPerRep() {
                    val v = secRepText.toIntOrNull()?.coerceIn(1, 15)
                    if (v != null) {
                        secRepText = v.toString()
                        if (v != state.prefs.estSecPerRep) viewModel.setEstSecPerRep(v)
                    } else {
                        secRepText = state.prefs.estSecPerRep.toString()
                    }
                }
                fun commitDefaultRest() {
                    val v = restText.toIntOrNull()?.coerceIn(15, 600)
                    if (v != null) {
                        restText = v.toString()
                        if (v != state.prefs.defaultRestSec) viewModel.setDefaultRestSec(v)
                    } else {
                        restText = state.prefs.defaultRestSec.toString()
                    }
                }

                SectionLabel(stringResource(R.string.settings_section_profile))
                ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = heightText,
                                onValueChange = { heightText = it.filter { ch -> ch.isDigit() }.take(3) },
                                label = { Text("${stringResource(R.string.stat_height)} (${stringResource(R.string.unit_cm)})") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { commitHeight(); focusManager.clearFocus() }),
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .onFocusChanged { if (!it.isFocused) commitHeight() }
                            )
                            OutlinedTextField(
                                value = birthYearText,
                                onValueChange = { birthYearText = it.filter { ch -> ch.isDigit() }.take(4) },
                                label = { Text(stringResource(R.string.settings_birth_year_label)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { commitBirthYear(); focusManager.clearFocus() }),
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .onFocusChanged { if (!it.isFocused) commitBirthYear() }
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.settings_sex_label),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FilterChip(
                                selected = state.prefs.isMale,
                                onClick = { viewModel.setIsMale(true) },
                                label = { Text(stringResource(R.string.settings_sex_male)) }
                            )
                            FilterChip(
                                selected = !state.prefs.isMale,
                                onClick = { viewModel.setIsMale(false) },
                                label = { Text(stringResource(R.string.settings_sex_female)) }
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = hrMaxText,
                                onValueChange = { hrMaxText = it.filter { ch -> ch.isDigit() }.take(3) },
                                label = { Text(stringResource(R.string.settings_hrmax)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { commitHrMax(); focusManager.clearFocus() }),
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .onFocusChanged { if (!it.isFocused) commitHrMax() }
                            )
                            OutlinedTextField(
                                value = secRepText,
                                onValueChange = { secRepText = it.filter { ch -> ch.isDigit() }.take(2) },
                                label = { Text(stringResource(R.string.settings_sec_per_rep)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { commitSecPerRep(); focusManager.clearFocus() }),
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .onFocusChanged { if (!it.isFocused) commitSecPerRep() }
                            )
                        }
                        OutlinedTextField(
                            value = restText,
                            onValueChange = { restText = it.filter { ch -> ch.isDigit() }.take(3) },
                            label = { Text(stringResource(R.string.settings_default_rest)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { commitDefaultRest(); focusManager.clearFocus() }),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { if (!it.isFocused) commitDefaultRest() }
                        )
                    }
                }
            }

            // Gemini AI Coach (BYOK, encrypted at rest, Multi-Model Router + Mood)
            item {
                val isUkAi = isUkrainianLocale()
                var apiKeyText by remember(state.prefs.geminiApiKey) {
                    mutableStateOf(state.prefs.geminiApiKey.orEmpty())
                }
                val isGeminiConfigured = !state.prefs.geminiApiKey.isNullOrBlank()
                val totalUsageToday = state.prefs.aiUsageCounts.values.sum()

                SectionLabel(stringResource(R.string.settings_ai_section))
                ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = if (isGeminiConfigured) GoldPr else ElectricBlue
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.settings_ai_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = stringResource(
                                        if (isGeminiConfigured) R.string.settings_ai_connected
                                        else R.string.settings_ai_offline
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isGeminiConfigured) EmeraldRest else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (totalUsageToday > 0) {
                                ScaleBadgePill(
                                    text = if (isUkAi) "Сьогодні: $totalUsageToday" else "Today: $totalUsageToday",
                                    color = ElectricBlue
                                )
                            }
                        }
                        Text(
                            text = stringResource(R.string.settings_ai_privacy_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = apiKeyText,
                            onValueChange = { apiKeyText = it },
                            label = { Text(stringResource(R.string.settings_ai_key_label)) },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { viewModel.saveGeminiConfig(apiKeyText) },
                                enabled = apiKeyText.isNotBlank() && !state.isSyncingAiModels,
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                if (state.isSyncingAiModels) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(6.dp))
                                }
                                Text(stringResource(R.string.action_save), maxLines = 1)
                            }
                            if (isGeminiConfigured) {
                                OutlinedButton(
                                    onClick = { viewModel.syncGeminiModels() },
                                    enabled = !state.isSyncingAiModels,
                                    shape = RoundedCornerShape(20.dp)
                                ) {
                                    Text(if (isUkAi) "Моделі" else "Sync", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = {
                                        apiKeyText = ""
                                        viewModel.clearGeminiApiKey()
                                    },
                                    shape = RoundedCornerShape(20.dp)
                                ) {
                                    Text(stringResource(R.string.settings_ai_clear), maxLines = 1)
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                        Text(
                            text = if (isUkAi) "Настрій AI-тренера (лише зал, медицина завжди серйозна)"
                            else "AI Coach Mood (Gym only, medical stays clinical)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        val moodItems = listOf(
                            AiCoachMood.RANDOM to (if (isUkAi) "🎲 Сюрприз" else "🎲 Surprise"),
                            AiCoachMood.SUPPORTIVE to (if (isUkAi) "🤝 Добрий" else "🤝 Supportive"),
                            AiCoachMood.BRO_FRIEND to (if (isUkAi) "👊 Дружбан" else "👊 Gym Bro"),
                            AiCoachMood.BRATISHKA_HARDCORE to (if (isUkAi) "🔥 Братишка" else "🔥 Hardcore"),
                            AiCoachMood.METICULOUS to (if (isUkAi) "🔬 Дотошний" else "🔬 Meticulous"),
                            AiCoachMood.DRILL_SERGEANT to (if (isUkAi) "🪖 Сержант" else "🪖 Sergeant")
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            moodItems.forEach { (mood, label) ->
                                FilterChip(
                                    selected = state.prefs.aiCoachMood == mood,
                                    onClick = { viewModel.setAiCoachMood(mood) },
                                    label = { Text(label, maxLines = 1) }
                                )
                            }
                        }
                        if (state.prefs.aiCoachMood == AiCoachMood.RANDOM) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = if (isUkAi) "Дозволити «Братишку» з матами у Сюрпризі"
                                    else "Allow hardcore slang in Surprise mode",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                Switch(
                                    checked = state.prefs.aiAllowProfanityInRandom,
                                    onCheckedChange = viewModel::setAiAllowProfanityInRandom
                                )
                            }
                        }
                    }
                }
            }

            // Data Migration & Backup
            item {
                SectionLabel(stringResource(R.string.settings_data_section))
                ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onOpenJefitImport,
                            shape = RoundedCornerShape(22.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.UploadFile, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.settings_import_jefit))
                        }
                        OutlinedButton(
                            onClick = { exportLauncher.launch("gym_tracker_backup.json") },
                            shape = RoundedCornerShape(22.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Backup, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.settings_export_json))
                        }
                        OutlinedButton(
                            onClick = { importBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                            shape = RoundedCornerShape(22.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.settings_import_json))
                        }
                        HorizontalDivider()
                        Text(
                            text = stringResource(R.string.export_report_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        val isUkExport = com.gymtracker.app.ui.common.isUkrainianLocale()
                        val chooserTitle = stringResource(R.string.export_share_chooser)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.exportDoctorCoachReport(30, isPdf = true, isUk = isUkExport, chooserTitle = chooserTitle) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("PDF 30d", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { viewModel.exportDoctorCoachReport(90, isPdf = true, isUk = isUkExport, chooserTitle = chooserTitle) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("PDF 90d", maxLines = 1)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.exportDoctorCoachReport(30, isPdf = false, isUk = isUkExport, chooserTitle = chooserTitle) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Markdown 30d", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { viewModel.exportDoctorCoachReport(90, isPdf = false, isUk = isUkExport, chooserTitle = chooserTitle) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Markdown 90d", maxLines = 1)
                            }
                        }
                    }
                }
            }

            // Cloud Database (Supabase PostgreSQL)
            item {
                var urlText by remember(state.prefs.supabaseUrl) { mutableStateOf(state.prefs.supabaseUrl) }
                var keyText by remember(state.prefs.supabasePublishableKey) {
                    mutableStateOf(state.prefs.supabasePublishableKey)
                }
                var emailText by remember(state.prefs.supabaseUserEmail) {
                    mutableStateOf(state.prefs.supabaseUserEmail.orEmpty())
                }
                var passwordText by remember { mutableStateOf("") }
                var showServerFields by rememberSaveable {
                    mutableStateOf(
                        state.prefs.supabaseUrl.isBlank() || state.prefs.supabasePublishableKey.isBlank()
                    )
                }

                val isSignedIn = !state.prefs.supabaseUserId.isNullOrBlank()

                SectionLabel(stringResource(R.string.cloud_section_title))
                ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (state.isSyncingCloud) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (isSignedIn) Icons.Default.CloudDone else Icons.Default.CloudQueue,
                                contentDescription = null,
                                tint = if (isSignedIn) EmeraldRest else ElectricBlue
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isSignedIn) {
                                        stringResource(
                                            R.string.cloud_status_connected,
                                            state.prefs.supabaseUserEmail ?: state.prefs.supabaseUserId!!
                                        )
                                    } else {
                                        stringResource(R.string.cloud_status_disconnected)
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isSignedIn) EmeraldRest else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (state.prefs.supabaseLastSyncEpochSec > 0L) {
                                        stringResource(
                                            R.string.cloud_last_sync,
                                            formatInstantShort(Instant.ofEpochSecond(state.prefs.supabaseLastSyncEpochSec))
                                        )
                                    } else {
                                        stringResource(R.string.cloud_last_sync_never)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(onClick = { showServerFields = !showServerFields }) {
                                Text(if (showServerFields) "Hide" else "URL/Key")
                            }
                        }

                        if (showServerFields) {
                            OutlinedTextField(
                                value = urlText,
                                onValueChange = { urlText = it },
                                label = { Text(stringResource(R.string.cloud_url_label)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = keyText,
                                onValueChange = { keyText = it },
                                label = { Text(stringResource(R.string.cloud_key_label)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedButton(
                                onClick = { viewModel.saveSupabaseConfig(urlText, keyText) },
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(stringResource(R.string.cloud_save_config))
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                        if (!isSignedIn) {
                            OutlinedTextField(
                                value = emailText,
                                onValueChange = { emailText = it },
                                label = { Text(stringResource(R.string.cloud_email_label)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = passwordText,
                                onValueChange = { passwordText = it },
                                label = { Text(stringResource(R.string.cloud_password_label)) },
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { viewModel.signInSupabase(emailText, passwordText) },
                                    enabled = !state.isSyncingCloud && emailText.isNotBlank() && passwordText.length >= 6,
                                    shape = RoundedCornerShape(20.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(stringResource(R.string.cloud_sign_in), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                OutlinedButton(
                                    onClick = { viewModel.signUpSupabase(emailText, passwordText) },
                                    enabled = !state.isSyncingCloud && emailText.isNotBlank() && passwordText.length >= 6,
                                    shape = RoundedCornerShape(20.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(stringResource(R.string.cloud_sign_up), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                    Text(
                                        text = stringResource(R.string.cloud_auto_sync),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = stringResource(R.string.cloud_auto_sync_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = state.prefs.supabaseAutoSyncEnabled,
                                    onCheckedChange = viewModel::setCloudAutoSync
                                )
                            }
                            Button(
                                onClick = viewModel::syncCloudNow,
                                enabled = !state.isSyncingCloud,
                                shape = RoundedCornerShape(22.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (state.isSyncingCloud) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Default.CloudSync, contentDescription = null)
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (state.isSyncingCloud) {
                                        stringResource(R.string.cloud_syncing)
                                    } else {
                                        stringResource(R.string.cloud_sync_now)
                                    }
                                )
                            }
                            OutlinedButton(
                                onClick = viewModel::restoreCloudNow,
                                enabled = !state.isSyncingCloud,
                                shape = RoundedCornerShape(22.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.CloudDownload, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.cloud_restore_now))
                            }
                            TextButton(
                                onClick = viewModel::signOutSupabase,
                                enabled = !state.isSyncingCloud,
                                modifier = Modifier.align(Alignment.End)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.cloud_sign_out))
                            }
                        }
                    }
                }
            }

            // Collapsible Diagnostics & Advanced Section (Multi-Model Routing + Supabase URL/Key)
            item {
                val isUkDiag = isUkrainianLocale()
                var diagUrlText by remember(state.prefs.supabaseUrl) { mutableStateOf(state.prefs.supabaseUrl) }
                var diagKeyText by remember(state.prefs.supabasePublishableKey) { mutableStateOf(state.prefs.supabasePublishableKey) }

                SectionLabel(stringResource(R.string.settings_section_diagnostics))
                ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { diagnosticsExpanded = !diagnosticsExpanded },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.settings_section_diagnostics),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = stringResource(R.string.settings_diagnostics_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = if (diagnosticsExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        AnimatedVisibility(visible = diagnosticsExpanded) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (!state.prefs.geminiApiKey.isNullOrBlank() && state.resolvedAiModels.isNotEmpty()) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                    Text(
                                        text = if (isUkDiag) "Активна маршрутизація моделей" else "Active Multi-Model Routing",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    val roleLabels = listOf(
                                        AiTaskRole.FAST_TEXT to (if (isUkDiag) "Швидкий текст / Техніка" else "Fast Text / Technique"),
                                        AiTaskRole.VISION_OCR to (if (isUkDiag) "OCR / Баночки БАДів" else "OCR / Supplement Labels"),
                                        AiTaskRole.WEB_SEARCH to (if (isUkDiag) "Веб-пошук (Search)" else "Web Search Grounding"),
                                        AiTaskRole.DEEP_ANALYSIS to (if (isUkDiag) "Глибокий аналіз / Звіти" else "Deep Analysis / Reports")
                                    )
                                    roleLabels.forEach { (role, lbl) ->
                                        val primary = state.resolvedAiModels[role]?.firstOrNull() ?: "—"
                                        val used = state.prefs.aiUsageCounts[primary] ?: 0
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = lbl,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                text = if (used > 0) "$primary ($used)" else primary,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = ElectricBlue,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }

                                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                OutlinedTextField(
                                    value = diagUrlText,
                                    onValueChange = { diagUrlText = it },
                                    label = { Text(stringResource(R.string.cloud_url_label)) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = diagKeyText,
                                    onValueChange = { diagKeyText = it },
                                    label = { Text(stringResource(R.string.cloud_key_label)) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedButton(
                                    onClick = { viewModel.saveSupabaseConfig(diagUrlText, diagKeyText) },
                                    shape = RoundedCornerShape(18.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(stringResource(R.string.cloud_save_config))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(bottom = 4.dp, start = 4.dp)
    )
}
