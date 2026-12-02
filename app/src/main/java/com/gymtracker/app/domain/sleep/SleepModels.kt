package com.gymtracker.app.domain.sleep

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Locale

enum class SleepStage {
    AWAKE,
    LIGHT,
    DEEP,
    REM
}

enum class SleepStagesSource {
    NATIVE_HC,
    ESTIMATED_HR_RR,
    ESTIMATED_HR_ONLY,
    NONE
}

data class TimestampedValue(
    val epochMs: Long,
    val value: Double
)

data class SleepStageSegment(
    val stage: SleepStage,
    val startEpochMs: Long,
    val endEpochMs: Long
) {
    val durationMinutes: Int
        get() = ((endEpochMs - startEpochMs) / 60_000L).toInt().coerceAtLeast(0)
}

data class OvernightSleepRawData(
    val wakeDateIso: String,
    val sleepStartEpochMs: Long,
    val sleepEndEpochMs: Long,
    val originPackage: String,
    val fragmentCount: Int,
    val interSessionAwakeGaps: List<Pair<Long, Long>>,
    val nativeStages: List<SleepStageSegment>,
    val hrSamples: List<TimestampedValue>,
    val rrSamples: List<TimestampedValue>,
    val spo2Samples: List<TimestampedValue>
)

data class SleepEpoch(
    val index: Int,
    val centerEpochMs: Long,
    val tNorm: Double,
    val hrBpm: Double?,
    val hrMissing: Boolean,
    val rrRpm: Double?,
    val hasSpo2Gap: Boolean,
    val isForcedAwakeGap: Boolean
)

data class SanitizedSleepData(
    val sleepStartEpochMs: Long,
    val sleepEndEpochMs: Long,
    val epochs: List<SleepEpoch>,
    val validHrSamples: List<TimestampedValue>,
    val validRrSamples: List<TimestampedValue>,
    val validSpo2Samples: List<TimestampedValue>,
    val hrInSleepCount: Int,
    val rrInSleepCount: Int,
    val spo2InSleepCount: Int,
    val hrMedianIntervalMin: Double?,
    val rrMedianIntervalMin: Double?,
    val spo2MedianIntervalMin: Double?,
    val wasRrScaledDown: Boolean,
    val isRrTimeSeriesUsable: Boolean,
    val isSpo2GapProxyUsable: Boolean
)

@Serializable
data class SleepInspectorMeta(
    val pkg: String = "",
    val hrN: Int = 0,
    val rrN: Int = 0,
    val spN: Int = 0,
    val hrInt: Double? = null,
    val rrInt: Double? = null,
    val spInt: Double? = null,
    val rrAct: Boolean = false,
    val rrFix: Boolean = false,
    val spGap: Boolean = false
)

@Serializable
private data class CompactSegmentDto(
    val t: String,
    val a: Int,
    val b: Int
)

@Serializable
private data class CompactSleepPayloadDto(
    val v: Int = 1,
    val s: List<CompactSegmentDto> = emptyList(),
    val alt: List<CompactSegmentDto> = emptyList(),
    val m: SleepInspectorMeta? = null
)

data class DecodedSleepPayload(
    val segments: List<SleepStageSegment>,
    val altSegments: List<SleepStageSegment>,
    val meta: SleepInspectorMeta?
)

/**
 * Compact JSON codec persisting hypnogram segments as minute offsets from sleepStartEpochMs
 * plus diagnostic inspector metadata (< 1.5 KB per night in Room daily_vitals.sleepStagesJson).
 */
object SleepStagesCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
        isLenient = true
    }

    private fun stageCode(stage: SleepStage): String = when (stage) {
        SleepStage.AWAKE -> "A"
        SleepStage.LIGHT -> "L"
        SleepStage.DEEP -> "D"
        SleepStage.REM -> "R"
    }

    private fun parseStageCode(code: String): SleepStage? = when (code.uppercase(Locale.US)) {
        "A", "AWAKE" -> SleepStage.AWAKE
        "L", "LIGHT" -> SleepStage.LIGHT
        "D", "DEEP" -> SleepStage.DEEP
        "R", "REM" -> SleepStage.REM
        else -> null
    }

    private fun roundOneDecimal(v: Double?): Double? =
        v?.let { String.format(Locale.US, "%.1f", it).toDoubleOrNull() }

    fun encode(
        sleepStartEpochMs: Long,
        segments: List<SleepStageSegment>,
        altSegments: List<SleepStageSegment> = emptyList(),
        meta: SleepInspectorMeta? = null
    ): String {
        fun toDtos(list: List<SleepStageSegment>) = list.mapNotNull { seg ->
            val a = ((seg.startEpochMs - sleepStartEpochMs) / 60_000L).toInt().coerceAtLeast(0)
            val b = ((seg.endEpochMs - sleepStartEpochMs) / 60_000L).toInt().coerceAtLeast(a)
            if (b <= a) null else CompactSegmentDto(t = stageCode(seg.stage), a = a, b = b)
        }

        val compactMeta = meta?.copy(
            hrInt = roundOneDecimal(meta.hrInt),
            rrInt = roundOneDecimal(meta.rrInt),
            spInt = roundOneDecimal(meta.spInt)
        )
        return json.encodeToString(
            CompactSleepPayloadDto(
                v = 1,
                s = toDtos(segments),
                alt = if (altSegments.isNotEmpty()) toDtos(altSegments) else emptyList(),
                m = compactMeta
            )
        )
    }

    fun decode(rawJson: String?, sleepStartEpochMs: Long): DecodedSleepPayload? {
        if (rawJson.isNullOrBlank()) return null
        return runCatching {
            val dto = json.decodeFromString<CompactSleepPayloadDto>(rawJson)
            fun fromDtos(list: List<CompactSegmentDto>) = list.mapNotNull { seg ->
                val stage = parseStageCode(seg.t) ?: return@mapNotNull null
                if (seg.b <= seg.a) return@mapNotNull null
                SleepStageSegment(
                    stage = stage,
                    startEpochMs = sleepStartEpochMs + seg.a * 60_000L,
                    endEpochMs = sleepStartEpochMs + seg.b * 60_000L
                )
            }
            DecodedSleepPayload(
                segments = fromDtos(dto.s),
                altSegments = fromDtos(dto.alt),
                meta = dto.m
            )
        }.getOrNull()
    }
}
