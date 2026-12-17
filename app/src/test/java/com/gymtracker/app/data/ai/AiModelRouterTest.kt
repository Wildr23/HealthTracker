package com.gymtracker.app.data.ai

import com.gymtracker.app.data.prefs.AiCoachMood
import com.gymtracker.app.data.prefs.UserPreferences
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

class AiModelRouterTest {

    private val discoveredSample = listOf(
        "gemma-4-31b-it",
        "gemma-4-26b-it",
        "gemini-3.5-flash-lite-preview",
        "gemini-3.1-flash-lite",
        "gemini-2.5-flash",
        "gemini-2.5-flash-lite",
        "gemini-4-hydrogen-preview",
        "gemini-3.8-flash",
        "gemini-3.6-flash",
        "gemini-3-flash",
        "gemini-3.5-transcribe-live",
        "gemini-3.8-flash-tts"
    )

    @Test
    fun `routes each role to active 3x and 4x chains, skips Gemma above 12k tokens, and excludes deprecated 2_5 models`() {
        val fastShort = AiModelRouter.resolveChainForRole(AiTaskRole.FAST_TEXT, discoveredSample, estimatedTokens = 1500)
        assertEquals("gemini-3.5-flash-lite-preview", fastShort.first())
        assertEquals("gemini-3.1-flash-lite", fastShort[1])
        assertTrue(fastShort.indexOf("gemini-3.5-flash-lite-preview") < fastShort.indexOf("gemini-3-flash"))
        assertFalse(fastShort.any { it.contains("tts") || it.contains("live") || it.contains("2.5") })

        val fastLarge = AiModelRouter.resolveChainForRole(AiTaskRole.FAST_TEXT, discoveredSample, estimatedTokens = 15_000)
        assertEquals("gemini-3.5-flash-lite-preview", fastLarge.first())
        assertFalse(fastLarge.any { it.contains("gemma") || it.contains("2.5") })

        val ocr = AiModelRouter.resolveChainForRole(AiTaskRole.VISION_OCR, discoveredSample)
        assertEquals("gemini-3.5-flash-lite-preview", ocr.first())
        assertEquals("gemini-3.1-flash-lite", ocr[1])
        assertFalse(ocr.any { it.contains("2.5") })

        val search = AiModelRouter.resolveChainForRole(AiTaskRole.WEB_SEARCH, discoveredSample)
        assertEquals(listOf("gemini-3-flash", "gemini-3.5-flash-lite-preview", "gemini-3.1-flash-lite"), search)
        assertFalse(search.any { it.contains("2.5") })

        val deep = AiModelRouter.resolveChainForRole(AiTaskRole.DEEP_ANALYSIS, discoveredSample)
        assertEquals("gemini-4-hydrogen-preview", deep.first())
        assertEquals("gemini-3.8-flash", deep[1])
        assertTrue("gemini-3.5-flash-lite-preview" in deep)
        assertFalse(deep.any { it.contains("2.5") })
    }

    @Test
    fun `default fallback chains include gemini-3_5-flash-lite and never rely on deprecated 2_0 or 2_5 IDs`() {
        for (role in AiTaskRole.entries) {
            val chain = AiModelRouter.resolveChainForRole(role, discoveredModels = emptyList())
            assertTrue("Expected gemini-3.5-flash-lite in $role chain: $chain", "gemini-3.5-flash-lite" in chain)
            assertFalse("Unexpected 2.0/2.5 model in $role chain: $chain", chain.any { it.contains("2.5") || it.contains("2.0") })
        }

        val staleOnly = listOf("gemini-2.5-flash", "gemini-2.5-flash-lite", "gemini-2.0-flash")
        val deepFromStale = AiModelRouter.resolveChainForRole(AiTaskRole.DEEP_ANALYSIS, discoveredModels = staleOnly)
        assertTrue("gemini-3.5-flash-lite" in deepFromStale)
        assertFalse(deepFromStale.any { it.contains("2.5") || it.contains("2.0") })
    }

