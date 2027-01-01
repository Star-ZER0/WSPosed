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
import org.jetbrains.uast.UCallExpression
import org.jetbrains.uast.getContainingUMethod

class WearComponentDetector :
    Detector(),
    SourceCodeScanner {
    override fun getApplicableMethodNames() = listOf("HorizontalPager", "HorizontalPageIndicator", "ScrollIndicator", "TimeText")

    override fun visitMethodCall(context: JavaContext, node: UCallExpression, method: PsiMethod) {
        val pkg = context.evaluator.getPackage(method)?.qualifiedName ?: return
        // Compiled Compose APIs with value class parameters have a JVM suffix, e.g. TimeText-hYmLsZ8.
        val name = method.name.substringBefore('-')
        val issue = when (name) {
            "HorizontalPager" -> if (pkg == WEAR_PAGER || pkg == COMPOSE_PAGER) DIRECT_PAGER else return

            "HorizontalPageIndicator", "ScrollIndicator", "TimeText" ->
                if (pkg == "androidx.wear.compose.material3") DIRECT_CHROME else return

            else -> return
        }
        val wrapper = "Wear$name"
        if (pkg != COMPOSE_PAGER && context.uastFile?.packageName == COMPONENTS &&
            node.getContainingUMethod()?.name == wrapper
        ) {
            return
        }

        context.report(issue, node, context.getNameLocation(node), "Use `$wrapper` instead of `$name`.")
    }

    companion object {
        private const val WEAR_PAGER = "androidx.wear.compose.foundation.pager"
        private const val COMPOSE_PAGER = "androidx.compose.foundation.pager"
        private val implementation = Implementation(WearComponentDetector::class.java, Scope.JAVA_FILE_SCOPE)

        val DIRECT_PAGER = Issue.create(
            id = "DirectHorizontalPager",
            briefDescription = "Horizontal pager bypasses WearHorizontalPager",
            explanation = "WearHorizontalPager keeps edge swipe handling consistent and leaves rotary input to the active list.",
            category = Category.CORRECTNESS,
            priority = 8,
            severity = Severity.ERROR,
            implementation = implementation,
        )

        val DIRECT_CHROME = Issue.create(
            id = "DirectWearScreenChrome",
            briefDescription = "Time or indicator bypasses screen shape handling",
            explanation = "WearTimeText, WearHorizontalPageIndicator and WearScrollIndicator select the appropriate layout for round and square watches.",
            category = Category.CORRECTNESS,
            priority = 7,
            severity = Severity.ERROR,
            implementation = implementation,
        )
    }
}
