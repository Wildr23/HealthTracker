package com.gymtracker.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gymtracker.app.data.db.BodyWeightEntity
import com.gymtracker.app.data.db.HrSampleEntity
import com.gymtracker.app.data.db.PrType
import com.gymtracker.app.data.health.HcHrSample
import com.gymtracker.app.domain.CaffeineAnalysis
import com.gymtracker.app.domain.CaffeineCurvePoint
import com.gymtracker.app.domain.CaffeineSleepStatus
import com.gymtracker.app.domain.MetricDataPoint
import com.gymtracker.app.domain.SessionPrPoint
import com.gymtracker.app.domain.TrainingBreak
import com.gymtracker.app.ui.theme.CoralEnergy
import com.gymtracker.app.ui.theme.ElectricBlue
import com.gymtracker.app.ui.theme.EmeraldRest
import com.gymtracker.app.ui.theme.GoldPr
import com.gymtracker.app.ui.theme.HrZoneColors
import com.gymtracker.app.ui.theme.LocalAppSemanticColors
import com.gymtracker.app.ui.theme.TealAccent
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
fun StrengthProgressionChart(
    points: List<SessionPrPoint>,
    breaks: List<TrainingBreak>,
    compactBreaks: Boolean,
    selectedPoint: SessionPrPoint?,
    onSelectPoint: (SessionPrPoint?) -> Unit,
    goalKg: Double? = null,
    goalLabel: String? = null,
    modifier: Modifier = Modifier
) {
    val measurer = rememberTextMeasurer()
    val axisColor = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    val surfaceBg = MaterialTheme.colorScheme.surface

    val allValues = points.flatMap { listOfNotNull(it.bestE1rmKg, it.maxWeightKg) }
    if (points.isEmpty() || allValues.isEmpty()) {
        Box(modifier = modifier.fillMaxWidth().height(200.dp))
        return
    }

    val boundValues = if (goalKg != null && goalKg > 0.0) allValues + goalKg else allValues
    val minVal = floor((boundValues.min() - 5.0) / 5.0) * 5.0
    val maxVal = ceil((boundValues.max() + 5.0) / 5.0) * 5.0
    val valSpan = (maxVal - minVal).coerceAtLeast(10.0)

    val minEpoch = points.first().date.toEpochDay().toDouble()
    val maxEpoch = points.last().date.toEpochDay().toDouble()
    val epochSpan = (maxEpoch - minEpoch).coerceAtLeast(1.0)

    val breakSet = breaks.map { it.afterSessionIndex }.toSet()
    val dateFmt = remember { DateTimeFormatter.ofPattern("MM/yy") }
    val latestOnSelect by rememberUpdatedState(onSelectPoint)
    val latestSelectedPoint by rememberUpdatedState(selectedPoint)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(220.dp)
            .pointerInput(points, compactBreaks) {
                detectTapGestures { offset ->
                    val leftPad = 42.dp.toPx()
                    val rightPad = 14.dp.toPx()
                    val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                    val xs = points.mapIndexed { idx, p ->
                        val ratio = if (compactBreaks || points.size == 1) {
                            if (points.size == 1) 0.5f else idx.toFloat() / (points.size - 1).toFloat()
                        } else {
                            ((p.date.toEpochDay() - minEpoch) / epochSpan).toFloat()
                        }
                        leftPad + ratio * plotW
                    }
                    val nearestIdx = xs.indices.minByOrNull { abs(xs[it] - offset.x) }
                    if (nearestIdx != null) {
                        val candidate = points[nearestIdx]
                        latestOnSelect(if (latestSelectedPoint?.workoutId == candidate.workoutId) null else candidate)
                    }
                }
            }
    ) {
        val leftPad = 42.dp.toPx()
        val rightPad = 14.dp.toPx()
        val topPad = 12.dp.toPx()
        val bottomPad = 24.dp.toPx()
        val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
        val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

        fun xFor(idx: Int, p: SessionPrPoint): Float {
            val ratio = if (compactBreaks || points.size == 1) {
                if (points.size == 1) 0.5f else idx.toFloat() / (points.size - 1).toFloat()
            } else {
                ((p.date.toEpochDay() - minEpoch) / epochSpan).toFloat()
            }
            return leftPad + ratio * plotW
        }

        fun yFor(v: Double): Float {
            val ratio = ((v - minVal) / valSpan).toFloat().coerceIn(0f, 1f)
            return topPad + plotH * (1f - ratio)
        }

        // Grid + Y labels (4 steps)
        val steps = 4
        for (i in 0..steps) {
            val v = minVal + (valSpan * i / steps.toDouble())
            val y = yFor(v)
            drawLine(gridColor, Offset(leftPad, y), Offset(size.width - rightPad, y), strokeWidth = 1.dp.toPx())
            val lbl = v.roundToInt().toString()
            val textRes = measurer.measure(lbl, TextStyle(color = axisColor, fontSize = 10.sp))
            drawText(textRes, topLeft = Offset(4.dp.toPx(), y - textRes.size.height / 2f))
        }

        // Training break shading
        if (compactBreaks) {
            for (b in breaks) {
                val idx = b.afterSessionIndex
                if (idx in 0 until points.lastIndex) {
                    val x1 = xFor(idx, points[idx])
                    val x2 = xFor(idx + 1, points[idx + 1])
                    val mid = (x1 + x2) / 2f
                    drawLine(
                        color = CoralEnergy.copy(alpha = 0.65f),
                        start = Offset(mid, topPad),
                        end = Offset(mid, topPad + plotH),
                        strokeWidth = 2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
                    )
                }
            }
        } else {
            for (b in breaks) {
                val idx = b.afterSessionIndex
                if (idx in 0 until points.lastIndex) {
                    val x1 = xFor(idx, points[idx])
                    val x2 = xFor(idx + 1, points[idx + 1])
                    drawRect(
                        color = CoralEnergy.copy(alpha = 0.10f),
                        topLeft = Offset(x1, topPad),
                        size = Size((x2 - x1).coerceAtLeast(2f), plotH)
                    )
                }
            }
        }

        // Series 1: Max Weight (Teal)
        val maxWeightPath = Path()
        var startedMaxW = false
        points.forEachIndexed { idx, p ->
            val w = p.maxWeightKg ?: return@forEachIndexed
            val pt = Offset(xFor(idx, p), yFor(w))
            if (!startedMaxW) {
                maxWeightPath.moveTo(pt.x, pt.y)
                startedMaxW = true
            } else {
                if (compactBreaks || idx - 1 !in breakSet) {
                    maxWeightPath.lineTo(pt.x, pt.y)
                } else {
                    maxWeightPath.moveTo(pt.x, pt.y)
                }
            }
        }
        drawPath(maxWeightPath, color = ElectricBlue, style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round))

        // Series 2: Best e1RM (Gold)
        val e1rmPath = Path()
        var startedE1rm = false
        points.forEachIndexed { idx, p ->
            val e = p.bestE1rmKg ?: return@forEachIndexed
            val pt = Offset(xFor(idx, p), yFor(e))
            if (!startedE1rm) {
                e1rmPath.moveTo(pt.x, pt.y)
                startedE1rm = true
            } else {
                if (compactBreaks || idx - 1 !in breakSet) {
                    e1rmPath.lineTo(pt.x, pt.y)
                } else {
                    e1rmPath.moveTo(pt.x, pt.y)
                }
            }
        }
        drawPath(e1rmPath, color = GoldPr, style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round))

        // Dots & PR stars + selection crosshair
        val isDense = points.size > 25
        val regR = if (isDense) 2.dp.toPx() else 3.dp.toPx()
        val prR = if (isDense) 3.2.dp.toPx() else 4.5.dp.toPx()
        val haloR = if (isDense) 5.5.dp.toPx() else 8.dp.toPx()
        points.forEachIndexed { idx, p ->
            val x = xFor(idx, p)
            if (selectedPoint?.workoutId == p.workoutId) {
                drawLine(
                    color = axisColor.copy(alpha = 0.6f),
                    start = Offset(x, topPad),
                    end = Offset(x, topPad + plotH),
                    strokeWidth = 1.5.dp.toPx()
                )
            }
            p.maxWeightKg?.let { w ->
                drawCircle(ElectricBlue, radius = regR, center = Offset(x, yFor(w)))
            }
            p.bestE1rmKg?.let { e ->
                val isPr = PrType.BEST_E1RM in p.prBadges
                val y = yFor(e)
                if (isPr) {
                    drawCircle(GoldPr.copy(alpha = 0.28f), radius = haloR, center = Offset(x, y))
                    drawCircle(GoldPr, radius = prR, center = Offset(x, y))
                } else {
                    drawCircle(GoldPr, radius = regR, center = Offset(x, y))
                }
            }
        }

        // Optional green Goal horizontal reference line matching Jefit Chart
        if (goalKg != null && goalKg > 0.0) {
            val gy = yFor(goalKg)
            drawLine(
                color = EmeraldRest,
                start = Offset(leftPad, gy),
                end = Offset(size.width - rightPad, gy),
                strokeWidth = 2.dp.toPx()
            )
            goalLabel?.takeIf { it.isNotBlank() }?.let { lbl ->
                val txtRes = measurer.measure(lbl, TextStyle(color = EmeraldRest, fontSize = 11.sp))
                val padH = 6.dp.toPx()
                val padV = 2.dp.toPx()
                val pillW = txtRes.size.width + padH * 2f
                val pillH = txtRes.size.height + padV * 2f
                val pillX = (size.width - rightPad - pillW - 4.dp.toPx()).coerceAtLeast(leftPad + 4.dp.toPx())
                val pillY = (gy - pillH / 2f).coerceIn(topPad, topPad + plotH - pillH)
                val radius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                drawRoundRect(
                    color = surfaceBg.copy(alpha = 0.94f),
                    topLeft = Offset(pillX, pillY),
                    size = Size(pillW, pillH),
                    cornerRadius = radius
                )
                drawRoundRect(
                    color = EmeraldRest.copy(alpha = 0.6f),
                    topLeft = Offset(pillX, pillY),
                    size = Size(pillW, pillH),
                    cornerRadius = radius,
                    style = Stroke(width = 1.dp.toPx())
                )
                drawText(txtRes, topLeft = Offset(pillX + padH, pillY + padV))
            }
        }

        // First & last date labels
        val firstLbl = measurer.measure(points.first().date.format(dateFmt), TextStyle(color = axisColor, fontSize = 10.sp))
        drawText(firstLbl, topLeft = Offset(leftPad, topPad + plotH + 4.dp.toPx()))
        if (points.size > 1) {
            val lastLbl = measurer.measure(points.last().date.format(dateFmt), TextStyle(color = axisColor, fontSize = 10.sp))
            drawText(lastLbl, topLeft = Offset(size.width - rightPad - lastLbl.size.width, topPad + plotH + 4.dp.toPx()))
        }
    }
}

