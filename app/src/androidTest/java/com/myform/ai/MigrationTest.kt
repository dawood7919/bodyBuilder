package com.myform.ai

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.myform.ai.data.local.MyFormDatabase
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Runs every registered migration from each exported version on a real device and validates the result. */
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), MyFormDatabase::class.java)

    @Test
    fun migrateFromEveryVersion() {
        for (from in 1 until MyFormDatabase.VERSION + 1) {
            val name = "migration-$from.db"
            helper.createDatabase(name, from).close()
            helper.runMigrationsAndValidate(name, MyFormDatabase.VERSION, true, *MyFormDatabase.MIGRATIONS).close()
        }
    }
}
