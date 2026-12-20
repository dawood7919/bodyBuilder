package com.myform.ai

import com.myform.ai.domain.energy.CalorieAdjustment
import com.myform.ai.domain.model.GoalType
import com.myform.ai.ui.settings.GoalsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ViewModelTest {
    private lateinit var env: TestEnv

    @Before fun setUp() { Dispatchers.setMain(UnconfinedTestDispatcher()); env = TestEnv("vm") }
    @After fun tearDown() { env.close(); Dispatchers.resetMain() }

    /** Waits for work that a ViewModel started on Room's background executors. */
    private fun eventually(timeoutMs: Long = 5_000, check: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (!check()) {
            check(System.currentTimeMillis() < end) { "Condition not met within $timeoutMs ms" }
            Thread.sleep(20)
        }
    }

    @Test
    fun `adaptive review refuses to change calories without enough data`() {
        runBlocking { env.onboard() }
        val vm = GoalsViewModel(env.profiles, env.clock)
        vm.runReview()
        eventually { vm.review.value != null }
        val r = vm.review.value
        assertTrue("Got $r", r is CalorieAdjustment.InsufficientData)
        assertTrue((r as CalorieAdjustment.InsufficientData).missing.isNotEmpty())
    }

    @Test
    fun `switching to fat loss saves the goal and lowers the calorie target`() {
        runBlocking { env.onboard() }
        val before = runBlocking { env.profiles.observeTarget(env.clock.today()).first()!!.calories }
        val vm = GoalsViewModel(env.profiles, env.clock)
        vm.saveGoal(GoalType.CUT, 64.0, -0.3)
        eventually { runBlocking { env.profiles.activeGoal.first()?.goalType == GoalType.CUT } }
        eventually { runBlocking { env.profiles.observeTarget(env.clock.today()).first()!!.calories < before } }
        assertEquals(-0.3, runBlocking { env.profiles.activeGoal.first()!!.weeklyRateKg!! }, 0.0)
    }

    @Test
    fun `failures become a readable message instead of a crash`() {
        // No profile exists, so saving a goal must fail gracefully.
        val vm = GoalsViewModel(env.profiles, env.clock)
        vm.saveGoal(GoalType.CUT, null, null)
        eventually { vm.message.value != null }
        assertEquals("No active profile", vm.message.value)
    }
}
