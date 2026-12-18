package org.lsposed.manager.ui.components

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.Modifier
import androidx.wear.compose.foundation.pager.PagerState
import androidx.wear.compose.material3.AppScaffold
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w240dp-h240dp-watch-mdpi")
class WearPagerHintTest {
    @Test
    fun replacingAnEntryKeepsTheNewOwnersLivePullAndMenu() {
        val registry = WearHintRegistry()
        var pull = 0f
        val old = WearHintEntry({ 0f }, { 0f }, { false })
        val current = WearHintEntry({ 1f }, { pull }, { pull == 1f })
        registry.register("scope", old)
        registry.register("scope", current)
        registry.release("scope", old)
        pull = .4f
        assertEquals(.4f, registry["scope"]!!.pull(), 0f)
        assertEquals(false, registry["scope"]!!.menuOpen())
        pull = 1f
        assertEquals(true, registry["scope"]!!.menuOpen())
        assertEquals(null, registry["logs"])
        registry.release("scope", current)
        assertEquals(null, registry["scope"])
    }
    @Test
    fun switchingActivePageKeepsSharedHintSteadyAndReversingTracksTheSwipe() {
        val menus = List(4) { WearOperationsState() }
        val pager = PagerState(currentPage = 1) { menus.size }
        val hint = derivedStateOf { pager.interpolateHint(menus) { it.hintTarget } }
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            controller.setup().get().setContent {
                AppScaffold {
                    WearHorizontalPager(pager, Modifier.fillMaxSize()) { page ->
                        WearOperationsHost(
                            menuKey = "page:$page", menuOpen = false, menuActive = false, menuContent = {},
                            presentation = menus[page],
                        ) {
                            val hasMenu = page == 1 || page == 2
                            WearList(onOpenPanel = if (hasMenu) ({}) else null, hasOperationsPanel = hasMenu) {}
                        }
                    }
                }
            }
            val main = shadowOf(Looper.getMainLooper())
            main.idleFor(Duration.ofMillis(300))
            val width = pager.layoutInfo.pageSize.toFloat()
            check(width > 0f)
            fun dragBy(pages: Float, expected: Float) {
                pager.dispatchRawDelta(width * pages)
                main.idleFor(Duration.ofMillis(32))
                assertEquals(expected, hint.value, 0.01f)
            }
            assertEquals(1f, hint.value, 0f)
            dragBy(.4f, 1f)
            dragBy(.2f, 1f)
            assertEquals(2, pager.currentPage)
            dragBy(-.2f, 1f)
            assertEquals(1, pager.currentPage)
            dragBy(.6f, 1f)
            dragBy(.4f, .6f)
            dragBy(.2f, .4f)
            dragBy(-.4f, .8f)
            dragBy(-.2f, 1f)
        }
    }
    @Test
    fun inactiveOwnerCannotHideTheActivePagesHint() {
        val hint = WearOperationsHintState()
        val outgoing = Any()
        val active = Any()
        hint.publish(outgoing, true, true, false, true, "outgoing")
        hint.publish(active, true, true, false, true, "active")
        hint.publish(outgoing, true, false, false, false, "outgoing")
        assertEquals(true, hint.visible)
        assertEquals("active", hint.title)
        hint.clear(outgoing)
        assertEquals(true, hint.visible)
        hint.publish(active, true, true, true, true, "active")
        assertEquals(false, hint.visible)
        hint.publish(active, false, true, false, true, "active")
        assertEquals(false, hint.visible)
        hint.publish(active, true, false, false, true, "active")
        assertEquals(false, hint.visible)
    }

}
