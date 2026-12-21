package com.myform.ai

import com.myform.ai.domain.i18n.AppLanguage
import com.myform.ai.domain.i18n.I18n
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ArabicCatalogTest {
    private val env = TestEnv("arabic")
    @After fun tearDown() { env.close(); useEnglish() }

    private fun String.isArabic() = any { it in '\u0600'..'\u06FF' }

    @Test
    fun `arabic catalog translates the essential exercises and foods, english search still works`() = runTest {
        I18n.language = AppLanguage.ARABIC
        env.seeder.ensureSeeded()
        val dao = env.db.exerciseDao()
        val curated = dao.all().filter { it.isCurated }
        assertEquals(73, curated.size)
        assertTrue(curated.all { it.name.isArabic() && it.instructions.all { s -> s.isArabic() } })
        // The other exercises keep their English source text.
        assertTrue(dao.all().filter { !it.isCurated }.all { !it.name.isArabic() })

        val rice = env.db.nutritionDao().search("rice").first()
        assertTrue("English words still find built-in foods", rice.isNotEmpty())
        assertTrue(rice.first().name.isArabic())

        // Switching back to English rewrites the built-in rows.
        I18n.language = AppLanguage.ENGLISH
        env.seeder.refresh()
        assertEquals("Barbell Squat", dao.get("Barbell_Squat")!!.name)
    }
}
