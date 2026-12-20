package com.myform.ai.data.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

enum class HealthAvailability { AVAILABLE, NEEDS_UPDATE, UNAVAILABLE }

data class HealthDay(val epochDay: Long, val steps: Long?, val sleepHours: Double?, val weightKg: Double?)

/**
 * Read-only bridge to Health Connect (steps, sleep, weight). Optional: every caller handles
 * [HealthAvailability.UNAVAILABLE] and missing permissions by falling back to manual entry.
 */
@Singleton
class HealthConnectGateway @Inject constructor(@ApplicationContext private val context: Context) {
    val permissions = setOf(
        HealthPermission.getReadPermission(StepsRecord::class),
        HealthPermission.getReadPermission(SleepSessionRecord::class),
        HealthPermission.getReadPermission(WeightRecord::class),
    )

    fun availability(): HealthAvailability = when (HealthConnectClient.getSdkStatus(context)) {
        HealthConnectClient.SDK_AVAILABLE -> HealthAvailability.AVAILABLE
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HealthAvailability.NEEDS_UPDATE
        else -> HealthAvailability.UNAVAILABLE
    }

    private fun client() = HealthConnectClient.getOrCreate(context)

    suspend fun grantedPermissions(): Set<String> =
        if (availability() != HealthAvailability.AVAILABLE) emptySet() else client().permissionController.getGrantedPermissions()

    suspend fun hasAllPermissions(): Boolean = grantedPermissions().containsAll(permissions)

    /** Reads each day from [fromDay] to [toDay] inclusive, skipping data types the user did not grant. */
    suspend fun readDays(fromDay: Long, toDay: Long): List<HealthDay> {
        if (availability() != HealthAvailability.AVAILABLE) return emptyList()
        val granted = grantedPermissions()
        val zone = ZoneId.systemDefault()
        val c = client()
        val canSteps = HealthPermission.getReadPermission(StepsRecord::class) in granted
        val canSleep = HealthPermission.getReadPermission(SleepSessionRecord::class) in granted
        val canWeight = HealthPermission.getReadPermission(WeightRecord::class) in granted

        val rangeStart = LocalDate.ofEpochDay(fromDay).atStartOfDay(zone).toInstant()
        val rangeEnd = LocalDate.ofEpochDay(toDay + 1).atStartOfDay(zone).toInstant()

        val sleepByDay: Map<Long, Double> = if (!canSleep) emptyMap() else {
            // Sleep is attributed to the day the session ends (the morning you wake up).
            c.readRecords(ReadRecordsRequest(SleepSessionRecord::class, TimeRangeFilter.between(rangeStart.minusSeconds(43_200), rangeEnd)))
                .records.groupBy { it.endTime.atZone(zone).toLocalDate().toEpochDay() }
                .mapValues { (_, rs) -> rs.sumOf { (it.endTime.epochSecond - it.startTime.epochSecond) / 3600.0 } }
        }
        val weightByDay: Map<Long, Double> = if (!canWeight) emptyMap() else {
            c.readRecords(ReadRecordsRequest(WeightRecord::class, TimeRangeFilter.between(rangeStart, rangeEnd)))
                .records.groupBy { it.time.atZone(zone).toLocalDate().toEpochDay() }
                .mapValues { (_, rs) -> rs.maxBy { it.time }.weight.inKilograms }
        }
        return (fromDay..toDay).map { day ->
            val steps = if (!canSteps) null else {
                val start: Instant = LocalDate.ofEpochDay(day).atStartOfDay(zone).toInstant()
                val end: Instant = LocalDate.ofEpochDay(day + 1).atStartOfDay(zone).toInstant()
                c.aggregate(AggregateRequest(setOf(StepsRecord.COUNT_TOTAL), TimeRangeFilter.between(start, end)))[StepsRecord.COUNT_TOTAL]
            }
            HealthDay(day, steps, sleepByDay[day], weightByDay[day])
        }
    }
}
