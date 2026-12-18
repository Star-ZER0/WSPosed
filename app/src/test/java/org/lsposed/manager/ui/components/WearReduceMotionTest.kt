package org.lsposed.manager.ui.components

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w192dp-h192dp-notround-watch-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WearReduceMotionTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun squareThumbSnaps() = checkThumb(reduced = true)
    @Test fun squareThumbNormallyAnimates() = checkThumb(reduced = false)

    private fun checkThumb(reduced: Boolean) {
        var count by mutableIntStateOf(6)
        lateinit var state: TransformingLazyColumnState
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            controller.setup().get().setContent {
                CompositionLocalProvider(LocalReduceMotion provides reduced) {
                    state = rememberTransformingLazyColumnState()
                    TransformingLazyColumn(state = state) {
                        items(count) { Box(Modifier.fillMaxWidth().height(48.dp)) }
                    }
                    WearScrollIndicator(state)
                }
            }
            fun frame() = compose.onRoot().captureToImage().asAndroidBitmap()
            compose.waitForIdle()
            compose.mainClock.autoAdvance = false
            fun checkChange(change: () -> Unit) {
                val before = frame()
                compose.runOnIdle(change)
                // Let Android lay out and draw the lazy column between Compose frames.
                val frames = List(6) {
                    compose.mainClock.advanceTimeByFrame()
                    frame()
                }
                compose.mainClock.advanceTimeBy(1000)
                val settled = frame()
                assertFalse(before.sameAs(settled))
                assertEquals(reduced, frames[3].sameAs(settled))
                assertEquals(reduced, frames.all { it.sameAs(before) || it.sameAs(settled) })
            }
            checkChange { count = 20 }
            checkChange { state.dispatchRawDelta(360f) }
        }
    }

    @Test fun reducedSwipeSnaps() = checkSwipe(reduced = true)
    @Test fun ordinarySwipeAnimates() = checkSwipe(reduced = false)

    private fun checkSwipe(reduced: Boolean) {
        var scrolling by mutableStateOf(false)
        var clicks = 0
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            controller.setup().get().setContent {
                AppScaffold {
                    CompositionLocalProvider(LocalReduceMotion provides reduced) {
                        WearList { spec ->
                            item {
                                WearModuleSwipeActions(spec, scrolling, "action", { clicks++ }) {
                                    Box(Modifier.fillMaxWidth().height(48.dp).testTag("row"))
                                }
                            }
                        }
                    }
                }
            }
            val row = compose.onNodeWithTag("row")
            fun right() = row.fetchSemanticsNode().boundsInRoot.right
            val covered = right()
            compose.mainClock.autoAdvance = false
            fun swipe(dx: Float) = row.performTouchInput {
                down(center)
                moveBy(Offset(dx, 0f))
                up()
            }
            fun checkTransition(change: () -> Unit): Float {
                val before = right()
                change()
                val frames = List(6) {
                    compose.mainClock.advanceTimeByFrame()
                    right()
                }
                compose.mainClock.advanceTimeBy(1000)
                val settled = right()
                assertTrue(before != settled)
                assertEquals(reduced, frames[2] == settled)
                assertEquals(reduced, frames.all { it == before || it == settled })
                return settled
            }
            swipe(-1f)
            compose.mainClock.advanceTimeBy(500)
            assertEquals(covered, right(), 0f)
            assertTrue(checkTransition { swipe(-32f) } < covered)
            assertEquals(covered, checkTransition { swipe(32f) }, 0f)
            checkTransition { swipe(-32f) }
            assertEquals(covered, checkTransition { scrolling = true }, 0f)
            scrolling = false
            compose.mainClock.advanceTimeByFrame()
            checkTransition { swipe(-32f) }
            assertEquals(0, clicks)
            assertEquals(covered, checkTransition { compose.onNodeWithContentDescription("action").performClick() }, 0f)
            assertEquals(1, clicks)
        }
    }
}
