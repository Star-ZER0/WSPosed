// Adapted from BakaSU Wear (GPL-3.0), Hanhan_awa.
package org.lsposed.manager.ui.components

import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope
import androidx.wear.compose.navigation3.SwipeDismissableSceneStrategy

internal class WearOperationsSceneStrategy<T : Any>(val isUserSwipeEnabled: Boolean) : SceneStrategy<T> {
    private val delegate = SwipeDismissableSceneStrategy<T>(isUserSwipeEnabled)

    override fun SceneStrategyScope<T>.calculateScene(entries: List<NavEntry<T>>): Scene<T>? =
        with(delegate) { calculateScene(entries) }?.let { WearOperationsScene(it, isUserSwipeEnabled) }
}

private data class WearOperationsScene<T : Any>(val delegate: Scene<T>, val isUserSwipeEnabled: Boolean) : Scene<T> by delegate
