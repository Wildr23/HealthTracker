package com.gymtracker.app.ui.settings

import android.content.Context
import android.net.Uri
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gymtracker.app.R
import com.gymtracker.app.data.ai.AiModelRouter
import com.gymtracker.app.data.ai.AiTaskRole
import com.gymtracker.app.data.cloud.CloudSyncManager
import com.gymtracker.app.data.cloud.SupabaseAuthResult
import com.gymtracker.app.data.db.BodyWeightDao
import com.gymtracker.app.data.export.ReportPdfExporter
import com.gymtracker.app.data.health.HcAuditReport
import com.gymtracker.app.data.health.HcOriginInfo
import com.gymtracker.app.data.health.HcPermissionState
import com.gymtracker.app.data.health.HealthDataSource
import com.gymtracker.app.data.prefs.AiCoachMood
import com.gymtracker.app.data.prefs.AppLanguage
import com.gymtracker.app.data.prefs.AppThemeMode
import com.gymtracker.app.data.prefs.ScaleSourceMode
import com.gymtracker.app.data.prefs.UserPreferences
import com.gymtracker.app.data.prefs.UserPreferencesRepository
import com.gymtracker.app.data.repo.BackupRepository
import com.gymtracker.app.data.scale.ScaleReadingsRepository
import com.gymtracker.app.data.scale.XiaomiScaleBleController
import com.gymtracker.app.work.ScaleScanWatchdogWorker
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsUiState(
    val prefs: UserPreferences = UserPreferences(),
    val hcPermState: HcPermissionState? = null,
    val discoveredOrigins: List<HcOriginInfo> = emptyList(),
    val statusMessage: String? = null,
    val isSyncingCloud: Boolean = false,
    val isIgnoringBatteryOpt: Boolean = false,
    val scaleWeightRange: Pair<Double, Double> = 93.0 to 117.0,
    val isRunningHcAudit: Boolean = false,
    val hcAuditReport: HcAuditReport? = null,
    val isSyncingAiModels: Boolean = false,
    val resolvedAiModels: Map<AiTaskRole, List<String>> = emptyMap()
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val prefsRepo: UserPreferencesRepository,
    private val healthDataSource: HealthDataSource,
    private val backupRepository: BackupRepository,
    private val cloudSyncManager: CloudSyncManager,
    private val bodyWeightDao: BodyWeightDao,
    private val scaleBleController: XiaomiScaleBleController,
    private val scaleReadingsRepository: ScaleReadingsRepository,
    private val reportPdfExporter: ReportPdfExporter,
    private val aiModelRouter: AiModelRouter
) : ViewModel() {

    private val hcState = MutableStateFlow<HcPermissionState?>(null)
    private val origins = MutableStateFlow<List<HcOriginInfo>>(emptyList())
    private val statusMsg = MutableStateFlow<String?>(null)
    private val syncingCloud = MutableStateFlow(false)
    private val batteryOptOk = MutableStateFlow(scaleBleController.isIgnoringBatteryOptimizations())
    private val runningAudit = MutableStateFlow(false)
    private val auditReportFlow = MutableStateFlow<HcAuditReport?>(null)
    private val syncingAiModels = MutableStateFlow(false)

    private data class ExtraSettingsFlags(
        val syncingCloud: Boolean,
        val batteryOptOk: Boolean,
        val runningAudit: Boolean,
        val auditReport: HcAuditReport?,
        val syncingAiModels: Boolean
    )

    val uiState: StateFlow<SettingsUiState> = combine(
        combine(prefsRepo.preferences, bodyWeightDao.observeAll()) { p, bw ->
            val latestValid = bw.firstOrNull { !it.flaggedOutlier }?.kg
            p to scaleBleController.resolveWeightRange(p, latestValid)
        },
        hcState,
        origins,
        statusMsg,
        combine(syncingCloud, batteryOptOk, runningAudit, auditReportFlow, syncingAiModels) { s, b, ra, ar, aiS ->
            ExtraSettingsFlags(s, b, ra, ar, aiS)
        }
    ) { (p, range), hc, orig, msg, flags ->
        val discoveredList = p.aiDiscoveredModelsJson?.let { raw ->
            runCatching { kotlinx.serialization.json.Json.decodeFromString<List<String>>(raw) }.getOrNull()
        }.orEmpty()
        val resolved = AiTaskRole.entries.associateWith { role ->
            AiModelRouter.resolveChainForRole(role, discoveredList, preferredModel = p.geminiModel)
        }
        SettingsUiState(
            prefs = p,
            hcPermState = hc,
            discoveredOrigins = orig,
            statusMessage = msg,
            isSyncingCloud = flags.syncingCloud,
            isIgnoringBatteryOpt = flags.batteryOptOk,
            scaleWeightRange = range,
            isRunningHcAudit = flags.runningAudit,
            hcAuditReport = flags.auditReport,
            isSyncingAiModels = flags.syncingAiModels,
            resolvedAiModels = resolved
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SettingsUiState())

    init {
        refreshHc()
    }

    fun refreshHc() {
        batteryOptOk.value = scaleBleController.isIgnoringBatteryOptimizations()
        viewModelScope.launch {
            runCatching {
                val st = healthDataSource.getPermissionState()
                hcState.value = st
                if (st.coreReadGranted) {
                    origins.value = healthDataSource.discoverOrigins(30)
                }
            }
        }
    }

    fun refreshDeviceStatuses() {
        refreshHc()
    }

    fun setScaleBackgroundEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setScaleBackgroundEnabled(enabled)
            scaleBleController.syncBackgroundScan(force = true)
        }
    }

    fun setScaleSourceMode(mode: ScaleSourceMode) {
        viewModelScope.launch {
            prefsRepo.setScaleSourceMode(mode)
            if (mode == ScaleSourceMode.HEALTH_CONNECT) {
                scaleBleController.stopBackgroundScan()
                ScaleScanWatchdogWorker.cancelPeriodic(context)
            } else {
                ScaleScanWatchdogWorker.schedulePeriodic(context)
                scaleBleController.syncBackgroundScan(force = true)
            }
        }
    }

    fun syncScaleFromHealthConnect() {
        viewModelScope.launch {
            runCatching { scaleReadingsRepository.importFromHealthConnect(90) }
                .onSuccess { count ->
                    statusMsg.value = if (count > 0) {
                        context.getString(R.string.devices_hc_scale_synced_count, count)
                    } else {
                        context.getString(R.string.devices_hc_scale_up_to_date)
                    }
                }
                .onFailure { err ->
                    statusMsg.value = err.message ?: context.getString(R.string.devices_hc_scale_sync_failed)
                }
        }
    }

    fun setEmrBiometricLockEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setEmrBiometricLockEnabled(enabled) }
    }

    fun saveGeminiConfig(apiKey: String, model: String = UserPreferences.DEFAULT_GEMINI_MODEL) {
        viewModelScope.launch {
            prefsRepo.setGeminiApiKey(apiKey)
            prefsRepo.setGeminiModel(model)
            if (apiKey.isBlank()) {
                statusMsg.value = context.getString(R.string.settings_msg_ai_key_cleared)
            } else {
                syncingAiModels.value = true
                val synced = aiModelRouter.syncAvailableModels(apiKey)
                syncingAiModels.value = false
                statusMsg.value = synced.fold(
                    onSuccess = { map ->
                        context.getString(R.string.settings_msg_ai_configured, map.values.flatten().distinct().size)
                    },
                    onFailure = {
                        context.getString(R.string.settings_msg_ai_saved_sync_failed, it.message ?: "network")
                    }
                )
            }
        }
    }

    fun syncGeminiModels() {
        if (syncingAiModels.value) return
        viewModelScope.launch {
            syncingAiModels.value = true
            val res = aiModelRouter.syncAvailableModels()
            syncingAiModels.value = false
            statusMsg.value = res.fold(
                onSuccess = { map ->
                    context.getString(R.string.settings_msg_ai_models_synced, map.values.flatten().distinct().size)
                },
                onFailure = { err ->
                    context.getString(R.string.settings_msg_ai_models_sync_failed, err.message ?: "error")
                }
            )
        }
    }

    fun setAiCoachMood(mood: AiCoachMood) {
        viewModelScope.launch { prefsRepo.setAiCoachMood(mood) }
    }

    fun setAiAllowProfanityInRandom(allow: Boolean) {
        viewModelScope.launch { prefsRepo.setAiAllowProfanityInRandom(allow) }
    }

    fun clearGeminiApiKey() {
        viewModelScope.launch {
            prefsRepo.setGeminiApiKey(null)
            prefsRepo.setAiDiscoveredModelsJson(null)
            statusMsg.value = context.getString(R.string.settings_msg_ai_key_cleared)
        }
    }

    fun setDailyStepGoal(goal: Int) {
        viewModelScope.launch { prefsRepo.setDailyStepGoal(goal) }
    }

    fun scanOrigins() {
        viewModelScope.launch {
            origins.value = runCatching { healthDataSource.discoverOrigins(30) }.getOrDefault(emptyList())
        }
    }

    fun permissionsToRequest(): Set<String> {
        val st = hcState.value
        val scaleWrite = if (uiState.value.prefs.scaleSourceMode == ScaleSourceMode.XIAOMI_BLE) {
            healthDataSource.scaleWritePermissions()
        } else {
            emptySet()
        }
        val core = healthDataSource.requiredCorePermissions() + scaleWrite
        return if (st != null) core + healthDataSource.optionalHistoryAndBgPermissions(st) else core
    }

    fun auditPermissionsToRequest(): Set<String> {
        val st = hcState.value
        val base = permissionsToRequest() + healthDataSource.auditReadPermissions()
        return if (st != null) base + healthDataSource.optionalHistoryAndBgPermissions(st) else base
    }

    fun runHcFullAudit(days: Int = 30) {
        if (runningAudit.value) return
        viewModelScope.launch {
            runningAudit.value = true
            runCatching { healthDataSource.runFullHealthConnectAudit(days) }
                .onSuccess { report -> auditReportFlow.value = report }
                .onFailure { err -> statusMsg.value = err.message ?: context.getString(R.string.settings_msg_audit_failed) }
            runningAudit.value = false
        }
    }

    fun setLanguage(lang: AppLanguage) {
        viewModelScope.launch {
            prefsRepo.setLanguage(lang)
            val localeList = if (lang.tag != null) {
                LocaleListCompat.forLanguageTags(lang.tag)
            } else {
                LocaleListCompat.getEmptyLocaleList()
            }
            AppCompatDelegate.setApplicationLocales(localeList)
        }
    }

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { prefsRepo.setThemeMode(mode) }
    }

    fun selectOrigin(pkg: String?) {
        viewModelScope.launch { prefsRepo.setWatchSourcePackage(pkg) }
    }

    fun setHeightCm(cm: Int) {
        viewModelScope.launch { prefsRepo.setHeightCm(cm) }
    }

    fun setBirthYear(year: Int) {
        viewModelScope.launch { prefsRepo.setBirthYear(year) }
    }

    fun setIsMale(isMale: Boolean) {
        viewModelScope.launch { prefsRepo.setIsMale(isMale) }
    }

    fun setHrMax(hrMax: Int) {
        viewModelScope.launch { prefsRepo.setHrMax(hrMax) }
    }

    fun setEstSecPerRep(sec: Int) {
        viewModelScope.launch { prefsRepo.setEstSecPerRep(sec) }
    }

    fun setDefaultRestSec(sec: Int) {
        viewModelScope.launch { prefsRepo.setDefaultRestSec(sec) }
    }

    fun exportBackup(uri: Uri) {
        viewModelScope.launch {
            runCatching { backupRepository.exportJsonToUri(uri) }
                .onSuccess { cnt -> statusMsg.value = context.getString(R.string.settings_msg_backup_exported, cnt) }
                .onFailure { err -> statusMsg.value = err.message ?: context.getString(R.string.settings_msg_export_error) }
        }
    }

    fun importBackup(uri: Uri) {
        viewModelScope.launch {
            runCatching { backupRepository.importJsonFromUri(uri) }
                .onSuccess { cnt -> statusMsg.value = context.getString(R.string.settings_msg_backup_restored, cnt) }
                .onFailure { err -> statusMsg.value = err.message ?: context.getString(R.string.settings_msg_restore_error) }
        }
    }

    fun clearStatusMessage() {
        statusMsg.value = null
    }

    fun showStatusMessage(message: String) {
        statusMsg.value = message
    }

    fun saveSupabaseConfig(url: String, key: String) {
        viewModelScope.launch {
            prefsRepo.setSupabaseConfig(url, key)
            statusMsg.value = context.getString(R.string.settings_msg_supabase_saved)
        }
    }

    fun signInSupabase(email: String, password: String) {
        viewModelScope.launch {
            syncingCloud.value = true
            runCatching { cloudSyncManager.signIn(email, password) }
                .onSuccess { session ->
                    statusMsg.value = context.getString(R.string.settings_msg_signed_in, session.email ?: session.userId)
                }
                .onFailure { err ->
                    statusMsg.value = err.message ?: context.getString(R.string.settings_msg_sign_in_failed)
                }
            syncingCloud.value = false
        }
    }

    fun signUpSupabase(email: String, password: String) {
        viewModelScope.launch {
            syncingCloud.value = true
            runCatching { cloudSyncManager.signUp(email, password) }
                .onSuccess { res ->
                    statusMsg.value = when (res) {
                        is SupabaseAuthResult.Session ->
                            context.getString(R.string.settings_msg_signed_up_in, res.email ?: res.userId)
                        is SupabaseAuthResult.ConfirmationRequired ->
                            context.getString(R.string.settings_msg_signed_up_confirm, res.email ?: "email")
                    }
                }
                .onFailure { err ->
                    statusMsg.value = err.message ?: context.getString(R.string.settings_msg_sign_up_failed)
                }
            syncingCloud.value = false
        }
    }

    fun signOutSupabase() {
        viewModelScope.launch {
            cloudSyncManager.signOut()
            statusMsg.value = context.getString(R.string.settings_msg_signed_out)
        }
    }

    fun setCloudAutoSync(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setSupabaseAutoSyncEnabled(enabled) }
    }

    fun syncCloudNow() {
        viewModelScope.launch {
            syncingCloud.value = true
            runCatching { cloudSyncManager.syncNow() }
                .onSuccess { sum ->
                    statusMsg.value = context.getString(
                        R.string.settings_msg_cloud_synced,
                        sum.workoutsUploaded,
                        sum.setsUploaded,
                        sum.scaleReadingsUploaded
                    )
                }
                .onFailure { err ->
                    statusMsg.value = err.message ?: context.getString(R.string.settings_msg_cloud_sync_error)
                }
            syncingCloud.value = false
        }
    }

    fun restoreCloudNow() {
        viewModelScope.launch {
            syncingCloud.value = true
            runCatching { cloudSyncManager.restoreFromCloud() }
                .onSuccess { sum ->
                    statusMsg.value = context.getString(
                        R.string.settings_msg_cloud_restored,
                        sum.workoutsRestored,
                        sum.bodyWeightsRestored,
                        sum.scaleReadingsRestored
                    )
                }
                .onFailure { err ->
                    statusMsg.value = err.message ?: context.getString(R.string.settings_msg_cloud_restore_error)
                }
            syncingCloud.value = false
        }
    }

    fun exportDoctorCoachReport(days: Int, isPdf: Boolean, isUk: Boolean, chooserTitle: String) {
        viewModelScope.launch {
            runCatching {
                val file = if (isPdf) {
                    reportPdfExporter.exportPdfFile(days, isUk)
                } else {
                    reportPdfExporter.exportMarkdownFile(days, isUk)
                }
                val mime = if (isPdf) "application/pdf" else "text/markdown"
                val shared = reportPdfExporter.shareExportedFile(file, mime, chooserTitle)
                if (!shared) error(context.getString(R.string.settings_export_share_error))
                file.name
            }.onSuccess { fileName ->
                statusMsg.value = context.getString(R.string.settings_msg_exported_file, fileName)
            }.onFailure { err ->
                statusMsg.value = err.message ?: context.getString(R.string.settings_msg_export_error)
            }
        }
    }
}
