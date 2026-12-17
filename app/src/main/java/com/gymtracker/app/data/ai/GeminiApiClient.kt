package com.gymtracker.app.data.ai

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import javax.inject.Inject
import javax.inject.Singleton

class GeminiHttpException(
    val httpCode: Int,
    override val message: String,
    val modelId: String? = null
) : IOException(message) {
    val isAuthOrKeyError: Boolean
        get() = httpCode == 401 ||
            httpCode == 403 ||
            (httpCode == 400 && (
                message.contains("API_KEY_INVALID", ignoreCase = true) ||
                    message.contains("API key not valid", ignoreCase = true) ||
                    message.contains("API key expired", ignoreCase = true) ||
                    message.contains("invalid api key", ignoreCase = true)
                ))

    val isFallbackEligible: Boolean
        get() = httpCode == 429 ||
            httpCode == 404 ||
            httpCode == 503 ||
            httpCode == 500 ||
            (httpCode == 400 && !isAuthOrKeyError)
}

@Serializable
data class GroundingSource(
    val title: String,
    val url: String
)

data class GeminiGenerationResult(
    val text: String,
    val sources: List<GroundingSource> = emptyList()
)

/**
 * Lightweight HTTPS client for the Gemini Developer API (BYOK).
 * Strictly transmits over HTTPS with `x-goog-api-key` header and never logs the API key.
 */
