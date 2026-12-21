package com.myform.ai.service

import com.myform.ai.domain.i18n.tr
import androidx.room.withTransaction
import com.myform.ai.data.local.ExerciseDao
import com.myform.ai.data.local.MyFormDatabase
import com.myform.ai.data.local.PlannedExerciseRow
import com.myform.ai.data.local.ProgramDao
import com.myform.ai.data.local.ProgramExerciseEntity
import com.myform.ai.data.local.ProgramOrigin
import com.myform.ai.data.local.WorkoutDayEntity
import com.myform.ai.data.local.WorkoutProgramEntity
import com.myform.ai.di.Clock
import com.myform.ai.domain.training.ProgramGenerator
import com.myform.ai.domain.training.ProgramTemplate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

data class ScheduledDay(val epochDay: Long, val day: WorkoutDayEntity?)

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class ProgramService @Inject constructor(
    private val db: MyFormDatabase,
    private val programDao: ProgramDao,
    private val exerciseDao: ExerciseDao,
    private val profiles: ProfileService,
    private val clock: Clock,
) {
    val activeProgram: Flow<WorkoutProgramEntity?> =
        profiles.activeProfileId.flatMapLatest { id -> if (id == null) flowOf(null) else programDao.observeActive(id) }

    val programs: Flow<List<WorkoutProgramEntity>> =
        profiles.activeProfileId.flatMapLatest { id -> if (id == null) flowOf(emptyList()) else programDao.observePrograms(id) }

    fun days(programId: String) = programDao.observeDays(programId)
    fun day(dayId: String) = programDao.observeDay(dayId)
    fun planned(dayId: String): Flow<List<PlannedExerciseRow>> = programDao.observePlanned(dayId)
    suspend fun plannedNow(dayId: String) = programDao.planned(dayId)

    /** Saves a template as a new program; optionally makes it the active one. Old programs are kept. */
    suspend fun createFromTemplate(template: ProgramTemplate, origin: ProgramOrigin, activate: Boolean = true): String {
        val pid = profiles.requireProfileId()
        val known = exerciseDao.getByIds(template.days.flatMap { d -> d.slots.map { it.exerciseId } }.distinct()).map { it.id }.toSet()
        val program = WorkoutProgramEntity(
            profileId = pid, name = template.name, description = template.description, splitType = template.splitType,
            weeks = template.weeks, active = activate, origin = origin, startEpochDay = clock.today(),
        )
        db.withTransaction {
            if (activate) programDao.deactivateAll(pid)
            programDao.upsertProgram(program)
            template.days.forEachIndexed { index, d ->
                val day = WorkoutDayEntity(programId = program.id, name = d.name, focus = d.focus, weekday = d.weekday, dayOrder = index)
                programDao.upsertDay(day)
                programDao.upsertPlanned(
                    d.slots.filter { it.exerciseId in known }.mapIndexed { pos, s ->
                        ProgramExerciseEntity(
                            dayId = day.id, exerciseId = s.exerciseId, position = pos, sets = s.sets, repMin = s.repMin, repMax = s.repMax,
                            restSeconds = s.restSeconds, targetRir = s.targetRir,
                        )
                    },
                )
            }
        }
        return program.id
    }

    suspend fun createDefaultProgram(): String {
        val p = profiles.activeProfile.flowFirst() ?: throw NoProfileException()
        return createFromTemplate(ProgramGenerator.upperLower(p.experience, p.location), ProgramOrigin.TEMPLATE)
    }

    suspend fun activate(programId: String) {
        val pid = profiles.requireProfileId()
        val p = programDao.program(programId) ?: return
        db.withTransaction {
            programDao.deactivateAll(pid)
            programDao.upsertProgram(p.copy(active = true, updatedAt = clock.now()))
        }
    }

    /** Archiving hides a program; its sessions remain in history. */
    suspend fun archive(programId: String) {
        val p = programDao.program(programId) ?: return
        programDao.upsertProgram(p.copy(archived = true, active = false, updatedAt = clock.now()))
    }

    suspend fun updateDay(day: WorkoutDayEntity) = programDao.upsertDay(day.copy(updatedAt = clock.now()))

    suspend fun addDay(programId: String, name: String, focus: String, weekday: Int?): String {
        val order = programDao.days(programId).maxOfOrNull { it.dayOrder }?.plus(1) ?: 0
        val day = WorkoutDayEntity(programId = programId, name = name.ifBlank { tr("Day ${order + 1}", "اليوم ${order + 1}") }, focus = focus, weekday = weekday, dayOrder = order)
        programDao.upsertDay(day)
        return day.id
    }

    /** Deletes a planned day. Past sessions of that day keep their data (their day link is cleared). */
    suspend fun deleteDay(dayId: String) = programDao.deleteDay(dayId)

    fun program(programId: String) = programDao.observeProgram(programId)

    suspend fun rename(programId: String, name: String) {
        val p = programDao.program(programId) ?: return
        programDao.upsertProgram(p.copy(name = name.trim().ifEmpty { p.name }, updatedAt = clock.now()))
    }

    suspend fun addExercise(dayId: String, exerciseId: String) {
        val e = exerciseDao.get(exerciseId) ?: return
        programDao.upsertPlanned(
            ProgramExerciseEntity(
                dayId = dayId, exerciseId = exerciseId, position = programDao.maxPosition(dayId) + 1,
                sets = e.defaultSets, repMin = e.defaultRepMin, repMax = e.defaultRepMax, restSeconds = e.defaultRestSeconds, targetRir = 2,
            ),
        )
    }

    suspend fun updatePlanned(item: ProgramExerciseEntity) = programDao.upsertPlanned(item.copy(updatedAt = clock.now()))

    suspend fun replacePlanned(item: ProgramExerciseEntity, newExerciseId: String) =
        programDao.upsertPlanned(item.copy(exerciseId = newExerciseId, updatedAt = clock.now()))

    suspend fun removePlanned(id: String) = programDao.deletePlanned(id)

    suspend fun move(dayId: String, id: String, delta: Int) {
        val list = programDao.planned(dayId).map { it.planned }.toMutableList()
        val i = list.indexOfFirst { it.id == id }
        val j = i + delta
        if (i < 0 || j !in list.indices) return
        val a = list[i]; list[i] = list[j]; list[j] = a
        programDao.upsertPlanned(list.mapIndexed { pos, pe -> pe.copy(position = pos, updatedAt = clock.now()) })
    }

    /** The planned day for a calendar date, by ISO weekday. */
    suspend fun dayFor(epochDay: Long): WorkoutDayEntity? {
        val pid = profiles.profileIdOrNull() ?: return null
        val program = programDao.active(pid) ?: return null
        val weekday = LocalDate.ofEpochDay(epochDay).dayOfWeek.value
        return programDao.days(program.id).firstOrNull { it.weekday == weekday }
    }

    suspend fun nextScheduled(fromDay: Long): ScheduledDay? {
        for (d in 1..7) {
            val day = dayFor(fromDay + d)
            if (day != null) return ScheduledDay(fromDay + d, day)
        }
        return null
    }

    suspend fun plannedDaysPerWeek(): Int {
        val pid = profiles.profileIdOrNull() ?: return 0
        val program = programDao.active(pid) ?: return 0
        return programDao.days(program.id).count { it.weekday != null }
    }

    suspend fun programForExport(programId: String): List<PlannedExerciseRow> = programDao.plannedForProgram(programId)
}

suspend fun <T> Flow<T>.flowFirst(): T = first()
