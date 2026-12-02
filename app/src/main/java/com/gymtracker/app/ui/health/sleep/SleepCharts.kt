package com.gymtracker.app.ui.health.sleep

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gymtracker.app.R
import com.gymtracker.app.domain.sleep.DesaturationEvent
import com.gymtracker.app.domain.sleep.SleepStage
import com.gymtracker.app.domain.sleep.SleepStageSegment
import com.gymtracker.app.domain.sleep.TimestampedValue
import com.gymtracker.app.ui.theme.LocalAppSemanticColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun SleepStageProportionBar(
    deepMin: Int,
    lightMin: Int,
    remMin: Int,
    awakeMin: Int,
    modifier: Modifier = Modifier
) {
    val sem = LocalAppSemanticColors.current
    val total = (deepMin + lightMin + remMin + awakeMin).coerceAtLeast(1)
    val deepPct = (deepMin * 100f / total).roundToInt()
    val lightPct = (lightMin * 100f / total).roundToInt()
    val remPct = (remMin * 100f / total).roundToInt()
    val awakePct = (awakeMin * 100f / total).roundToInt()
    val cd = stringResource(R.string.sleep_stage_bar_cd, deepPct, lightPct, remPct, awakePct)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(12.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(sem.cardElevated)
            .semantics { contentDescription = cd }
    ) {
        if (deepMin > 0) Box(Modifier.weight(deepMin.toFloat()).fillMaxHeight().background(sem.sleepDeep))
        if (lightMin > 0) Box(Modifier.weight(lightMin.toFloat()).fillMaxHeight().background(sem.sleepLight))
        if (remMin > 0) Box(Modifier.weight(remMin.toFloat()).fillMaxHeight().background(sem.sleepRem))
        if (awakeMin > 0) Box(Modifier.weight(awakeMin.toFloat()).fillMaxHeight().background(sem.sleepAwake))
    }
}

