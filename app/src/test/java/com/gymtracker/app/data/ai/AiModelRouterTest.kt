package com.gymtracker.app.data.ai

import com.gymtracker.app.data.prefs.AiCoachMood
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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
        "gemini-3.5-transcribe-live",
        "gemini-3.8-flash-tts"
    )

    @Test
    fun `routes each role to expected priority chain and skips Gemma above 12k tokens`() {
        val fastShort = AiModelRouter.resolveChainForRole(AiTaskRole.FAST_TEXT, discoveredSample, estimatedTokens = 1500)
        assertEquals("gemma-4-31b-it", fastShort.first())
        assertTrue("gemini-3.5-flash-lite-preview" in fastShort)
        assertFalse(fastShort.any { it.contains("tts") || it.contains("live") })

        val fastLarge = AiModelRouter.resolveChainForRole(AiTaskRole.FAST_TEXT, discoveredSample, estimatedTokens = 15_000)
        assertEquals("gemini-3.5-flash-lite-preview", fastLarge.first())
        assertFalse(fastLarge.any { it.contains("gemma") })

        val ocr = AiModelRouter.resolveChainForRole(AiTaskRole.VISION_OCR, discoveredSample)
        assertEquals("gemini-3.5-flash-lite-preview", ocr.first())
        assertEquals("gemini-3.1-flash-lite", ocr[1])

        val search = AiModelRouter.resolveChainForRole(AiTaskRole.WEB_SEARCH, discoveredSample)
        assertEquals(listOf("gemini-2.5-flash", "gemini-2.5-flash-lite"), search)

        val deep = AiModelRouter.resolveChainForRole(AiTaskRole.DEEP_ANALYSIS, discoveredSample)
        assertEquals("gemini-4-hydrogen-preview", deep.first())
        assertEquals("gemini-3.8-flash", deep[1])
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
    fun `extractJsonObject strips markdown fences cleanly`() {
        val raw = "```json\n{\"verdict\": \"Solid\", \"nextSessionBullets\": [\"+2.5 kg\"]}\n```"
        val clean = AiModelRouter.extractJsonObject(raw)
        assertTrue(clean.startsWith("{") && clean.endsWith("}"))
    }
}
