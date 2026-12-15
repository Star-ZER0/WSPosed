package org.lsposed.manager.lint

import com.android.tools.lint.checks.infrastructure.TestFile
import com.android.tools.lint.checks.infrastructure.TestFiles.kotlin
import com.android.tools.lint.checks.infrastructure.TestLintTask.lint
import com.android.tools.lint.checks.infrastructure.TestMode
import org.junit.Test

class WearManagerLintTest {
    private val wearPager = kotlin("src/androidx/wear/compose/foundation/pager/Pager.kt", """
        package androidx.wear.compose.foundation.pager
        fun HorizontalPager() {}
    """).indented()
    private val composePager = kotlin("src/androidx/compose/foundation/pager/Pager.kt", """
        package androidx.compose.foundation.pager
        fun HorizontalPager() {}
    """).indented()
    private val chrome = kotlin("src/androidx/wear/compose/material3/Chrome.kt", """
        package androidx.wear.compose.material3
        fun HorizontalPageIndicator() {}
        fun ScrollIndicator() {}
        fun TimeText() {}
    """).indented()
    private val groups = kotlin("src/org/lsposed/manager/ui/components/Groups.kt", """
        package org.lsposed.manager.ui.components
        interface ListScope
        interface ItemScope
        fun <T> ListScope.LazySegmentedColumn(entries: List<T>, key: (T) -> Any, content: ItemScope.(T) -> Unit) {}
        fun <T> ListScope.SegmentedColumn(entries: List<T>, key: (T) -> Any, content: ItemScope.(T) -> Unit) {}
    """).indented()

    private fun checkSource(source: String, vararg stubs: TestFile) = lint()
        .allowMissingSdk()
        .testModes(TestMode.DEFAULT)
        .issues(
            WearComponentDetector.DIRECT_PAGER, WearComponentDetector.DIRECT_CHROME,
            WearMaterialDetector.ISSUE, SegmentedColumnDetector.ISSUE,
        )
        .files(*stubs, kotlin("src/Screen.kt", source).indented())
        .run()

    @Test
    fun reportsDirectCallsIncludingAliasesAndQualifiedNames() {
        checkSource("""
            package screens
            import androidx.wear.compose.foundation.pager.HorizontalPager as Pager
            import androidx.wear.compose.material3.*
            fun Screen() {
                Pager()
                androidx.compose.foundation.pager.HorizontalPager()
                HorizontalPageIndicator()
                ScrollIndicator()
                androidx.wear.compose.material3.TimeText()
            }
        """, wearPager, composePager, chrome)
            .expectErrorCount(5)
            .expectContains("Use WearHorizontalPager instead of HorizontalPager.")
            .expectContains("Use WearHorizontalPageIndicator instead of HorizontalPageIndicator.")
            .expectContains("Use WearScrollIndicator instead of ScrollIndicator.")
            .expectContains("Use WearTimeText instead of TimeText.")
    }

    @Test
    fun permitsMatchingWrappersAndUnrelatedFunctions() {
        checkSource("""
            package org.lsposed.manager.ui.components
            import androidx.wear.compose.foundation.pager.HorizontalPager
            import androidx.wear.compose.material3.*
            fun WearHorizontalPager() = HorizontalPager()
            fun WearHorizontalPageIndicator() = HorizontalPageIndicator()
            fun WearScrollIndicator() = ScrollIndicator()
            fun WearTimeText() = androidx.wear.compose.material3.TimeText()
            fun TimeText() {}
            fun Screen() { TimeText() }
        """, wearPager, chrome).expectClean()
    }

    @Test
    fun rejectsOtherDelegatesInsideComponents() {
        checkSource("""
            package org.lsposed.manager.ui.components
            fun WearHorizontalPager() = androidx.compose.foundation.pager.HorizontalPager()
            fun WearScrollIndicator() = androidx.wear.compose.material3.TimeText()
        """, composePager, chrome).expectErrorCount(2)
    }

