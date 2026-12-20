// Adapted from BakaSU Wear's WearSearchPage and WearSearchViewModel (GPL-3.0), Hanhan_awa.
package org.lsposed.manager.ui.components

import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.compose.foundation.shape.CircleShape
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.CompactButtonDefaults
import androidx.wear.compose.material3.FilledIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import org.lsposed.manager.R

@Composable
internal fun WearSearchPage(
    title: String,
    initialQuery: String,
    history: List<String>,
    back: () -> Unit,
    onRemove: (String) -> Unit,
    onSubmit: (String) -> Unit,
    advancedContent: (TransformingLazyColumnScope.(TransformationSpec) -> Unit)?,
) {
    val s = uiStrings()
    val query = rememberTextFieldState(initialQuery)
    var advanced by rememberSaveable { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    fun submit(value: String) {
        val term = value.trim()
        if (term.isEmpty()) return
        keyboard?.hide()
        focus.clearFocus()
        onSubmit(term)
    }
    val listState = rememberTransformingLazyColumnState()
    val reduceMotion = LocalReduceMotion.current
    val isScrolling = remember(listState) { { listState.isScrollInProgress } }
    Box(Modifier.imePadding()) {
        WearList(pageTitle = title, onBack = back, listState = listState) { spec ->
            item("input", contentType = "search-input") {
                WearScaledItem(spec) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        BasicTextField(
                            state = query, lineLimits = TextFieldLineLimits.SingleLine,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            onKeyboardAction = { submit(query.text.toString()) },
                            modifier = Modifier.weight(1f).heightIn(min = ButtonDefaults.Height)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)
                                .padding(horizontal = 16.dp, vertical = 12.dp).semantics { contentDescription = title },
                            decorator = { field ->
                                Box(contentAlignment = Alignment.CenterStart) {
                                    if (query.text.isEmpty()) Text(s(R.string.ui_search_input), color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    field()
                                }
                            },
                        )
                        FilledIconButton(
                            onClick = { submit(query.text.toString()) },
                            enabled = query.text.isNotBlank(),
                            shapes = IconButtonDefaults.animatedShapes(),
                            modifier = Modifier.size(ButtonDefaults.Height),
                        ) {
                            Icon(Icons.Rounded.Search, contentDescription = title)
                        }
                    }
                }
            }
            if (advancedContent != null) item("advanced", contentType = "action") {
                CompactButton(
                    onClick = { advanced = !advanced },
                    colors = if (advanced) ButtonDefaults.filledTonalButtonColors() else ButtonDefaults.outlinedButtonColors(),
                    border = if (advanced) null else ButtonDefaults.outlinedButtonBorder(enabled = true),
                    modifier = Modifier
                        .transformedHeight(this, spec)
                        .minimumVerticalContentPadding(CompactButtonDefaults.minimumVerticalListContentPadding),
                    transformation = SurfaceTransformation(spec),
                    icon = {
                        Icon(
                            Icons.Rounded.Tune,
                            contentDescription = null,
                            modifier = Modifier.size(CompactButtonDefaults.ExtraSmallIconSize),
                        )
                    },
                    label = { Text(s(R.string.ui_search_advanced), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
            if (advanced) advancedContent?.invoke(this, spec)
            item("history", contentType = "section-header") { WearSectionHeader(spec, s(R.string.ui_search_history)) }
            if (history.isEmpty()) item("empty", contentType = "empty") {
                WearEmptyState(spec, Icons.Rounded.History, s(R.string.ui_search_empty))
            }
            items(history, key = { "history:$it" }, contentType = { "history-item" }) { previous ->
                WearModuleSwipeActions(
                    spec, isScrolling, s(R.string.ui_delete_history),
                    { onRemove(previous) }, destructive = true,
                    modifier = if (reduceMotion) Modifier
                        else Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null),
                ) {
                    WearActionButton(Icons.Rounded.History, previous, { submit(previous) })
                }
            }
        }
    }
}