@Composable
fun SleepHypnogramChart(
    sleepStartEpochMs: Long,
    sleepEndEpochMs: Long,
    segments: List<SleepStageSegment>,
    hrSamples: List<TimestampedValue>,
    rrSamples: List<TimestampedValue>,
    spo2Samples: List<TimestampedValue>,
    desatEvents: List<DesaturationEvent>,
    showHrOverlay: Boolean,
    showRrOverlay: Boolean,
    showSpo2DropsOverlay: Boolean,
    locale: Locale,
    modifier: Modifier = Modifier
) {
    val sem = LocalAppSemanticColors.current
    val axisColor = MaterialTheme.colorScheme.onSurfaceVariant
    val textMeasurer = rememberTextMeasurer()
    val hypCd = stringResource(R.string.sleep_hypnogram_cd)
    val awakeLabel = stringResource(R.string.sleep_stage_awake)
    val remLabel = stringResource(R.string.sleep_stage_rem)
    val lightLabel = stringResource(R.string.sleep_stage_light)
    val deepLabel = stringResource(R.string.sleep_stage_deep)

    // Hoisted out of Canvas onDraw per guardrail
    val timeFormatter = remember(locale) { DateTimeFormatter.ofPattern("HH:mm", locale) }
    val hrPath = remember { Path() }
    val rrPath = remember { Path() }
    val stepPath = remember { Path() }
    val zone = remember { ZoneId.systemDefault() }

    var scrubFraction by remember(sleepStartEpochMs, sleepEndEpochMs, segments) { mutableStateOf<Float?>(null) }
    var chartLeftPx by remember { mutableStateOf(0f) }
    var chartWidthPx by remember { mutableStateOf(1f) }

    val latestStart by rememberUpdatedState(sleepStartEpochMs)
    val latestEnd by rememberUpdatedState(sleepEndEpochMs)
    val latestSegments by rememberUpdatedState(segments)
    val latestHr by rememberUpdatedState(hrSamples)
    val latestRr by rememberUpdatedState(rrSamples)
    val latestSpo2 by rememberUpdatedState(spo2Samples)

    fun stageColor(stage: SleepStage): Color = when (stage) {
        SleepStage.AWAKE -> sem.sleepAwake
        SleepStage.REM -> sem.sleepRem
        SleepStage.LIGHT -> sem.sleepLight
        SleepStage.DEEP -> sem.sleepDeep
    }

    fun stageLevelIndex(stage: SleepStage): Int = when (stage) {
        SleepStage.AWAKE -> 0
        SleepStage.REM -> 1
        SleepStage.LIGHT -> 2
        SleepStage.DEEP -> 3
    }

    fun stageDisplayName(stage: SleepStage): String = when (stage) {
        SleepStage.AWAKE -> awakeLabel
        SleepStage.REM -> remLabel
        SleepStage.LIGHT -> lightLabel
        SleepStage.DEEP -> deepLabel
    }

    fun updateScrub(xPx: Float) {
        val w = chartWidthPx.coerceAtLeast(1f)
        scrubFraction = ((xPx - chartLeftPx) / w).coerceIn(0f, 1f)
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(228.dp)
            .semantics { contentDescription = hypCd }
            .pointerInput(sleepStartEpochMs, sleepEndEpochMs) {
                detectTapGestures(
                    onTap = { pos ->
                        val frac = ((pos.x - chartLeftPx) / chartWidthPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                        scrubFraction = if (scrubFraction != null && abs(scrubFraction!! - frac) < 0.03f) {
                            null
                        } else {
                            frac
                        }
                    }
                )
            }
            .pointerInput(sleepStartEpochMs, sleepEndEpochMs) {
                detectHorizontalDragGestures(
                    onDragStart = { pos -> updateScrub(pos.x) },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        updateScrub(change.position.x)
                    }
                )
            }
    ) {
        val leftPad = 52.dp.toPx()
        val rightPad = 10.dp.toPx()
        val topPad = 32.dp.toPx()
        val bottomPad = 24.dp.toPx()
        val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
        val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)
        chartLeftPx = leftPad
        chartWidthPx = plotW

        val startMs = latestStart
        val endMs = latestEnd.coerceAtLeast(startMs + 60_000L)
        val spanMs = (endMs - startMs).toDouble()
        fun xFor(epochMs: Long): Float =
            (leftPad + ((epochMs - startMs) / spanMs).toFloat().coerceIn(0f, 1f) * plotW)

        val bandH = plotH / 4f
        fun yCenterFor(stage: SleepStage): Float = topPad + (stageLevelIndex(stage) + 0.5f) * bandH

        // Stage Y-axis labels & horizontal guide rows
        val labels = listOf(awakeLabel, remLabel, lightLabel, deepLabel)
        val labelStyle = TextStyle(color = axisColor, fontSize = 9.sp, fontWeight = FontWeight.Medium)
        labels.forEachIndexed { idx, txt ->
            val yTop = topPad + idx * bandH
            val yCenter = yTop + bandH / 2f
            drawLine(
                color = sem.chartGrid.copy(alpha = 0.45f),
                start = Offset(leftPad, yTop + bandH),
                end = Offset(leftPad + plotW, yTop + bandH),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
            )
            val measured = textMeasurer.measure(txt, labelStyle)
            drawText(
                measured,
                topLeft = Offset(
                    (leftPad - measured.size.width - 6.dp.toPx()).coerceAtLeast(0f),
                    yCenter - measured.size.height / 2f
                )
            )
        }

        // Stepped hypnogram bars + transition lines
        val segs = latestSegments
        if (segs.isNotEmpty()) {
            stepPath.reset()
            segs.forEachIndexed { idx, seg ->
                val x1 = xFor(seg.startEpochMs)
                val x2 = xFor(seg.endEpochMs).coerceAtLeast(x1 + 1.dp.toPx())
                val c = stageColor(seg.stage)
                val yTop = topPad + stageLevelIndex(seg.stage) * bandH + 3.dp.toPx()
                val rectH = (bandH - 6.dp.toPx()).coerceAtLeast(4.dp.toPx())
                drawRect(
                    color = c.copy(alpha = 0.88f),
                    topLeft = Offset(x1, yTop),
                    size = Size(x2 - x1, rectH)
                )
                val yc = yCenterFor(seg.stage)
                if (idx == 0) {
                    stepPath.moveTo(x1, yc)
                } else {
                    stepPath.lineTo(x1, yc)
                }
                stepPath.lineTo(x2, yc)
            }
            drawPath(
                path = stepPath,
                color = axisColor.copy(alpha = 0.35f),
                style = Stroke(width = 1.2.dp.toPx())
            )
        }

        // HR overlay
        if (showHrOverlay && latestHr.size >= 2) {
            val minHr = (latestHr.minOf { it.value } - 3.0).coerceAtLeast(30.0)
            val maxHr = (latestHr.maxOf { it.value } + 3.0).coerceAtLeast(minHr + 10.0)
            hrPath.reset()
            latestHr.forEachIndexed { idx, pt ->
                val x = xFor(pt.epochMs)
                val norm = ((pt.value - minHr) / (maxHr - minHr)).toFloat().coerceIn(0f, 1f)
                val y = topPad + plotH * (1f - norm)
                if (idx == 0) hrPath.moveTo(x, y) else hrPath.lineTo(x, y)
            }
            drawPath(
                path = hrPath,
                color = sem.sleepHrLine,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
            )
        }

        // RR overlay
        if (showRrOverlay && latestRr.size >= 2) {
            val minRr = (latestRr.minOf { it.value } - 1.5).coerceAtLeast(6.0)
            val maxRr = (latestRr.maxOf { it.value } + 1.5).coerceAtLeast(minRr + 4.0)
            rrPath.reset()
            latestRr.forEachIndexed { idx, pt ->
                val x = xFor(pt.epochMs)
                val norm = ((pt.value - minRr) / (maxRr - minRr)).toFloat().coerceIn(0f, 1f)
                val y = topPad + plotH * (1f - norm)
                if (idx == 0) rrPath.moveTo(x, y) else rrPath.lineTo(x, y)
            }
            drawPath(
                path = rrPath,
                color = sem.sleepRrLine,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
            )
        }

        // SpO2 >= 3% desaturation drop markers
        if (showSpo2DropsOverlay && desatEvents.isNotEmpty()) {
            desatEvents.forEach { ev ->
                val cx = xFor((ev.startEpochMs + ev.endEpochMs) / 2L)
                drawLine(
                    color = sem.sleepSpo2Drop.copy(alpha = 0.45f),
                    start = Offset(cx, topPad),
                    end = Offset(cx, topPad + plotH),
                    strokeWidth = 1.5.dp.toPx()
                )
                drawCircle(
                    color = sem.sleepSpo2Drop,
                    radius = 4.5.dp.toPx(),
                    center = Offset(cx, topPad + 6.dp.toPx())
                )
            }
        }

        // X-axis time ticks (start, mid, end)
        val tickFractions = listOf(0f, 0.5f, 1f)
        tickFractions.forEach { f ->
            val tMs = startMs + (spanMs * f).toLong()
            val lbl = Instant.ofEpochMilli(tMs).atZone(zone).toLocalTime().format(timeFormatter)
            val m = textMeasurer.measure(lbl, labelStyle)
            val rawX = leftPad + f * plotW - m.size.width / 2f
            val clampedX = rawX.coerceIn(leftPad, leftPad + plotW - m.size.width)
            drawText(m, topLeft = Offset(clampedX, topPad + plotH + 6.dp.toPx()))
        }

        // Interactive crosshair & tooltip
        scrubFraction?.let { frac ->
            val cx = leftPad + frac * plotW
            val tMs = startMs + (spanMs * frac).toLong()
            drawLine(
                color = axisColor,
                start = Offset(cx, topPad),
                end = Offset(cx, topPad + plotH),
                strokeWidth = 1.4.dp.toPx()
            )
            val stageAt = latestSegments.firstOrNull { tMs in it.startEpochMs..it.endEpochMs }?.stage
            val hrAt = nearestSampleValue(latestHr, tMs, 8 * 60_000L)
            val rrAt = nearestSampleValue(latestRr, tMs, 20 * 60_000L)
            val spo2At = nearestSampleValue(latestSpo2, tMs, 15 * 60_000L)

            val tLabel = Instant.ofEpochMilli(tMs).atZone(zone).toLocalTime().format(timeFormatter)
            val parts = buildList {
                add(tLabel)
                stageAt?.let { add(stageDisplayName(it)) }
                hrAt?.let { add("${it.roundToInt()} bpm") }
                rrAt?.let { add(String.format(locale, "%.1f br/m", it)) }
                spo2At?.let { add("${it.roundToInt()}%") }
            }
            val pillText = parts.joinToString(" • ")
            val tipStyle = TextStyle(color = sem.tooltipText, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            val measured = textMeasurer.measure(pillText, tipStyle)
            val padH = 8.dp.toPx()
            val padV = 4.dp.toPx()
            val pillW = measured.size.width + padH * 2
            val pillH = measured.size.height + padV * 2
            val pillX = (cx - pillW / 2f).coerceIn(leftPad, (leftPad + plotW - pillW).coerceAtLeast(leftPad))
            drawRoundRect(
                color = sem.tooltipBg,
                topLeft = Offset(pillX, 2.dp.toPx()),
                size = Size(pillW, pillH),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx(), 6.dp.toPx())
            )
            drawText(measured, topLeft = Offset(pillX + padH, 2.dp.toPx() + padV))
        }
    }
}

private fun nearestSampleValue(
    sorted: List<TimestampedValue>,
    targetMs: Long,
    maxDistMs: Long
): Double? {
    if (sorted.isEmpty()) return null
    val idx = sorted.binarySearchBy(targetMs) { it.epochMs }
    if (idx >= 0) return sorted[idx].value
    val ins = -idx - 1
    val l = sorted.getOrNull(ins - 1)
    val r = sorted.getOrNull(ins)
    val best = listOfNotNull(l, r).minByOrNull { abs(it.epochMs - targetMs) } ?: return null
    return if (abs(best.epochMs - targetMs) <= maxDistMs) best.value else null
}