    @Test
    fun `deprecated preferredModel migrates gracefully while active custom preferredModel is prioritized`() {
        assertEquals("gemini-3.5-flash-lite", UserPreferences.normalizeGeminiModel(null))
        assertEquals("gemini-3.5-flash-lite", UserPreferences.normalizeGeminiModel(""))
        assertEquals("gemini-3.5-flash-lite", UserPreferences.normalizeGeminiModel("gemini-2.5-flash-lite"))
        assertEquals("gemini-3.5-flash-lite", UserPreferences.normalizeGeminiModel("gemini-2.5-flash"))
        assertEquals("gemini-3.5-flash-lite", UserPreferences.normalizeGeminiModel("gemini-2.0-flash"))
        assertEquals("gemini-3.8-flash", UserPreferences.normalizeGeminiModel("gemini-3.8-flash"))

        val withDeprecatedPref = AiModelRouter.resolveChainForRole(
            role = AiTaskRole.DEEP_ANALYSIS,
            discoveredModels = emptyList(),
            preferredModel = "gemini-2.5-flash-lite"
        )
        assertFalse(withDeprecatedPref.any { it.contains("2.5") })
        assertTrue("gemini-3.5-flash-lite" in withDeprecatedPref)

        val withCustomPref = AiModelRouter.resolveChainForRole(
            role = AiTaskRole.DEEP_ANALYSIS,
            discoveredModels = emptyList(),
            preferredModel = "gemini-3.9-pro"
        )
        assertEquals("gemini-3.9-pro", withCustomPref.first())
        assertTrue("gemini-3.5-flash-lite" in withCustomPref)
    }

    @Test
    fun `executeChainWithFallback succeeds on gemini-3_5-flash-lite after earlier models fail`() = runTest {
        val chain = listOf("gemini-4-hydrogen", "gemini-3.8-flash", "gemini-3.5-flash-lite")
        val attempted = mutableListOf<String>()

        val result = AiModelRouter.executeChainWithFallback(AiTaskRole.DEEP_ANALYSIS, chain) { model ->
            attempted += model
            when (model) {
                "gemini-4-hydrogen" -> throw GeminiHttpException(404, "Model not found")
                "gemini-3.8-flash" -> throw GeminiHttpException(429, "Quota exceeded")
                "gemini-3.5-flash-lite" -> "OK from $model"
                else -> error("Unexpected model $model")
            }
        }

        assertEquals("OK from gemini-3.5-flash-lite", result)
        assertEquals(chain, attempted)
    }

    @Test
    fun `executeChainWithFallback aggregates every attempted model and error when all models fail`() = runTest {
        val chain = listOf("gemini-4-hydrogen", "gemini-3.8-flash", "gemini-3.5-flash-lite")

        try {
            AiModelRouter.executeChainWithFallback(AiTaskRole.DEEP_ANALYSIS, chain) { model ->
                when (model) {
                    "gemini-4-hydrogen" -> throw GeminiHttpException(404, "Model not found")
                    "gemini-3.8-flash" -> throw IOException("Socket timeout")
                    "gemini-3.5-flash-lite" -> throw GeminiHttpException(503, "Service unavailable")
                    else -> error("Unexpected model $model")
                }
            }
            fail("Expected IOException summarizing all failed model attempts")
        } catch (e: IOException) {
            val msg = e.message.orEmpty()
            assertTrue("Missing role in summary: $msg", msg.contains("DEEP_ANALYSIS"))
            assertTrue("Missing first model/error in summary: $msg", msg.contains("gemini-4-hydrogen -> HTTP 404: Model not found"))
            assertTrue("Missing second model/error in summary: $msg", msg.contains("gemini-3.8-flash -> IOException: Socket timeout"))
            assertTrue("Missing final model/error in summary: $msg", msg.contains("gemini-3.5-flash-lite -> HTTP 503: Service unavailable"))
        }
    }

    @Test
    fun `random mood is deterministic per seed and respects profanity opt-out`() {
        val m1 = AiModelRouter.resolveEffectiveMood(AiCoachMood.RANDOM, allowProfanityInRandom = true, seed = 42L)
        val m2 = AiModelRouter.resolveEffectiveMood(AiCoachMood.RANDOM, allowProfanityInRandom = true, seed = 42L)
        assertEquals(m1, m2)

        for (seed in 1L..50L) {
            val rolled = AiModelRouter.resolveEffectiveMood(AiCoachMood.RANDOM, allowProfanityInRandom = false, seed = seed)
            assertFalse(rolled == AiCoachMood.BRATISHKA_HARDCORE)
            assertFalse(rolled == AiCoachMood.RANDOM)
        }
    }

