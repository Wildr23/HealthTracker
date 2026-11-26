package com.gymtracker.app.ui.common

import android.content.Context
import android.content.Intent

/**
 * Launches the user's watch companion app (preferring the discovered Health Connect
 * origin package such as OHealth `com.heytap.health.international`) so fresh watch
 * metrics can flush into Health Connect before returning to Health Tracker.
 */
fun openWatchCompanionApp(context: Context, preferredPackage: String? = null): Boolean {
    val candidates = listOfNotNull(
        preferredPackage?.takeIf { it.isNotBlank() },
        "com.heytap.health.international",
        "com.heytap.health",
        "com.oneplus.health",
        "com.sec.android.app.shealth"
    ).distinct()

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