@Composable
fun VolumeBarChart(
    points: List<SessionPrPoint>,
    modifier: Modifier = Modifier
) {
    val measurer = rememberTextMeasurer()
    val axisColor = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
    if (points.isEmpty()) return

    val maxVol = (points.maxOfOrNull { it.totalVolumeKg } ?: 100.0).coerceAtLeast(100.0)
    Canvas(modifier = modifier.fillMaxWidth().height(150.dp)) {
        val leftPad = 46.dp.toPx()
        val rightPad = 12.dp.toPx()
        val topPad = 10.dp.toPx()
        val bottomPad = 20.dp.toPx()
        val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
        val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

        listOf(0.5, 1.0).forEach { frac ->
            val y = topPad + plotH * (1f - frac.toFloat())
            drawLine(gridColor, Offset(leftPad, y), Offset(size.width - rightPad, y), 1.dp.toPx())
            val txt = measurer.measure("${(maxVol * frac).roundToInt()}", TextStyle(color = axisColor, fontSize = 9.sp))
            drawText(txt, topLeft = Offset(2.dp.toPx(), y - txt.size.height / 2f))
        }

        val barSlot = plotW / points.size.toFloat()
        val barW = (barSlot * 0.72f).coerceIn(2f, 22.dp.toPx())
        points.forEachIndexed { idx, p ->
            val h = ((p.totalVolumeKg / maxVol).toFloat().coerceIn(0f, 1f)) * plotH
            val x = leftPad + idx * barSlot + (barSlot - barW) / 2f
            val color = if (PrType.MAX_SESSION_VOLUME in p.prBadges) GoldPr else ElectricBlue.copy(alpha = 0.85f)
            drawRect(color, topLeft = Offset(x, topPad + plotH - h), size = Size(barW, h))
        }
    }
}

@Composable
fun RelativeStrengthChart(
    ratios: List<Pair<String, Double>>,
    modifier: Modifier = Modifier
) {
    val measurer = rememberTextMeasurer()
    val axisColor = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
    if (ratios.isEmpty()) return

    val minR = (ratios.minOf { it.second } - 0.1).coerceAtLeast(0.0)
    val maxR = (ratios.maxOf { it.second } + 0.1).coerceAtLeast(minR + 0.2)
    val span = (maxR - minR).coerceAtLeast(0.1)

    Canvas(modifier = modifier.fillMaxWidth().height(140.dp)) {
        val leftPad = 42.dp.toPx()
        val rightPad = 12.dp.toPx()
        val topPad = 10.dp.toPx()
        val bottomPad = 18.dp.toPx()
        val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
        val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

        listOf(minR, (minR + maxR) / 2.0, maxR).forEach { v ->
            val ratio = ((v - minR) / span).toFloat()
            val y = topPad + plotH * (1f - ratio)
            drawLine(gridColor, Offset(leftPad, y), Offset(size.width - rightPad, y), 1.dp.toPx())
            val txt = measurer.measure(String.format(Locale.US, "%.2fx", v), TextStyle(color = axisColor, fontSize = 9.sp))
            drawText(txt, topLeft = Offset(2.dp.toPx(), y - txt.size.height / 2f))
        }

        val path = Path()
        ratios.forEachIndexed { idx, (_, r) ->
            val xr = if (ratios.size == 1) 0.5f else idx.toFloat() / (ratios.size - 1).toFloat()
            val yr = ((r - minR) / span).toFloat().coerceIn(0f, 1f)
            val pt = Offset(leftPad + xr * plotW, topPad + plotH * (1f - yr))
            if (idx == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
            drawCircle(CoralEnergy, 3.dp.toPx(), pt)
        }
        drawPath(path, CoralEnergy, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round))
    }
}

data class ChartExerciseBlock(
    val start: Instant,
    val end: Instant,
    val label: String
)

