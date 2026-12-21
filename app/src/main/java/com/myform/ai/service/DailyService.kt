package com.myform.ai.service

import com.myform.ai.domain.i18n.tr
import com.myform.ai.data.health.HealthAvailability
import com.myform.ai.data.health.HealthConnectGateway
import com.myform.ai.data.local.DailyActivityEntity
import com.myform.ai.data.local.DailyDao
import com.myform.ai.data.local.RecoveryLogEntity
import com.myform.ai.data.local.SessionDao
import com.myform.ai.data.local.WaterLogEntity
import com.myform.ai.data.local.WeightSource
import com.myform.ai.data.prefs.SettingsRepository
import com.myform.ai.di.Clock
import com.myform.ai.domain.recovery.RecoveryAdvice
import com.myform.ai.domain.recovery.RecoveryAdvisor
import com.myform.ai.domain.recovery.RecoveryInput
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import javax.inject.Inject
import javax.inject.Singleton

data class HealthSyncResult(val days: Int, val stepsDays: Int, val sleepDays: Int, val weights: Int)

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class DailyService @Inject constructor(
    private val dao: DailyDao,
    private val sessionDao: SessionDao,
    private val profiles: ProfileService,
    private val body: BodyService,
    private val health: HealthConnectGateway,
    private val settings: SettingsRepository,
    private val clock: Clock,
) {
    fun recovery(day: Long): Flow<RecoveryLogEntity?> =
        profiles.activeProfileId.flatMapLatest { if (it == null) flowOf(null) else dao.observeRecovery(it, day) }

    fun recoveryBetween(from: Long, to: Long): Flow<List<RecoveryLogEntity>> =
        profiles.activeProfileId.flatMapLatest { if (it == null) flowOf(emptyList()) else dao.observeRecoveryBetween(it, from, to) }

    fun water(day: Long): Flow<Int> =
        profiles.activeProfileId.flatMapLatest { if (it == null) flowOf(0) else dao.observeWater(it, day) }

    fun activity(day: Long): Flow<DailyActivityEntity?> =
        profiles.activeProfileId.flatMapLatest { if (it == null) flowOf(null) else dao.observeActivity(it, day) }

    /** Readiness for [day] from today's check-in plus recent training load. */
    fun readiness(day: Long): Flow<RecoveryAdvice> =
        profiles.activeProfileId.flatMapLatest { pid ->
            if (pid == null) return@flatMapLatest flowOf(RecoveryAdvisor.advise(RecoveryInput(null, null, null, null, 0, 0)))
            combine(dao.observeRecovery(pid, day), sessionDao.observeCompletedBetween(pid, day - 13, day)) { r, sessions ->
                val days = sessions.map { it.epochDay }.toSet()
                var streak = 0
                var d = day
                while (d in days) { streak++; d-- }
                if (streak == 0) { d = day - 1; while (d in days) { streak++; d-- } }
                RecoveryAdvisor.advise(
                    RecoveryInput(
                        r?.sleepHours, r?.energy, r?.soreness, r?.recoveryFeeling,
                        sessionsLast7Days = days.count { it > day - 7 }, consecutiveTrainingDays = streak,
                    ),
                )
            }
        }

    suspend fun saveRecovery(day: Long, sleepHours: Double?, energy: Int?, soreness: Int?, recoveryFeeling: Int?, notes: String) {
        sleepHours?.let { require(it in 0.0..24.0) { tr("Sleep must be between 0 and 24 hours", "النوم يجب أن يكون بين 0 و24 ساعة") } }
        listOfNotNull(energy, soreness, recoveryFeeling).forEach { require(it in 1..5) }
        val pid = profiles.requireProfileId()
        val existing = dao.recovery(pid, day)
        dao.upsertRecovery(
            existing?.copy(sleepHours = sleepHours, energy = energy, soreness = soreness, recoveryFeeling = recoveryFeeling, notes = notes, updatedAt = clock.now())
                ?: RecoveryLogEntity("$pid:$day", pid, day, sleepHours, energy, soreness, recoveryFeeling, notes),
        )
    }

    suspend fun addWater(ml: Int, day: Long = clock.today()) {
        require(ml in 1..5000)
        val pid = profiles.requireProfileId()
        dao.insertWater(WaterLogEntity(profileId = pid, epochDay = day, amountMl = ml, loggedAt = clock.now()))
    }

    suspend fun undoWater(day: Long = clock.today()) = dao.undoLastWater(profiles.requireProfileId(), day)

    suspend fun setSteps(day: Long, steps: Int?) {
        steps?.let { require(it in 0..150_000) }
        val pid = profiles.requireProfileId()
        dao.upsertActivity(DailyActivityEntity("$pid:$day", pid, day, steps, null, "manual", updatedAt = clock.now()))
    }

    fun healthAvailability(): HealthAvailability = health.availability()
    val healthPermissions get() = health.permissions
    suspend fun healthGranted() = health.hasAllPermissions()

    /**
     * Imports the last [days] days from Health Connect. Manual entries win: steps and sleep are only
     * filled where the user has not typed their own value.
     */
    suspend fun syncHealth(days: Int = 7): HealthSyncResult {
        if (!settings.current().healthConnectEnabled || health.availability() != HealthAvailability.AVAILABLE) return HealthSyncResult(0, 0, 0, 0)
        val pid = profiles.requireProfileId()
        val today = clock.today()
        val data = health.readDays(today - days + 1, today)
        var steps = 0; var sleep = 0; var weights = 0
        for (d in data) {
            if (d.steps != null) {
                val existing = dao.activityBetween(pid, d.epochDay, d.epochDay).firstOrNull()
                if (existing == null || existing.source == "health_connect") {
                    dao.upsertActivity(DailyActivityEntity("$pid:${d.epochDay}", pid, d.epochDay, d.steps.toInt(), null, "health_connect", updatedAt = clock.now()))
                    steps++
                }
            }
            if (d.sleepHours != null) {
                val r = dao.recovery(pid, d.epochDay)
                if (r == null) {
                    dao.upsertRecovery(RecoveryLogEntity("$pid:${d.epochDay}", pid, d.epochDay, d.sleepHours, null, null, null))
                    sleep++
                } else if (r.sleepHours == null) {
                    dao.upsertRecovery(r.copy(sleepHours = d.sleepHours, updatedAt = clock.now()))
                    sleep++
                }
            }
            if (d.weightKg != null) {
                body.logWeight(d.weightKg, d.epochDay, WeightSource.HEALTH_CONNECT); weights++
            }
        }
        settings.setLastHealthSyncDay(today)
        return HealthSyncResult(data.size, steps, sleep, weights)
    }
}
