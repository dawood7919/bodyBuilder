package com.myform.ai.domain.energy

import kotlinx.serialization.Serializable
import kotlin.math.pow

@Serializable
data class WeightPoint(val epochDay: Long, val weightKg: Double)

@Serializable
data class TrendPoint(val epochDay: Long, val weightKg: Double, val trendKg: Double)

/**
 * Smooths daily weigh-ins so water and food fluctuations do not read as fat gain or loss.
 * Uses an exponential moving average whose smoothing adapts to gaps between weigh-ins, and an
 * ordinary least-squares slope for the rate of change.
 */
object WeightTrend {

    private const val DAILY_ALPHA = 0.1

    /** Several weigh-ins on one day are averaged first. */
    fun dailyAverages(points: List<WeightPoint>): List<WeightPoint> =
        points.groupBy { it.epochDay }
            .map { (day, list) -> WeightPoint(day, list.map { it.weightKg }.average()) }
            .sortedBy { it.epochDay }

    fun smooth(points: List<WeightPoint>): List<TrendPoint> {
        val daily = dailyAverages(points)
        if (daily.isEmpty()) return emptyList()
        val out = ArrayList<TrendPoint>(daily.size)
        var trend = daily.first().weightKg
        var lastDay = daily.first().epochDay
        daily.forEachIndexed { index, p ->
            if (index > 0) {
                val gap = (p.epochDay - lastDay).coerceAtLeast(1)
                val alpha = 1.0 - (1.0 - DAILY_ALPHA).pow(gap.toDouble())
                trend += alpha * (p.weightKg - trend)
            }
            lastDay = p.epochDay
            out += TrendPoint(p.epochDay, p.weightKg, trend)
        }
        return out
    }

    /** Slope in kg per day by least squares over the given points, or null with fewer than 2 days. */
    fun slopeKgPerDay(points: List<WeightPoint>): Double? {
        val daily = dailyAverages(points)
        if (daily.size < 2) return null
        val n = daily.size.toDouble()
        val meanX = daily.sumOf { it.epochDay.toDouble() } / n
        val meanY = daily.sumOf { it.weightKg } / n
        var num = 0.0
        var den = 0.0
        for (p in daily) {
            val dx = p.epochDay - meanX
            num += dx * (p.weightKg - meanY)
            den += dx * dx
        }
        return if (den == 0.0) null else num / den
    }

    fun weeklyRateKg(points: List<WeightPoint>, endDay: Long, windowDays: Int = 21): Double? =
        slopeKgPerDay(points.filter { it.epochDay in (endDay - windowDays + 1)..endDay })?.times(7.0)
}