@Composable
fun WorkoutHrChart(
    samples: List<HrSampleEntity>,
    setTimes: List<Instant>,
    blocks: List<ChartExerciseBlock>,
    hrMax: Int,
    modifier: Modifier = Modifier
) {
    val measurer = rememberTextMeasurer()
    val axisColor = MaterialTheme.colorScheme.onSurfaceVariant
    val semanticColors = LocalAppSemanticColors.current
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    if (samples.isEmpty()) return

    val safeHrMax = hrMax.coerceIn(130, 225)
    val sorted = samples.sortedBy { it.time }
    val minT = minOf(sorted.first().time, setTimes.minOrNull() ?: sorted.first().time)
    val maxT = maxOf(sorted.last().time, setTimes.maxOrNull() ?: sorted.last().time)
    val spanSec = Duration.between(minT, maxT).seconds.coerceAtLeast(60L).toFloat()

    val minHr = max(55, ((sorted.minOf { it.bpm } - 10) / 10) * 10)
    val maxHr = ((maxOf(sorted.maxOf { it.bpm } + 10, (safeHrMax * 0.90).roundToInt())) / 10 + 1) * 10
    val hrSpan = (maxHr - minHr).coerceAtLeast(30).toFloat()
    val avgBpm = sorted.map { it.bpm }.average().roundToInt()
    val peakSampleIdx = sorted.indices.maxByOrNull { sorted[it].bpm } ?: 0
    val zone = remember { ZoneId.systemDefault() }
    val timeFmt = remember { DateTimeFormatter.ofPattern("HH:mm") }

    fun zoneIndexFor(bpm: Int): Int {
        val ratio = bpm.toDouble() / safeHrMax.toDouble()
        return when {
            ratio < 0.60 -> 0
            ratio < 0.70 -> 1
            ratio < 0.80 -> 2
            ratio < 0.90 -> 3
            else -> 4
        }
    }

    var selectedIdx by remember(sorted) { mutableStateOf<Int?>(null) }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(230.dp)
            .pointerInput(sorted, minT, spanSec) {
                detectTapGestures { offset ->
                    val leftPad = 36.dp.toPx()
                    val rightPad = 28.dp.toPx()
                    val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                    val tapRatio = ((offset.x - leftPad) / plotW).coerceIn(0f, 1f)
                    val targetSec = tapRatio * spanSec
                    val nearest = sorted.indices.minByOrNull { idx ->
                        val sec = Duration.between(minT, sorted[idx].time).seconds.toFloat()
                        abs(sec - targetSec)
                    }
                    if (nearest != null) {
                        selectedIdx = if (selectedIdx == nearest) null else nearest
                    }
                }
            }
    ) {
        val leftPad = 36.dp.toPx()
        val rightPad = 28.dp.toPx()
        val topPad = 18.dp.toPx()
        val bottomPad = 24.dp.toPx()
        val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
        val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

        fun xFor(t: Instant): Float {
            val sec = Duration.between(minT, t).seconds.toFloat()
            return leftPad + (sec / spanSec).coerceIn(0f, 1f) * plotW
        }

        fun yFor(bpm: Int): Float {
            val ratio = ((bpm - minHr).toFloat() / hrSpan).coerceIn(0f, 1f)
            return topPad + plotH * (1f - ratio)
        }

        // Vivid dark/light HR zone background bands + dashed zone thresholds + Z1..Z5 labels
        val zoneBounds = listOf(0.50, 0.60, 0.70, 0.80, 0.90, 1.08)
        val bandAlpha = if (isDark) 0.22f else 0.14f
        for (z in 0..4) {
            val zLow = (safeHrMax * zoneBounds[z]).roundToInt().coerceIn(minHr, maxHr)
            val zHigh = (safeHrMax * zoneBounds[z + 1]).roundToInt().coerceIn(minHr, maxHr)
            if (zHigh > zLow) {
                val yTop = yFor(zHigh)
                val yBot = yFor(zLow)
                val bandH = (yBot - yTop).coerceAtLeast(1f)
                drawRect(
                    color = HrZoneColors[z].copy(alpha = bandAlpha),
                    topLeft = Offset(leftPad, yTop),
                    size = Size(plotW, bandH)
                )
                if (z > 0) {
                    drawLine(
                        color = HrZoneColors[z].copy(alpha = 0.55f),
                        start = Offset(leftPad, yBot),
                        end = Offset(leftPad + plotW, yBot),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
                    )
                }
                if (bandH >= 12.dp.toPx()) {
                    val zLbl = measurer.measure(
                        "Z${z + 1}",
                        TextStyle(color = HrZoneColors[z], fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    )
                    drawText(
                        zLbl,
                        topLeft = Offset(
                            leftPad + plotW + 4.dp.toPx(),
                            ((yTop + yBot) / 2f - zLbl.size.height / 2f).coerceIn(topPad, topPad + plotH - zLbl.size.height)
                        )
                    )
                }
            }
        }

        // Subtle alternating exercise blocks
        blocks.forEachIndexed { idx, blk ->
            val x1 = xFor(blk.start)
            val x2 = xFor(blk.end)
            if (x2 > x1) {
                drawRect(
                    color = if (idx % 2 == 0) Color.White.copy(alpha = if (isDark) 0.04f else 0.10f)
                    else TealAccent.copy(alpha = 0.04f),
                    topLeft = Offset(x1, topPad),
                    size = Size(x2 - x1, plotH)
                )
            }
        }

        // Average HR horizontal dashed reference line
        if (avgBpm in minHr..maxHr) {
            val ay = yFor(avgBpm)
            drawLine(
                color = axisColor.copy(alpha = 0.55f),
                start = Offset(leftPad, ay),
                end = Offset(leftPad + plotW, ay),
                strokeWidth = 1.1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
            )
        }

        // HR Y-axis labels
        listOf(minHr, (minHr + maxHr) / 2, maxHr).forEach { bpm ->
            val y = yFor(bpm)
            val lbl = measurer.measure("$bpm", TextStyle(color = axisColor, fontSize = 9.sp))
            drawText(lbl, topLeft = Offset(2.dp.toPx(), (y - lbl.size.height / 2f).coerceAtLeast(0f)))
        }

        // Gradient fill under curve + zone-colored segments
        val coords = sorted.map { Offset(xFor(it.time), yFor(it.bpm)) }
        if (coords.size >= 2) {
            val fillPath = Path().apply {
                moveTo(coords.first().x, topPad + plotH)
                coords.forEach { lineTo(it.x, it.y) }
                lineTo(coords.last().x, topPad + plotH)
                close()
            }
            val topColor = HrZoneColors[zoneIndexFor(sorted[peakSampleIdx].bpm)]
            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(topColor.copy(alpha = 0.26f), Color.Transparent),
                    startY = topPad,
                    endY = topPad + plotH
                )
            )
            for (i in 1 until coords.size) {
                val segBpm = (sorted[i - 1].bpm + sorted[i].bpm) / 2
                drawLine(
                    color = HrZoneColors[zoneIndexFor(segBpm)],
                    start = coords[i - 1],
                    end = coords[i],
                    strokeWidth = 2.8.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        } else {
            val c = coords.first()
            drawCircle(HrZoneColors[zoneIndexFor(sorted.first().bpm)], radius = 4.dp.toPx(), center = c)
        }

        // Crisp bottom gold dots for completed sets (doesn't obscure zone bands)
        for (st in setTimes) {
            val x = xFor(st)
            drawCircle(
                color = GoldPr.copy(alpha = 0.90f),
                radius = 2.8.dp.toPx(),
                center = Offset(x, topPad + plotH - 3.dp.toPx())
            )
        }

        // Peak HR dot + compact badge
        val peakSample = sorted[peakSampleIdx]
        val peakPt = coords[peakSampleIdx]
        val peakZoneColor = HrZoneColors[zoneIndexFor(peakSample.bpm)]
        drawCircle(peakZoneColor.copy(alpha = 0.30f), radius = 7.dp.toPx(), center = peakPt)
        drawCircle(peakZoneColor, radius = 3.8.dp.toPx(), center = peakPt)
        if (selectedIdx == null) {
            val peakTxt = measurer.measure(
                "Max ${peakSample.bpm}",
                TextStyle(color = peakZoneColor, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            )
            val tx = (peakPt.x - peakTxt.size.width / 2f).coerceIn(leftPad, leftPad + plotW - peakTxt.size.width)
            val ty = (peakPt.y - peakTxt.size.height - 6.dp.toPx()).coerceAtLeast(0f)
            drawText(peakTxt, topLeft = Offset(tx, ty))
        }

        // Tap-to-inspect crosshair + zone & exercise pill
        selectedIdx?.let { idx ->
            val s = sorted[idx]
            val c = coords[idx]
            val zIdx = zoneIndexFor(s.bpm)
            val blkLabel = blocks.firstOrNull { !s.time.isBefore(it.start) && !s.time.isAfter(it.end) }?.label
            val timeStr = s.time.atZone(zone).toLocalTime().format(timeFmt)
            val tipText = buildString {
                append("$timeStr • ${s.bpm} bpm (Z${zIdx + 1})")
                if (!blkLabel.isNullOrBlank()) append(" • ${blkLabel.take(18)}")
            }
            drawLine(axisColor.copy(alpha = 0.7f), Offset(c.x, topPad), Offset(c.x, topPad + plotH), 1.3.dp.toPx())
            drawCircle(semanticColors.tooltipText, radius = 4.5.dp.toPx(), center = c)
            val tip = measurer.measure(tipText, TextStyle(color = semanticColors.tooltipText, fontSize = 10.sp, fontWeight = FontWeight.SemiBold))
            val padH = 5.dp.toPx()
            val padV = 2.dp.toPx()
            val pillW = tip.size.width + padH * 2f
            val pillH = tip.size.height + padV * 2f
            val tx = (c.x - pillW / 2f).coerceIn(leftPad, leftPad + plotW - pillW)
            drawRoundRect(
                color = semanticColors.tooltipBg,
                topLeft = Offset(tx, 0f),
                size = Size(pillW, pillH),
                cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
            )
            drawText(tip, topLeft = Offset(tx + padH, padV))
        }

        // X-axis time labels (start, mid, end)
        val firstLbl = measurer.measure(minT.atZone(zone).toLocalTime().format(timeFmt), TextStyle(color = axisColor, fontSize = 9.sp))
        drawText(firstLbl, topLeft = Offset(leftPad, topPad + plotH + 4.dp.toPx()))
        val midT = minT.plusSeconds((spanSec / 2f).toLong())
        val midLbl = measurer.measure(midT.atZone(zone).toLocalTime().format(timeFmt), TextStyle(color = axisColor, fontSize = 9.sp))
        drawText(midLbl, topLeft = Offset(leftPad + plotW / 2f - midLbl.size.width / 2f, topPad + plotH + 4.dp.toPx()))
        val lastLbl = measurer.measure(maxT.atZone(zone).toLocalTime().format(timeFmt), TextStyle(color = axisColor, fontSize = 9.sp))
        drawText(lastLbl, topLeft = Offset(leftPad + plotW - lastLbl.size.width, topPad + plotH + 4.dp.toPx()))
    }
}

@Composable
fun DailyHeartRateChart(
    samples: List<HcHrSample>,
    baselineBpm: Double?,
    hrMax: Int,
    modifier: Modifier = Modifier
) {
    val measurer = rememberTextMeasurer()
    val axisColor = MaterialTheme.colorScheme.onSurfaceVariant
    val semanticColors = LocalAppSemanticColors.current
    val gridColor = semanticColors.chartGrid.copy(alpha = 0.55f)
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    if (samples.isEmpty()) {
        Box(modifier = modifier.fillMaxWidth().height(175.dp))
        return
    }

    val safeHrMax = hrMax.coerceIn(130, 225)
    val sorted = samples.sortedBy { it.time }
    val minT = sorted.first().time
    val maxT = sorted.last().time
    val spanSec = Duration.between(minT, maxT).seconds.coerceAtLeast(300L).toFloat()
    val allBpms = sorted.map { it.bpm } + listOfNotNull(baselineBpm?.roundToInt())
    val minHr = max(40, ((allBpms.min() - 8) / 10) * 10)
    val maxHr = ((allBpms.max() + 10) / 10 + 1) * 10
    val hrSpan = (maxHr - minHr).coerceAtLeast(25).toFloat()
    val zone = remember { ZoneId.systemDefault() }
    val timeFmt = remember { DateTimeFormatter.ofPattern("HH:mm") }

    fun zoneColorFor(bpm: Int): Color {
        val ratio = bpm.toDouble() / safeHrMax.toDouble()
        return when {
            ratio < 0.60 -> HrZoneColors[1]
            ratio < 0.70 -> HrZoneColors[2]
            ratio < 0.85 -> HrZoneColors[3]
            else -> HrZoneColors[4]
        }
    }

    var selectedIdx by remember(sorted) { mutableStateOf<Int?>(null) }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(195.dp)
            .pointerInput(sorted, minT, spanSec) {
                detectTapGestures { offset ->
                    val leftPad = 36.dp.toPx()
                    val rightPad = 12.dp.toPx()
                    val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                    val tapRatio = ((offset.x - leftPad) / plotW).coerceIn(0f, 1f)
                    val targetSec = tapRatio * spanSec
                    val nearest = sorted.indices.minByOrNull { idx ->
                        val sec = Duration.between(minT, sorted[idx].time).seconds.toFloat()
                        abs(sec - targetSec)
                    }
                    if (nearest != null) {
                        selectedIdx = if (selectedIdx == nearest) null else nearest
                    }
                }
            }
    ) {
        val leftPad = 36.dp.toPx()
        val rightPad = 12.dp.toPx()
        val topPad = 18.dp.toPx()
        val bottomPad = 24.dp.toPx()
        val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
        val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

        fun xFor(t: Instant): Float {
            val sec = Duration.between(minT, t).seconds.toFloat()
            return leftPad + (sec / spanSec).coerceIn(0f, 1f) * plotW
        }

        fun yFor(bpm: Double): Float {
            val r = ((bpm - minHr) / hrSpan.toDouble()).toFloat().coerceIn(0f, 1f)
            return topPad + plotH * (1f - r)
        }

        // Subtle zone tint bands
        val zoneBounds = listOf(0.50, 0.60, 0.70, 0.85, 1.05)
        val bandAlpha = if (isDark) 0.14f else 0.09f
        for (z in 0..3) {
            val zLow = (safeHrMax * zoneBounds[z]).roundToInt().coerceIn(minHr, maxHr)
            val zHigh = (safeHrMax * zoneBounds[z + 1]).roundToInt().coerceIn(minHr, maxHr)
            if (zHigh > zLow) {
                val yTop = yFor(zHigh.toDouble())
                val yBot = yFor(zLow.toDouble())
                drawRect(
                    color = HrZoneColors[z + 1].copy(alpha = bandAlpha),
                    topLeft = Offset(leftPad, yTop),
                    size = Size(plotW, (yBot - yTop).coerceAtLeast(1f))
                )
            }
        }

        listOf(minHr, (minHr + maxHr) / 2, maxHr).forEach { bpm ->
            val y = yFor(bpm.toDouble())
            drawLine(gridColor, Offset(leftPad, y), Offset(leftPad + plotW, y), 1.dp.toPx())
            val lbl = measurer.measure("$bpm", TextStyle(color = axisColor, fontSize = 9.sp))
            drawText(lbl, topLeft = Offset(2.dp.toPx(), (y - lbl.size.height / 2f).coerceAtLeast(0f)))
        }

        baselineBpm?.let { base ->
            val by = yFor(base)
            drawLine(
                color = EmeraldRest.copy(alpha = 0.8f),
                start = Offset(leftPad, by),
                end = Offset(leftPad + plotW, by),
                strokeWidth = 1.4.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
            )
        }

        val coords = sorted.map { Offset(xFor(it.time), yFor(it.bpm.toDouble())) }
        if (coords.size >= 2) {
            val fillPath = Path().apply {
                moveTo(coords.first().x, topPad + plotH)
                coords.forEach { lineTo(it.x, it.y) }
                lineTo(coords.last().x, topPad + plotH)
                close()
            }
            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(CoralEnergy.copy(alpha = 0.24f), Color.Transparent),
                    startY = topPad,
                    endY = topPad + plotH
                )
            )
            for (i in 1 until coords.size) {
                val segBpm = (sorted[i - 1].bpm + sorted[i].bpm) / 2
                drawLine(
                    color = zoneColorFor(segBpm),
                    start = coords[i - 1],
                    end = coords[i],
                    strokeWidth = 2.4.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }

        // Latest sample glowing dot
        val lastCoord = coords.last()
        val lastColor = zoneColorFor(sorted.last().bpm)
        drawCircle(lastColor.copy(alpha = 0.28f), radius = 7.dp.toPx(), center = lastCoord)
        drawCircle(lastColor, radius = 3.8.dp.toPx(), center = lastCoord)

        selectedIdx?.let { idx ->
            val s = sorted[idx]
            val c = coords[idx]
            drawLine(axisColor.copy(alpha = 0.65f), Offset(c.x, topPad), Offset(c.x, topPad + plotH), 1.2.dp.toPx())
            drawCircle(semanticColors.tooltipText, radius = 4.5.dp.toPx(), center = c)
            val tip = measurer.measure(
                "${s.time.atZone(zone).toLocalTime().format(timeFmt)} • ${s.bpm} bpm",
                TextStyle(color = semanticColors.tooltipText, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            )
            val padH = 5.dp.toPx()
            val padV = 2.dp.toPx()
            val pillW = tip.size.width + padH * 2f
            val pillH = tip.size.height + padV * 2f
            val tx = (c.x - pillW / 2f).coerceIn(leftPad, leftPad + plotW - pillW)
            drawRoundRect(
                color = semanticColors.tooltipBg,
                topLeft = Offset(tx, 0f),
                size = Size(pillW, pillH),
                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
            )
            drawText(tip, topLeft = Offset(tx + padH, padV))
        }

        val firstLbl = measurer.measure(minT.atZone(zone).toLocalTime().format(timeFmt), TextStyle(color = axisColor, fontSize = 9.sp))
        drawText(firstLbl, topLeft = Offset(leftPad, topPad + plotH + 4.dp.toPx()))
        val lastLbl = measurer.measure(maxT.atZone(zone).toLocalTime().format(timeFmt), TextStyle(color = axisColor, fontSize = 9.sp))
        drawText(lastLbl, topLeft = Offset(leftPad + plotW - lastLbl.size.width, topPad + plotH + 4.dp.toPx()))
    }
}

@Composable
fun BodyWeightChart(
    entries: List<BodyWeightEntity>,
    modifier: Modifier = Modifier
) {
    val measurer = rememberTextMeasurer()
    val axisColor = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
    val sorted = entries.sortedBy { it.date }
    if (sorted.isEmpty()) return

    val valid = sorted.filter { !it.flaggedOutlier }.ifEmpty { sorted }
    val minKg = floor((valid.minOf { it.kg } - 3.0) / 5.0) * 5.0
    val maxKg = ceil((valid.maxOf { it.kg } + 3.0) / 5.0) * 5.0
    val span = (maxKg - minKg).coerceAtLeast(10.0)

    Canvas(modifier = modifier.fillMaxWidth().height(160.dp)) {
        val leftPad = 38.dp.toPx()
        val rightPad = 12.dp.toPx()
        val topPad = 10.dp.toPx()
        val bottomPad = 20.dp.toPx()
        val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
        val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

        listOf(minKg, (minKg + maxKg) / 2.0, maxKg).forEach { v ->
            val y = topPad + plotH * (1f - ((v - minKg) / span).toFloat().coerceIn(0f, 1f))
            drawLine(gridColor, Offset(leftPad, y), Offset(size.width - rightPad, y), 1.dp.toPx())
            val txt = measurer.measure("${v.roundToInt()}", TextStyle(color = axisColor, fontSize = 9.sp))
            drawText(txt, topLeft = Offset(2.dp.toPx(), y - txt.size.height / 2f))
        }

        val validPoints = mutableListOf<Offset>()
        sorted.forEachIndexed { idx, bw ->
            val xr = if (sorted.size == 1) 0.5f else idx.toFloat() / (sorted.size - 1).toFloat()
            val yr = ((bw.kg - minKg) / span).toFloat().coerceIn(0f, 1f)
            val pt = Offset(leftPad + xr * plotW, topPad + plotH * (1f - yr))
            if (bw.flaggedOutlier) {
                drawCircle(CoralEnergy, radius = 4.5.dp.toPx(), center = pt, style = Stroke(2.dp.toPx()))
            } else {
                validPoints += pt
            }
        }
        drawPath(validPoints.foldIndexed(Path()) { idx, acc, pt -> acc.apply { if (idx == 0) moveTo(pt.x, pt.y) else lineTo(pt.x, pt.y) } }, ElectricBlue, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round))
        validPoints.forEach { drawCircle(ElectricBlue, radius = 3.5.dp.toPx(), center = it) }
    }
}

