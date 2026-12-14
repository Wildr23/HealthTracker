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
import com.gymtracker.app.ui.widget.WidgetColors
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
    val sleepDateIso: String?,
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
        val openSleepIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_ROUTE, Routes.sleepDetail(data.sleepDateIso))
        }

        provideContent {
            val bg = WidgetColors.background
            val tileBg = WidgetColors.tileSurface
            val blue = WidgetColors.accentBlue
            val green = WidgetColors.statusGood
            val gold = WidgetColors.statusCaution
            val textPrimary = WidgetColors.textPrimary
            val textMuted = WidgetColors.textMuted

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
                            .padding(8.dp)
                            .clickable(actionStartActivity(openSleepIntent)),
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
                            .padding(8.dp)
                            .clickable(actionStartActivity(openSleepIntent)),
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
                            .padding(8.dp)
                            .clickable(actionStartActivity(openSleepIntent)),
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
                            .padding(8.dp)
                            .clickable(actionStartActivity(openSleepIntent)),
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
        val todayActSleep = todayV?.let {
            (it.sleepDeepMinutes ?: 0) + (it.sleepLightMinutes ?: 0) + (it.sleepRemMinutes ?: 0)
        } ?: 0
        val todayRestPct = if (todayActSleep > 0 && todayV?.sleepDeepMinutes != null && todayV.sleepRemMinutes != null) {
            (todayV.sleepDeepMinutes + todayV.sleepRemMinutes) * 100.0 / todayActSleep
        } else null
        val canonicalBw = com.gymtracker.app.domain.CanonicalBodyWeightResolver.resolveLatestKg(
            bodyWeights = db.bodyWeightDao().getAllAsc(),
            scaleReadingsByDate = ep.scaleReadingsRepository().readingsByDate.first(),
            fallbackKg = prefs.defaultBodyWeightKg
        )
        val rec = MuscleRecoveryEngine.computeRecoveryState(
            completedWorkouts = completed,
            now = now,
            injuredMuscles = injuredMap,
            sleepMinutesLastNight = todayV?.sleepMinutes,
            formula = prefs.preferredFormula,
            bodyweightKg = canonicalBw,
            sleepEfficiencyPct = todayV?.sleepEfficiencyPct,
            restorativeSharePct = todayRestPct,
            spo2Odi3 = todayV?.spo2Odi3
        )

        val since36h = now.minusSeconds(36L * 3600L)
        val logs = db.supplementDao().observeLogsSince(since36h).first()
        val items = db.supplementDao().getAllItemsOnce()
        val foodCafLogs = db.foodLogDao().getCaffeinatedSinceOnce(since36h)
        val cafDoses = CaffeineHalfLifeEngine.buildUnifiedDoses(
            supplementLogs = logs,
            supplementItems = items,
            foodLogs = foodCafLogs,
            isUk = context.resources.configuration.locales[0]?.language == "uk"
        )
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
        val sleepSub = todayV?.sleepEfficiencyPct?.let { eff ->
            val deepPart = if (todayActSleep > 0 && todayV.sleepDeepMinutes != null) {
                " • D ${(todayV.sleepDeepMinutes * 100.0 / todayActSleep).roundToInt()}%"
            } else ""
            "${context.getString(R.string.today_sleep)} • ${eff.roundToInt()}%$deepPart"
        } ?: context.getString(R.string.today_sleep)

        return ReadinessWidgetData(
            title = context.getString(R.string.widget_readiness_title),
            stepsValue = todayV?.steps?.toString() ?: "—",
            stepsLabel = context.getString(R.string.today_steps),
            sleepValue = sleepStr,
            sleepLabel = sleepSub,
            sleepDateIso = todayV?.date?.toString(),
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
