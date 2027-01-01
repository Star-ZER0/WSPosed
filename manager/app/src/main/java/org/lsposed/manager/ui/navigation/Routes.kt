package org.lsposed.manager.ui.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable
import org.lsposed.manager.R

@Serializable
internal data class Destination(
    val page: String,
    val packageName: String = "",
    val userId: Int = 0,
    val tag: String = "",
) : NavKey

@Serializable
internal data object DownloadsRoute : NavKey

@Serializable
internal data class DownloadRoute(val id: String) : NavKey

@Serializable
internal enum class RepositorySort(val label: Int) {
    UPDATED(R.string.ui_recently_updated),
    NAME(R.string.ui_sort_label),
    STARS(R.string.ui_stars_first),
}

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