@Composable
fun BodyCompositionMetricChart(
    points: List<MetricDataPoint>,
    accentColor: Color,
    selectedPoint: MetricDataPoint?,
    onSelectPoint: (MetricDataPoint?) -> Unit,
    showWeightOverlay: Boolean = false,
    formatAxisValue: (Double) -> String = { v ->
        if (abs(v - v.roundToInt()) < 0.05) "${v.roundToInt()}" else String.format(Locale.US, "%.1f", v)
    },
    modifier: Modifier = Modifier
) {
    val measurer = rememberTextMeasurer()
    val axisColor = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
    val dateFmt = remember { DateTimeFormatter.ofPattern("dd.MM") }
    val latestOnSelect by rememberUpdatedState(onSelectPoint)
    val latestSelectedPoint by rememberUpdatedState(selectedPoint)

    if (points.isEmpty()) {
        Box(modifier = modifier.fillMaxWidth().height(180.dp))
        return
    }

    val rawMin = points.minOf { it.value }
    val rawMax = points.maxOf { it.value }
    val rawSpan = (rawMax - rawMin).let { if (it < 0.2) 2.0 else it }
    val pad = rawSpan * 0.15
    val minVal = rawMin - pad
    val maxVal = rawMax + pad
    val span = (maxVal - minVal).coerceAtLeast(0.5)

    val overlayWeights = if (showWeightOverlay) points.mapNotNull { it.weightOverlayKg } else emptyList()
    val minW = overlayWeights.minOrNull()?.let { it - 1.5 } ?: 0.0
    val maxW = overlayWeights.maxOrNull()?.let { it + 1.5 } ?: 1.0
    val wSpan = (maxW - minW).coerceAtLeast(2.0)

    val minEpoch = points.first().date.toEpochDay().toDouble()
    val maxEpoch = points.last().date.toEpochDay().toDouble()
    val epochSpan = (maxEpoch - minEpoch).coerceAtLeast(1.0)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(200.dp)
            .pointerInput(points) {
                detectTapGestures { offset ->
                    val leftPad = 42.dp.toPx()
                    val rightPad = 14.dp.toPx()
                    val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                    val xs = points.map { p ->
                        val ratio = if (points.size == 1) 0.5f else ((p.date.toEpochDay() - minEpoch) / epochSpan).toFloat()
                        leftPad + ratio * plotW
                    }
                    val nearestIdx = xs.indices.minByOrNull { abs(xs[it] - offset.x) }
                    if (nearestIdx != null) {
                        val cand = points[nearestIdx]
                        latestOnSelect(if (latestSelectedPoint?.date == cand.date) null else cand)
                    }
                }
            }
    ) {
        val leftPad = 42.dp.toPx()
        val rightPad = 14.dp.toPx()
        val topPad = 12.dp.toPx()
        val bottomPad = 24.dp.toPx()
        val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
        val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

        fun xFor(p: MetricDataPoint): Float {
            val ratio = if (points.size == 1) 0.5f else ((p.date.toEpochDay() - minEpoch) / epochSpan).toFloat()
            return leftPad + ratio * plotW
        }

        fun yFor(v: Double): Float {
            val ratio = ((v - minVal) / span).toFloat().coerceIn(0f, 1f)
            return topPad + plotH * (1f - ratio)
        }

        // Grid + Y-axis labels
        val steps = 3
        for (i in 0..steps) {
            val v = minVal + (span * i / steps.toDouble())
            val y = yFor(v)
            drawLine(gridColor, Offset(leftPad, y), Offset(size.width - rightPad, y), 1.dp.toPx())
            val lbl = measurer.measure(formatAxisValue(v), TextStyle(color = axisColor, fontSize = 10.sp))
            drawText(lbl, topLeft = Offset(2.dp.toPx(), y - lbl.size.height / 2f))
        }

        // Optional dashed weight overlay (normalized)
        if (showWeightOverlay && overlayWeights.size >= 2) {
            val wPath = Path()
            var startedW = false
            points.forEach { p ->
                val w = p.weightOverlayKg ?: return@forEach
                val x = xFor(p)
                val y = topPad + plotH * (1f - ((w - minW) / wSpan).toFloat().coerceIn(0f, 1f))
                if (!startedW) {
                    wPath.moveTo(x, y)
                    startedW = true
                } else {
                    wPath.lineTo(x, y)
                }
            }
            drawPath(
                path = wPath,
                color = axisColor.copy(alpha = 0.55f),
                style = Stroke(
                    width = 1.6.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
                )
            )
        }

        // Primary curve + vertical gradient fill
        val coords = points.map { p -> Offset(xFor(p), yFor(p.value)) }
        if (coords.size >= 2) {
            val linePath = Path()
            val fillPath = Path()
            coords.forEachIndexed { idx, pt ->
                if (idx == 0) {
                    linePath.moveTo(pt.x, pt.y)
                    fillPath.moveTo(pt.x, topPad + plotH)
                    fillPath.lineTo(pt.x, pt.y)
                } else {
                    linePath.lineTo(pt.x, pt.y)
                    fillPath.lineTo(pt.x, pt.y)
                }
            }
            fillPath.lineTo(coords.last().x, topPad + plotH)
            fillPath.close()

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(accentColor.copy(alpha = 0.28f), accentColor.copy(alpha = 0.02f)),
                    startY = topPad,
                    endY = topPad + plotH
                )
            )
            drawPath(linePath, accentColor, style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round))
        }

        // Dots & selection crosshair
        val regR = if (points.size > 30) 2.2.dp.toPx() else 3.5.dp.toPx()
        points.forEachIndexed { idx, p ->
            val c = coords[idx]
            val isSelected = selectedPoint?.date == p.date
            if (isSelected) {
                drawLine(
                    color = axisColor.copy(alpha = 0.65f),
                    start = Offset(c.x, topPad),
                    end = Offset(c.x, topPad + plotH),
                    strokeWidth = 1.4.dp.toPx()
                )
                drawCircle(accentColor.copy(alpha = 0.28f), radius = 8.dp.toPx(), center = c)
                drawCircle(accentColor, radius = 4.8.dp.toPx(), center = c)
            } else {
                drawCircle(accentColor, radius = regR, center = c)
            }
        }

        // First & last date labels
        val firstLbl = measurer.measure(points.first().date.format(dateFmt), TextStyle(color = axisColor, fontSize = 10.sp))
        drawText(firstLbl, topLeft = Offset(leftPad, topPad + plotH + 4.dp.toPx()))
        if (points.size > 1) {
            val lastLbl = measurer.measure(points.last().date.format(dateFmt), TextStyle(color = axisColor, fontSize = 10.sp))
            drawText(lastLbl, topLeft = Offset(size.width - rightPad - lastLbl.size.width, topPad + plotH + 4.dp.toPx()))
        }
    }
}

