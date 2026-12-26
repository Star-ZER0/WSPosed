package org.lsposed.manager.ui.activity

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.UserManager

/** Defer all credential encrypted storage access in the direct-boot shell host. */
internal class UserUnlockGate(
    private val context: Context,
    private val onUnlocked: () -> Unit,
) {
    private var registered = false
    private var delivered = false
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_USER_UNLOCKED) checkUnlocked()
        }
    }

    fun start() {
        if (delivered) return
        if (!registered) {
            val filter = IntentFilter(Intent.ACTION_USER_UNLOCKED)
            if (Build.VERSION.SDK_INT >= 33) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                // This broadcast is system-protected. The shell host lacks AndroidX's APK-specific permission.
                @Suppress("DEPRECATION")
                context.registerReceiver(receiver, filter)
            }
            registered = true
        }
        // Register first so an unlock between the check and registration is not lost.
        checkUnlocked()
    }

    private fun checkUnlocked() {
        if (delivered || !context.getSystemService(UserManager::class.java).isUserUnlocked) return
        delivered = true
        stop()
        onUnlocked()
    }

    fun stop() {
        if (registered) {
            context.unregisterReceiver(receiver)
            registered = false
        }
    }
}