    @Test
    fun `jsonMode never routes gemma ahead of flash-lite, caps chain to 3, and excludes gemini-4-argon`() {
        val withArgonAndCarbon = listOf(
            "gemma-4-31b-it",
            "gemini-4-argon",
            "gemini-4-carbon",
            "gemini-4-neon",
            "gemini-4-hydrogen",
            "gemini-3.8-flash",
            "gemini-3.5-flash-lite",
            "gemini-3.1-flash-lite"
        )
        val fastJson = AiModelRouter.resolveChainForRole(
            role = AiTaskRole.FAST_TEXT,
            discoveredModels = withArgonAndCarbon,
            estimatedTokens = 500,
            jsonMode = true
        )
        assertTrue(fastJson.size <= AiModelRouter.MAX_CHAIN_LENGTH)
        assertEquals("gemini-3.5-flash-lite", fastJson.first())
        assertFalse(fastJson.any { it.contains("gemma") })

        val deep = AiModelRouter.resolveChainForRole(
            role = AiTaskRole.DEEP_ANALYSIS,
            discoveredModels = withArgonAndCarbon
        )
        assertTrue(deep.size <= AiModelRouter.MAX_CHAIN_LENGTH)
        assertEquals("gemini-4-carbon", deep.first())
        assertEquals("gemini-4-neon", deep[1])
        assertTrue("gemini-3.5-flash-lite" in deep)
        assertFalse(deep.any { it.contains("argon") })
        assertTrue(UserPreferences.isDeprecatedGeminiModel("gemini-4-argon"))
    }

    @Test
    fun `executeChainWithFallback fast-fails on offline, TLS, and auth errors, and falls back on model-parameter 400`() = runTest {
        val chain = listOf("gemini-4-carbon", "gemini-3.8-flash", "gemini-3.5-flash-lite")

        val fastFailErrors: List<Throwable> = listOf(
            UnknownHostException("offline"),
            ConnectException("refused"),
            SSLException("bad cert"),
            GeminiHttpException(400, "API_KEY_INVALID"),
            GeminiHttpException(400, "API key not valid. Please pass a valid API key."),
            GeminiHttpException(401, "Unauthorized"),
            GeminiHttpException(403, "Forbidden")
        )
        for (err in fastFailErrors) {
            val attempted = mutableListOf<String>()
            try {
                AiModelRouter.executeChainWithFallback(AiTaskRole.FAST_TEXT, chain) { model ->
                    attempted += model
                    throw err
                }
                fail("Expected fast-fail for ${err.javaClass.simpleName}")
            } catch (_: Throwable) {
                assertEquals("Should not retry other models on ${err.javaClass.simpleName}", 1, attempted.size)
            }
        }

        // Model-specific 400 INVALID_ARGUMENT falls back to the next model in the chain
        val fallbackAttempted = mutableListOf<String>()
        val fallbackResult = AiModelRouter.executeChainWithFallback(AiTaskRole.FAST_TEXT, chain) { model ->
            fallbackAttempted += model
            if (model == "gemini-4-carbon") {
                throw GeminiHttpException(400, "Request contains an invalid argument.", model)
            }
            "OK:$model"
        }
        assertEquals("OK:gemini-3.8-flash", fallbackResult)
        assertEquals(listOf("gemini-4-carbon", "gemini-3.8-flash"), fallbackAttempted)
    }

    @Test
    fun `gemma request body folds systemInstruction into user prompt and strips unsupported fields`() {
        val body = GeminiApiClient.buildGenerateContentRequestBody(
            model = "gemma-4-31b-it",
            systemPrompt = "System rules",
            userPrompt = "User question",
            responseMimeType = "application/json",
            useGoogleSearch = true,
            relaxedSafetySettings = true,
            includeThinkingConfig = true
        )
        assertFalse("Gemma body must not contain systemInstruction", body.contains("systemInstruction"))
        assertFalse("Gemma body must not contain responseMimeType", body.contains("responseMimeType"))
        assertFalse("Gemma body must not contain responseSchema", body.contains("responseSchema"))
        assertFalse("Gemma body must not contain thinkingConfig", body.contains("thinkingConfig"))
        assertFalse("Gemma body must not contain google_search", body.contains("google_search"))
        assertFalse("Gemma body must not contain safetySettings", body.contains("safetySettings"))
        assertTrue("Gemma body must fold systemPrompt into user text", body.contains("System rules\\n\\nUser question"))
    }

