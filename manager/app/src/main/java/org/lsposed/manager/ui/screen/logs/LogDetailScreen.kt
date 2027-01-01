package org.lsposed.manager.ui.screen.logs

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.FontFamily
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import org.lsposed.manager.R
import org.lsposed.manager.data.model.ManagerState
import org.lsposed.manager.ui.component.WearEmptyState
import org.lsposed.manager.ui.component.WearInfoCard
import org.lsposed.manager.ui.component.WearList
import org.lsposed.manager.ui.component.WearPageHeader
import org.lsposed.manager.ui.component.uiStrings

@Composable
internal fun LogDetailScreen(state: ManagerState, key: String, onBack: () -> Unit) {
    val entry = remember(state.logText, state.logVerbose, key) {
        parseLogEntries(state.logText, state.logVerbose).asReversed().firstOrNull { it.key == key }
    }
    WearList(onBack = onBack) { spec ->
        if (entry == null) {
            item { WearEmptyState(spec, Icons.AutoMirrored.Rounded.Article, uiStrings()(R.string.ui_log_empty)) }
            return@WearList
        }
        item { WearPageHeader(spec, entry.frame?.target ?: entry.title) }
        item {
            WearInfoCard(spec) {
                Text(entry.line, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            }
        }
    }
}
