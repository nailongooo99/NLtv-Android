package com.rcst20.currentmusic.engine

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NLtvSmokeTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun launchesWithoutCurrentAccountAndOpensLocalSettings() {
        val updater = (compose.activity.application as EngineApplication).versionUpdate
        compose.waitUntil(timeoutMillis = 30_000) { updater.gate.value !is CtVersionGate.Checking }
        compose.onNodeWithText("NLtv").assertIsDisplayed()
        when (updater.gate.value) {
            is CtVersionGate.Required -> {
                compose.onNodeWithText("在线立即更新").assertIsDisplayed()
                compose.onNodeWithText("收藏").assertDoesNotExist()
                return
            }
            is CtVersionGate.Unavailable -> {
                compose.onNodeWithText("无法检查版本").assertIsDisplayed()
                compose.onNodeWithText("收藏").assertDoesNotExist()
                return
            }
            else -> Unit
        }
        compose.onNodeWithText("收藏").assertIsDisplayed()
        compose.onNodeWithContentDescription("设置").performClick()
        compose.onNodeWithText("播放与内容").assertExists()
        compose.onNodeWithText("关于与更新").assertDoesNotExist()
        compose.onNodeWithText("账号与同步").assertDoesNotExist()
        compose.onNodeWithContentDescription("返回").performClick()
        compose.onNodeWithText("NLtv").assertIsDisplayed()
    }
}
