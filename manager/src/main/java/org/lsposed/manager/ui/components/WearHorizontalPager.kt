// Adapted from BakaSU Wear (GPL-3.0), for Wear LSPosed.
package org.lsposed.manager.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.graphicsLayer
import androidx.wear.compose.material3.HorizontalPagerScaffold
import androidx.wear.compose.material3.PagerScaffoldDefaults
import androidx.compose.foundation.gestures.TargetedFlingBehavior
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.wear.compose.foundation.pager.HorizontalPager
import androidx.wear.compose.foundation.pager.PagerDefaults
import androidx.wear.compose.foundation.pager.PagerScope
import androidx.wear.compose.foundation.pager.PagerState

/** The Wear pager entry point; it keeps the library's edge gesture arbitration and active-page handling. */
@Composable
fun WearHorizontalPager(
    state: PagerState,
    modifier: Modifier = Modifier,
    key: ((Int) -> Any)? = null,
    flingBehavior: TargetedFlingBehavior = PagerDefaults.snapFlingBehavior(state),
    pageContent: @Composable PagerScope.(Int) -> Unit,
) {
    HorizontalPager(
        state = state,
        modifier = modifier,
        key = key,
        flingBehavior = flingBehavior,
        rotaryScrollableBehavior = null,
        content = pageContent,
    )
}

@Composable
internal fun <T : Any> WearHorizontalPager(
    state: PagerState,
    pages: List<T>,
    pull: () -> Float,
    content: @Composable (T) -> Unit,
) {
    HorizontalPagerScaffold(
        pagerState = state,
        pageIndicator = {
            Box(Modifier.graphicsLayer { alpha = 1f - pull().coerceIn(0f, 1f) }) {
                WearHorizontalPageIndicator(state)
            }
        },
    ) {
        WearHorizontalPager(
            state = state,
            modifier = Modifier.fillMaxSize(),
            key = { pages[it] },
            flingBehavior = PagerScaffoldDefaults.snapWithSpringFlingBehavior(state),
        ) { page ->
            WearAnimatedPage(pageIndex = page, pagerState = state) { content(pages[page]) }
        }
    }
}
