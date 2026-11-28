package com.gymtracker.app.widget

import android.content.Context
import android.content.Intent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.gymtracker.app.MainActivity
import com.gymtracker.app.R
import com.gymtracker.app.domain.CaffeineDose
import com.gymtracker.app.domain.CaffeineHalfLifeEngine
import com.gymtracker.app.domain.CaffeineSleepStatus
import com.gymtracker.app.domain.MuscleRecoveryEngine
import com.gymtracker.app.domain.RecoveryMuscleGroup
import com.gymtracker.app.ui.navigation.Routes
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

private data class ReadinessWidgetData(
    val title: String,
    val stepsValue: String,
    val stepsLabel: String,
    val sleepValue: String,
    val sleepLabel: String,
    val recoveryValue: String,
    val recoveryLabel: String,
    val caffeineValue: String,
    val caffeineLabel: String,
    val caffeineWarning: Boolean
)

class ReadinessWatchWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = withContext(Dispatchers.IO) { loadData(context) }
        val openTodayIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_ROUTE, Routes.TODAY)
        }

        provideContent {
            val bg = Color(0xFF16181D)
            val tileBg = Color(0xFF20242D)
            val blue = Color(0xFF2F7CF6)
            val green = Color(0xFF33B870)
            val gold = Color(0xFFF5B301)
            val textPrimary = Color(0xFFF3F5F8)
            val textMuted = Color(0xFF9AA3B2)

            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(bg)
                    .cornerRadius(16.dp)
                    .padding(12.dp)
                    .clickable(actionStartActivity(openTodayIntent))
            ) {
                Text(
                    text = data.title,
                    style = TextStyle(
                        color = ColorProvider(textPrimary),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                )
                Spacer(GlanceModifier.height(8.dp))
                Row(modifier = GlanceModifier.fillMaxWidth()) {
                    Column(
                        modifier = GlanceModifier
                            .defaultWeight()
                            .background(tileBg)
                            .cornerRadius(10.dp)
                            .padding(8.dp),
                        horizontalAlignment = Alignment.Start
                    ) {
                        Text(
                            text = data.stepsValue,
                            style = TextStyle(color = ColorProvider(blue), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = data.stepsLabel,
                            style = TextStyle(color = ColorProvider(textMuted), fontSize = 11.sp)
                        )
                    }
                    Spacer(GlanceModifier.width(8.dp))
                    Column(
                        modifier = GlanceModifier
                            .defaultWeight()
                            .background(tileBg)
                            .cornerRadius(10.dp)
                            .padding(8.dp),
                        horizontalAlignment = Alignment.Start
                    ) {
                        Text(
                            text = data.sleepValue,
                            style = TextStyle(color = ColorProvider(textPrimary), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = data.sleepLabel,
                            style = TextStyle(color = ColorProvider(textMuted), fontSize = 11.sp)
                        )
                    }
                }
                Spacer(GlanceModifier.height(8.dp))
                Row(modifier = GlanceModifier.fillMaxWidth()) {
                    Column(
                        modifier = GlanceModifier
                            .defaultWeight()
                            .background(tileBg)
                            .cornerRadius(10.dp)
                            .padding(8.dp),
                        horizontalAlignment = Alignment.Start
                    ) {
                        Text(
                            text = data.recoveryValue,
                            style = TextStyle(color = ColorProvider(green), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = data.recoveryLabel,
                            style = TextStyle(color = ColorProvider(textMuted), fontSize = 11.sp)
                        )
                    }
                    Spacer(GlanceModifier.width(8.dp))
                    Column(
                        modifier = GlanceModifier
                            .defaultWeight()
                            .background(tileBg)
                            .cornerRadius(10.dp)
                            .padding(8.dp),
                        horizontalAlignment = Alignment.Start
                    ) {
                        Text(
                            text = data.caffeineValue,
                            style = TextStyle(
                                color = ColorProvider(if (data.caffeineWarning) gold else green),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                        Text(
                            text = data.caffeineLabel,
                            style = TextStyle(color = ColorProvider(textMuted), fontSize = 11.sp)
                        )
                    }
                }
            }
        }
    }

    private suspend fun loadData(context: Context): ReadinessWidgetData {
        val ep = EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java)
        val db = ep.database()
        val prefs = ep.prefsRepo().getOnce()
        val zone = ZoneId.systemDefault()
        val now = Instant.now()
        val today = LocalDate.now(zone)

        val vitals = db.dailyVitalsDao().getAllOnce().filter { it.deletedAt == null }.sortedBy { it.date }
        val todayV = vitals.firstOrNull { it.date == today } ?: vitals.lastOrNull()

        val completed = db.workoutDao().observeCompletedWorkoutsFull().first()
            .filter { !it.workout.excludedFromStats }
        val injuredMap = prefs.injuredMuscles.mapNotNull { (k, iso) ->
            val grp = runCatching { RecoveryMuscleGroup.valueOf(k) }.getOrNull() ?: return@mapNotNull null
            val d = runCatching { LocalDate.parse(iso) }.getOrNull() ?: today
            grp to d
        }.toMap()
        val rec = MuscleRecoveryEngine.computeRecoveryState(
            completedWorkouts = completed,
            now = now,
            injuredMuscles = injuredMap,
            sleepMinutesLastNight = todayV?.sleepMinutes,
            formula = prefs.preferredFormula,
            bodyweightKg = prefs.defaultBodyWeightKg
        )

        val logs = db.supplementDao().observeLogsSince(now.minusSeconds(36L * 3600L)).first()
        val itemsById = db.supplementDao().getActiveWithSchedulesOnce().associateBy { it.item.id }
        val cafDoses = logs.filter { it.deletedAt == null }.mapNotNull { log ->
            val item = itemsById[log.supplementId]?.item
            val mg = log.caffeineMg ?: item?.caffeineMgPerServing ?: 0
            if (mg <= 0) return@mapNotNull null
            CaffeineDose(log.takenAt, mg, item?.nameEn ?: "Caffeine")
        }
        val caf = CaffeineHalfLifeEngine.analyze(
            doses = cafDoses,
            now = now,
            bedtimeMinutesOfDay = prefs.bedtimeMinutesOfDay,
            halfLifeHours = prefs.caffeineHalfLifeHours,
            sleepThresholdMg = prefs.caffeineSleepThresholdMg,
            zoneId = zone
        )

        val sleepStr = todayV?.sleepMinutes?.let {
            String.format(Locale.US, "%.1fh", it / 60.0)
        } ?: "—"

        return ReadinessWidgetData(
            title = context.getString(R.string.widget_readiness_title),
            stepsValue = todayV?.steps?.toString() ?: "—",
            stepsLabel = context.getString(R.string.today_steps),
            sleepValue = sleepStr,
            sleepLabel = context.getString(R.string.today_sleep),
            recoveryValue = "${rec.overallReadinessPercent}%",
            recoveryLabel = context.getString(R.string.insights_kpi_readiness),
            caffeineValue = "${caf.projectedMgAtBedtime.roundToInt()} mg",
            caffeineLabel = context.getString(R.string.widget_caffeine_bed_label),
            caffeineWarning = caf.status != CaffeineSleepStatus.SAFE
        )
    }
}

class ReadinessWatchWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ReadinessWatchWidget()
}
