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

    @Test
    fun `parses multi-line ON Clinic ENT consultation table without misreading referral specialty`() {
        val raw = """
            Дата: 22.10.2026 № картки: 123456
            П.І.Б. Тестовий Пацієнт Іванович
            Дата народження 15.04.1992 Відділення Отоларингологія
            КОНСУЛЬТАЦІЯ СПЕЦІАЛІСТА
            Діагноз МКХ
            J01.8 - Інший гострий синусит
            Діагноз:
            Гострий риносинусит.
            Направлення на консультацію:
            Назва спеціалізації лікаря Коментар
            Неврологія
            Призначені медикаменти:
            Назва медикаменту З аптек Приймати, днів Кіл-сть, шт Коментар
            Мілістан
            мультисимптомний Так 6 1 По 1 таблетці 1 раз на день.
            Назонекс Так 10 1 По 2 зрошення в кожну половину носу 1 раз на день.
            Дата наступного візиту:
            Рекомендована дата наступного візиту 28 Жовт 2026
            Лікар: Петренко Олена Вікторівна
            ОН КЛІНІК. ОДЕСЬКА ФІЛІЯ ТОВ «МЕДІКАЛ АДВАНСТ»
            Реєстраційне досьє від 06.11.2020 № 4921
        """.trimIndent()

        assertEquals(MedicalDocumentType.DOCTOR_VISIT, LabDocumentTextParser.classifyDocument(raw))

        val draft = PrescriptionTextParser.parse(raw, today = LocalDate.of(2026, 11, 27))
        assertEquals(LocalDate.of(2026, 10, 22), draft.visitDate)
        assertEquals("ОН Клінік Одеса", draft.clinicName)
        assertEquals("ЛОР / Отоларинголог", draft.specialty)
        assertEquals("Гострий риносинусит.", draft.diagnosis)
        assertEquals(LocalDate.of(2026, 10, 28), draft.followUpDate)
        assertEquals("Петренко Олена Вікторівна", draft.doctorName)
        assertEquals(2, draft.prescriptions.size)

        assertEquals("Мілістан мультисимптомний", draft.prescriptions[0].medicationName)
        assertEquals(6, draft.prescriptions[0].durationDays)
        assertEquals(1, draft.prescriptions[0].timesPerDay)

        assertEquals("Назонекс", draft.prescriptions[1].medicationName)
        assertEquals(10, draft.prescriptions[1].durationDays)
        assertEquals(2.0, draft.prescriptions[1].doseAmount, 0.01)
    }

    @Test
    fun `parses ON Clinic Neurology consultation table and ignores physician comment narrative`() {
        val raw = """
            Дата: 11.11.2026 № картки: 123456
            П.І.Б. Тестовий Пацієнт Іванович
            Дата народження 15.04.1992 Відділення Неврологія
            КОНСУЛЬТАЦІЯ СПЕЦІАЛІСТА
            Діагноз:
            Цервікалгія з м'язово-тонічним синдромом.
            Призначені медикаменти:
            Назва медикаменту З аптек Приймати, днів Кіл-сть, шт Коментар
            Ексіб 90 мг Так 3 3 1 таблетка 1 раз на добу, протягом 3 днів
            Тіонекс таблетки по 8 мг №14 Так 7 14 1 таблетка 2 рази на добу, протягом 7 днів
            Прегабалін 75 мг Так 14 25
            1 таблетка 1 раз на добу зранку, протягом 3 днів надалі 1
            таблетка 2 рази на добу, протягом 11 днів.
            Нейракорд Так 30 60 1 таблетка 2 рази на добу, протягом 30 днів
            Коментар лікаря:
            Уникати впливу холоду. Лежання в ліжку понад 1-2 дні сповільнює одужання.
            Робіть прогулянки 10-15 хвилин 2-3 рази на день.
            Дата наступного візиту:
            Рекомендована дата наступного візиту 25 Листоп 2026
            Лікар: Сидоренко Ірина Михайлівна
        """.trimIndent()

        val draft = PrescriptionTextParser.parse(raw, today = LocalDate.of(2026, 11, 27))
        assertEquals(LocalDate.of(2026, 11, 11), draft.visitDate)
        assertEquals("Невролог", draft.specialty)
        assertEquals(LocalDate.of(2026, 11, 25), draft.followUpDate)
        assertEquals("Сидоренко Ірина Михайлівна", draft.doctorName)
        assertTrue(draft.conclusionNotes?.contains("Уникати впливу холоду") == true)
        assertEquals(4, draft.prescriptions.size)

        val eksib = draft.prescriptions[0]
        assertEquals("Ексіб 90 мг", eksib.medicationName)
        assertEquals(90.0, eksib.doseAmount, 0.01)
        assertEquals(SupplementUnit.MG, eksib.unit)
        assertEquals(3, eksib.durationDays)

        val thionex = draft.prescriptions[1]
        assertEquals(8.0, thionex.doseAmount, 0.01)
        assertEquals(2, thionex.timesPerDay)
        assertEquals(7, thionex.durationDays)

        val pregabalin = draft.prescriptions[2]
        assertEquals("Прегабалін 75 мг", pregabalin.medicationName)
        assertEquals(75.0, pregabalin.doseAmount, 0.01)
        assertEquals(2, pregabalin.timesPerDay)
        assertEquals(14, pregabalin.durationDays)

        val neiracord = draft.prescriptions[3]
        assertEquals("Нейракорд", neiracord.medicationName)
        assertEquals(2, neiracord.timesPerDay)
        assertEquals(30, neiracord.durationDays)
    }
}
