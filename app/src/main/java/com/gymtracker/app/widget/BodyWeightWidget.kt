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
import com.gymtracker.app.domain.PrEngine
import com.gymtracker.app.ui.navigation.Routes
import com.gymtracker.app.ui.widget.WidgetColors
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.Locale

private data class BodyWeightWidgetData(
    val title: String,
    val weightText: String,
    val subText: String,
    val delta30Text: String
)

class BodyWeightWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = withContext(Dispatchers.IO) { loadData(context) }
        val openHealthIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_ROUTE, Routes.HEALTH)
        }

        provideContent {
            val bg = WidgetColors.background
            val blue = WidgetColors.accentBlue
            val textPrimary = WidgetColors.textPrimary
            val textMuted = WidgetColors.textMuted

            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(bg)
                    .cornerRadius(16.dp)
                    .padding(12.dp)
                    .clickable(actionStartActivity(openHealthIntent))
            ) {
                Text(
                    text = data.title,
                    style = TextStyle(color = ColorProvider(textMuted), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                )
                Spacer(GlanceModifier.height(4.dp))
                Row(modifier = GlanceModifier.fillMaxWidth()) {
                    Text(
                        text = data.weightText,
                        style = TextStyle(color = ColorProvider(textPrimary), fontSize = 22.sp, fontWeight = FontWeight.Bold),
                        modifier = GlanceModifier.defaultWeight()
                    )
                    Text(
                        text = data.delta30Text,
                        style = TextStyle(color = ColorProvider(blue), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    )
                }
                Spacer(GlanceModifier.height(4.dp))
                Text(
                    text = data.subText,
                    style = TextStyle(color = ColorProvider(textMuted), fontSize = 12.sp),
                    maxLines = 1
                )
            }
        }
    }

    private suspend fun loadData(context: Context): BodyWeightWidgetData {
        val ep = EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java)
        val scaleMap = ep.scaleReadingsRepository().readingsByDate.first()
        val allBw = ep.database().bodyWeightDao().getAllAsc()
        val mergedWeights = com.gymtracker.app.domain.CanonicalBodyWeightResolver.mergedDailyWeights(allBw, scaleMap)
        val validScaleMap = com.gymtracker.app.domain.CanonicalBodyWeightResolver.validScaleReadings(allBw, scaleMap)
        val validBwList = com.gymtracker.app.domain.CanonicalBodyWeightResolver.validBodyWeights(allBw)

        val latestEntry = mergedWeights.entries.maxByOrNull { it.key }
        val currentKg = latestEntry?.value
        val currentDate = latestEntry?.key

        val cutoff = (currentDate ?: LocalDate.now()).minusDays(30)
        val baselineKg = mergedWeights.entries
            .filter { !it.key.isBefore(cutoff) }
            .minByOrNull { it.key }?.value

        val deltaStr = if (currentKg != null && baselineKg != null) {
            val d = currentKg - baselineKg
            val sign = if (d >= 0.0) "+" else ""
            "30d: $sign${String.format(Locale.US, "%.1f", d)} kg"
        } else "30d: —"

        val unitKg = context.getString(R.string.unit_kg)
        val weightStr = currentKg?.let { "${PrEngine.formatKg(it)} $unitKg" } ?: "—"
        val latestScale = validScaleMap.entries.maxByOrNull { it.key }
        val latestBw = validBwList.lastOrNull()
        val fat = latestScale?.value?.fatPercent ?: latestBw?.fatPercent
        val lbm = latestScale?.value?.leanBodyMassKg
        val subParts = buildList {
            fat?.let { add("${String.format(Locale.US, "%.1f", it)}% fat") }
            lbm?.let { add("LBM ${String.format(Locale.US, "%.1f", it)} $unitKg") }
        }
        return BodyWeightWidgetData(
            title = context.getString(R.string.widget_weight_title),
            weightText = weightStr,
            subText = if (subParts.isNotEmpty()) subParts.joinToString(" • ") else context.getString(R.string.widget_weight_no_data),
            delta30Text = deltaStr
        )
    }
}

class BodyWeightWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = BodyWeightWidget()
}
