package com.myform.ai

import com.myform.ai.data.local.SessionStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Critical scenarios 1 and 2: record a complete workout; close the app mid-workout and resume. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WorkoutFlowTest {
    private lateinit var env: TestEnv

    @Before fun setUp() { env = TestEnv("workout") }
    @After fun tearDown() = env.close()

    private suspend fun firstDayId(): String {
        val programId = env.programs.createDefaultProgram()
        return env.db.programDao().days(programId).minBy { it.dayOrder }.id
    }

    @Test
    fun `beginner with no history gets no invented weight`() = runTest {
        env.onboard()
        val sessionId = env.workouts.startFromDay(firstDayId())
        val exercises = env.db.sessionDao().sessionExercises(sessionId)
        assertTrue(exercises.isNotEmpty())
        assertTrue("No weight may be suggested without recorded performance", exercises.all { it.recommendedWeightKg == null })
    }

    @Test
    fun `workout survives process death and resumes with every set`() = runTest {
        env.useFileDb("resume-test.db")
        env.onboard()
        val dayId = firstDayId()
        val sessionId = env.workouts.startFromDay(dayId)
        val first = env.db.sessionDao().sessionExercises(sessionId).minBy { it.position }
        env.workouts.logSet(first.id, 20.0, 10, 2, isWarmup = false)
        env.workouts.logSet(first.id, 20.0, 9, 1, isWarmup = false)

        env.reopen("resume-test.db")

        val resumed = env.workouts.inProgress.first()
        assertNotNull("The unfinished workout must still be there", resumed)
        assertEquals(sessionId, resumed!!.id)
        assertEquals(SessionStatus.IN_PROGRESS, resumed.status)
        assertEquals(listOf(10, 9), env.db.sessionDao().sets(sessionId).sortedBy { it.setNumber }.map { it.reps })
        // Starting the day again continues the same session instead of creating a second one.
        assertEquals(sessionId, env.workouts.startFromDay(dayId))
    }

    @Test
    fun `complete workout is stored with totals, records and a conservative next recommendation`() = runTest {
        env.onboard()
        val dayId = firstDayId()
        val sessionId = env.workouts.startFromDay(dayId)
        val first = env.db.sessionDao().sessionExercises(sessionId).minBy { it.position }
        // Hit the top of the rep range on every set with reps in reserve.
        repeat(first.targetSets) { env.workouts.logSet(first.id, 20.0, first.repMax, 2, isWarmup = false) }
        env.workouts.logSet(first.id, 10.0, 12, null, isWarmup = true)
        env.clock.advanceMinutes(55)

        val summary = env.workouts.finish(sessionId, perceivedDifficulty = 6, notes = "good")
        assertEquals(first.targetSets, summary.workingSets)
        assertEquals(first.targetSets * first.repMax * 20.0, summary.volumeKg, 0.001)
        assertTrue("The first session is a baseline, not a record", summary.records.isEmpty())
        assertNull(env.workouts.inProgress.first())
        assertEquals(SessionStatus.COMPLETED, env.db.sessionDao().session(sessionId)!!.status)

        // Next week the same exercise is recommended at most one small step heavier.
        env.clock.advanceDays(7)
        val next = env.workouts.startFromDay(dayId)
        val rec = env.db.sessionDao().sessionExercises(next).first { it.exerciseId == first.exerciseId }.recommendedWeightKg
        assertNotNull(rec)
        assertTrue("Expected 20–22.5 kg, got $rec", rec!! >= 20.0 && rec <= 22.5)
    }

    @Test
    fun `beating the baseline sets records, and deleting that workout removes them but keeps the program`() = runTest {
        env.onboard()
        val dayId = firstDayId()
        suspend fun session(weight: Double): String {
            val id = env.workouts.startFromDay(dayId)
            val first = env.db.sessionDao().sessionExercises(id).minBy { it.position }
            env.workouts.logSet(first.id, weight, 10, 2, isWarmup = false)
            env.workouts.finish(id, null, "")
            env.clock.advanceDays(7)
            return id
        }
        session(15.0)
        val second = session(17.5)
        assertTrue("A heavier set than the baseline is a record", env.db.sessionDao().recordsForSession(second).isNotEmpty())

        env.workouts.deleteCompleted(second)
        assertNull(env.db.sessionDao().session(second))
        assertTrue(env.db.sessionDao().recordsForSession(second).isEmpty())
        assertNotNull(env.db.programDao().day(dayId))
    }

    @Test
    fun `editing the program never deletes workout history`() = runTest {
        env.onboard()
        val dayId = firstDayId()
        val sessionId = env.workouts.startFromDay(dayId)
        val first = env.db.sessionDao().sessionExercises(sessionId).minBy { it.position }
        env.workouts.logSet(first.id, 15.0, 10, 2, isWarmup = false)
        env.workouts.finish(sessionId, null, "")

        env.programs.deleteDay(dayId)

        val s = env.db.sessionDao().session(sessionId)
        assertNotNull("History must survive plan changes", s)
        assertNull(s!!.dayId)
        assertEquals(1, env.db.sessionDao().sets(sessionId).size)
    }
}
