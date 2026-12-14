package com.gymtracker.app.widget

import android.content.Context
import android.content.Intent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.gymtracker.app.MainActivity
import com.gymtracker.app.R
import com.gymtracker.app.data.prefs.AppLanguage
import com.gymtracker.app.data.repo.SupplementRepository
import com.gymtracker.app.domain.StackDayClock
import com.gymtracker.app.domain.SupplementScheduleEngine
import com.gymtracker.app.ui.navigation.Routes
import com.gymtracker.app.ui.widget.WidgetColors
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

private val KEY_SUPP_ID = ActionParameters.Key<Long>("supp_id")
private val KEY_SCHED_ID = ActionParameters.Key<Long>("sched_id")

private data class StackWidgetDoseRow(
    val supplementId: Long,
    val scheduleId: Long?,
    val label: String,
    val taken: Boolean
)

private data class StackWidgetData(
    val title: String,
    val takenCount: Int,
    val totalCount: Int,
    val pendingRows: List<StackWidgetDoseRow>,
    val allDoneText: String
)

class StackTodayWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = withContext(Dispatchers.IO) { loadData(context) }
        val openStackIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_ROUTE, Routes.STACK)
        }

        provideContent {
            val bg = WidgetColors.background
            val rowBg = WidgetColors.tileSurface
            val blue = WidgetColors.accentBlue
            val green = WidgetColors.statusGood
            val textPrimary = WidgetColors.textPrimary
            val textMuted = WidgetColors.textMuted

            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(bg)
                    .cornerRadius(16.dp)
                    .padding(12.dp)
            ) {
                Row(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .clickable(actionStartActivity(openStackIntent)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = data.title,
                        style = TextStyle(
                            color = ColorProvider(textPrimary),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        modifier = GlanceModifier.defaultWeight()
                    )
                    Text(
                        text = "${data.takenCount}/${data.totalCount}",
                        style = TextStyle(
                            color = ColorProvider(if (data.totalCount > 0 && data.takenCount >= data.totalCount) green else blue),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }

                Spacer(GlanceModifier.height(8.dp))

                if (data.pendingRows.isEmpty()) {
                    Text(
                        text = data.allDoneText,
                        style = TextStyle(color = ColorProvider(textMuted), fontSize = 12.sp),
                        modifier = GlanceModifier.clickable(actionStartActivity(openStackIntent))
                    )
                } else {
                    data.pendingRows.forEach { row ->
                        val params = if (row.scheduleId != null) {
                            actionParametersOf(KEY_SUPP_ID to row.supplementId, KEY_SCHED_ID to row.scheduleId)
                        } else {
                            actionParametersOf(KEY_SUPP_ID to row.supplementId)
                        }
                        Row(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = GlanceModifier
                                    .fillMaxWidth()
                                    .background(rowBg)
                                    .cornerRadius(10.dp)
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                    .clickable(actionRunCallback<TakeSupplementActionCallback>(params)),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = row.label,
                                    style = TextStyle(color = ColorProvider(textPrimary), fontSize = 12.sp),
                                    maxLines = 1,
                                    modifier = GlanceModifier.defaultWeight()
                                )
                                Text(
                                    text = "✓",
                                    style = TextStyle(
                                        color = ColorProvider(green),
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    private suspend fun loadData(context: Context): StackWidgetData {
        val ep = EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java)
        val db = ep.database()
        val prefs = ep.prefsRepo().getOnce()
        val isUk = when (prefs.language) {
            AppLanguage.UK -> true
            AppLanguage.EN -> false
            AppLanguage.SYSTEM -> Locale.getDefault().language.equals("uk", ignoreCase = true)
        }
        val zone = ZoneId.systemDefault()
        val logicalToday = StackDayClock.logicalToday(zoneId = zone)
        val (todayStart, todayEnd) = StackDayClock.windowForLogicalDate(logicalToday, zone)

        val stack = db.supplementDao().getActiveWithSchedulesOnce()
            .filter {
                it.item.notes != SupplementRepository.QUICK_CAFFEINE_TAG &&
                    SupplementScheduleEngine.isCycleActiveOnDate(it.item, logicalToday)
            }
        val todayLogs = db.supplementDao().observeLogsSince(todayStart).first()
            .filter { it.deletedAt == null && it.takenAt.isBefore(todayEnd) }

        val allWorkouts = db.workoutDao().getAllWorkoutsOnce()
        val isWorkoutDayToday = allWorkouts.any { w ->
            w.deletedAt == null && StackDayClock.logicalDateFor(w.startedAt, zone) == logicalToday
        }

        val matched = stack.flatMap { sw ->
            val hasSchedules = sw.schedules.any { it.enabled && it.deletedAt == null }
            if (!hasSchedules) return@flatMap emptyList()
            SupplementScheduleEngine.matchAllDosesForDate(
                sw = sw,
                todayLogs = todayLogs,
                logScheduleMap = prefs.stackLogScheduleMap,
                today = logicalToday,
                bedtimeMinutesOfDay = prefs.bedtimeMinutesOfDay,
                zoneId = zone,
                isWorkoutDay = isWorkoutDayToday
            ).required.map { dose ->
                StackWidgetDoseRow(
                    supplementId = sw.item.id,
                    scheduleId = dose.schedule?.id,
                    label = if (isUk) sw.item.nameUk else sw.item.nameEn,
                    taken = dose.matchedLog != null
                )
            }
        }
        val taken = matched.count { it.taken }
        val pending = matched.filter { !it.taken }.take(4)

        return StackWidgetData(
            title = context.getString(R.string.widget_stack_title),
            takenCount = taken,
            totalCount = matched.size,
            pendingRows = pending,
            allDoneText = if (matched.isEmpty()) context.getString(R.string.widget_stack_empty)
            else context.getString(R.string.widget_stack_all_done)
        )
    }
}

class TakeSupplementActionCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val suppId = parameters[KEY_SUPP_ID] ?: return
        val schedId = parameters[KEY_SCHED_ID]
        val ep = EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java)
        ep.supplementRepository().logIntake(
            itemId = suppId,
            scheduleId = schedId
        )
        runCatching { StackTodayWidget().updateAll(context) }
        runCatching { ReadinessWatchWidget().updateAll(context) }
    }
}

class StackTodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = StackTodayWidget()
}
