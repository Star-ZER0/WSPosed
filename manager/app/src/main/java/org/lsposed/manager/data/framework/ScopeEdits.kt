package org.lsposed.manager.data.framework

import org.lsposed.manager.data.model.AppKey
import org.lsposed.manager.data.model.ModuleEntry

internal class ScopeEdits {
    internal class Edit(val packageName: String, val additions: Set<AppKey>, val removals: Set<AppKey>)

    private val pending = mutableListOf<Edit>()
    private val confirmed = mutableMapOf<String, Set<AppKey>>()

    @Synchronized
    fun enqueue(module: ModuleEntry, scope: Set<AppKey>): Edit {
        confirmed.putIfAbsent(module.packageName, module.scope)
        return Edit(module.packageName, scope - module.scope, module.scope - scope).also { pending.add(it) }
    }

    @Synchronized
    fun complete(edit: Edit, success: Boolean) {
        if (success) confirmed[edit.packageName] = apply(confirmed.getValue(edit.packageName), edit)
        pending.remove(edit)
    }

    @Synchronized
    fun refresh(modules: List<ModuleEntry>): List<ModuleEntry> {
        modules.forEach { confirmed[it.packageName] = it.scope }
        return project(modules)
    }

    @Synchronized
    fun project(modules: List<ModuleEntry>): List<ModuleEntry> = modules.map { module ->
        val scope = pending.filter { it.packageName == module.packageName }
            .fold(confirmed[module.packageName] ?: module.scope) { scope, edit -> apply(scope, edit) }
        module.copy(scope = scope)
    }

    private fun apply(scope: Set<AppKey>, edit: Edit) = (scope + edit.additions) - edit.removals
}
