package org.lsposed.manager.ui.activity

import android.app.Application
import android.content.Intent
import android.os.Looper
import android.os.UserManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class UserUnlockGateTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val user = shadowOf(context.getSystemService(UserManager::class.java))

    @Test
    fun lockedUserWaitsUntilUnlockAndInitializesOnlyOnce() {
        user.setUserUnlocked(false)
        var calls = 0
        val gate = UserUnlockGate(context) { calls++ }
        gate.start()
        context.sendBroadcast(Intent(Intent.ACTION_USER_UNLOCKED))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, calls)
        user.setUserUnlocked(true)
        repeat(2) { context.sendBroadcast(Intent(Intent.ACTION_USER_UNLOCKED)) }
        shadowOf(Looper.getMainLooper()).idle()
        gate.start()
        assertEquals(1, calls)
        gate.stop()
    }

    @Test
    fun alreadyUnlockedUserInitializesImmediately() {
        user.setUserUnlocked(true)
        var calls = 0
        val gate = UserUnlockGate(context) { calls++ }
        repeat(2) { gate.start() }
        assertEquals(1, calls)
        gate.stop()
    }

    @Test
    fun destroyedActivityDoesNotInitializeOnLaterUnlock() {
        user.setUserUnlocked(false)
        var calls = 0
        val gate = UserUnlockGate(context) { calls++ }
        gate.start()
        gate.stop()
        user.setUserUnlocked(true)
        context.sendBroadcast(Intent(Intent.ACTION_USER_UNLOCKED))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, calls)
    }
}
