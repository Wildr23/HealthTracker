package com.gymtracker.app.data.ai

import android.util.Log
import com.gymtracker.app.data.prefs.AiCoachMood
import com.gymtracker.app.data.prefs.UserPreferences
import com.gymtracker.app.data.prefs.UserPreferencesRepository
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.ConnectException
import java.net.UnknownHostException
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.SSLException
import kotlin.math.abs

enum class AiTaskRole {
    FAST_TEXT,
    VISION_OCR,
    WEB_SEARCH,
    DEEP_ANALYSIS
}

data class AiRoutedResult(
    val text: String,
    val modelUsed: String,
    val role: AiTaskRole,
    val sources: List<GroundingSource> = emptyList()
)

@Singleton
class AiModelRouter @Inject constructor(
    private val client: GeminiApiClient,
    private val prefsRepo: UserPreferencesRepository
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val modelCooldownUntilMs = ConcurrentHashMap<String, Long>()
    private val lazyDiscoveryAttempted = AtomicBoolean(false)

    private suspend fun getOrDiscoverModels(apiKey: String, prefs: UserPreferences): List<String> {
        val existing = parseDiscovered(prefs.aiDiscoveredModelsJson)
        if (existing.isNotEmpty()) return existing
        if (lazyDiscoveryAttempted.compareAndSet(false, true)) {
            val discovered = runCatching { client.listAvailableModels(apiKey) }.getOrNull()
            if (!discovered.isNullOrEmpty()) {
                prefsRepo.setAiDiscoveredModelsJson(json.encodeToString(discovered))
                return discovered
            }
        }
        return emptyList()
    }

    suspend fun syncAvailableModels(apiKeyOverride: String? = null): Result<Map<AiTaskRole, List<String>>> = runCatching {
        val prefs = prefsRepo.getOnce()
        val key = apiKeyOverride?.trim()?.takeIf { it.isNotBlank() }
            ?: prefs.geminiApiKey?.takeIf { it.isNotBlank() }
            ?: error("Gemini API key is not configured")
        val models = client.listAvailableModels(key)
        prefsRepo.setAiDiscoveredModelsJson(json.encodeToString(models))
        AiTaskRole.entries.associateWith { role ->
            resolveChainForRole(
                role = role,
                discoveredModels = models,
                estimatedTokens = 1000,
                preferredModel = prefs.geminiModel
            )
        }
    }

    suspend fun resolvedModelsSnapshot(): Map<AiTaskRole, List<String>> {
        val prefs = prefsRepo.getOnce()
        val discovered = parseDiscovered(prefs.aiDiscoveredModelsJson)
        return AiTaskRole.entries.associateWith { role ->
            resolveChainForRole(
                role = role,
                discoveredModels = discovered,
                estimatedTokens = 1000,
                preferredModel = prefs.geminiModel
            )
        }
    }

    suspend fun generateText(
        role: AiTaskRole,
        systemPrompt: String,
        userPrompt: String,
        jsonMode: Boolean = false,
        relaxedSafety: Boolean = false,
        temperature: Double = 0.4,
        maxOutputTokens: Int = 2048,
        minimalThinking: Boolean = false
    ): Result<AiRoutedResult> = runCatching {
        val prefs = prefsRepo.getOnce()
        val apiKey = prefs.geminiApiKey?.takeIf { it.isNotBlank() }
            ?: error("Gemini API key is not configured")
        val discovered = getOrDiscoverModels(apiKey, prefs)
        val estimatedTokens = ((systemPrompt.length + userPrompt.length) / 3.5).toInt()
        val chain = resolveChainForRole(
            role = role,
            discoveredModels = discovered,
            estimatedTokens = estimatedTokens,
            preferredModel = prefs.geminiModel,
            jsonMode = jsonMode
        )
        val useSearch = role == AiTaskRole.WEB_SEARCH
        val mime = if (jsonMode && !useSearch) "application/json" else null
        val readTimeoutMs = when (role) {
            AiTaskRole.FAST_TEXT -> GeminiApiClient.READ_TIMEOUT_FAST_MS
            AiTaskRole.DEEP_ANALYSIS -> GeminiApiClient.READ_TIMEOUT_DEEP_MS
            AiTaskRole.VISION_OCR, AiTaskRole.WEB_SEARCH -> GeminiApiClient.READ_TIMEOUT_VISION_MS
        }

        executeChainWithFallback(
            role = role,
            chain = chain,
            cooldownUntilMs = modelCooldownUntilMs
        ) { modelId ->
            val res = client.generateContent(
                apiKey = apiKey,
                model = modelId,
                systemPrompt = systemPrompt,
                userPrompt = userPrompt,
                responseMimeType = mime,
                useGoogleSearch = useSearch,
                relaxedSafetySettings = relaxedSafety,
                temperature = temperature,
                maxOutputTokens = maxOutputTokens,
                minimalThinking = minimalThinking,
                readTimeoutMs = readTimeoutMs
            )
            prefsRepo.incrementAiUsage(modelId, LocalDate.now().toString())
            AiRoutedResult(
                text = res.text,
                modelUsed = modelId,
                role = role,
                sources = res.sources
            )
        }
    }

    suspend fun generateVision(
        role: AiTaskRole = AiTaskRole.VISION_OCR,
        imageParts: List<Pair<String, ByteArray>>,
        instruction: String,
        jsonMode: Boolean = false
    ): Result<AiRoutedResult> = runCatching {
        val prefs = prefsRepo.getOnce()
        val apiKey = prefs.geminiApiKey?.takeIf { it.isNotBlank() }
            ?: error("Gemini API key is not configured")
        val discovered = getOrDiscoverModels(apiKey, prefs)
        val chain = resolveChainForRole(
            role = role,
            discoveredModels = discovered,
            estimatedTokens = 2000,
            preferredModel = prefs.geminiModel,
            jsonMode = jsonMode
        )
        val mime = if (jsonMode) "application/json" else null

        executeChainWithFallback(
            role = role,
            chain = chain,
            cooldownUntilMs = modelCooldownUntilMs
        ) { modelId ->
            val text = client.extractDocumentTextWithVision(
                apiKey = apiKey,
                model = modelId,
                imageParts = imageParts,
                instruction = instruction,
                responseMimeType = mime,
                readTimeoutMs = GeminiApiClient.READ_TIMEOUT_VISION_MS
            )
            prefsRepo.incrementAiUsage(modelId, LocalDate.now().toString())
            AiRoutedResult(
                text = text,
                modelUsed = modelId,
                role = role
            )
        }
    }

    private fun parseDiscovered(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
    }

    companion object {
        private const val TAG = "AiModelRouter"
        const val GEMMA_SAFE_TOKEN_CEILING = 12_000
        const val GUARANTEED_FALLBACK_MODEL = "gemini-3.5-flash-lite"
        const val MAX_CHAIN_LENGTH = 3
        const val MODEL_COOLDOWN_MS = 15L * 60L * 1000L

        internal fun isFastFailIoException(e: Throwable): Boolean {
            var cur: Throwable? = e
            while (cur != null) {
                if (cur is UnknownHostException || cur is ConnectException || cur is SSLException) {
                    return true
                }
                cur = cur.cause
            }
            return false
        }

        internal suspend fun <T> executeChainWithFallback(
            role: AiTaskRole,
            chain: List<String>,
            cooldownUntilMs: MutableMap<String, Long> = ConcurrentHashMap(),
            nowMs: () -> Long = System::currentTimeMillis,
            attempt: suspend (modelId: String) -> T
        ): T {
            val now = nowMs()
            val activeChain = chain.filter { modelId ->
                val until = cooldownUntilMs[modelId]
                until == null || until <= now
            }.ifEmpty {
                // If every model in the chain is on cooldown, try only the last fallback once
                listOfNotNull(chain.lastOrNull())
            }

            var lastErr: Throwable? = null
            val failures = mutableListOf<String>()
            for (modelId in activeChain) {
                try {
                    return attempt(modelId)
                } catch (e: GeminiHttpException) {
                    lastErr = e
                    val detail = "$modelId -> HTTP ${e.httpCode}: ${e.message}"
                    failures += detail
                    if (e.httpCode == 404 || e.httpCode == 429) {
                        cooldownUntilMs[modelId] = nowMs() + MODEL_COOLDOWN_MS
                    }
                    Log.w(
                        TAG,
                        "[$role] Model '$modelId' failed (HTTP ${e.httpCode}, fallbackEligible=${e.isFallbackEligible}): ${e.message}"
                    )
                    if (e.isFallbackEligible) {
                        continue
                    } else {
                        if (failures.size == 1) throw e
                        throw IOException(
                            "Gemini [$role] aborted on non-fallback HTTP ${e.httpCode} after ${failures.size} attempts: ${failures.joinToString(" | ")}",
                            e
                        )
                    }
                } catch (e: IOException) {
                    lastErr = e
                    val msg = e.message ?: "I/O error"
                    val detail = "$modelId -> ${e.javaClass.simpleName}: $msg"
                    failures += detail
                    Log.w(
                        TAG,
                        "[$role] Model '$modelId' failed (${e.javaClass.simpleName}): $msg"
                    )
                    if (isFastFailIoException(e)) {
                        throw e
                    }
                    continue
                }
            }
            val summary = if (failures.isNotEmpty()) {
                "All ${failures.size} Gemini models failed for role $role: ${failures.joinToString(" | ")}"
            } else {
                "No Gemini models available for role $role"
            }
            throw IOException(summary, lastErr)
        }

        /**
         * Resolves the ordered fallback chain of wire model IDs for [role] (capped to [MAX_CHAIN_LENGTH]).
         * Matches discovered `/v1beta/models` IDs against active Gemini 3.x/4.x priority families,
         * honors any non-deprecated custom [preferredModel], never routes Gemma ahead of Flash-Lite
         * when [jsonMode] is true, and guarantees [GUARANTEED_FALLBACK_MODEL] (or its discovered variant).
         */
        fun resolveChainForRole(
            role: AiTaskRole,
            discoveredModels: List<String>,
            estimatedTokens: Int = 1000,
            preferredModel: String? = null,
            jsonMode: Boolean = false
        ): List<String> {
            val lowerDiscovered = discoveredModels
                .filterNot { UserPreferences.isDeprecatedGeminiModel(it) }
                .map { it to it.lowercase() }
            val result = linkedSetOf<String>()

            val customPreferred = preferredModel
                ?.trim()
                ?.takeIf {
                    it.isNotBlank() &&
                        !UserPreferences.isDeprecatedGeminiModel(it) &&
                        !it.equals(UserPreferences.DEFAULT_GEMINI_MODEL, ignoreCase = true)
                }
            if (customPreferred != null) {
                result += customPreferred
            }

            fun addMatching(vararg patterns: Regex) {
                for (rx in patterns) {
                    val hits = lowerDiscovered
                        .filter { (_, low) ->
                            rx.containsMatchIn(low) &&
                                !low.contains("tts") &&
                                !low.contains("embed") &&
                                !low.contains("live") &&
                                !low.contains("transcribe") &&
                                !low.contains("audio") &&
                                !low.contains("image")
                        }
                        .map { it.first }
                    result.addAll(hits)
                }
            }

            val sizeBeforeRole = result.size
            when (role) {
                AiTaskRole.FAST_TEXT -> {
                    val allowGemma = !jsonMode && estimatedTokens <= GEMMA_SAFE_TOKEN_CEILING
                    addMatching(
                        Regex("gemini-3\\.5-flash-lite"),
                        Regex("gemini-3\\.1-flash-lite"),
                        Regex("gemini-3-flash")
                    )
                    if (allowGemma) {
                        addMatching(
                            Regex("gemma-4-31b"),
                            Regex("gemma-4-26b")
                        )
                    }
                    if (result.size == sizeBeforeRole) {
                        result += "gemini-3.5-flash-lite"
                        result += "gemini-3.1-flash-lite"
                        result += "gemini-3-flash"
                        if (allowGemma) {
                            result += "gemma-4-31b-it"
                            result += "gemma-4-26b-it"
                        }
                    }
                }

                AiTaskRole.VISION_OCR -> {
                    addMatching(
                        Regex("gemini-3\\.5-flash-lite"),
                        Regex("gemini-3\\.1-flash-lite"),
                        Regex("gemini-3-flash")
                    )
                    if (result.size == sizeBeforeRole) {
                        result += "gemini-3.5-flash-lite"
                        result += "gemini-3.1-flash-lite"
                        result += "gemini-3-flash"
                    }
                }

                AiTaskRole.WEB_SEARCH -> {
                    addMatching(
                        Regex("gemini-3-flash"),
                        Regex("gemini-3\\.5-flash-lite"),
                        Regex("gemini-3\\.1-flash-lite")
                    )
                    if (result.size == sizeBeforeRole) {
                        result += "gemini-3-flash"
                        result += "gemini-3.5-flash-lite"
                        result += "gemini-3.1-flash-lite"
                    }
                }

                AiTaskRole.DEEP_ANALYSIS -> {
                    addMatching(
                        Regex("gemini-4-carbon"),
                        Regex("gemini-4-neon"),
                        Regex("gemini-4-hydrogen"),
                        Regex("gemini-3\\.8-flash"),
                        Regex("gemini-3\\.6-flash"),
                        Regex("gemini-3-flash"),
                        Regex("gemini-3\\.5-flash-lite"),
                        Regex("gemini-3\\.1-flash-lite")
                    )
                    if (result.size == sizeBeforeRole) {
                        result += "gemini-4-carbon"
                        result += "gemini-4-neon"
                        result += "gemini-4-hydrogen"
                        result += "gemini-3.8-flash"
                        result += "gemini-3.6-flash"
                        result += "gemini-3-flash"
                        result += "gemini-3.5-flash-lite"
                    }
                }
            }

            val guaranteedHit = result.firstOrNull { it.contains(GUARANTEED_FALLBACK_MODEL, ignoreCase = true) }
                ?: lowerDiscovered.firstOrNull { it.second.contains(GUARANTEED_FALLBACK_MODEL) }?.first
                ?: GUARANTEED_FALLBACK_MODEL

            val capped = result.take(MAX_CHAIN_LENGTH).toMutableList()
            if (capped.none { it.contains(GUARANTEED_FALLBACK_MODEL, ignoreCase = true) }) {
                if (capped.size >= MAX_CHAIN_LENGTH) {
                    capped[MAX_CHAIN_LENGTH - 1] = guaranteedHit
                } else {
                    capped += guaranteedHit
                }
            }
            return capped
        }

        fun resolveEffectiveMood(
            configured: AiCoachMood,
            allowProfanityInRandom: Boolean,
            seed: Long
        ): AiCoachMood {
            if (configured != AiCoachMood.RANDOM) return configured
            val pool = buildList {
                add(AiCoachMood.SUPPORTIVE)
                add(AiCoachMood.BRO_FRIEND)
                if (allowProfanityInRandom) add(AiCoachMood.BRATISHKA_HARDCORE)
                add(AiCoachMood.METICULOUS)
                add(AiCoachMood.DRILL_SERGEANT)
            }
            val idx = (abs(seed * 2654435761L) % pool.size).toInt()
            return pool[idx]
        }

        /**
         * Builds the training persona tone instruction.
         * NEVER attach this to medical EMR, lab OCR, or doctor brief prompts!
         */
        fun personaInstruction(mood: AiCoachMood, isUk: Boolean): String {
            val safetyGuard = "CRITICAL RULE: Never alter target numbers, weights, reps, RIR, or medical/injury/medication safety restrictions. Only adapt the tone of voice."
            val style = when (mood) {
                AiCoachMood.SUPPORTIVE -> if (isUk) {
                    "Тон тренера: добрий, теплий, підтримуючий. Хвали за дисципліну й м'яко підбадьорюй."
                } else {
                    "Coach tone: warm, encouraging, supportive. Praise consistency and gently guide recovery."
                }
                AiCoachMood.BRO_FRIEND -> if (isUk) {
                    "Тон тренера: дружбан у залі на «ти», живий неформальний вайб, легкий дружній підкол без офіціозу."
                } else {
                    "Coach tone: gym buddy on friendly informal terms, upbeat locker-room banter without stiffness."
                }
                AiCoachMood.BRATISHKA_HARDCORE -> if (isUk) {
                    "Тон тренера: хардкорний зальний «братишка» на «ти», вулично-качалковий драйв із доречним міцним слівцем/матом для мотивації (без тупих принижень гідності — чисто як старий кореш біля штанги, який заряджає і береже тебе від травми)."
                } else {
                    "Coach tone: hardcore gym bro with raw, gritty motivational slang and occasional mild profanity like a loyal training partner spotting you at the rack (never demeaning, fiercely protective of your joints)."
                }
                AiCoachMood.METICULOUS -> if (isUk) {
                    "Тон тренера: скрупульозний спортивний фізіолог. Чіткі цифри, % від 1RM, RIR, навантаження ЦНС, нуль води."
                } else {
                    "Coach tone: meticulous sports scientist. Precise biomechanics, %1RM, RIR, CNS fatigue metrics, zero fluff."
                }
                AiCoachMood.DRILL_SERGEANT -> if (isUk) {
                    "Тон тренера: суворий сержант. Коротко, жорстко, дисципліна, жодних відмазок, без нецензурної лексики."
                } else {
                    "Coach tone: strict drill sergeant. Crisp, commanding, disciplined, zero excuses, no profanity."
                }
                AiCoachMood.RANDOM -> ""
            }
            return "$style $safetyGuard".trim()
        }

        fun extractJsonObject(raw: String): String {
            val trimmed = raw.trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
            val start = trimmed.indexOf('{')
            val end = trimmed.lastIndexOf('}')
            return if (start >= 0 && end > start) trimmed.substring(start, end + 1) else trimmed
        }
    }
}
