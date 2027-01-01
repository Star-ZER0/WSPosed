package org.lsposed.manager.protocol

import android.os.IBinder
import android.os.RemoteException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/** The framework injects this binder before Application.onCreate; no exported IPC accepts it. */
object ManagerConnection {
    private val mutableBinder = MutableStateFlow<IBinder?>(null)
    val binder = mutableBinder.asStateFlow()
    private var deathRecipient: IBinder.DeathRecipient? = null
    private val mutableChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val changes = mutableChanges.asSharedFlow()
    val dispatchBinder: IBinder = ChangeDispatcher { mutableChanges.tryEmit(Unit) }

    @Synchronized
    fun attach(value: IBinder?): Boolean {
        if (value == null || !value.isBinderAlive) return false
        if (mutableBinder.value === value) return true
        val previous = mutableBinder.value
        deathRecipient?.let { previous?.unlinkToDeath(it, 0) }
        val recipient = IBinder.DeathRecipient { disconnected(value) }
        return try {
            value.linkToDeath(recipient, 0)
            deathRecipient = recipient
            mutableBinder.value = value
            if (!value.isBinderAlive) {
                disconnected(value)
                false
            } else {
                true
            }
        } catch (_: RemoteException) {
            mutableBinder.value = null
            deathRecipient = null
            false
        }
    }

    @Synchronized
    private fun disconnected(value: IBinder) {
        if (mutableBinder.value === value) {
            mutableBinder.value = null
            deathRecipient = null
        }
    }
}
