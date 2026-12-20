package com.myform.ai.domain

import com.myform.ai.domain.model.Equipment
import com.myform.ai.domain.model.Experience
import com.myform.ai.domain.model.MuscleGroup
import com.myform.ai.domain.model.SessionPerformance
import com.myform.ai.domain.model.SetRecord
import com.myform.ai.domain.model.TrainingLocation
import com.myform.ai.domain.training.ExerciseBests
import com.myform.ai.domain.training.MuscleSet
import com.myform.ai.domain.training.PersonalRecords
import com.myform.ai.domain.training.PlateauDetector
import com.myform.ai.domain.training.Prescription
import com.myform.ai.domain.training.ProgramGenerator
import com.myform.ai.domain.training.ProgressionEngine
import com.myform.ai.domain.training.RecommendationAction
import com.myform.ai.domain.training.RecordType
import com.myform.ai.domain.training.StrengthMath
import com.myform.ai.domain.training.TrendStatus
import com.myform.ai.domain.training.VolumeAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrainingTest {
    private val db = Prescription(repMin = 8, repMax = 12, targetSets = 3, equipment = Equipment.DUMBBELL)

    private fun session(day: Long, vararg sets: Pair<Double, Int>, rir: Int? = 2) =
        SessionPerformance(day, sets.map { SetRecord(it.first, it.second, rir) })

    @Test
    fun noHistoryAsksForBaselineAndNeverGuesses() {
        val r = ProgressionEngine.recommend(db, emptyList(), 100)
        assertEquals(RecommendationAction.ESTABLISH_BASELINE, r.action)
        assertNull(r.weightKg)
    }

    @Test
    fun briefExampleRepeatsWeightAndAddsReps() {
        // 10 kg × 10, 10, 9 → try 10 kg again, aim for 10–11.
        val r = ProgressionEngine.recommend(db, listOf(session(98, 10.0 to 10, 10.0 to 10, 10.0 to 9)), 100)
        assertEquals(RecommendationAction.ADD_REPS, r.action)
        assertEquals(10.0, r.weightKg!!, 0.0)
        assertEquals(10, r.targetRepsLow)
        assertEquals(11, r.targetRepsHigh)
    }

    @Test
    fun topOfRangeWithReserveAddsSmallestIncrement() {
        val r = ProgressionEngine.recommend(db, listOf(session(98, 10.0 to 12, 10.0 to 12, 10.0 to 12)), 100)
        assertEquals(RecommendationAction.INCREASE_WEIGHT, r.action)
        assertEquals(12.0, r.weightKg!!, 0.0)
        assertEquals(8, r.targetRepsLow)
    }

    @Test
    fun barbellIncreaseIsNeverAggressive() {
        val bench = Prescription(6, 10, 3, Equipment.BARBELL)
        val r = ProgressionEngine.recommend(bench, listOf(session(98, 60.0 to 10, 60.0 to 10, 60.0 to 10)), 100)
        assertEquals(62.5, r.weightKg!!, 0.0)
        assertTrue((r.weightKg!! - 60.0) / 60.0 <= 0.05)
    }

    @Test
    fun topOfRangeAtFailureConsolidates() {
        val r = ProgressionEngine.recommend(db, listOf(session(98, 10.0 to 12, 10.0 to 12, rir = 0)), 100)
        assertEquals(RecommendationAction.REPEAT, r.action)
        assertEquals(10.0, r.weightKg!!, 0.0)
    }

    @Test
    fun oneBadSessionHoldsTheWeight() {
        val hist = listOf(session(98, 20.0 to 7, 20.0 to 6), session(95, 20.0 to 9, 20.0 to 8))
        val r = ProgressionEngine.recommend(db, hist, 100)
        assertEquals(RecommendationAction.HOLD_AFTER_HARD_SESSION, r.action)
        assertEquals(20.0, r.weightKg!!, 0.0)
    }

    @Test
    fun twoBadSessionsReduceTheWeight() {
        val hist = listOf(session(98, 20.0 to 7, 20.0 to 6), session(95, 20.0 to 7, 20.0 to 7))
        val r = ProgressionEngine.recommend(db, hist, 100)
        assertEquals(RecommendationAction.REDUCE_WEIGHT, r.action)
        assertEquals(18.0, r.weightKg!!, 0.0)
    }

    @Test
    fun longBreakResumesLighter() {
        val r = ProgressionEngine.recommend(db, listOf(session(50, 20.0 to 10, 20.0 to 10)), 100)
        assertEquals(RecommendationAction.RETURN_AFTER_BREAK, r.action)
        assertEquals(18.0, r.weightKg!!, 0.0)
    }

    @Test
    fun warmupsAreIgnored() {
        val s = SessionPerformance(98, listOf(SetRecord(4.0, 15, isWarmup = true), SetRecord(10.0, 9, 2), SetRecord(10.0, 9, 2)))
        val r = ProgressionEngine.recommend(db, listOf(s), 100)
        assertEquals(10.0, r.weightKg!!, 0.0)
    }

    @Test
    fun epleyWithReserve() {
        assertEquals(100.0, StrengthMath.e1rm(100.0, 1), 0.0)
        assertEquals(133.33, StrengthMath.e1rm(100.0, 10), 0.01)
        // 8 reps @ 2 RIR ≈ 10-rep max.
        assertEquals(StrengthMath.e1rm(100.0, 10), StrengthMath.e1rm(100.0, 8, 2), 0.0001)
        assertEquals(1000.0, StrengthMath.volume(listOf(SetRecord(50.0, 10), SetRecord(50.0, 10), SetRecord(20.0, 10, isWarmup = true))), 0.0)
    }

    @Test
    fun firstEverSetIsABaselineNotARecord() {
        assertTrue(PersonalRecords.detect(SetRecord(50.0, 10), ExerciseBests(), isFirstEver = true).isEmpty())
        val bests = PersonalRecords.fromHistory(listOf(SetRecord(50.0, 10), SetRecord(50.0, 8)))
        val prs = PersonalRecords.detect(SetRecord(50.0, 11), bests, isFirstEver = false)
        assertTrue(prs.any { it.type == RecordType.MOST_REPS })
        assertTrue(prs.any { it.type == RecordType.ESTIMATED_1RM })
    }

    @Test
    fun plateauNeedsSeveralSessions() {
        val one = listOf(session(1, 50.0 to 10), session(4, 40.0 to 6))
        assertEquals(TrendStatus.NOT_ENOUGH_DATA, PlateauDetector.analyze(one).status)
        val flat = (0..5).map { session(it * 5L, 50.0 to 10) }
        assertEquals(TrendStatus.STALLED, PlateauDetector.analyze(flat).status)
        val up = (0..5).map { session(it * 5L, 50.0 + it * 2.5 to 10) }
        assertEquals(TrendStatus.IMPROVING, PlateauDetector.analyze(up).status)
    }

    @Test
    fun volumeCountsSecondaryAsHalf() {
        val sets = List(3) { MuscleSet(MuscleGroup.CHEST, listOf(MuscleGroup.TRICEPS, MuscleGroup.SHOULDERS)) }
        val v = VolumeAnalyzer.weekly(sets, Experience.BEGINNER)
        assertEquals(3.0, v.first { it.muscle == MuscleGroup.CHEST }.hardSets, 0.0)
        assertEquals(1.5, v.first { it.muscle == MuscleGroup.TRICEPS }.hardSets, 0.0)
    }

    @Test
    fun defaultProgramFollowsTheBriefSchedule() {
        val p = ProgramGenerator.upperLower(Experience.BEGINNER)
        assertEquals(listOf("Upper Body A", "Lower Body A", "Upper Body B", "Lower Body B"), p.days.map { it.name })
        assertEquals(listOf(1, 2, 4, 5), p.days.map { it.weekday })
        val home = ProgramGenerator.upperLower(Experience.BEGINNER, TrainingLocation.HOME_DUMBBELLS)
        assertTrue(home.days.flatMap { it.slots }.none { it.exerciseId == "Leg_Press" })
    }
}