@Composable
fun WatchDailyBarChart(
    dates: List<LocalDate>,
    values: List<Double>,
    goalValue: Double?,
    accentColor: Color,
    selectedIndex: Int?,
    onSelectIndex: (Int?) -> Unit,
    modifier: Modifier = Modifier
) {
    val measurer = rememberTextMeasurer()
    val axisColor = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = LocalAppSemanticColors.current.chartGrid.copy(alpha = 0.55f)
    val fmt = remember { DateTimeFormatter.ofPattern("dd.MM") }
    val latestOnSelect by rememberUpdatedState(onSelectIndex)
    val latestSelectedIndex by rememberUpdatedState(selectedIndex)

    if (dates.isEmpty() || values.isEmpty() || dates.size != values.size) {
        Box(modifier = modifier.fillMaxWidth().height(170.dp))
        return
    }

    val maxData = values.maxOrNull() ?: 0.0
    val maxBound = maxOf(maxData, goalValue ?: 0.0, 1.0) * 1.12

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(185.dp)
            .pointerInput(values) {
                detectTapGestures { offset ->
                    val leftPad = 38.dp.toPx()
                    val rightPad = 10.dp.toPx()
                    val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                    val slotW = plotW / values.size.toFloat()
                    val tappedIdx = ((offset.x - leftPad) / slotW).toInt().coerceIn(0, values.lastIndex)
                    latestOnSelect(if (latestSelectedIndex == tappedIdx) null else tappedIdx)
                }
            }
    ) {
        val leftPad = 38.dp.toPx()
        val rightPad = 10.dp.toPx()
        val topPad = 10.dp.toPx()
        val bottomPad = 24.dp.toPx()
        val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
        val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

        fun yFor(v: Double): Float {
            val ratio = (v / maxBound).toFloat().coerceIn(0f, 1f)
            return topPad + plotH * (1f - ratio)
        }

        // Grid + Y labels
        listOf(0.0, maxBound * 0.5, maxBound).forEach { v ->
            val y = yFor(v)
            drawLine(gridColor, Offset(leftPad, y), Offset(size.width - rightPad, y), 1.dp.toPx())
            val labelStr = if (maxBound >= 1000.0) {
                if (v < 1.0) "0" else String.format(Locale.US, "%.1fk", v / 1000.0)
            } else if (maxBound >= 15.0) {
                "${v.roundToInt()}"
            } else {
                String.format(Locale.US, "%.1f", v)
            }
            val txt = measurer.measure(labelStr, TextStyle(color = axisColor, fontSize = 9.sp))
            drawText(txt, topLeft = Offset(2.dp.toPx(), y - txt.size.height / 2f))
        }

        val slotW = plotW / values.size.toFloat()
        val barW = (slotW * 0.62f).coerceIn(4.dp.toPx(), 24.dp.toPx())
        val radius = CornerRadius(4.dp.toPx(), 4.dp.toPx())

        values.forEachIndexed { idx, v ->
            val xCenter = leftPad + slotW * (idx + 0.5f)
            val barTop = yFor(v)
            val barH = (topPad + plotH - barTop).coerceAtLeast(if (v > 0.0) 3.dp.toPx() else 0f)
            val metGoal = goalValue != null && goalValue > 0.0 && v >= goalValue
            val baseColor = if (metGoal) EmeraldRest else accentColor
            val alpha = when {
                selectedIndex == null -> 0.88f
                selectedIndex == idx -> 1f
                else -> 0.42f
            }
            if (barH > 0f) {
                drawRoundRect(
                    color = baseColor.copy(alpha = alpha),
                    topLeft = Offset(xCenter - barW / 2f, topPad + plotH - barH),
                    size = Size(barW, barH),
                    cornerRadius = radius
                )
            }
        }

        // Goal dashed horizontal line
        if (goalValue != null && goalValue > 0.0 && goalValue <= maxBound) {
            val gy = yFor(goalValue)
            drawLine(
                color = EmeraldRest.copy(alpha = 0.85f),
                start = Offset(leftPad, gy),
                end = Offset(size.width - rightPad, gy),
                strokeWidth = 1.6.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
            )
        }

        val firstLbl = measurer.measure(dates.first().format(fmt), TextStyle(color = axisColor, fontSize = 9.sp))
        drawText(firstLbl, topLeft = Offset(leftPad, topPad + plotH + 4.dp.toPx()))
        if (dates.size > 1) {
            val lastLbl = measurer.measure(dates.last().format(fmt), TextStyle(color = axisColor, fontSize = 9.sp))
            drawText(lastLbl, topLeft = Offset(size.width - rightPad - lastLbl.size.width, topPad + plotH + 4.dp.toPx()))
        }
    }
}

