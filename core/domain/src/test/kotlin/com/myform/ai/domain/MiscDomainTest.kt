package com.myform.ai.domain

import com.myform.ai.domain.backup.BackupFormat
import com.myform.ai.domain.backup.BackupKind
import com.myform.ai.domain.backup.BackupManifest
import com.myform.ai.domain.backup.BackupValidationException
import com.myform.ai.domain.backup.BackupValidator
import com.myform.ai.domain.backup.Checksums
import com.myform.ai.domain.backup.MergeAction
import com.myform.ai.domain.backup.MergePolicy
import com.myform.ai.domain.backup.RowMeta
import com.myform.ai.domain.backup.TableEntry
import com.myform.ai.domain.coach.AdherenceSummary
import com.myform.ai.domain.coach.CoachIntent
import com.myform.ai.domain.coach.CoachSnapshot
import com.myform.ai.domain.coach.ExerciseKnowledge
import com.myform.ai.domain.coach.OfflineCoach
import com.myform.ai.domain.coach.PlannedExercise
import com.myform.ai.domain.coach.ProfileSummary
import com.myform.ai.domain.coach.TargetsSummary
import com.myform.ai.domain.coach.TechniqueInfo
import com.myform.ai.domain.coach.TodaySummary
import com.myform.ai.domain.progress.MilestoneEngine
import com.myform.ai.domain.progress.MilestoneFacts
import com.myform.ai.domain.progress.MilestoneType
import com.myform.ai.domain.recovery.RecoveryAdvisor
import com.myform.ai.domain.recovery.RecoveryInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MiscDomainTest {

    @Test
    fun checksumIsStandardSha256() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", Checksums.sha256("abc".toByteArray()))
    }

    @Test
    fun mergeNeverOverwritesNewerLocalData() {
        assertEquals(MergeAction.INSERT, MergePolicy.decide(null, RowMeta("a", 1, "x")))
        assertEquals(MergeAction.IDENTICAL, MergePolicy.decide(RowMeta("a", 5, "x"), RowMeta("a", 1, "x")))
        assertEquals(MergeAction.KEEP_LOCAL_NEWER, MergePolicy.decide(RowMeta("a", 5, "x"), RowMeta("a", 1, "y")))
        assertEquals(MergeAction.KEEP_LOCAL_NEWER, MergePolicy.decide(RowMeta("a", 5, "x"), RowMeta("a", 5, "y")))
        assertEquals(MergeAction.REPLACE_WITH_INCOMING, MergePolicy.decide(RowMeta("a", 1, "x"), RowMeta("a", 5, "y")))
    }

    @Test
    fun manifestRoundTripsAndRejectsNewerVersions() {
        val m = BackupManifest(1, 1, 123L, "1.0", "Pixel", BackupKind.FULL, listOf(TableEntry("food", "data/food.json", 3, "ab")), emptyList())
        val back = BackupFormat.json.decodeFromString(BackupManifest.serializer(), BackupFormat.json.encodeToString(BackupManifest.serializer(), m))
        assertEquals(m, back)
        BackupValidator.check(m, 1)
        try {
            BackupValidator.check(m.copy(databaseVersion = 9), 1)
            throw AssertionError("expected failure")
        } catch (_: BackupValidationException) {
        }
    }

    @Test
    fun milestonesRewardConsistency() {
        val days = (0L..100L step 2).toList()
        val got = MilestoneEngine.evaluate(MilestoneFacts(days, firstOverloadDay = 4, firstRecordDay = 6, firstFivePercentDay = null)).map { it.type }
        assertTrue(MilestoneType.FIRST_WORKOUT in got)
        assertTrue(MilestoneType.FIRST_MONTH in got)
        assertTrue(MilestoneType.THREE_MONTHS in got)
        assertTrue(MilestoneType.SIX_MONTHS !in got)
        assertTrue(MilestoneType.TEN_WORKOUTS in got)
    }

    @Test
    fun recoveryWithoutCheckInHasNoScore() {
        assertNull(RecoveryAdvisor.advise(RecoveryInput(null, null, null, null, 0, 0)).score)
        val poor = RecoveryAdvisor.advise(RecoveryInput(4.5, 1, 5, 1, 5, 4))
        assertTrue(poor.score!! < 35)
        val good = RecoveryAdvisor.advise(RecoveryInput(8.0, 5, 1, 5, 3, 1))
        assertTrue(good.score!! >= 75)
    }

    private val knowledge = object : ExerciseKnowledge {
        override fun technique(query: String) =
            if (query.contains("romanian", true)) TechniqueInfo("Romanian Deadlift", listOf("Hinge"), "Exhale up", listOf("Rounding"), listOf("Neutral spine")) else null
        override fun findExerciseName(text: String) = if (text.contains("bench", true)) "Dumbbell Bench Press" else null
    }

    private val snap = CoachSnapshot(
        epochDay = 100,
        profile = ProfileSummary(null, "MALE", 28, 167.0, 67.5, 72.0, "BEGINNER", "LEAN_BULK", 4, "COMMERCIAL_GYM", "NONE"),
        targets = TargetsSummary(2550, 128, 320, 71, 2650, 2330, "CALCULATED"),
        today = TodaySummary(1200, 60, 150, 30, 1000, "Upper Body A", false, null),
        todayPlan = listOf(PlannedExercise("Dumbbell Bench Press", 3, 8, 12, "Same weight: 10 kg, aim for 10–11 reps", "why", "10 kg × 10")),
        adherence = AdherenceSummary(10, 16, 12, 9),
    )

    @Test
    fun offlineCoachRoutesTheBriefQuestions() {
        val c = OfflineCoach(knowledge)
        assertEquals(CoachIntent.TODAY_WORKOUT, c.detectIntent("What should I train today?"))
        assertEquals(CoachIntent.PLATEAU, c.detectIntent("Why am I not increasing my bench press?"))
        assertEquals(CoachIntent.CALORIES, c.detectIntent("Should I increase my calories?"))
        assertEquals(CoachIntent.WEIGHT_TODAY, c.detectIntent("What weight should I use today?"))
        assertEquals(CoachIntent.PROGRESS_REVIEW, c.detectIntent("Analyze my last four weeks of progress."))
        assertEquals(CoachIntent.FAT_GAIN, c.detectIntent("Am I gaining too much fat?"))
        assertEquals(CoachIntent.NEW_PROGRAM, c.detectIntent("Create a new 12-week muscle-building program."))
        assertTrue(c.answer("What weight should I use for bench?", snap).text.contains("10 kg"))
        assertTrue(c.answer("How do I do a Romanian deadlift?", snap).text.contains("Neutral spine"))
        assertTrue(c.answer("Analyze my last four weeks of progress.", snap).text.contains("10 of 16"))
    }

    @Test
    fun offlineCoachUnderstandsArabicQuestionsAndAnswersInArabic() {
        val c = OfflineCoach(knowledge)
        assertEquals(CoachIntent.TODAY_WORKOUT, c.detectIntent("إيش أتمرّن اليوم؟"))
        assertEquals(CoachIntent.WEIGHT_TODAY, c.detectIntent("أي وزن أستخدم اليوم؟"))
        assertEquals(CoachIntent.CALORIES, c.detectIntent("هل أزيد سعراتي؟"))
        assertEquals(CoachIntent.FAT_GAIN, c.detectIntent("هل أكسب دهونًا أكثر من اللازم؟"))
        assertEquals(CoachIntent.PLATEAU, c.detectIntent("ليش ما يزيد وزني في البنش برس؟"))
        assertEquals(CoachIntent.NEW_PROGRAM, c.detectIntent("أنشئ لي برنامج بناء عضلات جديد لمدة 12 أسبوعًا يناسب جدولي."))
        val before = com.myform.ai.domain.i18n.I18n.language
        try {
            com.myform.ai.domain.i18n.I18n.language = com.myform.ai.domain.i18n.AppLanguage.ARABIC
            val text = c.answer("أي وزن أستخدم اليوم؟", snap).text
            assertTrue(text, text.any { it in '\u0600'..'\u06FF' })
            assertTrue(text, text.contains("10"))
        } finally {
            com.myform.ai.domain.i18n.I18n.language = before
        }
    }
}
