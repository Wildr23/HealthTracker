package com.gymtracker.app.domain

import com.gymtracker.app.data.db.MealRelation
import com.gymtracker.app.data.db.SupplementUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PrescriptionTextParserTest {

    @Test
    fun `parses Ukrainian ON Clinic discharge note with multiple prescriptions and follow-up`() {
        val raw = """
            Медичний центр ОН Клінік Одеса
            Дата прийому: 24.11.2026
            Лікар: Іваненко О.В. (ЛОР)
            Скарги: біль у горлі та закладеність носа 4 дні
            Діагноз: Гострий риносинусит
            Призначення:
            1. Аугментин 875 мг по 1 таб 2 р/д після їжі 7 днів
            2. Ентерол 250 мг по 1 капс 2 рази перед їжею 10 днів
            3. Нольпаза 20 мг по 1 таб натще 14 днів
            Контрольний огляд через 7 днів
        """.trimIndent()

        val draft = PrescriptionTextParser.parse(raw, today = LocalDate.of(2026, 11, 26))

        assertEquals(LocalDate.of(2026, 11, 24), draft.visitDate)
        assertEquals("ОН Клінік Одеса", draft.clinicName)
        assertEquals("ЛОР / Отоларинголог", draft.specialty)
        assertEquals("Гострий риносинусит", draft.diagnosis)
        assertEquals(LocalDate.of(2026, 12, 1), draft.followUpDate)
        assertEquals(3, draft.prescriptions.size)

        val aug = draft.prescriptions[0]
        assertEquals("Аугментин", aug.medicationName)
        assertEquals("Амоксицилін", aug.activeIngredient)
        assertEquals(875.0, aug.doseAmount, 0.01)
        assertEquals(SupplementUnit.MG, aug.unit)
        assertEquals(2, aug.timesPerDay)
        assertEquals(MealRelation.AFTER_MEAL, aug.mealRelation)
        assertEquals(7, aug.durationDays)

        val ent = draft.prescriptions[1]
        assertEquals("Пробіотик", ent.activeIngredient)
        assertEquals(MealRelation.BEFORE_MEAL, ent.mealRelation)
        assertEquals(10, ent.durationDays)

        val nol = draft.prescriptions[2]
        assertNotNull(nol)
        assertEquals(MealRelation.EMPTY_STOMACH, nol.mealRelation)
        assertEquals(14, nol.durationDays)
        assertTrue(draft.doctorName?.contains("Іваненко") == true)
    }
}
