package com.rcst20.currentmusic.engine

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Runs without actual VOD endpoints; exercises the production toolbar and padding bridge. */
@RunWith(AndroidJUnit4::class)
class CtCategoryTopBarTest {
    @get:Rule val compose = createComposeRule()

    @Test fun categoryControlsAreMeasuredWithTheTopBarAndRemainClickableAfterScrolling() {
        compose.setContent {
            CtTheme(Light) {
                var selected by remember { mutableStateOf(false) }
                val scroll = rememberCtNavigationScrollBehavior(reducedMotion = true)
                CtNavigationScaffold(
                    scrollBehavior = scroll,
                    topBar = { backdrop ->
                        CtLargePageBar(
                            title = "分类",
                            scrollBehavior = scroll,
                            backdrop = backdrop,
                            bottomContent = {
                                Box(Modifier.fillMaxWidth().height(56.dp).testTag("category-header"),
                                    contentAlignment = Alignment.Center) {
                                    TextButton(onClick = { selected = !selected },
                                        modifier = Modifier.testTag("category-action")) {
                                        Text(if (selected) "电影" else "全部分类")
                                    }
                                }
                            }
                        )
                    },
                ) {
                    LazyColumn(Modifier.fillMaxSize().testTag("category-list"),
                        contentPadding = shellContentPadding(extraBottom = 0.dp)) {
                        items((0 until 40).toList()) { index ->
                            Box(Modifier.fillMaxWidth().height(92.dp).testTag("category-row-$index")) {
                                Text("海报 $index")
                            }
                        }
                    }
                }
            }
        }
        val header = compose.onNodeWithTag("category-header", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val first = compose.onNodeWithTag("category-row-0", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("The first poster must start below the measured category controls.",
            first.top >= header.bottom - 1f)

        compose.onNodeWithTag("category-list").performTouchInput { swipeUp() }
        compose.onNodeWithTag("category-header", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("category-action").assertIsDisplayed().performClick()
        compose.onNodeWithText("电影").assertIsDisplayed()
    }
}
