package org.lsposed.manager.ui.components

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.wear.compose.material3.AppScaffold
import androidx.lifecycle.ViewModelProvider
import org.lsposed.manager.data.ManagerState
import org.lsposed.manager.data.ManagerViewModel
import org.lsposed.manager.data.ModuleEntry
import org.lsposed.manager.ui.UiServices
import org.lsposed.manager.ui.screens.ModulesScreen
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.lsposed.manager.ui.theme.UiAppearance
import org.lsposed.manager.ui.theme.WearManagerTheme
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w192dp-h192dp-round-watch-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ModuleButtonTest {
    @Test
    fun shortVersionSharesSecondLineWithLegacyWarningOrModernApi() {
        val modern = render(label = "Test", api = 100)
        val name = modern.getValue("Test")
        val badge = modern.getValue("API 100")
        val version = modern.getValue("1.0")
        assertTrue(version.top >= name.bottom)
        assertTrue(badge.left > version.right && badge.center.y in version.top..version.bottom)
        assertFalse("Deprecated API" in modern)
        val legacy = render(label = "Test", api = 99)
        val warning = legacy.getValue("Deprecated API")
        assertTrue(legacy.getValue("1.0").top >= legacy.getValue("Test").bottom)
        val legacyVersion = legacy.getValue("1.0")
        assertTrue("warning=$warning version=$legacyVersion", !warning.isEmpty && warning.left > legacyVersion.right)
        assertTrue(warning.center.y in legacyVersion.top..legacyVersion.bottom)
        assertFalse("API 99" in legacy)
    }

    @Test
    @Config(qualifiers = "ru-rRU-w192dp-h192dp-round-watch-mdpi")
    fun legacyWarningUsesShortRussianLabel() {
        assertTrue("API устарел" in render(label = "Test", api = 99))
    }

    @Test
    fun largeUiKeepsTheRealModuleRowTitleBadgeAndSummarySeparate() {
        val label = "A long module name for a round watch"
        val description = "A description that scrolls past the version"
        val text = render(scale = 1.5f, label = label, description = description)
        val name = text.getValue(label)
        val badge = text.getValue("API 102")
        val subtitle = text.getValue("1.0 · $description")
        assertTrue(listOf(name, badge, subtitle).all { !it.isEmpty })
        assertFalse(name.overlaps(badge))
        assertTrue(subtitle.top >= name.bottom && badge.top >= name.bottom)
        assertFalse(subtitle.overlaps(badge))

    }

    private fun render(scale: Float = 1f, label: String, api: Int = 102, description: String = ""): Map<String, Rect> {
        // Advance marquee animations by a bounded number of frames.
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        val bounds = mutableMapOf<String, Rect>()
        fun collect(node: SemanticsNode) {
            node.config.getOrNull(SemanticsProperties.Text)?.forEach { bounds[it.text] = node.boundsInRoot }
            node.children.forEach(::collect)
        }
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            lateinit var root: RootForTest
            val activity = controller.setup().get()
            val actions = ViewModelProvider(activity)[ManagerViewModel::class.java]
            val state = ManagerState(modules = listOf(ModuleEntry("org.example.test", label, "1.0", 1, 0, true, false,
                targetApi = api, description = description)))
            activity.setContent {
                root = LocalView.current as RootForTest
                WearManagerTheme(UiAppearance(scale = scale)) {
                    AppScaffold { ModulesScreen(state, actions, UiServices({}, {}, {}, {}, {}, {}, { _, _ -> }), {}) }
                }
            }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(160))
            collect(root.semanticsOwner.unmergedRootSemanticsNode)
        }
        return bounds
    }
}
