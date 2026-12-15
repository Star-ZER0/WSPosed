// Adapted from BakaSU Wear's WearSearchPage and WearSearchViewModel (GPL-3.0), Hanhan_awa.
package org.lsposed.manager.ui.screens

import android.content.Context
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.navigation3.runtime.NavKey
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import kotlinx.serialization.Serializable
import org.json.JSONArray
import org.lsposed.manager.R
import org.lsposed.manager.ui.Destination
import org.lsposed.manager.ui.components.WearListScreen
import org.lsposed.manager.ui.components.uiStrings

@Serializable
internal data class SearchInput(
    val target: Destination,
    val query: String = "",
    val user: Int = 0,
    val system: Boolean = false,
    val games: Boolean = true,
    val modules: Boolean = true,
    val repositorySort: RepositorySort = RepositorySort.UPDATED,
    val level: String = "",
    val order: Int = R.string.ui_sort_label,
    val reverse: Boolean = false,
) : NavKey

@Serializable
internal data class SearchResults(val request: SearchInput) : NavKey

@Composable
internal fun SearchScreen(request: SearchInput, back: () -> Unit, onSubmit: (SearchResults) -> Unit) {
    val s = uiStrings()
    val area = request.target.page
    val title = s(when (area) {
        "modules" -> R.string.ui_search_modules
        "repository" -> R.string.ui_search_repository
        "logs" -> R.string.ui_search_logs
        else -> R.string.ui_search_apps
    })
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("wear_search_history", Context.MODE_PRIVATE) }
    var history by remember(area) {
        val saved = JSONArray(preferences.getString(area, "[]"))
        mutableStateOf(List(saved.length()) { saved.getString(it) })
    }
    fun updateHistory(values: List<String>) {
        history = values
        preferences.edit { putString(area, JSONArray(values).toString()) }
    }
    val query = rememberTextFieldState(request.query)
    var advanced by rememberSaveable { mutableStateOf(false) }
    var repositorySort by rememberSaveable { mutableStateOf(request.repositorySort) }
    var system by rememberSaveable { mutableStateOf(request.system) }
    var modules by rememberSaveable { mutableStateOf(request.modules) }
    var games by rememberSaveable { mutableStateOf(request.games) }
    var level by rememberSaveable { mutableStateOf(request.level) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    fun submit(value: String) {
        val term = value.trim()
        if (term.isEmpty()) return
        updateHistory((listOf(term) + history).distinct().take(10))
        keyboard?.hide()
        focus.clearFocus()
        onSubmit(SearchResults(request.copy(
            query = term, repositorySort = repositorySort,
            system = system, games = games, modules = modules, level = level,
        )))
    }
    Box(Modifier.imePadding()) {
        WearListScreen(title, onBack = back) {
            centered {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicTextField(
                        state = query, lineLimits = TextFieldLineLimits.SingleLine,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        onKeyboardAction = { submit(query.text.toString()) },
                        modifier = Modifier.weight(1f).heightIn(min = ButtonDefaults.Height)
                            .background(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.shapes.large)
                            .padding(12.dp).semantics { contentDescription = title },
                        decorator = { field ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (query.text.isEmpty()) Text(s(R.string.ui_search_input), color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                field()
                            }
                        },
                    )
                    FilledTonalIconButton(onClick = { submit(query.text.toString()) }, enabled = query.text.isNotBlank(), modifier = Modifier.size(ButtonDefaults.Height)) {
                        Icon(Icons.Rounded.Search, contentDescription = title)
                    }
                }
            }
            action(s(R.string.ui_search_advanced), Icons.Rounded.Tune) { advanced = !advanced }
            if (advanced) when (area) {
                "modules" -> Unit
                "repository" -> repositorySortChoices(s, repositorySort) { repositorySort = it }
                "logs" -> segmented(listOf("", "V", "D", "I", "W", "E", "F")) { item ->
                    choice(item.ifEmpty { s(R.string.ui_all_channels) }, level == item) { level = item }
                }
                else -> {
                    toggle(s(R.string.ui_show_system), system) { system = it }
                    if (area == "scope") {
                        toggle(s(R.string.ui_show_games), games) { games = it }
                        toggle(s(R.string.ui_show_modules), modules) { modules = it }
                    }
                }
            }
            header(s(R.string.ui_search_history))
            if (history.isEmpty()) emptyState(Icons.Rounded.History, s(R.string.ui_search_empty))
            history.forEach { previous ->
                searchHistory(previous, s(R.string.ui_delete_history), { updateHistory(history - previous) }) { submit(previous) }
            }
        }
    }
}
