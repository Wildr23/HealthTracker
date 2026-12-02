package com.gymtracker.app.domain.ai

import com.gymtracker.app.data.db.ReportPeriodType
import com.gymtracker.app.data.prefs.AiCoachMood
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiCoachMoodClinicalBoundaryTest {

    @Test
    fun `periodic report and pre-workout briefing NEVER inject AiCoachMood or relaxedSafety`() {
        val periodicEn = AiClinicalPromptPolicy.buildPeriodicReportPrompt(
            periodType = ReportPeriodType.WEEKLY,
            metricsJson = """{"periodType":"WEEKLY"}""",
            cycleNote = "",
            isUk = false
        )
        val periodicUk = AiClinicalPromptPolicy.buildPeriodicReportPrompt(
            periodType = ReportPeriodType.MONTHLY,
            metricsJson = """{"periodType":"MONTHLY"}""",
            cycleNote = "",
            isUk = true
        )
        val preEn = AiClinicalPromptPolicy.buildPreWorkoutBriefingPrompt(
            payloadJson = """{"dayReadinessPercent":65}""",
            isUk = false
        )
        val preUk = AiClinicalPromptPolicy.buildPreWorkoutBriefingPrompt(
            payloadJson = """{"dayReadinessPercent":65}""",
            isUk = true
        )

        listOf(periodicEn, periodicUk, preEn, preUk).forEach { spec ->
            assertFalse("Clinical prompts must NEVER enable relaxedSafety", spec.relaxedSafety)
            assertNull("Clinical prompts must NEVER carry an AiCoachMood", spec.effectiveMood)
            assertFalse("No hardcore persona in clinical prompt", spec.systemPrompt.contains("BRATISHKA", ignoreCase = true))
            assertFalse("No profanity persona in clinical prompt", spec.systemPrompt.contains("братишка", ignoreCase = true))
            assertFalse("No locker-room slang in clinical prompt", spec.systemPrompt.contains("gym bro", ignoreCase = true))
            assertTrue("Clinical boundary must be stated", spec.systemPrompt.contains("CLINICAL BOUNDARY"))
        }

        assertTrue("Periodic report must enforce JSON mode", periodicEn.jsonMode)
        assertTrue("Periodic report must enforce 4 pillars", periodicEn.userPrompt.contains("STACK_ADHERENCE"))
        assertTrue("Periodic report must enforce labs pillar", periodicEn.userPrompt.contains("LABS_OPTIMIZATION"))

        // Ukrainian report prompt language purity rule
        assertTrue(periodicUk.systemPrompt.contains("RED_RECOVERY"))
        assertTrue(periodicUk.systemPrompt.contains("GREEN_PUSH"))
        assertTrue(periodicUk.systemPrompt.contains("AMBER_AUTOREGULATE"))
        assertTrue(periodicUk.systemPrompt.contains("baseline"))
        assertTrue(periodicUk.systemPrompt.contains("возобновлення"))
        assertTrue(periodicUk.systemPrompt.contains("восстановлення"))
        assertFalse(periodicEn.systemPrompt.contains("возобновлення"))
    }

    @Test
    fun `post-workout recap scopes AiCoachMood strictly to motivation tone while protecting clinical cards`() {
        val hardcore = AiClinicalPromptPolicy.buildPostWorkoutRecapPrompt(
            payloadJson = """{"title":"Push"}""",
            effectiveMood = AiCoachMood.BRATISHKA_HARDCORE,
            isUk = false
        )
        assertEquals(AiCoachMood.BRATISHKA_HARDCORE, hardcore.effectiveMood)
        assertTrue(hardcore.jsonMode)
        assertTrue(hardcore.relaxedSafety)
        assertTrue(hardcore.systemPrompt.contains("CARDIO_SAFETY"))
        assertTrue(hardcore.systemPrompt.contains("100% objective, clinical"))

        val supportive = AiClinicalPromptPolicy.buildPostWorkoutRecapPrompt(
            payloadJson = """{"title":"Push"}""",
            effectiveMood = AiCoachMood.SUPPORTIVE,
            isUk = true
        )
        assertEquals(AiCoachMood.SUPPORTIVE, supportive.effectiveMood)
        assertFalse(supportive.relaxedSafety)
        assertTrue(supportive.systemPrompt.contains("NEXT_SESSION"))
    }
}