@Composable
fun EnergyBalancePairedBarChart(
    dates: List<LocalDate>,
    burnValues: List<Double>,
    intakeValues: List<Double>,
    burnColor: Color = CoralEnergy,
    intakeColor: Color = ElectricBlue,
    selectedIndex: Int?,
    onSelectIndex: (Int?) -> Unit,
    modifier: Modifier = Modifier
) {
    val measurer = rememberTextMeasurer()
    val axisColor = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = LocalAppSemanticColors.current.chartGrid.copy(alpha = 0.55f)
    val fmt = remember { DateTimeFormatter.ofPattern("dd.MM") }
    val latestOnSelect by rememberUpdatedState(onSelectIndex)
    val latestSelectedIndex by rememberUpdatedState(selectedIndex)

    if (dates.isEmpty() || dates.size != burnValues.size || dates.size != intakeValues.size) {
        Box(modifier = modifier.fillMaxWidth().height(170.dp))
        return
    }

    val maxBurn = burnValues.maxOrNull() ?: 0.0
    val maxIntake = intakeValues.maxOrNull() ?: 0.0
    val maxBound = maxOf(maxBurn, maxIntake, 1000.0) * 1.12

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(190.dp)
            .pointerInput(dates, burnValues, intakeValues) {
                detectTapGestures { offset ->
                    val leftPad = 38.dp.toPx()
                    val rightPad = 10.dp.toPx()
                    val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                    val slotW = plotW / dates.size.toFloat()
                    val tappedIdx = ((offset.x - leftPad) / slotW).toInt().coerceIn(0, dates.lastIndex)
                    latestOnSelect(if (latestSelectedIndex == tappedIdx) null else tappedIdx)
                }
            }
    ) {
        val leftPad = 38.dp.toPx()
        val rightPad = 10.dp.toPx()
        val topPad = 10.dp.toPx()
        val bottomPad = 24.dp.toPx()
        val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
        val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

        fun yFor(v: Double): Float {
            val ratio = (v / maxBound).toFloat().coerceIn(0f, 1f)
            return topPad + plotH * (1f - ratio)
        }

        // Grid + Y labels
        listOf(0.0, maxBound * 0.5, maxBound).forEach { v ->
            val y = yFor(v)
            drawLine(gridColor, Offset(leftPad, y), Offset(size.width - rightPad, y), 1.dp.toPx())
            val labelStr = if (v < 1.0) "0" else String.format(Locale.US, "%.1fk", v / 1000.0)
            val txt = measurer.measure(labelStr, TextStyle(color = axisColor, fontSize = 9.sp))
            drawText(txt, topLeft = Offset(2.dp.toPx(), y - txt.size.height / 2f))
        }

        val slotW = plotW / dates.size.toFloat()
        val gap = (slotW * 0.07f).coerceIn(1.dp.toPx(), 2.5.dp.toPx())
        val pairW = (slotW * 0.78f).coerceIn(6.dp.toPx(), 26.dp.toPx())
        val barW = ((pairW - gap) / 2f).coerceAtLeast(2.dp.toPx())
        val radius = CornerRadius(3.dp.toPx(), 3.dp.toPx())

        dates.indices.forEach { idx ->
            val xCenter = leftPad + slotW * (idx + 0.5f)
            val xLeft = xCenter - pairW / 2f
            val xRight = xLeft + barW + gap
            val alpha = when {
                selectedIndex == null -> 0.88f
                selectedIndex == idx -> 1f
                else -> 0.38f
            }

            val burn = burnValues[idx]
            if (burn > 0.0) {
                val barTop = yFor(burn)
                val barH = (topPad + plotH - barTop).coerceAtLeast(3.dp.toPx())
                drawRoundRect(
                    color = burnColor.copy(alpha = alpha),
                    topLeft = Offset(xLeft, topPad + plotH - barH),
                    size = Size(barW, barH),
                    cornerRadius = radius
                )
            }

            val intake = intakeValues[idx]
            if (intake > 0.0) {
                val barTop = yFor(intake)
                val barH = (topPad + plotH - barTop).coerceAtLeast(3.dp.toPx())
                drawRoundRect(
                    color = intakeColor.copy(alpha = alpha),
                    topLeft = Offset(xRight, topPad + plotH - barH),
                    size = Size(barW, barH),
                    cornerRadius = radius
                )
            }
        }

        val firstLbl = measurer.measure(dates.first().format(fmt), TextStyle(color = axisColor, fontSize = 9.sp))
        drawText(firstLbl, topLeft = Offset(leftPad, topPad + plotH + 4.dp.toPx()))
        if (dates.size > 1) {
            val lastLbl = measurer.measure(dates.last().format(fmt), TextStyle(color = axisColor, fontSize = 9.sp))
            drawText(lastLbl, topLeft = Offset(size.width - rightPad - lastLbl.size.width, topPad + plotH + 4.dp.toPx()))
        }
    }
}

