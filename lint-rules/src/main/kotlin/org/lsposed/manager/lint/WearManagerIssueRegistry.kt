package org.lsposed.manager.lint

import com.android.tools.lint.client.api.IssueRegistry
import com.android.tools.lint.client.api.Vendor
import com.android.tools.lint.detector.api.CURRENT_API

internal const val COMPONENTS = "org.lsposed.manager.ui.components"

class WearManagerIssueRegistry : IssueRegistry() {
    override val api = CURRENT_API
    override val vendor = Vendor(
        vendorName = "LSPosed",
        identifier = "org.lsposed.manager.lint",
        feedbackUrl = "https://github.com/Star-ZER0/WearLSPosedManager_priv/issues",
    )
    override val issues = listOf(
        WearComponentDetector.DIRECT_PAGER,
        WearComponentDetector.DIRECT_CHROME,
        WearMaterialDetector.ISSUE,
        SegmentedColumnDetector.ISSUE,
    )
}
