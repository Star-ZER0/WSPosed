package org.lsposed.manager.lint

import com.android.tools.lint.client.api.UElementHandler
import com.android.tools.lint.detector.api.Category
import com.android.tools.lint.detector.api.Detector
import com.android.tools.lint.detector.api.Implementation
import com.android.tools.lint.detector.api.Issue
import com.android.tools.lint.detector.api.JavaContext
import com.android.tools.lint.detector.api.Scope
import com.android.tools.lint.detector.api.Severity
import com.android.tools.lint.detector.api.SourceCodeScanner
import org.jetbrains.uast.UImportStatement

class WearMaterialDetector :
    Detector(),
    SourceCodeScanner {
    override fun getApplicableUastTypes() = listOf(UImportStatement::class.java)

    override fun createUastHandler(context: JavaContext) = object : UElementHandler() {
        override fun visitImportStatement(node: UImportStatement) {
            val imported = node.importReference?.asSourceString() ?: return
            if (imported.startsWith("$MATERIAL.icons.") || imported == "$MATERIAL.icons") return
            if (imported != MATERIAL && !imported.startsWith("$MATERIAL.") &&
                imported != MATERIAL3 && !imported.startsWith("$MATERIAL3.")
            ) {
                return
            }

            context.report(ISSUE, node, context.getLocation(node), "Use components from `androidx.wear.compose.material3`.")
        }
    }

    companion object {
        private const val MATERIAL = "androidx.compose.material"
        private const val MATERIAL3 = "androidx.compose.material3"

        val ISSUE = Issue.create(
            id = "WearPhoneComponentBoundary",
            briefDescription = "Phone Material import in the Wear manager",
            explanation = "Wear Material 3 provides watch-specific sizing, typography and interaction. Material icons are shared across form factors.",
            category = Category.CORRECTNESS,
            priority = 6,
            severity = Severity.ERROR,
            implementation = Implementation(WearMaterialDetector::class.java, Scope.JAVA_FILE_SCOPE),
        )
    }
}