    @Test
    fun rejectsPhoneMaterialImportsAndAllowsSharedIcons() {
        val material = kotlin("src/androidx/compose/material/Buttons.kt", """
            package androidx.compose.material
            fun Button() {}
        """).indented()
        val material3 = kotlin("src/androidx/compose/material3/Text.kt", """
            package androidx.compose.material3
            fun Text() {}
        """).indented()
        val icons = kotlin("src/androidx/compose/material/icons/Icons.kt", """
            package androidx.compose.material.icons
            object Icons
        """).indented()
        checkSource("""
            package screens
            import androidx.compose.material.Button as PhoneButton
            import androidx.compose.material3.*
            import androidx.compose.material.icons.Icons
            import androidx.wear.compose.material3.TimeText
        """, material, material3, icons, chrome)
            .expectErrorCount(2)
            .expectContains("import androidx.compose.material.Button as PhoneButton")
            .expectContains("import androidx.compose.material3.*")
    }

    @Test
    fun warnsWhenTrailingOrNamedContentCanHideTheWholeRow() {
        checkSource("""
            package screens
            import org.lsposed.manager.ui.components.*
            fun Row() {}
            fun ListScope.Screen(entries: List<Int>) {
                LazySegmentedColumn(entries, { it }) { if (it > 0) Row() }
                SegmentedColumn(entries, content = { when (it) { 0 -> {} else -> Row() } }, key = { it })
            }
        """, groups)
            .expectWarningCount(2)
            .expectContains("Filter entries before calling LazySegmentedColumn")
            .expectContains("Filter entries before calling SegmentedColumn")
    }

    @Test
    fun warnsWhenLocalDeclarationsPrecedeTheRowGuard() {
        checkSource("""
            package screens
            import org.lsposed.manager.ui.components.*
            fun Row() {}
            fun ListScope.Screen(entries: List<Int>) {
                LazySegmentedColumn(entries, { it }) {
                    val shouldShow = it > 0
                    if (shouldShow) Row()
                }
                SegmentedColumn(entries, { it }) {
                    val kind = it % 2
                    when (kind) { 0 -> Row() }
                }
                SegmentedColumn(entries, { it }) {
                    val visible = it > 0
                    when { visible -> Row() }
                }
            }
        """, groups)
            .expectWarningCount(3)
            .expectContains("Filter entries before calling LazySegmentedColumn")
            .expectContains("Filter entries before calling SegmentedColumn")
    }

    @Test
    fun allowsOptionalDetailsAndExhaustiveWhenWithoutElse() {
        checkSource("""
            package screens
            import org.lsposed.manager.ui.components.*
            enum class Kind { TITLE, BODY }
            sealed interface Entry
            object Header : Entry
            object Body : Entry
            fun Row() {}
            fun ListScope.Screen(entries: List<Kind>, items: List<Entry>) {
                LazySegmentedColumn(entries, { it }) {
                    Row()
                    if (it == Kind.TITLE) Row()
                }
                SegmentedColumn(entries, { it }) {
                    when (it) {
                        Kind.TITLE -> Row()
                        Kind.BODY -> Row()
                    }
                }
                SegmentedColumn(entries, { it }) {
                    when (it == Kind.TITLE) {
                        true -> Row()
                        false -> Row()
                    }
                }
                LazySegmentedColumn(items, { it }) {
                    when (it) {
                        Header -> Row()
                        Body -> Row()
                    }
                }
            }
        """, groups).expectClean()
    }

    @Test
    fun allowsFilteredEntriesConditionalLabelsAndAlternativeRows() {
        checkSource("""
            package screens
            import org.lsposed.manager.ui.components.*
            fun Row(label: String, onClick: (() -> Unit)? = null) {}
            fun ListScope.Screen(entries: List<Int>) {
                LazySegmentedColumn(entries.filter { it > 0 }, { it }) {
                    Row(if (it == 1) "one" else "many", if (it == 1) null else ({ }))
                }
                SegmentedColumn(entries, { it }) {
                    if (it == 0) Row("zero") else Row("other")
                }
                SegmentedColumn(entries, { it }) {
                    when (it) { 0 -> Row("zero") else -> Row("other") }
                }
            }
        """, groups).expectClean()
    }
}
