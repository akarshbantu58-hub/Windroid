package com.example

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.ui.WindroidViewModel
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WindroidComposeUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `navigation across all five screens and virtual keyboard interaction work`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val fwDir = File(app.filesDir, "firmware").apply { mkdirs() }
        val codeFile = File(fwDir, "OVMF_CODE.fd")
        val varsFile = File(fwDir, "OVMF_VARS.fd")
        val createdCode = !codeFile.exists()
        val createdVars = !varsFile.exists()
        if (createdCode || createdVars) {
            val dummyFw = ByteArray(256 * 1024).also {
                "_FVH".toByteArray().copyInto(it, destinationOffset = 0x28)
            }
            if (createdCode) codeFile.writeBytes(dummyFw)
            if (createdVars) varsFile.writeBytes(dummyFw)
        }

        try {
            val vm = WindroidViewModel(app)

            composeRule.setContent {
                WindroidCompanionApp(viewModel = vm)
            }
            composeRule.waitForIdle()

            // Dashboard visible
            composeRule.onNodeWithText("WINDROID-11").assertIsDisplayed()
            composeRule.onNodeWithTag("dashboard_start_vm_button").assertIsDisplayed()

            // Navigate to VM screen and press Start -> honestly records error instead of faking boot
            composeRule.onNodeWithTag("nav_vm").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("vm_start_button").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000L) {
                composeRule
                    .onAllNodesWithText("ERR_NATIVE_ENGINE_MISSING: Startup Blocked")
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            composeRule.onNodeWithText("ERR_NATIVE_ENGINE_MISSING: Startup Blocked").assertIsDisplayed()

            // Navigate to Display screen -> shows disconnected state & virtual keyboard works
            composeRule.onNodeWithTag("nav_display").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Guest Display Disconnected").assertIsDisplayed()
            composeRule.onNodeWithTag("key_ctrl").performScrollTo().performClick()
            composeRule.onNodeWithTag("key_esc").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Input Bridge: Captured Ctrl+Esc (not sent: ERR_DISPLAY_DISCONNECTED).")
                .performScrollTo()
                .assertIsDisplayed()

            // Navigate to Settings screen and scroll LazyColumn to Appearance & Maintenance + Developer
            composeRule.onNodeWithTag("nav_settings").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("settings_list")
                .performScrollToNode(hasTestTag("settings_theme_light"))
            composeRule.onNodeWithTag("settings_theme_light").performScrollTo().performClick()
            composeRule.onNodeWithTag("settings_theme_dark").performScrollTo().performClick()
            composeRule.onNodeWithTag("settings_list")
                .performScrollToNode(hasTestTag("settings_developer_instagram_button"))
            composeRule.onNodeWithTag("settings_developer_instagram_button").performScrollTo().assertIsDisplayed()

            // Navigate to Diagnostics screen
            composeRule.onNodeWithTag("nav_diagnostics").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("diagnostics_copy_report_button").performScrollTo().assertIsDisplayed()
        } finally {
            if (createdCode) codeFile.delete()
            if (createdVars) varsFile.delete()
        }
    }
}