@Composable
fun CaffeineDecayChart(
    analysis: CaffeineAnalysis,
    now: Instant,
    modifier: Modifier = Modifier
) {
    val measurer = rememberTextMeasurer()
    val axisColor = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = LocalAppSemanticColors.current.chartGrid.copy(alpha = 0.55f)
    val semanticColors = LocalAppSemanticColors.current
    val pts = analysis.curvePoints
    if (pts.size < 2) {
        Box(modifier = modifier.fillMaxWidth().height(155.dp))
        return
    }

    val accentColor = when (analysis.status) {
        CaffeineSleepStatus.SAFE -> ElectricBlue
        CaffeineSleepStatus.MODERATE -> GoldPr
        CaffeineSleepStatus.HIGH -> CoralEnergy
    }

    var selectedIdx by remember(pts) { mutableStateOf<Int?>(null) }

    val maxMg = maxOf(
        pts.maxOf { it.mg },
        analysis.sleepThresholdMg.toDouble() * 1.4,
        60.0
    ) * 1.1
    val startEpoch = pts.first().instant.epochSecond.toDouble()
    val endEpoch = pts.last().instant.epochSecond.toDouble()
    val spanEpoch = (endEpoch - startEpoch).coerceAtLeast(3600.0)
    val zone = remember { ZoneId.systemDefault() }
    val timeFmt = remember { DateTimeFormatter.ofPattern("HH:mm") }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(165.dp)
            .pointerInput(pts) {
                detectTapGestures { offset ->
                    val leftPad = 36.dp.toPx()
                    val rightPad = 12.dp.toPx()
                    val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                    val ratio = ((offset.x - leftPad) / plotW).coerceIn(0f, 1f)
                    val idx = (ratio * (pts.size - 1)).roundToInt().coerceIn(0, pts.lastIndex)
                    selectedIdx = if (selectedIdx == idx) null else idx
                }
            }
    ) {
        val leftPad = 36.dp.toPx()
        val rightPad = 12.dp.toPx()
        val topPad = 14.dp.toPx()
        val bottomPad = 24.dp.toPx()
        val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
        val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

        fun xFor(t: Instant): Float {
            val r = ((t.epochSecond - startEpoch) / spanEpoch).toFloat().coerceIn(0f, 1f)
            return leftPad + plotW * r
        }

        fun yFor(mg: Double): Float {
            val r = (mg / maxMg).toFloat().coerceIn(0f, 1f)
            return topPad + plotH * (1f - r)
        }

        // Horizontal Y grid
        listOf(0.0, maxMg * 0.5, maxMg).forEach { mgVal ->
            val y = yFor(mgVal)
            drawLine(gridColor, Offset(leftPad, y), Offset(size.width - rightPad, y), 1.dp.toPx())
            val lbl = measurer.measure("${mgVal.roundToInt()}", TextStyle(color = axisColor, fontSize = 9.sp))
            drawText(lbl, topLeft = Offset(2.dp.toPx(), y - lbl.size.height / 2f))
        }

        // Sleep threshold (50 mg) horizontal emerald dashed line
        val threshY = yFor(analysis.sleepThresholdMg.toDouble())
        drawLine(
            color = EmeraldRest.copy(alpha = 0.85f),
            start = Offset(leftPad, threshY),
            end = Offset(size.width - rightPad, threshY),
            strokeWidth = 1.4.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
        )

        // Vertical Bedtime dashed line
        if (!analysis.bedtimeInstant.isBefore(pts.first().instant) &&
            !analysis.bedtimeInstant.isAfter(pts.last().instant)
        ) {
            val bx = xFor(analysis.bedtimeInstant)
            drawLine(
                color = EmeraldRest.copy(alpha = 0.7f),
                start = Offset(bx, topPad),
                end = Offset(bx, topPad + plotH),
                strokeWidth = 1.4.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
            )
            val bedTxt = measurer.measure(
                analysis.bedtimeInstant.atZone(zone).toLocalTime().format(timeFmt),
                TextStyle(color = EmeraldRest, fontSize = 9.sp)
            )
            drawText(
                bedTxt,
                topLeft = Offset((bx - bedTxt.size.width / 2f).coerceIn(leftPad, size.width - rightPad - bedTxt.size.width), 0f)
            )
        }

        // Curve + Gradient fill
        val coords = pts.map { Offset(xFor(it.instant), yFor(it.mg)) }
        val linePath = Path()
        val fillPath = Path()
        coords.forEachIndexed { idx, c ->
            if (idx == 0) {
                linePath.moveTo(c.x, c.y)
                fillPath.moveTo(c.x, topPad + plotH)
                fillPath.lineTo(c.x, c.y)
            } else {
                linePath.lineTo(c.x, c.y)
                fillPath.lineTo(c.x, c.y)
            }
        }
        fillPath.lineTo(coords.last().x, topPad + plotH)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(accentColor.copy(alpha = 0.30f), accentColor.copy(alpha = 0.02f)),
                startY = topPad,
                endY = topPad + plotH
            )
        )
        drawPath(linePath, accentColor, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))

        // Current "Now" dot
        val nowX = xFor(now)
        val nowY = yFor(analysis.activeMgNow)
        drawCircle(accentColor.copy(alpha = 0.25f), radius = 8.dp.toPx(), center = Offset(nowX, nowY))
        drawCircle(accentColor, radius = 4.dp.toPx(), center = Offset(nowX, nowY))

        // Selection crosshair
        selectedIdx?.let { idx ->
            val p = pts[idx]
            val c = coords[idx]
            drawLine(axisColor.copy(alpha = 0.6f), Offset(c.x, topPad), Offset(c.x, topPad + plotH), 1.2.dp.toPx())
            drawCircle(semanticColors.tooltipText, radius = 4.5.dp.toPx(), center = c)
            val tipText = "${p.instant.atZone(zone).toLocalTime().format(timeFmt)} • ${p.mg.roundToInt()} mg"
            val tip = measurer.measure(tipText, TextStyle(color = semanticColors.tooltipText, fontSize = 10.sp))
            val padH = 4.dp.toPx()
            val padV = 2.dp.toPx()
            val pillW = tip.size.width + padH * 2
            val pillH = tip.size.height + padV * 2
            val tx = (c.x - pillW / 2f).coerceIn(leftPad, size.width - rightPad - pillW)
            drawRoundRect(
                color = semanticColors.tooltipBg,
                topLeft = Offset(tx, 0f),
                size = Size(pillW, pillH),
                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
            )
            drawText(tip, topLeft = Offset(tx + padH, padV))
        }

        // X axis first / now / last time labels
        val firstLbl = measurer.measure(pts.first().instant.atZone(zone).toLocalTime().format(timeFmt), TextStyle(color = axisColor, fontSize = 9.sp))
        drawText(firstLbl, topLeft = Offset(leftPad, topPad + plotH + 4.dp.toPx()))
        val lastLbl = measurer.measure(pts.last().instant.atZone(zone).toLocalTime().format(timeFmt), TextStyle(color = axisColor, fontSize = 9.sp))
        drawText(lastLbl, topLeft = Offset(size.width - rightPad - lastLbl.size.width, topPad + plotH + 4.dp.toPx()))
    }
}

@Composable
fun VitalsTrendChart(
    points: List<Pair<LocalDate, Double>>,
    baselineValue: Double?,
    lineColor: Color,
    unitLabel: String,
    modifier: Modifier = Modifier
) {
    val measurer = rememberTextMeasurer()
    val axisColor = MaterialTheme.colorScheme.onSurfaceVariant
    val semanticColors = LocalAppSemanticColors.current
    val gridColor = semanticColors.chartGrid.copy(alpha = 0.55f)
    val dateFmt = remember { DateTimeFormatter.ofPattern("dd.MM") }
    if (points.isEmpty()) {
        Box(modifier = modifier.fillMaxWidth().height(165.dp))
        return
    }
    val sorted = points.sortedBy { it.first }
    val allVals = sorted.map { it.second } + listOfNotNull(baselineValue)
    val rawMin = allVals.min()
    val rawMax = allVals.max()
    val baseRange = (rawMax - rawMin).coerceAtLeast(maxOf(abs(rawMax) * 0.1, 0.05))
    val pad = baseRange * 0.18
    val minVal = rawMin - pad
    val maxVal = rawMax + pad
    val span = (maxVal - minVal).coerceAtLeast(0.05)

    fun fmtVal(v: Double): String = when {
        span < 2.0 -> String.format(Locale.US, "%.2f", v)
        abs(v) < 10.0 -> String.format(Locale.US, "%.1f", v)
        else -> v.roundToInt().toString()
    }

    var selectedIdx by remember(sorted) { mutableStateOf<Int?>(null) }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(175.dp)
            .pointerInput(sorted) {
                detectTapGestures { offset ->
                    val leftPad = 42.dp.toPx()
                    val rightPad = 12.dp.toPx()
                    val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                    val ratio = ((offset.x - leftPad) / plotW).coerceIn(0f, 1f)
                    val idx = if (sorted.size <= 1) 0 else (ratio * (sorted.size - 1)).roundToInt().coerceIn(0, sorted.lastIndex)
                    selectedIdx = if (selectedIdx == idx) null else idx
                }
            }
    ) {
        val leftPad = 42.dp.toPx()
        val rightPad = 12.dp.toPx()
        val topPad = 16.dp.toPx()
        val bottomPad = 24.dp.toPx()
        val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
        val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

        fun xFor(idx: Int): Float = if (sorted.size <= 1) leftPad + plotW / 2f
        else leftPad + (idx.toFloat() / sorted.lastIndex.toFloat()) * plotW

        fun yFor(v: Double): Float {
            val r = ((v - minVal) / span).toFloat().coerceIn(0f, 1f)
            return topPad + plotH * (1f - r)
        }

        for (i in 0..3) {
            val v = minVal + span * i / 3.0
            val y = yFor(v)
            drawLine(gridColor, Offset(leftPad, y), Offset(size.width - rightPad, y), 1.dp.toPx())
            val lbl = measurer.measure(fmtVal(v), TextStyle(color = axisColor, fontSize = 9.sp))
            drawText(lbl, topLeft = Offset(2.dp.toPx(), y - lbl.size.height / 2f))
        }

        baselineValue?.let { base ->
            val by = yFor(base)
            drawLine(
                color = axisColor.copy(alpha = 0.7f),
                start = Offset(leftPad, by),
                end = Offset(size.width - rightPad, by),
                strokeWidth = 1.4.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
            )
        }

        val coords = sorted.mapIndexed { idx, (_, v) -> Offset(xFor(idx), yFor(v)) }
        val linePath = Path()
        val fillPath = Path()
        coords.forEachIndexed { idx, pt ->
            if (idx == 0) {
                linePath.moveTo(pt.x, pt.y)
                fillPath.moveTo(pt.x, topPad + plotH)
                fillPath.lineTo(pt.x, pt.y)
            } else {
                linePath.lineTo(pt.x, pt.y)
                fillPath.lineTo(pt.x, pt.y)
            }
        }
        fillPath.lineTo(coords.last().x, topPad + plotH)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(lineColor.copy(alpha = 0.28f), lineColor.copy(alpha = 0.02f)),
                startY = topPad,
                endY = topPad + plotH
            )
        )
        if (coords.size > 1) {
            drawPath(linePath, lineColor, style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round))
        }
        coords.forEach { c ->
            drawCircle(lineColor, radius = 3.dp.toPx(), center = c)
        }

        selectedIdx?.let { idx ->
            val (d, v) = sorted[idx]
            val c = coords[idx]
            drawLine(axisColor.copy(alpha = 0.6f), Offset(c.x, topPad), Offset(c.x, topPad + plotH), 1.2.dp.toPx())
            drawCircle(semanticColors.tooltipText, radius = 4.5.dp.toPx(), center = c)
            val tip = measurer.measure("${d.format(dateFmt)} • ${fmtVal(v)} $unitLabel", TextStyle(color = semanticColors.tooltipText, fontSize = 10.sp))
            val padH = 4.dp.toPx()
            val padV = 2.dp.toPx()
            val pillW = tip.size.width + padH * 2
            val pillH = tip.size.height + padV * 2
            val tx = (c.x - pillW / 2f).coerceIn(leftPad, size.width - rightPad - pillW)
            drawRoundRect(
                color = semanticColors.tooltipBg,
                topLeft = Offset(tx, 0f),
                size = Size(pillW, pillH),
                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
            )
            drawText(tip, topLeft = Offset(tx + padH, padV))
        }

        val firstLbl = measurer.measure(sorted.first().first.format(dateFmt), TextStyle(color = axisColor, fontSize = 9.sp))
        drawText(firstLbl, topLeft = Offset(leftPad, topPad + plotH + 4.dp.toPx()))
        val lastLbl = measurer.measure(sorted.last().first.format(dateFmt), TextStyle(color = axisColor, fontSize = 9.sp))
        drawText(lastLbl, topLeft = Offset(size.width - rightPad - lastLbl.size.width, topPad + plotH + 4.dp.toPx()))
    }
}

