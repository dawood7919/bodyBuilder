package com.myform.ai

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.myform.ai.ui.progress.WeightDialog
import com.myform.ai.ui.theme.MyFormTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ComposeUiTest {
    @get:Rule val compose = createComposeRule()

    @org.junit.Before fun english() = useEnglish()

    @Test
    fun `weight dialog only saves plausible values`() {
        var saved: Double? = null
        compose.setContent { MyFormTheme { WeightDialog(current = 67.5, onDismiss = {}, onSave = { saved = it }) } }

        compose.onNodeWithText("Save").assertIsEnabled()
        compose.onNodeWithText("67.5").performTextReplacement("12")
        compose.onNodeWithText("Save").assertIsNotEnabled()
        compose.onNodeWithText("12").performTextReplacement("68,2")
        compose.onNodeWithText("Save").assertIsEnabled().performClick()
        assertEquals(68.2, saved!!, 0.001)
    }
}
