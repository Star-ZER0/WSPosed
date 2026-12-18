package org.lsposed.manager.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import org.junit.Rule
import org.junit.Test

class BaselineProfileGenerator {
    @get:Rule
    val profile = BaselineProfileRule()

    @Test
    fun launchManager() {
        profile.collect(
            packageName = "org.lsposed.manager",
            includeInStartupProfile = true,
        ) {
            pressHome()
            startActivityAndWait()
        }
    }
}
