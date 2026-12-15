package org.lsposed.manager.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ScopeEditsTest {
    private val owner = AppKey("target", 0)
    private val work = AppKey("target", 10)
    private val module = ModuleEntry("module", "Module", "1", 1, 0, true, false)

    @Test
    fun rapidWritesKeepBothUsersAcrossRefreshAndCompletion() {
        val edits = ScopeEdits()
        val first = edits.enqueue(module, setOf(owner))
        val optimistic = edits.project(listOf(module)).single()
        val second = edits.enqueue(optimistic, optimistic.scope + work)
        assertEquals(setOf(owner, work), edits.refresh(listOf(module)).single().scope)
        edits.complete(first, true)
        assertEquals(setOf(owner, work), edits.project(listOf(module)).single().scope)
        edits.complete(second, true)
        assertEquals(setOf(owner, work), edits.project(listOf(module)).single().scope)
    }

    @Test
    fun failedWriteOnlyRollsBackItsKeysAndPreservesLaterIntent() {
        val edits = ScopeEdits()
        val first = edits.enqueue(module, setOf(owner))
        val second = edits.enqueue(edits.project(listOf(module)).single(), setOf(owner, work))
        edits.complete(first, false)
        assertEquals(setOf(work), edits.project(listOf(module)).single().scope)
        edits.complete(second, true)
        assertEquals(setOf(work), edits.project(listOf(module)).single().scope)
    }

    @Test
    fun failedRemovalCannotOverrideNewerRecheckOfSameKey() {
        val edits = ScopeEdits()
        val initial = module.copy(scope = setOf(owner, work))
        val removal = edits.enqueue(initial, setOf(work))
        val recheck = edits.enqueue(edits.project(listOf(initial)).single(), setOf(owner, work))
        edits.complete(removal, false)
        assertEquals(setOf(owner, work), edits.project(listOf(initial)).single().scope)
        edits.complete(recheck, true)
        assertEquals(setOf(owner, work), edits.project(listOf(initial)).single().scope)
    }
}
