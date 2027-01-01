// Adapted from BakaSU WearDocumentPage and WearDocumentTheme (GPL-3.0), 826956800.
package org.lsposed.manager.ui.component

import android.app.Application
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import androidx.wear.compose.material3.lazy.TransformationSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.lsposed.manager.R
import org.lsposed.manager.data.download.DownloadRepository
import org.lsposed.manager.data.model.RepoModule
import org.lsposed.manager.data.repository.ModuleRepository
import org.lsposed.manager.ui.component.markdown.DocumentContentState
import org.lsposed.manager.ui.component.markdown.LocalDocumentRepository
import org.lsposed.manager.ui.component.markdown.NativeDocument
import org.lsposed.manager.ui.component.markdown.parseDocument
import org.lsposed.manager.ui.component.markdown.rememberDocumentRenderer

@Composable
internal fun rememberWearDocumentContent(
    module: RepoModule?,
    list: TransformingLazyColumnState,
    openLink: (String) -> Unit,
): TransformingLazyColumnScope.(TransformationSpec) -> Unit {
    val empty: TransformingLazyColumnScope.(TransformationSpec) -> Unit = { spec ->
        item { WearEmptyState(spec, Icons.Rounded.Description, uiStrings()(R.string.ui_no_readme)) }
    }
    if (module == null || module.readme.isBlank()) return empty
    var parsed by remember(module.readme, module.readmeHtml, module.readmeUrl) { mutableStateOf<NativeDocument?>(null) }
    LaunchedEffect(module.readme, module.readmeHtml, module.readmeUrl) {
        parsed = withContext(Dispatchers.Default) { parseDocument(module) }
    }
    val document = parsed ?: return { item { WearLoadingIndicator() } }
    if (document.lazyItems.isEmpty()) return empty
    val renderer = rememberDocumentRenderer(document, module.readmeUrl.ifBlank { null }, openLink) { destination ->
        // WearList inserts one title before the lazy document.
        list.scrollToItem(document.itemIndexFor(destination) + 1)
    }
    val content = remember(document, renderer, LocalDensity.current) { DocumentContentState(document, renderer) }
    val context = LocalContext.current
    val repository = remember(context) {
        (context.applicationContext as? Application)?.let { DownloadRepository.get(it).repository }
            ?: ModuleRepository(context)
    }
    return { spec ->
        items(content.itemCount, key = { "readme:$it" }, contentType = { "readme-block" }) { index ->
            WearScaledItem(spec) {
                CompositionLocalProvider(LocalDocumentRepository provides repository) {
                    content.Item(index)
                }
            }
        }
    }
}