    @Test
    fun `executeWithThinkingFallback retries same Gemini model without thinkingConfig on HTTP 400`() = runTest {
        val calls = mutableListOf<Boolean>()
        val res = GeminiApiClient.executeWithThinkingFallback(
            model = "gemini-3.5-flash-lite",
            minimalThinking = true
        ) { includeThinking ->
            calls += includeThinking
            if (includeThinking) {
                throw GeminiHttpException(400, "Request contains an invalid argument.", "gemini-3.5-flash-lite")
            }
            "OK_NO_THINKING"
        }
        assertEquals("OK_NO_THINKING", res)
        assertEquals(listOf(true, false), calls)

        // API key error 400 must not retry
        val authCalls = mutableListOf<Boolean>()
        try {
            GeminiApiClient.executeWithThinkingFallback(
                model = "gemini-3.5-flash-lite",
                minimalThinking = true
            ) { includeThinking ->
                authCalls += includeThinking
                throw GeminiHttpException(400, "API_KEY_INVALID", "gemini-3.5-flash-lite")
            }
            fail("Expected auth exception")
        } catch (_: GeminiHttpException) {
            assertEquals(listOf(true), authCalls)
        }

        // Gemma never includes thinkingConfig
        val gemmaCalls = mutableListOf<Boolean>()
        GeminiApiClient.executeWithThinkingFallback(
            model = "gemma-4-31b-it",
            minimalThinking = true
        ) { includeThinking ->
            gemmaCalls += includeThinking
            "OK_GEMMA"
        }
        assertEquals(listOf(false), gemmaCalls)
    }

    @Test
    fun `executeChainWithFallback puts 404 and 429 models on 15-minute cooldown circuit breaker`() = runTest {
        val chain = listOf("gemini-4-carbon", "gemini-3.8-flash", "gemini-3.5-flash-lite")
        val cooldownMap = mutableMapOf<String, Long>()
        var fakeNowMs = 1_000_000L

        val firstAttempted = mutableListOf<String>()
        val res1 = AiModelRouter.executeChainWithFallback(
            role = AiTaskRole.DEEP_ANALYSIS,
            chain = chain,
            cooldownUntilMs = cooldownMap,
            nowMs = { fakeNowMs }
        ) { model ->
            firstAttempted += model
            when (model) {
                "gemini-4-carbon" -> throw GeminiHttpException(404, "Not found")
                "gemini-3.8-flash" -> throw GeminiHttpException(429, "Quota exceeded")
                else -> "OK:$model"
            }
        }
        assertEquals("OK:gemini-3.5-flash-lite", res1)
        assertEquals(chain, firstAttempted)

        // 5 minutes later: both failed models are skipped immediately
        fakeNowMs += 5L * 60L * 1000L
        val secondAttempted = mutableListOf<String>()
        val res2 = AiModelRouter.executeChainWithFallback(
            role = AiTaskRole.DEEP_ANALYSIS,
            chain = chain,
            cooldownUntilMs = cooldownMap,
            nowMs = { fakeNowMs }
        ) { model ->
            secondAttempted += model
            "OK:$model"
        }
        assertEquals("OK:gemini-3.5-flash-lite", res2)
        assertEquals(listOf("gemini-3.5-flash-lite"), secondAttempted)

        // 16 minutes after initial failure: cooldown expired, primary model tried again
        fakeNowMs += 11L * 60L * 1000L
        val thirdAttempted = mutableListOf<String>()
        val res3 = AiModelRouter.executeChainWithFallback(
            role = AiTaskRole.DEEP_ANALYSIS,
            chain = chain,
            cooldownUntilMs = cooldownMap,
            nowMs = { fakeNowMs }
        ) { model ->
            thirdAttempted += model
            "OK:$model"
        }
        assertEquals("OK:gemini-4-carbon", res3)
        assertEquals(listOf("gemini-4-carbon"), thirdAttempted)
    }

    @Test
    fun `extractJsonObject strips markdown fences cleanly`() {
        val raw = "```json\n{\"verdict\": \"Solid\", \"nextSessionBullets\": [\"+2.5 kg\"]}\n```"
        val clean = AiModelRouter.extractJsonObject(raw)
        assertTrue(clean.startsWith("{") && clean.endsWith("}"))
    }
}
