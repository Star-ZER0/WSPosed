package org.lsposed.manager.data

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.lsposed.manager.R
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-rUS")
class ManagerMessagesTest {
    @Test
    fun pendingFailureUsesSelectedLanguageAndCanReturnToSystemLanguage() {
        val context: Application = RuntimeEnvironment.getApplication()
        val preferences = context.getSharedPreferences("wear_ui_appearance", Context.MODE_PRIVATE)
        val failure = FrameworkRemoteError(R.string.ui_unsupported_call, 42)
        val original = context.getString(R.string.ui_unsupported_call, 42)
        preferences.edit { putString("language", "zh-CN") }
        val localized = failure.managerMessage(context)
        assertNotEquals(original, localized)
        assertEquals(true, localized?.contains("42"))
        preferences.edit { remove("language") }
        assertEquals(original, failure.managerMessage(context))
    }
}
