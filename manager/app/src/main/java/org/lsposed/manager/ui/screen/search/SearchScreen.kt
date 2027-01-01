// Adapted from BakaSU Wear's WearSearchPage and WearSearchViewModel (GPL-3.0), Hanhan_awa.
package org.lsposed.manager.ui.screen.search

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import org.json.JSONArray
import org.lsposed.manager.R
import org.lsposed.manager.ui.component.WearSearchPage
import org.lsposed.manager.ui.component.uiStrings
import org.lsposed.manager.ui.navigation.SearchTarget
import org.lsposed.manager.ui.navigation.WearRoute

@Composable
internal fun SearchScreen(request: WearRoute.SearchInput, back: () -> Unit, onSubmit: (WearRoute.SearchResults) -> Unit) {
    val s = uiStrings()
    val target = request.target
    val title = s(
        when (target) {
            SearchTarget.Modules -> R.string.ui_search_modules
            SearchTarget.Repository -> R.string.ui_search_repository
            SearchTarget.Logs -> R.string.ui_search_logs
            is SearchTarget.Scope -> R.string.ui_search_apps
        },
    )
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("wear_search_history", Context.MODE_PRIVATE) }
    val historyScope = remember(target) {
        when (target) {
            SearchTarget.Modules -> "modules"
            SearchTarget.Logs -> "logs"
            SearchTarget.Repository -> "repository:default"
            is SearchTarget.Scope -> "scope:${target.packageName}:${target.userId}"
        }
    }
    var history by remember(historyScope) {
        val saved = runCatching { JSONArray(preferences.getString(historyScope, "[]")) }.getOrDefault(JSONArray())
        mutableStateOf(
            buildList {
                for (index in 0 until saved.length()) saved.optString(index).trim().takeIf(String::isNotEmpty)?.let(::add)
            }.distinct().take(10),
        )
    }
    fun updateHistory(values: List<String>) {
        history = values
        preferences.edit { putString(historyScope, JSONArray(values).toString()) }
    }
    WearSearchPage(
        title = title,
        initialQuery = request.query,
        history = history,
        back = back,
        onRemove = { updateHistory(history - it) },
        onSubmit = { term ->
            updateHistory((listOf(term) + history).distinct().take(10))
            onSubmit(WearRoute.SearchResults(request.copy(query = term)))
        },
    )
}