@Composable
fun LabMarkerTrendChart(
    points: List<Pair<LocalDate, Double>>,
    labMin: Double?,
    labMax: Double?,
    optMin: Double?,
    optMax: Double?,
    unit: String,
    modifier: Modifier = Modifier
) {
    val measurer = rememberTextMeasurer()
    val axisColor = MaterialTheme.colorScheme.onSurfaceVariant
    val semanticColors = LocalAppSemanticColors.current
    val gridColor = semanticColors.chartGrid.copy(alpha = 0.55f)
    val dateFmt = remember { DateTimeFormatter.ofPattern("dd.MM.yy") }
    if (points.isEmpty()) {
        Box(modifier = modifier.fillMaxWidth().height(165.dp))
        return
    }
    val sorted = points.sortedBy { it.first }
    val allVals = sorted.map { it.second } + listOfNotNull(labMin, labMax, optMin, optMax)
    val rawMin = allVals.min()
    val rawMax = allVals.max()
    val baseRange = (rawMax - rawMin).coerceAtLeast(maxOf(abs(rawMax) * 0.1, 0.05))
    val pad = baseRange * 0.15
    val minVal = rawMin - pad
    val maxVal = rawMax + pad
    val span = (maxVal - minVal).coerceAtLeast(0.05)

    val minEpoch = sorted.first().first.toEpochDay().toDouble()
    val maxEpoch = sorted.last().first.toEpochDay().toDouble()
    val epochSpan = (maxEpoch - minEpoch).coerceAtLeast(1.0)

    fun fmtVal(v: Double): String = when {
        span < 2.0 -> String.format(Locale.US, "%.2f", v)
        abs(v) < 10.0 -> String.format(Locale.US, "%.1f", v)
        else -> v.roundToInt().toString()
    }

    var selectedIdx by remember(sorted) { mutableStateOf<Int?>(null) }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(180.dp)
            .pointerInput(sorted) {
                detectTapGestures { offset ->
                    val leftPad = 42.dp.toPx()
                    val rightPad = 12.dp.toPx()
                    val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                    val xs = sorted.map { (d, _) ->
                        val ratio = if (sorted.size <= 1) 0.5f else ((d.toEpochDay() - minEpoch) / epochSpan).toFloat()
                        leftPad + ratio * plotW
                    }
                    val nearestIdx = xs.indices.minByOrNull { abs(xs[it] - offset.x) }
                    if (nearestIdx != null) {
                        selectedIdx = if (selectedIdx == nearestIdx) null else nearestIdx
                    }
                }
            }
    ) {
        val leftPad = 42.dp.toPx()
        val rightPad = 12.dp.toPx()
        val topPad = 16.dp.toPx()
        val bottomPad = 24.dp.toPx()
        val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
        val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

        fun xFor(d: LocalDate): Float = if (sorted.size <= 1) leftPad + plotW / 2f
        else leftPad + ((d.toEpochDay() - minEpoch) / epochSpan).toFloat().coerceIn(0f, 1f) * plotW

        fun yFor(v: Double): Float {
            val r = ((v - minVal) / span).toFloat().coerceIn(0f, 1f)
            return topPad + plotH * (1f - r)
        }

        // Lab reference band (soft blue)
        if (labMin != null && labMax != null) {
            val yTop = yFor(labMax)
            val yBot = yFor(labMin)
            drawRect(
                color = ElectricBlue.copy(alpha = 0.10f),
                topLeft = Offset(leftPad, yTop),
                size = Size(plotW, (yBot - yTop).coerceAtLeast(2f))
            )
        }

        // Athlete optimum band (soft emerald)
        if (optMin != null && optMax != null) {
            val yTop = yFor(optMax)
            val yBot = yFor(optMin)
            drawRect(
                color = EmeraldRest.copy(alpha = 0.18f),
                topLeft = Offset(leftPad, yTop),
                size = Size(plotW, (yBot - yTop).coerceAtLeast(2f))
            )
        }

        for (i in 0..3) {
            val v = minVal + span * i / 3.0
            val y = yFor(v)
            drawLine(gridColor, Offset(leftPad, y), Offset(size.width - rightPad, y), 1.dp.toPx())
            val lbl = measurer.measure(fmtVal(v), TextStyle(color = axisColor, fontSize = 9.sp))
            drawText(lbl, topLeft = Offset(2.dp.toPx(), y - lbl.size.height / 2f))
        }

        val coords = sorted.map { (d, v) -> Offset(xFor(d), yFor(v)) }
        if (coords.size > 1) {
            val path = Path().apply {
                coords.forEachIndexed { idx, pt ->
                    if (idx == 0) moveTo(pt.x, pt.y) else lineTo(pt.x, pt.y)
                }
            }
            drawPath(path, ElectricBlue, style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round))
        }
        sorted.forEachIndexed { idx, (_, v) ->
            val c = coords[idx]
            val zone = com.gymtracker.app.domain.LabReferenceCatalog.evaluateZone(v, labMin, labMax, optMin, optMax)
            val dotColor = when (zone) {
                com.gymtracker.app.domain.MarkerZone.OPTIMAL -> EmeraldRest
                com.gymtracker.app.domain.MarkerZone.BELOW_OPT, com.gymtracker.app.domain.MarkerZone.ABOVE_OPT -> ElectricBlue
                com.gymtracker.app.domain.MarkerZone.BELOW_LAB, com.gymtracker.app.domain.MarkerZone.ABOVE_LAB -> CoralEnergy
            }
            drawCircle(dotColor, radius = 4.5.dp.toPx(), center = c)
        }

        selectedIdx?.let { idx ->
            val (d, v) = sorted[idx]
            val c = coords[idx]
            drawLine(axisColor.copy(alpha = 0.6f), Offset(c.x, topPad), Offset(c.x, topPad + plotH), 1.2.dp.toPx())
            drawCircle(semanticColors.tooltipText, radius = 5.dp.toPx(), center = c)
            val tip = measurer.measure("${d.format(dateFmt)} • ${fmtVal(v)} $unit", TextStyle(color = semanticColors.tooltipText, fontSize = 10.sp))
            val padH = 4.dp.toPx()
            val padV = 2.dp.toPx()
            val pillW = tip.size.width + padH * 2
            val pillH = tip.size.height + padV * 2
            val tx = (c.x - pillW / 2f).coerceIn(leftPad, size.width - rightPad - pillW)
            drawRoundRect(
                color = semanticColors.tooltipBg,
                topLeft = Offset(tx, 0f),
                size = Size(pillW, pillH),
                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
            )
            drawText(tip, topLeft = Offset(tx + padH, padV))
        }

        val firstLbl = measurer.measure(sorted.first().first.format(dateFmt), TextStyle(color = axisColor, fontSize = 9.sp))
        drawText(firstLbl, topLeft = Offset(leftPad, topPad + plotH + 4.dp.toPx()))
        if (sorted.size > 1) {
            val lastLbl = measurer.measure(sorted.last().first.format(dateFmt), TextStyle(color = axisColor, fontSize = 9.sp))
            drawText(lastLbl, topLeft = Offset(size.width - rightPad - lastLbl.size.width, topPad + plotH + 4.dp.toPx()))
        }
    }
}
