package com.gymtracker.app.domain

import com.gymtracker.app.data.db.LabMarkerEntity
import com.gymtracker.app.data.db.LabReportEntity
import com.gymtracker.app.data.db.LabReportWithMarkers
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class StackRecommendationEngineTest {

    @Test
    fun `high food protein skips extra whey or protein powder nudge`() {
        val cards = StackRecommendationEngine.evaluate(
            StackRecommendationInput(
                weightKg = 102.0,
                leanBodyMassKg = 84.0,
                stack = emptyList(),
                adherence14dPercent = 90,
                hasScheduledStackItems = false,
                dailyFoodProteinG = 182.0,
                dailyTotalProteinG = 182.0,
                targetProteinG = 180,
                dailyFiberG = 32.0,
                targetFiberG = 30,
                hasNutritionData = true
            )
        )

        assertFalse(
            "Should NOT recommend adding protein powder when food protein already hits target",
            cards.any { it.targetTag == IngredientTag.PROTEIN || it.id == "dose_protein_lbm" }
        )
    }

    @Test
    fun `low adherence emits FIX_ADHERENCE_FOOD_FIRST warning prioritized at top`() {
        val cards = StackRecommendationEngine.evaluate(
            StackRecommendationInput(
                weightKg = 82.0,
                stack = emptyList(),
                adherence14dPercent = 48,
                hasScheduledStackItems = true,
                hasNutritionData = false
            )
        )

        assertTrue(cards.isNotEmpty())
        val first = cards.first()
        assertTrue(first.id == "stack_fix_adherence")
        assertTrue(first.category == StackRecommendationCategory.FIX_ADHERENCE_FOOD_FIRST)
        assertTrue(first.priority == AdvicePriority.HIGH)
    }

    @Test
    fun `lab-driven low Vitamin D, low Ferritin, and elevated Lipids produce actionable cards`() {
        val report = LabReportEntity(
            id = 1L,
            reportDate = LocalDate.of(2026, 11, 15),
            labName = "Synevo"
        )
        val markers = listOf(
            LabMarkerEntity(
                id = 1L,
                labReportId = 1L,
                markerCode = "VITAMIN_D",
                markerName = "25-OH Vitamin D",
                value = 22.0,
                unit = "ng/mL"
            ),
            LabMarkerEntity(
                id = 2L,
                labReportId = 1L,
                markerCode = "FERRITIN",
                markerName = "Ferritin",
                value = 24.0,
                unit = "ng/mL"
            ),
            LabMarkerEntity(
                id = 3L,
                labReportId = 1L,
                markerCode = "TRIGLYCERIDES",
                markerName = "Triglycerides",
                value = 2.4,
                unit = "mmol/L"
            )
        )

        val cards = StackRecommendationEngine.evaluate(
            StackRecommendationInput(
                weightKg = 80.0,
                stack = emptyList(),
                latestLabs = listOf(LabReportWithMarkers(report = report, markers = markers)),
                adherence14dPercent = 92,
                hasScheduledStackItems = true,
                hasNutritionData = false
            )
        )

        assertTrue("Expected low Vitamin D recommendation", cards.any { it.id == "lab_vit_d_low" })
        assertTrue("Expected low Ferritin recommendation", cards.any { it.id == "lab_ferritin_low" })
        assertTrue("Expected Lipid Omega-3 recommendation", cards.any { it.id == "lab_lipids_omega3" })
    }

    @Test
    fun `low dietary fiber triggers food-first fiber recommendation`() {
        val cards = StackRecommendationEngine.evaluate(
            StackRecommendationInput(
                weightKg = 78.0,
                stack = emptyList(),
                adherence14dPercent = 95,
                hasScheduledStackItems = false,
                dailyFoodProteinG = 175.0,
                dailyTotalProteinG = 175.0,
                targetProteinG = 180,
                dailyFiberG = 10.0,
                targetFiberG = 30,
                hasNutritionData = true
            )
        )

        assertTrue(
            "Expected food_first_fiber card when fiber is below 65% of target",
            cards.any {
                it.id == "food_first_fiber" &&
                    it.category == StackRecommendationCategory.FIX_ADHERENCE_FOOD_FIRST
            }
        )
    }

    @Test
    fun `never recommends adding protein powder to stack and routes low dietary protein to Food tab`() {
        // Even with high LBM and no nutrition data, never recommend adding protein powder to Stack
        val noDataCards = StackRecommendationEngine.evaluate(
            StackRecommendationInput(
                weightKg = 102.0,
                leanBodyMassKg = 84.0,
                stack = emptyList(),
                adherence14dPercent = 95,
                hasScheduledStackItems = false,
                hasNutritionData = false
            )
        )
        assertFalse(
            "Must never recommend adding protein powder to Stack",
            noDataCards.any { it.id == "dose_protein_lbm" || it.targetTag == IngredientTag.PROTEIN }
        )

        // When dietary protein is low, phrase as hitting target in Food tab with FIX_ADHERENCE_FOOD_FIRST
        val lowProtCards = StackRecommendationEngine.evaluate(
            StackRecommendationInput(
                weightKg = 92.0,
                leanBodyMassKg = 76.0,
                stack = emptyList(),
                adherence14dPercent = 95,
                hasScheduledStackItems = false,
                dailyFoodProteinG = 100.0,
                dailyTotalProteinG = 100.0,
                targetProteinG = 180,
                hasNutritionData = true
            )
        )
        val protCard = lowProtCards.firstOrNull { it.id == "food_first_protein_gap" }
        assertTrue("Expected food_first_protein_gap card", protCard != null)
        assertTrue(protCard!!.category == StackRecommendationCategory.FIX_ADHERENCE_FOOD_FIRST)
        assertTrue(protCard.targetTag == null)
        assertTrue(protCard.summaryEn.contains("Food tab", ignoreCase = true))
        assertTrue(protCard.summaryUk.contains("Їжа", ignoreCase = true))
    }
}