@Singleton
class GeminiApiClient @Inject constructor() {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    suspend fun listAvailableModels(apiKey: String): List<String> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) throw IllegalArgumentException("Gemini API key is empty")
        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models?pageSize=200"
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = 15_000
            setRequestProperty("x-goog-api-key", cleanKey)
        }
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val raw = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                throw GeminiHttpException(code, parseErrorMessage(raw, code))
            }
            val root = json.parseToJsonElement(raw) as? JsonObject ?: return@withContext emptyList()
            val models = root["models"] as? JsonArray ?: return@withContext emptyList()
            models.mapNotNull { el ->
                val obj = el.jsonObject
                val methods = obj["supportedGenerationMethods"]?.jsonArray
                    ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                    .orEmpty()
                if ("generateContent" !in methods) return@mapNotNull null
                obj["name"]?.jsonPrimitive?.contentOrNull?.removePrefix("models/")?.takeIf { it.isNotBlank() }
            }.distinct()
        } finally {
            conn.disconnect()
        }
    }

    suspend fun generateText(
        apiKey: String,
        model: String,
        systemPrompt: String,
        userPrompt: String
    ): String = generateContent(
        apiKey = apiKey,
        model = model,
        systemPrompt = systemPrompt,
        userPrompt = userPrompt
    ).text

    suspend fun generateContent(
        apiKey: String,
        model: String,
        systemPrompt: String,
        userPrompt: String,
        responseMimeType: String? = null,
        responseSchema: JsonObject? = null,
        useGoogleSearch: Boolean = false,
        relaxedSafetySettings: Boolean = false,
        temperature: Double = 0.4,
        maxOutputTokens: Int = 2048,
        minimalThinking: Boolean = false,
        readTimeoutMs: Int = READ_TIMEOUT_FAST_MS
    ): GeminiGenerationResult = withContext(Dispatchers.IO) {
        executeWithThinkingFallback(model = model, minimalThinking = minimalThinking) { includeThinking ->
            val body = buildGenerateContentRequestBody(
                model = model,
                systemPrompt = systemPrompt,
                userPrompt = userPrompt,
                responseMimeType = responseMimeType,
                responseSchema = responseSchema,
                useGoogleSearch = useGoogleSearch,
                relaxedSafetySettings = relaxedSafetySettings,
                temperature = temperature,
                maxOutputTokens = maxOutputTokens,
                includeThinkingConfig = includeThinking
            )
            executeGenerateContent(apiKey, model, body, readTimeoutMs)
        }
    }

    suspend fun extractDocumentTextWithVision(
        apiKey: String,
        model: String,
        imageParts: List<Pair<String, ByteArray>>,
        instruction: String,
        responseMimeType: String? = null,
        readTimeoutMs: Int = READ_TIMEOUT_VISION_MS
    ): String = withContext(Dispatchers.IO) {
        val isGemma = isGemmaModel(model)
        val parts = buildJsonArray {
            add(buildJsonObject { put("text", JsonPrimitive(instruction)) })
            imageParts.forEach { (mimeType, bytes) ->
                val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                add(buildJsonObject {
                    put("inlineData", buildJsonObject {
                        put("mimeType", JsonPrimitive(mimeType))
                        put("data", JsonPrimitive(b64))
                    })
                })
            }
        }

        val body = buildJsonObject {
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("role", JsonPrimitive("user"))
                    put("parts", parts)
                })
            })
            put("generationConfig", buildJsonObject {
                put("temperature", JsonPrimitive(0.1))
                put("maxOutputTokens", JsonPrimitive(3072))
                if (!responseMimeType.isNullOrBlank() && !isGemma) {
                    put("responseMimeType", JsonPrimitive(responseMimeType))
                }
            })
        }.toString()

        executeGenerateContent(apiKey, model, body, readTimeoutMs).text
    }

    private fun executeGenerateContent(
        apiKey: String,
        model: String,
        requestBody: String,
        readTimeoutMs: Int = READ_TIMEOUT_FAST_MS
    ): GeminiGenerationResult {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) throw IllegalArgumentException("Gemini API key is empty")
        val cleanModel = model.trim().ifBlank { "gemini-3.5-flash-lite" }
            .replace(Regex("[^A-Za-z0-9._-]"), "")
        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:generateContent"

        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = readTimeoutMs
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("x-goog-api-key", cleanKey)
        }

        return try {
            conn.outputStream.use { os ->
                os.write(requestBody.toByteArray(StandardCharsets.UTF_8))
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val raw = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                throw GeminiHttpException(code, parseErrorMessage(raw, code), cleanModel)
            }
            extractResultFromResponse(raw)
        } finally {
            conn.disconnect()
        }
    }

    private fun parseErrorMessage(raw: String, code: Int): String {
        return runCatching {
            json.parseToJsonElement(raw).jsonObject["error"]
                ?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
        }.getOrNull() ?: "Gemini API HTTP $code"
    }

    private fun extractResultFromResponse(rawJson: String): GeminiGenerationResult {
        val root = json.parseToJsonElement(rawJson) as? JsonObject
            ?: throw IOException("Invalid Gemini response")
        val candidates = root["candidates"] as? JsonArray ?: throw IOException("No Gemini candidates returned")
        val first = candidates.firstOrNull()?.jsonObject ?: throw IOException("Empty Gemini response")
        val parts = first["content"]?.jsonObject?.get("parts")?.jsonArray
            ?: throw IOException("Missing Gemini content parts")
        val text = parts.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }.joinToString("\n").trim()
        if (text.isBlank()) throw IOException("Empty text returned by Gemini")

        val sources = runCatching {
            val chunks = first["groundingMetadata"]?.jsonObject?.get("groundingChunks")?.jsonArray
            chunks?.mapNotNull { chunk ->
                val web = chunk.jsonObject["web"]?.jsonObject ?: return@mapNotNull null
                val url = web["uri"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val title = web["title"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: url
                GroundingSource(title = title, url = url)
            }?.distinctBy { it.url }.orEmpty()
        }.getOrDefault(emptyList())

        return GeminiGenerationResult(text = text, sources = sources)
    }

    companion object {
        const val CONNECT_TIMEOUT_MS = 10_000
        const val READ_TIMEOUT_FAST_MS = 25_000
        const val READ_TIMEOUT_VISION_MS = 30_000
        const val READ_TIMEOUT_DEEP_MS = 40_000

        internal fun isGemmaModel(model: String): Boolean =
            model.lowercase().contains("gemma")

        internal fun supportsThinkingConfig(model: String): Boolean {
            if (model.isBlank() || isGemmaModel(model)) return false
            val low = model.lowercase()
            return low.contains("gemini") &&
                !low.contains("tts") &&
                !low.contains("embed") &&
                !low.contains("live") &&
                !low.contains("image") &&
                !low.contains("audio")
        }

        internal fun buildGenerateContentRequestBody(
            model: String,
            systemPrompt: String,
            userPrompt: String,
            responseMimeType: String? = null,
            responseSchema: JsonObject? = null,
            useGoogleSearch: Boolean = false,
            relaxedSafetySettings: Boolean = false,
            temperature: Double = 0.4,
            maxOutputTokens: Int = 2048,
            includeThinkingConfig: Boolean = false
        ): String {
            val isGemma = isGemmaModel(model)
            return buildJsonObject {
                if (!isGemma && systemPrompt.isNotBlank()) {
                    put("systemInstruction", buildJsonObject {
                        put("parts", buildJsonArray {
                            add(buildJsonObject { put("text", JsonPrimitive(systemPrompt)) })
                        })
                    })
                }
                val effectiveUserPrompt = if (isGemma && systemPrompt.isNotBlank()) {
                    "$systemPrompt\n\n$userPrompt"
                } else {
                    userPrompt
                }
                put("contents", buildJsonArray {
                    add(buildJsonObject {
                        put("role", JsonPrimitive("user"))
                        put("parts", buildJsonArray {
                            add(buildJsonObject { put("text", JsonPrimitive(effectiveUserPrompt)) })
                        })
                    })
                })
                if (useGoogleSearch && !isGemma) {
                    put("tools", buildJsonArray {
                        add(buildJsonObject {
                            put("google_search", buildJsonObject {})
                        })
                    })
                }
                if (relaxedSafetySettings && !isGemma) {
                    put("safetySettings", buildRelaxedSafetySettings())
                }
                put("generationConfig", buildJsonObject {
                    put("temperature", JsonPrimitive(temperature))
                    put("maxOutputTokens", JsonPrimitive(maxOutputTokens))
                    if (!responseMimeType.isNullOrBlank() && !isGemma && !useGoogleSearch) {
                        put("responseMimeType", JsonPrimitive(responseMimeType))
                    }
                    if (responseSchema != null && !isGemma && !useGoogleSearch) {
                        put("responseSchema", responseSchema)
                    }
                    if (includeThinkingConfig && supportsThinkingConfig(model)) {
                        put("thinkingConfig", buildJsonObject {
                            put("thinkingBudget", JsonPrimitive(0))
                        })
                    }
                })
            }.toString()
        }

        internal suspend fun <T> executeWithThinkingFallback(
            model: String,
            minimalThinking: Boolean,
            execute: suspend (includeThinkingConfig: Boolean) -> T
        ): T {
            if (!minimalThinking || !supportsThinkingConfig(model)) {
                return execute(false)
            }
            return try {
                execute(true)
            } catch (e: GeminiHttpException) {
                if (e.httpCode == 400 && !e.isAuthOrKeyError) {
                    execute(false)
                } else {
                    throw e
                }
            }
        }

        private fun buildRelaxedSafetySettings(): JsonArray = buildJsonArray {
            listOf(
                "HARM_CATEGORY_HARASSMENT",
                "HARM_CATEGORY_HATE_SPEECH",
                "HARM_CATEGORY_SEXUALLY_EXPLICIT",
                "HARM_CATEGORY_DANGEROUS_CONTENT"
            ).forEach { cat ->
                add(buildJsonObject {
                    put("category", JsonPrimitive(cat))
                    put("threshold", JsonPrimitive("BLOCK_NONE"))
                })
            }
        }
    }
}
