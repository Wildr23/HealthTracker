package com.gymtracker.app.ui.common

import android.content.Context
import android.content.Intent
import com.gymtracker.app.R
import com.gymtracker.app.data.health.HealthConnectDataSource

data class InstalledWatchApp(
    val packageName: String,
    val displayName: String
)

private val KNOWN_WATCH_LAUNCH_CANDIDATES: List<Pair<String, String>> = listOf(
    HealthConnectDataSource.GARMIN_CONNECT_PACKAGE to "Garmin Connect",
    HealthConnectDataSource.HEALTH_SYNC_PACKAGE to "Health Sync",
    HealthConnectDataSource.OHEALTH_PACKAGE to "OHealth",
    "com.heytap.health" to "OHealth",
    "com.oplus.health" to "OHealth",
    "com.oneplus.health" to "OHealth",
    HealthConnectDataSource.SAMSUNG_HEALTH_PACKAGE to "Samsung Health"
)

/**
 * Resolves a human-friendly display name for a watch companion or Health Connect bridge package.
 * Falls back to PackageManager's application label if installed, or generic "Watch" / "Годинник"
 * when [packageName] is unset.
 */
fun resolveWatchSourceDisplayName(context: Context, packageName: String?): String {
    if (packageName.isNullOrBlank()) {
        return context.getString(R.string.watch_source_generic)
    }
    HealthConnectDataSource.watchSourceDisplayName(packageName)?.let { return it }
    val pmLabel = runCatching {
        val pm = context.packageManager
        val appInfo = pm.getApplicationInfo(packageName, 0)
        pm.getApplicationLabel(appInfo).toString().takeIf { it.isNotBlank() }
    }.getOrNull()
    return pmLabel ?: packageName
}

/**
 * Detects known watch / bridge companion apps currently installed on the device,
 * ordered by priority (Garmin Connect, Health Sync, OHealth, Samsung Health).
 */
fun detectInstalledWatchApps(context: Context): List<InstalledWatchApp> {
    val pm = context.packageManager
    val seenNames = mutableSetOf<String>()
    val result = mutableListOf<InstalledWatchApp>()
    for ((pkg, label) in KNOWN_WATCH_LAUNCH_CANDIDATES) {
        val launchable = runCatching { pm.getLaunchIntentForPackage(pkg) != null }.getOrDefault(false)
        if (launchable && seenNames.add(pkg)) {
            result += InstalledWatchApp(packageName = pkg, displayName = label)
        }
    }
    return result
}

/**
 * Launches the user's selected watch companion app (e.g., Garmin Connect, Health Sync,
 * OHealth, Samsung Health) so fresh watch metrics can flush into Health Connect before
 * returning to Health Tracker.
 */
fun openWatchCompanionApp(context: Context, preferredPackage: String? = null): Boolean {
    val candidates = buildList {
        preferredPackage?.takeIf { it.isNotBlank() }?.let { add(it) }
        KNOWN_WATCH_LAUNCH_CANDIDATES.forEach { add(it.first) }
    }.distinct()

    val pm = context.packageManager
    for (pkg in candidates) {
        val intent = pm.getLaunchIntentForPackage(pkg) ?: continue
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val launched = runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        if (launched) return true
    }
    return false
}
