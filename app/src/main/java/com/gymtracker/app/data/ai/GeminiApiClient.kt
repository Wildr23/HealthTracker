package com.gymtracker.app.data.ai

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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

    suspend fun generateText(
        apiKey: String,
        model: String,
        systemPrompt: String,
        userPrompt: String
    ): String = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("systemInstruction", buildJsonObject {
                put("parts", buildJsonArray {
                    add(buildJsonObject { put("text", JsonPrimitive(systemPrompt)) })
                })
            })
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("role", JsonPrimitive("user"))
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", JsonPrimitive(userPrompt)) })
                    })
                })
            })
            put("generationConfig", buildJsonObject {
                put("temperature", JsonPrimitive(0.4))
                put("maxOutputTokens", JsonPrimitive(2048))
            })
        }.toString()

        executeGenerateContent(apiKey, model, body)
    }

    suspend fun extractDocumentTextWithVision(
        apiKey: String,
        model: String,
        imageParts: List<Pair<String, ByteArray>>,
        instruction: String
    ): String = withContext(Dispatchers.IO) {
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
            })
        }.toString()

        executeGenerateContent(apiKey, model, body)
    }

    private fun executeGenerateContent(
        apiKey: String,
        model: String,
        requestBody: String
    ): String {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) throw IllegalArgumentException("Gemini API key is empty")
        val cleanModel = model.trim().ifBlank { "gemini-2.5-flash" }
            .replace(Regex("[^A-Za-z0-9._-]"), "")
        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:generateContent"

        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 45_000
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
                val errMsg = runCatching {
                    json.parseToJsonElement(raw).jsonObject["error"]
                        ?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
                }.getOrNull() ?: "Gemini API HTTP $code"
                throw IOException(errMsg)
            }
            extractTextFromResponse(raw)
        } finally {
            conn.disconnect()
        }
    }

    private fun extractTextFromResponse(rawJson: String): String {
        val root = json.parseToJsonElement(rawJson) as? JsonObject
            ?: throw IOException("Invalid Gemini response")
        val candidates = root["candidates"] as? JsonArray ?: throw IOException("No Gemini candidates returned")
        val first = candidates.firstOrNull()?.jsonObject ?: throw IOException("Empty Gemini response")
        val parts = first["content"]?.jsonObject?.get("parts")?.jsonArray
            ?: throw IOException("Missing Gemini content parts")
        val text = parts.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }.joinToString("\n").trim()
        if (text.isBlank()) throw IOException("Empty text returned by Gemini")
        return text
    }
}
