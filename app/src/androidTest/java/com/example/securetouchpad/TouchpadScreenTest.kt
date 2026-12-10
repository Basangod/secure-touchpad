package com.example.securetouchpad

import android.Manifest
import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.rule.GrantPermissionRule
import org.junit.Rule
import org.junit.Test

class TouchpadScreenTest {

    @get:Rule(order = 0)
    val permissionRule: GrantPermissionRule = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        GrantPermissionRule.grant(
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.BLUETOOTH_ADVERTISE
        )
    } else {
        GrantPermissionRule.grant()
    }

    @get:Rule(order = 1)
    val composeTestRule = createComposeRule()

    @Test
    fun touchpadScreen_rendersControlsAndTouchSurface() {
        composeTestRule.setContent {
            TouchpadScreen()
        }

        // Wait for Compose UI to finish rendering
        composeTestRule.waitForIdle()

        // Verify header and initial off state
        composeTestRule.onNodeWithText("Laptop Touchpad Mode").assertIsDisplayed()
        composeTestRule.onNodeWithText("Off (Normal Bluetooth Mode)").assertIsDisplayed()

        // Verify switch starts unchecked
        composeTestRule.onNodeWithTag("power_switch").assertIsOff()

        // Verify gesture area is displayed and accepts touch gestures
        composeTestRule.onNodeWithTag("touchpad_surface")
            .assertIsDisplayed()
            .performTouchInput {
                swipeRight()
                click()
            }
    }
}