package com.myform.ai.domain.body

import com.myform.ai.domain.model.Sex
import kotlin.math.log10
import kotlin.math.roundToInt

/**
 * U.S. Navy circumference method. It is an estimate (typically ±3–4 % body fat versus DEXA) and is
 * only computed when every needed measurement is present.
 */
object BodyComposition {
    fun navyBodyFat(sex: Sex, heightCm: Double, neckCm: Double?, waistCm: Double?, hipCm: Double?): Double? {
        if (neckCm == null || waistCm == null || heightCm <= 0) return null
        val bf = when (sex) {
            Sex.MALE -> {
                val d = waistCm - neckCm
                if (d <= 0) return null
                495.0 / (1.0324 - 0.19077 * log10(d) + 0.15456 * log10(heightCm)) - 450.0
            }
            Sex.FEMALE -> {
                val h = hipCm ?: return null
                val d = waistCm + h - neckCm
                if (d <= 0) return null
                495.0 / (1.29579 - 0.35004 * log10(d) + 0.22100 * log10(heightCm)) - 450.0
            }
        }
        if (bf.isNaN() || bf < 2 || bf > 60) return null
        return (bf * 10).roundToInt() / 10.0
    }

    fun bmi(weightKg: Double, heightCm: Double): Double = weightKg / ((heightCm / 100) * (heightCm / 100))

    fun leanMassKg(weightKg: Double, bodyFatPercent: Double?): Double? = bodyFatPercent?.let { weightKg * (1 - it / 100) }
}
