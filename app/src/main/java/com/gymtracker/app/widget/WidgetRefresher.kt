package com.gymtracker.app.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

object WidgetRefresher {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun refreshAll(context: Context) {
        val appContext = context.applicationContext
        scope.launch {
            runCatching { StackTodayWidget().updateAll(appContext) }
            runCatching { ReadinessWatchWidget().updateAll(appContext) }
            runCatching { BodyWeightWidget().updateAll(appContext) }
        }
    }
}
