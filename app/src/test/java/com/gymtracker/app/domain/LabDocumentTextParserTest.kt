package com.gymtracker.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class LabDocumentTextParserTest {

    @Test
    fun `parses SMARTLAB biochemistry and CBC layout including hormones and cholesterol fractions`() {
        val raw = """
            Акредитація за стандартом ISO 15189:2022
            Результати лабораторних досліджень № 9000012345
            Дата взяття біоматеріалу: 21.11.2026
            ПІБ пацієнта: Іваненко Олександр Петрович
            Дата народження: 15.04.1992 Вік: 34 Стать: Ч
            Комплекс №245 (ЗАК розгорн., глюкоза, холестерин загальний, АЛТ, АСТ)
            8002 **Аланінамінотрансфераза (АЛТ) венозна кров 83.26 Од/л 3 - 50
            8007 **Аспартатамінотрансфераза (АСТ) венозна кров 31.78 Од/л 3 - 50
            8009 **Білок загальний венозна кров 71.60 г/л 66 - 83
            8010 **Білірубін загальний венозна кров 10.46 мкмоль/л 5.0 - 21
            8012 **Гамма-глутаматтрансфераза (ГГТ) венозна кров 29.67 Од/л 0 - 55
            8013 **Глюкоза венозна кров 4.71 ммоль/л 3.1 - 5.9
            8017 **Креатинін крові венозна кров 116.43 мкмоль/л 74 - 110
            8022 **Сечова кислота венозна кров 336.61 мкмоль/л 208.3 - 428.4
            8028 **Тригліцериди венозна кров 1.43 ммоль/л <1.7
            8032 **Холестерин загальний венозна кров 4.89 ммоль/л <5.2
            8033 **Холестерин - ЛПВЩ (альфа) венозна кров 0.99 ммоль/л >1.03
            8034 Холестерин - ЛПНЩ (бета) венозна кров 3.69 ммоль/л <3.3
            8114 Коефіцієнт атерогенності венозна кров 3.94 - <3.0
            8118 Холестерин не-ЛПВЩ венозна кров 3.90 ммоль/л <3.8
            8025 С-реактивний білок (СРБ) венозна кров 0.23 мг/л 0 - 5
            8074 Гомоцистеїн венозна кров 9.40 мкмоль/л Дорослі: 5.0 - 15.0
            8201 Феритин венозна кров 118.20 нг/мл 27 - 375
            8052 Вітамін D загальний (25-OH)(D2+D3) венозна кров 51.0 нг/мл 30 - 100
            8202 Вітамін В12 венозна кров 490.51 пг/мл 180-916
            1310 Глобулін, що зв'язує статеві гормони (ГЗСГ) венозна кров 28.1 нмоль/л 18.3 - 54.1
            1304 Тестостерон загальний венозна кров 20.00 нмоль/л 8.33 - 30.19
            1306 Естрадіол (Е2) венозна кров 17 пг/мл 11 - 44
            9002 Еритроцити 5.05 10^12/л 4.5 - 5.9
            9002 Гемоглобін 149 г/л 130 - 160
            9002 Гематокрит 43.4 % 40 - 52
            9002 Швидкість осідання еритроцитів за методом Вестергрена* 5 мм/год до 15
            9002 Тромбоцити 228 10^9/л 132 - 356
            9002 Лейкоцити 5.52 10^9/л 4.0 - 9.0
            9002 Сегментоядерні 36 % 47 - 72
            9002 Лімфоцити 51 % 19 - 37
            9002 Лімфоцити 2.81 10^9/л 1 - 4.0
        """.trimIndent()

        assertEquals(MedicalDocumentType.BLOOD_LAB, LabDocumentTextParser.classifyDocument(raw))

        val draft = LabDocumentTextParser.parseSingleReport(raw)
        assertEquals(LocalDate.of(2026, 11, 21), draft.reportDate)
        assertEquals("SMARTLAB", draft.labName)

        val map = draft.markers.associate { it.markerCode to it.value }
        assertEquals(83.26, map["ALT"]!!, 0.01)
        assertEquals(31.78, map["AST"]!!, 0.01)
        assertEquals(71.60, map["TOTAL_PROTEIN"]!!, 0.01)
        assertEquals(116.43, map["CREATININE"]!!, 0.01)
        assertEquals(4.89, map["CHOLESTEROL_TOTAL"]!!, 0.01)
        assertEquals(0.99, map["HDL"]!!, 0.01)
        assertEquals(3.69, map["LDL"]!!, 0.01)
        assertEquals(3.90, map["NON_HDL"]!!, 0.01)
        assertEquals(51.0, map["VITAMIN_D"]!!, 0.01)
        assertEquals(490.51, map["VITAMIN_B12"]!!, 0.01)
        assertEquals(28.1, map["SHBG"]!!, 0.01)
        assertEquals(20.0, map["TESTOSTERONE_TOTAL"]!!, 0.01)
        assertEquals(17.0, map["ESTRADIOL"]!!, 0.01)
        assertEquals(149.0, map["HEMOGLOBIN"]!!, 0.01)
        assertEquals(51.0, map["LYMPHOCYTES_PCT"]!!, 0.01)
        assertEquals(36.0, map["NEUTROPHILS_PCT"]!!, 0.01)
    }

    @Test
    fun `parses Medeja comma-decimal biochemistry and ON Lab fractional hematocrit`() {
        val medejaRaw = """
            Клініка сімейного лікаря Медея
            Дата взяття біоматеріалу: 19.05.2026
            Печінкові проби
            Білірубін загальний 18,44 5-21 мкмоль/л
            Білірубін прямий 4,62 0-3,39 мкмоль/л
            АСТ 65,45 0-37 U/L
            АЛТ 78,84 0-40 U/L
            ГГТ 31,57 0 - 55 U/L
            Лужна фосфатаза 90,46 53 - 128 U/L
        """.trimIndent()

        val med = LabDocumentTextParser.parseSingleReport(medejaRaw)
        assertEquals("Клініка Медея", med.labName)
        assertEquals(LocalDate.of(2026, 5, 19), med.reportDate)
        val medMap = med.markers.associate { it.markerCode to it.value }
        assertEquals(18.44, medMap["BILIRUBIN_TOTAL"]!!, 0.01)
        assertEquals(4.62, medMap["BILIRUBIN_DIRECT"]!!, 0.01)
        assertEquals(65.45, medMap["AST"]!!, 0.01)
        assertEquals(78.84, medMap["ALT"]!!, 0.01)
        assertEquals(90.46, medMap["ALP"]!!, 0.01)

        val onLabRaw = """
            ТОВ "ОН ЛАБ" Ліцензія МОЗ від 09.10.2019 № 2055
            Затверджена Наказом МОЗ від 04.01.2001 р. №1
            Клінічний аналіз крові
            Дата народження: 15-04-1992 Номер картки: 123456
            Дата забору зразка: 20-10-2026 09:17
            Лейкоцити (WBC)* 5,8 10^9/л 4.0 - 9.0
            Еритроцити (RBC)* 5,40 10^12/л 4.0 - 5.0
            Гемоглобін (Hb)* 161 г/л 130 - 160
            Гематокрит (Ht)* 0,467 - 0,350 - 0,540
            Лімфоцити (LYM)* 0,545 % 0.190 - 0.370
            Швидкість осідання еритроцитів 5 мм/год 1 - 10
        """.trimIndent()

        val onLab = LabDocumentTextParser.parseSingleReport(onLabRaw)
        assertEquals("ОН Клінік", onLab.labName)
        assertEquals(LocalDate.of(2026, 10, 20), onLab.reportDate)
        val onMap = onLab.markers.associate { it.markerCode to it.value }
        assertEquals(46.7, onMap["HEMATOCRIT"]!!, 0.1)
        assertEquals(54.5, onMap["LYMPHOCYTES_PCT"]!!, 0.1)
        assertEquals(161.0, onMap["HEMOGLOBIN"]!!, 0.1)
        assertEquals(5.0, onMap["ESR"]!!, 0.1)
    }

    @Test
    fun `converts Zinc umol per L and FT4 pmol per L to catalog units`() {
        val raw = """
            Дата забору: 18.10.2024
            АРТМЕДІУЗ
            Тироксин вільний (Т4 вільний): 13.65 пмоль/л (11.9 - 21.6)
            Цинк: 15.62 мкмоль/л (норма: 7 - 23)
            Індекс HOMA-IR: 1.91 (норма: 0 - 3)
            Інсулін: 9.36 мМО/мл (норма: 2 - 29.1)
        """.trimIndent()

        val draft = LabDocumentTextParser.parseSingleReport(raw)
        val map = draft.markers.associate { it.markerCode to it.value }
        assertEquals(1.06, map["FT4"]!!, 0.02)
        assertEquals(102.1, map["ZINC"]!!, 0.5)
        assertEquals(1.91, map["HOMA_IR"]!!, 0.01)
        assertEquals(9.36, map["INSULIN"]!!, 0.01)
    }

    @Test
    fun `parses multi-report markdown archive and skips qualitative-only sections`() {
        val md = """
            # Зведена історія лабораторних досліджень

            ### 1. 21.11.2026 — SMARTLAB
            * АЛТ: **83.26 Од/л** *(реф: 3 – 50)* — підвищено
            * Глюкоза: **4.71 ммоль/л** *(реф: 3.1 – 5.9)*

            ### 2. 20.10.2026 — ОН Клінік Україна
            * **Бакпосів з носа:**
              * Виділений мікроорганізм: Staphylococcus aureus.

            ### 3. 19.05.2026 — Клініка Медея
            * Еритроцити: **5.22 ×10¹²/л** | Гемоглобін: **154 г/л** | ШОЕ: **4 мм/год**
        """.trimIndent()

        val reports = LabDocumentTextParser.parseMultiReportMarkdown(md)
        assertEquals(2, reports.size)
        assertEquals(LocalDate.of(2026, 11, 21), reports[0].reportDate)
        assertEquals("SMARTLAB", reports[0].labName)
        assertTrue(reports[0].markers.any { it.markerCode == "ALT" && it.value == 83.26 })

        assertEquals(LocalDate.of(2026, 5, 19), reports[1].reportDate)
        assertEquals("Клініка Медея", reports[1].labName)
        assertTrue(reports[1].markers.any { it.markerCode == "HEMOGLOBIN" && it.value == 154.0 })
        assertTrue(reports[1].markers.any { it.markerCode == "ESR" && it.value == 4.0 })
    }
}
