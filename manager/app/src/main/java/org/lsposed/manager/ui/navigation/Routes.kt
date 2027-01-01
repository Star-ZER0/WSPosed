package org.lsposed.manager.ui.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable
import org.lsposed.manager.R

@Serializable
internal enum class RepositorySort(val label: Int) {
    UPDATED(R.string.ui_recently_updated),
    NAME(R.string.ui_sort_label),
    STARS(R.string.ui_stars_first),
}

@Serializable
internal enum class RepositoryPage {
    README,
    VERSIONS,
    INFORMATION,
}

@Serializable
internal enum class SettingsPage {
    LANGUAGE,
    THEME,
    FRAMEWORK,
    NETWORK,
    BACKUP,
    SYSTEM,
    DEBUG,
}

@Serializable
internal sealed interface OperationsPage {
    @Serializable
    data object Modules : OperationsPage

    @Serializable
    data object Repository : OperationsPage

    @Serializable
    data class Scope(val packageName: String, val userId: Int) : OperationsPage

    @Serializable
    data object Logs : OperationsPage

    @Serializable
    data object GlobalScope : OperationsPage
}

@Serializable
internal sealed interface SearchTarget {
    @Serializable
    data object Modules : SearchTarget

    @Serializable
    data class Scope(val packageName: String, val userId: Int) : SearchTarget

    @Serializable
    data object Logs : SearchTarget

    @Serializable
    data object Repository : SearchTarget
}

@Serializable
internal sealed interface WearRoute : NavKey {
    @Serializable
    data object Home : WearRoute

    @Serializable
    data class Operations(val page: OperationsPage) : WearRoute

    @Serializable
    data object ModuleUsers : WearRoute

    @Serializable
    data object RepositorySortPage : WearRoute

    @Serializable
    data class Scope(val packageName: String, val userId: Int) : WearRoute

    @Serializable
    data class ScopeFilter(val packageName: String, val userId: Int) : WearRoute

    @Serializable
    data class ScopeSort(val packageName: String, val userId: Int) : WearRoute

    @Serializable
    data class ScopeActions(val packageName: String, val userId: Int) : WearRoute

    @Serializable
    data object GlobalScope : WearRoute

    @Serializable
    data object Logs : WearRoute

    @Serializable
    data object LogFilter : WearRoute

    @Serializable
    data object LogDisplay : WearRoute

    @Serializable
    data class LogDetail(val key: String) : WearRoute

    @Serializable
    data class RepositoryDetail(val packageName: String, val section: RepositoryPage? = null) : WearRoute

    @Serializable
    data object Downloads : WearRoute

    @Serializable
    data class DownloadDetail(val id: String, val live: Boolean = false) : WearRoute

    @Serializable
    data class Settings(val page: SettingsPage) : WearRoute

    @Serializable
    data object About : WearRoute

    @Serializable
    data class SearchInput(
        val target: SearchTarget,
        val query: String = "",
    ) : WearRoute

    @Serializable
    data class SearchResults(val request: SearchInput) : WearRoute
}

internal fun WearRoute.requiresFramework(): Boolean = when (this) {
    is WearRoute.Operations -> page != OperationsPage.Repository

    WearRoute.ModuleUsers,
    is WearRoute.Scope,
    is WearRoute.ScopeFilter,
    is WearRoute.ScopeSort,
    is WearRoute.ScopeActions,
    WearRoute.GlobalScope,
    WearRoute.Logs,
    WearRoute.LogFilter,
    WearRoute.LogDisplay,
    is WearRoute.LogDetail,
    -> true

    is WearRoute.Settings -> page in setOf(SettingsPage.FRAMEWORK, SettingsPage.BACKUP, SettingsPage.DEBUG)

    is WearRoute.SearchInput -> target.requiresFramework()

    is WearRoute.SearchResults -> request.target.requiresFramework()

    WearRoute.Home,
    WearRoute.RepositorySortPage,
    is WearRoute.RepositoryDetail,
    WearRoute.Downloads,
    is WearRoute.DownloadDetail,
    WearRoute.About,
    -> false
}

private fun SearchTarget.requiresFramework(): Boolean = when (this) {
    SearchTarget.Modules,
    is SearchTarget.Scope,
    SearchTarget.Logs,
    -> true

    SearchTarget.Repository -> false
}
