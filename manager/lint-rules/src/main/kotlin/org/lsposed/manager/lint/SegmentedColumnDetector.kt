package org.lsposed.manager.lint

import com.android.tools.lint.detector.api.Category
import com.android.tools.lint.detector.api.Detector
import com.android.tools.lint.detector.api.Implementation
import com.android.tools.lint.detector.api.Issue
import com.android.tools.lint.detector.api.JavaContext
import com.android.tools.lint.detector.api.Scope
import com.android.tools.lint.detector.api.Severity
import com.android.tools.lint.detector.api.SourceCodeScanner
import com.intellij.psi.PsiMethod
import org.jetbrains.kotlin.analysis.api.analyze
import org.jetbrains.kotlin.analysis.api.symbols.KaClassKind
import org.jetbrains.kotlin.analysis.api.symbols.KaSymbolModality
import org.jetbrains.kotlin.psi.KtBlockExpression
import org.jetbrains.kotlin.psi.KtDeclaration
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtIfExpression
import org.jetbrains.kotlin.psi.KtLambdaExpression
import org.jetbrains.kotlin.psi.KtWhenExpression
import org.jetbrains.uast.UCallExpression

class SegmentedColumnDetector :
    Detector(),
    SourceCodeScanner {
    override fun getApplicableMethodNames() = listOf("LazySegmentedColumn", "SegmentedColumn")

    override fun visitMethodCall(context: JavaContext, node: UCallExpression, method: PsiMethod) {
        if (context.evaluator.getPackage(method)?.qualifiedName != SETTINGS_COMPONENTS) return
        val index = method.parameterList.parameters.indexOfFirst { it.name == "content" }
        if (index < 0) return
        val content = node.getArgumentForParameter(index)?.sourcePsi as? KtLambdaExpression ?: return

        // Skip local declarations, but another statement could already have emitted a row.
        val statement = content.bodyExpression?.statements?.singleOrNull { it !is KtDeclaration } ?: return
        val keyword = when (statement) {
            is KtIfExpression -> {
                if (statement.`else` != null && !isEmpty(statement.then) && !isEmpty(statement.`else`)) return
                statement.ifKeyword
            }

            is KtWhenExpression -> {
                if (statement.entries.none { isEmpty(it.expression) } && !statement.canFallThrough()) return
                statement.whenKeyword
            }

            else -> return
        }
        context.report(ISSUE, node, context.getLocation(keyword), "Filter `entries` before calling `${method.name}` to avoid empty rows.")
    }

    private fun isEmpty(branch: KtExpression?) = branch is KtBlockExpression && branch.statements.isEmpty()

    private fun KtWhenExpression.canFallThrough(): Boolean {
        if (elseExpression != null) return false
        val subject = subjectExpression ?: return true
        // Kotlin requires exhaustive branches for these types even when used as a statement.
        return analyze(subject) {
            val type = subject.expressionType ?: return@analyze false
            val symbol = type.expandedSymbol ?: return@analyze false
            !type.isBooleanType && symbol.classKind != KaClassKind.ENUM_CLASS &&
                symbol.modality != KaSymbolModality.SEALED
        }
    }

    companion object {
        val ISSUE = Issue.create(
            id = "EmptySegmentedRow",
            briefDescription = "Condition can leave a segmented list row empty",
            explanation = "Each entry reserves a keyed item in the Wear list. Filter hidden entries before building the group so item indices and scroll indicators match the visible rows.",
            category = Category.CORRECTNESS,
            priority = 5,
            severity = Severity.WARNING,
            implementation = Implementation(SegmentedColumnDetector::class.java, Scope.JAVA_FILE_SCOPE),
        )
    }
}
