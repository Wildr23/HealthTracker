package com.gymtracker.app.domain

import com.gymtracker.app.data.db.BodyZone
import com.gymtracker.app.data.db.OneRmFormula
import com.gymtracker.app.data.db.SupplementUnit

/**
 * Clean human-readable EN/UK display labels for domain enums so raw Kotlin enum names
 * (e.g. LEFT_KNEE, CAPSULE, BELOW_OPT, CHEST, EPLEY) never leak into UI or exported reports.
 */
object EnumDisplayLabels {

    fun bodyZone(zone: BodyZone, isUk: Boolean): String = if (isUk) {
        when (zone) {
            BodyZone.LEFT_SHOULDER -> "Ліве плече"
            BodyZone.RIGHT_SHOULDER -> "Праве плече"
            BodyZone.LOWER_BACK -> "Поперек"
            BodyZone.UPPER_BACK -> "Верх спини"
            BodyZone.LEFT_KNEE -> "Ліве коліно"
            BodyZone.RIGHT_KNEE -> "Праве коліно"
            BodyZone.LEFT_ELBOW -> "Лівий лікоть"
            BodyZone.RIGHT_ELBOW -> "Правий лікоть"
            BodyZone.LEFT_WRIST -> "Ліве зап'ястя"
            BodyZone.RIGHT_WRIST -> "Праве зап'ястя"
            BodyZone.NECK -> "Шия"
            BodyZone.LEFT_HIP -> "Ліве стегно"
            BodyZone.RIGHT_HIP -> "Праве стегно"
            BodyZone.CHEST -> "Груди"
            BodyZone.ABS -> "Прес"
        }
    } else {
        when (zone) {
            BodyZone.LEFT_SHOULDER -> "Left shoulder"
            BodyZone.RIGHT_SHOULDER -> "Right shoulder"
            BodyZone.LOWER_BACK -> "Lower back"
            BodyZone.UPPER_BACK -> "Upper back"
            BodyZone.LEFT_KNEE -> "Left knee"
            BodyZone.RIGHT_KNEE -> "Right knee"
            BodyZone.LEFT_ELBOW -> "Left elbow"
            BodyZone.RIGHT_ELBOW -> "Right elbow"
            BodyZone.LEFT_WRIST -> "Left wrist"
            BodyZone.RIGHT_WRIST -> "Right wrist"
            BodyZone.NECK -> "Neck"
            BodyZone.LEFT_HIP -> "Left hip"
            BodyZone.RIGHT_HIP -> "Right hip"
            BodyZone.CHEST -> "Chest"
            BodyZone.ABS -> "Abs"
        }
    }

    fun supplementUnit(unit: SupplementUnit, isUk: Boolean): String = if (isUk) {
        when (unit) {
            SupplementUnit.G -> "г"
            SupplementUnit.MG -> "мг"
            SupplementUnit.MCG -> "мкг"
            SupplementUnit.IU -> "МО"
            SupplementUnit.ML -> "мл"
            SupplementUnit.CAPSULE -> "капс."
            SupplementUnit.SCOOP -> "мір. лож."
        }
    } else {
        when (unit) {
            SupplementUnit.G -> "g"
            SupplementUnit.MG -> "mg"
            SupplementUnit.MCG -> "mcg"
            SupplementUnit.IU -> "IU"
            SupplementUnit.ML -> "ml"
            SupplementUnit.CAPSULE -> "caps"
            SupplementUnit.SCOOP -> "scoop"
        }
    }

    fun markerZone(zone: MarkerZone, isUk: Boolean): String = if (isUk) {
        when (zone) {
            MarkerZone.BELOW_LAB -> "Нижче норми"
            MarkerZone.BELOW_OPT -> "Нижче оптимуму"
            MarkerZone.OPTIMAL -> "Оптимум"
            MarkerZone.ABOVE_OPT -> "Вище оптимуму"
            MarkerZone.ABOVE_LAB -> "Вище норми"
        }
    } else {
        when (zone) {
            MarkerZone.BELOW_LAB -> "Below lab ref"
            MarkerZone.BELOW_OPT -> "Below optimum"
            MarkerZone.OPTIMAL -> "Optimal"
            MarkerZone.ABOVE_OPT -> "Above optimum"
            MarkerZone.ABOVE_LAB -> "Above lab ref"
        }
    }

    fun recoveryMuscleGroup(group: RecoveryMuscleGroup, isUk: Boolean): String = if (isUk) {
        when (group) {
            RecoveryMuscleGroup.ABS -> "Прес"
            RecoveryMuscleGroup.BACK -> "Спина"
            RecoveryMuscleGroup.BICEPS -> "Біцепс"
            RecoveryMuscleGroup.CHEST -> "Груди"
            RecoveryMuscleGroup.FOREARMS -> "Передпліччя"
            RecoveryMuscleGroup.GLUTES -> "Сідниці"
            RecoveryMuscleGroup.SHOULDERS -> "Плечі"
            RecoveryMuscleGroup.TRICEPS -> "Трицепс"
            RecoveryMuscleGroup.THIGHS -> "Стегна"
            RecoveryMuscleGroup.CALVES -> "Литки"
        }
    } else {
        when (group) {
            RecoveryMuscleGroup.ABS -> "Abs"
            RecoveryMuscleGroup.BACK -> "Back"
            RecoveryMuscleGroup.BICEPS -> "Biceps"
            RecoveryMuscleGroup.CHEST -> "Chest"
            RecoveryMuscleGroup.FOREARMS -> "Forearms"
            RecoveryMuscleGroup.GLUTES -> "Glutes"
            RecoveryMuscleGroup.SHOULDERS -> "Shoulders"
            RecoveryMuscleGroup.TRICEPS -> "Triceps"
            RecoveryMuscleGroup.THIGHS -> "Thighs"
            RecoveryMuscleGroup.CALVES -> "Calves"
        }
    }

    fun oneRmFormula(formula: OneRmFormula, isUk: Boolean): String = if (isUk) {
        when (formula) {
            OneRmFormula.EPLEY -> "Еплі"
            OneRmFormula.BRZYCKI -> "Бжицькі"
            OneRmFormula.LOMBARDI -> "Ломбарді"
        }
    } else {
        when (formula) {
            OneRmFormula.EPLEY -> "Epley"
            OneRmFormula.BRZYCKI -> "Brzycki"
            OneRmFormula.LOMBARDI -> "Lombardi"
        }
    }
}
